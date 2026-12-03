package com.zenith.studio.presentation.workspace.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.AmberHandleGold
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.engine.RenderPipelineController
import com.zenith.studio.engine.RenderPipelineState

/**
 * Non-destructive Operate-Mode overlay banner rendered ONLY while [RenderPipelineState] is
 * [RenderPipelineState.ContextLost] or [RenderPipelineState.Recovering].
 *
 * Design compliance:
 * - Mounted inside a parent [Box] overlay so showing/hiding causes zero viewport layout shift.
 * - Uses Operate Mode dark tokens (`ElevatedSlate`, `TextPrimary`, `ZenithEmerald` / `ElectricCyan` / `AmberHandleGold`).
 * - Strict 4dp/8dp spacing rhythm and >= 48x48dp accessible recovery action target.
 */
@Composable
fun ViewportContextRecoveryBanner(
    modifier: Modifier = Modifier,
    onRetryRecovery: () -> Unit = {
        RenderPipelineController.beginRecovery()
    }
) {
    val pipelineState by RenderPipelineController.state.collectAsStateWithLifecycle()
    val isLost = pipelineState is RenderPipelineState.ContextLost
    val isRecovering = pipelineState is RenderPipelineState.Recovering
    if (!isLost && !isRecovering) return

    val accentColor = if (isLost) AmberHandleGold else ElectricCyan
    val titleRes = if (isLost) R.string.viewport_context_lost_title else R.string.viewport_context_recovering_title
    val subtitleRes = if (isLost) R.string.viewport_context_lost_subtitle else R.string.viewport_context_recovering_subtitle

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .testTag("viewport_context_recovery_banner"),
            shape = RoundedCornerShape(12.dp),
            color = ElevatedSlate.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(accentColor.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRecovering) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(20.dp)
                                .testTag("viewport_recovery_spinner"),
                            color = ElectricCyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = stringResource(titleRes),
                            tint = AmberHandleGold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(titleRes),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.testTag("viewport_recovery_banner_title")
                    )
                    Text(
                        text = stringResource(subtitleRes),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 2
                    )
                }

                if (isLost) {
                    Button(
                        onClick = onRetryRecovery,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("btn_viewport_context_recover"),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ZenithEmerald,
                            contentColor = ObsidianBackground
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.viewport_context_recover_action),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.viewport_context_recover_action),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
