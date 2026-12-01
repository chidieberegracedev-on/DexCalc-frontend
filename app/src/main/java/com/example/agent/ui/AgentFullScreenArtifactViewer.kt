package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.agent.model.AgentArtifactTypedPreviewResponse
import com.example.agent.model.AgentDocumentReferenceData
import com.example.agent.model.AgentDownloadBlockData
import com.example.agent.model.AgentTypedPreviewSheet
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiResult
import com.example.agent.repository.AgentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Unified descriptor for opening any AI-generated artifact inside the Spec v1.2 §6
 * full-screen Artifact Viewer.
 */
data class AgentArtifactViewerTarget(
    val artifactId: String? = null,
    val title: String,
    val fileName: String? = null,
    val mimeType: String? = null,
    val format: String? = null,
    val threadId: String? = null,
    val downloadUrl: String? = null,
    val previewUrl: String? = null,
    val inlineContent: String? = null,
    val sizeBytes: Long? = null
) {
    fun toDocumentReference(): AgentDocumentReferenceData = AgentDocumentReferenceData(
        artifactId = artifactId,
        title = title,
        fileName = fileName ?: title,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        previewUrl = previewUrl,
        downloadUrl = downloadUrl,
        format = format
    )

    companion object {
        fun fromDownload(dl: AgentDownloadBlockData, threadId: String?): AgentArtifactViewerTarget {
            val fileName = dl.effectiveDownloadFileName
            val mime = if (dl.isPdf) "application/pdf" else dl.effectiveMimeType
            return AgentArtifactViewerTarget(
                artifactId = dl.artifactId,
                title = dl.effectiveTitle ?: fileName,
                fileName = fileName,
                mimeType = mime,
                format = dl.effectiveFormat ?: fileName.substringAfterLast('.', "").lowercase(Locale.US),
                threadId = threadId,
                downloadUrl = dl.effectiveDownloadUrl,
                inlineContent = dl.content,
                sizeBytes = dl.effectiveByteSize
            )
        }

        fun fromWebsite(site: AgentWebsiteBlockData, threadId: String?): AgentArtifactViewerTarget {
            return AgentArtifactViewerTarget(
                artifactId = site.artifactId,
                title = site.title.ifBlank { site.effectiveEntryFileName },
                fileName = site.effectiveEntryFileName,
                mimeType = "text/html",
                format = "website",
                threadId = threadId,
                downloadUrl = site.downloadUrl,
                previewUrl = site.previewUrl,
                sizeBytes = site.effectiveByteSize
            )
        }

        fun fromDocumentReference(ref: AgentDocumentReferenceData, threadId: String?): AgentArtifactViewerTarget {
            val fName = ref.fileName?.takeIf { it.isNotBlank() }
                ?: ref.title?.takeIf { it.isNotBlank() }
                ?: ref.name?.takeIf { it.isNotBlank() }
                ?: "Document"
            return AgentArtifactViewerTarget(
                artifactId = ref.artifactId,
                title = ref.title?.takeIf { it.isNotBlank() } ?: fName,
                fileName = fName,
                mimeType = ref.effectiveMimeType,
                format = ref.format ?: fName.substringAfterLast('.', "").lowercase(Locale.US),
                threadId = threadId,
                downloadUrl = ref.downloadUrl,
                previewUrl = ref.previewUrl,
                sizeBytes = ref.sizeBytes
            )
        }
    }
}

private enum class ArtifactViewerKind {
    PDF, MARKDOWN, WORD, TABLE, SLIDES, WEBSITE, CODE, IMAGE
}

private fun classifyArtifactKind(
    previewType: String?,
    format: String?,
    mimeType: String?,
    fileName: String?
): ArtifactViewerKind {
    val pt = previewType?.trim()?.lowercase(Locale.US).orEmpty()
    val fmt = format?.trim()?.lowercase(Locale.US).orEmpty()
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
    val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US).orEmpty()

    return when {
        pt == "pdf" || fmt == "pdf" || mime == "application/pdf" || ext == "pdf" -> ArtifactViewerKind.PDF
        pt == "website" || fmt == "website" -> ArtifactViewerKind.WEBSITE
        pt == "table" || fmt in setOf("csv", "xlsx", "xls") || ext in setOf("csv", "xlsx", "xls") ||
            mime.contains("spreadsheet") || mime == "text/csv" -> ArtifactViewerKind.TABLE
        pt == "slides" || fmt in setOf("pptx", "ppt") || ext in setOf("pptx", "ppt") ||
            mime.contains("presentation") -> ArtifactViewerKind.SLIDES
        pt == "image" || mime.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp") -> ArtifactViewerKind.IMAGE
        fmt in setOf("docx", "doc") || ext in setOf("docx", "doc") || mime.contains("wordprocessingml") -> ArtifactViewerKind.WORD
        pt == "code" || fmt in setOf("json", "html", "xml", "js", "ts", "py", "kt", "sql") ||
            ext in setOf("json", "js", "ts", "py", "kt", "sql", "xml", "yaml", "yml") ||
            mime == "application/json" -> ArtifactViewerKind.CODE
        else -> ArtifactViewerKind.MARKDOWN
    }
}

