package com.xinji.mood.data

import android.content.Context
import androidx.room.withTransaction
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.ScaleBank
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

    suspend fun submitAssessment(scale: String, answers: List<Int>, isExtra: Boolean): AssessmentEntity = db.withTransaction {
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
        entity.copy(id = id)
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
        val deleted = settingsMap().keys
        val existing = dao.reports().filter { it.kind == "biweekly" }.map { it.windowStart }.toSet()
        var k = 0
        while (k < 400) {
            val start = anchor + k * 14L * DAY_MS
            val end = start + 14L * DAY_MS - 1
            val dueAt = start + 14L * DAY_MS + 8 * 3600_000L
            if (dueAt > now) break
            if (start !in existing && "deleted_biweekly_$start" !in deleted) reportForWindow("biweekly", start, end, now)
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
        val risk = evalRisk(moods, panics, fears, assessments, e)
        return ReportEntity(
            kind = kind, windowStart = s, windowEnd = e, generatedAt = now,
            level = risk.level.name, signals = joinList(risk.signals),
            metrics = metrics.toJson(), narrative = buildNarrative(metrics),
        )
    }

    suspend fun deleteReport(id: Long) = db.withTransaction {
        val report = dao.report(id) ?: return@withTransaction
        if (report.kind == "biweekly") putSetting("deleted_biweekly_${report.windowStart}", "1")
        dao.deleteReport(id)
    }

    // ---- medication ----
    suspend fun addDrugWithPlan(
        name: String, specMg: String, doctor: String, note: String,
        doseMg: String, doseUnit: String, freqType: String, times: List<String>, meal: String, startDate: Long,
    ): Long = db.withTransaction {
        val drugId = dao.insertDrug(DrugEntity(name = name, specMg = specMg, doctor = doctor, note = note))
        dao.insertPlan(
            PlanEntity(
                drugId = drugId, doseMg = doseMg, doseUnit = doseUnit.ifBlank { "mg" }, freqType = freqType,
                times = joinList(times), mealRelation = meal, startDate = startOfDay(startDate), changeType = "start",
                createdAt = startDate,
            )
        )
        ensureMedLogs(startOfDay(startDate))
        drugId
    }

    suspend fun addPlanVersion(
        drugId: Long, doseMg: String, doseUnit: String, freqType: String, times: List<String>,
        meal: String, startDate: Long, changeType: String, newDrugName: String? = null,
    ): Long = db.withTransaction {
        val start = startOfDay(startDate)
        val targetDrugId = if (changeType == "swap" && !newDrugName.isNullOrBlank()) {
            dao.insertDrug(DrugEntity(name = newDrugName))
        } else drugId
        // 已确认日志始终引用原方案。只撤销尚未确认的时点。
        dao.plans().filter { it.drugId == drugId && it.endDate == null && it.changeType != "stop" }.forEach {
            dao.closePlan(it.id, startDate - 1)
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
        ensureMedLogs(start)
        id
    }

    /** 修复旧版本遗留的「同一药物多条在用方案」：保留最新一条，其余封存并清掉其未确认记录。 */
    suspend fun repairDuplicateActivePlans() = db.withTransaction {
        val active = dao.plans().filter { it.endDate == null && it.changeType != "stop" }
        active.groupBy { it.drugId }.values.filter { it.size > 1 }.forEach { group ->
            val sorted = group.sortedWith(compareByDescending<PlanEntity> { startOfDay(it.startDate) }.thenByDescending { it.id })
            val latest = sorted.first()
            val cutoff = startOfDay(latest.startDate)
            sorted.drop(1).forEach { old ->
                dao.closePlan(old.id, cutoff - 1)
                dao.deletePendingLogsFrom(old.id, cutoff)
            }
        }
    }

    /** 删除一个药物：连同它的全部方案版本、服药记录一起删除。 */
    suspend fun deleteDrug(drugId: Long) = db.withTransaction {
        dao.deleteLogsForDrug(drugId)
        dao.deletePlansForDrug(drugId)
        dao.deleteDrug(drugId)
    }

    suspend fun ensureMedLogs(from: Long, to: Long = System.currentTimeMillis()) = db.withTransaction {
        val plans = dao.plans()
        val begin = startOfDay(from)
        val end = endOfDay(minOf(to, System.currentTimeMillis() + DAY_MS))
        // 提前确认后再调量，旧方案的同药同一时点仍然有效，不能重复生成。
        val drugByPlan = plans.associate { it.id to it.drugId }
        val confirmed = dao.medLogsBetween(begin, end).asSequence()
            .filter { it.status != "pending" }
            .map { drugByPlan[it.planVersionId] to it.scheduledAt }
            .toSet()
        val out = mutableListOf<MedLogEntity>()
        plans.forEach { p ->
            if (p.freqType == "prn" || p.changeType == "stop") return@forEach
            // 清理早于方案录入时刻的多余记录（例如录入时已经过去的时点被误生成）
            if (p.createdAt > 0) dao.deletePendingLogsBefore(p.id, p.createdAt)
            val pFirst = startOfDay(p.startDate)
            // 封存当天仅保留已有事实，不再从旧方案补出待办。
            val pLast = p.endDate?.let { startOfDay(it + 1) - 1 } ?: end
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
                    if (at <= stop && at >= pFirst && (p.drugId to at) !in confirmed) {
                        out += MedLogEntity(planVersionId = p.id, scheduledAt = at, status = "pending")
                    }
                }
                day += DAY_MS
            }
        }
        if (out.isNotEmpty()) dao.insertMedLogs(out)
        val deadline = System.currentTimeMillis() - 2 * 3600_000L
        dao.markMissed(begin, minOf(end, deadline))
    }

    suspend fun confirmReminder(planId: Long, scheduledAt: Long) = db.withTransaction {
        ensureMedLogs(scheduledAt, scheduledAt)
        check(dao.confirmReminder(planId, scheduledAt, System.currentTimeMillis()) == 1) {
            "该提醒已失效，请打开应用核对"
        }
    }

    fun medLogsFlow(start: Long, end: Long) = dao.medLogsFlow(start, end)
    suspend fun medLogsBetween(start: Long, end: Long): List<MedLogEntity> = dao.medLogsBetween(start, end)
    suspend fun takeLog(id: Long) = db.withTransaction {
        dao.medLog(id)?.takeUnless { it.status == "taken" }?.let { dao.updateMedLog(it.copy(status = "taken", takenAt = System.currentTimeMillis(), reasonCode = null)) }
    }
    suspend fun skipLog(id: Long, reason: String?, note: String?) = db.withTransaction {
        dao.medLog(id)?.takeIf { it.status == "pending" }?.let { dao.updateMedLog(it.copy(status = "skipped", reasonCode = reason, note = note)) }
    }
    suspend fun setLogReason(id: Long, reason: String, note: String?) {
        dao.medLog(id)?.let { dao.updateMedLog(it.copy(reasonCode = reason, note = note)) }
    }
    suspend fun setReminder(r: ReminderEntity) = dao.putReminder(r)

    suspend fun saveSummary(start: Long, end: Long, toggles: String, content: String) {
        dao.insertSummary(SummaryEntity(windowStart = start, windowEnd = end, toggles = toggles, content = content, createdAt = System.currentTimeMillis()))
    }

    /** 先备份，失败时不执行清空。当天确认记录和方案保留。 */
    suspend fun clearAllRecordsKeepMeds(now: Long = System.currentTimeMillis()): String = db.withTransaction {
        val name = "xinji-before-clear-" + SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(now)) + ".db"
        val backup = File(context.getExternalFilesDir(null) ?: context.filesDir, name)
        DataTransfer.snapshot(context, backup)
        dao.clearMoods()
        dao.clearPanics()
        dao.clearFears()
        dao.clearAssessments()
        dao.clearReports()
        dao.clearDeletedReports()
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
        // 历史时点不再回填，今天新建的方案仍从实际录入时间开始。
        dao.advancePlanStart(dayStart)
        ensureMedLogs(dayStart, now)
        backup.absolutePath
    }
}
