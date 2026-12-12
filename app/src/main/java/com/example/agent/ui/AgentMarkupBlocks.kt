package com.example.agent.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import android.graphics.Color as AndroidColor
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.agent.model.AgentHtmlCardData
import com.example.agent.model.AgentImagesCardData
import com.example.agent.model.AgentSvgIllustrationData

private fun Color.css(): String = String.format("#%06X", 0xFFFFFF and toArgb())

/** CSS variables the model is told to use, so illustrations and cards follow the app's light/dark theme. */
internal fun themeCss(): String {
    val accent = AgentColors.Positive
    val accentFg = if (AgentColors.IsDark) Color(0xFF0B0B0F) else Color.White
    return """
        :root{--fg:${AgentColors.Text.css()};--muted:${AgentColors.Muted.css()};--card:${AgentColors.Surface2.css()};
        --border:${AgentColors.Surface3.css()};--accent:${accent.css()};--accent-fg:${accentFg.css()};
        color-scheme:${if (AgentColors.IsDark) "dark" else "light"}}
        *{box-sizing:border-box}
        html,body{margin:0;padding:0;background:transparent;color:var(--fg);
        font-family:Roboto,'Helvetica Neue',Arial,sans-serif;font-size:15px;line-height:1.4;-webkit-text-size-adjust:100%}
        svg{display:block;width:100%;height:auto;max-width:100%;color:var(--fg)}
        img{max-width:100%;height:auto;border-radius:12px}
        button{font-family:inherit}
    """.trimIndent()
}

private const val CARD_CSP =
    "default-src 'none'; style-src 'unsafe-inline'; img-src https: data:; font-src data:; base-uri 'none'; form-action 'none'"

internal fun buildSvgDocument(svg: String): String =
    "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; img-src data:\">" +
        "<style>${themeCss()}</style></head><body>$svg</body></html>"

internal fun buildCardDocument(card: AgentHtmlCardData): String =
    "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"$CARD_CSP\">" +
        "<style>${themeCss()}</style><style>${card.css.orEmpty()}</style></head><body style=\"padding:2px\">${card.html}</body></html>"

/** A locked-down WebView: no JavaScript, no file access, no navigation. Content is already sanitized server-side. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MarkupWebView(
    document: String,
    allowScroll: Boolean,
    blockImages: Boolean,
    modifier: Modifier = Modifier,
    onLinkTapped: ((String) -> Unit)? = null
) {
    val linkHandler = androidx.compose.runtime.rememberUpdatedState(onLinkTapped)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportZoom(false)
                settings.blockNetworkImage = blockImages
                isVerticalScrollBarEnabled = allowScroll
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                isLongClickable = false
                webViewClient = object : WebViewClient() {
                    // The page never navigates. A deliberate tap on an https link is handed to the app, which opens the browser.
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString()
                        if (request?.hasGesture() == true && url != null && isTrustedHttpsUrl(url)) linkHandler.value?.invoke(url)
                        return true
                    }
                }
            }
        },
        update = { webView ->
            if (webView.tag != document) {
                webView.tag = document
                webView.loadDataWithBaseURL(null, document, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

@Composable
private fun MarkupFrame(
    blockId: String,
    tag: String,
    title: String?,
    caption: String?,
    altText: String,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("${tag}_$blockId"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AgentColors.Surface1)
                .border(1.dp, AgentColors.Surface3, RoundedCornerShape(18.dp))
                .semantics { if (altText.isNotBlank()) contentDescription = altText }
        ) { content() }
        if (!caption.isNullOrBlank()) {
            Text(
                text = caption,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = AgentColors.Muted
            )
        }
        actions?.invoke()
    }
}

/** `svg_illustration`: sized from the picture's own aspect ratio, so it never clips or leaves gaps. */
@Composable
fun AgentSvgIllustrationBlock(blockId: String, title: String?, data: AgentSvgIllustrationData) {
    val document = remember(data.svg, AgentColors.IsDark) { buildSvgDocument(data.svg) }
    var expanded by remember(blockId) { mutableStateOf(false) }
    val context = LocalContext.current
    val fileName = remember(title, data.altText) { svgFileName(title ?: data.altText) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri: Uri? ->
        if (uri != null) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(buildStandaloneSvg(data.svg).toByteArray(Charsets.UTF_8)) } != null
            }.getOrDefault(false)
            Toast.makeText(context, if (saved) "SVG saved" else "Could not save the SVG", Toast.LENGTH_SHORT).show()
        }
    }
    MarkupFrame(
        blockId, "agent_block_svg", title, data.caption, data.altText,
        actions = {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(50)).background(AgentColors.Surface2)
                    .clickable { saveLauncher.launch(fileName) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .semantics { contentDescription = "Download SVG file" }
                    .testTag("agent_svg_download_$blockId")
            ) { Text("Download SVG", fontFamily = AgentInterFontFamily, fontSize = 13.sp, color = AgentColors.Text) }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val ratio = data.aspectRatio.coerceIn(0.5, 2.5).toFloat()
            val height = (maxWidth - 24.dp) / ratio + 24.dp
            MarkupWebView(
                document = document, allowScroll = false, blockImages = true,
                modifier = Modifier.fillMaxWidth().height(height).padding(12.dp)
            )
            Box(
                modifier = Modifier.matchParentSizeCompat(height)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = true }
            )
        }
    }
    if (expanded) {
        MarkupDialog(title = title, onClose = { expanded = false }) {
            MarkupWebView(document = document, allowScroll = true, blockImages = true, modifier = Modifier.fillMaxSize().padding(16.dp))
        }
    }
}

