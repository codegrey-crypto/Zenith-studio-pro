package com.zenith.studio.presentation.tools.transform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.ArtboardModel
import com.zenith.studio.data.models.ArtboardPlacementDirection
import com.zenith.studio.data.models.RulerType
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@Composable
fun RulerControlSheet(
    artboard: ArtboardModel,
    config: com.zenith.studio.data.models.CanvasConfig = com.zenith.studio.data.models.CanvasConfig(),
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    com.zenithstudio.guidelines.RulerCalibrationSheet(
        artboard = artboard,
        config = config,
        onIntent = onIntent,
        modifier = modifier
    )
}

@Composable
fun ArtboardManagerModal(
    artboards: List<ArtboardModel>,
    activeIndex: Int,
    onIntent: (WorkspaceIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val activeAb = artboards.getOrElse(activeIndex) { artboards.first() }
    var newName by remember { mutableStateOf("Artboard ${artboards.size + 1}") }
    var widthText by remember { mutableStateOf(activeAb.widthPx.toString()) }
    var heightText by remember { mutableStateOf(activeAb.heightPx.toString()) }
    var spacingText by remember { mutableStateOf("100") }
    var direction by remember { mutableStateOf(ArtboardPlacementDirection.RIGHT) }

    fun spawnInDirection(dir: ArtboardPlacementDirection) {
        val w = widthText.toIntOrNull()?.coerceIn(64, 8000) ?: 1080
        val h = heightText.toIntOrNull()?.coerceIn(64, 8000) ?: 1350
        val margin = spacingText.toIntOrNull()?.coerceIn(0, 2000) ?: 100
        onIntent(
            WorkspaceIntent.AddArtboard(
                name = newName.ifBlank { "Artboard ${artboards.size + 1}" },
                direction = dir,
                widthPx = w,
                heightPx = h,
                spacingMarginPx = margin
            )
        )
        onDismiss()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Create New Side-by-Side Canvas",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "Canvas Name", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Width (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Height (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "Spacing Margin (px)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = spacingText,
                    onValueChange = { spacingText = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Directional Placement (Relative to Current)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )

            // 4-Way Directional Placement D-Pad (Matches Video 00:25 - 00:36)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // UP Button
                DpadDirectionButton(
                    label = "Up",
                    arrowSymbol = "^",
                    isSelected = direction == ArtboardPlacementDirection.ABOVE,
                    onClick = {
                        direction = ArtboardPlacementDirection.ABOVE
                        spawnInDirection(ArtboardPlacementDirection.ABOVE)
                    }
                )

                // LEFT + PAD + RIGHT Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DpadDirectionButton(
                        label = "Left",
                        arrowSymbol = "<",
                        isSelected = direction == ArtboardPlacementDirection.LEFT,
                        onClick = {
                            direction = ArtboardPlacementDirection.LEFT
                            spawnInDirection(ArtboardPlacementDirection.LEFT)
                        }
                    )

                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBackground)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "PAD",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    DpadDirectionButton(
                        label = "Right",
                        arrowSymbol = ">",
                        isSelected = direction == ArtboardPlacementDirection.RIGHT,
                        onClick = {
                            direction = ArtboardPlacementDirection.RIGHT
                            spawnInDirection(ArtboardPlacementDirection.RIGHT)
                        }
                    )
                }

                // DOWN Button
                DpadDirectionButton(
                    label = "Down",
                    arrowSymbol = "v",
                    isSelected = direction == ArtboardPlacementDirection.BELOW,
                    onClick = {
                        direction = ArtboardPlacementDirection.BELOW
                        spawnInDirection(ArtboardPlacementDirection.BELOW)
                    }
                )
            }

            Button(
                onClick = { spawnInDirection(direction) },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Spawn Canvas (${direction.label})", fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun DpadDirectionButton(
    label: String,
    arrowSymbol: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(82.dp)
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) CardSurfaceElevated else CardSurface)
            .border(
                width = 1.dp,
                color = if (isSelected) ZenithEmerald else HairlineBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = arrowSymbol,
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) ZenithEmerald else TextPrimary,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) ZenithEmerald else TextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

