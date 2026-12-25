package com.xinji.mood.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

const val THEME_KEY = "theme_color"

enum class MoodTheme(val key: String, val label: String, val accent: Color) {
    JADE("jade", "青绿", Color(0xFF21645F)),
    PINE("pine", "松绿", Color(0xFF34704D)),
    OLIVE("olive", "橄榄", Color(0xFF626C35)),
    SLATE("slate", "蓝灰", Color(0xFF4A6572)),
    OCEAN("ocean", "海蓝", Color(0xFF21689A)),
    INDIGO("indigo", "靛蓝", Color(0xFF4657A1)),
    VIOLET("violet", "紫罗兰", Color(0xFF78539C)),
    MAUVE("mauve", "藕紫", Color(0xFF895976)),
    ROSE("rose", "玫瑰", Color(0xFFA34364)),
    CLAY("clay", "陶橙", Color(0xFFAA502D)),
    CARAMEL("caramel", "焦糖", Color(0xFF8B601F)),
    GRAPHITE("graphite", "石墨", Color(0xFF484D56));

    companion object {
        fun from(key: String?) = entries.find { it.key == key } ?: JADE
    }
}

val Ink: Color @Composable get() = MaterialTheme.colorScheme.onSurface
val Slate: Color @Composable get() = MaterialTheme.colorScheme.primary
val Mist: Color @Composable get() = MaterialTheme.colorScheme.background
val PaleBlue: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

// Status colors stay independent of the journal palette.
val WarnYellow = Color(0xFF735600)
val WarnOrange = Color(0xFF994317)
val WarnRed = Color(0xFF9B312C)
val GoodGreen = Color(0xFF356445)

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
)

private fun palette(accent: Color): androidx.compose.material3.ColorScheme {
    fun tint(amount: Float, base: Color = Color.White) = Color(
        base.red + (accent.red - base.red) * amount,
        base.green + (accent.green - base.green) * amount,
        base.blue + (accent.blue - base.blue) * amount,
    )
    val ink = tint(.35f, Color(0xFF20252A))
    val wash = tint(.13f)
    val page = tint(.04f)
    return lightColorScheme(
        primary = accent, onPrimary = Color.White, primaryContainer = wash, onPrimaryContainer = ink,
        secondary = accent, onSecondary = Color.White, secondaryContainer = wash, onSecondaryContainer = ink,
        tertiary = accent, onTertiary = Color.White, tertiaryContainer = wash, onTertiaryContainer = ink,
        background = page, onBackground = ink, surface = Color.White, onSurface = ink,
        surfaceTint = accent, surfaceVariant = tint(.08f), onSurfaceVariant = tint(.30f, Color(0xFF62666A)),
        surfaceContainerLowest = Color.White, surfaceContainerLow = page, surfaceContainer = tint(.06f),
        surfaceContainerHigh = tint(.08f), surfaceContainerHighest = wash,
        outline = tint(.45f, Color(0xFF9BA2A4)), outlineVariant = tint(.22f), error = WarnRed,
    )
}

@Composable
fun XinjiTheme(theme: MoodTheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = remember(theme) { palette(theme.accent) }, typography = typography, content = content)
}
