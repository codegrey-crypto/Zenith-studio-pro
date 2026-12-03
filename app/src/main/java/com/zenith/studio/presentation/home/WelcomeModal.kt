package com.zenith.studio.presentation.home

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.ActiveBorderWhite
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

const val OFFICIAL_YOUTUBE_TUTORIALS_URL = "https://www.youtube.com/@ZenithStudioOfficial"
const val OFFICIAL_WHATSAPP_COMMUNITY_URL = "https://chat.whatsapp.com/ZenithStudioCreators"
const val OFFICIAL_FREE_ASSETS_URL = "https://zenithstudio.design/free-assets"

@Composable
fun WelcomeModal(
    youtubeUrl: String = OFFICIAL_YOUTUBE_TUTORIALS_URL,
    whatsappUrl: String = OFFICIAL_WHATSAPP_COMMUNITY_URL,
    freeAssetsUrl: String = OFFICIAL_FREE_ASSETS_URL,
    initialDontShowAgain: Boolean = false,
    onDismiss: (Boolean) -> Unit
) {
    val uriHandler = LocalUriHandler.current

    Dialog(onDismissRequest = { onDismiss(false) }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                .padding(18.dp)
                .testTag("welcome_modal"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(CardSurfaceElevated)
                    .border(1.dp, HairlineBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = ActiveBorderWhite,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Welcome to Zenith Studio",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Master the tools, join our community of creators, and get free design resources to kickstart your projects!",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))

            WelcomeLinkCard(
                title = "YouTube Tutorials",
                subtitle = "Watch step-by-step guides",
                icon = Icons.Default.PlayArrow,
                badgeColor = Color(0xFFEF4444),
                onClick = { runCatching { uriHandler.openUri(youtubeUrl) } }
            )
            Spacer(modifier = Modifier.height(8.dp))
            WelcomeLinkCard(
                title = "WhatsApp Community",
                subtitle = "Connect, share & get help",
                icon = Icons.Default.Forum,
                badgeColor = Color(0xFF10B981),
                onClick = { runCatching { uriHandler.openUri(whatsappUrl) } }
            )
            Spacer(modifier = Modifier.height(8.dp))
            WelcomeLinkCard(
                title = "Free Assets",
                subtitle = "Download fonts, icons & more",
                icon = Icons.Default.CardGiftcard,
                badgeColor = Color(0xFF3B82F6),
                onClick = { runCatching { uriHandler.openUri(freeAssetsUrl) } }
            )

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { onDismiss(false) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ActiveBorderWhite,
                    contentColor = ObsidianBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testTag("enter_studio_button")
            ) {
                Text(
                    text = "Enter Studio",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WelcomeLinkCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianBackground)
            .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Icon(imageVector = Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = badgeColor, modifier = Modifier.size(15.dp))
    }
}
