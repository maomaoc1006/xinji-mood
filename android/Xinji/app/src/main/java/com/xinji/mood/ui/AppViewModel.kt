package com.xinji.mood.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xinji.mood.data.AssessmentEntity
import com.xinji.mood.data.DrugEntity
import com.xinji.mood.data.FearEntity
import com.xinji.mood.data.MedLogEntity
import com.xinji.mood.data.MoodEntity
import com.xinji.mood.data.PanicEntity
import com.xinji.mood.data.PlanEntity
import com.xinji.mood.data.PracticeEntity
import com.xinji.mood.data.ProfileEntity
import com.xinji.mood.data.ReminderEntity
import com.xinji.mood.data.ReportEntity
import com.xinji.mood.data.Repo
import com.xinji.mood.data.ThoughtEntity
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.ScaleBank
import com.xinji.mood.domain.endOfDay
import com.xinji.mood.domain.startOfDay
import com.xinji.mood.notify.Reminders
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppState(
    val booted: Boolean = false,
    val profile: ProfileEntity? = null,
    val settings: Map<String, String> = emptyMap(),
    val moods: List<MoodEntity> = emptyList(),
    val panics: List<PanicEntity> = emptyList(),
    val fears: List<FearEntity> = emptyList(),
    val assessments: List<AssessmentEntity> = emptyList(),
    val reports: List<ReportEntity> = emptyList(),
    val thoughts: List<ThoughtEntity> = emptyList(),
    val practices: List<PracticeEntity> = emptyList(),
    val drugs: List<DrugEntity> = emptyList(),
    val plans: List<PlanEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val repo = Repo(ctx)

    val state = MutableStateFlow(AppState())
    val message = MutableStateFlow<String?>(null)
    val todayLogs = MutableStateFlow<List<MedLogEntity>>(emptyList())
    /** 记录提醒当前频率：daily / every2 / paused（M8-01、AC-08）。 */
    val reminderMode = MutableStateFlow("daily")

    init {
        viewModelScope.launch {
            repo.ensureDefaults()
            repo.repairDuplicateActivePlans()
            repo.ensureAutoReports()
            bootCollectors()
            state.update { it.copy(booted = true) }
        }
    }

    private fun <T> collectSafely(flow: kotlinx.coroutines.flow.Flow<T>, onEach: (T) -> Unit) {
        viewModelScope.launch {
            flow.catch { say("读取数据失败，请重新打开应用") }.collect { onEach(it) }
        }
    }

    private var settingsLoaded = false
    private var moodsLoaded = false
    private var plansLoaded = false

    private fun bootCollectors() {
        collectSafely(repo.profileFlow) { v -> state.update { it.copy(profile = v) } }
        collectSafely(repo.settingsFlow) { v ->
            val settings = v.associate { it.key to it.value }
            val reschedule = !settingsLoaded || state.value.settings - THEME_KEY != settings - THEME_KEY
            settingsLoaded = true
            state.update { it.copy(settings = settings) }
            if (reschedule) syncReminders()
        }
        collectSafely(repo.moodsFlow) { v ->
            moodsLoaded = true
            state.update { it.copy(moods = v) }
            syncReminders()
        }
        collectSafely(repo.panicsFlow) { v -> state.update { it.copy(panics = v) } }
        collectSafely(repo.fearsFlow) { v -> state.update { it.copy(fears = v) } }
        collectSafely(repo.assessmentsFlow) { v -> state.update { it.copy(assessments = v) } }
        collectSafely(repo.reportsFlow) { v -> state.update { it.copy(reports = v) } }
        collectSafely(repo.thoughtsFlow) { v -> state.update { it.copy(thoughts = v) } }
        collectSafely(repo.practicesFlow) { v -> state.update { it.copy(practices = v) } }
        collectSafely(repo.drugsFlow) { v -> state.update { it.copy(drugs = v) }; syncReminders() }
        collectSafely(repo.plansFlow) { v ->
            plansLoaded = true
            state.update { it.copy(plans = v) }
            syncReminders()
        }
        collectSafely(repo.remindersFlow) { v -> state.update { it.copy(reminders = v) } }
    }

    fun say(text: String) { message.value = text }
    fun clearMessage() { message.value = null }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { say(e.message ?: "操作失败") }
        }
    }

    fun finishFirstRun() = run {
        repo.putSetting("first_run_done", "1")
    }

    fun setSetting(key: String, value: String) = run {
        repo.putSetting(key, value)
    }

    fun setNickname(n: String) = run { repo.setNickname(n.trim()) }

    // records
    fun saveMood(m: MoodEntity, done: (() -> Unit)? = null) = run {
        repo.saveMood(m)
        done?.invoke()
    }

    fun deleteMood(id: Long, done: (() -> Unit)? = null) = run {
        repo.deleteMood(id)
        done?.invoke()
    }

    fun startPanic(done: (Long) -> Unit) {
        run {
            val now = System.currentTimeMillis()
            val existing = repo.panicsFlowSnapshot().firstOrNull { it.endedAt == null && now - it.startedAt < 6 * 3600_000L }
            val id = existing?.id ?: repo.startPanic(now)
            done(id)
        }
    }

    private suspend fun com.xinji.mood.data.Repo.panicsFlowSnapshot(): List<PanicEntity> {
        // one-shot read via database dao
        return db.dao().panics()
    }

    fun savePanic(p: PanicEntity, done: (() -> Unit)? = null) = run {
        repo.updatePanic(p)
        done?.invoke()
    }

    fun deletePanic(id: Long, done: (() -> Unit)? = null) = run {
        repo.deletePanic(id)
        done?.invoke()
    }

    fun saveFear(f: FearEntity, done: (() -> Unit)? = null) = run {
        repo.saveFear(f)
        done?.invoke()
    }

    fun markSelfHarm() = run { repo.markSelfHarmConcern() }

    fun submitAssessment(scale: String, answers: List<Int>, done: (AssessmentEntity) -> Unit, onError: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val lastFormal = state.value.assessments.filter { it.scale == scale && !it.isExtra }.maxByOrNull { it.takenAt }
                val isExtra = lastFormal != null && now - lastFormal.takenAt < 14 * DAY_MS
                val a = repo.submitAssessment(scale, answers, isExtra)
                done(a)
            } catch (e: Exception) {
                say(e.message ?: "提交失败，请重试")
                onError()
            }
        }
    }

    fun generateManual30(done: (ReportEntity) -> Unit) = run {
        val r = repo.generateManual30()
        done(r)
    }

    /** 待完成里的「最近报告」：查看过报告或导出过就诊摘要 PDF 后即视为完成。 */
    fun markReportSeen(id: Long) {
        if (id > 0 && state.value.settings["last_report_seen"] != id.toString()) {
            setSetting("last_report_seen", id.toString())
        }
    }

    fun markLatestReportSeen() {
        state.value.reports.firstOrNull()?.let { markReportSeen(it.id) }
    }

    fun deleteReport(id: Long, done: () -> Unit) = run { repo.deleteReport(id); done() }

    fun clearAllRecords(done: (String?) -> Unit) = run {
        val backup = try {
            repo.clearAllRecordsKeepMeds()
        } catch (e: Exception) {
            done(null)
            throw e
        }
        done(backup)
    }

    fun saveThought(t: ThoughtEntity, done: (Long) -> Unit) = run {
        val id = repo.saveThought(t)
        done(id)
    }

    fun logPractice(p: PracticeEntity) = run { repo.logPractice(p) }

    // meds
    fun addDrugWithPlan(
        name: String, specMg: String, doctor: String, note: String, doseMg: String, doseUnit: String,
        freqType: String, times: List<String>, meal: String, done: () -> Unit,
    ) = run {
        repo.addDrugWithPlan(name, specMg, doctor, note, doseMg, doseUnit, freqType, times, meal, System.currentTimeMillis())
        done()
    }

    fun adjustPlan(
        drugId: Long, doseMg: String, doseUnit: String, freqType: String, times: List<String>, meal: String,
        changeType: String, newDrugName: String?, done: () -> Unit,
    ) = run {
        repo.addPlanVersion(drugId, doseMg, doseUnit, freqType, times, meal, System.currentTimeMillis(), changeType, newDrugName)
        done()
    }

    fun deleteDrug(drugId: Long, done: () -> Unit = {}) = run {
        repo.deleteDrug(drugId)
        done()
    }

    fun takeLog(id: Long) = run { repo.takeLog(id) }
    fun skipLog(id: Long, reason: String?, note: String?) = run { repo.skipLog(id, reason, note) }
    fun setLogReason(id: Long, reason: String) = run { repo.setLogReason(id, reason, null) }

    suspend fun loadMedLogs(start: Long, end: Long): List<MedLogEntity> {
        repo.ensureMedLogs(start, end)
        return repo.medLogsBetween(start, end)
    }

    fun recordSummary(start: Long, end: Long, toggles: String, content: String) = run {
        repo.saveSummary(start, end, toggles, content)
    }

    private var todayJob: Job? = null

    fun refreshToday() {
        todayJob?.cancel()
        todayJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            repo.ensureMedLogs(startOfDay(now), now)
            repo.medLogsFlow(startOfDay(now), endOfDay(now)).collect { todayLogs.value = it }
        }
    }

    fun syncReminders() {
        // 等待 Room 首次返回，避免用空记录误判停更或清掉服药闹钟。
        if (!settingsLoaded || !moodsLoaded || !plansLoaded) return
        val s = state.value.settings
        val today = startOfDay(System.currentTimeMillis())
        val lastRecord = state.value.moods.maxOfOrNull { startOfDay(it.occurredAt) } ?: 0L
        var ack = s["mood_reminder_ack"]?.toLongOrNull() ?: 0L
        if (ack == 0L) {
            ack = today
            if (s.isNotEmpty()) viewModelScope.launch { repo.putSettingQuiet("mood_reminder_ack", today.toString()) }
        }
        val anchor = maxOf(lastRecord, ack, 0L)
        val missed = if (anchor > 0) ((today - anchor) / DAY_MS).toInt().coerceAtLeast(0) else 0
        val mode = when {
            missed >= 7 -> "paused"
            missed >= 3 -> "every2"
            else -> "daily"
        }
        reminderMode.value = mode
        val on = s["mood_reminder_on"] != "0" && mode != "paused"
        Reminders.sync(
            ctx,
            recordEnabled = on,
            recordTimes = listOf(s["mood_reminder_time"] ?: "21:00"),
            plans = state.value.plans,
            recordRepeat = if (mode == "every2") "every2" else "daily",
            drugNames = state.value.drugs.associate { it.id to it.name },
        )
    }
}
