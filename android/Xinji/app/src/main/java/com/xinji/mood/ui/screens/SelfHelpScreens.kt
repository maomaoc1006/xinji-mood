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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.data.PracticeEntity
import com.xinji.mood.data.ThoughtEntity
import com.xinji.mood.domain.SELF_HELP
import com.xinji.mood.domain.evalRisk
import com.xinji.mood.domain.fmtClock
import com.xinji.mood.domain.fmtDateTime
import com.xinji.mood.domain.suggest
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.EmptyHint
import com.xinji.mood.ui.Field
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.LabeledSlider
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PaleBlue
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SecondaryButton
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.VoiceGuide
import com.xinji.mood.ui.WarnOrange
import kotlinx.coroutines.delay

@Composable
fun SelfHelpScreen(vm: AppViewModel, go: (String) -> Unit) {
    val state by vm.state.collectAsState()
    val risk = remember(state.moods, state.panics, state.fears, state.assessments) {
        evalRisk(state.moods, state.panics, state.fears, state.assessments, System.currentTimeMillis())
    }
    val suggestions = remember(state.moods, state.panics, state.practices, risk.level) {
        suggest(state.moods.firstOrNull(), state.panics.firstOrNull()?.startedAt, state.practices, risk.level, System.currentTimeMillis())
    }
    PageColumn {
        if (risk.level.isOrangePlus) {
            SectionCard {
                Text("当前阶段建议优先安排就医评估，暂不推荐自助训练。", fontSize = 14.sp, color = Ink, lineHeight = 22.sp)
                Text("你仍然可以查看下面的练习，但不必勉强自己完成。", fontSize = 12.sp, color = Muted)
            }
        } else if (suggestions.isNotEmpty()) {
            SectionCard("给你的推荐") {
                suggestions.forEach { s ->
                    val route = if (s.contentId == "thought_record") "thought/0" else "practice/${s.contentId}"
                    val title = if (s.contentId == "thought_record") "思维记录表" else SELF_HELP.firstOrNull { it.id == s.contentId }?.title ?: s.contentId
                    Row(
                        Modifier.fillMaxWidth().clickable { go(route) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
                            Text(s.reason, fontSize = 12.sp, color = Muted)
                        }
                        Text("开始 ›", fontSize = 13.sp, color = Slate)
                    }
                }
            }
        }

        SectionCard("认知行为练习") {
            Row(
                Modifier.fillMaxWidth().clickable { go("thought/0") }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("思维记录表", fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
                    Text("把「当时的情境—自动思维—证据—更平衡的想法」一步步写下来", fontSize = 12.sp, color = Muted)
                }
                Text("写下 ›", fontSize = 13.sp, color = Slate)
            }
            if (state.thoughts.isNotEmpty()) {
                Text("最近的记录", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
                state.thoughts.take(5).forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { go("thought/${t.id}") }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (t.situation.ifBlank { t.autoThought }).take(24).ifBlank { "（未填写）" },
                            fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f),
                        )
                        Text((if (t.status == "done") "已完成" else "草稿") + " · " + fmtDateTime(t.updatedAt), fontSize = 11.sp, color = Muted)
                    }
                }
            }
        }

        SectionCard("即时缓解技术（${SELF_HELP.size} 项）") {
            Text("不能替代治疗；如果练习时更难受，可以随时停下来。", fontSize = 12.sp, color = Muted)
            SELF_HELP.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clickable { go("practice/${c.id}") }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, fontSize = 15.sp, color = Ink, fontWeight = FontWeight.Medium)
                        Text("${c.minutes} 分钟 · ${c.intro}", fontSize = 12.sp, color = Muted)
                    }
                    Text("›", fontSize = 18.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
fun PracticeScreen(vm: AppViewModel, contentId: String, go: (String) -> Unit, back: () -> Unit) {
    val content = SELF_HELP.firstOrNull { it.id == contentId }
    if (content == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("未找到这项练习", color = Muted) }
        return
    }
    val isVoice = content.voiceCues.isNotEmpty()
    var voiceMode by remember { mutableStateOf(isVoice) } // 有语音引导的练习默认进入语音模式
    var phase by remember { mutableStateOf(0) } // 0 开始前, 1 练习中, 2 结束后
    var pre by remember { mutableStateOf(5) }
    var post by remember { mutableStateOf(5) }
    var startedAt by remember { mutableStateOf(0L) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var cueIndex by remember { mutableStateOf(0) }
    var remaining by remember { mutableStateOf(content.voiceCues.firstOrNull()?.seconds ?: 0) }
    var playing by remember { mutableStateOf(false) }

    val ctx = LocalContext.current
    val view = LocalView.current
    val guide = remember(isVoice) { if (isVoice) VoiceGuide(ctx) else null }
    DisposableEffect(Unit) {
        onDispose { guide?.release() }
    }
    // 语音练习时保持屏幕点亮，避免闭眼跟听时熄屏打断
    DisposableEffect(phase, voiceMode) {
        view.keepScreenOn = phase == 1 && voiceMode && isVoice
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(phase) {
        while (phase == 1) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    // 语音引导主循环：朗读当前段 → 静默计时 → 下一段；暂停时保留本段剩余时间
    LaunchedEffect(phase, voiceMode, playing, cueIndex) {
        if (phase != 1 || !voiceMode || !isVoice || !playing) return@LaunchedEffect
        val cues = content.voiceCues
        if (cueIndex !in cues.indices) return@LaunchedEffect
        guide?.speak(cues[cueIndex].text)
        while (remaining > 0) {
            delay(1000)
            remaining -= 1
        }
        if (cueIndex >= cues.lastIndex) {
            guide?.stop()
            playing = false
            post = pre
            phase = 2
        } else {
            val next = cueIndex + 1
            remaining = cues[next].seconds
            cueIndex = next
        }
    }

    fun start() {
        startedAt = System.currentTimeMillis()
        cueIndex = 0
        remaining = content.voiceCues.firstOrNull()?.seconds ?: 0
        playing = isVoice && voiceMode
        phase = 1
    }

    fun saveLog(completed: Boolean) {
        vm.logPractice(
            PracticeEntity(
                contentId = content.id, contentVersion = content.version,
                startedAt = if (startedAt == 0L) System.currentTimeMillis() else startedAt,
                endedAt = System.currentTimeMillis(), completed = completed,
                preScore = pre, postScore = if (completed) post else pre,
            )
        )
    }

    PageColumn {
        Text(content.title, fontSize = 22.sp, color = Ink, fontWeight = FontWeight.Bold)
        Text("${content.minutes} 分钟 · ${content.intro}", fontSize = 14.sp, color = Muted, lineHeight = 21.sp)

        when (phase) {
            0 -> {
                SectionCard("开始前") {
                    Text("现在的难受程度（0–10），练习结束后会再问一次。", fontSize = 13.sp, color = Muted)
                    LabeledSlider("难受程度", pre, { pre = it })
                }
                if (isVoice) {
                    Text("语音由手机本地的文字转语音朗读，不联网。建议把音量调到适中，闭上眼睛听；屏幕上会同步显示当前引导文字。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                }
                PrimaryButton(if (isVoice) "开始语音引导" else "开始练习", { start() })
                Text("如果现在不适合做练习，可以直接返回。", fontSize = 12.sp, color = Muted)
            }
            1 -> {
                if (voiceMode && isVoice) {
                    val cues = content.voiceCues
                    val cue = cues.getOrNull(cueIndex)
                    val totalSec = cues.sumOf { it.seconds }.coerceAtLeast(1)
                    val doneSec = cues.take(cueIndex).sumOf { it.seconds } + ((cue?.seconds ?: 0) - remaining)
                    SectionCard("语音引导") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("请闭上眼睛，跟随声音", fontSize = 13.sp, color = Slate, fontWeight = FontWeight.Medium)
                            Text(fmtClock(now - startedAt), fontSize = 14.sp, color = Slate, fontWeight = FontWeight.Medium)
                        }
                        Text("第 ${cueIndex + 1} 段 / 共 ${cues.size} 段", fontSize = 12.sp, color = Muted)
                        Text(cue?.text ?: "", fontSize = 19.sp, color = Ink, lineHeight = 30.sp)
                        LinearProgressIndicator(
                            progress = { (doneSec.toFloat() / totalSec).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = Slate,
                            trackColor = PaleBlue,
                        )
                        Text("本段剩余 ${fmtClock(remaining * 1000L)}", fontSize = 13.sp, color = Muted)
                        if (guide?.ready != true && guide?.error == null) {
                            Text("正在准备语音…", fontSize = 12.sp, color = Muted)
                        }
                        guide?.error?.let {
                            Text(it, fontSize = 12.sp, color = WarnOrange, lineHeight = 18.sp)
                        }
                    }
                    PrimaryButton(if (playing) "暂停" else "继续", {
                        if (playing) {
                            playing = false
                            guide?.stop()
                        } else {
                            playing = true
                        }
                    })
                    SecondaryButton("改为看文字步骤", {
                        playing = false
                        guide?.stop()
                        voiceMode = false
                    }, Modifier.fillMaxWidth())
                    TextButton(
                        onClick = {
                            playing = false
                            guide?.stop()
                            saveLog(false)
                            vm.say("已记录，这次没做完也没关系")
                            back()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("提前结束", color = Muted, fontSize = 14.sp) }
                } else {
                    SectionCard("练习步骤") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("所有步骤都在这一页，按自己的节奏来", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
                            Text(fmtClock(now - startedAt), fontSize = 14.sp, color = Slate, fontWeight = FontWeight.Medium)
                        }
                        content.steps.forEachIndexed { i, s ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${i + 1}.", fontSize = 15.sp, color = Slate, fontWeight = FontWeight.SemiBold)
                                Text(s, fontSize = 16.sp, color = Ink, lineHeight = 26.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (content.choices.isNotEmpty()) {
                        SectionCard("行动清单（挑一件做，不用全做）") {
                            content.choices.forEach { c ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("·", fontSize = 15.sp, color = Slate, fontWeight = FontWeight.SemiBold)
                                    Text(c, fontSize = 14.sp, color = Ink, lineHeight = 22.sp, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (isVoice) {
                        SecondaryButton("用语音引导（闭眼听）", {
                            voiceMode = true
                            playing = true
                        }, Modifier.fillMaxWidth())
                    }
                    PrimaryButton("完成练习", { post = pre; phase = 2 })
                    TextButton(
                        onClick = {
                            saveLog(false)
                            vm.say("已记录，这次没做完也没关系")
                            back()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("提前结束", color = Muted, fontSize = 14.sp) }
                }
            }
            2 -> {
                SectionCard("练习结束") {
                    Text("现在再感受一下，难受的程度是多少？提前结束也可以照常记录。", fontSize = 13.sp, color = Muted)
                    LabeledSlider("现在的难受程度", post, { post = it })
                }
                PrimaryButton("保存", {
                    saveLog(true)
                    vm.say("已保存")
                    back()
                })
            }
        }
        Text("本练习来自公开的通用放松、注意力与正念技术，仅作自助使用，不是治疗。", fontSize = 11.sp, color = Muted, lineHeight = 17.sp)
    }
}

@Composable
fun ThoughtScreen(vm: AppViewModel, thoughtId: Long, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val existing = remember(thoughtId, state.thoughts) { state.thoughts.firstOrNull { it.id == thoughtId } }
    var situation by remember { mutableStateOf(existing?.situation ?: "") }
    var autoThought by remember { mutableStateOf(existing?.autoThought ?: "") }
    var emotionText by remember { mutableStateOf(existing?.emotionText?.substringBefore("（") ?: "") }
    var intensity by remember { mutableStateOf(50) }
    var evidenceFor by remember { mutableStateOf(existing?.evidenceFor ?: "") }
    var evidenceAgainst by remember { mutableStateOf(existing?.evidenceAgainst ?: "") }
    var balanced by remember { mutableStateOf(existing?.balancedThought ?: "") }
    var emotionAfter by remember { mutableStateOf(existing?.emotionAfter) }

    fun build(status: String): ThoughtEntity {
        val now = System.currentTimeMillis()
        val em = emotionText.trim().ifEmpty { "情绪" } + "（$intensity/100）"
        return ThoughtEntity(
            id = existing?.id ?: 0, createdAt = existing?.createdAt ?: now, updatedAt = now,
            situation = situation.trim(), autoThought = autoThought.trim(), emotionText = em,
            evidenceFor = evidenceFor.trim(), evidenceAgainst = evidenceAgainst.trim(),
            balancedThought = balanced.trim(), emotionAfter = emotionAfter, status = status,
        )
    }

    PageColumn {
        Text(if (existing == null) "思维记录表" else "思维记录", fontSize = 20.sp, color = Ink, fontWeight = FontWeight.Bold)
        Text("一步一步来，每一步都能跳过；写不下来就先存草稿。", fontSize = 13.sp, color = Muted)
        SectionCard("1 · 当时发生了什么") {
            Field("情境（时间、地点、发生了什么）", situation, { situation = it }, singleLine = false, maxChars = 500)
        }
        SectionCard("2 · 当时脑子里闪过的念头") {
            Field("自动思维（原话）", autoThought, { autoThought = it }, singleLine = false, maxChars = 500)
            Field("当时的情绪（如焦虑、难过）", emotionText, { emotionText = it }, maxChars = 30)
            LabeledSlider("情绪强度（0–100）", intensity, { intensity = it }, 0..100)
        }
        SectionCard("3 · 支持这个念头的证据") {
            Field("有哪些事实支持它？（写事实，不写感受）", evidenceFor, { evidenceFor = it }, singleLine = false, maxChars = 600)
        }
        SectionCard("4 · 不支持这个念头的证据") {
            Field("有哪些事实不支持它？有没有别的可能？", evidenceAgainst, { evidenceAgainst = it }, singleLine = false, maxChars = 600)
        }
        SectionCard("5 · 更平衡的说法") {
            Field("如果朋友遇到同样的事，你会怎么对他说？", balanced, { balanced = it }, singleLine = false, maxChars = 600)
            LabeledSlider("现在再感受一下，情绪强度（0–100）", emotionAfter ?: intensity, { emotionAfter = it }, 0..100)
        }
        val allBlank = listOf(situation, autoThought, emotionText, evidenceFor, evidenceAgainst, balanced).all { it.isBlank() }
        PrimaryButton("完成并保存", {
            if (allBlank) vm.say("至少填写一项再保存") else vm.saveThought(build("done")) { back() }
        })
        TextButton(
            onClick = { if (allBlank) vm.say("至少填写一项再存草稿") else vm.saveThought(build("draft")) { back() } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("先存草稿", color = Slate, fontSize = 14.sp)
        }
    }
}
