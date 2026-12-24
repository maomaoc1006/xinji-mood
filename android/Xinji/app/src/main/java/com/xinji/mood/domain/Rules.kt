package com.xinji.mood.domain

import com.xinji.mood.data.AssessmentEntity
import com.xinji.mood.data.FearEntity
import com.xinji.mood.data.MedLogEntity
import com.xinji.mood.data.MoodEntity
import com.xinji.mood.data.PanicEntity
import com.xinji.mood.data.PlanEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val DAY_MS = 24 * 60 * 60 * 1000L

fun startOfDay(ts: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun endOfDay(ts: Long): Long = startOfDay(ts) + DAY_MS - 1
fun addDays(ts: Long, n: Int): Long = startOfDay(ts) + n * DAY_MS

fun fmtDate(ts: Long): String = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(ts))
fun fmtDateFull(ts: Long): String = SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(ts))
fun fmtDateTime(ts: Long): String = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ts))
fun fmtTime(ts: Long): String = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ts))
fun fmtClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}
fun fmt1(v: Double): String = String.format(Locale.CHINA, "%.1f", v)

/** 剂量显示：dose 为纯数字，unit 为 mg/片 等；兼容旧数据里已经带了单位的写法。 */
fun fmtDose(dose: String, unit: String): String {
    val d = dose.trim()
    if (d.isEmpty()) return ""
    val m = Regex("^([0-9]+(?:\\.[0-9]+)?)\\s*(.*)$").find(d) ?: return d
    val num = m.groupValues[1]
    val tail = m.groupValues[2].trim()
    val u = unit.trim().ifBlank { "mg" }
    // 尾部是已知单位（如旧数据里的 "10mg"）按原单位显示；无法识别的尾部（如误录的 "10mh"）按数字 + 方案单位显示
    return when {
        tail.isEmpty() -> num + u
        tail in DOSE_UNITS -> num + tail
        else -> num + u
    }
}

/** 从旧数据或输入里提取纯数字部分（"10mg" -> "10"）。 */
fun numericDose(dose: String): String =
    Regex("^\\s*([0-9]+(?:\\.[0-9]+)?)").find(dose)?.groupValues?.getOrNull(1).orEmpty()

fun atTime(dayTs: Long, hhmm: String): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = startOfDay(dayTs)
    val parts = hhmm.split(":")
    c.set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 21)
    c.set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 0)
    return c.timeInMillis
}

fun parseList(json: String?): List<String> = try {
    val arr = JSONArray(json ?: "[]")
    (0 until arr.length()).map { arr.getString(it) }
} catch (e: Exception) { emptyList() }

fun joinList(list: List<String>): String {
    val arr = JSONArray()
    list.forEach { arr.put(it) }
    return arr.toString()
}

fun levelOf(code: String): RiskLevel = RiskLevel.entries.firstOrNull { it.name == code } ?: RiskLevel.GREEN

enum class RiskLevel(val label: String) {
    RED("红 · 危机"), ORANGE2("橙-Ⅱ · 尽快就医"), ORANGE1("橙-Ⅰ · 建议预约"), YELLOW("黄 · 需关注"), GREEN("绿 · 平稳");

    val isOrangePlus: Boolean get() = this == RED || this == ORANGE1 || this == ORANGE2
    val shortLabel: String
        get() = when (this) {
            RED -> "危机"
            ORANGE2 -> "尽快就医"
            ORANGE1 -> "建议预约"
            YELLOW -> "需关注"
            GREEN -> "平稳"
        }
}

data class RiskEval(
    val level: RiskLevel,
    val signals: List<String>,
    val sigDayCount: Int,
    val recordDays: Int,
    val windowStart: Long,
    val windowEnd: Long,
    val insufficient: Boolean,
    val advice: String,
)

fun significantDaySet(moods: List<MoodEntity>, panics: List<PanicEntity>): Set<Long> {
    val days = mutableSetOf<Long>()
    moods.forEach { if (it.emotion in NEGATIVE_EMOTIONS && it.intensity >= 6) days += startOfDay(it.occurredAt) }
    panics.forEach { days += startOfDay(it.startedAt) }
    return days
}

fun recordedDaySet(moods: List<MoodEntity>, panics: List<PanicEntity>): Set<Long> =
    (moods.map { startOfDay(it.occurredAt) } + panics.map { startOfDay(it.startedAt) }).toSet()

