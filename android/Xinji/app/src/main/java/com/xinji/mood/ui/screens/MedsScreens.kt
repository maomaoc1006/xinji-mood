package com.xinji.mood.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xinji.mood.data.MedLogEntity
import com.xinji.mood.data.PlanEntity
import com.xinji.mood.domain.DOSE_UNITS
import com.xinji.mood.domain.Texts
import com.xinji.mood.domain.fmtDate
import com.xinji.mood.domain.fmtDose
import com.xinji.mood.domain.fmtTime
import com.xinji.mood.domain.numericDose
import com.xinji.mood.domain.parseList
import com.xinji.mood.ui.AppViewModel
import com.xinji.mood.ui.ChipRow
import com.xinji.mood.ui.ConfirmDialog
import com.xinji.mood.ui.Field
import com.xinji.mood.ui.Ink
import com.xinji.mood.ui.Muted
import com.xinji.mood.ui.PageColumn
import com.xinji.mood.ui.PrimaryButton
import com.xinji.mood.ui.SectionCard
import com.xinji.mood.ui.rememberResumeTick
import com.xinji.mood.ui.SelectChip
import com.xinji.mood.ui.Slate
import com.xinji.mood.ui.TimeField
import com.xinji.mood.ui.TimePickerDialog
import com.xinji.mood.ui.WarnRed

fun freqLabel(freqType: String, times: List<String>): String = when (freqType) {
    "daily_n" -> "每日 ${times.size} 次"
    "daily" -> "每日一次"
    "weekly" -> "每周一次"
    "prn" -> "按需"
    else -> freqType
}

private val DOSE_NUM_REGEX = Regex("^\\d{0,4}(\\.\\d{0,2})?$")

/** 只允许输入数字（最多 4 位整数、2 位小数）；不合法时返回 null。 */
private fun doseInput(v: String): String? = if (v.isEmpty() || DOSE_NUM_REGEX.matches(v)) v else null

private val DEFAULT_SLOTS = listOf("08:00", "12:00", "18:00", "21:00")

private fun resizeSlots(cur: List<String>, n: Int): List<String> {
    val base = if (cur.isEmpty()) DEFAULT_SLOTS.take(minOf(n, 2)) else cur
    val filled = if (base.size >= n) base.take(n)
    else base + DEFAULT_SLOTS.drop(base.size).take(n - base.size)
    return filled.take(n).sorted()
}

