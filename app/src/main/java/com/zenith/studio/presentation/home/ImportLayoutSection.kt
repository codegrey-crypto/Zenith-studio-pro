package com.zenith.studio.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.PdfOrangeAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.domain.serialization.ZenithAiSkillGuide
import com.zenith.studio.presentation.workspace.WorkspaceIntent

@Composable
fun ImportLayoutSection(
    onBrowseAlightXml: () -> Unit,
    onBrowsePdfPages: () -> Unit,
    onLaunchWebHub: () -> Unit,
    onIntent: (WorkspaceIntent) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var showPasteEditor by remember { mutableStateOf(false) }
    var showSkillPreview by remember { mutableStateOf(false) }
    var scriptContent by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Primary Declarative Project File & AI Script Import Hub (.ZENITH / .JSON / .ZML / .XML)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSurface)
                .border(1.dp, ZenithEmerald, RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, ZenithEmerald, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = Icons.Default.Code, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(20.dp))
            }
            Text(
                text = "ZENITH PROJECT & AI SCRIPT (.JSON / .ZENITH / .ZML / .XML)",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Import any exported Zenith Project file (.zenith, .json, .zml, .xml) or paste an AI-generated poster/layout script to reconstruct 100% of artboards, layers, typography, perspective grids, and effects.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = onBrowseAlightXml,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(imageVector = Icons.Default.FilePresent, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "BROWSE & IMPORT PROJECT FILE (.JSON / .ZML / .XML)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showPasteEditor = !showPasteEditor },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ElectricCyan),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Icon(imageVector = Icons.Default.Code, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(text = if (showPasteEditor) "HIDE SCRIPT EDITOR" else "PASTE AI JSON / ZML", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(ZenithAiSkillGuide.SKILL_MD_PROMPT))
                        showSkillPreview = !showSkillPreview
                        onIntent(WorkspaceIntent.ShowStatusMessage("Copied AI SKILL.md Prompt to clipboard!"))
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ZenithEmerald),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(text = "COPY AI SKILL.MD", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (showPasteEditor) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Paste .zenith JSON or <ZenithProject> .zml XML",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Button(
                            onClick = {
                                val clipText = clipboard.getText()?.text.orEmpty()
                                if (clipText.isNotBlank()) {
                                    scriptContent = clipText
                                } else {
                                    onIntent(WorkspaceIntent.ShowStatusMessage("Clipboard is empty"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceElevated, contentColor = ZenithEmerald),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("Paste from Clipboard", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = scriptContent,
                        onValueChange = { scriptContent = it },
                        label = { Text("Paste Project JSON or XML Script") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            if (scriptContent.isNotBlank()) {
                                onIntent(WorkspaceIntent.ImportDeclarativeProjectString(scriptContent))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenithEmerald, contentColor = ObsidianBackground),
                        modifier = Modifier.fillMaxWidth().height(40.dp)
                    ) {
                        Text("IMPORT & OPEN PROJECT IN STUDIO", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            if (showSkillPreview) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBackground)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "AI SKILL.MD PROMPT (COPIED TO CLIPBOARD — GIVE THIS TO ANY AI):",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = ZenithAiSkillGuide.SKILL_MD_PROMPT.take(900) + "\n... [Full SKILL.md copied to clipboard]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = TextMuted
                    )
                }
            }
        }

        // 2. Zenith Studio XML
        ImportProtocolCard(
            title = "ZENITH STUDIO COMPATIBLE XML",
            description = "Bi-directionally parse Zenith Studio XML design templates into native layered canvas designs, or output layered compositions back into production-compatible XML scenes.",
            buttonText = "BROWSE AND IMPORT ZENITH XML",
            buttonColor = CardSurfaceElevated,
            buttonTextColor = ZenithEmerald,
            icon = Icons.Default.FilePresent,
            onClick = onBrowseAlightXml
        )

        // 3. High-Fidelity PDF Artboards
        ImportProtocolCard(
            title = "HIGH-FIDELITY PDF ARTBOARD ENGINE",
            description = "Import multi-page PDF files and instantly convert each individual page into active and high-resolution artboards inside your layered creative canvas workspace.",
            buttonText = "BROWSE AND IMPORT PDF PAGES",
            buttonColor = PdfOrangeAccent,
            buttonTextColor = TextPrimary,
            icon = Icons.Default.PictureAsPdf,
            onClick = onBrowsePdfPages
        )
    }
}

@Composable
private fun ImportProtocolCard(
    title: String,
    description: String,
    buttonText: String,
    buttonColor: Color,
    buttonTextColor: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianBackground)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = buttonTextColor, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = buttonColor, contentColor = buttonTextColor),
            modifier = Modifier.fillMaxWidth().height(40.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = buttonText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}