/** `html_card`: a static design card. Tap to open it larger. */
@Composable
fun AgentHtmlCardBlock(blockId: String, title: String?, data: AgentHtmlCardData) {
    val document = remember(data.html, data.css, AgentColors.IsDark) { buildCardDocument(data) }
    var expanded by remember(blockId) { mutableStateOf(false) }
    val context = LocalContext.current
    val openLink: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    // A card that contains links must receive the taps itself, so the "tap to enlarge" overlay is only added to link-free cards.
    val hasLinks = remember(data.html) { data.html.contains("href=", ignoreCase = true) }
    MarkupFrame(blockId, "agent_block_html_card", title, data.caption, data.altText) {
        val height = data.heightDp.coerceIn(120, 640).dp
        MarkupWebView(
            document = document, allowScroll = false, blockImages = false,
            modifier = Modifier.fillMaxWidth().height(height).padding(12.dp),
            onLinkTapped = openLink
        )
        if (!hasLinks) {
            Box(
                modifier = Modifier.fillMaxWidth().height(height)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = true }
            )
        }
    }
    if (expanded) {
        MarkupDialog(title = title, onClose = { expanded = false }) {
            MarkupWebView(document = document, allowScroll = true, blockImages = false, modifier = Modifier.fillMaxSize().padding(16.dp), onLinkTapped = openLink)
        }
    }
}

private fun hex(color: Color): String = String.format("#%06X", 0xFFFFFF and color.toArgb())

/** A readable file name for the downloaded picture, e.g. "Compound growth" -> "compound-growth.svg". */
internal fun svgFileName(label: String?): String {
    val slug = (label ?: "").lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48)
    return (if (slug.isBlank()) "dexcalc-illustration" else slug) + ".svg"
}

/**
 * A genuine, self-contained .svg file for download. The in-chat version uses the app's theme variables, which other
 * programs cannot resolve, so they are replaced with the exact colours currently on screen and a background is added.
 */