@Composable
fun MedsScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val todayLogs by vm.todayLogs.collectAsState()
    val resumeTick = rememberResumeTick()
    LaunchedEffect(resumeTick) { vm.refreshToday() }

    val drugMap = state.drugs.associateBy { it.id }
    val active = state.plans.filter { it.endDate == null && it.changeType != "stop" }
    val activeDrugIds = active.map { it.drugId }.toSet()
    val stoppedDrugs = state.drugs.filter { d ->
        d.id !in activeDrugIds && state.plans.any { it.drugId == d.id }
    }
    val history = state.plans
        .filter { it.endDate != null || it.changeType == "stop" }
        .filter { it.endDate == null || it.endDate >= it.startDate }
        .take(6)
    var skipId by remember { mutableStateOf<Long?>(null) }
    var adjustPlan by remember { mutableStateOf<PlanEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }

    PageColumn {
        if (active.isEmpty()) {
            SectionCard {
                Text("还没有添加在用的药物。", fontSize = 14.sp, color = Ink)
                Text("这里只帮你记住自己的处方并按时提醒，不提供任何用药建议；所有调整请先咨询处方医生。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
            }
        }
        active.forEach { plan ->
            val drug = drugMap[plan.drugId]
            val times = parseList(plan.times)
            val doseText = fmtDose(plan.doseMg, plan.doseUnit)
            SectionCard {
                Column {
                    Text(
                        (drug?.name ?: "药物") + if (doseText.isNotBlank()) "  $doseText" else "",
                        fontSize = 16.sp, color = Ink, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        freqLabel(plan.freqType, times) +
                            (if (times.isNotEmpty()) " · ${times.joinToString("、")}" else "") +
                            (if (plan.mealRelation.isNotBlank()) " · ${plan.mealRelation}" else "") +
                            " · 自 ${fmtDate(plan.startDate)}",
                        fontSize = 12.sp, color = Muted,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { adjustPlan = plan }) { Text("调整方案", color = Slate, fontSize = 13.sp) }
                    TextButton(onClick = { deleteTarget = plan.drugId to (drug?.name ?: "药物") }) {
                        Text("删除药物", color = WarnRed, fontSize = 13.sp)
                    }
                }
                if (plan.freqType == "prn") {
                    Text("按需用药不生成提醒，也不计入依从率。", fontSize = 12.sp, color = Muted)
                } else {
                    val logs = todayLogs.filter { it.planVersionId == plan.id }
                    if (logs.isEmpty()) Text("今天暂无应服计划。", fontSize = 12.sp, color = Muted)
                    logs.forEach { log ->
                        MedLogRow(log, { vm.takeLog(log.id) }, { skipId = log.id })
                    }
                }
            }
        }
        val closed = state.plans.filter { it.endDate != null }.associateBy { it.id }
        val previous = todayLogs.filter { it.status != "pending" && it.planVersionId in closed }
        if (previous.isNotEmpty()) {
            SectionCard("今日已结束方案的记录") {
                previous.forEach { log ->
                    val plan = closed.getValue(log.planVersionId)
                    Text("${drugMap[plan.drugId]?.name ?: "药物"}  ${fmtDose(plan.doseMg, plan.doseUnit)}", color = Ink)
                    MedLogRow(log, { vm.takeLog(log.id) }, { skipId = log.id })
                }
            }
        }
        PrimaryButton("添加药物", { go("med_add") })
        Text(Texts.MED_ADVICE, fontSize = 12.sp, color = Muted, lineHeight = 18.sp)

        if (stoppedDrugs.isNotEmpty()) {
            SectionCard("已停用的药物") {
                stoppedDrugs.forEach { d ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(d.name, fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                        TextButton(onClick = { deleteTarget = d.id to d.name }) {
                            Text("删除", color = WarnRed, fontSize = 13.sp)
                        }
                    }
                }
                Text("只删除记录，不会改变你实际是否服药。", fontSize = 11.sp, color = Muted)
            }
        }

        if (history.isNotEmpty()) {
            SectionCard("历史方案") {
                history.forEach { p ->
                    val d = drugMap[p.drugId]
                    Text(
                        "${d?.name ?: "药物"}  ${fmtDose(p.doseMg, p.doseUnit)} · ${com.xinji.mood.domain.changeLabel(p.changeType)} · ${fmtDate(p.startDate)} 起" +
                            (p.endDate?.let { "，至 ${fmtDate(it)}" } ?: ""),
                        fontSize = 12.sp, color = Muted, lineHeight = 19.sp,
                    )
                }
            }
        }
    }

    skipId?.let { id ->
        SkipReasonDialog(onPick = { code -> vm.skipLog(id, code, null); skipId = null }, onDismiss = { skipId = null })
    }
    adjustPlan?.let { p ->
        AdjustPlanDialog(
            plan = p,
            drugName = drugMap[p.drugId]?.name ?: "药物",
            onDismiss = { adjustPlan = null },
            onConfirm = { dose, unit, freqType, times, meal, changeType, newName ->
                vm.adjustPlan(p.drugId, dose, unit, freqType, times, meal, changeType, newName) {
                    adjustPlan = null
                    vm.say("已保存新方案，旧方案已封存")
                }
            },
        )
    }
    deleteTarget?.let { (drugId, name) ->
        ConfirmDialog(
            title = "删除「$name」？",
            text = "会同时删除这个药物的全部方案和服药记录（包括历史），不能恢复。只是删除记录，不会影响你实际是否服药。",
            okText = "删除",
            onOk = {
                deleteTarget = null
                vm.deleteDrug(drugId) { vm.say("已删除药物「$name」") }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

fun reasonLabel(code: String): String =
    com.xinji.mood.domain.MISSED_REASONS.firstOrNull { it.first == code }?.second ?: code

@Composable
private fun DoseUnitSelector(unit: String, onPick: (String) -> Unit) {
    Text("剂量单位", fontSize = 14.sp, color = Ink)
    ChipRow(items = DOSE_UNITS, selected = setOf(unit), onToggle = onPick)
}

@Composable
private fun AdjustPlanDialog(
    plan: PlanEntity, drugName: String,
    onDismiss: () -> Unit,
    onConfirm: (dose: String, unit: String, freqType: String, times: List<String>, meal: String, changeType: String, newName: String?) -> Unit,
) {
    val curTimes = parseList(plan.times)
    var changeType by remember { mutableStateOf("time_change") }
    var dose by remember { mutableStateOf(numericDose(plan.doseMg)) }
    var doseUnit by remember { mutableStateOf(plan.doseUnit.takeIf { it in DOSE_UNITS } ?: "mg") }
    var newName by remember { mutableStateOf("") }
    var freqType by remember { mutableStateOf(plan.freqType) }
    var meal by remember { mutableStateOf(plan.mealRelation.ifBlank { "不限" }) }
    var times by remember { mutableStateOf(if (curTimes.isEmpty()) listOf("09:00") else curTimes) }
    var freqCount by remember { mutableStateOf(if (curTimes.size in 2..4) curTimes.size else 2) }
    var pickIdx by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun switchFreq(target: String) {
        freqType = target
        error = null
        when (target) {
            "prn" -> times = emptyList()
            "daily_n" -> {
                val n = freqCount.coerceIn(2, 4)
                times = resizeSlots(times, n)
            }
            else -> times = listOf(times.firstOrNull() ?: "09:00")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("调整用药方案（$drugName）") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("新方案从今天起生效并接替旧方案，同一种药物只保留一套服药时间；旧方案保留为只读历史。请只记录医生已经确认的调整。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                val typeLabels = listOf("time_change" to "调整时间", "dose_change" to "剂量调整", "swap" to "换药", "stop" to "停用")
                ChipRow(
                    items = typeLabels.map { it.second },
                    selected = setOf(typeLabels.first { it.first == changeType }.second),
                    onToggle = { label -> changeType = typeLabels.first { it.second == label }.first },
                )
                if (changeType != "stop") {
                    Field(
                        "单次剂量（只能填数字）", dose,
                        { v -> doseInput(v)?.let { dose = it } },
                        placeholder = "例如 10", maxChars = 6, keyboardType = KeyboardType.Decimal,
                    )
                    DoseUnitSelector(doseUnit) { doseUnit = it }
                    Text("频次", fontSize = 14.sp, color = Ink)
                    val freqLabels = listOf("daily" to "每日一次", "daily_n" to "每日多次", "weekly" to "每周一次", "prn" to "按需")
                    ChipRow(
                        items = freqLabels.map { it.second },
                        selected = setOf(freqLabels.firstOrNull { it.first == freqType }?.second ?: ""),
                        onToggle = { label -> switchFreq(freqLabels.first { it.second == label }.first) },
                    )
                    if (freqType == "prn") {
                        Text("按需用药不生成提醒，也不计入依从率。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                    } else {
                        if (freqType == "daily_n") {
                            Text("每日次数", fontSize = 14.sp, color = Ink)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 3, 4).forEach { n ->
                                    SelectChip("$n 次", freqCount == n, {
                                        freqCount = n
                                        times = resizeSlots(times, n)
                                        error = null
                                    })
                                }
                            }
                        }
                        Text("提醒时间（点击选择）", fontSize = 14.sp, color = Ink)
                        times.forEachIndexed { idx, t ->
                            TimeField(
                                label = if (freqType == "daily_n") "第 ${idx + 1} 次" else "提醒时间",
                                time = t,
                                onClick = { pickIdx = idx },
                            )
                        }
                    }
                    if (freqType != "prn") {
                        Text("与进餐的关系（选填）", fontSize = 14.sp, color = Ink)
                        ChipRow(
                            items = listOf("不限", "餐前", "餐后", "睡前"),
                            selected = setOf(meal),
                            onToggle = { m -> meal = m },
                        )
                    }
                }
                if (changeType == "swap") {
                    Field("新药名称（选填，留空表示同一药物的新方案）", newName, { newName = it }, maxChars = 30)
                }
                if (changeType == "stop") {
                    Text("停用后不再生成服药提醒，也不会给出任何停药建议；是否停药请以医生意见为准。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                }
                error?.let { Text(it, fontSize = 12.sp, color = WarnRed, lineHeight = 18.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (changeType == "stop") {
                    onConfirm(plan.doseMg, plan.doseUnit, plan.freqType, curTimes, plan.mealRelation, "stop", null)
                    return@TextButton
                }
                val err = when {
                    freqType == "daily_n" && times.size < 2 -> "每日多次至少需要两个时间"
                    freqType != "prn" && times.isEmpty() -> "请选择提醒时间"
                    freqType != "prn" && times.toSet().size != times.size -> "提醒时间不能重复，请调整其中一个"
                    else -> null
                }
                error = err
                if (err == null) {
                    onConfirm(
                        dose.trim(), doseUnit, freqType,
                        if (freqType == "prn") emptyList() else times,
                        if (meal == "不限") "" else meal, changeType,
                        newName.trim().ifEmpty { null },
                    )
                }
            }) { Text("保存新方案", color = Slate) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = Muted) } },
    )

    pickIdx?.let { idx ->
        TimePickerDialog(
            title = "选择提醒时间",
            initial = times.getOrElse(idx) { "09:00" },
            onDismiss = { pickIdx = null },
            onConfirm = { picked ->
                val copy = times.toMutableList()
                if (idx in copy.indices) copy[idx] = picked
                times = copy
                pickIdx = null
                error = null
            },
        )
    }
}

@Composable
fun MedAddScreen(vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var spec by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var doseUnit by remember { mutableStateOf("mg") }
    var doctor by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var freqType by remember { mutableStateOf("daily") }
    var times by remember { mutableStateOf(listOf("09:00")) }
    var meal by remember { mutableStateOf("不限") }
    var freqCount by remember { mutableStateOf(2) }
    var pickIdx by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun switchFreq(t: String) {
        freqType = t
        error = null
        when (t) {
            "prn" -> times = emptyList()
            "daily_n" -> times = resizeSlots(times, freqCount.coerceIn(2, 4))
            else -> times = listOf(times.firstOrNull() ?: "09:00")
        }
    }

    PageColumn {
        SectionCard("药物") {
            Field("药物名称（必填，按处方上的写法）", name, { name = it }, placeholder = "通用名或商品名", maxChars = 40)
            Field("规格（选填，如 10mg/片）", spec, { spec = it }, maxChars = 20)
            Field(
                "单次剂量（选填，只能填数字）", dose,
                { v -> doseInput(v)?.let { dose = it } },
                placeholder = "例如 10", maxChars = 6, keyboardType = KeyboardType.Decimal,
            )
            DoseUnitSelector(doseUnit) { doseUnit = it }
            Field("处方医生（选填）", doctor, { doctor = it }, maxChars = 20)
        }
        SectionCard("服用方案") {
            Text("频次", fontSize = 14.sp, color = Ink)
            val freqLabels = listOf("daily" to "每日一次", "daily_n" to "每日多次", "weekly" to "每周一次", "prn" to "按需")
            ChipRow(
                items = freqLabels.map { it.second },
                selected = setOf(freqLabels.first { it.first == freqType }.second),
                onToggle = { label -> switchFreq(freqLabels.first { it.second == label }.first) },
            )
            if (freqType == "daily_n") {
                Text("每日次数", fontSize = 14.sp, color = Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 4).forEach { n ->
                        SelectChip("$n 次", freqCount == n, {
                            freqCount = n
                            times = resizeSlots(times, n)
                            error = null
                        })
                    }
                }
            }
            if (freqType != "prn") {
                Text("提醒时间（点击选择）", fontSize = 14.sp, color = Ink)
                times.forEachIndexed { idx, t ->
                    TimeField(
                        label = if (freqType == "daily_n") "第 ${idx + 1} 次" else "提醒时间",
                        time = t,
                        onClick = { pickIdx = idx },
                    )
                }
            }
            Text("与进餐的关系（选填）", fontSize = 14.sp, color = Ink)
            ChipRow(
                items = listOf("不限", "餐前", "餐后", "睡前"),
                selected = setOf(meal),
                onToggle = { m -> meal = m },
            )
            Field("备注（选填）", note, { note = it }, maxChars = 200)
            error?.let { Text(it, fontSize = 12.sp, color = WarnRed, lineHeight = 18.sp) }
            Text("提醒从今天起按方案生成；今天开始前已经过去的时点不会补发。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
        }
        PrimaryButton("保存", {
            val nm = name.trim()
            val err = when {
                nm.isEmpty() -> "请填写药物名称"
                freqType == "daily_n" && times.size < 2 -> "每日多次至少需要两个时间"
                freqType != "prn" && times.isEmpty() -> "请选择提醒时间"
                freqType != "prn" && times.toSet().size != times.size -> "提醒时间不能重复，请调整其中一个"
                else -> null
            }
            error = err
            if (err == null) {
                vm.addDrugWithPlan(
                    nm, spec.trim(), doctor.trim(), note.trim(), dose.trim(), doseUnit,
                    freqType, if (freqType == "prn") emptyList() else times,
                    if (meal == "不限") "" else meal,
                ) { back() }
            }
        })
        Text(Texts.MED_ADVICE + " 本应用不提供剂量或换药建议。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
    }

    pickIdx?.let { idx ->
        TimePickerDialog(
            title = "选择提醒时间",
            initial = times.getOrElse(idx) { "09:00" },
            onDismiss = { pickIdx = null },
            onConfirm = { picked ->
                val copy = times.toMutableList()
                if (idx in copy.indices) copy[idx] = picked
                times = copy
                pickIdx = null
                error = null
            },
        )
    }
}

@Composable
private fun MedLogRow(log: MedLogEntity, onTake: () -> Unit, onSkip: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(fmtTime(log.scheduledAt), fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Medium)
            Text(
                when (log.status) {
                    "taken" -> "已服用" + (log.takenAt?.let { " " + fmtTime(it) } ?: "")
                    "skipped" -> "已跳过" + (log.reasonCode?.let { " · " + reasonLabel(it) } ?: "")
                    "missed" -> "漏服（未确认）" + (log.reasonCode?.let { " · " + reasonLabel(it) } ?: "")
                    else -> "待确认"
                },
                fontSize = 12.sp, color = Muted,
            )
        }
        when (log.status) {
            "pending" -> {
                TextButton(onClick = onTake) { Text("已服用", color = Slate, fontSize = 13.sp) }
                TextButton(onClick = onSkip) { Text("跳过", color = Muted, fontSize = 13.sp) }
            }
            "missed", "skipped" -> TextButton(onClick = onTake) {
                Text("补记已服", color = Slate, fontSize = 13.sp)
            }
        }
    }
}
