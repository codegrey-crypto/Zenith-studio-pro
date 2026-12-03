package com.zenith.studio.presentation.tools.fx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ThreeDBevelStyle
import com.zenith.studio.data.models.ThreeDExtrusionState
import com.zenith.studio.data.models.ThreeDLightItem
import com.zenith.studio.data.models.ThreeDMode
import com.zenith.studio.data.models.ThreeDShadowPosition
import com.zenith.studio.data.models.ThreeDSideColorMode
import com.zenith.studio.presentation.tools.inspector.HorizontalRulerScrubber
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.canvas.LocalTransientGestureState
import com.zenith.studio.presentation.workspace.components.ThemedSwitch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val MATERIAL_COLOR_SWATCHES = listOf(
    0xFF059669L, 0xFF06B6D4L, 0xFF3B82F6L, 0xFF8B5CF6L,
    0xFFEC4899L, 0xFFF59E0BL, 0xFFE2E8F0L, 0xFF1E293BL
)

private val LIGHT_COLOR_SWATCHES = listOf(
    0xFFFFFFFFL, 0xFFFFF4D6L, 0xFFD9F3FFL, 0xFFFFC7E5L, 0xFFA7F3D0L, 0xFFFDE68AL
)

@Composable
fun ThreeDMaterialsPanel(
    activeLayer: LayerModel?,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val transient = LocalTransientGestureState.current
    val committedState = activeLayer?.threeD ?: ThreeDExtrusionState()
    val liveOverride = if (activeLayer != null && transient?.liveThreeDLayerId == activeLayer.id) {
        transient.liveThreeDOverride
    } else null
    val td = liveOverride ?: committedState

    // 0 = Object, 1 = Materials, 2 = Lighting
    var innerTab by remember { mutableIntStateOf(0) }
    var selectedLightId by remember(activeLayer?.id) {
        mutableStateOf(td.activeLights().first().id)
    }

    fun emitLive(next: ThreeDExtrusionState) {
        val id = activeLayer?.id ?: return
        transient?.updateLiveThreeD(id, next)
    }

    fun commit(next: ThreeDExtrusionState) {
        transient?.clearLiveThreeD()
        onIntent(WorkspaceIntent.UpdateThreeDState(next))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Master Enable 3D toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
                .border(1.dp, if (td.enabled) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "3D & Materials Engine",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (td.enabled) "Active: ${td.mode.label} • True 3D Mesh + PBR" else "Enable for shapes, text, images & groups",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (td.enabled) ZenithEmerald else TextMuted
                )
            }
            ThemedSwitch(
                checked = td.enabled,
                onCheckedChange = { checked ->
                    if (checked) {
                        val nextMode = if (td.mode == ThreeDMode.OFF) ThreeDMode.EXTRUDE else td.mode
                        commit(com.zenith.studio.domain.three3d.Layer3DGeometryEngine.applySmartDefaultTilt(td, nextMode))
                    } else {
                        commit(td.copy(enabled = false))
                    }
                },
                modifier = Modifier.testTag("switch_3d_materials_enable")
            )
        }

        // 3 Sub-Tabs: Object | Materials | Lighting
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0 to "Object", 1 to "Materials", 2 to "Lighting").forEach { (idx, title) ->
                val active = innerTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) ZenithEmerald else CardSurface)
                        .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(9.dp))
                        .clickable { innerTab = idx }
                        .testTag("tab_3d_${title.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        when (innerTab) {
            0 -> ObjectSubTab(td = td, onLive = ::emitLive, onCommit = ::commit)
            1 -> MaterialsSubTab(td = td, onLive = ::emitLive, onCommit = ::commit)
            2 -> LightingSubTab(
                td = td,
                selectedLightId = selectedLightId,
                onSelectLight = { selectedLightId = it },
                onLive = ::emitLive,
                onCommit = ::commit
            )
        }
    }
}