fun evalRisk(
    moods: List<MoodEntity>,
    panics: List<PanicEntity>,
    fears: List<FearEntity>,
    assessments: List<AssessmentEntity>,
    now: Long,
): RiskEval {
    val wEnd = endOfDay(now)
    val wStart = startOfDay(now) - 13 * DAY_MS
    val wMoods = moods.filter { it.occurredAt in wStart..wEnd }
    val wPanics = panics.filter { it.startedAt in wStart..wEnd }
    val wFears = fears.filter { it.occurredAt in wStart..wEnd }
    val formal = assessments.filter { !it.isExtra && it.takenAt in wStart..wEnd }
    val phq = formal.filter { it.scale == ScaleBank.PHQ9 }.maxByOrNull { it.takenAt }
    val gad = formal.filter { it.scale == ScaleBank.GAD7 }.maxByOrNull { it.takenAt }

    val sigDays = significantDaySet(wMoods, wPanics)
    val recDays = recordedDaySet(wMoods, wPanics)

    val signals = mutableListOf<String>()
    var base = 0
    if (sigDays.size >= 7) {
        base++
        signals += "过去 14 天有 ${sigDays.size} 天为显著困扰日（目标线 7 天）"
    }
    if ((phq?.total ?: 0) >= 10 || (gad?.total ?: 0) >= 10) {
        base++
        val parts = mutableListOf<String>()
        phq?.let { if (it.total >= 10) parts += "PHQ-9 ${it.total} 分" }
        gad?.let { if (it.total >= 10) parts += "GAD-7 ${it.total} 分" }
        signals += "最近一次自评：${parts.joinToString("，")}（参考线 10 分）"
    }
    val avoided = wFears.any { it.avoided }
    if (wPanics.size >= 2 || (wPanics.size >= 1 && avoided)) {
        base++
        signals += if (wPanics.size >= 2) "过去 14 天记录了 ${wPanics.size} 次惊恐发作" else "记录过惊恐发作，且存在回避的担心事件"
    }
    val selfHarm = (phq?.item9 ?: 0) >= 1
    if (selfHarm) signals += "最近一次 PHQ-9 第 9 条得分不为 0"

    val level = when {
        selfHarm || (phq?.total ?: 0) >= 20 || (gad?.total ?: 0) >= 15 -> RiskLevel.RED
        base >= 2 || (phq?.total ?: -1) in 15..19 -> RiskLevel.ORANGE2
        base >= 1 || (phq?.total ?: -1) in 10..14 || (gad?.total ?: -1) in 10..14 -> RiskLevel.ORANGE1
        sigDays.size in 3..6 || (wPanics.size == 1 && !avoided) || (phq?.total ?: -1) in 5..9 || (gad?.total ?: -1) in 5..9 -> RiskLevel.YELLOW
        else -> RiskLevel.GREEN
    }
    val advice = when (level) {
        RiskLevel.RED -> "请先保护自己的安全：点右上角「需要帮助」，或联系身边信任的人陪同。"
        RiskLevel.ORANGE2 -> "建议本周内到精神科或心理科门诊评估，可带上就诊摘要。"
        RiskLevel.ORANGE1 -> "建议两周内预约精神科或心理科门诊，可带上就诊摘要。"
        RiskLevel.YELLOW -> "接下来几天继续记录，留意变化。"
        RiskLevel.GREEN -> "目前记录未见明显困扰信号，继续保持记录。"
    }
    return RiskEval(
        level = level,
        signals = signals,
        sigDayCount = sigDays.size,
        recordDays = recDays.size,
        windowStart = wStart,
        windowEnd = wEnd,
        insufficient = recDays.size < 3,
        advice = advice,
    )
}

data class WindowMetrics(
    val windowDays: Int,
    val recordDays: Int,
    val recordRate: Double,
    val avgIntensity: Double?,
    val maxIntensity: Int?,
    val minIntensity: Int?,
    val topEmotions: List<Pair<String, Int>>,
    val significantDays: List<Long>,
    val dailyAvg: List<Pair<Long, Double?>>,
    val ma7: List<Pair<Long, Double?>>,
    val panicCount: Int,
    val panicAvgMinutes: Int?,
    val panicAvgPeak: Double?,
    val panicTopSituation: String?,
    val fearCount: Int,
    val fearMaxWorry: Int?,
    val fearAvoidedCount: Int,
    val phqTotal: Int?,
    val phqSeverity: String?,
    val phqChange: String?,
    val gadTotal: Int?,
    val gadSeverity: String?,
    val gadChange: String?,
    val medPlanned: Int?,
    val medTaken: Int?,
    val adherence: Double?,
    val missedCount: Int?,
    val missedReasons: String?,
    val planEvents: String?,
)

