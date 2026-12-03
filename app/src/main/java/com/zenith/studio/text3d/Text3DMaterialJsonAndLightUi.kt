package com.zenith.studio.text3d

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import kotlin.math.hypot
import kotlin.math.roundToInt

private val ModalLimeAccent = Color(0xFFA3E635)

/**
 * AI-Ready JSON Material & Texture Preset Import Modal.
 * Accepts pasted JSON text or `.json` file upload, validates strictly with inline error feedback
 * without ever crashing the 3D viewport, and applies/saves valid presets offline.
 */
@Composable
internal fun Text3DMaterialJsonModal(
    initialJsonText: String,
    externalError: String?,
    onImportJsonFileClick: () -> Unit,
    onApplyValidPreset: (ParsedText3DMaterialJson) -> Unit,
    onDismiss: () -> Unit
) {
    var jsonDraft by remember(initialJsonText) { mutableStateOf(initialJsonText) }
    var inlineError by remember(externalError) { mutableStateOf(externalError) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(18.dp))
                .background(ElevatedSlate)
                .border(1.dp, HairlineBorder, RoundedCornerShape(18.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = ModalLimeAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Paste / Import Material JSON",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "AI-ready single or dual-zone PBR, glass & procedural texture preset",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextSecondary
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("btn_text3d_json_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close JSON Modal", tint = TextSecondary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onImportJsonFileClick,
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ModalLimeAccent),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_text3d_json_upload_file")
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upload .JSON", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                }
                Button(
                    onClick = {
                        jsonDraft = Text3DMaterialJsonCodec.SAMPLE_TEMPLATE_JSON
                        inlineError = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = ElectricCyan),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_text3d_json_sample")
                ) {
                    Text("Load AI Sample", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                }
            }

            if (!inlineError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF3A1820))
                        .border(1.dp, CoralDanger, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("banner_text3d_json_error")
                ) {
                    Text(
                        text = inlineError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFB4AB),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            OutlinedTextField(
                value = jsonDraft,
                onValueChange = {
                    jsonDraft = it
                    inlineError = null
                },
                label = { Text("Text3DMaterialJSON", style = MaterialTheme.typography.labelSmall) },
                placeholder = {
                    Text(
                        text = "{ \"name\": \"Chrome Glass\", \"mode\": \"single\", \"pbr\": { \"transmission\": 0.9, \"iridescence\": 0.8 } }",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                ),
                minLines = 8,
                maxLines = 13,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ModalLimeAccent,
                    unfocusedBorderColor = HairlineBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = ModalLimeAccent
                ),
                modifier = Modifier.fillMaxWidth().testTag("input_text3d_material_json")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurface, contentColor = TextSecondary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        when (val result = Text3DMaterialJsonCodec.parseAndValidate(jsonDraft)) {
                            is MaterialJsonValidationResult.Success -> {
                                inlineError = null
                                onApplyValidPreset(result.parsed)
                            }
                            is MaterialJsonValidationResult.Failure -> {
                                inlineError = result.message
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ModalLimeAccent, contentColor = ObsidianBackground),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("btn_text3d_json_apply")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Validate & Apply", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

/**
 * Interactive Touch-Friendly 2D Light Position Pad (`X` horizontal, `Y` vertical in `[-3.5, +3.5]`).
 * Displays all active studio lights; tapping or dragging repositions the active light in real time.
 */
@Composable
internal fun Text3DLightPad2D(
    lights: List<Text3DStudioLight>,
    selectedLightId: String,
    onSelectLight: (String) -> Unit,
    onMoveSelectedLight: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeLight = lights.firstOrNull { it.id == selectedLightId } ?: lights.firstOrNull()
    val range = 3.5f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "2D LIGHT POSITION PAD (DRAG X / Y)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.ExtraBold
            )
            if (activeLight != null) {
                Text(
                    text = "X:${(activeLight.x * 10f).roundToInt() / 10f}  Y:${(activeLight.y * 10f).roundToInt() / 10f}  Z:${(activeLight.z * 10f).roundToInt() / 10f}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                    color = ModalLimeAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                .pointerInput(lights, selectedLightId) {
                    detectTapGestures { offset ->
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        // Check if user tapped close to another light handle to select it
                        val tappedLight = lights.minByOrNull { l ->
                            val lx = ((l.x / range) * 0.44f + 0.5f) * w
                            val ly = (0.5f - (l.y / range) * 0.44f) * h
                            hypot(offset.x - lx, offset.y - ly)
                        }
                        if (tappedLight != null) {
                            val lx = ((tappedLight.x / range) * 0.44f + 0.5f) * w
                            val ly = (0.5f - (tappedLight.y / range) * 0.44f) * h
                            if (hypot(offset.x - lx, offset.y - ly) < 34f && tappedLight.id != selectedLightId) {
                                onSelectLight(tappedLight.id)
                                return@detectTapGestures
                            }
                        }
                        val nextX = (((offset.x / w) - 0.5f) / 0.44f * range).coerceIn(-range, range)
                        val nextY = ((0.5f - (offset.y / h)) / 0.44f * range).coerceIn(-range, range)
                        onMoveSelectedLight(nextX, nextY)
                    }
                }
                .pointerInput(selectedLightId) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val nextX = (((change.position.x / w) - 0.5f) / 0.44f * range).coerceIn(-range, range)
                        val nextY = ((0.5f - (change.position.y / h)) / 0.44f * range).coerceIn(-range, range)
                        onMoveSelectedLight(nextX, nextY)
                    }
                }
                .testTag("pad_text3d_light_xy")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f

                // Subtle studio radar rings & crosshairs
                val gridColor = Color(0xFF242D42)
                drawLine(gridColor, Offset(cx, 8f), Offset(cx, size.height - 8f), strokeWidth = 1.dp.toPx())
                drawLine(gridColor, Offset(8f, cy), Offset(size.width - 8f, cy), strokeWidth = 1.dp.toPx())
                val ringR = minOf(size.width, size.height) * 0.36f
                drawCircle(
                    color = gridColor,
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                )
                drawCircle(color = Color(0xFF334155), radius = 6.dp.toPx(), center = Offset(cx, cy))

                // Draw each active light with ray to center
                lights.forEach { light ->
                    val lx = ((light.x / range) * 0.44f + 0.5f) * size.width
                    val ly = (0.5f - (light.y / range) * 0.44f) * size.height
                    val pt = Offset(lx, ly)
                    val lCol = Color(light.colorArgb.toInt())
                    val isSel = light.id == selectedLightId

                    drawLine(
                        color = lCol.copy(alpha = if (isSel) 0.72f else 0.30f),
                        start = pt,
                        end = Offset(cx, cy),
                        strokeWidth = if (isSel) 1.8.dp.toPx() else 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                    // Glow halo
                    drawCircle(
                        color = lCol.copy(alpha = if (isSel) 0.28f else 0.14f),
                        radius = if (isSel) 18.dp.toPx() else 12.dp.toPx(),
                        center = pt
                    )
                    // Core sphere handle
                    drawCircle(
                        color = lCol,
                        radius = if (isSel) 9.dp.toPx() else 6.dp.toPx(),
                        center = pt
                    )
                    if (isSel) {
                        drawCircle(
                            color = ModalLimeAccent,
                            radius = 12.5.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }

            // Center subject indicator
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CardSurface.copy(alpha = 0.82f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Center = 3D Text (0, 0)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextSecondary
                )
            }
        }
    }
}

/**
 * Interactive 3D Viewport Light Gizmos overlay (preview-only; NEVER included in exported PNG).
 * Projects each active light's world position and `(0,0,0)` target through the exact studio camera.
 */
internal fun DrawScope.drawViewportLightGizmos(
    lights: List<Text3DStudioLight>,
    selectedLightId: String,
    state: Text3DStudioState
) {
    val origin = Text3DPbrSession.projectWorldPointToViewport(0f, 0f, 0f, state, size.width, size.height)
        ?: (size.width * 0.5f to size.height * 0.5f)
    val originOffset = Offset(origin.first, origin.second)

    lights.take(Text3DStudioLight.MAX_LIGHTS).forEach { light ->
        val projected = Text3DPbrSession.projectWorldPointToViewport(
            worldX = light.x,
            worldY = light.y,
            worldZ = light.z,
            state = state,
            viewportW = size.width,
            viewportH = size.height
        ) ?: return@forEach

        val pad = 16.dp.toPx()
        val pt = Offset(
            x = projected.first.coerceIn(pad, (size.width - pad).coerceAtLeast(pad)),
            y = projected.second.coerceIn(pad, (size.height - pad).coerceAtLeast(pad))
        )
        val lCol = Color(light.colorArgb.toInt())
        val isSel = light.id == selectedLightId

        // Direction ray to (0, 0, 0)
        drawLine(
            color = lCol.copy(alpha = if (isSel) 0.78f else 0.36f),
            start = pt,
            end = originOffset,
            strokeWidth = if (isSel) 1.6.dp.toPx() else 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
        )
        // Outer glow
        drawCircle(
            color = lCol.copy(alpha = if (isSel) 0.34f else 0.16f),
            radius = if (isSel) 16.dp.toPx() else 11.dp.toPx(),
            center = pt
        )
        // Glowing sphere handle
        drawCircle(
            color = lCol,
            radius = if (isSel) 7.5.dp.toPx() else 5.dp.toPx(),
            center = pt
        )
        if (isSel) {
            drawCircle(
                color = ModalLimeAccent,
                radius = 10.5.dp.toPx(),
                center = pt,
                style = Stroke(width = 1.8.dp.toPx())
            )
        }
    }
}
