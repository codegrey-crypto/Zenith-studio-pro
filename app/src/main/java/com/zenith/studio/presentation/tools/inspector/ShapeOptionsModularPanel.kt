package com.zenith.studio.presentation.tools.inspector

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.StudioThemeManager
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.LayerKind
import com.zenith.studio.data.models.LayerModel
import com.zenith.studio.data.models.ProceduralShapeSchemas
import com.zenith.studio.data.models.ShapeCategory
import com.zenith.studio.data.models.ShapeControlType
import com.zenith.studio.data.models.ShapeKind
import com.zenith.studio.data.models.ShapeParameterSpec
import com.zenith.studio.presentation.workspace.BottomInspectorSheet
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import com.zenith.studio.presentation.workspace.components.CompactStudioDropdown
import com.zenith.studio.presentation.workspace.components.PrecisionJogWheel
import com.zenith.studio.presentation.workspace.components.StudioDropdownOption
import kotlin.math.roundToInt

/**
 * Modular Shape Options Panel replacing deep accordion scrolling with compact segmented sub-tabs:
 * - For `smart_rectangle`: `basic` (Shape & Corners), `notches`, `perfs` (Perforations), `divider` (Stub & Taper), `texture`
 * - For all other procedural shapes: `basic` (Shape selector + schema params), `texture` (Image clip fill)
 */
