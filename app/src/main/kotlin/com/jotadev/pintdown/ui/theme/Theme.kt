package com.jotadev.pintdown.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jotadev.pintdown.data.settings.ThemeMode

/** The web app's design tokens (src/web/styles/index.css), one to one. */
@Immutable
data class PtColors(
    val paper: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val lineStrong: Color,
    val accent: Color,
    val accentHover: Color,
    val onAccent: Color,
    val danger: Color,
    val dangerSurface: Color,
    val isDark: Boolean,
)

val LightColors = PtColors(
    paper = Color(0xFFFAFAF7), surface = Color(0xFFF1F0EB), ink = Color(0xFF161615), muted = Color(0xFF6B6A66),
    line = Color(0xFFE6E4DE), lineStrong = Color(0xFFCFCCC4), accent = Color(0xFF2E6A4F), accentHover = Color(0xFF285D45),
    onAccent = Color(0xFFFAFAF7), danger = Color(0xFFA33A2B), dangerSurface = Color(0xFFF8EBE8), isDark = false,
)

val DarkColors = PtColors(
    paper = Color(0xFF111110), surface = Color(0xFF1B1B19), ink = Color(0xFFF1F0EB), muted = Color(0xFFA3A29C),
    line = Color(0xFF2A2A28), lineStrong = Color(0xFF3D3D3A), accent = Color(0xFF6FBF97), accentHover = Color(0xFF82CBA6),
    onAccent = Color(0xFF111110), danger = Color(0xFFF08A7A), dangerSurface = Color(0xFF2A1A17), isDark = true,
)

/** Radius 10 on controls, 14 on media, like the web. */
object PtShapes {
    val control = RoundedCornerShape(10.dp)
    val media = RoundedCornerShape(14.dp)
    val inner = RoundedCornerShape(8.dp)
}

val LocalPtColors = staticCompositionLocalOf { LightColors }

object Pt {
    val colors: PtColors @Composable get() = LocalPtColors.current
}

@Composable
fun PintDownTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, secondary = c.accent, onSecondary = c.onAccent,
            background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = c.surface, onSurfaceVariant = c.muted, surfaceContainer = c.surface,
            surfaceContainerLow = c.paper, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
            secondaryContainer = c.surface, onSecondaryContainer = c.ink,
            outline = c.lineStrong, outlineVariant = c.line, error = c.danger, errorContainer = c.dangerSurface,
            onErrorContainer = c.danger, inverseSurface = c.ink, inverseOnSurface = c.paper,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, secondary = c.accent, onSecondary = c.onAccent,
            background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = c.surface, onSurfaceVariant = c.muted, surfaceContainer = c.surface,
            surfaceContainerLow = c.paper, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
            secondaryContainer = c.surface, onSecondaryContainer = c.ink,
            outline = c.lineStrong, outlineVariant = c.line, error = c.danger, errorContainer = c.dangerSurface,
            onErrorContainer = c.danger, inverseSurface = c.ink, inverseOnSurface = c.paper,
        )
    }
    CompositionLocalProvider(LocalPtColors provides c) {
        MaterialTheme(
            colorScheme = scheme,
            typography = PtTypography,
            shapes = Shapes(small = PtShapes.inner, medium = PtShapes.control, large = PtShapes.media),
            content = content,
        )
    }
}