fun buildMetrics(
    moods: List<MoodEntity>,
    panics: List<PanicEntity>,
    fears: List<FearEntity>,
    assessments: List<AssessmentEntity>,
    medLogs: List<MedLogEntity>,
    plans: List<PlanEntity>,
    start: Long,
    end: Long,
): WindowMetrics {
    val s = startOfDay(start); val e = endOfDay(end)
    val windowDays = ((e - s + 1) / DAY_MS).toInt().coerceAtLeast(1)
    val wMoods = moods.filter { it.occurredAt in s..e }
    val wPanics = panics.filter { it.startedAt in s..e }
    val wFears = fears.filter { it.occurredAt in s..e }
    val formal = assessments.filter { !it.isExtra && it.takenAt in s..e }
    val rec = recordedDaySet(wMoods, wPanics)
    val sig = significantDaySet(wMoods, wPanics)

    val dailyAvg = (0 until windowDays).map { i ->
        val d = s + i * DAY_MS
        val dayMoods = wMoods.filter { startOfDay(it.occurredAt) == d }
        d to if (dayMoods.isEmpty()) null else dayMoods.map { it.intensity }.average()
    }
    val ma7 = dailyAvg.mapIndexed { idx, (d, _) ->
        val vals = (maxOf(0, idx - 6)..idx).mapNotNull { dailyAvg[it].second }
        d to if (vals.isEmpty()) null else vals.average()
    }
    val allIntensities = wMoods.map { it.intensity }
    val topEmotions = wMoods.groupingBy { it.emotion }.eachCount().entries
        .sortedByDescending { it.value }.take(5).map { it.key to it.value }

    // 只统计已结束的发作；未结束的记录没有结束时间，不能用窗口末尾去推算，否则平均时长会被放大到几百分钟
    val durations = wPanics.mapNotNull { p ->
        p.endedAt?.let { end -> ((end - p.startedAt).coerceAtLeast(0L)) / 60000.0 }
    }
    val avgMinutes = durations.takeIf { it.isNotEmpty() }?.average()?.let { avg ->
        if (avg <= 0.0) 0 else maxOf(1, Math.round(avg).toInt())
    }
    val peaks = wPanics.mapNotNull { it.peakIntensity }
    val topSituation = wPanics.mapNotNull { it.situation }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    fun latest(scale: String): AssessmentEntity? = formal.filter { it.scale == scale }.maxByOrNull { it.takenAt }
    fun prev(scale: String, before: Long): AssessmentEntity? =
        assessments.filter { it.scale == scale && !it.isExtra && it.takenAt < before }.maxByOrNull { it.takenAt }

    val phq = latest(ScaleBank.PHQ9); val gad = latest(ScaleBank.GAD7)
    val phqPrev = phq?.let { prev(ScaleBank.PHQ9, it.takenAt) }
    val gadPrev = gad?.let { prev(ScaleBank.GAD7, it.takenAt) }

    val wLogs = medLogs.filter { it.scheduledAt in s..e }
    val hasMeds = wLogs.isNotEmpty()
    val planned = wLogs.count { it.status != "pending" || true }
    val taken = wLogs.count { it.status == "taken" }
    val missedLogs = wLogs.filter { it.status == "missed" || it.status == "skipped" }
    val reasons = missedLogs.mapNotNull { it.reasonCode }.groupingBy { it }.eachCount()
        .entries.joinToString("、") { (code, n) ->
            (MISSED_REASONS.firstOrNull { it.first == code }?.second ?: code) + " $n 次"
        }.ifEmpty { null }
    val events = plans.filter { it.startDate in s..e }.sortedBy { it.startDate }
        .joinToString("；") { "${fmtDate(it.startDate)} ${changeLabel(it.changeType)}" }.ifEmpty { null }

    return WindowMetrics(
        windowDays = windowDays,
        recordDays = rec.size,
        recordRate = rec.size * 100.0 / windowDays,
        avgIntensity = allIntensities.takeIf { it.isNotEmpty() }?.average(),
        maxIntensity = allIntensities.maxOrNull(),
        minIntensity = allIntensities.minOrNull(),
        topEmotions = topEmotions,
        significantDays = sig.sorted(),
        dailyAvg = dailyAvg,
        ma7 = ma7,
        panicCount = wPanics.size,
        panicAvgMinutes = avgMinutes,
        panicAvgPeak = peaks.takeIf { it.isNotEmpty() }?.average(),
        panicTopSituation = topSituation,
        fearCount = wFears.size,
        fearMaxWorry = wFears.maxOfOrNull { it.worryLevel },
        fearAvoidedCount = wFears.count { it.avoided },
        phqTotal = phq?.total, phqSeverity = phq?.severity,
        phqChange = if (phq != null && phqPrev != null) ScaleBank.change(ScaleBank.PHQ9, phqPrev.total, phq.total) else null,
        gadTotal = gad?.total, gadSeverity = gad?.severity,
        gadChange = if (gad != null && gadPrev != null) ScaleBank.change(ScaleBank.GAD7, gadPrev.total, gad.total) else null,
        medPlanned = if (hasMeds) planned else null,
        medTaken = if (hasMeds) taken else null,
        adherence = if (hasMeds && planned > 0) taken * 100.0 / planned else null,
        missedCount = if (hasMeds) missedLogs.size else null,
        missedReasons = reasons,
        planEvents = events,
    )
}

