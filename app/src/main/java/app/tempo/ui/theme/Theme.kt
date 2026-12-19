package app.tempo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.tempo.R

/** Colour tokens, copied from the Tempo design prototype (`:root` and `.theme-dark`). */
@Immutable
data class TempoColors(
    val bg: Color,
    val surface: Color,
    val surfaceHover: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val ctaBg: Color,
    val ctaFg: Color,
    val accent: Color,
    val accentSoft: Color,
    val high: Color,
    val highSoft: Color,
    val med: Color,
    val medSoft: Color,
    val low: Color,
    val lowSoft: Color,
    val toastBg: Color,
    val toastFg: Color,
    val isDark: Boolean,
)

val LightTempo = TempoColors(
    bg = Color(0xFFFFFFFF), surface = Color(0xFFF5F4F0), surfaceHover = Color(0xFFECEAE3), line = Color(0xFFEBEAE6),
    ink = Color(0xFF121212), ink2 = Color(0xFF525257), ink3 = Color(0xFF86868B),
    ctaBg = Color(0xFF121212), ctaFg = Color(0xFFFFFFFF),
    accent = Color(0xFF1F6E4A), accentSoft = Color(0xFFEBF5F0),
    high = Color(0xFFC93B2B), highSoft = Color(0xFFFDF0EE),
    med = Color(0xFFB26B00), medSoft = Color(0xFFFEF6E7),
    low = Color(0xFF2352D8), lowSoft = Color(0xFFEEF2FD),
    toastBg = Color(0xFF141517), toastFg = Color(0xFFF7F7F5),
    isDark = false,
)

val DarkTempo = TempoColors(
    bg = Color(0xFF0F1012), surface = Color(0xFF1A1B1F), surfaceHover = Color(0xFF23252A), line = Color(0xFF232529),
    ink = Color(0xFFF4F4F5), ink2 = Color(0xFFA6A6AE), ink3 = Color(0xFF6E6E77),
    ctaBg = Color(0xFFF4F4F5), ctaFg = Color(0xFF0F1012),
    accent = Color(0xFF4CC38A), accentSoft = Color(0xFF162B21),
    high = Color(0xFFF06D5E), highSoft = Color(0xFF311B19),
    med = Color(0xFFE5A542), medSoft = Color(0xFF2E2414),
    low = Color(0xFF6A92FF), lowSoft = Color(0xFF1B2338),
    toastBg = Color(0xFFF4F4F5), toastFg = Color(0xFF0F1012),
    isDark = true,
)

@OptIn(ExperimentalTextApi::class)
private fun dmSans(weight: Int) = Font(
    R.font.dm_sans,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

@OptIn(ExperimentalTextApi::class)
private fun mono(weight: Int) = Font(
    R.font.jetbrains_mono,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Body and UI text. */
val DmSans = FontFamily(dmSans(400), dmSans(500), dmSans(600), dmSans(700))

/** Editorial headlines. */
val InstrumentSerif = FontFamily(Font(R.font.instrument_serif, FontWeight.Normal))

/** Numbers: times, counts, durations. */
val JetBrainsMono = FontFamily(mono(400), mono(500))

private val LocalTempo = staticCompositionLocalOf { LightTempo }

object Tempo {
    val colors: TempoColors
        @Composable @ReadOnlyComposable get() = LocalTempo.current
}

@Composable
fun TempoTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkTempo else LightTempo
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.bg, secondary = c.accent,
            background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
            surfaceVariant = c.surface, onSurfaceVariant = c.ink2, outline = c.line,
            surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surfaceHover,
            surfaceContainer = c.surface, surfaceContainerLow = c.bg,
            error = c.high,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.bg, secondary = c.accent,
            background = c.bg, onBackground = c.ink, surface = c.bg, onSurface = c.ink,
            surfaceVariant = c.surface, onSurfaceVariant = c.ink2, outline = c.line,
            surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surfaceHover,
            surfaceContainer = c.surface, surfaceContainerLow = c.bg,
            error = c.high,
        )
    }
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = DmSans),
        headlineLarge = base.headlineLarge.copy(fontFamily = InstrumentSerif),
        headlineMedium = base.headlineMedium.copy(fontFamily = InstrumentSerif),
        headlineSmall = base.headlineSmall.copy(fontFamily = InstrumentSerif),
        titleLarge = base.titleLarge.copy(fontFamily = DmSans),
        titleMedium = base.titleMedium.copy(fontFamily = DmSans),
        titleSmall = base.titleSmall.copy(fontFamily = DmSans),
        bodyLarge = base.bodyLarge.copy(fontFamily = DmSans),
        bodyMedium = base.bodyMedium.copy(fontFamily = DmSans),
        bodySmall = base.bodySmall.copy(fontFamily = DmSans),
        labelLarge = base.labelLarge.copy(fontFamily = DmSans),
        labelMedium = base.labelMedium.copy(fontFamily = DmSans),
        labelSmall = base.labelSmall.copy(fontFamily = DmSans),
    )
    CompositionLocalProvider(LocalTempo provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography) {
            CompositionLocalProvider(
                androidx.compose.material3.LocalTextStyle provides TextStyle(fontFamily = DmSans, color = c.ink),
                content = content,
            )
        }
    }
}
