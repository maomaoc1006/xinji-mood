package com.xinji.mood.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.data.FearEntity
import com.xinji.mood.data.MoodEntity
import com.xinji.mood.data.PanicEntity
import com.xinji.mood.domain.BODY_SENSATIONS
import com.xinji.mood.domain.CONTEXT_TAGS
import com.xinji.mood.domain.DAY_MS
import com.xinji.mood.domain.EMOTIONS
import com.xinji.mood.domain.PANIC_SITUATIONS
import com.xinji.mood.domain.PANIC_SYMPTOMS
import com.xinji.mood.domain.fmtClock
import com.xinji.mood.domain.fmtDate
import com.xinji.mood.domain.fmtDateTime
import com.xinji.mood.domain.fmtTime
import com.xinji.mood.domain.joinList
import com.xinji.mood.domain.parseList
import com.xinji.mood.domain.startOfDay
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.ChipRow
import com.xinji.mood.ui.ConfirmDialog
import com.xinji.mood.ui.EmptyHint
import com.xinji.mood.ui.Field
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.LabeledSlider
import com.xinji.mood.ui.Mist
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.SelectChip
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.WarnOrange
import com.xinji.mood.ui.WarnRed
import kotlinx.coroutines.delay

@Composable
fun RecordsScreen(vm: AppViewModel, go: (String) -> Unit) {
    val state by vm.state.collectAsState()
    var filter by rememberSaveable { mutableStateOf("all") }
    val items = remember(state.moods, state.panics, state.fears, filter) {
        val list = mutableListOf<Pair<Long, Any>>()
        if (filter == "all" || filter == "mood") state.moods.forEach { list += it.occurredAt to it }
        if (filter == "all" || filter == "panic") state.panics.forEach { list += it.startedAt to it }
        if (filter == "all" || filter == "fear") state.fears.forEach { list += it.occurredAt to it }
        list.sortedByDescending { it.first }
    }
    PageColumn {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("全部", filter == "all", { filter = "all" })
            SelectChip("情绪", filter == "mood", { filter = "mood" })
            SelectChip("惊恐", filter == "panic", { filter = "panic" })
            SelectChip("担心", filter == "fear", { filter = "fear" })
        }
        if (items.isEmpty()) {
            EmptyHint("还没有记录。\n回到「今天」页，点「记心情」开始。")
        }
        items.forEach { (_, item) ->
            when (item) {
                is MoodEntity -> SectionCard(
                    modifier = Modifier.clickable { go("mood_new?editId=${item.id}") },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.emotion, fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.padding(start = 8.dp))
                        Text("强度 ${item.intensity}/10", fontSize = 13.sp, color = Slate)
                        Spacer(Modifier.weight(1f))
                        Text(fmtDateTime(item.occurredAt), fontSize = 12.sp, color = Muted)
                    }
                    if (item.note.isNotBlank()) {
                        Text(item.note.take(60) + if (item.note.length > 60) "…" else "", fontSize = 13.sp, color = Muted)
                    }
                    val tags = listOfNotNull(
                        if (item.isBackfill) "补记" else null,
                        parseList(item.contexts).take(2).takeIf { it.isNotEmpty() }?.joinToString("·"),
                    )
                    if (tags.isNotEmpty()) Text(tags.joinToString("  "), fontSize = 11.sp, color = Muted)
                }
                is PanicEntity -> SectionCard(modifier = Modifier.clickable { go("panic_fill?panicId=${item.id}&minimal=0") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("惊恐发作", fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                        if (item.isMinimal) Text("  简版", fontSize = 12.sp, color = Muted)
                        Spacer(Modifier.weight(1f))
                        Text(fmtDateTime(item.startedAt), fontSize = 12.sp, color = Muted)
                    }
                    val dur = item.endedAt?.let { "${((it - item.startedAt) / 60000).coerceAtLeast(1)} 分钟" } ?: "未结束记录"
                    Text(
                        listOfNotNull(dur, item.situation, item.peakIntensity?.let { "峰值 $it/10" }).joinToString(" · "),
                        fontSize = 13.sp, color = Muted,
                    )
                }
                is FearEntity -> SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("担心的事", fontSize = 15.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(fmtDateTime(item.occurredAt), fontSize = 12.sp, color = Muted)
                    }
                    Text(item.description, fontSize = 14.sp, color = Ink)
                    Text(
                        "担忧 ${item.worryLevel}/100" + (if (item.avoided) " · 有回避" else " · 未回避"),
                        fontSize = 12.sp, color = Muted,
                    )
                }
            }
        }
    }
}