fun changeLabel(type: String): String = when (type) {
    "start" -> "开始用药"
    "time_change" -> "调整时间"
    "dose_change" -> "剂量调整"
    "swap" -> "换药"
    "stop" -> "停用"
    else -> "方案变更"
}

fun buildNarrative(m: WindowMetrics): String {
    val parts = mutableListOf<String>()
    parts += "过去 ${m.windowDays} 天中，你有 ${m.recordDays} 天留下了记录（记录率 ${fmt1(m.recordRate)}%）。"
    if (m.avgIntensity != null) {
        var s1 = "情绪强度平均 ${fmt1(m.avgIntensity)} 分（0–10）"
        if (m.maxIntensity != null && m.minIntensity != null) s1 += "，最高 ${m.maxIntensity}、最低 ${m.minIntensity}"
        s1 += "。"
        if (m.topEmotions.isNotEmpty()) s1 += "出现较多的情绪是" + m.topEmotions.joinToString("、") { "${it.first}（${it.second} 次）" } + "。"
        parts += s1
    }
    parts += if (m.significantDays.isNotEmpty())
        "其中有 ${m.significantDays.size} 天达到显著困扰日。"
    else "期间未出现显著困扰日。"
    if (m.panicCount > 0) {
        var s1 = "记录了 ${m.panicCount} 次惊恐发作"
        m.panicAvgMinutes?.let { s1 += "，平均持续约 $it 分钟" }
        if (m.panicAvgMinutes == null) s1 += "（暂无已结束的持续时长记录）"
        m.panicTopSituation?.let { s1 += "，多发生在「$it」" }
        parts += "$s1。"
    }
    if (m.fearCount > 0) {
        parts += "记录了 ${m.fearCount} 件担心的事，最高担忧程度 ${m.fearMaxWorry ?: "-"} / 100，其中 ${m.fearAvoidedCount} 件伴有回避。"
    }
    if (m.phqTotal != null || m.gadTotal != null) {
        val sb = mutableListOf<String>()
        m.phqTotal?.let { sb += "PHQ-9 ${it} 分" + (m.phqChange?.let { c -> "（较上次${c}）" } ?: "") }
        m.gadTotal?.let { sb += "GAD-7 ${it} 分" + (m.gadChange?.let { c -> "（较上次${c}）" } ?: "") }
        parts += "最近一次自评：${sb.joinToString("；")}。"
    }
    if (m.medPlanned != null && m.medPlanned > 0) {
        parts += "用药计划 ${m.medPlanned} 次，已服用 ${m.medTaken ?: 0} 次，依从率 ${fmt1(m.adherence ?: 0.0)}%" +
            (m.missedReasons?.let { "，漏服或跳过 ${m.missedCount ?: 0} 次（$it）" } ?: "") + "。"
    }
    return parts.take(6).joinToString("")
}

fun intentionLabel(good: Boolean): String = if (good) "有意义的改善" else "有意义的加重"

// ---------- metrics <-> json ----------

