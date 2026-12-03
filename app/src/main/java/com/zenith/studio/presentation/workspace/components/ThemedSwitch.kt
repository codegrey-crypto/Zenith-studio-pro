package com.zenith.studio.presentation.workspace.components

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.ui.theme.StudioThemeManager

/**
 * Single theme-reactive toggle switch bound directly to [StudioThemeManager.currentPalette].
 *
 * Replaces all hardcoded green or unstyled M3 `Switch(...)` calls across the app so switching
 * Studio Theme presets or custom accent colors recolors every switch immediately with zero reload.
 */
@Composable
fun ThemedSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    thumbContent: (@Composable () -> Unit)? = null
) {
    val palette = StudioThemeManager.currentPalette
    val activeTrack = palette.primaryAccent
    val activeThumb = if (activeTrack.luminance() > 0.45f) {
        Color(0xFF0A0E14)
    } else {
        Color.White
    }
    val inactiveTrack = palette.cardSurfaceElevated
    val inactiveBorder = palette.hairlineBorder
    val inactiveThumb = palette.textSecondary

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = thumbContent,
        colors = SwitchDefaults.colors(
            checkedThumbColor = activeThumb,
            checkedTrackColor = activeTrack,
            checkedBorderColor = activeTrack,
            uncheckedThumbColor = inactiveThumb,
            uncheckedTrackColor = inactiveTrack,
            uncheckedBorderColor = inactiveBorder,
            disabledCheckedThumbColor = activeThumb.copy(alpha = 0.45f),
            disabledCheckedTrackColor = activeTrack.copy(alpha = 0.32f),
            disabledCheckedBorderColor = activeTrack.copy(alpha = 0.25f),
            disabledUncheckedThumbColor = inactiveThumb.copy(alpha = 0.35f),
            disabledUncheckedTrackColor = inactiveTrack.copy(alpha = 0.45f),
            disabledUncheckedBorderColor = inactiveBorder.copy(alpha = 0.35f)
        )
    )
}
