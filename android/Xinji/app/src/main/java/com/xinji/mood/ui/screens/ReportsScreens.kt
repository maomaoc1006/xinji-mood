package com.xinji.mood.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.data.ReportEntity
import com.xinji.mood.domain.RiskLevel
import com.xinji.mood.domain.ScaleBank
import com.xinji.mood.domain.Texts
import com.xinji.mood.domain.fmt1
import com.xinji.mood.domain.fmtDate
import com.xinji.mood.domain.fmtDateFull
import com.xinji.mood.domain.fmtDateTime
import com.xinji.mood.domain.levelOf
import com.xinji.mood.domain.parseList
import com.xinji.mood.domain.parseMetrics
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.ConfirmDialog
import com.xinji.mood.ui.EmptyHint
import com.xinji.mood.ui.InfoRow
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.LineChart
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.RiskBadge
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.SelectChip
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.WarnRed
import com.xinji.mood.ui.riskColor

private fun adviceFor(level: RiskLevel): String = when (level) {
    RiskLevel.RED -> "请先保护自己的安全：点「需要帮助」，或联系身边信任的人陪同。"
    RiskLevel.ORANGE2 -> "建议本周内到精神科或心理科门诊评估，可带上就诊摘要。"
    RiskLevel.ORANGE1 -> "建议两周内预约精神科或心理科门诊，可带上就诊摘要。"
    RiskLevel.YELLOW -> "接下来几天继续记录，留意变化。"
    RiskLevel.GREEN -> "目前记录未见明显困扰信号，继续保持记录。"
}

private fun reportTitle(kind: String): String = if (kind == "biweekly") "半月报" else "30 天报告"

