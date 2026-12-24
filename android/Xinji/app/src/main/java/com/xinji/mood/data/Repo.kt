package com.xinji.mood.data

import android.content.Context
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.RiskLevel
import com.xinji.mood.domain.ScaleBank
import com.xinji.mood.domain.WindowMetrics
import com.xinji.mood.domain.addDays
import com.xinji.mood.domain.atTime
import com.xinji.mood.domain.buildMetrics
import com.xinji.mood.domain.buildNarrative
import com.xinji.mood.domain.endOfDay
import com.xinji.mood.domain.evalRisk
import com.xinji.mood.domain.joinList
import com.xinji.mood.domain.parseList
import com.xinji.mood.domain.startOfDay
import com.xinji.mood.domain.toJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 已确认记录的状态优先级：同一时点有多条时保留信息量最大的一条。 */
private fun statusRank(status: String): Int = when (status) {
    "taken" -> 3
    "skipped" -> 2
    "missed" -> 1
    else -> 0
}

class Repo(private val context: Context) {
    val db = AppDatabase.get(context)
    private val dao = db.dao()

    val profileFlow: Flow<ProfileEntity?> = dao.profileFlow()
    val settingsFlow: Flow<List<SettingEntity>> = dao.settingsFlow()
    val moodsFlow: Flow<List<MoodEntity>> = dao.moodsFlow()
    val panicsFlow: Flow<List<PanicEntity>> = dao.panicsFlow()
    val fearsFlow: Flow<List<FearEntity>> = dao.fearsFlow()
    val assessmentsFlow: Flow<List<AssessmentEntity>> = dao.assessmentsFlow()
    val reportsFlow: Flow<List<ReportEntity>> = dao.reportsFlow()
    val thoughtsFlow: Flow<List<ThoughtEntity>> = dao.thoughtsFlow()
    val practicesFlow: Flow<List<PracticeEntity>> = dao.practicesFlow()
    val drugsFlow: Flow<List<DrugEntity>> = dao.drugsFlow()
    val plansFlow: Flow<List<PlanEntity>> = dao.plansFlow()
    val remindersFlow: Flow<List<ReminderEntity>> = dao.remindersFlow()

    val listsFlow: Flow<List<MoodEntity>> = moodsFlow

    suspend fun ensureDefaults() {
        if (dao.profile() == null) dao.putProfile(ProfileEntity())
        val settings = dao.settingsFlow().first().associate { it.key to it.value }
        suspend fun putIfAbsent(k: String, v: String) {
            if (k !in settings) dao.putSetting(SettingEntity(k, v))
        }
        putIfAbsent("first_run_done", "0")
        putIfAbsent("show_med_name", "0")
        putIfAbsent("notify_detail", "0")
        putIfAbsent("last_export_at", "0")
        putIfAbsent("mood_reminder_on", "1")
        val existingRem = dao.reminders().map { it.type }.toSet()
        if ("mood" !in existingRem) dao.putReminder(ReminderEntity(type = "mood", times = "[\"21:00\"]", enabled = true))
        if ("assessment" !in existingRem) dao.putReminder(ReminderEntity(type = "assessment", times = "[]", enabled = true))
        if ("report" !in existingRem) dao.putReminder(ReminderEntity(type = "report", times = "[]", enabled = true))
    }

    suspend fun putSetting(key: String, value: String) = dao.putSetting(SettingEntity(key, value))
    suspend fun putSettingQuiet(key: String, value: String) = dao.putSetting(SettingEntity(key, value))
    suspend fun settingsMap(): Map<String, String> = dao.settingsFlow().first().associate { it.key to it.value }
    suspend fun setNickname(n: String) = dao.putProfile(ProfileEntity(nickname = n))

    // ---- records ----
    suspend fun saveMood(m: MoodEntity): Long =
        if (m.id == 0L) dao.insertMood(m) else { dao.updateMood(m); m.id }

    suspend fun deleteMood(id: Long) = dao.deleteMood(id)

    suspend fun startPanic(startedAt: Long): Long = dao.insertPanic(PanicEntity(startedAt = startedAt))
    suspend fun updatePanic(p: PanicEntity) = dao.updatePanic(p)
    suspend fun deletePanic(id: Long) = dao.deletePanic(id)
    suspend fun panic(id: Long): PanicEntity? = dao.panic(id)

