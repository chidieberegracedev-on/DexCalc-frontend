package com.example.agent.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentAttachmentUploadStatus
import com.example.agent.model.AgentLibraryUploadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// Part B — 4. Compact Composer Attachment Previews (Before Send)
// ============================================================================

/**
 * Compact attachment preview tile for the inline composer strip:
 * - Images: `70.dp` rounded square (`16.dp`) crop-to-fill thumbnail, green (`AgentColors.Positive`)
 *   upload progress overlay, retry tap on failure, visible top-end remove `X`.
 * - Documents: compact `70.dp`-tall chip/card with file-type badge, truncated filename, size,
 *   green progress bar while uploading, retry action on failure, and visible remove `X`.
 * - Tapping an image opens the full-screen zoomable viewer; tapping a document opens it via FileProvider.
 */
@Composable
fun AgentComposerCompactAttachmentTile(
    attachment: AgentAttachment,
    onRemove: () -> Unit,
    onRetryUpload: (() -> Unit)? = null,
    onPreview: (() -> Unit)? = null,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null,
    modifier: Modifier = Modifier
) {
    val status = attachment.parsedUploadStatus
    val isUploading = status == AgentAttachmentUploadStatus.PREPARING ||
        status == AgentAttachmentUploadStatus.UPLOAD_URL_READY ||
        status == AgentAttachmentUploadStatus.UPLOADING ||
        status == AgentAttachmentUploadStatus.COMPLETING
    val isFailed = status == AgentAttachmentUploadStatus.FAILED

    if (attachment.isImage) {
        ComposerCompactImageTile(
            attachment = attachment,
            isUploading = isUploading,
            isFailed = isFailed,
            onRemove = onRemove,
            onRetryUpload = onRetryUpload,
            onPreview = onPreview,
            onResolveFreshUpload = onResolveFreshUpload,
            modifier = modifier
        )
    } else {
        ComposerCompactDocumentTile(
            attachment = attachment,
            isUploading = isUploading,
            isFailed = isFailed,
            onRemove = onRemove,
            onRetryUpload = onRetryUpload,
            onPreview = onPreview,
            modifier = modifier
        )
    }
}