@Composable
fun MoodEntryScreen(vm: AppViewModel, editId: Long, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val existing = remember(editId, state.moods) { state.moods.firstOrNull { it.id == editId } }
    var step by rememberSaveable(editId) { mutableStateOf(1) }
    var emotion by rememberSaveable(editId) { mutableStateOf(existing?.emotion) }
    var intensity by rememberSaveable(editId) { mutableStateOf(existing?.intensity ?: 5) }
    var offset by rememberSaveable(editId) { mutableStateOf(0) }
    var energyOn by rememberSaveable(editId) { mutableStateOf(existing?.energy != null) }
    var energy by rememberSaveable(editId) { mutableStateOf(existing?.energy ?: 5) }
    var sleepHours by rememberSaveable(editId) { mutableStateOf(existing?.sleepHours?.toString() ?: "") }
    var sleepQuality by rememberSaveable(editId) { mutableStateOf(existing?.sleepQuality) }
    var body by remember { mutableStateOf(parseList(existing?.body)) }
    var customBody by remember { mutableStateOf("") }
    var contexts by remember { mutableStateOf(parseList(existing?.contexts)) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var showDelete by remember { mutableStateOf(false) }

    PageColumn {
        Text(
            if (existing == null) "第 ${step} 步 / 共 2 步" else "编辑记录",
            fontSize = 12.sp, color = Muted,
        )
        if (step == 1) {
            SectionCard("此刻的主要情绪（必选）") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EMOTIONS.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { e ->
                                SelectChip(e, emotion == e, { emotion = e }, modifier = Modifier.weight(1f).let { m -> m })
                            }
                        }
                    }
                }
            }
            SectionCard {
                LabeledSlider("情绪强度（0 很轻 – 10 很强）", intensity, { intensity = it })
            }
            if (existing == null) {
                SectionCard("这件事发生在") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("今天", "昨天", "前天", "3天前", "4天前", "5天前", "6天前").forEachIndexed { i, label ->
                            SelectChip(label, offset == i, { offset = i })
                        }
                    }
                }
            }
            PrimaryButton("下一步", {
                if (emotion == null) vm.say("先选一个主要情绪") else step = 2
            })
        }

        if (step == 2) {
            SectionCard("更多选项（都可以不填）") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("精力", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { energyOn = !energyOn }) { Text(if (energyOn) "不填" else "＋ 记录", color = Slate, fontSize = 13.sp) }
                }
                if (energyOn) Slider(value = energy.toFloat(), onValueChange = { energy = it.toInt() }, valueRange = 0f..10f, steps = 9)
                Text("睡眠", fontSize = 14.sp, color = Ink)
                Field("睡了几个小时（选填）", sleepHours, { v -> if (v.all { it.isDigit() || it == '.' } && v.length <= 4) sleepHours = v }, "例如 7.5")
                Text("睡眠质量（选填，1 很差 – 5 很好）", fontSize = 13.sp, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { q ->
                        SelectChip("$q", sleepQuality == q, { sleepQuality = if (sleepQuality == q) null else q })
                    }
                }
            }
            SectionCard("身体感受（选填）") {
                ChipRow(BODY_SENSATIONS + body.filter { it !in BODY_SENSATIONS }, body.toSet()) { item ->
                    body = if (item in body) body - item else body + item
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Field("自定义感受", customBody, { customBody = it }, maxChars = 12) }
                    TextButton(onClick = {
                        val c = customBody.trim()
                        if (c.isNotEmpty() && c !in body) body = body + c
                        customBody = ""
                    }) { Text("添加", color = Slate) }
                }
            }
            SectionCard("当时的情境标签（选填）") {
                ChipRow(CONTEXT_TAGS, contexts.toSet()) { item ->
                    contexts = if (item in contexts) contexts - item else contexts + item
                }
            }
            SectionCard("备注（选填）") {
                Field("发生了什么、在想什么（≤1000 字）", note, { note = it }, singleLine = false, maxChars = 1000)
                if (note.isNotEmpty()) Text("${note.length}/1000", fontSize = 11.sp, color = Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
            }
            PrimaryButton("保存这条记录", {
                val e = emotion
                if (e == null) {
                    vm.say("先选一个主要情绪")
                } else {
                    val now = System.currentTimeMillis()
                    val occurred = if (offset == 0 || existing != null) {
                        existing?.occurredAt ?: now
                    } else startOfDay(now - offset * DAY_MS) + 21 * 3600_000L
                    val m = MoodEntity(
                        id = existing?.id ?: 0L,
                        occurredAt = occurred,
                        emotion = e,
                        intensity = intensity,
                        energy = if (energyOn) energy else null,
                        sleepHours = sleepHours.toFloatOrNull(),
                        sleepQuality = sleepQuality,
                        body = joinList(body),
                        contexts = joinList(contexts),
                        note = note.trim(),
                        isBackfill = existing?.isBackfill ?: (offset > 0),
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    )
                    vm.saveMood(m) { back() }
                }
            })
            if (existing != null) {
                TextButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("删除这条记录", color = Color(0xFFB3403A), fontSize = 14.sp)
                }
            }
        }
    }
    if (showDelete) {
        ConfirmDialog(
            title = "删除这条记录？",
            text = "删除后无法恢复，相关报告与摘要中的数字会在再次打开时重新计算。",
            okText = "删除",
            onOk = { showDelete = false; vm.deleteMood(editId) { back() } },
            onDismiss = { showDelete = false },
        )
    }
}

