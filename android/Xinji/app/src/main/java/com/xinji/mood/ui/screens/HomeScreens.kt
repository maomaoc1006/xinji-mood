package com.xinji.mood.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.MISSED_REASONS
import com.xinji.mood.domain.SELF_HELP
import com.xinji.mood.domain.Texts
import com.xinji.mood.domain.evalRisk
import com.xinji.mood.domain.fmtDate
import com.xinji.mood.domain.suggest
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.EmptyHint
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.RiskBadge
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.rememberResumeTick
import com.xinji.mood.ui.SelectChip
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.Mist
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.WarnOrange
import com.xinji.mood.ui.riskColor

fun openDial(context: android.content.Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (_: Exception) {
    }
}

@Composable
fun SkipReasonDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("漏服或跳过的原因") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("记录原因只是帮你和医生看清情况，不是责备。", fontSize = 13.sp, color = Muted)
                MISSED_REASONS.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (code, label) ->
                            SelectChip(label, selected == code, { selected = code })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selected?.let(onPick) },
                enabled = selected != null,
            ) { Text("确定", color = Slate) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = Muted) } },
    )
}

@Composable
fun FirstRunScreen(vm: AppViewModel) {
    Box(Modifier.fillMaxSize().background(Mist).statusBarsPadding().padding(28.dp)) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("心迹", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(10.dp))
            Text("情绪与焦虑自助记录", fontSize = 15.sp, color = Muted)
            Spacer(Modifier.height(34.dp))
            Text(
                Texts.FIRST_RUN,
                fontSize = 15.sp, color = Ink, lineHeight = 24.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "本应用不联网、不提供自动备份；所有内容仅供参考，不构成医疗建议。",
                fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(36.dp))
            PrimaryButton("知道了", { vm.finishFirstRun() })
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, go: (String) -> Unit) {
    val state by vm.state.collectAsState()
    val todayLogs by vm.todayLogs.collectAsState()
    val ctx = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val hasReminders = state.settings["mood_reminder_on"] != "0" ||
        state.plans.any { it.endDate == null && it.freqType != "prn" && it.changeType != "stop" }
    LaunchedEffect(hasReminders) {
        if (hasReminders && Build.VERSION.SDK_INT >= 33) {
            val prefs = ctx.getSharedPreferences("reminder_prefs", android.content.Context.MODE_PRIVATE)
            if (!prefs.getBoolean("notification_prompted", false)) {
                prefs.edit().putBoolean("notification_prompted", true).apply()
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
    val resumeTick = rememberResumeTick()
    LaunchedEffect(resumeTick) { vm.refreshToday() }

    val risk = remember(resumeTick, state.moods, state.panics, state.fears, state.assessments) {
        evalRisk(state.moods, state.panics, state.fears, state.assessments, System.currentTimeMillis())
    }
    val suggestions = remember(state.moods, state.panics, state.practices, risk.level) {
        suggest(
            latestMood = state.moods.firstOrNull(),
            lastPanicAt = state.panics.firstOrNull()?.startedAt,
            practices = state.practices, level = risk.level, now = System.currentTimeMillis(),
        )
    }
    var skipId by remember { mutableStateOf<Long?>(null) }
    val activePlans = state.plans.filter { it.endDate == null && it.changeType != "stop" }
    val showMeds = (activePlans.isNotEmpty() || todayLogs.any { it.status != "pending" }) && state.settings["first_run_done"] == "1"

    PageColumn {
        // 1. status card
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!risk.insufficient || risk.level.isOrangePlus) RiskBadge(risk.level)
                Spacer(Modifier.width(10.dp))
                Text("过去 14 天", fontSize = 13.sp, color = Muted)
            }
            Text(
                if (risk.insufficient && !risk.level.isOrangePlus) "记录还不足 3 天，先多记几天，结论仅供参考。" else risk.advice,
                fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium, lineHeight = 22.sp,
            )
            if (risk.signals.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    risk.signals.forEach { s -> Text("· $s", fontSize = 13.sp, color = Muted, lineHeight = 19.sp) }
                }
            } else if (risk.recordDays > 0) {
                Text("近期记录里没有看到需要就医提示的信号。", fontSize = 13.sp, color = Muted)
            }
            if (risk.level.isOrangePlus) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp), color = riskColor(risk.level).copy(alpha = 0.12f),
                        modifier = Modifier.weight(1f).clickable { go("reports") },
                    ) {
                        Text("看最近报告", Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, color = riskColor(risk.level), fontSize = 14.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp), color = riskColor(risk.level).copy(alpha = 0.12f),
                        modifier = Modifier.weight(1f).clickable { go("summary") },
                    ) {
                        Text("就诊摘要", Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, color = riskColor(risk.level), fontSize = 14.sp)
                    }
                }
            }
        }

        // 2. quick actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTile("记心情", "今天的情绪", Modifier.weight(1f)) { go("mood_new") }
            QuickTile("正在发作", "极简三键", Modifier.weight(1f), accent = WarnOrange) { go("panic_active") }
            QuickTile("担心的事", "记下来", Modifier.weight(1f)) { go("fear_new") }
        }

        // 3. today's meds
        if (showMeds) {
            SectionCard("今日服药") {
                val planMap = state.plans.associateBy { it.id }
                val drugMap = state.drugs.associateBy { it.id }
                // 已确认的记录按当时的药物和剂量展示
                val activeLogs = todayLogs.filter { log ->
                    val plan = planMap[log.planVersionId]
                    plan != null && (log.status != "pending" || (plan.endDate == null && plan.changeType != "stop"))
                }.sortedBy { it.scheduledAt }
                if (activeLogs.isEmpty()) {
                    Text("今天没有待服用的计划，或尚未到时间。", fontSize = 13.sp, color = Muted)
                }
                activeLogs.forEach { log ->
                    val plan = planMap[log.planVersionId]
                    val drug = plan?.let { drugMap[it.drugId] }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${drug?.name ?: "药物"}  " + (plan?.let { com.xinji.mood.domain.fmtDose(it.doseMg, it.doseUnit) } ?: ""),
                                fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "${com.xinji.mood.domain.fmtTime(log.scheduledAt)} · " + when (log.status) {
                                    "taken" -> "已服用"
                                    "skipped" -> "已跳过"
                                    "missed" -> "漏服（未确认）"
                                    else -> "待确认"
                                },
                                fontSize = 12.sp, color = Muted,
                            )
                        }
                        when (log.status) {
                            "pending" -> {
                                TextButton(onClick = { vm.takeLog(log.id) }) { Text("已服用", color = Slate, fontSize = 13.sp) }
                                TextButton(onClick = { skipId = log.id }) { Text("跳过", color = Muted, fontSize = 13.sp) }
                            }
                            "missed", "skipped" -> TextButton(onClick = { vm.takeLog(log.id) }) { Text("补记已服", color = Slate, fontSize = 13.sp) }
                        }
                    }
                }
                TextButton(onClick = { go("meds") }) { Text("管理用药与方案", color = Slate, fontSize = 13.sp) }
                Text(Texts.MED_ADVICE, fontSize = 12.sp, color = Muted)
            }
        }

        // 4. suggestions
        if (!risk.level.isOrangePlus) {
            SectionCard("现在可以试试") {
                if (suggestions.isEmpty()) {
                    Text("还没有足够的记录来给出推荐，先去记一条吧。", fontSize = 13.sp, color = Muted)
                }
                suggestions.forEach { s ->
                    val route = if (s.contentId == "thought_record") "thought/0" else "practice/${s.contentId}"
                    val title = if (s.contentId == "thought_record") "思维记录表"
                    else SELF_HELP.firstOrNull { it.id == s.contentId }?.title ?: s.contentId
                    Row(
                        Modifier.fillMaxWidth().clickable { go(route) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
                            Text(s.reason, fontSize = 12.sp, color = Muted)
                        }
                        Text("去练习 ›", fontSize = 13.sp, color = Slate)
                    }
                }
            }
        } else {
            SectionCard {
                Text("当前建议优先安排就医评估，这一阶段不推送自助训练。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            }
        }

        // 5. todos
        SectionCard("待完成") {
            val formal = state.assessments.filter { !it.isExtra }
            val lastPhq = formal.filter { it.scale == "PHQ9" }.maxByOrNull { it.takenAt }
            val lastGad = formal.filter { it.scale == "GAD7" }.maxByOrNull { it.takenAt }
            val now = System.currentTimeMillis()
            val phqDue = lastPhq == null || now - lastPhq.takenAt >= 14 * DAY_MS
            val gadDue = lastGad == null || now - lastGad.takenAt >= 14 * DAY_MS
            if (phqDue) {
                TodoRow("PHQ-9 自评", if (lastPhq == null) "还没有做过基线自评" else "距上次已超过 14 天") { go("assess_run/PHQ9") }
            }
            if (gadDue) {
                TodoRow("GAD-7 自评", if (lastGad == null) "还没有做过基线自评" else "距上次已超过 14 天") { go("assess_run/GAD7") }
            }
            val latestReport = state.reports.firstOrNull()
            val reportDone = latestReport == null || state.settings["last_report_seen"] == latestReport.id.toString()
            if (latestReport != null && !reportDone) {
                TodoRow(
                    "最近报告",
                    "${fmtDate(latestReport.windowStart)}–${fmtDate(latestReport.windowEnd)} · ${com.xinji.mood.domain.levelOf(latestReport.level).shortLabel}",
                ) { go("report/${latestReport.id}") }
            }
            if (!phqDue && !gadDue && reportDone) {
                Text("两周内的自评已完成。继续记录，等这一期结束后会自动生成报告。", fontSize = 13.sp, color = Muted)
            }
        }
    }

    skipId?.let { id ->
        SkipReasonDialog(onPick = { code -> vm.skipLog(id, code, null); skipId = null }, onDismiss = { skipId = null })
    }
}

