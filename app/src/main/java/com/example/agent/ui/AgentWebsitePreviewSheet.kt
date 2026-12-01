package com.example.agent.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Message
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiResult
import com.example.agent.repository.AgentRepository
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.util.Locale

// ============================================================================
// 1. Website Preview Modes, Viewport Presets & Status States
// ============================================================================

enum class WebsitePreviewStatus(val label: String) {
    LOADING("Loading"),
    READY("Ready"),
    EXPIRED("Expired"),
    ERROR("Error")
}

enum class WebsitePreviewViewMode {
    PREVIEW,
    CODE
}

enum class WebsiteDeviceViewport(
    val id: String,
    val label: String,
    val viewportCssWidthPx: Int,
    val containerMaxWidthDp: Dp
) {
    PHONE("phone", "Phone", 390, 412.dp),
    TABLET("tablet", "Tablet", 768, 768.dp),
    DESKTOP("desktop", "Desktop", 1280, 1280.dp);

    companion object {
        fun fromId(raw: String?): WebsiteDeviceViewport {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "tablet", "ipad" -> TABLET
                "desktop", "web", "laptop" -> DESKTOP
                else -> PHONE
            }
        }
    }
}

// ============================================================================
// 2. WebView Isolation & Security Configuration (Section 8)
// ============================================================================

/**
 * Strict Content-Security-Policy injected into every untrusted generated HTML document
 * rendered inside the isolated Website Preview WebView.
 * Blocks all external network fetches (`connect-src 'none'`), external scripts/frames/forms,
 * and allows only inline styles/scripts and `data:` inline images/fonts.
 */
const val STRICT_PREVIEW_CSP =
    "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data: blob:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';"

/**
 * Injects the strict Content-Security-Policy meta tag and the selected device's responsive
 * viewport width into [rawHtml] so switching between `Phone` (390px), `Tablet` (768px),
 * and `Desktop` (1280px) genuinely alters the layout viewport inside the isolated WebView.
 */
fun prepareSandboxedPreviewHtml(
    rawHtml: String,
    deviceViewport: WebsiteDeviceViewport = WebsiteDeviceViewport.PHONE
): String {
    val cleanHtml = rawHtml.trim()
    val viewportMeta =
        "<meta name=\"viewport\" content=\"width=${deviceViewport.viewportCssWidthPx}, initial-scale=1.0\">"
    val cspMeta =
        "<meta http-equiv=\"Content-Security-Policy\" content=\"$STRICT_PREVIEW_CSP\">"
    val StripExistingViewportRegex = Regex(
        "<meta[^>]*name\\s*=\\s*[\"']viewport[\"'][^>]*>",
        RegexOption.IGNORE_CASE
    )
    val withoutOldViewport = StripExistingViewportRegex.replace(cleanHtml, "")

    return when {
        withoutOldViewport.contains("<head>", ignoreCase = true) -> {
            withoutOldViewport.replaceFirst(
                Regex("<head>", RegexOption.IGNORE_CASE),
                "<head>\n$cspMeta\n$viewportMeta"
            )
        }
        withoutOldViewport.contains("<html", ignoreCase = true) -> {
            withoutOldViewport.replaceFirst(
                Regex("(<html[^>]*>)", RegexOption.IGNORE_CASE),
                "$1\n<head>$cspMeta$viewportMeta</head>"
            )
        }
        else -> {
            "<!DOCTYPE html><html><head><meta charset=\"UTF-8\">$cspMeta$viewportMeta</head><body>$withoutOldViewport</body></html>"
        }
    }
}

/**
 * Inspects whether a WebView request URL is permitted inside the isolated preview sandbox.
 * Only `about:blank` and safe inline `data:image/` or `data:font/` URIs are permitted.
 * All external `http://`, `https://`, `file://`, `content://`, `ws://`, `wss://`, and `javascript:`
 * network/resource requests are strictly blocked.
 */
fun isAllowedInIsolatedWebView(rawUrl: String?): Boolean {
    if (rawUrl.isNullOrBlank()) return false
    val clean = rawUrl.trim().lowercase(Locale.US)
    if (clean == "about:blank" || clean.startsWith("about:blank#")) return true
    if (clean.startsWith("data:image/") || clean.startsWith("data:font/") || clean.startsWith("data:application/font")) {
        return true
    }
    return false
}

fun isAllowedInIsolatedWebView(uri: android.net.Uri?): Boolean =
    isAllowedInIsolatedWebView(uri?.toString())