    suspend fun saveFear(f: FearEntity): Long = dao.insertFear(f)

    suspend fun saveThought(t: ThoughtEntity): Long =
        if (t.id == 0L) dao.insertThought(t) else { dao.updateThought(t); t.id }

    suspend fun thought(id: Long): ThoughtEntity? = dao.thought(id)

    suspend fun logPractice(p: PracticeEntity) = dao.insertPractice(p)

    suspend fun practiceList(): List<PracticeEntity> = dao.practices()

    suspend fun assessment(id: Long): AssessmentEntity? = dao.assessment(id)

    suspend fun submitAssessment(scale: String, answers: List<Int>, isExtra: Boolean): AssessmentEntity {
        val now = System.currentTimeMillis()
        val total = answers.sum()
        val item9 = if (scale == ScaleBank.PHQ9) answers.getOrNull(8) else null
        val entity = AssessmentEntity(
            scale = scale, takenAt = now,
            answers = joinList(answers.map { it.toString() }),
            total = total, severity = ScaleBank.severity(scale, total),
            isExtra = isExtra, item9 = item9,
        )
        val id = dao.insertAssessment(entity)
        if ((item9 ?: 0) >= 1 || ScaleBank.redLine(scale, total)) {
            dao.insertCrisis(CrisisEntity(triggerType = "assessment", occurredAt = now))
        }
        return entity.copy(id = id)
    }

    suspend fun markSelfHarmConcern() {
        dao.insertCrisis(CrisisEntity(triggerType = "self_harm_thought", occurredAt = System.currentTimeMillis()))
    }

    // ---- reports ----
    private suspend fun anchorDay(): Long? {
        val candidates = mutableListOf<Long>()
        dao.moods().forEach { candidates += it.occurredAt }
        dao.panics().forEach { candidates += it.startedAt }
        dao.fears().forEach { candidates += it.occurredAt }
        dao.assessments().forEach { candidates += it.takenAt }
        return candidates.minOrNull()?.let { startOfDay(it) }
    }

    suspend fun ensureAutoReports(now: Long = System.currentTimeMillis()) {
        val anchor = anchorDay() ?: return
        val existing = dao.reports().filter { it.kind == "biweekly" }.map { it.windowStart }.toSet()
        var k = 0
        while (k < 400) {
            val start = anchor + k * 14L * DAY_MS
            val end = start + 14L * DAY_MS - 1
            val dueAt = start + 14L * DAY_MS + 8 * 3600_000L
            if (dueAt > now) break
            if (start !in existing) reportForWindow("biweekly", start, end, now)
            k++
        }
    }

    suspend fun generateManual30(now: Long = System.currentTimeMillis()): ReportEntity {
        val s = addDays(now, -29); val e = endOfDay(now)
        val built = buildReport("manual30", s, e, now)
        // 同一时间范围再次生成时覆盖原报告，不重复堆积多条内容一样的 30 天报告
        val existing = dao.reports().firstOrNull {
            it.kind == "manual30" && it.windowStart == built.windowStart && it.windowEnd == built.windowEnd
        }
        if (existing != null) {
            val merged = built.copy(id = existing.id)
            dao.updateReport(merged)
            return merged
        }
        return built.copy(id = dao.insertReport(built))
    }

    suspend fun reportForWindow(kind: String, start: Long, end: Long, now: Long): ReportEntity {
        val entity = buildReport(kind, start, end, now)
        return entity.copy(id = dao.insertReport(entity))
    }

    private suspend fun buildReport(kind: String, start: Long, end: Long, now: Long): ReportEntity {
        val s = startOfDay(start); val e = endOfDay(end)
        ensureMedLogs(s, minOf(e, now))
        val moods = dao.moods(); val panics = dao.panics(); val fears = dao.fears()
        val assessments = dao.assessments(); val plans = dao.plans(); val medLogs = dao.medLogsBetween(s, e)
        val metrics = buildMetrics(moods, panics, fears, assessments, medLogs, plans, s, e)
        val risk = evalRisk(moods, panics, fears, assessments, now)
        return ReportEntity(
            kind = kind, windowStart = s, windowEnd = e, generatedAt = now,
            level = risk.level.name, signals = joinList(risk.signals),
            metrics = metrics.toJson(), narrative = buildNarrative(metrics),
        )
    }