@Composable
fun PanicActiveScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    var panicId by rememberSaveable { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var showBreath by remember { mutableStateOf(false) }
    var crisisDismissed by rememberSaveable { mutableStateOf(false) }
    var showCrisisCard by remember { mutableStateOf(false) }
    var showExit by remember { mutableStateOf(false) }

    // 按返回键不直接退出：避免误触后留下一条永远「未结束」的惊恐记录
    BackHandler { showExit = true }

    LaunchedEffect(Unit) {
        if (panicId == 0L) vm.startPanic { id -> panicId = id }
    }
    LaunchedEffect(panicId) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val startedAt = state.panics.firstOrNull { it.id == panicId }?.startedAt ?: now
    val elapsed = (now - startedAt).coerceAtLeast(0)

    LaunchedEffect(elapsed > 20 * 60_000L) {
        if (elapsed > 20 * 60_000L && !crisisDismissed) showCrisisCard = true
    }

    Column(
        Modifier.fillMaxSize().background(Mist).statusBarsPadding().navigationBarsPadding().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("正在发作 · 你不需要做任何决定", fontSize = 15.sp, color = Muted)
        Text(fmtClock(elapsed), fontSize = 54.sp, color = Ink, fontWeight = FontWeight.Bold)
        Text("先把注意力放在呼吸上，能跟着做多少就做多少。", fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        PrimaryButton("呼吸引导", { showBreath = true })
        Button(
            onClick = { go("crisis") },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = WarnOrange),
        ) { Text("需要帮助", fontSize = 15.sp) }
        Button(
            onClick = { go("panic_fill?panicId=$panicId&minimal=1") },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Slate, contentColor = Color.White),
        ) { Text("结束记录", fontSize = 15.sp) }
        Text("结束后可以补全经过，也可以全部跳过直接存为「简版」。", fontSize = 12.sp, color = Muted, textAlign = TextAlign.Center)
    }

    if (showBreath) {
        AlertDialog(
            onDismissRequest = { showBreath = false },
            title = { Text("跟着做：4-7-8 呼吸") },
            text = {
                Text("吸气 4 秒 → 轻轻屏息 7 秒 → 慢慢呼气 8 秒。\n重复 4 轮；如果头晕或不舒服，就回到自然呼吸，不用勉强。", lineHeight = 22.sp)
            },
            confirmButton = { TextButton(onClick = { showBreath = false }) { Text("继续记录", color = Slate) } },
        )
    }
    if (showExit) {
        AlertDialog(
            onDismissRequest = { showExit = false },
            title = { Text("这次发作还没结束") },
            text = { Text("可以继续留在计时页面。如果刚才是误点进来的，也可以直接丢弃，不会留下记录。") },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        showExit = false
                        val id = panicId
                        if (id == 0L) back() else vm.deletePanic(id) { back() }
                    }) { Text("丢弃这次记录", color = WarnRed) }
                    TextButton(onClick = {
                        showExit = false
                        go("panic_fill?panicId=$panicId&minimal=1")
                    }) { Text("结束并记录", color = Slate) }
                }
            },
            dismissButton = { TextButton(onClick = { showExit = false }) { Text("继续记录", color = Muted) } },
        )
    }
    if (showCrisisCard) {
        AlertDialog(
            onDismissRequest = { showCrisisCard = false },
            title = { Text("已经 20 分钟了") },
            text = { Text("发作持续得比较久。如果这是你第一次遇到，或你感到难以独自撑住，可以看看下面的求助方式。") },
            confirmButton = { TextButton(onClick = { showCrisisCard = false; go("crisis") }) { Text("需要帮助", color = WarnOrange) } },
            dismissButton = { TextButton(onClick = { crisisDismissed = true; showCrisisCard = false }) { Text("继续记录", color = Muted) } },
        )
    }
}

