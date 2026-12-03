package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald

data class StudioDropdownOption<T>(
    val value: T,
    val label: String,
    val badge: String? = null
)

/**
 * Reusable, theme-aware Compact Square Dropdown Trigger Button (`[ Prefix: Active Label ▾ ]`)
 * that replaces wide horizontal scrolling pill strips across Zenith Studio inspector panels.
 */
@Composable
fun <T> CompactStudioDropdown(
    selectedValue: T,
    options: List<StudioDropdownOption<T>>,
    onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    prefixLabel: String? = null,
    accentColor: Color = ZenithEmerald,
    testTag: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val activeOption = options.firstOrNull { it.value == selectedValue } ?: options.firstOrNull()

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(CardSurface)
                .border(
                    width = 1.dp,
                    color = if (expanded) accentColor else HairlineBorder,
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable { expanded = true }
                .padding(horizontal = 10.dp)
                .let { if (testTag != null) it.testTag(testTag) else it },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!prefixLabel.isNullOrBlank()) {
                    Text(
                        text = "$prefixLabel: ",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = TextMuted,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                Text(
                    text = activeOption?.label ?: "",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!activeOption?.badge.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = activeOption?.badge ?: "",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = "Open Dropdown",
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 165.dp, max = 260.dp)
                .heightIn(max = 310.dp)
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                DropdownMenuItem(
                    modifier = Modifier
                        .height(34.dp)
                        .background(if (isSelected) CardSurfaceElevated else Color.Transparent),
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = option.label,
                                fontSize = 11.5.sp,
                                color = if (isSelected) accentColor else TextPrimary,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!option.badge.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = option.badge,
                                    fontSize = 9.5.sp,
                                    color = if (isSelected) accentColor else TextSecondary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        onValueSelected(option.value)
                    }
                )
            }
        }
    }
}
