package com.zenith.studio.presentation.tools.fx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.domain.three3d.procedural.CustomControlDef
import com.zenith.studio.domain.three3d.procedural.InternalLightState
import com.zenith.studio.domain.three3d.procedural.MockupSlotConfig
import com.zenith.studio.domain.three3d.procedural.MockupSlotImageFit
import com.zenith.studio.domain.three3d.procedural.MockupSlotState
import com.zenith.studio.domain.three3d.procedural.MockupSurfaceType
import com.zenith.studio.domain.three3d.procedural.ProceduralCameraPreset
import com.zenith.studio.domain.three3d.procedural.ProceduralCameraState
import com.zenith.studio.domain.three3d.procedural.ProceduralShadowConfig
import com.zenith.studio.domain.three3d.procedural.ShadowPlaneMode
import com.zenith.studio.domain.three3d.procedural.StudioEnvironmentPreset
import com.zenith.studio.domain.three3d.procedural.StudioLightRigItem
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import com.zenith.studio.presentation.workspace.components.ThemedSwitch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val QUICK_SWATCH_HEXES = listOf(
    "#FFFFFF", "#D8D0BE", "#262A32", "#14171D", "#4E5663",
    "#00E676", "#00E5FF", "#FF5252", "#FFB300", "#A855F7"
)