internal fun buildStandaloneSvg(svg: String): String {
    val palette = mapOf(
        "fg" to hex(AgentColors.Text), "muted" to hex(AgentColors.Muted), "card" to hex(AgentColors.Surface2),
        "border" to hex(AgentColors.Surface3), "accent" to hex(AgentColors.Positive),
        "accent-fg" to if (AgentColors.IsDark) "#0B0B0F" else "#FFFFFF"
    )
    var out = Regex("""var\(\s*--(fg|muted|card|border|accent-fg|accent)\s*(?:,[^)]*)?\)""").replace(svg.trim()) { palette[it.groupValues[1]] ?: "#888888" }
    val open = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE).find(out) ?: return out
    var tag = open.value
    if (!tag.contains("xmlns=")) tag = tag.replaceFirst("<svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"")
    if (!Regex("""\scolor=""").containsMatchIn(tag)) tag = tag.replaceFirst("<svg", "<svg color=\"${palette["fg"]}\"")
    val viewBox = Regex("""viewBox\s*=\s*"\s*[-\d.]+[ ,]+[-\d.]+[ ,]+([\d.]+)[ ,]+([\d.]+)\s*"""").find(tag)
    if (viewBox != null && !Regex("""\swidth=""").containsMatchIn(tag)) {
        tag = tag.replaceFirst("<svg", "<svg width=\"${viewBox.groupValues[1]}\" height=\"${viewBox.groupValues[2]}\"")
    }
    val background = "<rect width=\"100%\" height=\"100%\" fill=\"${hex(AgentColors.Surface1)}\"/>"
    out = out.replaceRange(open.range, tag + background)
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n$out\n"
}

private fun Modifier.matchParentSizeCompat(height: androidx.compose.ui.unit.Dp): Modifier = this.fillMaxWidth().height(height)

@Composable
private fun MarkupDialog(title: String?, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(AgentColors.Background)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title.orEmpty(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(AgentColors.Surface2)
                        .clickable(onClick = onClose).padding(horizontal = 16.dp, vertical = 8.dp)
                ) { Text("Close", fontSize = 14.sp, color = AgentColors.Text) }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

/**
 * Images from a web search, laid out the way chat apps do it: one picture reads as a hero,
 * several become a swipeable strip of cropped tiles. Tap any image to see it large.
 */
@Composable
fun AgentImageGalleryCard(blockId: String, gallery: AgentImagesCardData) {
    val images = gallery.images.filter { !it.url.isNullOrBlank() }.take(8)
    if (images.isEmpty()) return
    var viewing by remember(blockId) { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("agent_block_images_$blockId"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (images.size == 1) {
            val item = images.first()
            AsyncImage(
                model = item.url,
                contentDescription = item.caption ?: "Image",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .widthIn(max = 420.dp).fillMaxWidth().heightIn(max = 240.dp).height(220.dp)
                    .clip(RoundedCornerShape(18.dp)).background(AgentColors.Surface2)
                    .clickable { viewing = 0 }
                    .testTag("agent_image_hero_$blockId")
            )
            if (!item.caption.isNullOrBlank()) {
                Text(item.caption, fontFamily = AgentInterFontFamily, fontSize = 12.sp, color = AgentColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(images, key = { index, item -> "${item.id}_$index" }) { index, item ->
                    Column(modifier = Modifier.width(170.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AsyncImage(
                            model = item.url,
                            contentDescription = item.caption ?: "Image ${index + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(128.dp)
                                .clip(RoundedCornerShape(14.dp)).background(AgentColors.Surface2)
                                .clickable { viewing = index }
                                .testTag("agent_image_tile_${blockId}_$index")
                        )
                        if (!item.caption.isNullOrBlank()) {
                            Text(item.caption, fontFamily = AgentInterFontFamily, fontSize = 11.sp, lineHeight = 14.sp, color = AgentColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    viewing?.let { index ->
        val item = images[index.coerceIn(0, images.lastIndex)]
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xE6000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { viewing = null },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    AsyncImage(model = item.url, contentDescription = item.caption ?: "Image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp))
                    if (!item.caption.isNullOrBlank()) {
                        Text(item.caption, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
    }
}