/**
 * Origin- and path-restricted allowlist check used when loading a server-resolved HTTPS website
 * preview URL directly via `WebView.loadUrl(previewUrl)`.
 * - Always permits `about:blank` and safe inline `data:image/` / `data:font/` URIs.
 * - Permits the exact resolved HTTPS `previewUrl` (and fragment anchors `#...` on it).
 * - Strictly blocks `file://`, `content://`, `javascript:`, `ws://`, `wss://`, arbitrary external
 *   hosts, and backend API routes such as `/api/v1/agent/start` or `/api/v1/agent/status`.
 */
fun isAllowedInIsolatedWebView(rawUrl: String?, allowedPreviewUrl: String?): Boolean {
    if (isAllowedInIsolatedWebView(rawUrl)) return true
    val candidate = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return false
    val allowed = allowedPreviewUrl?.trim()?.takeIf { it.isNotBlank() } ?: return false

    val candidateLower = candidate.lowercase(Locale.US)
    if (candidateLower.startsWith("file:") ||
        candidateLower.startsWith("content:") ||
        candidateLower.startsWith("javascript:") ||
        candidateLower.startsWith("data:text/html")
    ) {
        return false
    }

    val candUri = runCatching { android.net.Uri.parse(candidate) }.getOrNull() ?: return false
    val allowUri = runCatching { android.net.Uri.parse(allowed) }.getOrNull() ?: return false

    val allowScheme = allowUri.scheme?.lowercase(Locale.US) ?: return false
    val candScheme = candUri.scheme?.lowercase(Locale.US) ?: return false
    if (allowScheme != "https" && !(allowScheme == "http" && (allowUri.host == "localhost" || allowUri.host == "127.0.0.1"))) {
        return false
    }
    if (candScheme != allowScheme) return false
    if (!candUri.host.equals(allowUri.host, ignoreCase = true)) return false
    if (candUri.port != allowUri.port) return false

    val candPath = candUri.path.orEmpty().lowercase(Locale.US)
    // Never permit access to non-preview backend API endpoints from inside an untrusted website preview
    if (candPath.startsWith("/api/") && !candPath.startsWith("/api/v1/agent/artifacts/preview")) {
        return false
    }

    val allowPath = allowUri.path.orEmpty().lowercase(Locale.US)
    if (allowPath.startsWith("/api/v1/agent/artifacts/preview")) {
        // Exact preview endpoint URL (or fragment anchor on same URL)
        val candNoFrag = candidate.substringBefore('#')
        val allowNoFrag = allowed.substringBefore('#')
        return candNoFrag == allowNoFrag
    }

    // Dedicated preview host / static preview asset path on the exact same origin
    return true
}

/**
 * Isolated [WebViewClient] that permits only the freshly resolved preview URL (when provided)
 * and safe inline resources while blocking unauthorized navigation and external origins.
 */
class IsolatedPreviewWebViewClient(
    private val allowedPreviewUrl: String? = null,
    private val onBlockedRequest: (String) -> Unit = {},
    private val onMainFrameHttpError: (Int) -> Unit = {},
    private val onMainFrameLoaded: () -> Unit = {}
) : WebViewClient() {

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val urlStr = request?.url?.toString()
        if (!isAllowedInIsolatedWebView(urlStr, allowedPreviewUrl)) {
            if (urlStr != null) onBlockedRequest(urlStr)
            return createBlockedResourceResponse()
        }
        return super.shouldInterceptRequest(view, request)
    }

    @Deprecated("Deprecated in Java")
    override fun shouldInterceptRequest(view: WebView?, url: String?): WebResourceResponse? {
        if (!isAllowedInIsolatedWebView(url, allowedPreviewUrl)) {
            if (url != null) onBlockedRequest(url)
            return createBlockedResourceResponse()
        }
        return super.shouldInterceptRequest(view, url)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val urlStr = request?.url?.toString()
        if (!isAllowedInIsolatedWebView(urlStr, allowedPreviewUrl)) {
            if (urlStr != null) onBlockedRequest(urlStr)
            return true // Block arbitrary navigation
        }
        return false
    }

    @Deprecated("Deprecated in Java")
    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
        if (!isAllowedInIsolatedWebView(url, allowedPreviewUrl)) {
            if (url != null) onBlockedRequest(url)
            return true // Block arbitrary navigation
        }
        return false
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        if (request?.isForMainFrame == true && errorResponse != null) {
            onMainFrameHttpError(errorResponse.statusCode)
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (!url.isNullOrBlank()) {
            onMainFrameLoaded()
        }
    }

    private fun createBlockedResourceResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Blocked by DexCalc Isolated Sandbox",
            mapOf("Content-Security-Policy" to STRICT_PREVIEW_CSP),
            ByteArrayInputStream(ByteArray(0))
        )
    }
}

/**
 * Isolated [WebChromeClient] that denies geolocation and blocks popups / new windows.
 */
class IsolatedPreviewWebChromeClient : WebChromeClient() {
    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        // Strictly block popups and window.open()
        return false
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        callback?.invoke(origin, false, false)
    }
}