@Composable
private fun QuickTile(label: String, hint: String, modifier: Modifier = Modifier, accent: Color = Slate, onClick: () -> Unit) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = Color.White, onClick = onClick) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 12.dp)) {
            Text(label, fontSize = 15.sp, color = accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(hint, fontSize = 11.sp, color = Muted)
        }
    }
}

@Composable
private fun TodoRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = Muted)
        }
        Text("去完成 ›", fontSize = 13.sp, color = Slate)
    }
}

@Composable
fun HelpScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    PageColumn {
        SectionCard {
            Text(Texts.CRISIS_HEAD, fontSize = 16.sp, color = Ink, lineHeight = 24.sp)
            Text("你可以按下面的顺序，选择现在做得到的一件事。", fontSize = 13.sp, color = Muted)
        }
        PrimaryButton("有伤害自己的念头", { go("crisis"); vm.markSelfHarm() })
        Surface(
            shape = RoundedCornerShape(12.dp), color = Color.White,
            modifier = Modifier.fillMaxWidth().clickable { go("panic_active") },
        ) {
            Text("我正在惊恐发作", Modifier.padding(14.dp), color = Ink, fontSize = 15.sp)
        }
        Surface(
            shape = RoundedCornerShape(12.dp), color = Color.White,
            modifier = Modifier.fillMaxWidth().clickable { go("crisis") },
        ) {
            Text("查看心理援助热线", Modifier.padding(14.dp), color = Ink, fontSize = 15.sp)
        }
        Text("如果你现在并不想联系谁，也可以先做一次慢呼吸，再决定下一步。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
    }
}