    suspend fun deleteReport(id: Long) = dao.deleteReport(id)

    // ---- medication ----
    suspend fun addDrugWithPlan(
        name: String, specMg: String, doctor: String, note: String,
        doseMg: String, doseUnit: String, freqType: String, times: List<String>, meal: String, startDate: Long,
    ): Long {
        val drugId = dao.insertDrug(DrugEntity(name = name, specMg = specMg, doctor = doctor, note = note))
        dao.insertPlan(
            PlanEntity(
                drugId = drugId, doseMg = doseMg, doseUnit = doseUnit.ifBlank { "mg" }, freqType = freqType,
                times = joinList(times), mealRelation = meal, startDate = startOfDay(startDate), changeType = "start",
                createdAt = startDate,
            )
        )
        ensureMedLogs(startOfDay(startDate))
        return drugId
    }

    suspend fun addPlanVersion(
        drugId: Long, doseMg: String, doseUnit: String, freqType: String, times: List<String>,
        meal: String, startDate: Long, changeType: String, newDrugName: String? = null,
    ): Long {
        val start = startOfDay(startDate)
        val dayEnd = endOfDay(startDate)
        val targetDrugId = if (changeType == "swap" && !newDrugName.isNullOrBlank()) {
            dao.insertDrug(DrugEntity(name = newDrugName))
        } else drugId
        // 同一种药物的所有在用旧方案都从今天起封存（包括今天刚建立的方案），
        // 保证任意时刻同一种药物只有一条在用方案，不会出现多组服药时间。
        val oldActive = dao.plans().filter { it.drugId == drugId && it.endDate == null && it.changeType != "stop" }
        // 调整前先取出旧方案今天已经确认的记录（已服/已跳过/漏服）。新方案当天只生成录入时刻之后的时点，
        // 如果不迁移，白天已经确认过的那次（比如早上 07:30）就会从「今日服药」里消失。
        // 未确认的待服记录随调整清掉，由新方案接替，避免被判成漏服。
        val oldIds = oldActive.map { it.id }.toSet()
        val carried = if (oldIds.isEmpty()) emptyList()
        else dao.medLogsBetween(start, dayEnd).filter { it.planVersionId in oldIds && it.status != "pending" }
        oldActive.forEach {
            dao.closePlan(it.id, start - 1)
            dao.deletePendingLogsFrom(it.id, start)
        }
        val id = dao.insertPlan(
            PlanEntity(
                drugId = targetDrugId, doseMg = doseMg, doseUnit = doseUnit.ifBlank { "mg" }, freqType = freqType,
                times = joinList(times), mealRelation = meal, startDate = start, changeType = changeType,
                createdAt = startDate,
            )
        )
        if (changeType == "stop") dao.setDrugActive(drugId, false)
        // 把今日已确认记录挂到新方案下，继续显示在今日列表并计入依从率；同一时点只保留一条
        val takenSlots = mutableSetOf<Long>()
        carried.sortedByDescending { statusRank(it.status) }.forEach { log ->
            if (takenSlots.add(log.scheduledAt)) dao.updateMedLog(log.copy(planVersionId = id))
            else dao.deleteMedLog(log.id)
        }
        // 同日再次调整产生的零时长旧方案已没有可用记录，直接删掉方案行，避免影响历史与提醒
        dao.deleteZeroLengthPlans()
        ensureMedLogs(start)
        return id
    }

