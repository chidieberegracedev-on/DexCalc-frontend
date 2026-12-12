diff --git a/app/src/main/java/com/example/agent/coordinator/AgentActivityFormatter.kt b/app/src/main/java/com/example/agent/coordinator/AgentActivityFormatter.kt
index 0dae5b4..d64acc4 100644
--- a/app/src/main/java/com/example/agent/coordinator/AgentActivityFormatter.kt
+++ b/app/src/main/java/com/example/agent/coordinator/AgentActivityFormatter.kt
@@ -65,10 +65,16 @@ object AgentActivityFormatter {
     /** Separates a step title from its explanation inside one persisted step string (keeps Room schema unchanged). */
     const val STEP_DETAIL_SEPARATOR = "\u001F"
 
+    /** Prefix on a step string whose underlying tool call did not complete (shown with a cross instead of a check). */
+    const val FAILED_STEP_MARKER = "\u001E"
+
+    fun isFailedStep(step: String): Boolean = step.startsWith(FAILED_STEP_MARKER)
+
     fun splitStep(step: String): Pair<String, String?> {
-        val index = step.indexOf(STEP_DETAIL_SEPARATOR)
-        if (index < 0) return step to null
-        return step.substring(0, index) to step.substring(index + 1).trim().takeIf { it.isNotBlank() }
+        val clean = step.removePrefix(FAILED_STEP_MARKER)
+        val index = clean.indexOf(STEP_DETAIL_SEPARATOR)
+        if (index < 0) return clean to null
+        return clean.substring(0, index) to clean.substring(index + 1).trim().takeIf { it.isNotBlank() }
     }
 
     /** The explanation of the newest step that has a visible label, for the live thinking row. */
@@ -211,9 +217,12 @@ object AgentActivityFormatter {
             if (isGenericThinkingOrPlaceholder(label)) continue
 
             val detail = cleanDetail(event.detail)
-            val dedupeKey = label.lowercase(Locale.US) + "|" + (detail?.lowercase(Locale.US) ?: "")
+            // A finished server tool that reported an error code is shown honestly as not completed.
+            val didNotComplete = type == AgentEventType.SERVER_TOOL_COMPLETED && !event.errorCode.isNullOrBlank()
+            val dedupeKey = (if (didNotComplete) "x|" else "") + label.lowercase(Locale.US) + "|" + (detail?.lowercase(Locale.US) ?: "")
             if (seenKeys.add(dedupeKey)) {
-                steps.add(if (detail != null) label + STEP_DETAIL_SEPARATOR + detail else label)
+                val text = if (detail != null) label + STEP_DETAIL_SEPARATOR + detail else label
+                steps.add(if (didNotComplete) FAILED_STEP_MARKER + text else text)
             }
         }
         return steps
diff --git a/app/src/main/java/com/example/agent/model/AgentModels.kt b/app/src/main/java/com/example/agent/model/AgentModels.kt
index 853fe0c..1e4ca40 100644
--- a/app/src/main/java/com/example/agent/model/AgentModels.kt
+++ b/app/src/main/java/com/example/agent/model/AgentModels.kt
@@ -796,6 +796,7 @@ data class AgentUiBlock(
     @Json(name = "citation") val citation: AgentCitationData? = null,
     @Json(name = "illustration") val illustration: AgentSvgIllustrationData? = null,
     @Json(name = "htmlCard") val htmlCard: AgentHtmlCardData? = null,
+    @Json(name = "mediaList") val mediaList: AgentMediaListData? = null,
     @Json(name = "sources") val sources: List<AgentCitationSource> = emptyList(),
     // Stage 1 & V2 Diagram / Canvas / Flow fields
     @Json(name = "diagram") val diagram: AgentDiagramData? = null,
@@ -1677,7 +1678,27 @@ data class AgentSvgIllustrationData(
     @Json(name = "aspectRatio") val aspectRatio: Double = 1.5
 )
 
-/** `html_card`: sanitized HTML + CSS shown as a static design card (no scripts, links do nothing). */
+/** `media_list`: points with a picture beside (or above) each one, so images sit inside the explanation. */
+@JsonClass(generateAdapter = true)
+data class AgentMediaListData(
+    @Json(name = "layout") val layout: String = "thumbnails", // "thumbnails" | "feature"
+    @Json(name = "items") val items: List<AgentMediaListItem> = emptyList()
+)
+
+@JsonClass(generateAdapter = true)
+data class AgentMediaListItem(
+    @Json(name = "id") val id: String = "",
+    @Json(name = "title") val title: String = "",
+    @Json(name = "text") val text: String = "",
+    @Json(name = "imageUrl") val imageUrl: String? = null,
+    @Json(name = "imageAlt") val imageAlt: String = "",
+    @Json(name = "sourceUrl") val sourceUrl: String? = null,
+    @Json(name = "sourceLabel") val sourceLabel: String? = null,
+    @Json(name = "badge") val badge: String? = null,
+    @Json(name = "size") val size: String = "small" // "small" | "medium" | "large"
+)
+
+/** `html_card`: sanitized HTML + CSS shown as a compact in-chat panel (no scripts; https links open in the browser on tap). */
 @JsonClass(generateAdapter = true)
 data class AgentHtmlCardData(
     @Json(name = "html") val html: String = "",
diff --git a/app/src/main/java/com/example/agent/ui/AgentMarkupBlocks.kt b/app/src/main/java/com/example/agent/ui/AgentMarkupBlocks.kt
index c8adfab..f7fbd37 100644
--- a/app/src/main/java/com/example/agent/ui/AgentMarkupBlocks.kt
+++ b/app/src/main/java/com/example/agent/ui/AgentMarkupBlocks.kt
@@ -1,6 +1,12 @@
 package com.example.agent.ui
 
 import android.annotation.SuppressLint
+import android.content.Intent
+import android.net.Uri
+import android.widget.Toast
+import androidx.activity.compose.rememberLauncherForActivityResult
+import androidx.activity.result.contract.ActivityResultContracts
+import androidx.compose.ui.platform.LocalContext
 import android.graphics.Color as AndroidColor
 import android.view.View
 import android.webkit.WebResourceRequest
@@ -89,7 +95,14 @@ internal fun buildCardDocument(card: AgentHtmlCardData): String =
 /** A locked-down WebView: no JavaScript, no file access, no navigation. Content is already sanitized server-side. */
 @SuppressLint("SetJavaScriptEnabled")
 @Composable
-private fun MarkupWebView(document: String, allowScroll: Boolean, blockImages: Boolean, modifier: Modifier = Modifier) {
+private fun MarkupWebView(
+    document: String,
+    allowScroll: Boolean,
+    blockImages: Boolean,
+    modifier: Modifier = Modifier,
+    onLinkTapped: ((String) -> Unit)? = null
+) {
+    val linkHandler = androidx.compose.runtime.rememberUpdatedState(onLinkTapped)
     AndroidView(
         modifier = modifier,
         factory = { context ->
@@ -107,7 +120,12 @@ private fun MarkupWebView(document: String, allowScroll: Boolean, blockImages: B
                 overScrollMode = View.OVER_SCROLL_NEVER
                 isLongClickable = false
                 webViewClient = object : WebViewClient() {
-                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
+                    // The page never navigates. A deliberate tap on an https link is handed to the app, which opens the browser.
+                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
+                        val url = request?.url?.toString()
+                        if (request?.hasGesture() == true && url != null && isTrustedHttpsUrl(url)) linkHandler.value?.invoke(url)
+                        return true
+                    }
                 }
             }
         },
@@ -128,6 +146,7 @@ private fun MarkupFrame(
     title: String?,
     caption: String?,
     altText: String,
+    actions: (@Composable () -> Unit)? = null,
     content: @Composable () -> Unit
 ) {
     Column(
@@ -160,6 +179,7 @@ private fun MarkupFrame(
                 color = AgentColors.Muted
             )
         }
+        actions?.invoke()
     }
 }
 
@@ -168,7 +188,28 @@ private fun MarkupFrame(
 fun AgentSvgIllustrationBlock(blockId: String, title: String?, data: AgentSvgIllustrationData) {
     val document = remember(data.svg, AgentColors.IsDark) { buildSvgDocument(data.svg) }
     var expanded by remember(blockId) { mutableStateOf(false) }
-    MarkupFrame(blockId, "agent_block_svg", title, data.caption, data.altText) {
+    val context = LocalContext.current
+    val fileName = remember(title, data.altText) { svgFileName(title ?: data.altText) }
+    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri: Uri? ->
+        if (uri != null) {
+            val saved = runCatching {
+                context.contentResolver.openOutputStream(uri)?.use { it.write(buildStandaloneSvg(data.svg).toByteArray(Charsets.UTF_8)) } != null
+            }.getOrDefault(false)
+            Toast.makeText(context, if (saved) "SVG saved" else "Could not save the SVG", Toast.LENGTH_SHORT).show()
+        }
+    }
+    MarkupFrame(
+        blockId, "agent_block_svg", title, data.caption, data.altText,
+        actions = {
+            Box(
+                modifier = Modifier.clip(RoundedCornerShape(50)).background(AgentColors.Surface2)
+                    .clickable { saveLauncher.launch(fileName) }
+                    .padding(horizontal = 14.dp, vertical = 8.dp)
+                    .semantics { contentDescription = "Download SVG file" }
+                    .testTag("agent_svg_download_$blockId")
+            ) { Text("Download SVG", fontFamily = AgentInterFontFamily, fontSize = 13.sp, color = AgentColors.Text) }
+        }
+    ) {
         BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
             val ratio = data.aspectRatio.coerceIn(0.5, 2.5).toFloat()
             val height = (maxWidth - 24.dp) / ratio + 24.dp
@@ -194,24 +235,65 @@ fun AgentSvgIllustrationBlock(blockId: String, title: String?, data: AgentSvgIll
 fun AgentHtmlCardBlock(blockId: String, title: String?, data: AgentHtmlCardData) {
     val document = remember(data.html, data.css, AgentColors.IsDark) { buildCardDocument(data) }
     var expanded by remember(blockId) { mutableStateOf(false) }
+    val context = LocalContext.current
+    val openLink: (String) -> Unit = { url ->
+        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
+    }
+    // A card that contains links must receive the taps itself, so the "tap to enlarge" overlay is only added to link-free cards.
+    val hasLinks = remember(data.html) { data.html.contains("href=", ignoreCase = true) }
     MarkupFrame(blockId, "agent_block_html_card", title, data.caption, data.altText) {
         val height = data.heightDp.coerceIn(120, 640).dp
         MarkupWebView(
             document = document, allowScroll = false, blockImages = false,
-            modifier = Modifier.fillMaxWidth().height(height).padding(12.dp)
-        )
-        Box(
-            modifier = Modifier.fillMaxWidth().height(height)
-                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = true }
+            modifier = Modifier.fillMaxWidth().height(height).padding(12.dp),
+            onLinkTapped = openLink
         )
+        if (!hasLinks) {
+            Box(
+                modifier = Modifier.fillMaxWidth().height(height)
+                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = true }
+            )
+        }
     }
     if (expanded) {
         MarkupDialog(title = title, onClose = { expanded = false }) {
-            MarkupWebView(document = document, allowScroll = true, blockImages = false, modifier = Modifier.fillMaxSize().padding(16.dp))
+            MarkupWebView(document = document, allowScroll = true, blockImages = false, modifier = Modifier.fillMaxSize().padding(16.dp), onLinkTapped = openLink)
         }
     }
 }
 
+private fun hex(color: Color): String = String.format("#%06X", 0xFFFFFF and color.toArgb())
+
+/** A readable file name for the downloaded picture, e.g. "Compound growth" -> "compound-growth.svg". */
+internal fun svgFileName(label: String?): String {
+    val slug = (label ?: "").lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48)
+    return (if (slug.isBlank()) "dexcalc-illustration" else slug) + ".svg"
+}
+
+/**
+ * A genuine, self-contained .svg file for download. The in-chat version uses the app's theme variables, which other
+ * programs cannot resolve, so they are replaced with the exact colours currently on screen and a background is added.
+ */
+internal fun buildStandaloneSvg(svg: String): String {
+    val palette = mapOf(
+        "fg" to hex(AgentColors.Text), "muted" to hex(AgentColors.Muted), "card" to hex(AgentColors.Surface2),
+        "border" to hex(AgentColors.Surface3), "accent" to hex(AgentColors.Positive),
+        "accent-fg" to if (AgentColors.IsDark) "#0B0B0F" else "#FFFFFF"
+    )
+    var out = Regex("""var\(\s*--(fg|muted|card|border|accent-fg|accent)\s*(?:,[^)]*)?\)""").replace(svg.trim()) { palette[it.groupValues[1]] ?: "#888888" }
+    val open = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE).find(out) ?: return out
+    var tag = open.value
+    if (!tag.contains("xmlns=")) tag = tag.replaceFirst("<svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"")
+    if (!Regex("""\scolor=""").containsMatchIn(tag)) tag = tag.replaceFirst("<svg", "<svg color=\"${palette["fg"]}\"")
+    val viewBox = Regex("""viewBox\s*=\s*"\s*[-\d.]+[ ,]+[-\d.]+[ ,]+([\d.]+)[ ,]+([\d.]+)\s*"""").find(tag)
+    if (viewBox != null && !Regex("""\swidth=""").containsMatchIn(tag)) {
+        tag = tag.replaceFirst("<svg", "<svg width=\"${viewBox.groupValues[1]}\" height=\"${viewBox.groupValues[2]}\"")
+    }
+    val background = "<rect width=\"100%\" height=\"100%\" fill=\"${hex(AgentColors.Surface1)}\"/>"
+    out = out.replaceRange(open.range, tag + background)
+    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n$out\n"
+}
+
 private fun Modifier.matchParentSizeCompat(height: androidx.compose.ui.unit.Dp): Modifier = this.fillMaxWidth().height(height)
 
 @Composable
diff --git a/app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt b/app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt
index 0f25cca..d29f6cd 100644
--- a/app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt
+++ b/app/src/main/java/com/example/agent/ui/AgentProgressTimeline.kt
@@ -333,7 +333,8 @@ private fun ThinkingStepList(
     ) {
         steps.forEachIndexed { index, step ->
             val (title, detail) = AgentActivityFormatter.splitStep(step)
-            val isLiveStep = inProgressLast && index == steps.lastIndex
+            val isFailedStep = AgentActivityFormatter.isFailedStep(step)
+            val isLiveStep = inProgressLast && index == steps.lastIndex && !isFailedStep
             val isLast = index == steps.lastIndex
             Row(
                 modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
@@ -363,6 +364,13 @@ private fun ThinkingStepList(
                                 .clip(CircleShape)
                                 .background(AgentColors.Text)
                         )
+                    } else if (isFailedStep) {
+                        AgentStrokeGlyph(
+                            type = AgentGlyphType.CLOSE,
+                            modifier = Modifier.padding(top = 4.dp).size(12.dp),
+                            color = AgentColors.Error,
+                            strokeWidthDp = 2.2.dp
+                        )
                     } else {
                         AgentStrokeGlyph(
                             type = AgentGlyphType.CHECK,
diff --git a/app/src/main/java/com/example/agent/ui/AgentReplyActionsAndTypewriterUi.kt b/app/src/main/java/com/example/agent/ui/AgentReplyActionsAndTypewriterUi.kt
index bfb0bbe..644e2f3 100644
--- a/app/src/main/java/com/example/agent/ui/AgentReplyActionsAndTypewriterUi.kt
+++ b/app/src/main/java/com/example/agent/ui/AgentReplyActionsAndTypewriterUi.kt
@@ -519,6 +519,8 @@ fun AgentAssistantActionRow(
     val replyText = remember(message.id, message.content, message.structuredResponse) {
         extractPlainReplyText(message)
     }
+    val sources = remember(message.id, message.structuredResponse) { collectReplySources(message) }
+    var showSources by remember(message.id) { mutableStateOf(false) }
     val rating = message.effectiveFeedbackRating
     val isGoodSelected = rating == "up"
     val isBadSelected = rating == "down"
@@ -622,6 +624,15 @@ fun AgentAssistantActionRow(
                 )
             }
         }
+
+        // 7. Sources used for this reply (only when real research produced verified sources)
+        if (sources.isNotEmpty()) {
+            AgentSourcesChip(messageId = message.id, sources = sources, onClick = { showSources = true })
+        }
+    }
+
+    if (showSources) {
+        AgentSourcesSheet(sources = sources, onDismiss = { showSources = false })
     }
 }
 
diff --git a/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt b/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt
index aae5790..7de1385 100644
--- a/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt
+++ b/app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt
@@ -644,6 +644,7 @@ internal fun shouldRenderVisibleSummaryText(response: AgentStructuredResponse):
             )
             is ResolvedAgentUiBlock.SvgIllustration -> listOfNotNull(resolved.block.title, resolved.data.altText)
             is ResolvedAgentUiBlock.HtmlCard -> listOfNotNull(resolved.block.title, resolved.data.altText)
+            is ResolvedAgentUiBlock.MediaList -> listOfNotNull(resolved.block.title)
             is ResolvedAgentUiBlock.Website -> listOfNotNull(
                 resolved.data.title,
                 resolved.data.description
@@ -1147,6 +1148,10 @@ fun AgentUiBlockView(
             AgentHtmlCardBlock(blockId = block.id, title = block.effectiveTitle, data = resolved.data)
         }
 
+        is ResolvedAgentUiBlock.MediaList -> {
+            AgentMediaListBlock(blockId = block.id, title = block.effectiveTitle, data = resolved.data)
+        }
+
         // V2: 2. website -> AgentWebsiteArtifactCard
         is ResolvedAgentUiBlock.Website -> {
             AgentWebsiteArtifactCard(
diff --git a/app/src/main/java/com/example/agent/ui/AgentSourcesAndMediaUi.kt b/app/src/main/java/com/example/agent/ui/AgentSourcesAndMediaUi.kt
new file mode 100644
index 0000000..bfcac50
--- /dev/null
+++ b/app/src/main/java/com/example/agent/ui/AgentSourcesAndMediaUi.kt
@@ -0,0 +1,331 @@
+package com.example.agent.ui
+
+import android.content.Intent
+import android.net.Uri
+import androidx.compose.foundation.background
+import androidx.compose.foundation.border
+import androidx.compose.foundation.clickable
+import androidx.compose.foundation.interaction.MutableInteractionSource
+import androidx.compose.foundation.layout.Arrangement
+import androidx.compose.foundation.layout.Box
+import androidx.compose.foundation.layout.Column
+import androidx.compose.foundation.layout.Row
+import androidx.compose.foundation.layout.Spacer
+import androidx.compose.foundation.layout.defaultMinSize
+import androidx.compose.foundation.layout.fillMaxSize
+import androidx.compose.foundation.layout.fillMaxWidth
+import androidx.compose.foundation.layout.height
+import androidx.compose.foundation.layout.heightIn
+import androidx.compose.foundation.layout.navigationBarsPadding
+import androidx.compose.foundation.layout.offset
+import androidx.compose.foundation.layout.padding
+import androidx.compose.foundation.layout.size
+import androidx.compose.foundation.layout.width
+import androidx.compose.foundation.layout.widthIn
+import androidx.compose.foundation.lazy.LazyColumn
+import androidx.compose.foundation.lazy.itemsIndexed
+import androidx.compose.foundation.shape.CircleShape
+import androidx.compose.foundation.shape.RoundedCornerShape
+import androidx.compose.material3.ExperimentalMaterial3Api
+import androidx.compose.material3.ModalBottomSheet
+import androidx.compose.material3.Text
+import androidx.compose.material3.rememberModalBottomSheetState
+import androidx.compose.runtime.Composable
+import androidx.compose.runtime.getValue
+import androidx.compose.runtime.mutableStateOf
+import androidx.compose.runtime.remember
+import androidx.compose.runtime.setValue
+import androidx.compose.ui.Alignment
+import androidx.compose.ui.Modifier
+import androidx.compose.ui.draw.clip
+import androidx.compose.ui.draw.zIndex
+import androidx.compose.ui.layout.ContentScale
+import androidx.compose.ui.platform.LocalContext
+import androidx.compose.ui.platform.testTag
+import androidx.compose.ui.semantics.contentDescription
+import androidx.compose.ui.semantics.semantics
+import androidx.compose.ui.text.font.FontWeight
+import androidx.compose.ui.text.style.TextOverflow
+import androidx.compose.ui.unit.dp
+import androidx.compose.ui.unit.sp
+import androidx.compose.ui.window.Dialog
+import androidx.compose.ui.window.DialogProperties
+import coil.compose.AsyncImage
+import com.example.agent.model.AgentCitationSource
+import com.example.agent.model.AgentMediaListData
+import com.example.agent.model.AgentMediaListItem
+import com.example.agent.model.AgentMessage
+
+// ---------------------------------------------------------------------------------------------
+// Sources: compact chip under a reply (overlapping icons + "N sources") that opens a bottom sheet.
+// Only sources that the backend verified came from real research reach this list.
+// ---------------------------------------------------------------------------------------------
+
+/** A source ready to display: https URL guaranteed, domain always present. */
+internal data class DisplaySource(val title: String, val url: String, val domain: String, val faviconUrl: String?)
+
+private fun normalizedKey(url: String): String =
+    url.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore("#").trimEnd('/')
+
+private fun domainOf(url: String): String =
+    runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
+
+/** Distinct, openable sources of one reply, in the order the answer cited them. Never invents anything. */
+internal fun collectReplySources(message: AgentMessage): List<DisplaySource> {
+    val blocks = message.structuredResponse?.blocks.orEmpty()
+    val seen = LinkedHashMap<String, DisplaySource>()
+    for (block in blocks) {
+        val sources: List<AgentCitationSource> = block.effectiveCitation?.sources.orEmpty()
+        for (source in sources) {
+            val url = source.url?.trim().orEmpty()
+            if (!isTrustedHttpsUrl(url)) continue
+            val key = normalizedKey(url)
+            if (seen.containsKey(key)) continue
+            val domain = source.domain?.trim()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: domainOf(url)
+            if (domain.isBlank()) continue
+            seen[key] = DisplaySource(
+                title = source.title.trim().ifBlank { domain },
+                url = url,
+                domain = domain,
+                faviconUrl = source.faviconUrl?.takeIf { isTrustedHttpsUrl(it) }
+            )
+        }
+    }
+    return seen.values.toList()
+}
+
+@Composable
+private fun SourceIcon(source: DisplaySource, size: androidx.compose.ui.unit.Dp, ring: Boolean, modifier: Modifier = Modifier) {
+    val base = modifier
+        .size(size)
+        .clip(CircleShape)
+        .background(AgentColors.Surface2)
+        .then(if (ring) Modifier.border(2.dp, AgentColors.Background, CircleShape) else Modifier)
+    Box(modifier = base, contentAlignment = Alignment.Center) {
+        // Letter fallback sits underneath, so a missing or slow favicon never leaves an empty circle.
+        Text(
+            text = source.domain.firstOrNull()?.uppercaseChar()?.toString().orEmpty(),
+            fontSize = (size.value * 0.46f).sp,
+            fontWeight = FontWeight.SemiBold,
+            color = AgentColors.Muted
+        )
+        if (source.faviconUrl != null) {
+            AsyncImage(
+                model = source.faviconUrl,
+                contentDescription = null,
+                contentScale = ContentScale.Crop,
+                modifier = Modifier.size(size).clip(CircleShape)
+            )
+        }
+    }
+}
+
+/** "[icon][icon] 7 sources" — at most three overlapping icons, one per distinct website. */
+@Composable
+internal fun AgentSourcesChip(messageId: String, sources: List<DisplaySource>, onClick: () -> Unit) {
+    if (sources.isEmpty()) return
+    val icons = sources.distinctBy { it.domain }.take(3)
+    val label = if (sources.size == 1) "1 source" else "${sources.size} sources"
+    Row(
+        modifier = Modifier
+            .defaultMinSize(minHeight = 40.dp)
+            .clip(RoundedCornerShape(20.dp))
+            .clickable(onClick = onClick)
+            .padding(horizontal = 6.dp)
+            .semantics { contentDescription = "Show $label" }
+            .testTag("agent_sources_chip_$messageId"),
+        verticalAlignment = Alignment.CenterVertically,
+        horizontalArrangement = Arrangement.spacedBy(8.dp)
+    ) {
+        Box {
+            icons.forEachIndexed { index, source ->
+                SourceIcon(
+                    source = source, size = 24.dp, ring = index > 0 || icons.size > 1,
+                    modifier = Modifier.offset(x = (index * 15).dp).zIndex((icons.size - index).toFloat())
+                )
+            }
+            // Reserve the horizontal space the offset icons occupy.
+            Spacer(modifier = Modifier.width((24 + (icons.size - 1) * 15).dp).height(24.dp))
+        }
+        Text(text = label, fontFamily = AgentInterFontFamily, fontSize = 14.sp, color = AgentColors.Muted)
+    }
+}
+
+@OptIn(ExperimentalMaterial3Api::class)
+@Composable
+internal fun AgentSourcesSheet(sources: List<DisplaySource>, onDismiss: () -> Unit) {
+    val context = LocalContext.current
+    val state = rememberModalBottomSheetState(skipPartiallyExpanded = sources.size > 5)
+    ModalBottomSheet(
+        onDismissRequest = onDismiss,
+        sheetState = state,
+        containerColor = AgentColors.Surface1,
+        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
+    ) {
+        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().testTag("agent_sources_sheet")) {
+            Row(
+                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
+                verticalAlignment = Alignment.CenterVertically
+            ) {
+                Box(
+                    modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDismiss)
+                        .semantics { contentDescription = "Close sources" },
+                    contentAlignment = Alignment.Center
+                ) { Text("✕", fontSize = 18.sp, color = AgentColors.Text) }
+                Text(
+                    text = "Sources", fontFamily = AgentInterFontFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
+                    color = AgentColors.Text, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
+                )
+                Spacer(modifier = Modifier.width(40.dp))
+            }
+            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
+                itemsIndexed(sources, key = { index, source -> "${index}_${source.url}" }) { index, source ->
+                    Column(
+                        modifier = Modifier
+                            .fillMaxWidth()
+                            .clickable {
+                                runCatching {
+                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
+                                }
+                            }
+                            .padding(horizontal = 20.dp, vertical = 14.dp)
+                            .testTag("agent_source_row_$index"),
+                        verticalArrangement = Arrangement.spacedBy(8.dp)
+                    ) {
+                        Text(
+                            text = source.title, fontFamily = AgentInterFontFamily, fontSize = 16.sp, lineHeight = 21.sp,
+                            fontWeight = FontWeight.Medium, color = AgentColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis
+                        )
+                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
+                            SourceIcon(source = source, size = 22.dp, ring = false)
+                            Text(
+                                text = source.domain, fontFamily = AgentInterFontFamily, fontSize = 14.sp,
+                                color = AgentColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
+                            )
+                        }
+                    }
+                    if (index < sources.lastIndex) {
+                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(AgentColors.Surface3))
+                    }
+                }
+            }
+        }
+    }
+}
+
+// ---------------------------------------------------------------------------------------------
+// media_list: pictures inside the explanation, beside or above the point they belong to.
+// ---------------------------------------------------------------------------------------------
+
+@Composable
+fun AgentMediaListBlock(blockId: String, title: String?, data: AgentMediaListData) {
+    val items = data.items.filter { it.title.isNotBlank() || it.text.isNotBlank() }
+    if (items.isEmpty()) return
+    var viewing by remember(blockId) { mutableStateOf<AgentMediaListItem?>(null) }
+    val context = LocalContext.current
+    val feature = data.layout.equals("feature", ignoreCase = true)
+
+    Column(modifier = Modifier.fillMaxWidth().testTag("agent_block_media_list_$blockId")) {
+        if (!title.isNullOrBlank()) {
+            Text(
+                text = title, fontFamily = AgentInterFontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
+                color = AgentColors.Text, modifier = Modifier.padding(bottom = 8.dp)
+            )
+        }
+        items.forEachIndexed { index, item ->
+            val hasImage = isTrustedHttpsUrl(item.imageUrl)
+            val openSource: (() -> Unit)? = item.sourceUrl?.takeIf { isTrustedHttpsUrl(it) }?.let { url ->
+                { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
+            }
+            if (index > 0) {
+                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp).height(1.dp).background(AgentColors.Surface3))
+            }
+            if (feature || (item.size.equals("large", ignoreCase = true) && hasImage)) {
+                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
+                    if (hasImage) {
+                        AsyncImage(
+                            model = item.imageUrl,
+                            contentDescription = item.imageAlt.ifBlank { item.title },
+                            contentScale = ContentScale.Crop,
+                            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).height(if (item.size == "medium") 160.dp else 210.dp)
+                                .clip(RoundedCornerShape(18.dp)).background(AgentColors.Surface2)
+                                .clickable { viewing = item }
+                                .testTag("agent_media_image_${blockId}_$index")
+                        )
+                    }
+                    MediaItemText(item, openSource)
+                }
+            } else {
+                // Small contextual thumbnail beside the text (the ChatGPT-style list).
+                val imageSize = when (item.size.lowercase()) { "large" -> 120.dp; "medium" -> 104.dp; else -> 92.dp }
+                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
+                    if (hasImage) {
+                        AsyncImage(
+                            model = item.imageUrl,
+                            contentDescription = item.imageAlt.ifBlank { item.title },
+                            contentScale = ContentScale.Crop,
+                            modifier = Modifier.size(imageSize).clip(RoundedCornerShape(16.dp)).background(AgentColors.Surface2)
+                                .clickable { viewing = item }
+                                .testTag("agent_media_image_${blockId}_$index")
+                        )
+                    }
+                    Column(modifier = Modifier.weight(1f)) { MediaItemText(item, openSource) }
+                }
+            }
+        }
+    }
+
+    viewing?.let { item ->
+        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
+            Box(
+                modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xE6000000))
+                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { viewing = null },
+                contentAlignment = Alignment.Center
+            ) {
+                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
+                    AsyncImage(
+                        model = item.imageUrl, contentDescription = item.imageAlt.ifBlank { item.title },
+                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)
+                    )
+                    val caption = listOfNotNull(item.title.takeIf { it.isNotBlank() }, item.sourceLabel?.takeIf { it.isNotBlank() }?.let { "Source: $it" })
+                        .joinToString(" · ")
+                    if (caption.isNotBlank()) {
+                        Text(caption, color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
+                    }
+                }
+            }
+        }
+    }
+}
+
+@Composable
+private fun MediaItemText(item: AgentMediaListItem, openSource: (() -> Unit)?) {
+    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
+        if (item.title.isNotBlank()) {
+            Text(
+                text = item.title, fontFamily = AgentInterFontFamily, fontSize = 16.sp, lineHeight = 22.sp,
+                fontWeight = FontWeight.SemiBold, color = AgentColors.Text
+            )
+        }
+        if (item.text.isNotBlank()) {
+            Text(
+                text = parseRichMarkdown(item.text), fontFamily = AgentInterFontFamily, fontSize = 15.sp, lineHeight = 22.sp,
+                color = AgentColors.Text
+            )
+        }
+        if (!item.badge.isNullOrBlank()) {
+            Text(
+                text = item.badge, fontFamily = AgentInterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium,
+                color = AgentColors.Positive,
+                modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(10.dp))
+                    .background(AgentColors.Positive.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)
+            )
+        }
+        if (!item.sourceLabel.isNullOrBlank() && openSource != null) {
+            Text(
+                text = item.sourceLabel, fontFamily = AgentInterFontFamily, fontSize = 12.sp, color = AgentColors.Muted,
+                modifier = Modifier.clickable(onClick = openSource).padding(top = 2.dp)
+            )
+        }
+    }
+}
diff --git a/app/src/main/java/com/example/agent/ui/AgentStage1And2Renderers.kt b/app/src/main/java/com/example/agent/ui/AgentStage1And2Renderers.kt
index b845524..a61ab88 100644
--- a/app/src/main/java/com/example/agent/ui/AgentStage1And2Renderers.kt
+++ b/app/src/main/java/com/example/agent/ui/AgentStage1And2Renderers.kt
@@ -97,6 +97,7 @@ sealed class ResolvedAgentUiBlock(val block: AgentUiBlock) {
     class Diagram(block: AgentUiBlock, val data: AgentDiagramData) : ResolvedAgentUiBlock(block)
     class SvgIllustration(block: AgentUiBlock, val data: AgentSvgIllustrationData) : ResolvedAgentUiBlock(block)
     class HtmlCard(block: AgentUiBlock, val data: AgentHtmlCardData) : ResolvedAgentUiBlock(block)
+    class MediaList(block: AgentUiBlock, val data: AgentMediaListData) : ResolvedAgentUiBlock(block)
 
     // Stage 2 Interactive & Rich Native Cards
     class Options(block: AgentUiBlock, val data: AgentOptionsCardData) : ResolvedAgentUiBlock(block)
@@ -162,6 +163,11 @@ object AgentBlockRendererRegistry {
                 if (data != null && data.svg.isNotBlank()) ResolvedAgentUiBlock.SvgIllustration(block, data)
                 else fallbackOrIgnore(block)
             }
+            "media_list", "image_list" -> {
+                val data = block.mediaList
+                if (data != null && data.items.any { it.title.isNotBlank() || it.text.isNotBlank() }) ResolvedAgentUiBlock.MediaList(block, data)
+                else fallbackOrIgnore(block)
+            }
             "html_card", "ui_card" -> {
                 val data = block.htmlCard
                 if (data != null && data.html.isNotBlank()) ResolvedAgentUiBlock.HtmlCard(block, data)
@@ -396,6 +402,9 @@ fun AgentCodeBlock(
 // Stage 1: Citation / Source Line Renderer
 // ============================================================================
 
+/** Sources live in the footer chip + bottom sheet; the inline strip stays available behind this switch. */
+private const val SHOW_INLINE_SOURCE_STRIP = false
+
 /**
  * 6. `citation` / `cite` -> [AgentCitationBlock]
  * Preserves source title/label and opens only validated `https://` URLs.
@@ -405,6 +414,7 @@ fun AgentCitationBlock(
     blockId: String,
     citation: AgentCitationData
 ) {
+    if (!SHOW_INLINE_SOURCE_STRIP && citation.text.isBlank()) return
     val context = LocalContext.current
     var urlNotice by remember(blockId) { mutableStateOf<String?>(null) }
     var activeSourcePreview by remember(blockId) { mutableStateOf<AgentSourceLinkPreview?>(null) }
@@ -425,7 +435,8 @@ fun AgentCitationBlock(
             )
         }
 
-        if (citation.sources.isNotEmpty()) {
+        // Sources are shown once, in the compact "N sources" chip beneath the reply (AgentSourcesChip).
+        if (SHOW_INLINE_SOURCE_STRIP && citation.sources.isNotEmpty()) {
             Row(
                 modifier = Modifier
                     .fillMaxWidth()
diff --git a/app/src/test/java/com/example/agent/AgentResearchUiTest.kt b/app/src/test/java/com/example/agent/AgentResearchUiTest.kt
new file mode 100644
index 0000000..d6c5958
--- /dev/null
+++ b/app/src/test/java/com/example/agent/AgentResearchUiTest.kt
@@ -0,0 +1,110 @@
+package com.example.agent
+
+import com.example.agent.coordinator.AgentActivityFormatter
+import com.example.agent.model.AgentCitationData
+import com.example.agent.model.AgentCitationSource
+import com.example.agent.model.AgentEvent
+import com.example.agent.model.AgentMediaListData
+import com.example.agent.model.AgentMediaListItem
+import com.example.agent.model.AgentMessage
+import com.example.agent.model.AgentStructuredResponse
+import com.example.agent.model.AgentUiBlock
+import com.example.agent.ui.AgentBlockRendererRegistry
+import com.example.agent.ui.ResolvedAgentUiBlock
+import com.example.agent.ui.buildStandaloneSvg
+import com.example.agent.ui.collectReplySources
+import com.example.agent.ui.svgFileName
+import org.junit.Assert.assertEquals
+import org.junit.Assert.assertFalse
+import org.junit.Assert.assertTrue
+import org.junit.Test
+import org.junit.runner.RunWith
+import org.robolectric.RobolectricTestRunner
+import org.robolectric.annotation.Config
+
+@RunWith(RobolectricTestRunner::class)
+@Config(sdk = [35])
+class AgentResearchUiTest {
+
+    private fun reply(vararg blocks: AgentUiBlock) =
+        AgentMessage(id = "m1", structuredResponse = AgentStructuredResponse(blocks = blocks.toList()))
+
+    private fun cite(vararg sources: AgentCitationSource) =
+        AgentUiBlock(id = "c${sources.size}", type = "citation", citation = AgentCitationData(text = "", sources = sources.toList()))
+
+    @Test
+    fun sourcesAreDeduplicatedHttpsOnlyAndNeverInvented() {
+        val message = reply(
+            cite(
+                AgentCitationSource(id = "1", title = "Docs", url = "https://docs.example.com/a", domain = "docs.example.com"),
+                AgentCitationSource(id = "2", title = "Docs again", url = "https://www.docs.example.com/a/#top"),
+                AgentCitationSource(id = "3", title = "Insecure", url = "http://insecure.example.com/x", domain = "insecure.example.com"),
+                AgentCitationSource(id = "4", title = "No link", url = null, domain = "nolink.example.com"),
+                AgentCitationSource(id = "5", title = "", url = "https://news.example.org/story", domain = "www.news.example.org")
+            ),
+            cite(AgentCitationSource(id = "6", title = "Second block", url = "https://youtube.com/watch?v=abc", domain = "youtube.com"))
+        )
+        val sources = collectReplySources(message)
+        assertEquals(listOf("Docs", "news.example.org", "Second block"), sources.map { it.title })
+        assertEquals(listOf("docs.example.com", "news.example.org", "youtube.com"), sources.map { it.domain })
+    }
+
+    @Test
+    fun aReplyWithoutResearchShowsNoSources() {
+        assertTrue(collectReplySources(reply(AgentUiBlock(id = "p", type = "paragraph"))).isEmpty())
+        assertTrue(collectReplySources(AgentMessage(id = "x", content = "hi")).isEmpty())
+    }
+
+    @Test
+    fun mediaListResolvesAndEmptyListsAreDropped() {
+        val ok = AgentUiBlock(
+            id = "ml", type = "media_list",
+            mediaList = AgentMediaListData(
+                layout = "thumbnails",
+                items = listOf(AgentMediaListItem(id = "1", title = "Lungs", text = "Damage builds up.", imageUrl = "https://img.example.com/l.jpg"))
+            )
+        )
+        assertTrue(AgentBlockRendererRegistry.resolve(ok) is ResolvedAgentUiBlock.MediaList)
+        val empty = ok.copy(mediaList = AgentMediaListData(items = emptyList()))
+        assertFalse(AgentBlockRendererRegistry.resolve(empty) is ResolvedAgentUiBlock.MediaList)
+    }
+
+    @Test
+    fun downloadedSvgIsStandaloneWithResolvedColoursAndSize() {
+        val svg = """<svg viewBox="0 0 200 100"><rect fill="var(--card)" stroke="var(--border)"/><circle fill="var(--accent, #0f0)"/><text fill="currentColor">Hi</text></svg>"""
+        val out = buildStandaloneSvg(svg)
+        assertTrue(out.startsWith("<?xml"))
+        assertTrue(out.contains("xmlns=\"http://www.w3.org/2000/svg\""))
+        assertTrue(out.contains("width=\"200\"") && out.contains("height=\"100\""))
+        assertFalse("theme variables must not leak into the file", out.contains("var(--"))
+        assertTrue(out.contains("<text fill=\"currentColor\">Hi</text>"))
+        assertTrue(out.trimEnd().endsWith("</svg>"))
+    }
+
+    @Test
+    fun svgFileNamesAreReadable() {
+        assertEquals("compound-growth-over-10-years.svg", svgFileName("Compound growth over 10 years!"))
+        assertEquals("dexcalc-illustration.svg", svgFileName(null))
+        assertEquals("dexcalc-illustration.svg", svgFileName("???"))
+    }
+
+    @Test
+    fun failedToolStepsAreMarkedAndKeepTheirDetail() {
+        val started = AgentEvent(id = "e1", type = "server_tool_started", toolRequestId = "t1", title = "Reading a web page")
+        val failed = AgentEvent(
+            id = "e2", type = "server_tool_completed", toolRequestId = "t1", title = "A page could not be read",
+            detail = "example.com/report could not be opened.", errorCode = "WEB_PAGE_BLOCKED"
+        )
+        val ok = AgentEvent(
+            id = "e3", type = "server_tool_completed", toolRequestId = "t2", title = "Searched the web",
+            detail = "“naira rate today” - 8 results"
+        )
+        val steps = AgentActivityFormatter.buildCompletedSteps(listOf(started, failed, ok))
+        assertEquals(2, steps.size)
+        assertTrue(AgentActivityFormatter.isFailedStep(steps[0]))
+        assertFalse(AgentActivityFormatter.isFailedStep(steps[1]))
+        assertEquals("A page could not be read", AgentActivityFormatter.splitStep(steps[0]).first)
+        assertEquals("example.com/report could not be opened.", AgentActivityFormatter.splitStep(steps[0]).second)
+        assertEquals("Searched the web", AgentActivityFormatter.splitStep(steps[1]).first)
+    }
+}