@Composable
internal fun MockupSlotEditorTab(
    slots: List<MockupSlotState>,
    selectedSlotId: String?,
    onSelectSlot: (String) -> Unit,
    onPickGalleryImage: (String) -> Unit,
    onPickCanvasLayer: (String) -> Unit,
    onClearSlotImage: (String) -> Unit,
    onUpdateSlotConfig: (String, MockupSlotConfig) -> Unit
) {
    if (slots.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(14.dp)
        ) {
            Text(
                text = "This 3D model does not declare any mockupSlots. Use the AI Prompt Skill to add screen, billboard, label, or packaging mockup slots.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
        return
    }

    val activeSlot = slots.firstOrNull { it.id == selectedSlotId } ?: slots.first()
    val cfg = activeSlot.config

    Column(
        modifier = Modifier.fillMaxWidth().testTag("tab_content_procedural_mockup"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Surface Slot Selector Pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            slots.forEach { slot ->
                val isSel = slot.id == activeSlot.id
                Box(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onSelectSlot(slot.id) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("pill_mockup_slot_${slot.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Column {
                        Text(
                            text = slot.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) ZenithEmerald else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = slot.surfaceType.label,
                            fontSize = 9.5.sp,
                            color = TextMuted
                        )
                    }
                }
            }
        }

        // Image Source Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onPickGalleryImage(activeSlot.id) },
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_mockup_pick_gallery")
            ) {
                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Gallery", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
            Button(
                onClick = { onPickCanvasLayer(activeSlot.id) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_mockup_use_canvas_layer")
            ) {
                Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Canvas Layer", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
            }
            if (!cfg.imageDataUrl.isNullOrBlank()) {
                Button(
                    onClick = { onClearSlotImage(activeSlot.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = CoralDanger),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp).testTag("btn_mockup_clear_image")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear image", modifier = Modifier.size(16.dp))
                }
            }
        }

        // Fit Mode Chips (Cover / Contain / Stretch) + Flip H / V
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MockupSlotImageFit.entries.forEach { fit ->
                val isSel = cfg.fit == fit
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ElectricCyan.copy(alpha = 0.22f) else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { onUpdateSlotConfig(activeSlot.id, cfg.copy(fit = fit)) }
                        .testTag("btn_mockup_fit_${fit.wireValue}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = fit.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) ElectricCyan else TextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (cfg.flipH) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                    .border(1.dp, if (cfg.flipH) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable { onUpdateSlotConfig(activeSlot.id, cfg.copy(flipH = !cfg.flipH)) }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_mockup_flip_h"),
                contentAlignment = Alignment.Center
            ) {
                Text("Flip H", style = MaterialTheme.typography.labelSmall, color = if (cfg.flipH) ZenithEmerald else TextSecondary, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (cfg.flipV) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                    .border(1.dp, if (cfg.flipV) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable { onUpdateSlotConfig(activeSlot.id, cfg.copy(flipV = !cfg.flipV)) }
                    .padding(horizontal = 10.dp)
                    .testTag("btn_mockup_flip_v"),
                contentAlignment = Alignment.Center
            ) {
                Text("Flip V", style = MaterialTheme.typography.labelSmall, color = if (cfg.flipV) ZenithEmerald else TextSecondary, fontWeight = FontWeight.Bold)
            }
        }

        // Transform Scrubbers
        PrecisionJogWheel(
            label = "Zoom",
            value = cfg.zoomPct,
            valueRange = 25f..300f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(zoomPct = it)) },
            testTag = "wheel_mockup_zoom"
        )
        PrecisionJogWheel(
            label = "Offset X",
            value = cfg.offsetXPct,
            valueRange = -100f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(offsetXPct = it)) },
            testTag = "wheel_mockup_offset_x"
        )
        PrecisionJogWheel(
            label = "Offset Y",
            value = cfg.offsetYPct,
            valueRange = -100f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(offsetYPct = it)) },
            testTag = "wheel_mockup_offset_y"
        )
        PrecisionJogWheel(
            label = "Rotation",
            value = cfg.rotationDeg,
            valueRange = 0f..360f,
            unitSuffix = "°",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(rotationDeg = it)) },
            testTag = "wheel_mockup_rotation"
        )

        // Backdrop Swatch Strip
        CompactHexSwatchRow(
            title = "Backdrop Color",
            selectedHex = cfg.backdropHex,
            onSelectHex = { onUpdateSlotConfig(activeSlot.id, cfg.copy(backdropHex = it)) }
        )

        // Screen Surface & Spill Light Controls
        val isEmissiveSurface = activeSlot.surfaceType in setOf(
            MockupSurfaceType.EMISSIVE_SCREEN,
            MockupSurfaceType.BACKLIT_BILLBOARD,
            MockupSurfaceType.CRT_GLASS
        )
        if (isEmissiveSurface) {
            PrecisionJogWheel(
                label = "Screen Brightness / Emissive",
                value = cfg.emissiveIntensityPct,
                valueRange = 0f..300f,
                unitSuffix = "%",
                onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(emissiveIntensityPct = it)) },
                testTag = "wheel_mockup_emissive"
            )
        }
        if (activeSlot.hasSpillLight) {
            PrecisionJogWheel(
                label = "Screen Light Spill (Auto-Tinted ${cfg.spillColorHex})",
                value = cfg.spillIntensityPct,
                valueRange = 0f..100f,
                unitSuffix = "%",
                onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(spillIntensityPct = it)) },
                testTag = "wheel_mockup_spill"
            )
        }
        PrecisionJogWheel(
            label = "Glass Glare / Clearcoat",
            value = cfg.glareClearcoatPct,
            valueRange = 0f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(glareClearcoatPct = it)) },
            testTag = "wheel_mockup_clearcoat"
        )
        PrecisionJogWheel(
            label = "Surface Roughness",
            value = cfg.roughnessPct,
            valueRange = 0f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(roughnessPct = it)) },
            testTag = "wheel_mockup_roughness"
        )

        // Retro Screen FX
        Text(
            text = "Retro Screen FX",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricCyan,
            fontWeight = FontWeight.ExtraBold
        )
        PrecisionJogWheel(
            label = "Scanlines",
            value = cfg.scanlinesPct,
            valueRange = 0f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(scanlinesPct = it)) },
            testTag = "wheel_mockup_scanlines"
        )
        PrecisionJogWheel(
            label = "CRT Vignette",
            value = cfg.crtVignettePct,
            valueRange = 0f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(crtVignettePct = it)) },
            testTag = "wheel_mockup_crt_vignette"
        )
        PrecisionJogWheel(
            label = "Pixel Grid",
            value = cfg.pixelGridPct,
            valueRange = 0f..100f,
            unitSuffix = "%",
            onValueChange = { onUpdateSlotConfig(activeSlot.id, cfg.copy(pixelGridPct = it)) },
            testTag = "wheel_mockup_pixel_grid"
        )
    }
}

