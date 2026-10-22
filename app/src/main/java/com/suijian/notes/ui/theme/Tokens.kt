package com.suijian.notes.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Semantic design tokens. Both themes expose the same names; UI code must not use raw hex values.
 *
 * Palette anchor values come from the product brief:
 * warm white #F7F6F2, ink green #26332E, sage #668575, mist blue #DCE8EA, terracotta #C97862.
 * #668575 on white is ~4.06:1, so it is used for large accents/brand marks only. Solid primary
 * buttons use deeper sage (#2F6B4F on warm white = 5.82:1, 6.19:1 on white) to meet WCAG AA.
 */
object Palette {
    val WarmWhite = Color(0xFFF7F6F2)
    val InkGreen = Color(0xFF26332E)
    val Sage = Color(0xFF668575)
    val MistBlue = Color(0xFFDCE8EA)
    val Terracotta = Color(0xFFC97862)
}

data class SuijianColors(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val border: Color,
    val borderStrong: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val accent: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val danger: Color,
    val onDanger: Color,
    val scrim: Color,
    val isDark: Boolean,
)

val LightColors = SuijianColors(
    background = Palette.WarmWhite,
    surface = Color(0xFFFFFDF9),
    surfaceRaised = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEFEEE8),
    textPrimary = Palette.InkGreen,
    textSecondary = Color(0xFF556E61), // 5.12:1 on warm white
    textTertiary = Color(0xFF5F7A6C), // 4.33:1 on warm white
    border = Color(0xFFDDDCD3),
    borderStrong = Color(0xFFC3C6BB),
    primary = Color(0xFF2F6B4F), // solid button background; 6.19:1 with white text
    onPrimary = Color(0xFFFFFDF9),
    primaryContainer = Palette.MistBlue,
    onPrimaryContainer = Palette.InkGreen,
    accent = Palette.Sage,
    warning = Color(0xFFA5513A), // 5.39:1 on white; terracotta darkened for text
    warningContainer = Color(0xFFF3E1DA),
    onWarningContainer = Color(0xFF5D2618),
    success = Color(0xFF2F6B4F),
    danger = Color(0xFFA5513A),
    onDanger = Color(0xFFFFFDF9),
    scrim = Color(0x66000000),
    isDark = false,
)

val DarkColors = SuijianColors(
    background = Color(0xFF16201C),
    surface = Color(0xFF1D2924),
    surfaceRaised = Color(0xFF24322C),
    surfaceMuted = Color(0xFF2C3A33),
    textPrimary = Color(0xFFE8EDE9),
    textSecondary = Color(0xFFAFC3B8), // 8.12:1 on surface
    textTertiary = Color(0xFF8FA69A), // 6.43:1 on background
    border = Color(0xFF3A4A42),
    borderStrong = Color(0xFF53685D),
    primary = Color(0xFFA8C7B7),
    onPrimary = Color(0xFF16201C),
    primaryContainer = Color(0xFF2E4037),
    onPrimaryContainer = Color(0xFFDCE8EA),
    accent = Color(0xFF8FBFA4),
    warning = Color(0xFFD89A86), // 7.07:1 on background
    warningContainer = Color(0xFF3B2822),
    onWarningContainer = Color(0xFFF2D7CD),
    success = Color(0xFF8FBFA4),
    danger = Color(0xFFD89A86),
    onDanger = Color(0xFF16201C),
    scrim = Color(0x99000000),
    isDark = true,
)

/** Spacing scale, in dp. Use these instead of ad-hoc paddings. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val huge = 48.dp
}

/** Corner radii: buttons are rectangles (~14dp), pills are reserved for chips/toggles, cards are moderate. */
object Radii {
    val button = 14.dp
    val card = 16.dp
    val field = 12.dp
    val pill = 999.dp
    val sheet = 24.dp
}

object Elevation {
    val flat = 0.dp
    val card = 1.dp
    val raised = 3.dp
}

object Motion {
    const val SHORT_MS = 120
    const val MEDIUM_MS = 220
    const val LONG_MS = 320
}

object TypeScale {
    val display = 28.sp
    val titleLarge = 22.sp
    val title = 18.sp
    val body = 16.sp
    val secondary = 14.sp
    val caption = 12.sp
}

object TouchTarget {
    val min = 48.dp
}
