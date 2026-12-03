package com.zenith.studio.presentation.tools.text

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZenithEmerald
import com.zenith.studio.presentation.workspace.WorkspaceIntent
import java.net.URLEncoder

private data class FontWebSitePreset(
    val label: String,
    val url: String
)

private val QUICK_FONT_SITES = listOf(
    FontWebSitePreset("DaFont", "https://www.dafont.com"),
    FontWebSitePreset("Google Fonts", "https://fonts.google.com"),
    FontWebSitePreset("FontSpace", "https://www.fontspace.com"),
    FontWebSitePreset("1001 Fonts", "https://www.1001fonts.com"),
    FontWebSitePreset("Fontesk", "https://fontesk.com"),
    FontWebSitePreset("Velvetyne", "https://velvetyne.fr")
)

private fun buildDaFontSearchUrl(fontName: String): String =
    "https://www.dafont.com/search.php?q=${URLEncoder.encode(fontName.trim(), "UTF-8")}"

private fun buildFontSpaceSearchUrl(fontName: String): String =
    "https://www.fontspace.com/search?q=${URLEncoder.encode(fontName.trim(), "UTF-8")}"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebFontBrowserSheet(
    onIntent: (WorkspaceIntent) -> Unit,
    onUploadLocalFont: () -> Unit,
    missingProjectFonts: List<String> = emptyList(),
    initialSearchQuery: String? = null,
    isLowRamMode: Boolean = false
) {
    val startUrl = remember(initialSearchQuery, missingProjectFonts) {
        val targetFont = initialSearchQuery?.takeIf { it.isNotBlank() } ?: missingProjectFonts.firstOrNull()
        if (!targetFont.isNullOrBlank()) {
            buildDaFontSearchUrl(targetFont)
        } else {
            "https://www.dafont.com"
        }
    }

    var currentUrl by remember { mutableStateOf(startUrl) }
    var addressInput by remember { mutableStateOf(startUrl) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastDownloadStatus by remember {
        mutableStateOf(
            if (!initialSearchQuery.isNullOrBlank()) {
                "Searching DaFont for \"$initialSearchQuery\" — tap Download on any font to auto-install & apply!"
            } else {
                "Tap any Download button on DaFont, FontSpace, or Google Fonts to auto-install!"
            }
        )
    }

    fun loadUrl(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val resolved = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> buildDaFontSearchUrl(trimmed)
        }
        currentUrl = resolved
        addressInput = resolved
        webViewRef?.loadUrl(resolved)
    }

    LaunchedEffect(initialSearchQuery) {
        if (!initialSearchQuery.isNullOrBlank()) {
            val searchUrl = buildDaFontSearchUrl(initialSearchQuery)
            lastDownloadStatus = "Searching DaFont for \"$initialSearchQuery\" — tap Download to auto-install & bind to canvas!"
            loadUrl(searchUrl)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                clearHistory()
                removeAllViews()
                destroy()
            }
            webViewRef = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("web_font_browser_sheet"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Missing Project Fonts Quick-Search Chips (Tier 2 Fallback)
        if (missingProjectFonts.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ZenithEmerald.copy(alpha = 0.12f))
                    .border(1.dp, ZenithEmerald.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MISSING PROJECT FONTS (${missingProjectFonts.size}) — TAP TO SEARCH & DOWNLOAD",
                        color = ZenithEmerald,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Auto-binds on download",
                        color = TextSecondary,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    missingProjectFonts.forEach { fontName ->
                        val daFontUrl = buildDaFontSearchUrl(fontName)
                        val fontSpaceUrl = buildFontSpaceSearchUrl(fontName)
                        val isActiveDaFont = currentUrl.equals(daFontUrl, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isActiveDaFont) ZenithEmerald.copy(alpha = 0.22f) else CardSurface)
                                .border(
                                    1.dp,
                                    if (isActiveDaFont) ZenithEmerald else HairlineBorder,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    lastDownloadStatus = "Searching DaFont for \"$fontName\" — tap Download to auto-apply!"
                                    loadUrl(daFontUrl)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("missing_font_chip_${fontName.lowercase().replace(" ", "_")}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search $fontName",
                                tint = ZenithEmerald,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Search \"$fontName\"",
                                color = if (isActiveDaFont) ZenithEmerald else TextPrimary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ObsidianBackground)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                .clickable {
                                    lastDownloadStatus = "Searching FontSpace for \"$fontName\" — tap Download to auto-apply!"
                                    loadUrl(fontSpaceUrl)
                                }
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "\"$fontName\" on FontSpace",
                                color = TextSecondary,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Quick-Access Font Directory Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QUICK_FONT_SITES.forEach { site ->
                val isSelected = currentUrl.startsWith(site.url, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) ZenithEmerald.copy(alpha = 0.18f) else ObsidianBackground)
                        .border(
                            1.dp,
                            if (isSelected) ZenithEmerald else HairlineBorder,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable { loadUrl(site.url) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = site.label,
                        color = if (isSelected) ZenithEmerald else TextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Browser Navigation + URL / Search Bar + Upload Local File Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .clickable {
                        if (webViewRef?.canGoBack() == true) webViewRef?.goBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(14.dp))
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .clickable {
                        if (webViewRef?.canGoForward() == true) webViewRef?.goForward()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", tint = TextPrimary, modifier = Modifier.size(14.dp))
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .clickable { webViewRef?.reload() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = TextPrimary, modifier = Modifier.size(14.dp))
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBackground)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Public, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(6.dp))
                BasicTextField(
                    value = addressInput,
                    onValueChange = { addressInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 10.sp),
                    cursorBrush = SolidColor(ZenithEmerald),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { loadUrl(addressInput) }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (addressInput.isEmpty()) {
                            Text("Enter URL or search DaFont...", color = TextMuted, fontSize = 10.sp)
                        }
                        inner()
                    }
                )
                Icon(
                    Icons.Default.Search,
                    contentDescription = "Go",
                    tint = ZenithEmerald,
                    modifier = Modifier
                        .size(15.dp)
                        .clickable { loadUrl(addressInput) }
                )
            }

            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ZenithEmerald.copy(alpha = 0.16f))
                    .border(1.dp, ZenithEmerald, RoundedCornerShape(6.dp))
                    .clickable { onUploadLocalFont() }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = "Import Local Font", tint = ZenithEmerald, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Import File", color = ZenithEmerald, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Auto-Download Interceptor Status Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(CardSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.CloudDownload, contentDescription = null, tint = ZenithEmerald, modifier = Modifier.size(13.dp))
            Text(
                text = lastDownloadStatus,
                color = TextSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        if (isLoading && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = ZenithEmerald,
                trackColor = ObsidianBackground
            )
        }

        // Embedded WebView with automatic .zip / .ttf / .otf download interception
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = !isLowRamMode
                            loadsImagesAutomatically = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressInput = url
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressInput = url
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString() ?: return false
                                val lower = target.lowercase()
                                if (lower.endsWith(".ttf") ||
                                    lower.endsWith(".otf") ||
                                    lower.endsWith(".zip") ||
                                    lower.contains("dl.dafont.com/dl/") ||
                                    lower.contains("/download/") && (lower.contains("font") || lower.contains("zip"))
                                ) {
                                    lastDownloadStatus = "Downloading & extracting font package from ${request.url.host.orEmpty()}..."
                                    onIntent(
                                        WorkspaceIntent.ImportFontFromWebDownload(
                                            url = target,
                                            userAgent = view?.settings?.userAgentString.orEmpty(),
                                            contentDisposition = "",
                                            mimeType = "application/zip"
                                        )
                                    )
                                    return true
                                }
                                return false
                            }
                        }
                        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                            lastDownloadStatus = "Auto-installing downloaded font package..."
                            onIntent(
                                WorkspaceIntent.ImportFontFromWebDownload(
                                    url = url,
                                    userAgent = userAgent.orEmpty(),
                                    contentDisposition = contentDisposition.orEmpty(),
                                    mimeType = mimetype.orEmpty()
                                )
                            )
                        }
                        webViewRef = this
                        loadUrl(currentUrl)
                    }
                }
            )
        }
    }
}
