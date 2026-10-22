package com.suijian.notes.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.suijian.notes.domain.ThemeMode

val LocalSuijianColors = staticCompositionLocalOf { LightColors }

object SuijianTheme {
    val colors: SuijianColors
        @Composable @ReadOnlyComposable get() = LocalSuijianColors.current
}

private fun SuijianColors.toColorScheme() = if (isDark) {
    darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = accent,
        onSecondary = background,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        outline = borderStrong,
        outlineVariant = border,
        error = warning,
        onError = onDanger,
        errorContainer = warningContainer,
        onErrorContainer = onWarningContainer,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surfaceRaised,
        surfaceContainerHigh = surfaceRaised,
        surfaceContainerHighest = surfaceMuted,
    )
} else {
    lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = accent,
        onSecondary = Color_OnSage,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        outline = borderStrong,
        outlineVariant = border,
        error = warning,
        onError = onDanger,
        errorContainer = warningContainer,
        onErrorContainer = onWarningContainer,
        surfaceContainerLowest = surfaceRaised,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceRaised,
        surfaceContainerHighest = surfaceMuted,
    )
}

private val Color_OnSage = androidx.compose.ui.graphics.Color(0xFFFFFDF9)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radii.field),
    small = RoundedCornerShape(Radii.field),
    medium = RoundedCornerShape(Radii.button),
    large = RoundedCornerShape(Radii.card),
    extraLarge = RoundedCornerShape(Radii.sheet),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = TypeScale.display, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontSize = TypeScale.titleLarge, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = TypeScale.title, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = TypeScale.body, fontWeight = FontWeight.Medium, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = TypeScale.body, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = TypeScale.secondary, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = TypeScale.caption, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = TypeScale.secondary, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = TypeScale.caption, lineHeight = 16.sp),
)

@Composable
fun SuijianTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalSuijianColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(),
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
