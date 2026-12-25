package com.xinji.mood.ui.screens

import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.BuildConfig
import com.xinji.mood.MainActivity
import com.xinji.mood.Notifications
import com.xinji.mood.data.DataTransfer
import com.xinji.mood.domain.Texts
import com.xinji.mood.domain.fmtDateTime
import com.xinji.mood.domain.parseList
import com.xinji.mood.domain.startOfDay
import com.xinji.mood.notify.Reminders
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.Chevron
import com.xinji.mood.ui.Field
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.MoodTheme
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SecondaryButton
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.THEME_KEY
import com.xinji.mood.ui.ThemePicker
import com.xinji.mood.ui.TimeField
import com.xinji.mood.ui.TimePickerDialog
import com.xinji.mood.ui.rememberResumeTick
import kotlinx.coroutines.launch

@Composable
fun MeScreen(vm: AppViewModel, go: (String) -> Unit) {
    val state by vm.state.collectAsState()
    var nick by remember(state.profile) { mutableStateOf(state.profile?.nickname ?: "") }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.profile?.nickname) {
        // 保存后昵称已更新：同步输入框内容（去掉首尾空格），避免与已保存值不一致
        nick = state.profile?.nickname ?: ""
    }
    PageColumn {
        SectionCard("称呼（选填）") {
            Text("用于就诊摘要和页眉，留空显示「我」。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Field("昵称", nick, { nick = it }, maxChars = 20) }
                TextButton(onClick = {
                    vm.setNickname(nick.trim())
                    // 保存后退出编辑状态：收起键盘并清除输入框焦点，输入框回到未聚焦样式
                    focus.clearFocus()
                    keyboard?.hide()
                    vm.say("已保存")
                }) { Text("保存", color = Slate) }
            }
        }
        ThemePicker(MoodTheme.from(state.settings[THEME_KEY])) { vm.setSetting(THEME_KEY, it.key) }
        SectionCard("功能与数据") {
            MenuRow("用药与服药记录", "用药方案、服药记录与提醒", "meds", go)
            MenuRow("提醒设置", "记录提醒、免打扰与权限自检", "reminders", go)
            MenuRow("数据导出与导入", "备份全部数据、恢复备份", "data", go)
            MenuRow("需要帮助", "热线与紧急情况", "help", go)
            MenuRow("关于与免责", "版本、声明与数据说明", "about", go)
        }
        Text("记录仅保存在本机，心迹不联网。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
    }
}

@Composable
private fun MenuRow(title: String, subtitle: String, route: String, go: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { go(route) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 13.sp, color = Muted)
        }
        Chevron()
    }
}