/**
 * Full-screen Artifact Viewer implementing DexCalc AI Chat Spec v1.2 §6.1–6.4:
 * - Uses backend `POST /api/v1/agent/artifacts/typed-preview` when `artifactId` is available.
 * - Top bar: Close `X` left, title, visible type-specific controls, Share, 3-dots menu with
 *   all common actions + Section 6.4 type-specific actions.
 * - Bottom-right floating pencil button = "Ask AI to change this": closes viewer and puts the
 *   artifact as a `document_reference` into the chat composer message box.
 */
@Composable
fun AgentFullScreenArtifactViewer(
    target: AgentArtifactViewerTarget,
    artifactRepository: AgentRepository?,
    onDismiss: () -> Unit,
    onAskAiToChange: (AgentDocumentReferenceData) -> Unit,
    onRenameArtifact: ((artifactId: String, newTitle: String) -> Unit)? = null,
    onDeleteArtifact: ((artifactId: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTitle by remember(target) { mutableStateOf(target.title.ifBlank { target.fileName ?: "Artifact" }) }
    var isLoading by remember(target) { mutableStateOf(true) }
    var loadError by remember(target) { mutableStateOf<String?>(null) }
    var typedPreview by remember(target) { mutableStateOf<AgentArtifactTypedPreviewResponse?>(null) }
    var rawBytes by remember(target) { mutableStateOf<ByteArray?>(null) }

    // Type-specific control state (Spec v1.2 §6.4)
    var pdfCurrentPage by remember(target) { mutableIntStateOf(0) }
    var pdfTotalPages by remember(target) { mutableIntStateOf(0) }
    var slideCurrent by remember(target) { mutableIntStateOf(0) }
    var slideTotal by remember(target) { mutableIntStateOf(0) }
    var showSourceMode by remember(target) { mutableStateOf(false) }
    var wrapLines by remember(target) { mutableStateOf(true) }
    var showLineNumbers by remember(target) { mutableStateOf(true) }
    var freezeHeader by remember(target) { mutableStateOf(true) }
    var showTableSearch by remember(target) { mutableStateOf(false) }
    var tableSearchQuery by remember(target) { mutableStateOf("") }
    var selectedSheetName by remember(target) { mutableStateOf<String?>(null) }
    var tableRows by remember(target) { mutableStateOf<List<List<String>>>(emptyList()) }
    var tableHeaders by remember(target) { mutableStateOf<List<String>>(emptyList()) }
    var tableHasMore by remember(target) { mutableStateOf(false) }
    var tableIsLoadingMore by remember(target) { mutableStateOf(false) }
    var websiteViewport by remember(target) { mutableStateOf(ArtifactWebsiteViewport.PHONE) }
    var websiteReloadNonce by remember(target) { mutableIntStateOf(0) }
    var websiteViewSource by remember(target) { mutableStateOf(false) }

    // Overflow & Dialog state
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Pending SAF export state
    var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val bytes = pendingSaveBytes
        pendingSaveBytes = null
        if (uri != null && bytes != null) {
            scope.launch(Dispatchers.IO) {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                }.isSuccess
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        if (ok) "Saved to device" else "Could not save file",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val kind = remember(typedPreview, target) {
        classifyArtifactKind(
            previewType = typedPreview?.effectivePreviewType,
            format = typedPreview?.format ?: target.format,
            mimeType = typedPreview?.mimeType ?: target.mimeType,
            fileName = typedPreview?.fileName ?: target.fileName
        )
    }

    // Load typed preview + bytes if needed on open
    LaunchedEffect(target) {
        isLoading = true
        loadError = null
        val artId = target.artifactId?.trim()?.takeIf { it.isNotBlank() }

        if (artId != null && artifactRepository != null) {
            when (val res = artifactRepository.fetchArtifactTypedPreview(artId, target.threadId)) {
                is AgentApiResult.Success -> {
                    val data = res.data
                    typedPreview = data
                    data.title?.takeIf { it.isNotBlank() }?.let { currentTitle = it }
                    selectedSheetName = data.activeSheet ?: data.sheets.firstOrNull()?.name
                    tableHeaders = data.headers
                    tableRows = data.rows
                    tableHasMore = data.hasMore
                }
                else -> Unit
            }
        }

        val resolvedKind = classifyArtifactKind(
            previewType = typedPreview?.effectivePreviewType,
            format = typedPreview?.format ?: target.format,
            mimeType = typedPreview?.mimeType ?: target.mimeType,
            fileName = typedPreview?.fileName ?: target.fileName
        )

        // Fetch binary bytes for PDF rendering or when inline/typed text is empty
        val needsRawBytes = resolvedKind == ArtifactViewerKind.PDF ||
            (resolvedKind == ArtifactViewerKind.IMAGE && typedPreview?.previewUrl.isNullOrBlank() && target.previewUrl.isNullOrBlank()) ||
            (typedPreview?.effectiveText.isNullOrBlank() && target.inlineContent.isNullOrBlank() &&
                resolvedKind in setOf(ArtifactViewerKind.MARKDOWN, ArtifactViewerKind.CODE, ArtifactViewerKind.WORD))

        if (needsRawBytes && artifactRepository != null) {
            val resolved = when {
                artId != null -> artifactRepository.downloadArtifactBytes(
                    artifactId = artId,
                    downloadUrl = typedPreview?.downloadUrl ?: target.downloadUrl,
                    threadId = target.threadId
                )
                !target.downloadUrl.isNullOrBlank() -> artifactRepository.downloadArtifactBytes(
                    artifactId = null,
                    downloadUrl = target.downloadUrl,
                    threadId = target.threadId
                )
                else -> null
            }
            if (resolved is AgentApiResult.Success) {
                rawBytes = resolved.data
            }
        }

        if (resolvedKind == ArtifactViewerKind.CODE) {
            showSourceMode = true
        }
        isLoading = false
    }

    val effectiveTextContent: String = remember(typedPreview, target.inlineContent, rawBytes) {
        typedPreview?.effectiveText?.takeIf { it.isNotBlank() }
            ?: target.inlineContent?.takeIf { it.isNotBlank() }
            ?: rawBytes?.takeIf { kind != ArtifactViewerKind.PDF && kind != ArtifactViewerKind.IMAGE }
                ?.let { runCatching { it.toString(Charsets.UTF_8) }.getOrNull() }
            ?: ""
    }

    suspend fun ensureBytesForExport(): ByteArray? {
        rawBytes?.let { return it }
        if (artifactRepository != null && (!target.artifactId.isNullOrBlank() || !target.downloadUrl.isNullOrBlank() || !typedPreview?.downloadUrl.isNullOrBlank())) {
            val res = artifactRepository.downloadArtifactBytes(
                artifactId = target.artifactId,
                downloadUrl = typedPreview?.downloadUrl ?: target.downloadUrl,
                threadId = target.threadId
            )
            if (res is AgentApiResult.Success) {
                rawBytes = res.data
                return res.data
            }
        }
        if (kind == ArtifactViewerKind.TABLE && (tableHeaders.isNotEmpty() || tableRows.isNotEmpty())) {
            return buildCsvFromTable(tableHeaders, tableRows).toByteArray(Charsets.UTF_8)
        }
        if (effectiveTextContent.isNotBlank()) {
            return effectiveTextContent.toByteArray(Charsets.UTF_8)
        }
        return null
    }

    fun copyTextToClipboard(text: String, toastMsg: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(currentTitle, text))
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
    }

    fun triggerSaveBytes(suggestedName: String, bytesProvider: suspend () -> ByteArray?) {
        scope.launch {
            val data = bytesProvider()
            if (data == null || data.isEmpty()) {
                Toast.makeText(context, "File data is not ready yet.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            pendingSaveBytes = data
            createDocLauncher.launch(suggestedName)
        }
    }

    fun triggerShare() {
        scope.launch {
            val bytes = ensureBytesForExport()
            val fileName = typedPreview?.fileName ?: target.fileName ?: "$currentTitle.txt"
            val mime = typedPreview?.mimeType ?: target.mimeType ?: "application/octet-stream"
            if (bytes != null && bytes.isNotEmpty()) {
                val shareUri = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.cacheDir, "agent_doc_preview").apply { mkdirs() }
                        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]+"), "_").ifBlank { "artifact" }
                        val f = File(dir, safeName)
                        FileOutputStream(f).use { it.write(bytes) }
                        FileProvider.getUriForFile(context, AgentAttachmentMediaHelper.fileProviderAuthority(context), f)
                    }.getOrNull()
                }
                if (shareUri != null) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        putExtra(Intent.EXTRA_SUBJECT, currentTitle)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(Intent.createChooser(intent, "Share $currentTitle")) }
                    return@launch
                }
            }
            if (effectiveTextContent.isNotBlank()) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, currentTitle)
                    putExtra(Intent.EXTRA_TEXT, effectiveTextContent)
                }
                runCatching { context.startActivity(Intent.createChooser(intent, "Share $currentTitle")) }
            }
        }
    }

    fun triggerOpenInAnotherApp() {
        scope.launch {
            val bytes = ensureBytesForExport()
            if (bytes == null || bytes.isEmpty()) {
                val url = typedPreview?.previewUrl ?: target.previewUrl ?: target.downloadUrl
                if (!url.isNullOrBlank()) {
                    openValidatedHttpsUrl(context, url)
                } else {
                    Toast.makeText(context, "Unable to open file.", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val fileName = typedPreview?.fileName ?: target.fileName ?: currentTitle
            val mime = typedPreview?.mimeType ?: target.mimeType ?: "application/octet-stream"
            AgentAttachmentMediaHelper.openDocumentWithSystemViewer(context, bytes, fileName, mime)
                .onFailure {
                    Toast.makeText(context, "No compatible app found to open this file.", Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun triggerPrintPdf() {
        scope.launch {
            val bytes = ensureBytesForExport() ?: return@launch
            val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return@launch
            pm.print(
                currentTitle,
                object : PrintDocumentAdapter() {
                    override fun onLayout(
                        oldAttributes: PrintAttributes?,
                        newAttributes: PrintAttributes?,
                        cancellationSignal: CancellationSignal?,
                        callback: LayoutResultCallback?,
                        extras: android.os.Bundle?
                    ) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onLayoutCancelled()
                            return
                        }
                        val info = PrintDocumentInfo.Builder(target.fileName ?: "$currentTitle.pdf")
                            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .build()
                        callback?.onLayoutFinished(info, true)
                    }

                    override fun onWrite(
                        pages: Array<out PageRange>?,
                        destination: ParcelFileDescriptor?,
                        cancellationSignal: CancellationSignal?,
                        callback: WriteResultCallback?
                    ) {
                        runCatching {
                            FileOutputStream(destination?.fileDescriptor).use { it.write(bytes) }
                            callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                        }.onFailure {
                            callback?.onWriteFailed(it.message)
                        }
                    }
                },
                null
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AgentColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("agent_full_screen_artifact_viewer")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar: Close X left, title, visible type-specific controls, Share, 3-dots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .semantics { contentDescription = "Close artifact viewer" }
                            .testTag("artifact_viewer_close_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = AgentColors.Text, modifier = Modifier.size(22.dp))
                    }

                    Text(
                        text = currentTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp)
                            .testTag("artifact_viewer_title")
                    )

                    // Visible type-specific controls (Spec v1.2 §6.4)
                    when (kind) {
                        ArtifactViewerKind.PDF -> {
                            if (pdfTotalPages > 0) {
                                ViewerCompactPill(
                                    label = "$pdfCurrentPage/$pdfTotalPages",
                                    active = false,
                                    onClick = {},
                                    testTag = "artifact_viewer_pdf_page_counter"
                                )
                            }
                        }
                        ArtifactViewerKind.MARKDOWN -> {
                            ViewerCompactPill(
                                label = if (showSourceMode) "Rendered" else "Source",
                                active = showSourceMode,
                                onClick = { showSourceMode = !showSourceMode },
                                testTag = "artifact_viewer_md_source_toggle"
                            )
                            ViewerIconAction(
                                icon = Icons.Rounded.ContentCopy,
                                description = "Copy",
                                onClick = { copyTextToClipboard(effectiveTextContent, "Copied") },
                                testTag = "artifact_viewer_copy_btn"
                            )
                        }
                        ArtifactViewerKind.WORD -> {
                            ViewerIconAction(
                                icon = Icons.Rounded.ContentCopy,
                                description = "Copy text",
                                onClick = { copyTextToClipboard(effectiveTextContent, "Copied text") },
                                testTag = "artifact_viewer_copy_btn"
                            )
                        }
                        ArtifactViewerKind.TABLE -> {
                            ViewerIconAction(
                                icon = Icons.Rounded.Search,
                                description = "Search table",
                                onClick = { showTableSearch = !showTableSearch },
                                testTag = "artifact_viewer_table_search_btn"
                            )
                        }
                        ArtifactViewerKind.SLIDES -> {
                            if (slideTotal > 0) {
                                ViewerCompactPill(
                                    label = "$slideCurrent/$slideTotal",
                                    active = false,
                                    onClick = {},
                                    testTag = "artifact_viewer_slide_counter"
                                )
                            }
                        }
                        ArtifactViewerKind.WEBSITE -> {
                            val nextViewport = when (websiteViewport) {
                                ArtifactWebsiteViewport.PHONE -> ArtifactWebsiteViewport.TABLET
                                ArtifactWebsiteViewport.TABLET -> ArtifactWebsiteViewport.DESKTOP
                                ArtifactWebsiteViewport.DESKTOP -> ArtifactWebsiteViewport.PHONE
                            }
                            val viewportIcon = when (websiteViewport) {
                                ArtifactWebsiteViewport.PHONE -> Icons.Rounded.PhoneAndroid
                                ArtifactWebsiteViewport.TABLET -> Icons.Rounded.TabletAndroid
                                ArtifactWebsiteViewport.DESKTOP -> Icons.Rounded.DesktopWindows
                            }
                            ViewerIconAction(
                                icon = viewportIcon,
                                description = "Switch viewport",
                                onClick = { websiteViewport = nextViewport },
                                testTag = "artifact_viewer_viewport_toggle"
                            )
                            ViewerIconAction(
                                icon = Icons.Rounded.Refresh,
                                description = "Reload",
                                onClick = { websiteReloadNonce++ },
                                testTag = "artifact_viewer_reload_btn"
                            )
                        }
                        ArtifactViewerKind.CODE -> {
                            ViewerIconAction(
                                icon = Icons.Rounded.ContentCopy,
                                description = "Copy code",
                                onClick = { copyTextToClipboard(effectiveTextContent, "Copied") },
                                testTag = "artifact_viewer_copy_btn"
                            )
                            ViewerCompactPill(
                                label = if (wrapLines) "Wrap" else "No wrap",
                                active = wrapLines,
                                onClick = { wrapLines = !wrapLines },
                                testTag = "artifact_viewer_wrap_toggle"
                            )
                        }
                        ArtifactViewerKind.IMAGE -> Unit
                    }

                    // Common Share button
                    ViewerIconAction(
                        icon = Icons.Outlined.Share,
                        description = "Share",
                        onClick = { triggerShare() },
                        testTag = "artifact_viewer_share_btn"
                    )

                    // 3-dots overflow menu
                    Box {
                        ViewerIconAction(
                            icon = Icons.Rounded.MoreVert,
                            description = "More options",
                            onClick = { showOverflowMenu = true },
                            testTag = "artifact_viewer_more_btn"
                        )
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            containerColor = AgentColors.Surface1
                        ) {
                            // Type-specific 3-dots items (Spec v1.2 §6.4)
                            when (kind) {
                                ArtifactViewerKind.PDF -> {
                                    ViewerMenuItem("Print") {
                                        showOverflowMenu = false
                                        triggerPrintPdf()
                                    }
                                    ViewerMenuItem("Save a copy") {
                                        showOverflowMenu = false
                                        triggerSaveBytes(target.fileName ?: "$currentTitle.pdf") { ensureBytesForExport() }
                                    }
                                }
                                ArtifactViewerKind.MARKDOWN -> {
                                    ViewerMenuItem(if (wrapLines) "Disable wrap lines" else "Wrap lines") {
                                        showOverflowMenu = false
                                        wrapLines = !wrapLines
                                    }
                                    ViewerMenuItem("Save as PDF") {
                                        showOverflowMenu = false
                                        triggerSaveBytes("${currentTitle.substringBeforeLast('.')}.pdf") {
                                            renderPlainTextToPdfBytes(currentTitle, effectiveTextContent)
                                        }
                                    }
                                }
                                ArtifactViewerKind.WORD -> {
                                    ViewerMenuItem("Save as .docx") {
                                        showOverflowMenu = false
                                        triggerSaveBytes(target.fileName ?: "$currentTitle.docx") { ensureBytesForExport() }
                                    }
                                    ViewerMenuItem("Save as PDF") {
                                        showOverflowMenu = false
                                        triggerSaveBytes("${currentTitle.substringBeforeLast('.')}.pdf") {
                                            renderPlainTextToPdfBytes(currentTitle, effectiveTextContent)
                                        }
                                    }
                                    ViewerMenuItem("Open in Word") {
                                        showOverflowMenu = false
                                        triggerOpenInAnotherApp()
                                    }
                                }
                                ArtifactViewerKind.TABLE -> {
                                    ViewerMenuItem("Copy as CSV") {
                                        showOverflowMenu = false
                                        copyTextToClipboard(buildCsvFromTable(tableHeaders, tableRows), "Copied CSV")
                                    }
                                    val isCsv = (target.fileName ?: "").endsWith(".csv", ignoreCase = true)
                                    ViewerMenuItem(if (isCsv) "Save as .csv" else "Save as .xlsx") {
                                        showOverflowMenu = false
                                        triggerSaveBytes(target.fileName ?: if (isCsv) "$currentTitle.csv" else "$currentTitle.xlsx") {
                                            ensureBytesForExport()
                                        }
                                    }
                                    ViewerMenuItem(if (freezeHeader) "Unfreeze header" else "Freeze header") {
                                        showOverflowMenu = false
                                        freezeHeader = !freezeHeader
                                    }
                                    ViewerMenuItem("Open in Excel") {
                                        showOverflowMenu = false
                                        triggerOpenInAnotherApp()
                                    }
                                }
                                ArtifactViewerKind.SLIDES -> {
                                    ViewerMenuItem("Save as .pptx") {
                                        showOverflowMenu = false
                                        triggerSaveBytes(target.fileName ?: "$currentTitle.pptx") { ensureBytesForExport() }
                                    }
                                    ViewerMenuItem("Save as PDF") {
                                        showOverflowMenu = false
                                        val slidesText = typedPreview?.slides.orEmpty().joinToString("\n\n") { s ->
                                            buildString {
                                                s.title?.let { appendLine(it) }
                                                s.body?.let { appendLine(it) }
                                                s.bullets.forEach { appendLine("• $it") }
                                            }
                                        }
                                        triggerSaveBytes("${currentTitle.substringBeforeLast('.')}.pdf") {
                                            renderPlainTextToPdfBytes(currentTitle, slidesText.ifBlank { currentTitle })
                                        }
                                    }
                                    ViewerMenuItem("Open in PowerPoint") {
                                        showOverflowMenu = false
                                        triggerOpenInAnotherApp()
                                    }
                                }
                                ArtifactViewerKind.WEBSITE -> {
                                    ViewerMenuItem(if (websiteViewSource) "Show live preview" else "View source") {
                                        showOverflowMenu = false
                                        websiteViewSource = !websiteViewSource
                                    }
                                    ViewerMenuItem("Download ZIP") {
                                        showOverflowMenu = false
                                        triggerSaveBytes("${currentTitle.substringBeforeLast('.')}.zip") { ensureBytesForExport() }
                                    }
                                    ViewerMenuItem("Open in browser") {
                                        showOverflowMenu = false
                                        val url = typedPreview?.previewUrl ?: target.previewUrl
                                        if (!url.isNullOrBlank()) openValidatedHttpsUrl(context, url)
                                    }
                                }
                                ArtifactViewerKind.CODE -> {
                                    ViewerMenuItem("Save") {
                                        showOverflowMenu = false
                                        triggerSaveBytes(target.fileName ?: "$currentTitle.json") { ensureBytesForExport() }
                                    }
                                    ViewerMenuItem(if (showLineNumbers) "Hide line numbers" else "Line numbers") {
                                        showOverflowMenu = false
                                        showLineNumbers = !showLineNumbers
                                    }
                                }
                                ArtifactViewerKind.IMAGE -> Unit
                            }

                            HorizontalDivider(color = AgentColors.Surface3)

                            // Common 3-dots items for ALL artifact types (Spec v1.2 §6.4)
                            ViewerMenuItem("Save to device") {
                                showOverflowMenu = false
                                triggerSaveBytes(typedPreview?.fileName ?: target.fileName ?: currentTitle) {
                                    ensureBytesForExport()
                                }
                            }
                            ViewerMenuItem("Open in another app") {
                                showOverflowMenu = false
                                triggerOpenInAnotherApp()
                            }
                            if (!target.artifactId.isNullOrBlank() && onRenameArtifact != null) {
                                ViewerMenuItem("Rename") {
                                    showOverflowMenu = false
                                    renameInput = currentTitle
                                    showRenameDialog = true
                                }
                            }
                            ViewerMenuItem("Details") {
                                showOverflowMenu = false
                                showDetailsDialog = true
                            }
                            if (!target.artifactId.isNullOrBlank() && onDeleteArtifact != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Delete from library",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 14.5.sp,
                                            color = AgentColors.Error
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteConfirm = true
                                    }
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(AgentColors.Surface3))

                // Main Content Area
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AgentColors.Positive, strokeWidth = 2.5.dp)
                        }
                    } else if (loadError != null) {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(loadError!!, color = AgentColors.Muted, fontSize = 15.sp)
                        }
                    } else {
                        when (kind) {
                            ArtifactViewerKind.PDF -> ArtifactPdfBodyView(
                                pdfBytes = rawBytes,
                                onPageStatsChanged = { cur, tot ->
                                    pdfCurrentPage = cur
                                    pdfTotalPages = tot
                                }
                            )
                            ArtifactViewerKind.MARKDOWN, ArtifactViewerKind.WORD -> ArtifactMarkdownOrTextBodyView(
                                content = effectiveTextContent,
                                showSource = showSourceMode,
                                wrapLines = wrapLines,
                                showLineNumbers = showLineNumbers
                            )
                            ArtifactViewerKind.CODE -> ArtifactMarkdownOrTextBodyView(
                                content = effectiveTextContent,
                                showSource = true,
                                wrapLines = wrapLines,
                                showLineNumbers = showLineNumbers
                            )
                            ArtifactViewerKind.TABLE -> ArtifactTableBodyView(
                                sheets = typedPreview?.sheets.orEmpty(),
                                selectedSheetName = selectedSheetName,
                                headers = tableHeaders,
                                rows = tableRows,
                                totalRows = typedPreview?.totalRows,
                                hasMoreRows = tableHasMore,
                                isLoadingMoreRows = tableIsLoadingMore,
                                freezeHeader = freezeHeader,
                                showSearch = showTableSearch,
                                searchQuery = tableSearchQuery,
                                onSearchQueryChange = { tableSearchQuery = it },
                                onCloseSearch = {
                                    showTableSearch = false
                                    tableSearchQuery = ""
                                },
                                onSelectSheet = { sheetName ->
                                    selectedSheetName = sheetName
                                    val artId = target.artifactId ?: return@ArtifactTableBodyView
                                    scope.launch {
                                        val res = artifactRepository?.fetchArtifactTypedPreview(
                                            artifactId = artId,
                                            threadId = target.threadId,
                                            sheetName = sheetName,
                                            offset = 0,
                                            limit = 200
                                        )
                                        if (res is AgentApiResult.Success) {
                                            typedPreview = res.data
                                            tableHeaders = res.data.headers
                                            tableRows = res.data.rows
                                            tableHasMore = res.data.hasMore
                                        }
                                    }
                                },
                                onLoadMoreRows = {
                                    val artId = target.artifactId ?: return@ArtifactTableBodyView
                                    if (tableIsLoadingMore) return@ArtifactTableBodyView
                                    tableIsLoadingMore = true
                                    scope.launch {
                                        val res = artifactRepository?.fetchArtifactTypedPreview(
                                            artifactId = artId,
                                            threadId = target.threadId,
                                            sheetName = selectedSheetName,
                                            offset = tableRows.size,
                                            limit = 200
                                        )
                                        if (res is AgentApiResult.Success) {
                                            tableRows = tableRows + res.data.rows
                                            tableHasMore = res.data.hasMore
                                        }
                                        tableIsLoadingMore = false
                                    }
                                }
                            )
                            ArtifactViewerKind.SLIDES -> ArtifactSlidesBodyView(
                                slides = typedPreview?.slides.orEmpty(),
                                onSlideStatsChanged = { cur, tot ->
                                    slideCurrent = cur
                                    slideTotal = tot
                                }
                            )
                            ArtifactViewerKind.WEBSITE -> {
                                if (websiteViewSource) {
                                    ArtifactMarkdownOrTextBodyView(
                                        content = effectiveTextContent.ifBlank { "Source not available for this website preview." },
                                        showSource = true,
                                        wrapLines = wrapLines,
                                        showLineNumbers = showLineNumbers
                                    )
                                } else {
                                    ArtifactSandboxedWebsiteBodyView(
                                        previewUrl = typedPreview?.previewUrl ?: target.previewUrl,
                                        viewport = websiteViewport,
                                        reloadNonce = websiteReloadNonce
                                    )
                                }
                            }
                            ArtifactViewerKind.IMAGE -> ArtifactImageBodyView(
                                imageUrl = typedPreview?.previewUrl ?: target.previewUrl ?: target.downloadUrl,
                                imageBytes = rawBytes
                            )
                        }
                    }
                }
            }

            // Spec v1.2 §6.3: Bottom-right floating pencil button = "Ask AI to change this"
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .size(56.dp)
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(AgentColors.Surface1)
                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) {
                        val docRef = target.copy(title = currentTitle).toDocumentReference()
                        onDismiss()
                        onAskAiToChange(docRef)
                    }
                    .semantics { contentDescription = "Ask AI to change this" }
                    .testTag("artifact_viewer_ask_ai_fab"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = AgentColors.Text,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    if (showRenameDialog && !target.artifactId.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = AgentColors.Surface1,
            title = { Text("Rename artifact", color = AgentColors.Text, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it.take(120) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AgentColors.Text,
                        unfocusedTextColor = AgentColors.Text,
                        focusedBorderColor = AgentColors.Text,
                        unfocusedBorderColor = AgentColors.ComposerBorder
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameInput.trim().isNotEmpty(),
                    onClick = {
                        val trimmed = renameInput.trim()
                        currentTitle = trimmed
                        showRenameDialog = false
                        onRenameArtifact?.invoke(target.artifactId, trimmed)
                    }
                ) {
                    Text("Save", color = AgentColors.Text, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = AgentColors.Muted)
                }
            }
        )
    }

    if (showDetailsDialog) {
        AlertDialog(
            onDismissRequest = { showDetailsDialog = false },
            containerColor = AgentColors.Surface1,
            title = { Text("Details", color = AgentColors.Text, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Title: $currentTitle", color = AgentColors.Text, fontSize = 14.sp)
                    (typedPreview?.fileName ?: target.fileName)?.let {
                        Text("File: $it", color = AgentColors.Muted, fontSize = 13.5.sp)
                    }
                    (typedPreview?.mimeType ?: target.mimeType)?.let {
                        Text("Type: $it", color = AgentColors.Muted, fontSize = 13.5.sp)
                    }
                    (typedPreview?.byteSize ?: target.sizeBytes)?.takeIf { it > 0L }?.let { bytes ->
                        Text("Size: ${formatArtifactByteSize(bytes)}", color = AgentColors.Muted, fontSize = 13.5.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetailsDialog = false }) {
                    Text("Close", color = AgentColors.Text)
                }
            }
        )
    }

    if (showDeleteConfirm && !target.artifactId.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = AgentColors.Surface1,
            title = { Text("Delete from library?", color = AgentColors.Text, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "This removes \"$currentTitle\" from your saved library.",
                    color = AgentColors.Muted,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteArtifact?.invoke(target.artifactId)
                        onDismiss()
                    }
                ) {
                    Text("Delete", color = AgentColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = AgentColors.Muted)
                }
            }
        )
    }
}