@Composable
private fun ObjectSubTab(
    td: ThreeDExtrusionState,
    onLive: (ThreeDExtrusionState) -> Unit,
    onCommit: (ThreeDExtrusionState) -> Unit
) {
    // 3D Geometry Mode selector: Plane | Extrude | Inflate | Revolve
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(ThreeDMode.PLANE, ThreeDMode.EXTRUDE, ThreeDMode.INFLATE, ThreeDMode.REVOLVE).forEach { mode ->
            val selected = td.enabled && td.mode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) ElectricCyan else CardSurface)
                    .border(1.dp, if (selected) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        onCommit(com.zenith.studio.domain.three3d.Layer3DGeometryEngine.applySmartDefaultTilt(td, mode))
                    }
                    .testTag("btn_3d_mode_${mode.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (selected) ObsidianBackground else TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }

    // Mode-specific geometry controls
    when (td.mode) {
        ThreeDMode.EXTRUDE -> {
            HorizontalRulerScrubber(
                label = "Extrude Depth",
                value = td.extrusionDepth,
                valueRange = 0f..300f,
                defaultValue = 30f,
                unitSuffix = " px",
                accentColor = ZenithEmerald,
                onLiveChange = { onLive(td.copy(enabled = true, extrusionDepth = it)) },
                onCommit = { onCommit(td.copy(enabled = true, extrusionDepth = it)) }
            )
            HorizontalRulerScrubber(
                label = "Twist",
                value = td.twistDeg,
                valueRange = -360f..360f,
                defaultValue = 0f,
                unitSuffix = "°",
                accentColor = ElectricCyan,
                onLiveChange = { onLive(td.copy(enabled = true, twistDeg = it)) },
                onCommit = { onCommit(td.copy(enabled = true, twistDeg = it)) }
            )
            HorizontalRulerScrubber(
                label = "Taper",
                value = td.taper * 100f,
                valueRange = 20f..200f,
                defaultValue = 100f,
                unitSuffix = "%",
                accentColor = ZenithEmerald,
                onLiveChange = { onLive(td.copy(enabled = true, taper = it / 100f)) },
                onCommit = { onCommit(td.copy(enabled = true, taper = it / 100f)) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cap Solid (Closed Front & Back)", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                ThemedSwitch(
                    checked = td.capSolid,
                    onCheckedChange = { onCommit(td.copy(enabled = true, capSolid = it)) },
                    modifier = Modifier.testTag("switch_3d_cap_solid")
                )
            }
            Text("Bevel Shape", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ThreeDBevelStyle.entries.forEach { style ->
                    val active = td.bevelStyle == style
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) ActiveBorderWhite else CardSurface)
                            .border(1.dp, if (active) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { onCommit(td.copy(enabled = true, bevelStyle = style)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("btn_3d_bevel_${style.name.lowercase()}")
                    ) {
                        Text(
                            text = style.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (active) ObsidianBackground else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (td.bevelStyle != ThreeDBevelStyle.NONE) {
                HorizontalRulerScrubber(
                    label = "Bevel Width",
                    value = td.bevelWidth,
                    valueRange = 0f..28f,
                    defaultValue = 4f,
                    unitSuffix = " px",
                    accentColor = ElectricCyan,
                    onLiveChange = { onLive(td.copy(enabled = true, bevelWidth = it)) },
                    onCommit = { onCommit(td.copy(enabled = true, bevelWidth = it)) }
                )
                HorizontalRulerScrubber(
                    label = "Bevel Height",
                    value = td.bevelHeight,
                    valueRange = 0f..28f,
                    defaultValue = 4f,
                    unitSuffix = " px",
                    accentColor = ElectricCyan,
                    onLiveChange = { onLive(td.copy(enabled = true, bevelHeight = it)) },
                    onCommit = { onCommit(td.copy(enabled = true, bevelHeight = it)) }
                )
            }
        }

        ThreeDMode.INFLATE -> {
            HorizontalRulerScrubber(
                label = "Inflate Depth",
                value = td.extrusionDepth,
                valueRange = 4f..220f,
                defaultValue = 36f,
                unitSuffix = " px",
                accentColor = ZenithEmerald,
                onLiveChange = { onLive(td.copy(enabled = true, extrusionDepth = it)) },
                onCommit = { onCommit(td.copy(enabled = true, extrusionDepth = it)) }
            )
            HorizontalRulerScrubber(
                label = "Inflate Volume",
                value = td.inflateVolume * 100f,
                valueRange = 5f..120f,
                defaultValue = 65f,
                unitSuffix = "%",
                accentColor = ElectricCyan,
                onLiveChange = { onLive(td.copy(enabled = true, inflateVolume = it / 100f)) },
                onCommit = { onCommit(td.copy(enabled = true, inflateVolume = it / 100f)) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Inflate Both Sides", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                ThemedSwitch(
                    checked = td.inflateBothSides,
                    onCheckedChange = { onCommit(td.copy(enabled = true, inflateBothSides = it)) },
                    modifier = Modifier.testTag("switch_3d_inflate_both")
                )
            }
        }

        ThreeDMode.REVOLVE -> {
            HorizontalRulerScrubber(
                label = "Revolve Angle",
                value = td.revolveAngleDeg,
                valueRange = 15f..360f,
                defaultValue = 360f,
                unitSuffix = "°",
                accentColor = ZenithEmerald,
                onLiveChange = { onLive(td.copy(enabled = true, revolveAngleDeg = it)) },
                onCommit = { onCommit(td.copy(enabled = true, revolveAngleDeg = it)) }
            )
            HorizontalRulerScrubber(
                label = "Axis Offset",
                value = td.revolveOffsetPx,
                valueRange = -100f..180f,
                defaultValue = 0f,
                unitSuffix = " px",
                accentColor = ElectricCyan,
                onLiveChange = { onLive(td.copy(enabled = true, revolveOffsetPx = it)) },
                onCommit = { onCommit(td.copy(enabled = true, revolveOffsetPx = it)) }
            )
        }

        ThreeDMode.PLANE, ThreeDMode.OFF -> Unit
    }

    // Rotation Presets
    Text("Rotation Presets", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
    val rotPresets = remember {
        listOf(
            Triple("Front", 0f, 0f) to 0f,
            Triple("Iso Top", 45f, 35f) to -30f,
            Triple("Iso Left", 25f, -35f) to 8f,
            Triple("Iso Right", 25f, 35f) to -8f,
            Triple("Off-Axis", -18f, -26f) to 6f
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rotPresets.forEach { (preset, rz) ->
            val (label, rx, ry) = preset
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        onCommit(td.copy(enabled = true, rotateX = rx, rotateY = ry, rotateZ = rz))
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("btn_3d_rot_${label.lowercase().replace(" ", "_")}")
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        }
    }

    HorizontalRulerScrubber(
        label = "Rotate X",
        value = td.rotateX,
        valueRange = -180f..180f,
        defaultValue = 0f,
        unitSuffix = "°",
        accentColor = ZenithEmerald,
        onLiveChange = { onLive(td.copy(enabled = true, rotateX = it)) },
        onCommit = { onCommit(td.copy(enabled = true, rotateX = it)) }
    )
    HorizontalRulerScrubber(
        label = "Rotate Y",
        value = td.rotateY,
        valueRange = -180f..180f,
        defaultValue = 0f,
        unitSuffix = "°",
        accentColor = ElectricCyan,
        onLiveChange = { onLive(td.copy(enabled = true, rotateY = it)) },
        onCommit = { onCommit(td.copy(enabled = true, rotateY = it)) }
    )
    HorizontalRulerScrubber(
        label = "Rotate Z",
        value = td.rotateZ,
        valueRange = -180f..180f,
        defaultValue = 0f,
        unitSuffix = "°",
        accentColor = ElectricCyan,
        onLiveChange = { onLive(td.copy(enabled = true, rotateZ = it)) },
        onCommit = { onCommit(td.copy(enabled = true, rotateZ = it)) }
    )
    HorizontalRulerScrubber(
        label = "Perspective",
        value = td.perspectiveFov,
        valueRange = 300f..2200f,
        defaultValue = 800f,
        unitSuffix = " mm",
        accentColor = ZenithEmerald,
        onLiveChange = { onLive(td.copy(enabled = true, perspectiveFov = it)) },
        onCommit = { onCommit(td.copy(enabled = true, perspectiveFov = it)) }
    )
}

@Composable
private fun MaterialsSubTab(
    td: ThreeDExtrusionState,
    onLive: (ThreeDExtrusionState) -> Unit,
    onCommit: (ThreeDExtrusionState) -> Unit
) {
    Text("Surface Presets", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val presets = listOf(
            "Matte Clay" to Triple(0.85f, 0.0f, 0.0f),
            "Glossy Plastic" to Triple(0.22f, 0.05f, 0.55f),
            "Brushed Metal" to Triple(0.32f, 0.92f, 0.15f),
            "Glassy Coat" to Triple(0.08f, 0.25f, 1.0f)
        )
        presets.forEach { (name, vals) ->
            val presetSelected = td.enabled &&
                kotlin.math.abs(td.roughness - vals.first) < 0.04f &&
                kotlin.math.abs(td.metallic - vals.second) < 0.04f &&
                kotlin.math.abs(td.clearcoat - vals.third) < 0.04f
            val presetTag = "btn_3d_preset_${name.lowercase().replace(" ", "_")}"
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (presetSelected) ZenithEmerald else CardSurface)
                    .border(1.dp, if (presetSelected) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        onCommit(
                            td.copy(
                                enabled = true,
                                roughness = vals.first,
                                metallic = vals.second,
                                clearcoat = vals.third
                            )
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag(presetTag)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (presetSelected) ObsidianBackground else TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    HorizontalRulerScrubber(
        label = "Roughness",
        value = td.roughness * 100f,
        valueRange = 5f..100f,
        defaultValue = 35f,
        unitSuffix = "%",
        accentColor = ZenithEmerald,
        onLiveChange = { onLive(td.copy(enabled = true, roughness = it / 100f)) },
        onCommit = { onCommit(td.copy(enabled = true, roughness = it / 100f)) }
    )
    HorizontalRulerScrubber(
        label = "Metallic",
        value = td.metallic * 100f,
        valueRange = 0f..100f,
        defaultValue = 10f,
        unitSuffix = "%",
        accentColor = ElectricCyan,
        onLiveChange = { onLive(td.copy(enabled = true, metallic = it / 100f)) },
        onCommit = { onCommit(td.copy(enabled = true, metallic = it / 100f)) }
    )
    HorizontalRulerScrubber(
        label = "Clearcoat",
        value = td.clearcoat * 100f,
        valueRange = 0f..100f,
        defaultValue = 25f,
        unitSuffix = "%",
        accentColor = ElectricCyan,
        onLiveChange = { onLive(td.copy(enabled = true, clearcoat = it / 100f)) },
        onCommit = { onCommit(td.copy(enabled = true, clearcoat = it / 100f)) }
    )

    Text("Extrusion Side Material", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ThreeDSideColorMode.entries.forEach { mode ->
            val sel = td.sideColorMode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) ActiveBorderWhite else CardSurface)
                    .border(1.dp, if (sel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable {
                        onCommit(
                            td.copy(
                                enabled = true,
                                sideColorMode = mode,
                                useCustomExtrusionColor = mode != ThreeDSideColorMode.MATCH_FRONT
                            )
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = if (sel) ObsidianBackground else TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (td.sideColorMode != ThreeDSideColorMode.MATCH_FRONT) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MATERIAL_COLOR_SWATCHES.forEach { argb ->
                val active = td.extrusionColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(if (active) 2.dp else 1.dp, if (active) ActiveBorderWhite else HairlineBorder, CircleShape)
                        .clickable {
                            onCommit(td.copy(enabled = true, useCustomExtrusionColor = true, extrusionColorArgb = argb))
                        }
                )
            }
        }
        if (td.sideColorMode == ThreeDSideColorMode.CUSTOM_GRADIENT) {
            Text("Gradient End Color", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MATERIAL_COLOR_SWATCHES.forEach { argb ->
                    val active = td.sideGradientEndArgb == argb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (active) 2.dp else 1.dp, if (active) ActiveBorderWhite else HairlineBorder, CircleShape)
                            .clickable {
                                onCommit(td.copy(enabled = true, useCustomExtrusionColor = true, sideGradientEndArgb = argb))
                            }
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Custom Bevel Accent Color", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
        ThemedSwitch(
            checked = td.useCustomBevelColor,
            onCheckedChange = { onCommit(td.copy(enabled = true, useCustomBevelColor = it)) }
        )
    }
    if (td.useCustomBevelColor) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MATERIAL_COLOR_SWATCHES.forEach { argb ->
                val active = td.bevelColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(if (active) 2.dp else 1.dp, if (active) ActiveBorderWhite else HairlineBorder, CircleShape)
                        .clickable { onCommit(td.copy(enabled = true, bevelColorArgb = argb)) }
                )
            }
        }
    }
}

@Composable
private fun LightingSubTab(
    td: ThreeDExtrusionState,
    selectedLightId: String,
    onSelectLight: (String) -> Unit,
    onLive: (ThreeDExtrusionState) -> Unit,
    onCommit: (ThreeDExtrusionState) -> Unit
) {
    val lights = td.activeLights()
    val currentLight = lights.firstOrNull { it.id == selectedLightId } ?: lights.first()

    fun updateLight(live: Boolean, transform: (ThreeDLightItem) -> ThreeDLightItem) {
        val updatedList = lights.map { if (it.id == currentLight.id) transform(it) else it }
        val updatedPrimary = updatedList.first()
        val next = td.copy(
            enabled = true,
            lights = updatedList,
            lightAngle = updatedPrimary.rotationDeg,
            lightElevation = updatedPrimary.heightDeg
        )
        if (live) onLive(next) else onCommit(next)
    }

    // Multi-Light Selector Row + Add Light
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        lights.forEach { light ->
            val sel = light.id == currentLight.id
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) ZenithEmerald else CardSurface)
                    .border(1.dp, if (sel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable { onSelectLight(light.id) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("chip_3d_light_${light.id}")
            ) {
                Text(
                    text = if (light.enabled) light.name else "${light.name} (Off)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (sel) ObsidianBackground else TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (lights.size < 4) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardSurface)
                    .border(1.dp, ElectricCyan.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .clickable {
                        val newId = "light_${lights.size + 1}_${System.currentTimeMillis() % 1000}"
                        val newLight = ThreeDLightItem(
                            id = newId,
                            name = "Light ${lights.size + 1}",
                            rotationDeg = (currentLight.rotationDeg + 120f) % 360f,
                            heightDeg = 40f,
                            colorArgb = if (lights.size == 1) 0xFFD9F3FFL else 0xFFFFF4D6L,
                            intensity = 0.65f
                        )
                        onCommit(td.copy(enabled = true, lights = lights + newLight))
                        onSelectLight(newId)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("btn_3d_add_light")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, contentDescription = "Add Light", tint = ElectricCyan, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Add", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = ElectricCyan, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Interactive 3D Hemisphere Light Dome Widget + Light Quick Actions
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HemisphereLightDome(
            rotationDeg = currentLight.rotationDeg,
            heightDeg = currentLight.heightDeg,
            lightColor = Color(currentLight.colorArgb.toInt()),
            onLiveAngles = { rot, elev ->
                updateLight(live = true) { it.copy(rotationDeg = rot, heightDeg = elev) }
            },
            onCommitAngles = { rot, elev ->
                updateLight(live = false) { it.copy(rotationDeg = rot, heightDeg = elev) }
            },
            modifier = Modifier
                .size(112.dp)
                .testTag("widget_3d_hemisphere_light_dome")
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(currentLight.name, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.ExtraBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemedSwitch(
                        checked = currentLight.enabled,
                        onCheckedChange = { en -> updateLight(live = false) { it.copy(enabled = en) } }
                    )
                    if (lights.size > 1) {
                        IconButton(
                            onClick = {
                                val nextLights = lights.filterNot { it.id == currentLight.id }
                                onCommit(td.copy(lights = nextLights))
                                onSelectLight(nextLights.first().id)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Light", tint = CoralDanger, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Text(
                text = "Azimuth ${currentLight.rotationDeg.roundToInt()}° • Elevation ${currentLight.heightDeg.roundToInt()}°",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LIGHT_COLOR_SWATCHES.forEach { argb ->
                    val sel = currentLight.colorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (sel) 2.dp else 1.dp, if (sel) ZenithEmerald else HairlineBorder, CircleShape)
                            .clickable { updateLight(live = false) { it.copy(colorArgb = argb) } }
                    )
                }
            }
        }
    }

    HorizontalRulerScrubber(
        label = "Light Rotation",
        value = currentLight.rotationDeg,
        valueRange = 0f..360f,
        defaultValue = 135f,
        unitSuffix = "°",
        accentColor = ZenithEmerald,
        onLiveChange = { v -> updateLight(live = true) { it.copy(rotationDeg = v) } },
        onCommit = { v -> updateLight(live = false) { it.copy(rotationDeg = v) } }
    )
    HorizontalRulerScrubber(
        label = "Light Height",
        value = currentLight.heightDeg,
        valueRange = 5f..89f,
        defaultValue = 45f,
        unitSuffix = "°",
        accentColor = ElectricCyan,
        onLiveChange = { v -> updateLight(live = true) { it.copy(heightDeg = v) } },
        onCommit = { v -> updateLight(live = false) { it.copy(heightDeg = v) } }
    )
    HorizontalRulerScrubber(
        label = "Intensity",
        value = currentLight.intensity * 100f,
        valueRange = 0f..200f,
        defaultValue = 90f,
        unitSuffix = "%",
        accentColor = ZenithEmerald,
        onLiveChange = { v -> updateLight(live = true) { it.copy(intensity = v / 100f) } },
        onCommit = { v -> updateLight(live = false) { it.copy(intensity = v / 100f) } }
    )
    HorizontalRulerScrubber(
        label = "Light Softness",
        value = currentLight.softness * 100f,
        valueRange = 0f..100f,
        defaultValue = 35f,
        unitSuffix = "%",
        accentColor = ElectricCyan,
        onLiveChange = { v -> updateLight(live = true) { it.copy(softness = v / 100f) } },
        onCommit = { v -> updateLight(live = false) { it.copy(softness = v / 100f) } }
    )

    // Ambient Light
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Ambient Light", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
        ThemedSwitch(
            checked = td.ambientEnabled,
            onCheckedChange = { onCommit(td.copy(enabled = true, ambientEnabled = it)) }
        )
    }
    if (td.ambientEnabled) {
        HorizontalRulerScrubber(
            label = "Ambient Intensity",
            value = td.ambientLight * 100f,
            valueRange = 5f..100f,
            defaultValue = 40f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            onLiveChange = { onLive(td.copy(enabled = true, ambientLight = it / 100f)) },
            onCommit = { onCommit(td.copy(enabled = true, ambientLight = it / 100f)) }
        )
    }

    // Real Cast Shadows (Behind Object / Below Object)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Cast Real 3D Shadow", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
        ThemedSwitch(
            checked = td.shadowsEnabled,
            onCheckedChange = { onCommit(td.copy(enabled = true, shadowsEnabled = it)) },
            modifier = Modifier.testTag("switch_3d_shadows")
        )
    }
    if (td.shadowsEnabled) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ThreeDShadowPosition.entries.forEach { pos ->
                val sel = td.shadowPosition == pos
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) ElectricCyan else CardSurface)
                        .border(1.dp, if (sel) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onCommit(td.copy(enabled = true, shadowPosition = pos)) }
                        .testTag("btn_3d_shadow_${pos.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pos.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (sel) ObsidianBackground else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        HorizontalRulerScrubber(
            label = "Shadow Distance",
            value = td.shadowDistancePx,
            valueRange = 0f..160f,
            defaultValue = 18f,
            unitSuffix = " px",
            accentColor = ElectricCyan,
            onLiveChange = { onLive(td.copy(enabled = true, shadowDistancePx = it)) },
            onCommit = { onCommit(td.copy(enabled = true, shadowDistancePx = it)) }
        )
        HorizontalRulerScrubber(
            label = "Shadow Softness",
            value = td.shadowSoftness * 100f,
            valueRange = 0f..100f,
            defaultValue = 45f,
            unitSuffix = "%",
            accentColor = ZenithEmerald,
            onLiveChange = { onLive(td.copy(enabled = true, shadowSoftness = it / 100f)) },
            onCommit = { onCommit(td.copy(enabled = true, shadowSoftness = it / 100f)) }
        )
        HorizontalRulerScrubber(
            label = "Shadow Bounds",
            value = td.shadowBoundsExpansion * 100f,
            valueRange = 100f..240f,
            defaultValue = 145f,
            unitSuffix = "%",
            accentColor = ElectricCyan,
            onLiveChange = { onLive(td.copy(enabled = true, shadowBoundsExpansion = it / 100f)) },
            onCommit = { onCommit(td.copy(enabled = true, shadowBoundsExpansion = it / 100f)) }
        )
    }
}

@Composable
private fun HemisphereLightDome(
    rotationDeg: Float,
    heightDeg: Float,
    lightColor: Color,
    onLiveAngles: (Float, Float) -> Unit,
    onCommitAngles: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var lastAngles by remember { mutableStateOf(rotationDeg to heightDeg) }

    fun positionToAngles(pos: Offset, sizeW: Float, sizeH: Float): Pair<Float, Float> {
        val cx = sizeW * 0.5f
        val cy = sizeH * 0.5f
        val maxR = (minOf(sizeW, sizeH) * 0.44f).coerceAtLeast(1f)
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy).coerceIn(0f, maxR)
        val normR = (dist / maxR).coerceIn(0f, 1f)
        val elev = (89f - normR * 84f).coerceIn(5f, 89f)
        val rawAz = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).toFloat()
        val az = ((rawAz % 360f) + 360f) % 360f
        return az to elev
    }

    Canvas(
        modifier = modifier
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val (az, el) = positionToAngles(offset, size.width.toFloat(), size.height.toFloat())
                    lastAngles = az to el
                    onCommitAngles(az, el)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        onCommitAngles(lastAngles.first, lastAngles.second)
                    },
                    onDragCancel = {
                        onCommitAngles(lastAngles.first, lastAngles.second)
                    }
                ) { change, _ ->
                    change.consume()
                    val (az, el) = positionToAngles(change.position, size.width.toFloat(), size.height.toFloat())
                    lastAngles = az to el
                    onLiveAngles(az, el)
                }
            }
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = minOf(size.width, size.height) * 0.44f

        // 3D shaded hemisphere backdrop
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF283548), Color(0xFF111827), Color(0xFF090D16)),
                center = Offset(cx - maxR * 0.18f, cy - maxR * 0.18f),
                radius = maxR * 1.25f
            ),
            radius = maxR,
            center = Offset(cx, cy)
        )

        // Concentric elevation rings (30°, 60°, horizon)
        for (frac in listOf(0.35f, 0.68f, 1.0f)) {
            drawCircle(
                color = Color.White.copy(alpha = if (frac == 1f) 0.25f else 0.12f),
                radius = maxR * frac,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        drawLine(Color.White.copy(alpha = 0.12f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), strokeWidth = 1.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.12f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), strokeWidth = 1.dp.toPx())

        // Sun orb position from rotationDeg & heightDeg
        val normR = ((89f - heightDeg.coerceIn(5f, 89f)) / 84f).coerceIn(0f, 1f)
        val azRad = Math.toRadians(rotationDeg.toDouble()).toFloat()
        val orbX = cx + cos(azRad) * maxR * normR
        val orbY = cy - sin(azRad) * maxR * normR

        // Light vector ray
        drawLine(
            color = lightColor.copy(alpha = 0.65f),
            start = Offset(cx, cy),
            end = Offset(orbX, orbY),
            strokeWidth = 2.dp.toPx()
        )
        // Outer glow + sun orb
        drawCircle(
            color = lightColor.copy(alpha = 0.30f),
            radius = 12.dp.toPx(),
            center = Offset(orbX, orbY)
        )
        drawCircle(
            color = lightColor,
            radius = 6.5.dp.toPx(),
            center = Offset(orbX, orbY)
        )
        drawCircle(
            color = ObsidianBackground,
            radius = 6.5.dp.toPx(),
            center = Offset(orbX, orbY),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}