@Composable
fun RemindersScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    val enabled = state.settings["mood_reminder_on"] != "0"
    var pickTime by remember { mutableStateOf(false) }
    // 从系统设置页返回时刷新自检状态
    val resumeTick = rememberResumeTick()
    val am = ctx.getSystemService(AlarmManager::class.java)
    val exactOk = Build.VERSION.SDK_INT < 31 || (am?.canScheduleExactAlarms() ?: true)
    val pm = ctx.getSystemService(PowerManager::class.java)
    val batteryOk = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
    val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
    val notifGranted = nm?.areNotificationsEnabled() == true
    val blockedChannels = listOfNotNull(
        nm?.getNotificationChannel(Notifications.CH_RECORD),
        nm?.getNotificationChannel(Notifications.CH_MED),
    ).filter { it.importance == android.app.NotificationManager.IMPORTANCE_NONE }
    val fullScreenOk = Build.VERSION.SDK_INT < 34 || (nm?.canUseFullScreenIntent() ?: true)
    // 从系统设置返回后，按最新的「精确闹钟」权限重新排一次闹钟；否则刚授权时仍是旧的普通闹钟
    var diagTick by remember { mutableStateOf(0) }
    LaunchedEffect(resumeTick) {
        Reminders.rescheduleFromPrefs(ctx)
        diagTick += 1
    }
    val (schedCount, nextAt) = remember(resumeTick, diagTick, state.settings, state.plans) { Reminders.scheduledSummary(ctx) }
    val lastFired = remember(resumeTick, diagTick) { Reminders.lastFired(ctx) }
    val lastScheduled = remember(resumeTick, diagTick) { Reminders.lastScheduledAt(ctx) }
    val lastBoot = remember(resumeTick, diagTick) { Reminders.lastBootAt(ctx) }
    val lastDelay = remember(resumeTick, diagTick) { Reminders.lastDelayMs(ctx) }
    val activePlans = state.plans.filter { it.endDate == null && it.freqType != "prn" && it.changeType != "stop" }
    val mode by vm.reminderMode.collectAsState()
    var showMedName by remember { mutableStateOf(Reminders.showMedName(ctx)) }
    val pkgUri = Uri.parse("package:${ctx.packageName}")

    PageColumn {
        if (!notifGranted || blockedChannels.isNotEmpty()) {
            SectionCard("通知已关闭") {
                val affected = if (!notifGranted) "所有提醒" else blockedChannels.joinToString("、") { it.name }
                Text("${affected}无法显示，请在系统通知设置中开启。")
                SecondaryButton("打开通知设置", {
                    launchFirst(ctx, listOf(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                    ))
                })
            }
        }
        SectionCard("记录提醒") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("每天提醒我记录", fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
                    Text("默认 21:00，通知里不显示情绪或备注", fontSize = 13.sp, color = Muted)
                }
                Switch(checked = enabled, onCheckedChange = { vm.setSetting("mood_reminder_on", if (it) "1" else "0") })
            }
            if (enabled) {
                TimeField(
                    label = "提醒时间（点击选择）",
                    time = state.settings["mood_reminder_time"] ?: "21:00",
                    onClick = { pickTime = true },
                )
            }
            if (enabled && mode == "paused") {
                Text("已经暂停记录提醒：连续 7 天没有记录。还要保留这个提醒吗？", fontSize = 13.sp, color = Ink, lineHeight = 20.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("保留提醒", {
                        vm.setSetting("mood_reminder_ack", startOfDay(System.currentTimeMillis()).toString())
                        vm.say("已恢复记录提醒")
                    })
                    SecondaryButton("继续暂停", {})
                }
            } else if (enabled && mode == "every2") {
                Text("最近连续 3 天没有记录，已改为隔两天提醒一次；记录一次后恢复每天提醒。", fontSize = 13.sp, color = Slate, lineHeight = 20.sp)
            }
            Text("连续 3 天未记录时改为隔天提醒；连续 7 天未记录时暂停并询问你是否保留。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
        }

        SectionCard("服药提醒") {
            if (activePlans.isEmpty()) {
                Text("还没有在用药物方案；添加药物后会自动按方案时间提醒。", fontSize = 13.sp, color = Muted)
            } else {
                activePlans.forEach { p ->
                    val d = state.drugs.firstOrNull { it.id == p.drugId }?.name ?: "药物"
                    Text("$d：" + freqLabel(p.freqType, parseList(p.times)) + " · " + parseList(p.times).joinToString("、"), fontSize = 13.sp, color = Ink)
                }
                Text("服药提醒随方案自动生成；默认通知只显示「该服药啦」，不显示药名。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("通知里显示药名", fontSize = 14.sp, color = Ink)
                        Text("开启后锁屏通知上可能被他人看到药名", fontSize = 13.sp, color = Muted, lineHeight = 16.sp)
                    }
                    Switch(checked = showMedName, onCheckedChange = {
                        showMedName = it
                        Reminders.setShowMedName(ctx, it)
                        vm.syncReminders()
                    })
                }
            }
        }

        SectionCard("提醒自检") {
            Text("有些系统会限制后台提醒。如果到点没有收到提醒，请按下面逐项检查。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            Text(
                "已配置 $schedCount 个提醒；下次预计在：${nextAt?.let { fmtDateTime(it) } ?: "暂无"}",
                fontSize = 13.sp, color = Ink, lineHeight = 20.sp,
            )
            val lateNote = if (lastDelay >= 2 * 60_000L) "，比计划晚约 ${lastDelay / 60_000L} 分钟（被系统延迟）" else ""
            Text(
                "上次重新排定：${if (lastScheduled > 0) fmtDateTime(lastScheduled) else "尚未记录"}；" +
                    "最近一次收到闹钟广播：${lastFired?.let { fmtDateTime(it.first) + "（" + (if (it.second == "med") "服药提醒" else "记录提醒") + lateNote + "）" } ?: "尚未记录"}",
                fontSize = 13.sp, color = Muted, lineHeight = 20.sp,
            )
            if (lastBoot > 0) {
                Text("最近一次收到开机/系统时间变更：${fmtDateTime(lastBoot)}", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            }
            SelfCheckRow("通知权限", if (notifGranted) "已允许" else "未允许") {
                val ok = launchFirst(ctx, listOf(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                    Intent(Settings.ACTION_SETTINGS),
                ))
                if (!ok) vm.say("无法打开系统设置，请手动到系统设置中允许通知")
            }
            SelfCheckRow("精确闹钟", if (exactOk) "已允许" else "未允许（提醒可能延后）") {
                val intents = mutableListOf<Intent>()
                if (Build.VERSION.SDK_INT >= 31) {
                    intents += Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
                }
                intents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                intents += Intent(Settings.ACTION_SETTINGS)
                if (!launchFirst(ctx, intents)) vm.say("无法打开系统设置，请手动到「设置 → 应用 → 特殊应用权限 → 闹钟和提醒」中允许")
            }
            SelfCheckRow("电池优化（不限制后台）", if (batteryOk) "已允许" else "未允许，建议设为不限制") {
                val intents = listOf(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                    Intent(Settings.ACTION_SETTINGS),
                )
                if (!launchFirst(ctx, intents)) vm.say("无法打开电池优化设置，请手动到系统设置中设置")
            }
            SelfCheckRow("后台耗电管理（允许后台耗电）", "需设为「允许后台耗电」") {
                // vivo 的「后台耗电管理」页面有签名权限，第三方应用不能直接打开；打开系统设置并提示路径
                val intents = listOf(
                    Intent().setClassName("com.iqoo.powersaving", "com.iqoo.powersaving.activity.ExcessivePowerManagerActivity"),
                    Intent(Settings.ACTION_SETTINGS),
                )
                val ok = launchFirst(ctx, intents)
                vm.say(
                    if (ok) "请到「设置 → 电池 → 后台耗电管理」把「心迹」设为「允许后台耗电」"
                    else "请手动到「设置 → 电池 → 后台耗电管理」中把「心迹」设为「允许后台耗电」"
                )
            }
            SelfCheckRow("自启动（重启后自动恢复提醒）", "需在系统设置中允许") {
                val intents = listOf(
                    Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    Intent().setClassName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                    Intent().setClassName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                    Intent(Settings.ACTION_SETTINGS),
                )
                if (!launchFirst(ctx, intents)) vm.say("无法打开自启动设置，请手动到「设置 → 应用与权限 → 权限管理 → 自启动」中允许「心迹」")
            }
            SelfCheckRow("全屏提醒（闹钟样式弹出）", if (fullScreenOk) "已允许" else "未允许，只会在通知栏提醒") {
                val intents = mutableListOf<Intent>()
                if (Build.VERSION.SDK_INT >= 34) {
                    intents += Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri)
                }
                intents += Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                intents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                if (!launchFirst(ctx, intents)) vm.say("无法打开系统设置，请手动允许「全屏通知」")
            }
            SelfCheckRow("悬浮通知 / 锁屏显示 / 铃声", "需在系统通知设置中开启") {
                val intents = listOf(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                    Intent(Settings.ACTION_SETTINGS),
                )
                if (!launchFirst(ctx, intents)) vm.say("无法打开系统设置，请手动到通知设置中开启悬浮通知、锁屏显示与铃声")
            }
            Text("响铃和亮屏提醒需要通知、精确闹钟和全屏提醒权限。", fontSize = 13.sp, color = Ink)
            if (Build.MANUFACTURER.equals("vivo", true) || Build.BRAND.equals("iQOO", true)) {
                Text("在「设置 → 电池 → 后台耗电管理」允许心迹后台耗电，并开启自启动。可在最近任务里锁定心迹。", fontSize = 13.sp, color = Muted)
            }
            Text("未收到提醒 · 检查自启动权限和后台限制。强制停止或清理后，请重新打开心迹以恢复提醒。", color = Muted, fontSize = 13.sp)
            Text("提醒延迟 · 检查是否允许后台耗电。", color = Muted, fontSize = 13.sp)
            Text("没有弹窗 · 检查通知权限、悬浮通知、锁屏显示和铃声。", color = Muted, fontSize = 13.sp)
        }
    }

    if (pickTime) {
        TimePickerDialog(
            title = "选择提醒时间",
            initial = state.settings["mood_reminder_time"] ?: "21:00",
            onDismiss = { pickTime = false },
            onConfirm = { picked ->
                pickTime = false
                vm.setSetting("mood_reminder_time", picked)
                vm.say("已保存提醒时间：$picked")
            },
        )
    }
}

