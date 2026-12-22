package com.xinji.mood.domain

import com.xinji.mood.data.AssessmentEntity
import com.xinji.mood.data.DrugEntity
import com.xinji.mood.data.FearEntity
import com.xinji.mood.data.MedLogEntity
import com.xinji.mood.data.MoodEntity
import com.xinji.mood.data.PanicEntity
import com.xinji.mood.data.PlanEntity

data class SummarySection(val heading: String, val lines: List<String>)

data class SummaryDoc(
    val greeting: String,
    val periodLine: String,
    val sections: List<SummarySection>,
    val footer: String,
    val generatedAt: Long,
)

fun buildSummaryDoc(
    nickname: String,
    doctorNote: String,
    windowStart: Long,
    windowEnd: Long,
    includeNote: Boolean,
    includeFear: Boolean,
    includeMedName: Boolean,
    moods: List<MoodEntity>,
    panics: List<PanicEntity>,
    fears: List<FearEntity>,
    assessments: List<AssessmentEntity>,
    medLogs: List<MedLogEntity>,
    plans: List<PlanEntity>,
    drugs: List<DrugEntity>,
    now: Long,
): SummaryDoc {
    val s = startOfDay(windowStart); val e = endOfDay(windowEnd)
    val m = buildMetrics(moods, panics, fears, assessments, medLogs, plans, s, e)
    val wMoods = moods.filter { it.occurredAt in s..e }
    val wFears = fears.filter { it.occurredAt in s..e }
    val drugMap = drugs.associateBy { it.id }
    val sections = mutableListOf<SummarySection>()

    val greeting = "称呼：${nickname.ifBlank { "我" }}"
    val periodLine = "记录期：${fmtDateFull(s)} – ${fmtDateFull(e)}（共 ${m.windowDays} 天，其中 ${m.recordDays} 天有记录）"

    // 主诉式概述
    val narrative = buildNarrative(m)
    val overview = mutableListOf<String>()
    overview += narrative
    if (m.recordDays < 3) overview += Texts.INSUFFICIENT
    if (doctorNote.isNotBlank()) overview += "给医生的话：${doctorNote.trim()}"
    sections += SummarySection("一、概述", overview)

    // 情绪与情绪趋势
    val emotionLines = mutableListOf<String>()
    m.avgIntensity?.let { emotionLines += "情绪强度平均 ${fmt1(it)} / 10；最高 ${m.maxIntensity ?: "-"}，最低 ${m.minIntensity ?: "-"}。" }
    if (m.topEmotions.isNotEmpty()) emotionLines += "出现较多的情绪：" + m.topEmotions.joinToString("、") { "${it.first} ${it.second} 次" }
    emotionLines += "达到显著困扰日（当日有负性情绪且强度 ≥6，或有惊恐发作）：${m.significantDays.size} 天" +
        if (m.significantDays.isNotEmpty()) "（" + m.significantDays.take(14).joinToString("、") { fmtDate(it) } + "）" else ""
    if (includeNote) {
        val notes = wMoods.filter { it.note.isNotBlank() }.sortedByDescending { it.occurredAt }.take(6)
        if (notes.isNotEmpty()) {
            emotionLines += "自述备注摘录："
            notes.forEach { n ->
                emotionLines += "· ${fmtDate(n.occurredAt)}（${n.emotion} ${n.intensity}/10）：${n.note.trim().take(80)}" + if (n.note.length > 80) "…" else ""
            }
        }
    }
    sections += SummarySection("二、情绪与症状趋势", emotionLines)

    // 量表
    if (m.phqTotal != null || m.gadTotal != null) {
        val lines = mutableListOf<String>()
        m.phqTotal?.let { lines += "PHQ-9 抑郁自评：$it / 27 分 —— ${m.phqSeverity ?: ""}" + (m.phqChange?.let { c -> "；较上次 $c" } ?: "") }
        m.gadTotal?.let { lines += "GAD-7 焦虑自评：$it / 21 分 —— ${m.gadSeverity ?: ""}" + (m.gadChange?.let { c -> "；较上次 $c" } ?: "") }
        lines += "量表为自评结果，不能用于诊断；得分由用户本人填写。"
        sections += SummarySection("三、自评量表", lines)
    } else {
        sections += SummarySection("三、自评量表", listOf("本期未做 PHQ-9 / GAD-7 自评。"))
    }

    // 惊恐
    if (m.panicCount > 0) {
        val lines = mutableListOf<String>()
        val panicParts = mutableListOf<String>()
        panicParts += "惊恐发作 ${m.panicCount} 次"
        m.panicAvgMinutes?.let { panicParts += "平均持续约 $it 分钟" }
        m.panicAvgPeak?.let { panicParts += "平均峰值强度 ${fmt1(it)} / 10" }
        lines += panicParts.joinToString("；") + "。"
        if (m.panicAvgMinutes == null) lines += "（已结束的发作中还没有可统计的持续时间。）"
        m.panicTopSituation?.let { lines += "最常见情境：$it。" }
        sections += SummarySection("四、惊恐发作", lines)
    }

    // 恐惧/担心
    if (m.fearCount > 0) {
        val lines = mutableListOf<String>()
        lines += "记录了 ${m.fearCount} 件担心的事；最高担忧程度 ${m.fearMaxWorry ?: "-"} / 100；${m.fearAvoidedCount} 件伴有回避。"
        if (includeFear) {
            wFears.sortedByDescending { it.occurredAt }.take(5).forEach { f ->
                lines += "· ${fmtDate(f.occurredAt)}：${f.description.trim().take(60)}（担忧 ${f.worryLevel}/100${if (f.avoided) "，有回避" else ""}）"
            }
        }
        sections += SummarySection("五、担心与回避", lines)
    }

    // 用药
    val activePlans = plans.filter { it.endDate == null && it.changeType != "stop" }
    if (m.medPlanned != null || activePlans.isNotEmpty()) {
        val lines = mutableListOf<String>()
        if (m.medPlanned != null && m.medPlanned > 0) {
            lines += "计划服用 ${m.medPlanned} 次，实际服用 ${m.medTaken ?: 0} 次，依从率 ${fmt1(m.adherence ?: 0.0)}%。"
            lines += "漏服或跳过 ${m.missedCount ?: 0} 次" + (m.missedReasons?.let { "，记录的原因：$it" } ?: "") + "。"
        } else if (m.medPlanned == 0) {
            lines += "本期没有应服计划。"
        }
        if (activePlans.isNotEmpty()) {
            lines += "当前用药方案："
            activePlans.forEachIndexed { idx, p ->
                val rawName = drugMap[p.drugId]?.name ?: "未命名药物"
                val name = if (includeMedName) rawName else "药物 ${idx + 1}"
                val freq = when (p.freqType) {
                    "daily_n" -> "每日 ${parseList(p.times).size} 次"
                    "daily" -> "每日一次"
                    "weekly" -> "每周一次"
                    "prn" -> "按需"
                    else -> p.freqType
                }
                val times = parseList(p.times).takeIf { it.isNotEmpty() }?.joinToString("、")?.let { "（$it）" } ?: ""
                val doseText = fmtDose(p.doseMg, p.doseUnit).ifBlank { "剂量未填" }
                lines += "· $name  $doseText  $freq$times  开始于 ${fmtDate(p.startDate)}"
            }
        }
        m.planEvents?.let { lines += "本期方案变化：$it。" }
        lines += Texts.MED_ADVICE
        sections += SummarySection("六、用药与服药", lines)
    }

    return SummaryDoc(
        greeting = greeting,
        periodLine = periodLine,
        sections = sections,
        footer = "${Texts.SUMMARY_FOOTER} 生成时间：${fmtDateTime(now)}",
        generatedAt = now,
    )
}