/**
 * Applies all Section 8 security lockdowns to [webView]:
 * - No JavaScript bridge (`removeJavascriptInterface` for legacy Android bridges; never calls `addJavascriptInterface`)
 * - No cookies or auth tokens
 * - `allowFileAccess = false`, `allowContentAccess = false`, universal/file URL access disabled
 * - `domStorageEnabled = false`, `databaseEnabled = false`
 * - `setGeolocationEnabled(false)`
 * - Popups & new windows disabled (`javaScriptCanOpenWindowsAutomatically = false`, `setSupportMultipleWindows(true)` + blocking `WebChromeClient`)
 * - `mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW`
 */
@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
fun configureIsolatedPreviewWebView(
    webView: WebView,
    allowedPreviewUrl: String? = null,
    onBlockedRequest: (String) -> Unit = {},
    onMainFrameHttpError: (Int) -> Unit = {},
    onMainFrameLoaded: () -> Unit = {}
) {
    // Strip any platform default JS interfaces; never add any JS bridge
    runCatching {
        webView.removeJavascriptInterface("searchBoxJavaBridge_")
        webView.removeJavascriptInterface("accessibility")
        webView.removeJavascriptInterface("accessibilityTraversal")
    }

    // Disable cookies
    runCatching {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(false)
        cookieManager.setAcceptThirdPartyCookies(webView, false)
    }

    webView.settings.apply {
        // Allow JS only inside the dedicated preview WebView while keeping file/content/universal access disabled
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        allowFileAccessFromFileURLs = false
        allowUniversalAccessFromFileURLs = false
        domStorageEnabled = false
        databaseEnabled = false
        setGeolocationEnabled(false)
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(true)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_NO_CACHE
        saveFormData = false
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = false
        displayZoomControls = false
    }

    webView.webViewClient = IsolatedPreviewWebViewClient(
        allowedPreviewUrl = allowedPreviewUrl,
        onBlockedRequest = onBlockedRequest,
        onMainFrameHttpError = onMainFrameHttpError,
        onMainFrameLoaded = onMainFrameLoaded
    )
    webView.webChromeClient = IsolatedPreviewWebChromeClient()
}

// ============================================================================
// 3. Claude-Style Website Preview Interface (`AgentWebsitePreviewSheet`)
// ============================================================================

/**
 * Claude-style Website Preview interface (`Screenshot_20261122-190256_b9ab0a89.jpg` and `Screenshot_20261122-190301_07043b1f.jpg`).
 *
 * Features:
 * - Header: Back/close (`X`) on left, centered website filename (`neuraflow.html`) + status indicator
 *   (`Ready`, `Loading`, `Error`, `Expired`), and 3-dot overflow menu (`⋮`) on right.
 * - Controls: Device viewport selector (`Phone`, `Tablet`, `Desktop`), `Refresh`, `Code` / `Preview`, `Copy`.
 * - Floating Overflow Menu (`⋮`): `Preview` (with `✓`), `Code` (`</>` with `✓`), divider,
 *   `Publish` (marked unavailable), `Copy`, `Download`, `Share`.
 * - Main Preview Area: Isolated sandboxed `WebView` (`about:blank` base URL, strict CSP, all external
 *   requests blocked) whose viewport genuinely resizes for `Phone` (390px), `Tablet` (768px), and `Desktop` (1280px).
 * - `Code` & `Copy` actions: Retrieve actual source via `POST /api/v1/agent/artifacts/resolve-file`
 *   when `html` was cleared in the persisted response.
 * - `Download` action: Downloads actual artifact file/ZIP via `downloadUrl`, refreshing expired links
 *   via `POST /api/v1/agent/artifacts/resolve` without starting a new agent run.
 * - `Share` action: Opens Android's system share sheet (`Intent.ACTION_SEND`).
 */
