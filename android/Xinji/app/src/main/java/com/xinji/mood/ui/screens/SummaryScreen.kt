package com.xinji.mood.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.data.MedLogEntity
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.SummaryDoc
import com.xinji.mood.domain.SummaryPdf
import com.xinji.mood.domain.Texts
import com.xinji.mood.domain.buildSummaryDoc
import com.xinji.mood.domain.endOfDay
import com.xinji.mood.domain.joinList
import com.xinji.mood.domain.startOfDay
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.Field
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.SelectChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SummarySwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private data class PendingSummary(
    val doc: SummaryDoc,
    val start: Long,
    val end: Long,
    val toggles: String,
    val note: String,
)

@Composable
fun SummaryScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    var windowDays by rememberSaveable { mutableStateOf(30) }
    var includeNote by rememberSaveable { mutableStateOf(true) }
    var includeFear by rememberSaveable { mutableStateOf(true) }
    var includeMedName by rememberSaveable { mutableStateOf(true) }
    var doctorNote by remember { mutableStateOf(state.settings["doctor_note"] ?: "") }
    var medLogs by remember(windowDays, state.plans) { mutableStateOf<List<MedLogEntity>?>(null) }

    val now = remember(windowDays) { System.currentTimeMillis() }
    val end = remember(now) { endOfDay(now) }
    val start = remember(now, windowDays) { startOfDay(now) - (windowDays - 1) * DAY_MS }

    LaunchedEffect(windowDays, state.plans) {
        medLogs = vm.loadMedLogs(start, end)
    }

    val doc = remember(
        start, end, doctorNote, includeNote, includeFear, includeMedName,
        state.profile, state.moods, state.panics, state.fears, state.assessments, medLogs, state.plans, state.drugs,
    ) {
        buildSummaryDoc(
            nickname = state.profile?.nickname ?: "",
            doctorNote = doctorNote,
            windowStart = start, windowEnd = end,
            includeNote = includeNote, includeFear = includeFear, includeMedName = includeMedName,
            moods = state.moods, panics = state.panics, fears = state.fears,
            assessments = state.assessments, medLogs = medLogs.orEmpty(), plans = state.plans, drugs = state.drugs,
            now = now,
        )
    }

    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<PendingSummary?>(null) }
    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val request = pending
        if (uri == null || request == null) {
            if (uri != null) vm.say("页面已重新加载，请重新导出")
            pending = null
        } else {
            val snapshot = request.doc
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val out = ctx.contentResolver.openOutputStream(uri) ?: error("无法写入所选位置")
                        out.use { SummaryPdf.write(it, snapshot) }
                    }
                    val content = snapshot.sections.joinToString("\n") { it.heading + "\n" + it.lines.joinToString("\n") }
                    vm.recordSummary(request.start, request.end, request.toggles, "${snapshot.greeting}\n${snapshot.periodLine}\n$content")
                    vm.setSetting("doctor_note", request.note)
                    vm.markLatestReportSeen()
                    vm.say("已导出 PDF")
                } catch (e: Exception) {
                    vm.say("导出失败：${e.message ?: "无法写入所选位置"}")
                } finally {
                    pending = null
                }
            }
        }
    }

    PageColumn {
        SectionCard("时间范围") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(14, 30, 60, 90).forEach { d ->
                    SelectChip("$d 天", windowDays == d, { windowDays = d })
                }
            }
            Text("默认最近 30 天；生成后可随时调整范围重新导出。", fontSize = 12.sp, color = Muted)
        }
        SectionCard("隐私开关") {
            SummarySwitchRow("包含自由文本备注", includeNote) { includeNote = it }
            SummarySwitchRow("包含担心事件的具体描述", includeFear) { includeFear = it }
            SummarySwitchRow("包含药物名称", includeMedName) { includeMedName = it }
            Text("开关只控制对应字段。请在导出前检查昵称、备注和给医生的话中是否含有不想分享的信息。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
        }
        SectionCard("给医生的话（选填，≤300 字）") {
            Field("这次就诊你最想让医生知道的（最多 300 字）", doctorNote, { doctorNote = it }, singleLine = false, maxChars = 300)
            Text("${doctorNote.length}/300", fontSize = 11.sp, color = Muted, modifier = Modifier.fillMaxWidth())
        }

        SectionCard("预览") {
            Text(doc.greeting, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.SemiBold)
            Text(doc.periodLine, fontSize = 13.sp, color = Muted)
            doc.sections.forEach { sec ->
                Text(sec.heading, fontSize = 14.sp, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                sec.lines.forEach { line -> Text(line, fontSize = 13.sp, color = Ink, lineHeight = 21.sp) }
            }
            Text(doc.footer, fontSize = 11.sp, color = Muted, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp))
        }

        PrimaryButton("导出 PDF", {
            val toggles = joinList(listOf("note=$includeNote", "fear=$includeFear", "medName=$includeMedName"))
            pending = PendingSummary(doc, start, end, toggles, doctorNote)
            val name = "心迹-就诊摘要-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now)) + ".pdf"
            try {
                createLauncher.launch(name)
            } catch (e: Exception) {
                pending = null
                vm.say("无法打开文件选择器")
            }
        }, enabled = medLogs != null && pending == null)
        Text(Texts.SUMMARY_FOOTER + " 导出前请确认已关闭不想让医生看到的内容。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
    }
}