@Composable
fun ReportsScreen(vm: AppViewModel, go: (String) -> Unit) {
    val state by vm.state.collectAsState()
    var busy by remember { mutableStateOf(false) }
    PageColumn {
        SectionCard("自评量表") {
            Text("每 14 天做一次即可；结果只作为参考，不能用于诊断。", fontSize = 13.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ScaleTile("PHQ-9", "抑郁自评 · 9 题", Modifier.weight(1f)) { go("assess_run/PHQ9") }
                ScaleTile("GAD-7", "焦虑自评 · 7 题", Modifier.weight(1f)) { go("assess_run/GAD7") }
            }
        }
        SectionCard("周期报告") {
            Text("以首次记录日为起点，每满 14 天自动生成一期半月报；也可以随时生成最近 30 天的报告，不会覆盖周期报告。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            PrimaryButton(if (busy) "正在生成…" else "生成最近 30 天报告", {
                if (!busy) {
                    busy = true
                    vm.generateManual30 { r -> busy = false; go("report/${r.id}") }
                }
            }, enabled = !busy)
        }
        if (state.reports.isEmpty()) {
            EmptyHint("还没有报告。\n记录满 14 天后会自动生成第一期半月报。")
        }
        state.reports.forEach { r ->
            SectionCard(modifier = Modifier.clickable { go("report/${r.id}") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(reportTitle(r.kind), fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    val level = levelOf(r.level)
                    val days = remember(r.metrics) {
                        runCatching { org.json.JSONObject(r.metrics).optInt("recordDays") }.getOrDefault(0)
                    }
                    if (level.isOrangePlus || days >= 3) {
                        RiskBadge(level)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("›", fontSize = 18.sp, color = Muted)
                }
                Text("${fmtDate(r.windowStart)} – ${fmtDate(r.windowEnd)} · 生成于 ${fmtDateTime(r.generatedAt)}", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun ScaleTile(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = com.xinji.mood.ui.PaleBlue.copy(alpha = 0.6f), onClick = onClick) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 10.dp)) {
            Text(title, fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = Muted)
        }
    }
}

@Composable
fun ReportDetailScreen(vm: AppViewModel, reportId: Long, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val report: ReportEntity? = remember(reportId, state.reports) { state.reports.firstOrNull { it.id == reportId } }
    if (report == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("报告不存在或已删除", color = Muted) }
        return
    }
    val m = remember(report.metrics) { parseMetrics(report.metrics) }
    val signals = remember(report.signals) { parseList(report.signals) }
    val level = remember(report.level) { levelOf(report.level) }
    val insufficient = m.recordDays < 3
    var askDelete by remember { mutableStateOf(false) }
    // 打开这份报告即视为完成了首页「待完成」里的「最近报告」
    LaunchedEffect(report.id) { vm.markReportSeen(report.id) }

    PageColumn {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reportTitle(report.kind), fontSize = 18.sp, color = Ink, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                if (!insufficient || level.isOrangePlus) RiskBadge(level)
            }
            Text("${fmtDateFull(report.windowStart)} – ${fmtDateFull(report.windowEnd)}", fontSize = 13.sp, color = Muted)
            if (report.kind == "manual30") Text("等级依据最近 14 天的记录", fontSize = 12.sp, color = Muted)
            if (insufficient && !level.isOrangePlus) {
                Text(Texts.INSUFFICIENT, fontSize = 13.sp, color = Muted)
            } else {
                Text(adviceFor(level), fontSize = 15.sp, color = riskColor(level), fontWeight = FontWeight.Medium, lineHeight = 22.sp)
            }
            if (signals.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    signals.forEach { Text("· $it", fontSize = 12.sp, color = Muted, lineHeight = 18.sp) }
                }
            }
        }

        SectionCard("这段记录说了什么") {
            Text(report.narrative, fontSize = 15.sp, color = Ink, lineHeight = 25.sp)
        }

        SectionCard("情绪强度趋势") {
            LineChart(m.dailyAvg, m.ma7)
            InfoRow("记录天数", "${m.recordDays} / ${m.windowDays} 天（${fmt1(m.recordRate)}%）")
            InfoRow("日均强度", m.avgIntensity?.let { "${fmt1(it)} / 10" } ?: "—")
            InfoRow("最高 / 最低", if (m.maxIntensity != null) "${m.maxIntensity} / ${m.minIntensity}" else "—")
            InfoRow("显著困扰日", "${m.significantDays.size} 天")
            if (m.topEmotions.isNotEmpty()) {
                InfoRow("常见情绪", m.topEmotions.joinToString("、") { "${it.first}×${it.second}" })
            }
        }

        if (m.panicCount > 0 || m.fearCount > 0) {
            SectionCard("惊恐与担心") {
                if (m.panicCount > 0) {
                    InfoRow("惊恐发作", "${m.panicCount} 次")
                    m.panicAvgMinutes?.let { InfoRow("平均时长", "约 $it 分钟") }
                    m.panicAvgPeak?.let { InfoRow("平均峰值强度", "${fmt1(it)} / 10") }
                    m.panicTopSituation?.let { InfoRow("最常见情境", it) }
                }
                if (m.fearCount > 0) {
                    InfoRow("担心的事", "${m.fearCount} 件")
                    m.fearMaxWorry?.let { InfoRow("最高担忧程度", "$it / 100") }
                    InfoRow("伴回避", "${m.fearAvoidedCount} 件")
                }
            }
        }

        if (m.phqTotal != null || m.gadTotal != null) {
            SectionCard("自评量表") {
                m.phqTotal?.let {
                    InfoRow("PHQ-9", "$it 分 · ${m.phqSeverity ?: ""}")
                    m.phqChange?.let { c -> InfoRow("较上次", c) }
                }
                m.gadTotal?.let {
                    InfoRow("GAD-7", "$it 分 · ${m.gadSeverity ?: ""}")
                    m.gadChange?.let { c -> InfoRow("较上次", c) }
                }
                Text("自评量表不能用于诊断，结果供你与医生参考。", fontSize = 12.sp, color = Muted)
            }
        }

        if (m.medPlanned != null) {
            SectionCard("用药") {
                if (m.medPlanned == 0) {
                    Text("本期内没有应服计划。", fontSize = 13.sp, color = Muted)
                } else {
                    InfoRow("计划次数", "${m.medPlanned} 次")
                    InfoRow("已服用", "${m.medTaken ?: 0} 次")
                    InfoRow("依从率", "${fmt1(m.adherence ?: 0.0)}%")
                    InfoRow("漏服 / 跳过", "${m.missedCount ?: 0} 次")
                    m.missedReasons?.let { InfoRow("原因", it) }
                }
                m.planEvents?.let { InfoRow("方案变化", it) }
                Text(Texts.MED_ADVICE, fontSize = 12.sp, color = Muted)
            }
        }

        PrimaryButton("生成就诊摘要", { go("summary") })
        TextButton(onClick = { askDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Text("删除这份报告", color = WarnRed, fontSize = 14.sp)
        }
        Text(
            "本报告由你的自述记录自动汇总，不含诊断意见；生成于 ${fmtDateTime(report.generatedAt)}。",
            fontSize = 11.sp, color = Muted, lineHeight = 17.sp,
        )
    }
    if (askDelete) {
        ConfirmDialog(
            title = "删除这份报告？",
            text = "删除后无法恢复。原始记录会保留。",
            okText = "删除",
            onOk = { askDelete = false; vm.deleteReport(report.id, back) },
            onDismiss = { askDelete = false },
        )
    }
}

private val OPTION_SHORT = listOf("完全不会", "好几天", "一半以上", "几乎每天")