@Composable
fun CrisisScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().background(Mist).padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(Texts.CRISIS_HEAD, fontSize = 20.sp, color = Ink, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp)
        Text(Texts.CRISIS_TIP, fontSize = 15.sp, color = Ink, lineHeight = 24.sp)
        Surface(
            shape = RoundedCornerShape(16.dp), color = Color.White,
            modifier = Modifier.fillMaxWidth().clickable { openDial(ctx, Texts.HOTLINE) },
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("全国心理援助热线", fontSize = 13.sp, color = Muted)
                Text(Texts.HOTLINE, fontSize = 40.sp, color = Slate, fontWeight = FontWeight.Bold)
                Text("点击号码，通过系统拨号盘拨打", fontSize = 12.sp, color = Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(12.dp), color = Color.White,
                modifier = Modifier.weight(1f).clickable { openDial(ctx, "120") },
            ) { Text("拨打 120", Modifier.padding(vertical = 14.dp), textAlign = TextAlign.Center, color = Ink, fontSize = 15.sp) }
            Surface(
                shape = RoundedCornerShape(12.dp), color = Color.White,
                modifier = Modifier.weight(1f).clickable { openDial(ctx, "110") },
            ) { Text("拨打 110", Modifier.padding(vertical = 14.dp), textAlign = TextAlign.Center, color = Ink, fontSize = 15.sp) }
        }
        Text(Texts.HOTLINE_FALLBACK, fontSize = 13.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        Text("本应用不会自动拨号、发送短信或通知任何人；是否拨出由你在系统拨号盘中决定。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = back, modifier = Modifier.fillMaxWidth()) { Text("返回", color = Slate, fontSize = 16.sp) }
    }
}