@Composable
private fun ComposerCompactImageTile(
    attachment: AgentAttachment,
    isUploading: Boolean,
    isFailed: Boolean,
    onRemove: () -> Unit,
    onRetryUpload: (() -> Unit)?,
    onPreview: (() -> Unit)?,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tileShape = RoundedCornerShape(16.dp)
    val localBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = attachment.localTempFilePath,
        key2 = attachment.uriString
    ) {
        value = withContext(Dispatchers.IO) {
            loadLocalBitmapForPreview(context, attachment, maxDimPx = 320)?.asImageBitmap()
        }
    }

    var remoteThumbUrl by remember(attachment.id, attachment.effectiveThumbUrl) {
        mutableStateOf(attachment.effectiveThumbUrl)
    }
    var refreshedOnce by remember(attachment.id) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(72.dp)
            .testTag("agent_attachment_card_${attachment.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(tileShape)
                .background(AgentColors.Surface2)
                .border(
                    width = 1.dp,
                    color = if (isFailed) AgentColors.Error else AgentColors.Surface3,
                    shape = tileShape
                )
                .clickable(
                    enabled = (isFailed && onRetryUpload != null) || (!isFailed && onPreview != null),
                    role = Role.Button
                ) {
                    if (isFailed && onRetryUpload != null) {
                        onRetryUpload()
                    } else {
                        onPreview?.invoke()
                    }
                }
                .semantics { contentDescription = "Preview image ${attachment.name}" },
            contentAlignment = Alignment.Center
        ) {
            when {
                localBitmap != null -> {
                    Image(
                        bitmap = localBitmap!!,
                        contentDescription = attachment.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                !remoteThumbUrl.isNullOrBlank() -> {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(remoteThumbUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = attachment.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        loading = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(AgentColors.Surface2),
                                contentAlignment = Alignment.Center
                            ) {
                                AgentStrokeGlyph(
                                    type = AgentGlyphType.PHOTO,
                                    modifier = Modifier.size(20.dp),
                                    color = AgentColors.Muted
                                )
                            }
                        },
                        error = {
                            LaunchedEffect(attachment.id, refreshedOnce) {
                                val uid = attachment.effectiveUploadId
                                if (!refreshedOnce && !uid.isNullOrBlank() && onResolveFreshUpload != null) {
                                    refreshedOnce = true
                                    val fresh = onResolveFreshUpload(uid)
                                    val next = fresh?.thumbUrl?.takeIf { it.isNotBlank() }
                                        ?: fresh?.downloadUrl?.takeIf { it.isNotBlank() }
                                    if (!next.isNullOrBlank() && next != remoteThumbUrl) {
                                        remoteThumbUrl = next
                                    }
                                }
                            }
                            AgentStrokeGlyph(
                                type = AgentGlyphType.PHOTO,
                                modifier = Modifier.size(22.dp),
                                color = AgentColors.Muted
                            )
                        }
                    )
                }

                else -> {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.PHOTO,
                        modifier = Modifier.size(22.dp),
                        color = AgentColors.Muted
                    )
                }
            }

            // DexCalc green upload progress overlay (NEVER orange)
            if (isUploading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .testTag("agent_attachment_progress_${attachment.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    val progress = attachment.uploadProgress.coerceIn(0f, 1f)
                    if (progress > 0.02f && progress < 0.99f) {
                        CircularProgressIndicator(
                            progress = { progress },
                            color = AgentColors.Positive,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        CircularProgressIndicator(
                            color = AgentColors.Positive,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            // Failed state overlay with Retry affordance
            if (isFailed) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(4.dp)
                        .testTag("agent_attachment_retry_${attachment.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.REFRESH,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Error
                    )
                    Text(
                        text = "Retry",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Visible top-end remove X button
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable(role = Role.Button, onClick = onRemove)
                .testTag("agent_attachment_remove_${attachment.id}")
                .semantics { contentDescription = "Remove ${attachment.name}" },
            contentAlignment = Alignment.Center
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.CLOSE,
                modifier = Modifier.size(11.dp),
                color = Color.White,
                strokeWidthDp = 2.2.dp
            )
        }
    }
}

@Composable
private fun ComposerCompactDocumentTile(
    attachment: AgentAttachment,
    isUploading: Boolean,
    isFailed: Boolean,
    onRemove: () -> Unit,
    onRetryUpload: (() -> Unit)?,
    onPreview: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tileShape = RoundedCornerShape(16.dp)
    val badge = formatPartBFileTypeBadge(attachment.name, attachment.mimeType)
    val sizeText = formatPartBFileSize(attachment.sizeBytes)

    Box(
        modifier = modifier
            .height(72.dp)
            .widthIn(min = 156.dp, max = 216.dp)
            .clip(tileShape)
            .background(AgentColors.Surface2)
            .border(
                width = 1.dp,
                color = if (isFailed) AgentColors.Error else AgentColors.Surface3,
                shape = tileShape
            )
            .clickable(
                enabled = (isFailed && onRetryUpload != null) || (!isFailed && onPreview != null),
                role = Role.Button
            ) {
                if (isFailed && onRetryUpload != null) {
                    onRetryUpload()
                } else {
                    onPreview?.invoke()
                }
            }
            .padding(start = 10.dp, end = 28.dp, top = 8.dp, bottom = 8.dp)
            .testTag("agent_attachment_card_${attachment.id}")
            .semantics { contentDescription = "Document ${attachment.name}" }
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AgentColors.Surface3),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge.take(4),
                    fontFamily = AgentInterFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFailed) AgentColors.Error else AgentColors.Text,
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = attachment.name,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                when {
                    isUploading -> {
                        val progress = attachment.uploadProgress.coerceIn(0f, 1f)
                        if (progress > 0.02f && progress < 0.99f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = AgentColors.Positive,
                                trackColor = AgentColors.Surface3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .testTag("agent_attachment_progress_${attachment.id}")
                            )
                        } else {
                            LinearProgressIndicator(
                                color = AgentColors.Positive,
                                trackColor = AgentColors.Surface3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .testTag("agent_attachment_progress_${attachment.id}")
                            )
                        }
                    }

                    isFailed -> {
                        Text(
                            text = "Upload failed · Retry",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("agent_attachment_retry_${attachment.id}")
                        )
                    }

                    else -> {
                        Text(
                            text = if (sizeText.isNotBlank()) "$badge · $sizeText" else badge,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Top-end remove X
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 22.dp, y = (-2).dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(AgentColors.Surface3)
                .clickable(role = Role.Button, onClick = onRemove)
                .testTag("agent_attachment_remove_${attachment.id}")
                .semantics { contentDescription = "Remove ${attachment.name}" },
            contentAlignment = Alignment.Center
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.CLOSE,
                modifier = Modifier.size(11.dp),
                color = AgentColors.Text,
                strokeWidthDp = 2.2.dp
            )
        }
    }
}