    /**
     * 修复同日调整方案后留在旧方案下的「今日已确认记录」：
     * 把同一药物旧方案里今天的已服/已跳过/漏服记录迁到当前在用方案，避免今日列表少一条。
     */
    suspend fun migrateTodayLogsToActivePlans() {
        val now = System.currentTimeMillis()
        val plans = dao.plans()
        val planById = plans.associateBy { it.id }
        val activeByDrug = plans.filter { it.endDate == null && it.changeType != "stop" }.associateBy { it.drugId }
        if (activeByDrug.isEmpty()) return
        val todayLogs = dao.medLogsBetween(startOfDay(now), endOfDay(now))
        val activeSlots = mutableMapOf<Long, MutableMap<Long, MedLogEntity>>()
        todayLogs.forEach { log ->
            val p = planById[log.planVersionId] ?: return@forEach
            if (activeByDrug[p.drugId]?.id == log.planVersionId) {
                activeSlots.getOrPut(p.id) { mutableMapOf() }[log.scheduledAt] = log
            }
        }
        todayLogs.filter { log ->
            val p = planById[log.planVersionId] ?: return@filter false
            val active = activeByDrug[p.drugId] ?: return@filter false
            p.id != active.id && log.status != "pending"
        }.sortedByDescending { statusRank(it.status) }.forEach { log ->
            val p = planById[log.planVersionId]!!
            val active = activeByDrug[p.drugId]!!
            val slots = activeSlots.getOrPut(active.id) { mutableMapOf() }
            val existing = slots[log.scheduledAt]
            when {
                existing == null -> {
                    val moved = log.copy(planVersionId = active.id)
                    dao.updateMedLog(moved)
                    slots[log.scheduledAt] = moved
                }
                statusRank(log.status) > statusRank(existing.status) -> {
                    val merged = existing.copy(
                        status = log.status, takenAt = log.takenAt, reasonCode = log.reasonCode,
                        note = log.note, isBackfill = log.isBackfill,
                    )
                    dao.updateMedLog(merged)
                    slots[log.scheduledAt] = merged
                    dao.deleteMedLog(log.id)
                }
                else -> dao.deleteMedLog(log.id)
            }
        }
    }

    /** 修复旧版本遗留的「同一药物多条在用方案」：保留最新一条，其余封存并清掉其未确认记录。 */
    suspend fun repairDuplicateActivePlans() {
        // 先清理被同日新方案替换掉的零时长旧方案留下的记录
        dao.deleteLogsOfZeroLengthPlans()
        val active = dao.plans().filter { it.endDate == null && it.changeType != "stop" }
        active.groupBy { it.drugId }.values.filter { it.size > 1 }.forEach { group ->
            val sorted = group.sortedWith(compareByDescending<PlanEntity> { startOfDay(it.startDate) }.thenByDescending { it.id })
            val latest = sorted.first()
            val cutoff = startOfDay(latest.startDate)
            sorted.drop(1).forEach { old ->
                // 旧版本遗留的并行重复方案：从新方案生效日起旧方案的所有记录都不再保留，避免同药出现多组时间
                dao.closePlan(old.id, cutoff - 1)
                dao.deleteLogsFrom(old.id, cutoff)
            }
        }
    }

    /** 删除一个药物：连同它的全部方案版本、服药记录一起删除。 */
    suspend fun deleteDrug(drugId: Long) {
        dao.deleteLogsForDrug(drugId)
        dao.deletePlansForDrug(drugId)
        dao.deleteDrug(drugId)
    }

