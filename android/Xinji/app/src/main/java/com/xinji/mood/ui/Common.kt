package com.xinji.mood.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.xinji.mood.R
import com.xinji.mood.domain.RiskLevel
import com.xinji.mood.domain.SELF_HELP
import com.xinji.mood.domain.Suggestion
import com.xinji.mood.domain.fmtDate

fun riskColor(level: RiskLevel): Color = when (level) {
    RiskLevel.RED -> WarnRed
    RiskLevel.ORANGE2 -> WarnOrange
    RiskLevel.ORANGE1 -> Color(0xFF864A0E)
    RiskLevel.YELLOW -> WarnYellow
    RiskLevel.GREEN -> GoodGreen
}

@Composable
fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    background: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.semantics { this.selected = selected },
        shape = RoundedCornerShape(24.dp),
        color = if (selected) Slate else Color.White,
        tonalElevation = 0.dp,
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        onClick = onClick,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            textAlign = TextAlign.Center,
            color = if (selected) Color.White else Ink,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 14.sp,
        )
    }
}

@Composable
fun ChipRow(items: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    ChoiceRow {
        items.forEach { item ->
            SelectChip(item, item in selected, onClick = { onToggle(item) })
        }
    }
}

@Composable
fun RiskBadge(level: RiskLevel) {
    Surface(shape = RoundedCornerShape(8.dp), color = riskColor(level).copy(alpha = 0.14f)) {
        Text(
            level.label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = riskColor(level),
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}

@Composable
fun LabeledSlider(label: String, value: Int, onChange: (Int) -> Unit, range: IntRange = 0..10) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 14.sp)
            Text("$value", color = Slate, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            colors = SliderDefaults.colors(inactiveTrackColor = PaleBlue, inactiveTickColor = Slate),
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    background: Color = Slate,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = Color.White),
    ) { Text(text, fontSize = 15.sp) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
    ) { Text(text, fontSize = 14.sp, color = Slate) }
}

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit,
    placeholder: String = "", singleLine: Boolean = true, maxChars: Int = 500,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        // 超过上限时截取到上限以内，而不是整段丢弃：粘贴长文本也能正常写入（截断到 maxChars）
        onValueChange = { raw ->
            val text = if (raw.length <= maxChars) raw else {
                var end = maxChars
                if (end > 0 && Character.isHighSurrogate(raw[end - 1])) end--
                raw.substring(0, end)
            }
            onChange(text)
        },
        label = { Text(label) },
        placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder, color = Muted) }),
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, okText: String = "确认", onOk: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onOk) { Text(okText, color = WarnRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = Muted) } },
    )
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 14.sp)
        Text(value, Modifier.weight(1f).padding(start = 12.dp), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

@Composable
fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun LineChart(
    daily: List<Pair<Long, Double?>>,
    ma7: List<Pair<Long, Double?>>,
    modifier: Modifier = Modifier,
) {
    val valid = daily.mapNotNull { it.second }
    if (valid.isEmpty()) {
        EmptyHint("还没有足够的数据生成趋势图")
        return
    }
    Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            val dailyColor = Slate
            val averageColor = Slate.copy(alpha = .66f)
            val gridColor = MaterialTheme.colorScheme.outlineVariant
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                val w = size.width; val h = size.height
                val padL = 4.dp.toPx(); val padR = padL
                val padT = 5.dp.toPx(); val padB = padT
                val n = daily.size.coerceAtLeast(2)
                fun x(i: Int) = padL + (w - padL - padR) * i / (n - 1)
                fun y(v: Double) = padT + (h - padT - padB) * (1f - (v / 10.0).toFloat())
                // grid lines at 0, 5, 10
                listOf(0.0, 5.0, 10.0).forEach { g ->
                    drawLine(gridColor, Offset(0f, y(g)), Offset(w, y(g)), strokeWidth = 1f)
                }
                fun drawSeries(series: List<Pair<Long, Double?>>, color: Color, dashed: Boolean) {
                    val path = Path()
                    var started = false
                    series.forEachIndexed { i, p ->
                        val v = p.second
                        if (v != null) {
                            val px = x(i); val py = y(v)
                            if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
                        } else {
                            started = false
                        }
                    }
                    drawPath(
                        path, color,
                        style = Stroke(
                            width = 1.6.dp.toPx(), cap = StrokeCap.Round,
                            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null,
                        ),
                    )
                    series.forEachIndexed { i, p ->
                        val v = p.second
                        if (v != null) drawCircle(color, radius = if (dashed) 1.6.dp.toPx() else 3.dp.toPx(), center = Offset(x(i), y(v)))
                    }
                }
                drawSeries(ma7, averageColor, true)
                drawSeries(daily, dailyColor, false)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtDate(daily.first().first), style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(fmtDate(daily.last().first), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            ChoiceRow {
                listOf("每日平均强度" to dailyColor, "7 日移动平均" to averageColor).forEach { (label, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(14.dp).height(3.dp).background(color))
                        Text("  $label", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
            Text(
                "情绪强度 0–10 分，未记录的日期留空。",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 下拉选择框：点开后从列表里选一个值。 */
@Composable
private fun TimeUnitDropdown(
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(expanded) {
        if (expanded) {
            // 等菜单完成布局后，把它滚到当前选中值附近
            withFrameNanos { }
            withFrameNanos { }
            val idx = options.indexOf(value).coerceAtLeast(0)
            val target = (idx * 48 * density.density).toInt()
            scroll.scrollTo(target.coerceAtMost(scroll.maxValue))
        }
    }
    Box(modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            onClick = { expanded = true },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(value, fontSize = 20.sp, color = Ink, fontWeight = FontWeight.Medium)
                Text("▾", fontSize = 13.sp, color = Slate)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            scrollState = scroll,
            modifier = Modifier.heightIn(max = 280.dp),
        ) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = {
                        Text(
                            opt,
                            fontSize = 17.sp,
                            color = if (opt == value) Slate else Ink,
                            fontWeight = if (opt == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = { onSelect(opt); expanded = false },
                )
            }
        }
    }
}

@Composable
fun TimePickerDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val parts = initial.split(":")
    val initH = (parts.getOrNull(0)?.toIntOrNull() ?: 9).coerceIn(0, 23)
    val initM = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
    var hour by remember(initial) { mutableStateOf(initH) }
    var minute by remember(initial) { mutableStateOf(initM) }
    val hours = remember { (0..23).map { "%02d".format(it) } }
    val minutes = remember { (0..59).map { "%02d".format(it) } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("小时", fontSize = 13.sp, color = Muted)
                        TimeUnitDropdown("%02d".format(hour), hours, { hour = it.toInt() })
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("分钟", fontSize = 13.sp, color = Muted)
                        TimeUnitDropdown("%02d".format(minute), minutes, { minute = it.toInt() })
                    }
                }
                Text("当前选择：%02d:%02d".format(hour, minute), fontSize = 13.sp, color = Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消", color = Muted) }
                    TextButton(onClick = { onConfirm("%02d:%02d".format(hour, minute)) }) {
                        Text("确定", color = Slate)
                    }
                }
            }
        }
    }
}

/** 点击后弹时间选择器的输入框，替代手填 HH:mm。 */
@Composable
fun TimeField(label: String, time: String, onClick: () -> Unit, modifier: Modifier = Modifier, hint: String = "选择时间") {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 13.sp, color = Muted)
                Text(time.ifBlank { "--:--" }, fontSize = 17.sp, color = Ink, fontWeight = FontWeight.Medium)
            }
            Text(hint, fontSize = 13.sp, color = Slate)
            Chevron()
        }
    }
}