@Composable
fun PanicFillScreen(vm: AppViewModel, panicId: Long, minimalInit: Boolean, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val p = remember(panicId, state.panics) { state.panics.firstOrNull { it.id == panicId } }
    if (p == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("正在读取记录…", color = Muted) }
        return
    }
    val fresh = p.endedAt == null
    var peakOn by remember { mutableStateOf(p.peakIntensity != null) }
    var peak by remember { mutableStateOf(p.peakIntensity ?: 5) }
    var symptoms by remember { mutableStateOf(parseList(p.symptoms)) }
    var situation by remember { mutableStateOf(p.situation) }
    var trigger by remember { mutableStateOf(p.trigger ?: "") }
    var thought by remember { mutableStateOf(p.thought ?: "") }
    var copingUsed by remember { mutableStateOf(p.copingUsed) }
    var copingEffect by remember { mutableStateOf(p.copingEffect ?: 3) }
    var tookMed by remember { mutableStateOf(p.tookMed) }
    var recovery by remember { mutableStateOf(p.recoveryMinutes?.toString() ?: "") }
    var touched by remember { mutableStateOf(!fresh) }
    var showDelete by remember { mutableStateOf(false) }

    PageColumn {
        SectionCard("发作经过") {
            Text(
                "${fmtDateTime(p.startedAt)} – " + (p.endedAt?.let { fmtTime(it) } ?: "现在") ,
                fontSize = 13.sp, color = Muted,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("峰值强度", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { peakOn = !peakOn; touched = true }) { Text(if (peakOn) "不填" else "＋ 记录", color = Slate, fontSize = 13.sp) }
            }
            if (peakOn) Slider(value = peak.toFloat(), onValueChange = { peak = it.toInt(); touched = true }, valueRange = 0f..10f, steps = 9)
        }
        SectionCard("当时出现的情况（选填）") {
            ChipRow(PANIC_SYMPTOMS, symptoms.toSet()) { item ->
                touched = true
                symptoms = if (item in symptoms) symptoms - item else symptoms + item
            }
        }
        SectionCard("发生情境（选填）") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PANIC_SITUATIONS.forEach { s ->
                    SelectChip(s, situation == s, { situation = if (situation == s) null else s; touched = true })
                }
            }
            Field("诱因（选填）", trigger, { trigger = it; touched = true }, maxChars = 200)
            Field("当时脑子里在想什么（选填）", thought, { thought = it; touched = true }, singleLine = false, maxChars = 500)
        }
        SectionCard("应对与恢复（选填）") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("用了应对方法？", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                SelectChip("是", copingUsed == true, { copingUsed = true; touched = true })
                Spacer(Modifier.padding(start = 6.dp))
                SelectChip("否", copingUsed == false, { copingUsed = false; touched = true })
            }
            if (copingUsed == true) LabeledSlider("应对方法的效果（0 无效 – 10 很有效）", copingEffect, { copingEffect = it; touched = true })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当时服用了药物？", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                SelectChip("是", tookMed == true, { tookMed = true; touched = true })
                Spacer(Modifier.padding(start = 6.dp))
                SelectChip("否", tookMed == false, { tookMed = false; touched = true })
            }
            Field("事后恢复用了多久（分钟，选填）", recovery, { v -> if (v.all { it.isDigit() } && v.length <= 4) { recovery = v; touched = true } }, maxChars = 4)
        }
        PrimaryButton("保存", {
            val now = System.currentTimeMillis()
            val updated = p.copy(
                endedAt = p.endedAt ?: now,
                isMinimal = if (fresh) !touched && minimalInit else p.isMinimal && !touched,
                peakIntensity = if (peakOn) peak else null,
                symptoms = joinList(symptoms),
                situation = situation,
                trigger = trigger.trim().ifEmpty { null },
                thought = thought.trim().ifEmpty { null },
                copingUsed = copingUsed,
                copingEffect = if (copingUsed == true) copingEffect else null,
                tookMed = tookMed,
                recoveryMinutes = recovery.toIntOrNull(),
            )
            vm.savePanic(updated) { back() }
        })
        if (fresh && minimalInit) {
            TextButton(
                onClick = {
                    vm.savePanic(p.copy(endedAt = System.currentTimeMillis(), isMinimal = true)) { back() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("全部跳过，存为简版", color = Muted, fontSize = 14.sp) }
        }
        TextButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (fresh) "丢弃这次记录" else "删除这条记录", color = Color(0xFFB3403A), fontSize = 14.sp)
        }
    }
    if (showDelete) {
        ConfirmDialog(
            title = if (fresh) "丢弃这次记录？" else "删除这条记录？",
            text = "删除后无法恢复，相关报告与摘要中的数字会在再次打开时重新计算。",
            okText = if (fresh) "丢弃" else "删除",
            onOk = { showDelete = false; vm.deletePanic(panicId) { back() } },
            onDismiss = { showDelete = false },
        )
    }
}

