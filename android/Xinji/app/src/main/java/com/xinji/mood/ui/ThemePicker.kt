package com.xinji.mood.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePicker(current: MoodTheme, onPick: (MoodTheme) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard(modifier = Modifier.clickable(role = Role.Button) { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("主题颜色", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Box(Modifier.size(20.dp).background(current.accent, CircleShape))
            Text(current.label, color = Slate)
            Chevron()
        }
    }
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("主题颜色", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { onPick(MoodTheme.JADE) }) { Text("恢复默认") }
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MoodTheme.entries.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { theme ->
                                val chosen = current == theme
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                        .background(if (chosen) PaleBlue else Color.Transparent)
                                        .selectable(chosen, role = Role.RadioButton) { onPick(theme) }
                                        .padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(36.dp).background(theme.accent, CircleShape), Alignment.Center) {
                                        if (chosen) Icon(Icons.Default.Check, null, tint = Color.White)
                                    }
                                    Text(theme.label, color = if (chosen) Slate else Ink)
                                }
                            }
                        }
                    }
                }
                PrimaryButton("完成", { open = false }, Modifier.padding(vertical = 16.dp))
            }
        }
    }
}