@Composable
fun AgentWebsitePreviewSheet(
    website: AgentWebsiteBlockData,
    artifactRepository: AgentRepository? = null,
    threadId: String? = null,
    onWebViewUrlLoaded: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var viewMode by remember(website) { mutableStateOf(WebsitePreviewViewMode.PREVIEW) }
    var selectedDevice by remember(website) {
        val initial = website.devices.firstOrNull()?.let { WebsiteDeviceViewport.fromId(it) }
            ?: WebsiteDeviceViewport.PHONE
        mutableStateOf(initial)
    }
    var isFullScreen by remember(website) { mutableStateOf(false) }
    var isOverflowMenuOpen by remember(website) { mutableStateOf(false) }

    var previewStatus by remember(website) {
        mutableStateOf(
            if (!website.html.isNullOrBlank() && website.previewUrl.isNullOrBlank() && website.artifactId.isNullOrBlank()) {
                WebsitePreviewStatus.READY
            } else {
                WebsitePreviewStatus.LOADING
            }
        )
    }
    var resolvedPreviewUrl by remember(website) { mutableStateOf<String?>(null) }
    var loadedPreviewHtml by remember(website) { mutableStateOf(website.html.orEmpty()) }
    var loadedSourceCode by remember(website) { mutableStateOf<String?>(null) }
    var isLoadingSourceCode by remember(website) { mutableStateOf(false) }
    var errorMessage by remember(website) { mutableStateOf<String?>(null) }
    var actionFeedbackBanner by remember(website) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(website) { mutableIntStateOf(0) }

    // Resolve fresh short-lived HTTPS previewUrl on demand via POST /api/v1/agent/artifacts/resolve
    // (never reuses expired cached URLs and never reconstructs base64 data URIs)
    LaunchedEffect(website, reloadNonce) {
        if (artifactRepository != null && (!website.artifactId.isNullOrBlank() || !website.previewUrl.isNullOrBlank())) {
            previewStatus = WebsitePreviewStatus.LOADING
            errorMessage = null
            when (val res = artifactRepository.resolveWebsitePreview(website, threadId = threadId)) {
                is AgentApiResult.Success -> {
                    val resolved = res.data
                    resolvedPreviewUrl = resolved.previewUrl
                    if (!resolved.inlineHtmlFallback.isNullOrBlank()) {
                        loadedPreviewHtml = resolved.inlineHtmlFallback
                    }
                    previewStatus = WebsitePreviewStatus.READY
                }
                is AgentApiResult.HttpError -> {
                    resolvedPreviewUrl = null
                    if (res.httpCode in listOf(401, 403, 410) || res.errorCode == "ARTIFACT_URL_EXPIRED") {
                        previewStatus = WebsitePreviewStatus.EXPIRED
                    } else {
                        previewStatus = WebsitePreviewStatus.ERROR
                    }
                    errorMessage = res.message
                }
                is AgentApiResult.UnauthorizedSessionExpired -> {
                    resolvedPreviewUrl = null
                    previewStatus = WebsitePreviewStatus.EXPIRED
                    errorMessage = res.message
                }
                is AgentApiResult.NetworkError -> {
                    if (!resolvedPreviewUrl.isNullOrBlank() || loadedPreviewHtml.isNotBlank()) {
                        previewStatus = WebsitePreviewStatus.READY
                    } else {
                        previewStatus = WebsitePreviewStatus.ERROR
                        errorMessage = res.message
                    }
                }
            }
        } else if (!website.previewUrl.isNullOrBlank()) {
            resolvedPreviewUrl = website.previewUrl
            previewStatus = WebsitePreviewStatus.READY
            errorMessage = null
        } else if (!website.html.isNullOrBlank()) {
            resolvedPreviewUrl = null
            loadedPreviewHtml = website.html
            previewStatus = WebsitePreviewStatus.READY
            errorMessage = null
        } else {
            resolvedPreviewUrl = null
            previewStatus = WebsitePreviewStatus.ERROR
            errorMessage = "Website preview content is unavailable."
        }
    }

    // Helper to retrieve entry source via POST /api/v1/agent/artifacts/resolve-file for Code & Copy
    val ensureEntrySourceLoaded: suspend () -> String? = {
        val existing = loadedSourceCode?.takeIf { it.isNotBlank() }
        if (existing != null) {
            existing
        } else if (artifactRepository != null && !website.artifactId.isNullOrBlank()) {
            isLoadingSourceCode = true
            val res = artifactRepository.loadWebsiteEntrySource(website, threadId = threadId)
            isLoadingSourceCode = false
            when (res) {
                is AgentApiResult.Success -> {
                    loadedSourceCode = res.data
                    res.data
                }
                else -> {
                    val fallback = loadedPreviewHtml.takeIf { it.isNotBlank() } ?: website.html
                    loadedSourceCode = fallback
                    fallback
                }
            }
        } else {
            val local = website.html?.takeIf { it.isNotBlank() } ?: loadedPreviewHtml.takeIf { it.isNotBlank() }
            loadedSourceCode = local
            local
        }
    }

    // Trigger source load when switching to Code mode
    LaunchedEffect(viewMode) {
        if (viewMode == WebsitePreviewViewMode.CODE) {
            ensureEntrySourceLoaded()
        }
    }

    val performCopySource: () -> Unit = {
        scope.launch {
            val source = ensureEntrySourceLoaded()
            if (!source.isNullOrBlank()) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(website.effectiveEntryFileName, source))
                actionFeedbackBanner = "Copied ${website.effectiveEntryFileName} source to clipboard"
            } else {
                actionFeedbackBanner = "Unable to retrieve source code to copy"
            }
        }
    }

    val performDownloadArtifact: () -> Unit = {
        scope.launch {
            val zipTargetName = AgentRepository.buildWebsiteSourceZipFileName(website.title)
            actionFeedbackBanner = "Downloading $zipTargetName..."
            val zipRes = if (artifactRepository != null) {
                artifactRepository.downloadWebsiteSourceZip(
                    website = website,
                    threadId = threadId
                )
            } else {
                AgentApiResult.HttpError(404, "NO_REPO", null, "Artifact repository unavailable for ZIP download.")
            }
            when (zipRes) {
                is AgentApiResult.Success -> {
                    val payload = zipRes.data
                    val saved = saveArtifactBytesToDeviceDownloads(
                        context = context,
                        fileName = payload.fileName,
                        mimeType = payload.mimeType,
                        bytes = payload.bytes
                    )
                    actionFeedbackBanner = saved.fold(
                        onSuccess = { "Saved $it to Downloads" },
                        onFailure = { "Downloaded ${payload.fileName}" }
                    )
                }
                is AgentApiResult.HttpError -> actionFeedbackBanner = zipRes.message
                is AgentApiResult.UnauthorizedSessionExpired -> actionFeedbackBanner = zipRes.message
                is AgentApiResult.NetworkError -> actionFeedbackBanner = zipRes.message
            }
        }
    }

    val performShareArtifact: () -> Unit = {
        scope.launch {
            val source = ensureEntrySourceLoaded() ?: loadedPreviewHtml
            shareArtifactTextContent(
                context = context,
                title = website.effectiveEntryFileName,
                content = source.ifBlank { website.title },
                mimeType = "text/html"
            )
            actionFeedbackBanner = "Opened share sheet for ${website.effectiveEntryFileName}"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AgentColors.Background)
                .testTag("agent_website_preview_sheet")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. Top Claude-Style Header Bar (Close X on left, centered filename + status, ⋮ menu on right)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121214))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .testTag("agent_website_preview_close")
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CLOSE,
                            modifier = Modifier.size(18.dp),
                            color = AgentColors.Text
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = website.effectiveEntryFileName,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("agent_website_preview_filename")
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val statusColor = when (previewStatus) {
                                WebsitePreviewStatus.READY -> AgentColors.Positive
                                WebsitePreviewStatus.LOADING -> Color(0xFF4DA3FF)
                                WebsitePreviewStatus.EXPIRED -> AgentColors.Warning
                                WebsitePreviewStatus.ERROR -> AgentColors.Error
                            }
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = previewStatus.label,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 11.sp,
                                color = AgentColors.Muted,
                                modifier = Modifier.testTag("agent_website_preview_status")
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .testTag("agent_website_preview_overflow_button")
                            .clickable { isOverflowMenuOpen = !isOverflowMenuOpen },
                        contentAlignment = Alignment.Center
                    ) {
                        WebsiteThreeDotsGlyph(
                            modifier = Modifier.size(18.dp),
                            color = AgentColors.Text
                        )
                    }
                }

                // 2. Controls Bar (Device selector: Phone / Tablet / Desktop + Refresh, Code, Copy)
                if (!isFullScreen) {
                    val supportedViewports = remember(website.devices) {
                        val mapped = website.devices.map { WebsiteDeviceViewport.fromId(it) }.distinct()
                        if (mapped.size >= 2) mapped else WebsiteDeviceViewport.entries
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF161618))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Device Viewport Selector Pills (Phone, Tablet, Desktop)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AgentColors.Surface2)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            supportedViewports.forEach { vp ->
                                val isSel = vp == selectedDevice
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (isSel) AgentColors.Text else Color.Transparent)
                                        .testTag("agent_website_device_${vp.id}")
                                        .clickable { selectedDevice = vp }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = vp.label,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSel) AgentColors.InvertedText else AgentColors.Muted
                                    )
                                }
                            }
                        }

                        // Quick Action Controls: Refresh, Code/Preview, Copy
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WebsiteToolbarChip(
                                label = "Refresh",
                                testTag = "agent_website_control_refresh",
                                onClick = { reloadNonce++ }
                            )
                            WebsiteToolbarChip(
                                label = if (viewMode == WebsitePreviewViewMode.CODE) "Preview" else "Code",
                                isActive = viewMode == WebsitePreviewViewMode.CODE,
                                testTag = "agent_website_control_code",
                                onClick = {
                                    viewMode = if (viewMode == WebsitePreviewViewMode.CODE) {
                                        WebsitePreviewViewMode.PREVIEW
                                    } else {
                                        WebsitePreviewViewMode.CODE
                                    }
                                }
                            )
                            WebsiteToolbarChip(
                                label = "Copy",
                                testTag = "agent_website_control_copy",
                                onClick = performCopySource
                            )
                        }
                    }
                }

                if (!actionFeedbackBanner.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AgentColors.Surface2)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = actionFeedbackBanner!!,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.Positive,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("agent_website_action_feedback")
                        )
                        Text(
                            text = "Dismiss",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 11.sp,
                            color = AgentColors.Muted,
                            modifier = Modifier.clickable { actionFeedbackBanner = null }
                        )
                    }
                }

                // 3. Main Preview / Code Area
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF0A0A0C)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (viewMode) {
                        WebsitePreviewViewMode.CODE -> {
                            val codeVScroll = rememberScrollState()
                            val codeHScroll = rememberScrollState()
                            val displayedCode = loadedSourceCode
                                ?: loadedPreviewHtml.takeIf { it.isNotBlank() }
                                ?: if (isLoadingSourceCode) "Loading source from /api/v1/agent/artifacts/resolve-file..." else "No source code available."

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(AgentColors.Surface1)
                                    .border(1.dp, AgentColors.Surface2, RoundedCornerShape(18.dp))
                                    .padding(14.dp)
                                    .verticalScroll(codeVScroll)
                                    .testTag("agent_website_code_viewer")
                            ) {
                                Text(
                                    text = "${website.effectiveEntryFileName} · ${selectedDevice.viewportCssWidthPx}px viewport",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = AgentColors.Muted,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                                Text(
                                    text = displayedCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = AgentColors.Text,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(codeHScroll)
                                        .testTag("agent_website_code_text")
                                )
                            }
                        }

                        WebsitePreviewViewMode.PREVIEW -> {
                            val activeUrl = resolvedPreviewUrl?.takeIf { it.isNotBlank() }
                            val hasRenderablePreview = activeUrl != null || loadedPreviewHtml.isNotBlank()
                            when {
                                previewStatus == WebsitePreviewStatus.LOADING && !hasRenderablePreview -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Loading isolated website preview...",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 14.sp,
                                            color = AgentColors.Muted
                                        )
                                    }
                                }

                                (previewStatus == WebsitePreviewStatus.ERROR || previewStatus == WebsitePreviewStatus.EXPIRED) &&
                                    !hasRenderablePreview -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(AgentColors.Surface1)
                                            .padding(20.dp)
                                            .align(Alignment.Center),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = if (previewStatus == WebsitePreviewStatus.EXPIRED) {
                                                "Preview session expired"
                                            } else {
                                                "Couldn't load website preview"
                                            },
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AgentColors.Text
                                        )
                                        Text(
                                            text = errorMessage ?: "Tap Refresh to resolve a fresh preview token.",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 13.sp,
                                            color = AgentColors.Muted
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(AgentColors.Text)
                                                .testTag("agent_website_retry_resolve")
                                                .clickable { reloadNonce++ }
                                                .padding(horizontal = 18.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = "Refresh preview",
                                                fontFamily = AgentInterFontFamily,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = AgentColors.InvertedText
                                            )
                                        }
                                    }
                                }

                                else -> {
                                    val sandboxedHtml = remember(loadedPreviewHtml, selectedDevice, activeUrl) {
                                        if (activeUrl == null) {
                                            prepareSandboxedPreviewHtml(loadedPreviewHtml, selectedDevice)
                                        } else {
                                            ""
                                        }
                                    }
                                    val frameModifier = when (selectedDevice) {
                                        WebsiteDeviceViewport.PHONE -> Modifier
                                            .widthIn(max = WebsiteDeviceViewport.PHONE.containerMaxWidthDp)
                                            .fillMaxWidth()
                                            .fillMaxHeight()
                                        WebsiteDeviceViewport.TABLET -> Modifier
                                            .widthIn(max = WebsiteDeviceViewport.TABLET.containerMaxWidthDp)
                                            .fillMaxWidth(0.94f)
                                            .fillMaxHeight()
                                            .padding(vertical = 8.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(1.dp, AgentColors.BorderStrong, RoundedCornerShape(16.dp))
                                        WebsiteDeviceViewport.DESKTOP -> Modifier
                                            .fillMaxSize()
                                            .padding(vertical = 6.dp, horizontal = 4.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, AgentColors.BorderStrong, RoundedCornerShape(12.dp))
                                    }

                                    Box(
                                        modifier = frameModifier
                                            .testTag("agent_website_viewport_container_${selectedDevice.id}")
                                    ) {
                                        AndroidView(
                                            factory = { ctx ->
                                                WebView(ctx).apply {
                                                    configureIsolatedPreviewWebView(
                                                        webView = this,
                                                        allowedPreviewUrl = activeUrl,
                                                        onMainFrameHttpError = { code ->
                                                            if (code in listOf(401, 403, 410)) {
                                                                previewStatus = WebsitePreviewStatus.EXPIRED
                                                                errorMessage = "Preview link expired (HTTP $code). Tap Refresh."
                                                            } else if (code >= 400) {
                                                                previewStatus = WebsitePreviewStatus.ERROR
                                                                errorMessage = "Preview failed to load (HTTP $code)."
                                                            }
                                                        }
                                                    )
                                                }
                                            },
                                            update = { webView ->
                                                val tagKey = if (activeUrl != null) {
                                                    "url:${selectedDevice.id}:$activeUrl:$reloadNonce"
                                                } else {
                                                    "html:${selectedDevice.id}:${sandboxedHtml.hashCode()}:$reloadNonce"
                                                }
                                                if (webView.tag != tagKey) {
                                                    webView.tag = tagKey
                                                    configureIsolatedPreviewWebView(
                                                        webView = webView,
                                                        allowedPreviewUrl = activeUrl,
                                                        onMainFrameHttpError = { code ->
                                                            if (code in listOf(401, 403, 410)) {
                                                                previewStatus = WebsitePreviewStatus.EXPIRED
                                                                errorMessage = "Preview link expired (HTTP $code). Tap Refresh."
                                                            } else if (code >= 400) {
                                                                previewStatus = WebsitePreviewStatus.ERROR
                                                                errorMessage = "Preview failed to load (HTTP $code)."
                                                            }
                                                        }
                                                    )
                                                    if (activeUrl != null) {
                                                        // Direct server-hosted HTTPS preview load (never base64 data URI)
                                                        onWebViewUrlLoaded?.invoke(activeUrl)
                                                        webView.loadUrl(activeUrl)
                                                    } else {
                                                        webView.loadDataWithBaseURL(
                                                            "about:blank",
                                                            sandboxedHtml,
                                                            "text/html",
                                                            "UTF-8",
                                                            null
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("agent_website_isolated_webview")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Bottom Action Bar (Download, Full screen, Share)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121214))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WebsiteToolbarChip(
                            label = "Download",
                            testTag = "agent_website_bottom_download",
                            onClick = performDownloadArtifact
                        )
                        WebsiteToolbarChip(
                            label = if (isFullScreen) "Exit full screen" else "Full screen",
                            isActive = isFullScreen,
                            testTag = "agent_website_bottom_fullscreen",
                            onClick = { isFullScreen = !isFullScreen }
                        )
                        WebsiteToolbarChip(
                            label = "Share",
                            testTag = "agent_website_bottom_share",
                            onClick = performShareArtifact
                        )
                    }

                    Text(
                        text = "${selectedDevice.label} · ${selectedDevice.viewportCssWidthPx}px",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        color = AgentColors.Muted,
                        modifier = Modifier.testTag("agent_website_viewport_indicator")
                    )
                }
            }

            // 5. Claude-Style Floating Overflow Menu (`Screenshot_20261122-190301_07043b1f.jpg`)
            if (isOverflowMenuOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { isOverflowMenuOpen = false }
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 60.dp, end = 16.dp)
                        .width(236.dp)
                        .shadow(20.dp, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF202024))
                        .border(1.dp, Color(0xFF323238), RoundedCornerShape(18.dp))
                        .padding(vertical = 8.dp)
                        .testTag("agent_website_overflow_menu")
                ) {
                    // Preview item (with eye icon + checkmark when active)
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.EYE,
                        label = "Preview",
                        isSelected = viewMode == WebsitePreviewViewMode.PREVIEW,
                        testTag = "agent_website_menu_preview",
                        onClick = {
                            viewMode = WebsitePreviewViewMode.PREVIEW
                            isOverflowMenuOpen = false
                        }
                    )

                    // Code item (</> icon + checkmark when active)
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.CODE,
                        label = "Code",
                        isSelected = viewMode == WebsitePreviewViewMode.CODE,
                        testTag = "agent_website_menu_code",
                        onClick = {
                            viewMode = WebsitePreviewViewMode.CODE
                            isOverflowMenuOpen = false
                        }
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .height(1.dp)
                            .background(Color(0xFF323238))
                    )

                    // Publish item (clearly disabled/marked unavailable since public deployment is not implemented)
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.PUBLISH,
                        label = "Publish",
                        trailingNote = "Unavailable",
                        enabled = false,
                        testTag = "agent_website_menu_publish",
                        onClick = {}
                    )

                    // Copy item
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.COPY,
                        label = "Copy",
                        testTag = "agent_website_menu_copy",
                        onClick = {
                            isOverflowMenuOpen = false
                            performCopySource()
                        }
                    )

                    // Download item
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.DOWNLOAD,
                        label = "Download",
                        testTag = "agent_website_menu_download",
                        onClick = {
                            isOverflowMenuOpen = false
                            performDownloadArtifact()
                        }
                    )

                    // Share item
                    WebsiteOverflowMenuItem(
                        iconType = WebsiteMenuIconType.SHARE,
                        label = "Share",
                        testTag = "agent_website_menu_share",
                        onClick = {
                            isOverflowMenuOpen = false
                            performShareArtifact()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WebsiteToolbarChip(
    label: String,
    testTag: String,
    isActive: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (isActive) AgentColors.Text else AgentColors.Surface2)
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isActive) AgentColors.InvertedText else AgentColors.Text
        )
    }
}

