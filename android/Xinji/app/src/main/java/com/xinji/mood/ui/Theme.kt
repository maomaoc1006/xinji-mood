package com.xinji.mood.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box

val Ink = Color(0xFF2F3E46)
val Slate = Color(0xFF4A6572)
val Mist = Color(0xFFF6F7F7)
val MistCard = Color(0xFFFFFFFF)
val SoftBlue = Color(0xFF7C9BA8)
val PaleBlue = Color(0xFFE6EDF0)
val WarnYellow = Color(0xFFB98900)
val WarnOrange = Color(0xFFC2642A)
val WarnRed = Color(0xFFB3403A)
val GoodGreen = Color(0xFF4C7A5B)
val Muted = Color(0xFF7A878D)

private val scheme = lightColorScheme(
    primary = Slate,
    onPrimary = Color.White,
    primaryContainer = PaleBlue,
    onPrimaryContainer = Ink,
    secondary = SoftBlue,
    onSecondary = Color.White,
    background = Mist,
    onBackground = Ink,
    surface = MistCard,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEEF2F3),
    onSurfaceVariant = Muted,
    outline = Color(0xFFCBD5D9),
    outlineVariant = Color(0xFFE2E8EA),
    error = WarnRed,
)

@Composable
fun XinjiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Placeholder() {
    Scaffold { inner ->
        Box(
            Modifier
                .fillMaxSize()
                .background(Mist)
                .padding(inner),
        ) { Text("心迹", style = MaterialTheme.typography.headlineMedium) }
    }
}