@Composable
internal fun ObjectAndCameraTab(
    camera: ProceduralCameraState,
    customControls: List<CustomControlDef>,
    controlValues: Map<String, String>,
    onCameraChange: (ProceduralCameraState) -> Unit,
    onCustomControlChange: (CustomControlDef, Any) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("tab_content_procedural_object"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (customControls.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Model Custom Controls", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald, fontWeight = FontWeight.ExtraBold)
            }
            customControls.forEach { ctrl ->
                when (ctrl) {
                    is CustomControlDef.ColorControl -> {
                        val currentHex = controlValues[ctrl.id] ?: ctrl.valueHex
                        CompactHexSwatchRow(
                            title = ctrl.label,
                            selectedHex = currentHex,
                            onSelectHex = { onCustomControlChange(ctrl, it) }
                        )
                    }
                    is CustomControlDef.RangeControl -> {
                        val currentVal = controlValues[ctrl.id]?.toFloatOrNull() ?: ctrl.value
                        PrecisionJogWheel(
                            label = ctrl.label,
                            value = currentVal,
                            valueRange = ctrl.min..ctrl.max,
                            onValueChange = { onCustomControlChange(ctrl, it) },
                            testTag = "ctrl_range_${ctrl.id}"
                        )
                    }
                    is CustomControlDef.ToggleControl -> {
                        val currentBool = controlValues[ctrl.id]?.toBooleanStrictOrNull() ?: ctrl.value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CardSurface)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ctrl.label, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            ThemedSwitch(
                                checked = currentBool,
                                onCheckedChange = { onCustomControlChange(ctrl, it) },
                                modifier = Modifier.testTag("ctrl_toggle_${ctrl.id}")
                            )
                        }
                    }
                }
            }
        }

        // Camera Presets
        Text("Camera Presets", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProceduralCameraPreset.entries.forEach { preset ->
                Box(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            onCameraChange(
                                ProceduralCameraState(
                                    rotXDeg = preset.rotXDeg,
                                    rotYDeg = preset.rotYDeg,
                                    rotZDeg = preset.rotZDeg,
                                    zoom = preset.zoom,
                                    fovDeg = preset.fovDeg
                                )
                            )
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("btn_cam_preset_${preset.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(preset.label, style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }

        PrecisionJogWheel(
            label = "Rotate X (Tilt)",
            value = camera.rotXDeg,
            valueRange = -85f..85f,
            unitSuffix = "°",
            onValueChange = { onCameraChange(camera.copy(rotXDeg = it)) },
            testTag = "wheel_cam_rot_x"
        )
        PrecisionJogWheel(
            label = "Rotate Y (Orbit)",
            value = camera.rotYDeg,
            valueRange = -180f..180f,
            unitSuffix = "°",
            onValueChange = { onCameraChange(camera.copy(rotYDeg = it)) },
            testTag = "wheel_cam_rot_y"
        )
        PrecisionJogWheel(
            label = "Rotate Z (Roll)",
            value = camera.rotZDeg,
            valueRange = -180f..180f,
            unitSuffix = "°",
            onValueChange = { onCameraChange(camera.copy(rotZDeg = it)) },
            testTag = "wheel_cam_rot_z"
        )
        PrecisionJogWheel(
            label = "Zoom",
            value = camera.zoom * 100f,
            valueRange = 40f..260f,
            unitSuffix = "%",
            onValueChange = { onCameraChange(camera.copy(zoom = it / 100f)) },
            testTag = "wheel_cam_zoom"
        )
        PrecisionJogWheel(
            label = "Perspective FOV",
            value = camera.fovDeg,
            valueRange = 20f..75f,
            unitSuffix = "°",
            onValueChange = { onCameraChange(camera.copy(fovDeg = it)) },
            testTag = "wheel_cam_fov"
        )
    }
}

@Composable
internal fun LightingAndShadowsTab(
    envPreset: StudioEnvironmentPreset,
    envReflectionIntensity: Float,
    ambientIntensity: Float,
    studioLights: List<StudioLightRigItem>,
    internalLights: List<InternalLightState>,
    shadow: ProceduralShadowConfig,
    onEnvPresetChange: (StudioEnvironmentPreset) -> Unit,
    onEnvReflectionChange: (Float) -> Unit,
    onAmbientChange: (Float) -> Unit,
    onStudioLightsChange: (List<StudioLightRigItem>) -> Unit,
    onInternalLightChange: (InternalLightState) -> Unit,
    onShadowChange: (ProceduralShadowConfig) -> Unit
) {
    var selectedLightIdx by remember(studioLights.size) {
        mutableIntStateOf(0.coerceAtMost((studioLights.size - 1).coerceAtLeast(0)))
    }
    val activeLight = studioLights.getOrNull(selectedLightIdx)

    Column(
        modifier = Modifier.fillMaxWidth().testTag("tab_content_procedural_lighting"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Offline Procedural PMREM Studio Environment Presets
        Text("Studio Environment (PMREM)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioEnvironmentPreset.entries.forEach { preset ->
                val isSel = preset == envPreset
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) ElectricCyan.copy(alpha = 0.22f) else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable { onEnvPresetChange(preset) }
                        .padding(horizontal = 12.dp)
                        .testTag("btn_env_${preset.wireValue}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(preset.label, style = MaterialTheme.typography.labelSmall, color = if (isSel) ElectricCyan else TextPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }

        PrecisionJogWheel(
            label = "Environment Reflections Intensity",
            value = envReflectionIntensity * 100f,
            valueRange = 0f..220f,
            unitSuffix = "%",
            onValueChange = { onEnvReflectionChange(it / 100f) },
            testTag = "wheel_env_reflections"
        )
        PrecisionJogWheel(
            label = "Ambient Light",
            value = ambientIntensity * 100f,
            valueRange = 0f..150f,
            unitSuffix = "%",
            onValueChange = { onAmbientChange(it / 100f) },
            testTag = "wheel_ambient_light"
        )

        // Hemisphere Light Dome + Light Selector Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Hemisphere Light Dome", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald, fontWeight = FontWeight.ExtraBold)
            if (studioLights.size < 6) {
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ZenithEmerald.copy(alpha = 0.18f))
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(8.dp))
                        .clickable {
                            val nextIdx = studioLights.size + 1
                            val added = StudioLightRigItem(
                                id = "studio_light_${System.currentTimeMillis()}",
                                label = "Light $nextIdx",
                                azimuthDeg = ((nextIdx * 75) % 360).toFloat(),
                                elevationDeg = 42f,
                                colorHex = "#FFFFFF",
                                intensity = 1.25f,
                                softness = 0.5f
                            )
                            onStudioLightsChange(studioLights + added)
                            selectedLightIdx = studioLights.size
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("btn_add_studio_light"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Light", style = MaterialTheme.typography.labelSmall, color = ZenithEmerald, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            studioLights.forEachIndexed { idx, light ->
                val isSel = idx == selectedLightIdx
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) CardSurfaceElevated else CardSurface)
                        .border(1.dp, if (isSel) ElectricCyan else HairlineBorder, RoundedCornerShape(8.dp))
                        .clickable { selectedLightIdx = idx }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(light.label, style = MaterialTheme.typography.labelSmall, color = if (isSel) ElectricCyan else TextSecondary, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (activeLight != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HemisphereLightDomePad(
                    azimuthDeg = activeLight.azimuthDeg,
                    elevationDeg = activeLight.elevationDeg,
                    lightColor = parseComposeHex(activeLight.colorHex),
                    onPositionChanged = { az, el ->
                        val updated = studioLights.mapIndexed { idx, item ->
                            if (idx == selectedLightIdx) item.copy(azimuthDeg = az, elevationDeg = el) else item
                        }
                        onStudioLightsChange(updated)
                    },
                    modifier = Modifier.size(104.dp).testTag("pad_hemisphere_light_dome")
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${activeLight.label} Active", style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                        ThemedSwitch(
                            checked = activeLight.enabled,
                            onCheckedChange = { enabled ->
                                onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(enabled = enabled) else it })
                            }
                        )
                    }
                    CompactHexSwatchRow(
                        title = "Light Color",
                        selectedHex = activeLight.colorHex,
                        onSelectHex = { hex ->
                            onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(colorHex = hex) else it })
                        }
                    )
                }
            }

            PrecisionJogWheel(
                label = "Dome Rotation",
                value = activeLight.azimuthDeg,
                valueRange = 0f..360f,
                unitSuffix = "°",
                onValueChange = { az ->
                    onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(azimuthDeg = az) else it })
                },
                testTag = "wheel_light_azimuth"
            )
            PrecisionJogWheel(
                label = "Dome Height",
                value = activeLight.elevationDeg,
                valueRange = 0f..90f,
                unitSuffix = "°",
                onValueChange = { el ->
                    onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(elevationDeg = el) else it })
                },
                testTag = "wheel_light_elevation"
            )
            PrecisionJogWheel(
                label = "Intensity",
                value = activeLight.intensity * 100f,
                valueRange = 0f..350f,
                unitSuffix = "%",
                onValueChange = { v ->
                    onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(intensity = v / 100f) else it })
                },
                testTag = "wheel_light_intensity"
            )
            PrecisionJogWheel(
                label = "Softness",
                value = activeLight.softness * 100f,
                valueRange = 0f..100f,
                unitSuffix = "%",
                onValueChange = { v ->
                    onStudioLightsChange(studioLights.mapIndexed { i, it -> if (i == selectedLightIdx) it.copy(softness = v / 100f) else it })
                },
                testTag = "wheel_light_softness"
            )
        }

        // Object Internal Lights (model.lights[] + spillLights)
        if (internalLights.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Object Internal Lights", style = MaterialTheme.typography.labelSmall, color = ElectricCyan, fontWeight = FontWeight.ExtraBold)
            }
            internalLights.forEach { il ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(il.label, style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        ThemedSwitch(
                            checked = il.enabled,
                            onCheckedChange = { onInternalLightChange(il.copy(enabled = it)) },
                            modifier = Modifier.testTag("switch_internal_light_${il.id}")
                        )
                    }
                    if (il.enabled) {
                        CompactHexSwatchRow(
                            title = "Tint",
                            selectedHex = il.colorHex,
                            onSelectHex = { onInternalLightChange(il.copy(colorHex = it)) }
                        )
                        PrecisionJogWheel(
                            label = "Intensity",
                            value = il.intensity * 100f,
                            valueRange = 0f..350f,
                            unitSuffix = "%",
                            onValueChange = { onInternalLightChange(il.copy(intensity = it / 100f)) }
                        )
                    }
                }
            }
        }

        // Real Shadows Controls
        Text("Real Shadows", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.ExtraBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Enable Cast Shadow", style = MaterialTheme.typography.labelMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            ThemedSwitch(
                checked = shadow.enabled,
                onCheckedChange = { onShadowChange(shadow.copy(enabled = it)) },
                modifier = Modifier.testTag("switch_procedural_shadow_enabled")
            )
        }
        if (shadow.enabled) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShadowPlaneMode.entries.forEach { mode ->
                    val isSel = shadow.planeMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) ZenithEmerald.copy(alpha = 0.2f) else CardSurface)
                            .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable { onShadowChange(shadow.copy(planeMode = mode)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(mode.label, style = MaterialTheme.typography.labelSmall, color = if (isSel) ZenithEmerald else TextSecondary, fontWeight = FontWeight.Bold)
                    }
                }
            }
            PrecisionJogWheel(
                label = "Shadow Softness",
                value = shadow.softness * 100f,
                valueRange = 0f..100f,
                unitSuffix = "%",
                onValueChange = { onShadowChange(shadow.copy(softness = it / 100f)) }
            )
            PrecisionJogWheel(
                label = "Shadow Opacity",
                value = shadow.opacity * 100f,
                valueRange = 0f..100f,
                unitSuffix = "%",
                onValueChange = { onShadowChange(shadow.copy(opacity = it / 100f)) }
            )
            PrecisionJogWheel(
                label = "Shadow Distance",
                value = shadow.distance * 100f,
                valueRange = 0f..100f,
                unitSuffix = "%",
                onValueChange = { onShadowChange(shadow.copy(distance = it / 100f)) }
            )
        }
    }
}