// ============================================================================
// Part B — 5. Conversation Thread Attachment Previews (After Send & History)
// ============================================================================

/**
 * Renders attachments associated with a sent user message in the conversation thread:
 * - Separates photos and documents cleanly (mixed attachments keep photos grouped and documents
 *   as readable compact cards below — never flattened into a fake collage).
 * - Single image: right-aligned rounded bubble (`<= 220.dp` wide), clean crop, tap to zoom.
 * - Multiple images: individual tappable thumbnails in a compact grid:
 *   - 2..4 images -> 2 columns
 *   - 5..8 images -> 3 columns
 * - Documents: compact document card showing file-type badge, truncated filename, size/type,
 *   tappable to open via FileProvider / Android system viewer.
 */
@Composable
fun AgentThreadAttachmentsGroup(
    messageId: String,
    attachments: List<AgentAttachment>,
    onPreviewImage: (AgentAttachment) -> Unit,
    onPreviewDocument: (AgentAttachment) -> Unit,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null,
    modifier: Modifier = Modifier
) {
    if (attachments.isEmpty()) return

    val photoAttachments = remember(attachments) { attachments.filter { it.isImage } }
    val docAttachments = remember(attachments) { attachments.filterNot { it.isImage } }

    Column(
        modifier = modifier
            .testTag("agent_user_bubble_attachments_$messageId"),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (photoAttachments.size == 1) {
            val single = photoAttachments.first()
            ThreadPhotoTile(
                attachment = single,
                onClick = { onPreviewImage(single) },
                onResolveFreshUpload = onResolveFreshUpload,
                preserveNaturalAspectRatio = true,
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 240.dp)
                    .heightIn(min = 100.dp, max = 280.dp)
                    .testTag("agent_thread_single_image_${single.id}"),
                cornerRadius = 20.dp
            )
        } else if (photoAttachments.size > 1) {
            val columns = if (photoAttachments.size <= 4) 2 else 3
            val gridTag = if (columns == 2) {
                "agent_thread_image_grid_2col"
            } else {
                "agent_thread_image_grid_3col"
            }
            val rows = remember(photoAttachments, columns) { photoAttachments.chunked(columns) }
            Column(
                modifier = Modifier
                    .widthIn(max = 256.dp)
                    .testTag(gridTag),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEach { photo ->
                            ThreadPhotoTile(
                                attachment = photo,
                                onClick = { onPreviewImage(photo) },
                                onResolveFreshUpload = onResolveFreshUpload,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .testTag("agent_thread_image_tile_${photo.id}"),
                                cornerRadius = 14.dp
                            )
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (docAttachments.isNotEmpty()) {
            Column(
                modifier = Modifier.widthIn(max = 264.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                docAttachments.forEach { doc ->
                    ThreadDocumentCard(
                        attachment = doc,
                        onClick = { onPreviewDocument(doc) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreadPhotoTile(
    attachment: AgentAttachment,
    onClick: () -> Unit,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)?,
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 16.dp,
    preserveNaturalAspectRatio: Boolean = false
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val localBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = attachment.localTempFilePath,
        key2 = attachment.uriString
    ) {
        value = withContext(Dispatchers.IO) {
            loadLocalBitmapForPreview(context, attachment, maxDimPx = 640)?.asImageBitmap()
        }
    }

    var remoteUrl by remember(attachment.id, attachment.effectiveThumbUrl, attachment.effectivePreviewUrl) {
        mutableStateOf(attachment.effectiveThumbUrl ?: attachment.effectivePreviewUrl)
    }
    var refreshedOnce by remember(attachment.id) { mutableStateOf(false) }
    var detectedAspectRatio by remember(attachment.id) { mutableStateOf<Float?>(null) }

    val effectiveAspectRatio = remember(localBitmap, detectedAspectRatio) {
        val localRatio = localBitmap?.let { bmp ->
            if (bmp.width > 0 && bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else null
        }
        (localRatio ?: detectedAspectRatio)?.coerceIn(0.45f, 2.4f)
    }

    // Lazily fetch a fresh signed URL for historical attachments that only persisted uploadId
    LaunchedEffect(attachment.id, localBitmap, remoteUrl) {
        val uid = attachment.effectiveUploadId
        if (localBitmap == null && remoteUrl.isNullOrBlank() && !uid.isNullOrBlank() && !refreshedOnce && onResolveFreshUpload != null) {
            refreshedOnce = true
            val fresh = onResolveFreshUpload(uid)
            val next = fresh?.thumbUrl?.takeIf { it.isNotBlank() }
                ?: fresh?.downloadUrl?.takeIf { it.isNotBlank() }
            if (!next.isNullOrBlank()) {
                remoteUrl = next
            }
        }
    }

    val containerModifier = if (preserveNaturalAspectRatio) {
        val ratio = effectiveAspectRatio ?: (4f / 3f)
        modifier.aspectRatio(ratio)
    } else {
        modifier
    }

    Box(
        modifier = containerModifier
            .clip(shape)
            .background(AgentColors.Surface2)
            .border(1.dp, AgentColors.ComposerBorder, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Open image ${attachment.name}" },
        contentAlignment = Alignment.Center
    ) {
        when {
            localBitmap != null -> {
                Image(
                    bitmap = localBitmap!!,
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            !remoteUrl.isNullOrBlank() -> {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(remoteUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val w = state.result.drawable.intrinsicWidth
                        val h = state.result.drawable.intrinsicHeight
                        if (w > 0 && h > 0) {
                            detectedAspectRatio = w.toFloat() / h.toFloat()
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AgentColors.Surface2),
                            contentAlignment = Alignment.Center
                        ) {
                            AgentStrokeGlyph(
                                type = AgentGlyphType.PHOTO,
                                modifier = Modifier.size(22.dp),
                                color = AgentColors.Muted
                            )
                        }
                    },
                    error = {
                        LaunchedEffect(attachment.id, refreshedOnce) {
                            val uid = attachment.effectiveUploadId
                            if (!refreshedOnce && !uid.isNullOrBlank() && onResolveFreshUpload != null) {
                                refreshedOnce = true
                                val fresh = onResolveFreshUpload(uid)
                                val next = fresh?.thumbUrl?.takeIf { it.isNotBlank() }
                                    ?: fresh?.downloadUrl?.takeIf { it.isNotBlank() }
                                if (!next.isNullOrBlank() && next != remoteUrl) {
                                    remoteUrl = next
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AgentColors.Surface2)
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                        ) {
                            AgentStrokeGlyph(
                                type = AgentGlyphType.PHOTO,
                                modifier = Modifier.size(22.dp),
                                color = AgentColors.Muted
                            )
                            Text(
                                text = attachment.name,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 12.sp,
                                color = AgentColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.PHOTO,
                        modifier = Modifier.size(22.dp),
                        color = AgentColors.Muted
                    )
                    Text(
                        text = attachment.name,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreadDocumentCard(
    attachment: AgentAttachment,
    onClick: () -> Unit
) {
    val badge = formatPartBFileTypeBadge(attachment.name, attachment.mimeType)
    val sizeText = formatPartBFileSize(attachment.sizeBytes)
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("agent_thread_doc_card_${attachment.id}")
            .semantics { contentDescription = "Open document ${attachment.name}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AgentColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badge.take(4),
                fontFamily = AgentInterFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = AgentColors.Text,
                maxLines = 1
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = attachment.name,
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (sizeText.isNotBlank()) "$badge · $sizeText" else badge,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                color = AgentColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        AgentStrokeGlyph(
            type = AgentGlyphType.CHEVRON_RIGHT,
            modifier = Modifier.size(16.dp),
            color = AgentColors.Muted
        )
    }
}