@Composable
fun FearScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    var description by remember { mutableStateOf("") }
    var worry by remember { mutableStateOf(50) }
    var fearedOutcome by remember { mutableStateOf("") }
    var probability by remember { mutableStateOf(50) }
    var thought by remember { mutableStateOf("") }
    var safety by remember { mutableStateOf("") }
    var avoided by remember { mutableStateOf(false) }

    PageColumn {
        SectionCard("我在担心什么") {
            Field("担心的事（必填）", description, { description = it }, placeholder = "例如：明天开会发言", singleLine = false, maxChars = 200)
        }
        SectionCard {
            LabeledSlider("现在有多担心（0–100）", worry, { worry = it }, 0..100)
            LabeledSlider("觉得它发生的可能性（0–100）", probability, { probability = it }, 0..100)
        }
        SectionCard("当时的想法（选填）") {
            Field("最担心的结果是什么", fearedOutcome, { fearedOutcome = it }, singleLine = false, maxChars = 300)
            Field("闪过的念头，原话怎么写就怎么记", thought, { thought = it }, singleLine = false, maxChars = 300)
            Field("当时做了什么让自己安心一点（选填）", safety, { safety = it }, singleLine = false, maxChars = 300)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("我因此回避了它", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                Switch(checked = avoided, onCheckedChange = { avoided = it })
            }
        }
        PrimaryButton("保存", {
            if (description.isBlank()) {
                vm.say("先写下你在担心什么")
            } else {
                vm.saveFear(
                    FearEntity(
                        occurredAt = System.currentTimeMillis(), description = description.trim(), worryLevel = worry,
                        fearedOutcome = fearedOutcome.trim(), outcomeProbability = probability,
                        catastrophicThought = thought.trim(), safetyBehavior = safety.trim(), avoided = avoided,
                    )
                ) { back() }
            }
        })
    }
}