private enum class WebsiteMenuIconType {
    EYE,
    CODE,
    PUBLISH,
    COPY,
    DOWNLOAD,
    SHARE
}

@Composable
private fun WebsiteOverflowMenuItem(
    iconType: WebsiteMenuIconType,
    label: String,
    testTag: String,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    trailingNote: String? = null,
    onClick: () -> Unit
) {
    val contentColor = if (enabled) AgentColors.Text else AgentColors.Muted.copy(alpha = 0.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .testTag(testTag)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WebsiteMenuGlyph(
                type = iconType,
                color = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor
            )
        }

        if (isSelected) {
            AgentStrokeGlyph(
                type = AgentGlyphType.CHECK,
                modifier = Modifier.size(16.dp),
                color = AgentColors.Text
            )
        } else if (!trailingNote.isNullOrBlank()) {
            Text(
                text = trailingNote,
                fontFamily = AgentInterFontFamily,
                fontSize = 11.sp,
                color = AgentColors.Muted.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
private fun WebsiteThreeDotsGlyph(
    modifier: Modifier = Modifier,
    color: Color = AgentColors.Text
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val r = 1.8.dp.toPx()
        drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.22f))
        drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.50f))
        drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.78f))
    }
}

@Composable
private fun WebsiteMenuGlyph(
    type: WebsiteMenuIconType,
    color: Color,
    modifier: Modifier = Modifier
) {
    when (type) {
        WebsiteMenuIconType.COPY -> {
            AgentStrokeGlyph(type = AgentGlyphType.COPY, modifier = modifier, color = color)
        }
        WebsiteMenuIconType.CODE -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(
                    text = "</>",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = color
                )
            }
        }
        else -> {
            Canvas(modifier = modifier) {
                val w = size.width
                val h = size.height
                val stroke = Stroke(
                    width = 1.7.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                when (type) {
                    WebsiteMenuIconType.EYE -> {
                        val eyePath = Path().apply {
                            moveTo(w * 0.1f, h * 0.5f)
                            quadraticTo(w * 0.5f, h * 0.15f, w * 0.9f, h * 0.5f)
                            quadraticTo(w * 0.5f, h * 0.85f, w * 0.1f, h * 0.5f)
                            close()
                        }
                        drawPath(path = eyePath, color = color, style = stroke)
                        drawCircle(
                            color = color,
                            radius = w * 0.14f,
                            center = Offset(w * 0.5f, h * 0.5f),
                            style = stroke
                        )
                    }
                    WebsiteMenuIconType.PUBLISH -> {
                        // Up arrow + tray
                        drawLine(color, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.2f), stroke.width)
                        drawLine(color, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.28f, h * 0.42f), stroke.width)
                        drawLine(color, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.72f, h * 0.42f), stroke.width)
                        drawLine(color, Offset(w * 0.2f, h * 0.85f), Offset(w * 0.8f, h * 0.85f), stroke.width)
                    }
                    WebsiteMenuIconType.DOWNLOAD -> {
                        // Down arrow + tray
                        drawLine(color, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.7f), stroke.width)
                        drawLine(color, Offset(w * 0.5f, h * 0.7f), Offset(w * 0.28f, h * 0.48f), stroke.width)
                        drawLine(color, Offset(w * 0.5f, h * 0.7f), Offset(w * 0.72f, h * 0.48f), stroke.width)
                        drawLine(color, Offset(w * 0.2f, h * 0.86f), Offset(w * 0.8f, h * 0.86f), stroke.width)
                    }
                    WebsiteMenuIconType.SHARE -> {
                        // Curved share arrow + tray
                        val arrowPath = Path().apply {
                            moveTo(w * 0.22f, h * 0.72f)
                            quadraticTo(w * 0.28f, h * 0.34f, w * 0.78f, h * 0.34f)
                        }
                        drawPath(arrowPath, color = color, style = stroke)
                        drawLine(color, Offset(w * 0.78f, h * 0.34f), Offset(w * 0.58f, h * 0.18f), stroke.width)
                        drawLine(color, Offset(w * 0.78f, h * 0.34f), Offset(w * 0.58f, h * 0.50f), stroke.width)
                    }
                    else -> Unit
                }
            }
        }
    }
}