fun WindowMetrics.toJson(): String {
    val o = JSONObject()
    o.put("windowDays", windowDays); o.put("recordDays", recordDays); o.put("recordRate", recordRate)
    o.put("avgIntensity", avgIntensity ?: JSONObject.NULL)
    o.put("maxIntensity", maxIntensity ?: JSONObject.NULL)
    o.put("minIntensity", minIntensity ?: JSONObject.NULL)
    o.put("topEmotions", JSONArray().apply { topEmotions.forEach { put(JSONArray().put(it.first).put(it.second)) } })
    o.put("significantDays", JSONArray().apply { significantDays.forEach { put(it) } })
    o.put("dailyAvg", JSONArray().apply { dailyAvg.forEach { put(JSONObject().put("d", it.first).put("v", it.second ?: JSONObject.NULL)) } })
    o.put("ma7", JSONArray().apply { ma7.forEach { put(JSONObject().put("d", it.first).put("v", it.second ?: JSONObject.NULL)) } })
    o.put("panicCount", panicCount); o.put("panicAvgMinutes", panicAvgMinutes ?: JSONObject.NULL)
    o.put("panicAvgPeak", panicAvgPeak ?: JSONObject.NULL); o.put("panicTopSituation", panicTopSituation ?: JSONObject.NULL)
    o.put("fearCount", fearCount); o.put("fearMaxWorry", fearMaxWorry ?: JSONObject.NULL); o.put("fearAvoidedCount", fearAvoidedCount)
    o.put("phqTotal", phqTotal ?: JSONObject.NULL); o.put("phqSeverity", phqSeverity ?: JSONObject.NULL); o.put("phqChange", phqChange ?: JSONObject.NULL)
    o.put("gadTotal", gadTotal ?: JSONObject.NULL); o.put("gadSeverity", gadSeverity ?: JSONObject.NULL); o.put("gadChange", gadChange ?: JSONObject.NULL)
    o.put("medPlanned", medPlanned ?: JSONObject.NULL); o.put("medTaken", medTaken ?: JSONObject.NULL)
    o.put("adherence", adherence ?: JSONObject.NULL); o.put("missedCount", missedCount ?: JSONObject.NULL)
    o.put("missedReasons", missedReasons ?: JSONObject.NULL); o.put("planEvents", planEvents ?: JSONObject.NULL)
    return o.toString()
}

fun parseMetrics(json: String): WindowMetrics {
    val o = JSONObject(json)
    fun optInt(k: String): Int? = if (o.isNull(k)) null else o.getInt(k)
    fun optDbl(k: String): Double? = if (o.isNull(k)) null else o.getDouble(k)
    fun optStr(k: String): String? = if (o.isNull(k)) null else o.getString(k)
    fun series(k: String): List<Pair<Long, Double?>> {
        val a = o.optJSONArray(k) ?: JSONArray()
        return (0 until a.length()).map { i ->
            val x = a.getJSONObject(i)
            x.getLong("d") to (if (x.isNull("v")) null else x.getDouble("v"))
        }
    }
    val te = mutableListOf<Pair<String, Int>>()
    o.optJSONArray("topEmotions")?.let { a ->
        for (i in 0 until a.length()) te += a.getJSONArray(i).getString(0) to a.getJSONArray(i).getInt(1)
    }
    val sd = mutableListOf<Long>()
    o.optJSONArray("significantDays")?.let { a -> for (i in 0 until a.length()) sd += a.getLong(i) }
    return WindowMetrics(
        windowDays = o.getInt("windowDays"), recordDays = o.getInt("recordDays"), recordRate = o.getDouble("recordRate"),
        avgIntensity = optDbl("avgIntensity"), maxIntensity = optInt("maxIntensity"), minIntensity = optInt("minIntensity"),
        topEmotions = te, significantDays = sd, dailyAvg = series("dailyAvg"), ma7 = series("ma7"),
        panicCount = o.getInt("panicCount"), panicAvgMinutes = optInt("panicAvgMinutes"),
        panicAvgPeak = optDbl("panicAvgPeak"), panicTopSituation = optStr("panicTopSituation"),
        fearCount = o.getInt("fearCount"), fearMaxWorry = optInt("fearMaxWorry"), fearAvoidedCount = o.getInt("fearAvoidedCount"),
        phqTotal = optInt("phqTotal"), phqSeverity = optStr("phqSeverity"), phqChange = optStr("phqChange"),
        gadTotal = optInt("gadTotal"), gadSeverity = optStr("gadSeverity"), gadChange = optStr("gadChange"),
        medPlanned = optInt("medPlanned"), medTaken = optInt("medTaken"), adherence = optDbl("adherence"),
        missedCount = optInt("missedCount"), missedReasons = optStr("missedReasons"), planEvents = optStr("planEvents"),
    )
}
