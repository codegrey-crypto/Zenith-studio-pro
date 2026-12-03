package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.data.models.StudioDocument
import com.zenith.studio.domain.rendering.DevicePerformanceProfile
import com.zenith.studio.domain.rendering.ExportFormat
import com.zenith.studio.domain.serialization.ZenithProjectSerializer
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Streamlined 7-Item Visual Asset & Project Import Hub:
 * 1. Import Local Image / SVG
 * 2. Import from Saved Elements
 * 3. Search Transparent PNGs
 * 4. Search Web Images & Photos
 * 5. Search 2D Vector Icons (300K+)
 * 6. Browse 3D Studio Icons
 * 7. Import Project or PDF Document
 */
@Composable
fun AddLayerDialog(
    onIntent: (WorkspaceIntent) -> Unit,
    onPickImage: () -> Unit,
    onPickPdfDocument: () -> Unit = {},
    onPickXmlDocument: () -> Unit = {},
    isLowRamMode: Boolean = DevicePerformanceProfile.currentProfile.isLowEndDevice,
    asInlinePanel: Boolean = false,
    onDismiss: () -> Unit
) {
    var showProjectOrPdfOptions by remember { mutableStateOf(false) }
    var declarativeCode by remember { mutableStateOf("") }
    val modalSurface = if (isLowRamMode) DevicePerformanceProfile.LiteModeModalSurface else ElevatedSlate

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (asInlinePanel) Modifier else Modifier.heightIn(max = 640.dp))
                .clip(RoundedCornerShape(if (asInlinePanel) 16.dp else 24.dp))
                .background(modalSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(if (asInlinePanel) 16.dp else 24.dp))
                .padding(18.dp)
                .then(if (asInlinePanel) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .testTag("sheet_import_layer"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Import & Insert Studio Layer",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "7-Channel Visual Asset & Project Discovery Hub",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // 1. Import Local Image / SVG
            AddLayerOptionRow(
                icon = Icons.Default.Image,
                title = "1. Import Local Image / SVG",
                subtitle = "Pick JPEG, PNG, WebP, or SVG from device storage",
                badge = "LOCAL",
                tag = "add_layer_image"
            ) {
                onDismiss()
                onPickImage()
            }

            // 2. Import from Saved Elements
            AddLayerOptionRow(
                icon = Icons.Default.Extension,
                title = "2. Import from Saved Elements",
                subtitle = "Insert saved vector components & stamps from local library",
                badge = "LIBRARY",
                tag = "add_layer_elements"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.SAVED_ELEMENTS))
            }

            // 3. Search Transparent PNGs
            AddLayerOptionRow(
                icon = Icons.Default.Public,
                title = "3. Search Transparent PNGs",
                subtitle = "Find cutout PNGs & auto-remove backgrounds",
                badge = "ALPHA PNG",
                tag = "add_layer_transparent_pngs"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.TRANSPARENT_PNGS))
            }

            // 4. Search Web Images & Photos
            AddLayerOptionRow(
                icon = Icons.Default.Image,
                title = "4. Search Web Images & Photos",
                subtitle = "Search millions of open-licensed photos & web graphics",
                badge = "WEB PHOTOS",
                tag = "add_layer_web_images"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.WEB_IMAGES))
            }

            // 5. Search 2D Vector Icons (300K+)
            AddLayerOptionRow(
                icon = Icons.Default.Code,
                title = "5. Search 2D Vector Icons (300K+)",
                subtitle = "Import scalable SVG icons via Iconify API",
                badge = "SVG ICONS",
                tag = "add_layer_vector_icons"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.VECTOR_ICONS_2D))
            }

            // 6. Browse 3D Studio Icons
            AddLayerOptionRow(
                icon = Icons.Default.Extension,
                title = "6. Browse 3D Studio Icons",
                subtitle = "Insert 4K CC0 3D rendered icons (Clay, Color, Gradient, Iso)",
                badge = "3D CC0",
                tag = "add_layer_3d_icons"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.STUDIO_ICONS_3D))
            }

            // 7. Import Project or PDF Document + AI Project Architect (.ZNT)
            AddLayerOptionRow(
                icon = Icons.Default.PictureAsPdf,
                title = "7. Import Project, PDF or AI Architect (.ZNT)",
                subtitle = "Load .zenith, .znt, Alight Motion .xml, PDF, or Generate via AI",
                badge = "PROJECT / AI",
                tag = "add_layer_project_or_pdf"
            ) {
                showProjectOrPdfOptions = !showProjectOrPdfOptions
            }

            if (showProjectOrPdfOptions) {
                val dialogClipboard = LocalClipboardManager.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "AI PROJECT ARCHITECT (IMAGE-TO-ZENITH .ZNT)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Mode 1: Copy the Master System Prompt (with exact artboard dimensions, coordinate safe-zones, gradient stop alpha rules & #40 Reeded Glass schemas) and paste it into ChatGPT / Claude / Gemini alongside any poster reference image.",
                        fontSize = 10.5.sp,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                val dynamicPrompt = com.zenith.studio.domain.serialization.ZenithAiSkillGuide.buildMasterPromptForArtboard(
                                    artboardWidth = 1080,
                                    artboardHeight = 1350,
                                    artboardName = "ZENITH STUDIO ARTBOARD"
                                )
                                dialogClipboard.setText(AnnotatedString(dynamicPrompt))
                                onIntent(WorkspaceIntent.ShowStatusMessage("Copied AI Project Architect Master Prompt to clipboard!"))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                            modifier = Modifier.weight(1.3f).height(36.dp).testTag("btn_copy_ai_architect_prompt")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy Master AI Prompt", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Button(
                            onClick = {
                                val clipText = dialogClipboard.getText()?.text.orEmpty()
                                if (clipText.isNotBlank()) {
                                    declarativeCode = clipText
                                } else {
                                    onIntent(WorkspaceIntent.ShowStatusMessage("Clipboard is empty"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                            modifier = Modifier.weight(1f).height(36.dp).testTag("btn_load_sample_ai_poster")
                        ) {
                            Text("Paste Clipboard", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    var pdfEditableMode by remember { mutableStateOf(true) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "PDF IMPORT MODE (MULTI-PAGE UNSTACKED ARTBOARDS)",
                            fontSize = 10.sp,
                            color = ZenithEmerald,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (pdfEditableMode) ZenithEmerald else ObsidianBackground)
                                    .border(1.dp, if (pdfEditableMode) ZenithEmerald else HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        pdfEditableMode = true
                                        onIntent(WorkspaceIntent.SetPdfImportEditableMode(true))
                                    }
                                    .padding(vertical = 6.dp, horizontal = 6.dp)
                                    .testTag("pdf_mode_editable_layers"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Editable Layers (Text + Vectors)",
                                    fontSize = 9.5.sp,
                                    color = if (pdfEditableMode) ObsidianBackground else TextSecondary,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (!pdfEditableMode) ElectricCyan else ObsidianBackground)
                                    .border(1.dp, if (!pdfEditableMode) ElectricCyan else HairlineBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        pdfEditableMode = false
                                        onIntent(WorkspaceIntent.SetPdfImportEditableMode(false))
                                    }
                                    .padding(vertical = 6.dp, horizontal = 6.dp)
                                    .testTag("pdf_mode_flattened_render"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Flattened Page Render",
                                    fontSize = 9.5.sp,
                                    color = if (!pdfEditableMode) ObsidianBackground else TextSecondary,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                onIntent(WorkspaceIntent.SetPdfImportEditableMode(pdfEditableMode))
                                onDismiss()
                                onPickPdfDocument()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBackground),
                            modifier = Modifier.weight(1f).testTag("add_layer_pdf")
                        ) {
                            Text("Import Multi-Page PDF", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                onPickXmlDocument()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ZenithEmerald),
                            modifier = Modifier.weight(1f).testTag("add_layer_xml")
                        ) {
                            Text("Browse .znt / .zenith / .xml", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    OutlinedTextField(
                        value = declarativeCode,
                        onValueChange = { declarativeCode = it },
                        label = { Text("Mode 2: Paste AI .znt / .zenith JSON or <ZenithProject> XML") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("input_ai_architect_json")
                    )
                    if (declarativeCode.isNotBlank()) {
                        Button(
                            onClick = {
                                onIntent(WorkspaceIntent.ImportDeclarativeProjectString(declarativeCode))
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                            modifier = Modifier.fillMaxWidth().testTag("btn_validate_hydrate_ai_json")
                        ) {
                            Text("Validate & Hydrate onto Artboard", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            // 8. Light Effects, Streaks & Grunge Overlays
            AddLayerOptionRow(
                icon = Icons.Default.Image,
                title = "8. Light Effects, Streaks & Grunge Overlays",
                subtitle = "Import transparent light leaks, lens flares, grunge, film grain & glass textures",
                badge = "FX / TEXTURE",
                tag = "add_layer_light_grunge_overlays"
            ) {
                onDismiss()
                onIntent(WorkspaceIntent.OpenAssetDiscoveryModal(com.zenith.studio.presentation.workspace.AssetDiscoveryMode.LIGHT_AND_GRUNGE_OVERLAYS))
            }
        }
    }

    if (asInlinePanel) {
        content()
    } else {
        Dialog(onDismissRequest = onDismiss) {
            content()
        }
    }
}

@Composable
private fun AddLayerOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = ZenithEmerald, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        fontSize = 9.5.sp,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

