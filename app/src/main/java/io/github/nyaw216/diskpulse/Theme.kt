package io.github.nyaw216.diskpulse

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Milik siapa isi penyimpanannya. Ketiga warnanya sudah diuji untuk buta warna. */
enum class Zone { SYSTEM, APP, MINE }

/** Palet DiskPulse desktop, disetel untuk layar kecil. Teks minimal 4,5:1 (WCAG) dan sekitar 60 (APCA), batang dan ikon minimal 3:1. Tema terang dirancang sendiri, bukan kebalikan tema gelap. */
class Ink(
    val dark: Boolean, val canvas: Color, val sheet: Color, val raised: Color, val line: Color, val text: Color, val muted: Color,
    val used: Color, val green: Color, val onGreen: Color, val greenText: Color, val step: Color, val warn: Color, val red: Color, val onRed: Color,
    private val zones: List<Color>,
) {
    val onStep = Color(0xFF1C1400)
    fun of(zone: Zone) = zones[zone.ordinal]
}

private val Dark = Ink(
    true, Color(0xFF0E1114), Color(0xFF191E24), Color(0xFF262D35), Color(0xFF343D47), Color(0xFFEEF2F5), Color(0xFFB4BEC7),
    Color(0xFF5E6B79), Color(0xFF56D38C), Color(0xFF071A0F), Color(0xFF56D38C), Color(0xFFFFC94D), Color(0xFFF3BA50), Color(0xFFFF9084), Color(0xFF2A0603),
    listOf(Color(0xFF338CED), Color(0xFFE24D8B), Color(0xFFD28E05)),
)
private val Light = Ink(
    false, Color(0xFFF4F6F9), Color(0xFFFFFFFF), Color(0xFFE7ECF1), Color(0xFFCDD5DD), Color(0xFF111820), Color(0xFF525E6A),
    Color(0xFF98A4B0), Color(0xFF0C7D4A), Color.White, Color(0xFF087444), Color(0xFFFFBE2E), Color(0xFFA84B06), Color(0xFFCC261E), Color.White,
    listOf(Color(0xFF257DE0), Color(0xFFD9477F), Color(0xFFC78300)),
)

val LocalInk = staticCompositionLocalOf { Dark }
val LocalLanguage = staticCompositionLocalOf { Locale.ENGLISH }

val ink: Ink @Composable get() = LocalInk.current

private fun style(size: TextUnit, line: TextUnit, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size, lineHeight = line, fontWeight = weight, fontFeatureSettings = "tnum")

private val Type = Typography(
    displaySmall = style(42.sp, 48.sp, FontWeight.SemiBold),
    headlineLarge = style(30.sp, 36.sp, FontWeight.SemiBold),
    headlineMedium = style(24.sp, 30.sp, FontWeight.SemiBold),
    titleLarge = style(20.sp, 26.sp, FontWeight.SemiBold),
    titleMedium = style(16.sp, 22.sp, FontWeight.SemiBold),
    titleSmall = style(14.sp, 20.sp, FontWeight.SemiBold),
    bodyLarge = style(16.sp, 23.sp),
    bodyMedium = style(14.sp, 20.sp),
    bodySmall = style(12.sp, 16.sp),
    labelLarge = style(16.sp, 22.sp, FontWeight.SemiBold),
    labelMedium = style(12.sp, 16.sp, FontWeight.Medium),
    labelSmall = style(12.sp, 16.sp, FontWeight.Medium),
)

@Composable
fun isDark(theme: Theme) = theme == Theme.DARK || theme == Theme.SYSTEM && isSystemInDarkTheme()

@Composable
fun PulseTheme(theme: Theme, language: Locale, content: @Composable () -> Unit) {
    val c = if (isDark(theme)) Dark else Light
    val scheme = (if (c.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.green, onPrimary = c.onGreen, primaryContainer = c.raised, onPrimaryContainer = c.text,
        secondary = c.greenText, onSecondary = c.canvas, secondaryContainer = c.raised, onSecondaryContainer = c.text,
        background = c.canvas, onBackground = c.text, surface = c.canvas, onSurface = c.text, surfaceVariant = c.raised, onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.canvas, surfaceContainerLow = c.sheet, surfaceContainer = c.sheet, surfaceContainerHigh = c.sheet, surfaceContainerHighest = c.raised,
        surfaceTint = Color.Transparent, outline = c.muted, outlineVariant = c.line, error = c.red, onError = c.onRed, inverseSurface = c.text, inverseOnSurface = c.canvas, inversePrimary = c.greenText,
    )
    // Dengan papan ketik, tombol yang sedang dituju diberi cincin, karena selubung abu-abu bawaannya hampir tidak terlihat.
    CompositionLocalProvider(LocalInk provides c, LocalLanguage provides language, LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration) {
        MaterialTheme(scheme, shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)), typography = Type, content = content)
    }
}
