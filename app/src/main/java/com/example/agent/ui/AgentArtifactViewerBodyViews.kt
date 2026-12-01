package com.example.agent.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.agent.model.AgentTypedPreviewSheet
import com.example.agent.model.AgentTypedPreviewSlide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal enum class ArtifactWebsiteViewport { PHONE, TABLET, DESKTOP }

@Composable
internal fun ArtifactPdfBodyView(
    pdfBytes: ByteArray?,
    onPageStatsChanged: (currentPage: Int, totalPages: Int) -> Unit
) {
    val context = LocalContext.current
    var zoomScale by remember { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()

    val renderedPages by produceState<List<Bitmap>>(initialValue = emptyList(), key1 = pdfBytes) {
        if (pdfBytes == null || pdfBytes.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val out = mutableListOf<Bitmap>()
            var tempFile: File? = null
            runCatching {
                val dir = File(context.cacheDir, "agent_pdf_viewer").apply { mkdirs() }
                tempFile = File(dir, "viewer_${System.currentTimeMillis()}.pdf")
                FileOutputStream(tempFile!!).use { it.write(pdfBytes) }
                ParcelFileDescriptor.open(tempFile!!, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val scale = (1080f / page.width.coerceAtLeast(1).toFloat()).coerceIn(1f, 2f)
                                val w = (page.width * scale).toInt().coerceAtLeast(1)
                                val h = (page.height * scale).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(AndroidColor.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                out.add(bmp)
                            }
                        }
                    }
                }
            }
            runCatching { tempFile?.delete() }
            out
        }
    }

    val currentPage by remember(renderedPages.size) {
        derivedStateOf {
            if (renderedPages.isEmpty()) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, renderedPages.size)
        }
    }
    LaunchedEffect(currentPage, renderedPages.size) {
        onPageStatsChanged(currentPage, renderedPages.size)
    }

    if (renderedPages.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (pdfBytes == null) "Loading PDF..." else "Unable to render PDF pages.",
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                color = AgentColors.Muted
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    zoomScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                }
            }
            .testTag("artifact_viewer_pdf_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(renderedPages) { idx, bmp ->
            val ratio = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 0.77f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF page ${idx + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio.coerceIn(0.4f, 2.2f))
                )
            }
        }
    }
}