@Composable
private fun ViewerIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = AgentColors.Text, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ViewerCompactPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) AgentColors.Text else AgentColors.Surface1)
            .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) AgentColors.InvertedText else AgentColors.Text
        )
    }
}

@Composable
private fun ViewerMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                fontFamily = AgentInterFontFamily,
                fontSize = 14.5.sp,
                color = AgentColors.Text
            )
        },
        onClick = onClick
    )
}

private fun buildCsvFromTable(headers: List<String>, rows: List<List<String>>): String {
    fun escapeCell(s: String): String {
        val needsQuotes = s.contains(',') || s.contains('"') || s.contains('\n')
        val escaped = s.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }
    return buildString {
        if (headers.isNotEmpty()) {
            appendLine(headers.joinToString(",") { escapeCell(it) })
        }
        rows.forEach { row ->
            appendLine(row.joinToString(",") { escapeCell(it) })
        }
    }
}

private fun renderPlainTextToPdfBytes(title: String, body: String): ByteArray {
    val doc = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 44f
    val lineHeight = 16f
    val paint = Paint().apply {
        color = android.graphics.Color.BLACK
        textSize = 11f
        isAntiAlias = true
    }
    val titlePaint = Paint(paint).apply {
        textSize = 16f
        isFakeBoldText = true
    }
    val lines = mutableListOf<String>()
    body.split('\n').forEach { rawLine ->
        if (rawLine.length <= 78) {
            lines.add(rawLine)
        } else {
            var idx = 0
            while (idx < rawLine.length) {
                lines.add(rawLine.substring(idx, (idx + 78).coerceAtMost(rawLine.length)))
                idx += 78
            }
        }
    }

    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
    var canvas = page.canvas
    var y = margin + 16f
    canvas.drawText(title.take(64), margin, y, titlePaint)
    y += 28f

    for (line in lines) {
        if (y > pageHeight - margin) {
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            y = margin + 14f
        }
        canvas.drawText(line, margin, y, paint)
        y += lineHeight
    }
    doc.finishPage(page)

    return ByteArrayOutputStream().use { out ->
        doc.writeTo(out)
        doc.close()
        out.toByteArray()
    }
}
