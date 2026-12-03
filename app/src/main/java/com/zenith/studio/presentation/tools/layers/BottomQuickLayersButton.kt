package com.zenith.studio.presentation.tools.layers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.ZenithEmerald

/**
 * Compact docked Quick-Layers tab trigger integrated flush onto the top border edge of the
 * bottom inspector panel / bottom dock so it never blocks the canvas with an oversized floating square.
 * Visual height is sleek (~30.dp) inside an ergonomic 44.dp touch wrapper.
 */
@Composable
fun BottomQuickLayersButton(
    layerCount: Int,
    isBottomSheetOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .testTag("btn_bottom_quick_layers"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(tabShape)
                .background(if (isBottomSheetOpen) ActiveBorderWhite else ElevatedSlate.copy(alpha = 0.96f))
                .border(
                    width = 1.dp,
                    color = if (isBottomSheetOpen) ZenithEmerald else HairlineBorder,
                    shape = tabShape
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Layers,
                contentDescription = "Quick Layers Sheet",
                tint = if (isBottomSheetOpen) ObsidianBackground else ElectricCyan,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "Layers",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (isBottomSheetOpen) ObsidianBackground else TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (layerCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isBottomSheetOpen) ObsidianBackground else ElectricCyan.copy(alpha = 0.22f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = layerCount.coerceAtMost(99).toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = if (isBottomSheetOpen) ActiveBorderWhite else ElectricCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