/** 逐个尝试打开系统设置页，避免某个厂商 ROM 没有对应页面时「点了没反应」。 */
private fun launchFirst(ctx: android.content.Context, intents: List<Intent>): Boolean {
    for (intent in intents) {
        try {
            ctx.startActivity(intent)
            return true
        } catch (_: Exception) {
        }
    }
    return false
}

@Composable
private fun SelfCheckRow(label: String, status: String, onFix: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
        Text(status, fontSize = 13.sp, color = if (status.startsWith("已")) Muted else Slate)
        if (onFix != null) {
            TextButton(onClick = onFix) { Text("去设置", color = Slate, fontSize = 13.sp) }
        }
    }
}

@Composable
fun DataScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastExport = state.settings["last_export_at"]?.toLongOrNull() ?: 0L
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var restartMsg by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearDone by remember { mutableStateOf(false) }
    var clearedBackup by remember { mutableStateOf<String?>(null) }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val r = DataTransfer.export(ctx, uri)
                busy = false
                r.onSuccess { ts -> vm.say("已导出整库（${fmtDateTime(ts)}）。请自行妥善保管该文件。") }
                    .onFailure { e -> vm.say(e.message ?: "导出失败") }
            }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val r = DataTransfer.inspect(ctx, uri)
                busy = false
                r.onSuccess { p -> preview = p; pendingUri = uri }
                    .onFailure { e -> vm.say(e.message ?: "文件无法读取") }
            }
        }
    }

    PageColumn {
        SectionCard("备份全部数据") {
            Text("将所有记录和设置保存为 .xinji 文件。", fontSize = 13.sp, color = Ink, lineHeight = 20.sp)
            Text(Texts.EXPORT_HINT, fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            if (lastExport > 0) Text("上次导出：${fmtDateTime(lastExport)}", fontSize = 13.sp, color = Muted)
            PrimaryButton(if (busy) "正在处理…" else "导出整库", {
                if (!busy) createLauncher.launch(DataTransfer.suggestedName())
            }, enabled = !busy)
        }
        SectionCard("恢复备份") {
            Text("恢复会覆盖本机全部数据，且不可撤销。文件损坏或版本不符时，本机数据保持不变。", fontSize = 13.sp, color = Ink, lineHeight = 20.sp)
            SecondaryButton("选择备份文件", {
                if (!busy) openLauncher.launch(arrayOf("*/*"))
            }, enabled = !busy)
        }
        SectionCard("重新开始（清空记录）") {
            Text("清空所有已录入的记录：心情、惊恐发作、担心的事、自评、报告、思维记录、自助练习、就诊摘要，以及今天以前的历史服药记录。", fontSize = 13.sp, color = Ink, lineHeight = 20.sp)
            Text("保留：药物与服药方案（每天的服药时间、剂量）、今天的服药时点与确认结果、记录提醒时间与通知设置、昵称。清空前会自动备份整库到本机应用目录。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
            SecondaryButton("清空所有记录", {
                if (!busy) confirmClear = true
            }, enabled = !busy)
        }
        Text("本应用不联网、没有云端备份；卸载或清除应用数据前请先导出整库。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { preview = null; pendingUri = null },
            title = { Text("确认恢复备份？") },
            text = { Text("文件内容：$p\n\n导入将覆盖本机现有全部数据，且不可撤销。", lineHeight = 21.sp) },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingUri
                    preview = null; pendingUri = null
                    if (uri != null) {
                        busy = true
                        scope.launch {
                            val r = DataTransfer.import(ctx, uri)
                            busy = false
                            r.onSuccess { msg -> restartMsg = msg }
                                .onFailure { e -> vm.say(e.message ?: "导入失败") }
                        }
                    }
                }) { Text("覆盖并恢复", color = com.xinji.mood.ui.WarnRed) }
            },
            dismissButton = { TextButton(onClick = { preview = null; pendingUri = null }) { Text("取消", color = Muted) } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("确认清空所有记录？") },
            text = {
                Text(
                    "此操作不可撤销。\n\n将清除：心情、惊恐发作、担心的事、自评、报告、思维记录、自助练习、就诊摘要，以及今天以前的历史服药记录。\n" +
                        "将保留：药物与服药方案（每天的服药时间）、今天的服药时点与确认结果、提醒与通知设置、昵称。\n\n" +
                        "清空前会自动备份整库到本机；如果还想另存一份到手机外，请先取消并点「导出整库」。",
                    lineHeight = 21.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    busy = true
                    vm.clearAllRecords { backup ->
                        busy = false
                        clearedBackup = backup
                        clearDone = backup != null
                    }
                }) { Text("确认清空", color = com.xinji.mood.ui.WarnRed) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消", color = Muted) } },
        )
    }

    if (clearDone) {
        AlertDialog(
            onDismissRequest = { clearDone = false },
            title = { Text("已清空记录") },
            text = {
                Text(
                    "所有记录已清除（今天的服药时点与确认结果保留），药物、服药时间与提醒设置已保留，可以重新开始记录了。" +
                        "\n\n清空前备份已保存到：\n$clearedBackup",
                    lineHeight = 21.sp,
                )
            },
            confirmButton = { TextButton(onClick = { clearDone = false }) { Text("知道了", color = Slate) } },
        )
    }

    restartMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("导入完成") },
            text = { Text(msg + "\n重新打开应用后生效。") },
            confirmButton = {
                TextButton(onClick = {
                    restartMsg = null
                    val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(intent)
                    (ctx as? Activity)?.finish()
                }) { Text("重新打开", color = Slate) }
            },
        )
    }
}

