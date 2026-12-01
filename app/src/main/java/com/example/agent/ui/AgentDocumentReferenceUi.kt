package com.example.agent.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.repository.AgentDocumentReferenceFetchResult
import com.example.agent.repository.AgentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

// ============================================================================
// Part C — 3. Document Reference Card & Draggable Bottom Sheet Preview
// ============================================================================

/**
 * Compact `document_reference` card rendered inline inside an assistant message.
 * - Carries verified metadata and Library/artifact identity only (NO signed URLs, NO bytes).
 * - Performs ZERO network calls when rendered; fresh preview URLs are resolved strictly on tap.
 */
@Composable
fun AgentDocumentReferenceCard(
    blockId: String,
    reference: AgentDocumentReferenceData,
    onOpenReference: (AgentDocumentReferenceData) -> Unit,
    modifier: Modifier = Modifier
) {
    val badge = reference.fileTypeBadge
    val sizeText = formatPartBFileSize(reference.effectiveSizeBytes)
    val sourceLabel = if (reference.isGeneratedArtifact) "Generated" else "Library"
    val metaParts = buildList {
        add(sourceLabel)
        add(badge)
        if (sizeText.isNotBlank()) add(sizeText)
        val pages = reference.pageCount
        if (pages != null && pages > 0) {
            add(if (pages == 1) "1 page" else "$pages pages")
        } else if (reference.page != null && reference.page > 0) {
            add("Page ${reference.page}")
        }
    }
    val metaLine = metaParts.joinToString(" · ")
    val excerpt = reference.excerpt?.trim()?.takeIf { it.isNotBlank() }
        ?: reference.subtitle?.trim()?.takeIf { it.isNotBlank() }
        ?: reference.description?.trim()?.takeIf { it.isNotBlank() }
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, shape)
            .clickable(role = Role.Button) { onOpenReference(reference) }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("agent_block_document_reference_$blockId")
            .semantics {
                contentDescription = "Open referenced document ${reference.effectiveTitle}"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("agent_doc_ref_card_${reference.effectiveResourceId.ifBlank { blockId }}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AgentColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge.take(4),
                    fontFamily = AgentInterFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (reference.isPdf) AgentColors.Positive else AgentColors.Text,
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = reference.effectiveTitle,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaLine,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.5.sp,
                    color = AgentColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AgentStrokeGlyph(
                type = AgentGlyphType.CHEVRON_RIGHT,
                modifier = Modifier.size(18.dp),
                color = AgentColors.Muted
            )
        }

        if (!excerpt.isNullOrBlank()) {
            Text(
                text = excerpt,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = AgentColors.SubtleText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Draggable rounded bottom sheet that resolves a fresh signed URL on open (never persisted to Room),
 * downloads bytes securely, and renders native previews:
 * - PDF: cached private file + Android [PdfRenderer] multi-page viewer
 * - Images: pinch & double-tap zoomable preview
 * - Text / Markdown / CSV / JSON: safe native Compose viewers (never untrusted HTML in WebView)
 * - Office / binary formats: FileProvider external viewer fallback
 * - Graceful error states for expired, deleted (404), or unauthorized (401/403) files
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentDocumentReferenceSheet(
    reference: AgentDocumentReferenceData,
    artifactRepository: AgentRepository? = null,
    threadId: String? = null,
    customFetcher: (suspend (AgentDocumentReferenceData) -> AgentDocumentReferenceFetchResult)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var retryToken by remember(reference.effectiveResourceId) { mutableIntStateOf(0) }
    var fetchState by remember(reference.effectiveResourceId, retryToken) {
        mutableStateOf<AgentDocumentReferenceFetchResult?>(null)
    }

    LaunchedEffect(reference.effectiveResourceId, retryToken) {
        fetchState = null
        fetchState = when {
            customFetcher != null -> customFetcher(reference)
            artifactRepository != null -> artifactRepository.resolveAndFetchDocumentReference(
                reference = reference,
                threadId = threadId,
                forceRefresh = true
            )
            else -> AgentDocumentReferenceFetchResult.Error(
                message = "Document preview service is unavailable.",
                canRetry = false
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AgentColors.Surface1,
        contentColor = AgentColors.Text,
        modifier = Modifier.testTag("agent_document_reference_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AgentColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = reference.fileTypeBadge.take(4),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = reference.effectiveTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val readyState = fetchState as? AgentDocumentReferenceFetchResult.Ready
                    val subMeta = buildList {
                        add(if (reference.isGeneratedArtifact) "Generated artifact" else "Library file")
                        val size = formatPartBFileSize(readyState?.bytes?.size?.toLong() ?: reference.effectiveSizeBytes)
                        if (size.isNotBlank()) add(size)
                    }.joinToString(" · ")
                    Text(
                        text = subMeta,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val readyBytes = (fetchState as? AgentDocumentReferenceFetchResult.Ready)
                if (readyBytes != null) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(AgentColors.Surface2)
                            .testTag("agent_doc_ref_open_external_button")
                            .clickable(role = Role.Button) {
                                val openRes = AgentAttachmentMediaHelper.openDocumentWithSystemViewer(
                                    context = context,
                                    bytes = readyBytes.bytes,
                                    fileName = readyBytes.fileName,
                                    mimeType = readyBytes.mimeType
                                )
                                if (openRes.isFailure) {
                                    Toast.makeText(
                                        context,
                                        "No viewer app found for ${readyBytes.fileName}.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Open",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(AgentColors.Surface2)
                        .testTag("agent_doc_ref_close_button")
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = "Close document preview" },
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CLOSE,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(AgentColors.Surface2)
            )

            // Body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AgentColors.Background)
            ) {
                when (val current = fetchState) {
                    null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("agent_doc_ref_loading"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                        ) {
                            CircularProgressIndicator(
                                color = AgentColors.Positive,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "Resolving secure document preview...",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                color = AgentColors.Muted
                            )
                        }
                    }

                    is AgentDocumentReferenceFetchResult.Ready -> {
                        DocumentReferenceReadyBody(
                            reference = reference,
                            ready = current,
                            onOpenExternal = {
                                val openRes = AgentAttachmentMediaHelper.openDocumentWithSystemViewer(
                                    context = context,
                                    bytes = current.bytes,
                                    fileName = current.fileName,
                                    mimeType = current.mimeType
                                )
                                if (openRes.isFailure) {
                                    Toast.makeText(
                                        context,
                                        "No viewer app found for ${current.fileName}.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }

                    is AgentDocumentReferenceFetchResult.NotFound -> {
                        DocumentReferenceErrorBody(
                            tag = "agent_doc_ref_not_found",
                            title = "Document unavailable",
                            message = current.message,
                            canRetry = false,
                            onRetry = {}
                        )
                    }

                    is AgentDocumentReferenceFetchResult.Unauthorized -> {
                        DocumentReferenceErrorBody(
                            tag = "agent_doc_ref_unauthorized",
                            title = "Access unavailable",
                            message = current.message,
                            canRetry = true,
                            onRetry = { retryToken += 1 }
                        )
                    }

                    is AgentDocumentReferenceFetchResult.Error -> {
                        DocumentReferenceErrorBody(
                            tag = "agent_doc_ref_error",
                            title = "Couldn't load document",
                            message = current.message,
                            canRetry = current.canRetry,
                            onRetry = { retryToken += 1 }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentReferenceReadyBody(
    reference: AgentDocumentReferenceData,
    ready: AgentDocumentReferenceFetchResult.Ready,
    onOpenExternal: () -> Unit
) {
    val mime = ready.mimeType.substringBefore(';').trim().lowercase(Locale.US)
    val ext = ready.fileName.substringAfterLast('.', "").lowercase(Locale.US)

    when {
        mime == "application/pdf" || ext == "pdf" -> {
            PdfBytesPreviewList(
                bytes = ready.bytes,
                fileName = ready.fileName,
                onOpenExternal = onOpenExternal
            )
        }

        mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> {
            ZoomableImageBytesPreview(
                bytes = ready.bytes,
                fileName = ready.fileName
            )
        }

        // Safe text / Markdown / CSV / JSON preview (NEVER loads untrusted uploaded file as WebView HTML)
        mime in setOf("text/plain", "text/markdown", "text/csv", "application/json", "text/x-markdown") ||
            ext in setOf("txt", "md", "markdown", "csv", "json") -> {
            SafeTextDocumentPreview(
                bytes = ready.bytes,
                mimeType = mime,
                extension = ext
            )
        }

        else -> {
            // Office (.docx, .xlsx, .pptx) or unsupported binary formats: safe FileProvider handoff
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("agent_doc_ref_external_fallback"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AgentColors.Surface1),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = reference.fileTypeBadge.take(4),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text
                    )
                }
                Text(
                    text = ready.fileName,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Preview is not available inline for ${reference.fileTypeBadge} files. Open in a compatible app on your device.",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = AgentColors.Muted
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 140.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AgentColors.Surface2)
                        .clickable(role = Role.Button, onClick = onOpenExternal)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Open in viewer",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfBytesPreviewList(
    bytes: ByteArray,
    fileName: String,
    onOpenExternal: () -> Unit
) {
    val context = LocalContext.current
    var session by remember(bytes) { mutableStateOf<UnlimitedPdfPreviewSession?>(null) }
    var isOpening by remember(bytes) { mutableStateOf(true) }

    LaunchedEffect(bytes) {
        isOpening = true
        val opened = withContext(Dispatchers.IO) {
            openUnlimitedPdfPreviewSession(context.cacheDir, bytes)
        }
        session = opened
        isOpening = false
    }

    DisposableEffect(session) {
        val activeSession = session
        onDispose {
            activeSession?.close()
        }
    }

    if (isOpening) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("agent_doc_ref_pdf_loading"),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = AgentColors.Positive,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp)
            )
        }
    } else if (session == null || session!!.pageCount <= 0) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("agent_doc_ref_pdf_fallback"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
        ) {
            Text(
                text = "PDF ready ($fileName)",
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text
            )
            Text(
                text = "Open this PDF in your device viewer to read all pages.",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.5.sp,
                color = AgentColors.Muted
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 140.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AgentColors.Surface2)
                    .clickable(role = Role.Button, onClick = onOpenExternal)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open PDF",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        }
    } else {
        val activeSession = session!!
        val totalPages = activeSession.pageCount
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("agent_doc_ref_pdf_viewer"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(count = totalPages, key = { pageIdx -> pageIdx }) { pageIdx ->
                val pageBitmap by produceState<ImageBitmap?>(
                    initialValue = activeSession.getCachedPage(pageIdx),
                    key1 = activeSession,
                    key2 = pageIdx
                ) {
                    if (value == null) {
                        value = withContext(Dispatchers.IO) {
                            activeSession.renderPage(pageIdx)
                        }
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val bmp = pageBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "$fileName page ${pageIdx + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AgentColors.Surface2),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = AgentColors.Positive,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Text(
                        text = "Page ${pageIdx + 1} of $totalPages",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}

/**
 * Unlimited-page on-demand PDF rendering session backed by Android's [PdfRenderer] and a small
 * in-memory LRU bitmap cache so PDFs of any page count scroll smoothly without page caps or OOM.
 */
private class UnlimitedPdfPreviewSession(
    private val tempFile: File,
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    val pageCount: Int = renderer.pageCount
    private val lock = Any()
    private val pageCache = LruCache<Int, ImageBitmap>(8)
    @Volatile
    private var closed: Boolean = false

    fun getCachedPage(pageIndex: Int): ImageBitmap? = synchronized(lock) {
        if (closed) null else pageCache.get(pageIndex)
    }

    fun renderPage(pageIndex: Int): ImageBitmap? = synchronized(lock) {
        if (closed || pageIndex !in 0 until pageCount) return null
        pageCache.get(pageIndex)?.let { return it }
        return try {
            renderer.openPage(pageIndex).use { page ->
                val w = (page.width * 2).coerceIn(320, 1440)
                val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val h = (w * aspect).toInt().coerceIn(320, 2200)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val imageBitmap = bmp.asImageBitmap()
                pageCache.put(pageIndex, imageBitmap)
                imageBitmap
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            pageCache.evictAll()
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            runCatching { tempFile.delete() }
        }
    }
}

private fun openUnlimitedPdfPreviewSession(cacheDir: File, bytes: ByteArray): UnlimitedPdfPreviewSession? {
    if (bytes.isEmpty()) return null
    val previewDir = File(cacheDir, "agent_doc_ref_preview").apply { mkdirs() }
    val tempFile = File(previewDir, "ref_${UUID.randomUUID()}.pdf")
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
        FileOutputStream(tempFile).use { it.write(bytes) }
        pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        if (renderer.pageCount <= 0) {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            runCatching { tempFile.delete() }
            null
        } else {
            UnlimitedPdfPreviewSession(tempFile = tempFile, pfd = pfd, renderer = renderer)
        }
    } catch (_: Throwable) {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        runCatching { tempFile.delete() }
        null
    }
}

@Composable
private fun ZoomableImageBytesPreview(
    bytes: ByteArray,
    fileName: String
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = bytes) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = nextScale
                    offset = if (nextScale > 1f) {
                        Offset(offset.x + pan.x, offset.y + pan.y)
                    } else {
                        Offset.Zero
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    }
                )
            }
            .testTag("agent_doc_ref_image_viewer"),
        contentAlignment = Alignment.Center
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            Text(
                text = "Couldn't decode image preview.",
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                color = AgentColors.Muted
            )
        }
    }
}

@Composable
private fun SafeTextDocumentPreview(
    bytes: ByteArray,
    mimeType: String,
    extension: String
) {
    val maxPreviewChars = 250_000
    val rawText = remember(bytes) {
        val decoded = bytes.toString(Charsets.UTF_8)
        if (decoded.length > maxPreviewChars) {
            decoded.take(maxPreviewChars) + "\n\n... (preview truncated for display)"
        } else {
            decoded
        }
    }
    val isDark = AgentColors.IsDark

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("agent_doc_ref_text_viewer")
    ) {
        SelectionContainer {
            when {
                mimeType == "text/markdown" || extension in setOf("md", "markdown") -> {
                    AgentRichMarkdownProse(
                        text = rawText,
                        tone = "normal",
                        blockId = "doc_ref_md",
                        animateReveal = false,
                        bodyFontSize = 15.5.sp,
                        bodyLineHeight = 24.sp
                    )
                }

                mimeType == "application/json" || extension == "json" -> {
                    val highlighted = remember(rawText, isDark) {
                        highlightCodeSyntax(rawText, "json", isDark)
                    }
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Text(
                            text = highlighted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                }

                mimeType == "text/csv" || extension == "csv" -> {
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Text(
                            text = rawText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = AgentColors.Text
                        )
                    }
                }

                else -> {
                    Text(
                        text = rawText,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        lineHeight = 23.sp,
                        color = AgentColors.Text
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentReferenceErrorBody(
    tag: String,
    title: String,
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = title,
            fontFamily = AgentInterFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.Text
        )
        Text(
            text = message,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = AgentColors.Muted
        )
        if (canRetry) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .defaultMinSize(minWidth = 110.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AgentColors.Surface2)
                    .testTag("agent_doc_ref_retry_button")
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Retry",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        }
    }
}
