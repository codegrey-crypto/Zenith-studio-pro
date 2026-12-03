package com.zenith.studio.presentation.tools.layers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerBlendMode
import com.zenith.studio.effects.blending.BlendCategory
import com.zenith.studio.effects.blending.BlendModeCatalog

/**
 * Categorized Blend Mode dropdown trigger + menu shared by both the Layers Popover
 * (compact pill trigger beside Clip/Excl/aLock) and the Bottom Blend Panel (full-width selector).
 * Groups all modes cleanly under Normal, Darken, Lighten, Contrast, Inversion, Component, and Mask.
 */
@Composable
fun BlendModeDropdown(
    currentMode: LayerBlendMode,
    onSelectMode: (LayerBlendMode) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "blend_dropdown"
) {
    var expanded by remember { mutableStateOf(false) }
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    val isNonNormal = currentMode != LayerBlendMode.NORMAL

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .then(if (compact) Modifier else Modifier.fillMaxWidth())
                .heightIn(min = if (compact) 36.dp else 48.dp)
                .clip(RoundedCornerShape(btnRadius))
                .background(if (isNonNormal) ElectricCyan.copy(alpha = 0.14f) else CardSurface)
                .border(
                    width = 1.dp,
                    color = if (isNonNormal) ElectricCyan else HairlineBorder,
                    shape = RoundedCornerShape(btnRadius)
                )
                .clickable { expanded = true }
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 6.dp)
                .testTag("${testTagPrefix}_trigger"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = currentMode.label,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                color = if (isNonNormal) ElectricCyan else TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (compact) Modifier else Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Choose Blend Mode",
                tint = if (isNonNormal) ElectricCyan else TextSecondary,
                modifier = Modifier.size(if (compact) 16.dp else 20.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .width(248.dp)
                .heightIn(max = 360.dp)
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                .testTag("${testTagPrefix}_menu")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
            ) {
                BlendCategory.entries.forEach { category ->
                    val modes = BlendModeCatalog.modesInCategory(category)
                    if (modes.isNotEmpty()) {
                        Text(
                            text = category.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        modes.forEach { mode ->
                            val spec = BlendModeCatalog.specOf(mode)
                            val isSelected = mode == currentMode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .background(if (isSelected) ZenithEmerald.copy(alpha = 0.16f) else ElevatedSlate)
                                    .clickable {
                                        expanded = false
                                        onSelectMode(mode)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("${testTagPrefix}_item_${mode.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) ZenithEmerald else TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (spec.description.isNotBlank()) {
                                        Text(
                                            text = spec.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ZenithEmerald),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active Blend Mode",
                                            tint = ObsidianBackground,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                                .background(CardSurfaceElevated)
                        )
                    }
                }
            }
        }
    }
}