/** 页面重新回到前台时 +1，用来刷新权限/系统设置状态。 */
private fun findLifecycleOwner(ctx: android.content.Context): LifecycleOwner? {
    var c: android.content.Context? = ctx
    while (c != null) {
        if (c is LifecycleOwner) return c
        c = (c as? android.content.ContextWrapper)?.baseContext
    }
    return null
}

@Composable
fun rememberResumeTick(): Int {
    val ctx = LocalContext.current
    val owner = remember(ctx) { findLifecycleOwner(ctx) }
    var tick by remember { mutableStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    return tick
}

@Composable
fun Chevron() {
    Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tint = Muted)
}

@Composable
fun SuggestedPractices(items: List<Suggestion>, go: (String) -> Unit) {
    val reasons = items.map { it.reason }.distinct()
    if (reasons.size == 1) Text(reasons.first(), color = Muted, style = MaterialTheme.typography.bodySmall)
    items.forEach { item ->
        val thought = item.contentId == "thought_record"
        val title = if (thought) "思维记录表" else SELF_HELP.firstOrNull { it.id == item.contentId }?.title ?: item.contentId
        val route = if (thought) "thought/0" else "practice/${item.contentId}"
        Row(
            Modifier.fillMaxWidth().clickable { go(route) }.heightIn(min = 48.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Ink, fontWeight = FontWeight.Medium)
                if (reasons.size > 1) Text(item.reason, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Chevron()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
fun ChoiceGrid(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Use the scaled label width to reduce columns on small screens or at large font sizes.
        val textWidth = with(LocalDensity.current) { (labels.maxOf { it.length } * 14).sp.toDp() }
        val columns = ((maxWidth + 8.dp) / (textWidth + 30.dp)).toInt().coerceIn(1, 4)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.indices.chunked(columns).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indices.forEach { index ->
                        SelectChip(labels[index], selectedIndex == index, { onSelect(index) }, Modifier.weight(1f))
                    }
                    repeat(columns - indices.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
