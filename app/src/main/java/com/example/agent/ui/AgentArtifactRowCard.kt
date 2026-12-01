package com.example.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// Compact artifact card: icon tile, title, "Document · PDF", small download button.
// Tapping the card opens the full preview; the button saves the file.
// ============================================================================

internal data class ArtifactVisual(val kindLabel: String, val tint: Color, val isWebsite: Boolean = false)

internal fun artifactVisualFor(format: String): ArtifactVisual {
    return when (format.trim().uppercase()) {
        "PDF" -> ArtifactVisual("Document", Color(0xFF4C8DFF))
        "DOCX", "DOC", "RTF", "ODT" -> ArtifactVisual("Document", Color(0xFF4C8DFF))
        "XLSX", "XLS", "CSV", "TSV" -> ArtifactVisual("Spreadsheet", Color(0xFF2FC58B))
        "PPTX", "PPT" -> ArtifactVisual("Presentation", Color(0xFFE7A93B))
        "MD", "TXT" -> ArtifactVisual("Text", Color(0xFF9A9AA2))
        "JSON", "YAML", "XML" -> ArtifactVisual("Data", Color(0xFF8B6CF0))
        "HTML", "CSS", "JS", "TS", "KT", "PY", "SQL" -> ArtifactVisual("Code", Color(0xFF8B6CF0))
        "ZIP" -> ArtifactVisual("Archive", Color(0xFF9A9AA2))
        "WEBSITE" -> ArtifactVisual("Website", Color(0xFF2FC58B), isWebsite = true)
        else -> ArtifactVisual("File", Color(0xFF9A9AA2))
    }
}

/** "Document · PDF · 245 KB" (or "Archive · ZIP"). */
internal fun artifactSubtitle(format: String, sizeText: String?): String {
    val visual = artifactVisualFor(format)
    val upper = format.trim().uppercase()
    return buildList {
        if (upper == "ZIP") add("ZIP") else {
            add(visual.kindLabel)
            if (upper != "WEBSITE" && upper != "FILE" && upper.isNotBlank()) add(upper)
        }
        if (!sizeText.isNullOrBlank()) add(sizeText)
    }.joinToString(" · ")
}

@Composable
internal fun AgentArtifactRowCard(
    rootTag: String,
    openTag: String,
    downloadTag: String,
    preparingTag: String,
    title: String,
    format: String,
    sizeText: String?,
    extraInfo: String? = null,
    statusMessage: String? = null,
    isPreparing: Boolean = false,
    isBusy: Boolean = false,
    onOpen: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null
) {
    val visual = artifactVisualFor(format)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface2, shape)
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(12.dp)
            .testTag(rootTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(visual.tint.copy(alpha = 0.16f))
                .border(1.dp, visual.tint.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (visual.isWebsite) {
                Text(
                    text = "</>",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = visual.tint
                )
            } else {
                AgentStrokeGlyph(
                    type = AgentGlyphType.FILE,
                    modifier = Modifier.size(20.dp),
                    color = visual.tint
                )
            }
        }

        Column(modifier = Modifier.weight(1f).testTag(openTag)) {
            Text(
                text = title,
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = listOfNotNull(
                artifactSubtitle(format, sizeText).takeIf { it.isNotBlank() },
                extraInfo?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 11.sp,
                    color = AgentColors.Positive,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        when {
            isPreparing -> Text(
                text = "Preparing…",
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag(preparingTag)
            )
            onDownload != null -> Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .clickable(enabled = !isBusy, onClick = onDownload)
                    .testTag(downloadTag),
                contentAlignment = Alignment.Center
            ) {
                AgentDownloadGlyph(
                    modifier = Modifier.size(18.dp),
                    color = if (isBusy) AgentColors.Muted else AgentColors.Text
                )
            }
        }
    }
}

/** Arrow pointing down into a tray. */
@Composable
internal fun AgentDownloadGlyph(modifier: Modifier = Modifier, color: Color = AgentColors.Text) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val cx = w / 2f
        drawLine(color = color, start = Offset(cx, h * 0.10f), end = Offset(cx, h * 0.66f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(cx - w * 0.22f, h * 0.46f), end = Offset(cx, h * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(cx + w * 0.22f, h * 0.46f), end = Offset(cx, h * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.18f, h * 0.90f), end = Offset(w * 0.82f, h * 0.90f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