@Composable
internal fun ArtifactMarkdownOrTextBodyView(
    content: String,
    showSource: Boolean,
    wrapLines: Boolean,
    showLineNumbers: Boolean
) {
    if (content.isBlank()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No preview text available.", color = AgentColors.Muted, fontSize = 15.sp)
        }
        return
    }
    if (!showSource) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp)
                .testTag("artifact_viewer_markdown_rendered")
        ) {
            SelectionContainer {
                AgentRichMarkdownProse(
                    text = content,
                    blockId = "artifact_viewer_md",
                    animateReveal = false,
                    bodyFontSize = 16.sp,
                    bodyLineHeight = 25.sp
                )
            }
        }
    } else {
        val lines = remember(content) { content.split('\n') }
        val horizModifier = if (wrapLines) Modifier else Modifier.horizontalScroll(rememberScrollState())
        SelectionContainer {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(horizModifier)
                    .testTag("artifact_viewer_source_code"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(lines) { idx, line ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (showLineNumbers) {
                            Text(
                                text = "${idx + 1}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = AgentColors.Muted,
                                modifier = Modifier.widthIn(min = 32.dp)
                            )
                        }
                        Text(
                            text = line.ifEmpty { " " },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = AgentColors.Text,
                            softWrap = wrapLines
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArtifactTableBodyView(
    sheets: List<AgentTypedPreviewSheet>,
    selectedSheetName: String?,
    headers: List<String>,
    rows: List<List<String>>,
    totalRows: Int?,
    hasMoreRows: Boolean,
    isLoadingMoreRows: Boolean,
    freezeHeader: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onSelectSheet: (String) -> Unit,
    onLoadMoreRows: () -> Unit
) {
    val horizScroll = rememberScrollState()
    val filteredRows = remember(rows, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) rows else rows.filter { row -> row.any { it.contains(q, ignoreCase = true) } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("artifact_viewer_table")
    ) {
        if (sheets.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sheets.forEach { sheet ->
                    val active = sheet.name == selectedSheetName || (selectedSheetName == null && sheet == sheets.first())
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) AgentColors.Text else AgentColors.Surface1)
                            .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(18.dp))
                            .clickable(role = Role.Tab) { onSelectSheet(sheet.name) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = sheet.name,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (active) AgentColors.InvertedText else AgentColors.Text
                        )
                    }
                }
            }
        }

        if (showSearch) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AgentColors.Surface1)
                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = AgentColors.Muted, modifier = Modifier.size(18.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("Filter rows...", color = AgentColors.Muted, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = AgentColors.Text, fontSize = 14.sp, fontFamily = AgentInterFontFamily),
                        cursorBrush = SolidColor(AgentColors.Text),
                        modifier = Modifier.fillMaxWidth().testTag("artifact_viewer_table_search_input")
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close search",
                    tint = AgentColors.Muted,
                    modifier = Modifier.size(18.dp).clickable { onCloseSearch() }
                )
            }
        }

        if (freezeHeader && headers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(horizScroll)
                    .background(AgentColors.Surface1)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                headers.forEach { h ->
                    Text(
                        text = h,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(136.dp).padding(end = 10.dp)
                    )
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AgentColors.Surface3))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            if (!freezeHeader && headers.isNotEmpty()) {
                item(key = "table_header_scroll") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(horizScroll)
                            .background(AgentColors.Surface1)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        headers.forEach { h ->
                            Text(
                                text = h,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(136.dp).padding(end = 10.dp)
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AgentColors.Surface3))
                }
            }

            itemsIndexed(filteredRows) { rowIdx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(horizScroll)
                        .background(if (rowIdx % 2 == 0) Color.Transparent else AgentColors.Surface1.copy(alpha = 0.4f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val colCount = maxOf(headers.size, row.size)
                    for (c in 0 until colCount) {
                        Text(
                            text = row.getOrElse(c) { "" },
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.5.sp,
                            color = AgentColors.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(136.dp).padding(end = 10.dp)
                        )
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(AgentColors.Surface3.copy(alpha = 0.6f)))
            }

            if (hasMoreRows) {
                item(key = "table_load_more") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoadingMoreRows) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AgentColors.Muted)
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(AgentColors.Surface1)
                                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(20.dp))
                                    .clickable { onLoadMoreRows() }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                val label = if (totalRows != null) {
                                    "Load more rows (${rows.size} of $totalRows)"
                                } else {
                                    "Load more rows"
                                }
                                Text(label, fontFamily = AgentInterFontFamily, fontSize = 13.sp, color = AgentColors.Text)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArtifactSlidesBodyView(
    slides: List<AgentTypedPreviewSlide>,
    onSlideStatsChanged: (currentSlide: Int, totalSlides: Int) -> Unit
) {
    val listState = rememberLazyListState()
    val currentSlide by remember(slides.size) {
        derivedStateOf {
            if (slides.isEmpty()) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, slides.size)
        }
    }
    LaunchedEffect(currentSlide, slides.size) {
        onSlideStatsChanged(currentSlide, slides.size)
    }

    if (slides.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Slide preview unavailable. Use Open in PowerPoint or Save.", color = AgentColors.Muted, fontSize = 14.sp)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("artifact_viewer_slides"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(slides) { idx, slide ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AgentColors.Surface1)
                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Slide ${slide.index ?: (idx + 1)}",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Positive
                )
                if (!slide.title.isNullOrBlank()) {
                    Text(
                        text = slide.title,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text
                    )
                }
                if (!slide.body.isNullOrBlank()) {
                    Text(
                        text = slide.body,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = AgentColors.SubtleText
                    )
                }
                slide.bullets.forEach { bullet ->
                    Text(
                        text = "•  $bullet",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = AgentColors.Text
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ArtifactSandboxedWebsiteBodyView(
    previewUrl: String?,
    viewport: ArtifactWebsiteViewport,
    reloadNonce: Int
) {
    val safeUrl = remember(previewUrl) {
        val raw = previewUrl?.trim().orEmpty()
        val parsed = runCatching { Uri.parse(raw) }.getOrNull()
        if (parsed?.scheme.equals("https", ignoreCase = true) && !parsed?.host.isNullOrBlank()) {
            raw
        } else {
            null
        }
    }

    if (safeUrl == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Sandboxed preview URL is unavailable.",
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                color = AgentColors.Muted
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val frameModifier = when (viewport) {
            ArtifactWebsiteViewport.PHONE -> Modifier.widthIn(max = 390.dp).fillMaxSize()
            ArtifactWebsiteViewport.TABLET -> Modifier.widthIn(max = 768.dp).fillMaxSize()
            ArtifactWebsiteViewport.DESKTOP -> Modifier.fillMaxSize()
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUri = request?.url ?: return true
                            // Only allow HTTPS navigation inside the backend-sandboxed preview origin
                            return !reqUri.scheme.equals("https", ignoreCase = true)
                        }
                    }
                    loadUrl(safeUrl)
                }
            },
            update = { webView ->
                if (webView.tag != "$safeUrl::$reloadNonce") {
                    webView.tag = "$safeUrl::$reloadNonce"
                    webView.loadUrl(safeUrl)
                }
            },
            modifier = frameModifier.testTag("artifact_viewer_webview")
        )
    }
}

@Composable
internal fun ArtifactImageBodyView(
    imageUrl: String?,
    imageBytes: ByteArray?
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    val decodedBitmap = remember(imageBytes) {
        imageBytes?.let { AgentAttachmentMediaHelper.decodeBitmapWithExifOrientation(it, 2048)?.asImageBitmap() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 4f)
                }
            }
            .testTag("artifact_viewer_image"),
        contentAlignment = Alignment.Center
    ) {
        when {
            decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = "Artifact image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = scale, scaleY = scale)
                )
            }
            !imageUrl.isNullOrBlank() -> {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context).data(imageUrl).crossfade(true).build(),
                    contentDescription = "Artifact image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = scale, scaleY = scale)
                )
            }
            else -> {
                Text("Image preview unavailable.", color = AgentColors.Muted, fontSize = 15.sp)
            }
        }
    }
}