@Composable
fun ShapeOptionsModularPanel(
    activeLayer: LayerModel?,
    activeSubTab: String,
    onPickShapeTexture: () -> Unit,
    onIntent: (WorkspaceIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val isShapeLayer = activeLayer?.kind == LayerKind.SHAPE
    val isSmartRect = isShapeLayer && activeLayer?.effectiveShapeId() == "smart_rectangle"
    val schema = remember(activeLayer?.shapeKind, activeLayer?.shapeId) {
        if (isShapeLayer && activeLayer != null) {
            ProceduralShapeSchemas.getSchemaFor(activeLayer.shapeKind, activeLayer.shapeId)
        } else {
            ProceduralShapeSchemas.getSchemaFor(ShapeKind.SMART_RECTANGLE)
        }
    }
    val resolvedParams = remember(
        activeLayer?.shapeKind,
        activeLayer?.shapeId,
        activeLayer?.shapeParams,
        activeLayer?.cornerRadius,
        activeLayer?.polygonEdges,
        activeLayer?.starInnerRadiusRatio
    ) {
        activeLayer?.resolvedShapeParams()
            ?: ProceduralShapeSchemas.defaultParamsFor(ShapeKind.SMART_RECTANGLE)
    }

    val subTabs = remember(isSmartRect) {
        if (isSmartRect) {
            listOf(
                VerticalSubTabItem("basic", "Basic", Icons.Default.RoundedCorner, "subtab_shape_basic"),
                VerticalSubTabItem("notches", "Notch", Icons.Default.ContentCut, "subtab_shape_notches"),
                VerticalSubTabItem("perfs", "Perfs", Icons.Default.LinearScale, "subtab_shape_perfs"),
                VerticalSubTabItem("divider", "Stub", Icons.Default.HorizontalRule, "subtab_shape_divider"),
                VerticalSubTabItem("texture", "Tex", Icons.Default.Image, "subtab_shape_texture")
            )
        } else {
            listOf(
                VerticalSubTabItem("basic", "Shape", Icons.Default.Category, "subtab_shape_basic"),
                VerticalSubTabItem("texture", "Tex", Icons.Default.Image, "subtab_shape_texture")
            )
        }
    }

    val resolvedTab = if (subTabs.any { it.id == activeSubTab }) activeSubTab else "basic"
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    InspectorSubTabScaffold(
        title = if (isShapeLayer) schema.name else "Edit Shape",
        subtitle = activeLayer?.name ?: "Tap to insert a shape",
        subTabs = subTabs,
        activeSubTabId = resolvedTab,
        onSelectSubTab = { tab ->
            onIntent(WorkspaceIntent.OpenInspectorPanel(BottomInspectorSheet.SHAPES_PICKER, tab))
        },
        onBackToHub = { onIntent(WorkspaceIntent.BackToInspectorHub) },
        onClose = { onIntent(WorkspaceIntent.CollapseInspector) },
        headerActions = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(CardSurface)
                    .border(1.dp, ElectricCyan.copy(alpha = 0.6f), RoundedCornerShape(btnRadius))
                    .clickable { onIntent(WorkspaceIntent.SetShapesBrowserModalOpen(true)) }
                    .testTag("btn_modular_browse_shapes"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.GridView,
                    contentDescription = "Browse All Shapes",
                    tint = ElectricCyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (isShapeLayer) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.ResetShapeParameters) }
                        .testTag("btn_modular_reset_shape"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Shape",
                        tint = ZenithEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        modifier = modifier.testTag("panel_shape_options_modular")
    ) { tabId ->
        if (!isShapeLayer || activeLayer == null) {
            ShapeCategoryPickerRow(
                activeLayer = activeLayer,
                isShapeLayer = false,
                onIntent = onIntent
            )
            return@InspectorSubTabScaffold
        }

        val onParamChange: (String, Float) -> Unit = { key, value ->
            onIntent(WorkspaceIntent.UpdateShapeParamValue(key, value))
        }

        when (tabId) {
            "basic" -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShapeCategoryPickerRow(
                        activeLayer = activeLayer,
                        isShapeLayer = true,
                        onIntent = onIntent
                    )
                    if (isSmartRect) {
                        val basicKeys = setOf(
                            "cornersLinked", "cornerRadius", "cornerStyle",
                            "tlRadius", "trRadius", "brRadius", "blRadius"
                        )
                        val cornersLinked = (resolvedParams["cornersLinked"] ?: 1f) >= 0.5f
                        val visibleSpecs = schema.parameters.filter { spec ->
                            if (spec.key !in basicKeys) return@filter false
                            if (cornersLinked) {
                                spec.key in setOf("cornersLinked", "cornerRadius", "cornerStyle")
                            } else {
                                spec.key in setOf("cornersLinked", "cornerStyle", "tlRadius", "trRadius", "brRadius", "blRadius")
                            }
                        }
                        ShapeParamSpecList(visibleSpecs, resolvedParams, onParamChange)
                    } else {
                        ShapeParamSpecList(schema.parameters, resolvedParams, onParamChange)
                    }

                    // Convert to editable Bézier paths
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                            .clickable { onIntent(WorkspaceIntent.ConvertActiveShapeToBezier) }
                            .padding(horizontal = 12.dp)
                            .testTag("btn_modular_convert_to_bezier"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Polyline,
                            contentDescription = "Convert to Bezier",
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Convert to Editable Bezier Path",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            "notches" -> {
                val notchSpecs = schema.parameters.filter { it.key.startsWith("notch") }
                ShapeParamSpecList(notchSpecs, resolvedParams, onParamChange)
            }

            "perfs" -> {
                val perfSpecs = schema.parameters.filter { it.key.startsWith("perf") }
                ShapeParamSpecList(perfSpecs, resolvedParams, onParamChange)
            }

            "divider" -> {
                val dividerSpecs = schema.parameters.filter {
                    it.key.startsWith("stub") || it.key == "topTaper" || it.key == "skewX" || it.key == "skewY"
                }
                ShapeParamSpecList(dividerSpecs, resolvedParams, onParamChange)
            }

            "texture" -> {
                ShapeTextureCompactSection(
                    activeLayer = activeLayer,
                    onPickShapeTexture = onPickShapeTexture,
                    onIntent = onIntent
                )
            }
        }
    }
}

@Composable
private fun Spacer(modifier: Modifier) {
    androidx.compose.foundation.layout.Spacer(modifier = modifier)
}

@Composable
private fun ShapeCategoryPickerRow(
    activeLayer: LayerModel?,
    isShapeLayer: Boolean,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val currentKind = if (isShapeLayer && activeLayer != null) activeLayer.shapeKind else ShapeKind.SMART_RECTANGLE
    var activeCategory by remember(currentKind) { mutableStateOf(currentKind.category) }
    val shapesInCat = remember(activeCategory) {
        ShapeKind.catalogEntries.filter { it.category == activeCategory }
    }
    val categoryOptions = remember {
        ShapeCategory.entries.map { cat -> StudioDropdownOption(cat, cat.label) }
    }
    val shapeOptions = remember(shapesInCat, isShapeLayer) {
        shapesInCat.map { spec ->
            StudioDropdownOption(spec, if (isShapeLayer) spec.label else "+ ${spec.label}")
        }
    }
    val activeSpec = remember(shapesInCat, activeLayer?.shapeKind, activeLayer?.shapeId, isShapeLayer) {
        shapesInCat.firstOrNull { isShapeLayer && activeLayer?.effectiveShapeId() == it.canonicalShapeId }
            ?: shapesInCat.firstOrNull()
            ?: ShapeKind.SMART_RECTANGLE
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompactStudioDropdown(
            prefixLabel = "Cat",
            selectedValue = activeCategory,
            options = categoryOptions,
            onValueSelected = { activeCategory = it },
            modifier = Modifier.weight(1f),
            accentColor = ElectricCyan,
            testTag = "dropdown_modular_shape_cat"
        )
        CompactStudioDropdown(
            prefixLabel = "Shape",
            selectedValue = activeSpec,
            options = shapeOptions,
            onValueSelected = { spec ->
                if (isShapeLayer) {
                    onIntent(WorkspaceIntent.ChangeActiveLayerShape(spec))
                } else {
                    onIntent(WorkspaceIntent.AddShapeLayer(spec))
                }
            },
            modifier = Modifier.weight(1f),
            accentColor = ZenithEmerald,
            testTag = "dropdown_modular_shape_kind"
        )
    }
}

@Composable
private fun ShapeParamSpecList(
    parameters: List<ShapeParameterSpec>,
    resolvedParams: Map<String, Float>,
    onParamChange: (String, Float) -> Unit
) {
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp
    if (parameters.isEmpty()) {
        Text(
            text = "No extra parameters in this section.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(8.dp)
        )
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        parameters.forEach { spec ->
            val currentVal = (resolvedParams[spec.key] ?: spec.defaultVal).coerceIn(spec.min, spec.max)
            when (spec.type) {
                ShapeControlType.SLIDER -> {
                    PrecisionJogWheel(
                        value = currentVal,
                        onValueChange = { onParamChange(spec.key, it) },
                        label = spec.label,
                        valueRange = spec.min..spec.max,
                        step = spec.step,
                        unitSuffix = spec.unit,
                        accentColor = ZenithEmerald,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("modular_shape_slider_${spec.key}")
                    )
                }

                ShapeControlType.STEPPER -> {
                    val intVal = currentVal.roundToInt().coerceIn(spec.min.roundToInt(), spec.max.roundToInt())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = spec.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardSurfaceElevated)
                                    .clickable {
                                        onParamChange(spec.key, (intVal - 1).coerceAtLeast(spec.min.roundToInt()).toFloat())
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease ${spec.label}", tint = TextPrimary, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = "$intVal",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.width(28.dp),
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardSurfaceElevated)
                                    .clickable {
                                        onParamChange(spec.key, (intVal + 1).coerceAtMost(spec.max.roundToInt()).toFloat())
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase ${spec.label}", tint = TextPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                ShapeControlType.SELECT -> {
                    val selectedIdx = currentVal.roundToInt().coerceIn(0, (spec.options.size - 1).coerceAtLeast(0))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = spec.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            spec.options.forEachIndexed { idx, opt ->
                                val isSel = idx == selectedIdx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(btnRadius))
                                        .background(if (isSel) ZenithEmerald else CardSurface)
                                        .border(1.dp, if (isSel) ZenithEmerald else HairlineBorder, RoundedCornerShape(btnRadius))
                                        .clickable { onParamChange(spec.key, idx.toFloat()) }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) Color(0xFF0A0E14) else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                ShapeControlType.BOOLEAN -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(btnRadius))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(btnRadius))
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = spec.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                            checked = currentVal >= 0.5f,
                            onCheckedChange = { onParamChange(spec.key, if (it) 1f else 0f) },
                            modifier = Modifier.testTag("modular_shape_toggle_${spec.key}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeTextureCompactSection(
    activeLayer: LayerModel,
    onPickShapeTexture: () -> Unit,
    onIntent: (WorkspaceIntent) -> Unit
) {
    val tex = activeLayer.shapeTexture
    val hasTexture = tex.assetUri.isNotBlank()
    val btnRadius = StudioThemeManager.uiButtonCornerRadiusDp.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Shape Texture Fill",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            com.zenith.studio.presentation.workspace.components.ThemedSwitch(
                checked = tex.enabled,
                onCheckedChange = { onIntent(WorkspaceIntent.UpdateShapeTexture(enabled = it, recordUndo = true)) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(btnRadius))
                    .background(ElectricCyan.copy(alpha = 0.16f))
                    .border(1.dp, ElectricCyan, RoundedCornerShape(btnRadius))
                    .clickable {
                        onIntent(WorkspaceIntent.RequestPickShapeTexture(activeLayer.id))
                        onPickShapeTexture()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hasTexture) "Replace Texture" else "+ Import Texture",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            if (hasTexture) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(btnRadius))
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(btnRadius))
                        .clickable { onIntent(WorkspaceIntent.RemoveShapeTexture) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