@Composable
fun AssessRunScreen(vm: AppViewModel, scale: String, go: (String) -> Unit, back: () -> Unit) {
    val items = ScaleBank.items(scale)
    var answers by remember(scale) { mutableStateOf(List(items.size) { -1 }) }
    var danger by remember { mutableStateOf(false) }
    var pendingId by remember { mutableStateOf(0L) }
    var dangerReason by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    PageColumn {
        SectionCard {
            Text(ScaleBank.label(scale), fontSize = 18.sp, color = Ink, fontWeight = FontWeight.Bold)
            Text(ScaleBank.INSTRUCTION + "，请为每一项选择最符合的频率。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            Text("答案只保存在这台手机上；结果不用于诊断。", fontSize = 12.sp, color = Muted)
        }
        items.forEachIndexed { idx, item ->
            SectionCard {
                Text("${idx + 1}. $item", fontSize = 15.sp, color = Ink, lineHeight = 23.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OPTION_SHORT.forEachIndexed { score, label ->
                        SelectChip(label, answers[idx] == score, {
                            val copy = answers.toMutableList(); copy[idx] = score; answers = copy
                        }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        PrimaryButton(if (submitting) "正在计算…" else "提交自评", {
            if (answers.any { it < 0 }) {
                vm.say("还有题目没有选择")
            } else if (!submitting) {
                submitting = true
                pendingId = 0
                val item9Hit = scale == ScaleBank.PHQ9 && answers[8] >= 1
                val total = answers.sum()
                val needsSupport = item9Hit || ScaleBank.redLine(scale, total)
                if (needsSupport) {
                    dangerReason = if (item9Hit) {
                        "你刚才在第 9 题选择了「有不如死掉或用某种方式伤害自己的念头」这一项。"
                    } else {
                        "这次自评的总分达到了较高水平（$total 分）。"
                    }
                    danger = true
                }
                vm.submitAssessment(
                    scale, answers,
                    done = { a ->
                        submitting = false
                        if (needsSupport) pendingId = a.id else go("assess_result/${a.id}")
                    },
                    onError = { submitting = false },
                )
            }
        }, enabled = !submitting)
        Text(if (submitting) "正在保存答案…" else "提交后可以立即看到总分与逐条得分。", fontSize = 12.sp, color = Muted)
    }

    if (danger) {
        val id = pendingId
        AlertDialog(
            onDismissRequest = { },
            title = { Text("先停一下") },
            text = {
                Text(dangerReason + "\n\n" + Texts.CRISIS_HEAD + "\n\n" + Texts.CRISIS_TIP, lineHeight = 22.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    danger = false; pendingId = 0
                    // 先进入结果页，再打开求助页；从求助页返回时能回到结果页
                    if (id != 0L) go("assess_result/$id")
                    go("crisis")
                }) {
                    Text("需要帮助", color = WarnRed)
                }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = {
                    danger = false
                    pendingId = 0
                    if (id != 0L) go("assess_result/$id")
                }) {
                    Text(if (id != 0L) "查看结果" else if (submitting) "正在保存…" else "返回重试", color = Muted)
                }
            },
        )
    }
}

@Composable
fun AssessResultScreen(vm: AppViewModel, assessmentId: Long, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val a = remember(assessmentId, state.assessments) { state.assessments.firstOrNull { it.id == assessmentId } }
    if (a == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("结果不存在", color = Muted) }
        return
    }
    val items = ScaleBank.items(a.scale)
    val answers = remember(a.answers) { parseList(a.answers).map { it.toIntOrNull() ?: 0 } }
    val prev = remember(a.id, state.assessments) {
        state.assessments.filter { it.scale == a.scale && !it.isExtra && it.id != a.id && it.takenAt < a.takenAt }.maxByOrNull { it.takenAt }
    }
    val danger = (a.item9 ?: 0) >= 1 || ScaleBank.redLine(a.scale, a.total)

    PageColumn {
        if (danger) {
            SectionCard {
                Text(Texts.CRISIS_HEAD, fontSize = 16.sp, color = WarnRed, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
                Text("如果你现在有伤害自己的念头，请先联系专业人员或身边信任的人。", fontSize = 13.sp, color = Ink)
                TextButton(onClick = { go("crisis") }) { Text("需要帮助 ›", color = WarnRed) }
            }
        }
        SectionCard {
            Text(ScaleBank.label(a.scale) + " 自评结果", fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${a.total}", fontSize = 46.sp, color = Slate, fontWeight = FontWeight.Bold)
                Text(" / ${ScaleBank.maxScore(a.scale)} 分", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(a.severity, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium, lineHeight = 22.sp)
            if (a.isExtra) Text("这是 14 天内的额外测评，不替代当期的正式结果。", fontSize = 12.sp, color = Muted)
            Text("测量时间：${fmtDateTime(a.takenAt)}", fontSize = 12.sp, color = Muted)
            Text(Texts.SCALE_DISCLAIMER, fontSize = 13.sp, color = Muted, lineHeight = 19.sp)
        }
        if (prev != null) {
            SectionCard("与上一次正式测评相比") {
                InfoRow("上次（${fmtDate(prev.takenAt)}）", "${prev.total} 分")
                InfoRow("本次", "${a.total} 分")
                InfoRow("变化", ScaleBank.change(a.scale, prev.total, a.total))
                Text("只呈现分数差异，不解释原因。", fontSize = 12.sp, color = Muted)
            }
        }
        SectionCard("逐条得分") {
            items.forEachIndexed { i, q ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    Text("${i + 1}. $q", fontSize = 13.sp, color = Ink, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    val v = answers.getOrNull(i) ?: 0
                    Text("$v", fontSize = 13.sp, color = Slate, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        PrimaryButton("生成就诊摘要", { go("summary") })
        Text("记录与结果仅保存在本机；需要带给医生时，可以在就诊摘要里选「导出 PDF」。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
    }
}
