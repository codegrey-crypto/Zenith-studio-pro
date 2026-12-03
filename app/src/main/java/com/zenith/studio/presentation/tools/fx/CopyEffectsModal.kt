package com.zenith.studio.presentation.tools.fx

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
import com.zenith.studio.data.models.FxEffectInstance

/**
 * Centered selective Copy Effects checklist modal triggered from the Effects panel `...` menu.
 * Every effect on the active layer is listed as a 48dp-tall checkbox row (checked by default)
 * with a Select All / Deselect All toggle, Cancel, and Copy action.
 */
@Composable
fun CopyEffectsModal(
    layerName: String,
    effects: List<FxEffectInstance>,
    onConfirmCopy: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val checkedMap = remember(effects) {
        mutableStateMapOf<String, Boolean>().apply {
            effects.forEach { put(it.id, true) }
        }
    }
    val selectedIds = checkedMap.filterValues { it }.keys
    val allSelected = effects.isNotEmpty() && selectedIds.size == effects.size
    val cardRadius = StudioThemeManager.uiCardCornerRadiusDp.dp
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cardRadius))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(cardRadius))
                .padding(16.dp)
                .testTag("copy_effects_modal"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Copy Effects",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "From '$layerName' • ${selectedIds.size}/${effects.size} selected",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable {
                            val nextState = !allSelected
                            effects.forEach { checkedMap[it.id] = nextState }
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("copy_effects_select_all_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (allSelected) "Deselect All" else "Select All",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Checklist rows (>=48dp touch height)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(effects, key = { it.id }) { fx ->
                    val isChecked = checkedMap[fx.id] == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(if (isChecked) ZenithEmerald.copy(alpha = 0.12f) else CardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isChecked) ZenithEmerald.copy(alpha = 0.6f) else HairlineBorder,
                                shape = RoundedCornerShape(btnRadius)
                            )
                            .clickable { checkedMap[fx.id] = !isChecked }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("copy_effect_row_${fx.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checkedMap[fx.id] = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = ZenithEmerald,
                                uncheckedColor = TextMuted,
                                checkmarkColor = ObsidianBackground
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fx.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${fx.category.label}${if (!fx.enabled) " • Muted" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable(onClick = onDismiss)
                        .testTag("copy_effects_cancel_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }

                val canCopy = selectedIds.isNotEmpty()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(if (canCopy) ZenithEmerald else CardSurfaceElevated)
                        .clickable(enabled = canCopy) { onConfirmCopy(selectedIds.toSet()) }
                        .testTag("copy_effects_confirm_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        tint = if (canCopy) ObsidianBackground else TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Copy (${selectedIds.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (canCopy) ObsidianBackground else TextMuted,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
