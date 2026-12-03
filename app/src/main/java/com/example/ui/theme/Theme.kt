package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalStudioPalette = staticCompositionLocalOf { StudioPalette() }

val ZenithShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    val palette = StudioThemeManager.currentPalette
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.primaryAccent,
            onPrimary = palette.background,
            primaryContainer = palette.cardSurfaceElevated,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.secondaryAccent,
            onSecondary = palette.background,
            tertiary = AmberHandleGold,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.elevatedSlate,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.cardSurface,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.hairlineBorder,
            error = CoralDanger
        )
    } else {
        darkColorScheme(
            primary = palette.primaryAccent,
            onPrimary = palette.background,
            primaryContainer = palette.cardSurfaceElevated,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.secondaryAccent,
            onSecondary = palette.background,
            tertiary = AmberHandleGold,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.elevatedSlate,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.cardSurface,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.hairlineBorder,
            error = CoralDanger
        )
    }

    val activeTypography = StudioTypographyManager.currentTypography
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val dynamicShapes = Shapes(
        extraSmall = RoundedCornerShape((btnRadius * 0.75f).coerceAtLeast(0.dp)),
        small = RoundedCornerShape(btnRadius),
        medium = RoundedCornerShape(cardRadius),
        large = RoundedCornerShape((cardRadius * 1.25f).coerceAtMost(32.dp)),
        extraLarge = RoundedCornerShape((cardRadius * 1.5f).coerceAtMost(36.dp))
    )

    CompositionLocalProvider(LocalStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = activeTypography,
            shapes = dynamicShapes,
            content = content
        )
    }
}