@Composable
fun AboutScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    PageColumn {
        SectionCard("心迹") {
            Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", fontSize = 13.sp, color = Muted)
            Text("情绪与焦虑自助记录工具，仅用于个人记录与自我观察。", fontSize = 14.sp, color = Ink, lineHeight = 22.sp)
        }
        SectionCard("重要声明") {
            Text("· 本应用不是医疗器械，不提供诊断、治疗或用药建议。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 自评量表与风险提示均为参考信息，不构成诊断意见；如有明显困扰，请及时前往精神科或心理科就诊。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 任何用药调整请先咨询处方医生。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 危机时请拨打心理援助热线 ${Texts.HOTLINE}，紧急情况拨打 120 或 110。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
        }
        SectionCard("数据与隐私") {
            Text("· 所有记录只保存在这台手机的应用私有目录，心迹没有联网权限。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 系统自动云备份与设备迁移已关闭；换机或卸载前请在「我的 → 数据」导出整库。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 整库导出文件是未加密的数据库副本，请放在你自己信任的位置。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
            Text("· 量表条目采用公开发表的标准中文版，练习内容为公开通用技术整理，随安装包内置。", fontSize = 13.sp, color = Ink, lineHeight = 21.sp)
        }
        SectionCard("开源组件") {
            Text("AndroidX / Jetpack Compose / Room / Navigation，均按 Apache License 2.0 使用。", fontSize = 13.sp, color = Muted, lineHeight = 20.sp)
        }
    }
}
