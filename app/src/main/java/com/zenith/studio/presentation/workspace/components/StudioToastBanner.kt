package com.zenith.studio.presentation.workspace.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import kotlinx.coroutines.delay

/**
 * Auto-dismissing Toast Notification Banner with optional action button (e.g. "Find Missing Fonts").
 */
@Composable
fun StudioToastBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    var displayedText by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) {
        displayedText = message
    }

    LaunchedEffect(message, actionLabel) {
        if (!message.isNullOrBlank()) {
            delay(if (!actionLabel.isNullOrBlank()) 6500L else 3000L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = slideInVertically(
            initialOffsetY = { -it - 32 },
            animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing)),
        exit = slideOutVertically(
            targetOffsetY = { -it - 32 },
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        val cardRadius = com.example.ui.theme.StudioThemeManager.uiCardCornerRadiusDp.dp
        val btnRadius = com.example.ui.theme.StudioThemeManager.uiButtonCornerRadiusDp.dp
        Row(
            modifier = Modifier
                .widthIn(min = 180.dp, max = 460.dp)
                .clip(RoundedCornerShape(cardRadius))
                .background(CardSurfaceElevated)
                .border(1.5.dp, ZenithEmerald, RoundedCornerShape(cardRadius))
                .pointerInput(message) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount < -6f) {
                            onDismiss()
                        }
                    }
                }
                .clickable { onDismiss() }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ZenithEmerald),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = ObsidianBackground,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = displayedText,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(btnRadius))
                        .background(ZenithEmerald.copy(alpha = 0.20f))
                        .border(1.dp, ZenithEmerald, RoundedCornerShape(btnRadius))
                        .clickable { onActionClick() }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("toast_banner_action_btn"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = actionLabel,
                        tint = ZenithEmerald,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenithEmerald,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Dismiss notification",
                tint = TextSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}