@Composable
private fun HemisphereLightDomePad(
    azimuthDeg: Float,
    elevationDeg: Float,
    lightColor: Color,
    onPositionChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(CircleShape)
            .background(ObsidianBackground)
            .border(1.dp, HairlineBorder, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val maxR = (minOf(cx, cy) - 8f).coerceAtLeast(10f)
                    val dx = change.position.x - cx
                    val dy = change.position.y - cy
                    val r = hypot(dx, dy).coerceAtMost(maxR)
                    val az = ((atan2(dx, dy) * 180.0 / PI) + 360.0).toFloat() % 360f
                    val el = ((1f - r / maxR) * 90f).coerceIn(0f, 90f)
                    onPositionChanged(az, el)
                }
            }
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = (minOf(cx, cy) - 8.dp.toPx()).coerceAtLeast(8f)
        drawCircle(color = Color.White.copy(alpha = 0.14f), radius = maxR, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = Color.White.copy(alpha = 0.08f), radius = maxR * 0.55f, style = Stroke(width = 1.dp.toPx()))
        drawLine(Color.White.copy(alpha = 0.08f), Offset(cx - maxR, cy), Offset(cx + maxR, cy), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.08f), Offset(cx, cy - maxR), Offset(cx, cy + maxR), strokeWidth = 1f)

        val azRad = azimuthDeg * PI / 180.0
        val rFrac = (1f - (elevationDeg / 90f).coerceIn(0f, 1f))
        val hx = cx + (sin(azRad) * maxR * rFrac).toFloat()
        val hy = cy + (cos(azRad) * maxR * rFrac).toFloat()
        drawCircle(color = lightColor.copy(alpha = 0.35f), radius = 14.dp.toPx(), center = Offset(hx, hy))
        drawCircle(color = lightColor, radius = 6.dp.toPx(), center = Offset(hx, hy))
    }
}

@Composable
private fun CompactHexSwatchRow(
    title: String,
    selectedHex: String,
    onSelectHex: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QUICK_SWATCH_HEXES.forEach { hex ->
                val isSel = selectedHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(parseComposeHex(hex))
                        .border(
                            width = if (isSel) 2.5.dp else 1.dp,
                            color = if (isSel) ZenithEmerald else HairlineBorder,
                            shape = CircleShape
                        )
                        .clickable { onSelectHex(hex) }
                )
            }
        }
    }
}

internal fun parseComposeHex(hex: String): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(Color.White)
}