    suspend fun ensureMedLogs(from: Long, to: Long = System.currentTimeMillis()) {
        val plans = dao.plans()
        val begin = startOfDay(from)
        val end = endOfDay(minOf(to, System.currentTimeMillis() + DAY_MS))
        val out = mutableListOf<MedLogEntity>()
        plans.forEach { p ->
            if (p.freqType == "prn" || p.changeType == "stop") return@forEach
            // 清理早于方案录入时刻的多余记录（例如录入时已经过去的时点被误生成）
            if (p.createdAt > 0) dao.deletePendingLogsBefore(p.id, p.createdAt)
            val pFirst = startOfDay(p.startDate)
            val pLast = endOfDay(p.endDate ?: end)
            val stop = minOf(end, pLast)
            val startD = maxOf(begin, pFirst)
            if (startD > stop) return@forEach
            val slots = when (p.freqType) {
                "daily_n" -> parseList(p.times).ifEmpty { listOf("08:00") }
                else -> listOf(parseList(p.times).firstOrNull() ?: "09:00")
            }
            val startDow = Calendar.getInstance().apply { timeInMillis = p.startDate }.get(Calendar.DAY_OF_WEEK)
            var day = startD
            while (day <= stop) {
                val allow = if (p.freqType == "weekly") {
                    Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.DAY_OF_WEEK) == startDow
                } else true
                if (allow) slots.forEach { t ->
                    val at = atTime(day, t)
                    // 今天录入方案时，录入前已经过去的时点不补发、也不算漏服
                    if (p.createdAt > 0 && at < p.createdAt) return@forEach
                    if (at <= stop && at >= pFirst) out += MedLogEntity(planVersionId = p.id, scheduledAt = at, status = "pending")
                }
                day += DAY_MS
            }
        }
        if (out.isNotEmpty()) dao.insertMedLogs(out)
        val deadline = System.currentTimeMillis() - 2 * 3600_000L
        dao.medLogsBetween(begin, end).filter { it.status == "pending" && it.scheduledAt <= deadline }
            .forEach { dao.updateMedLog(it.copy(status = "missed")) }
    }

    suspend fun medLogsBetween(start: Long, end: Long): List<MedLogEntity> = dao.medLogsBetween(start, end)
    suspend fun takeLog(id: Long) {
        dao.medLog(id)?.let { dao.updateMedLog(it.copy(status = "taken", takenAt = System.currentTimeMillis(), reasonCode = null)) }
    }
    suspend fun skipLog(id: Long, reason: String?, note: String?) {
        dao.medLog(id)?.let { dao.updateMedLog(it.copy(status = "skipped", reasonCode = reason, note = note)) }
    }
    suspend fun setLogReason(id: Long, reason: String, note: String?) {
        dao.medLog(id)?.let { dao.updateMedLog(it.copy(reasonCode = reason, note = note)) }
    }
    suspend fun setReminder(r: ReminderEntity) = dao.putReminder(r)

    suspend fun saveSummary(start: Long, end: Long, toggles: String, content: String) {
        dao.insertSummary(SummaryEntity(windowStart = start, windowEnd = end, toggles = toggles, content = content, createdAt = System.currentTimeMillis()))
    }

    /**
     * 重新开始：清空全部已录入的记录（心情、惊恐、担心、自评、报告、思维记录、练习、就诊摘要、危机事件、服药记录），
     * 保留药物与方案（服药时间、剂量）、提醒/通知设置与昵称。
     * 清空前自动把整库备份到应用专属外部目录；返回备份文件绝对路径（失败为 null）。
     */
    suspend fun clearAllRecordsKeepMeds(now: Long = System.currentTimeMillis()): String? = withContext(Dispatchers.IO) {
        val backup = backupDatabaseFile(now)
        dao.clearMoods()
        dao.clearPanics()
        dao.clearFears()
        dao.clearAssessments()
        dao.clearReports()
        dao.clearThoughts()
        dao.clearPractices()
        dao.clearSummaries()
        dao.clearCrises()
        val dayStart = startOfDay(now)
        // 只清空今天以前的服药记录：今天的服药时间（含已服用/已跳过/漏服）和待服时点都保留
        dao.clearMedLogsBefore(dayStart)
        // 属于记录内容的设置项一并清除
        dao.deleteSetting("doctor_note")
        dao.deleteSetting("last_report_seen")
        // 重新开始后记录提醒仍按每天 21:00 继续，不被判为「多日未记录」
        dao.putSetting(SettingEntity("mood_reminder_ack", dayStart.toString()))
        // 保留原有服药方案与今天的时点；从今天零点起补全今天之后缺失的时点，不影响明天起的正常排定。
        // 已封存的旧方案把记录生成起点也推到今天零点，否则生成报告时会为旧方案回填早已过去的「漏服」记录。
        dao.setAllPlansCreatedAt(dayStart)
        ensureMedLogs(dayStart, now)
        backup
    }

    private fun backupDatabaseFile(now: Long): String? = try {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val dir = context.getExternalFilesDir(null) ?: File(context.filesDir, "backup")
        if (!dir.exists()) dir.mkdirs()
        val name = "xinji-before-clear-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now)) + ".db"
        val dst = File(dir, name)
        context.getDatabasePath(AppDatabase.DB_NAME).inputStream().use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        }
        dst.absolutePath
    } catch (e: Exception) {
        null
    }
}
