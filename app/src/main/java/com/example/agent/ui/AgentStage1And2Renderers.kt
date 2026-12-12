package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.AlarmClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.agent.model.*
import com.example.ui.navigation.NavRoutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================================
// Stage 1: Bundled Local Inter Typography (Weights 400, 500, 600, 700)
// ============================================================================

val AgentInterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

// ============================================================================
// Stage 1 & Stage 2 Sealed Block Resolution Registry
// ============================================================================

/**
 * Deterministic sealed mapping from [AgentUiBlock] wire types to single canonical native renderers.
 * Preserves v1.0 compatibility while supporting all Stage 1 and Stage 2 output expansion blocks
 * and graceful `fallbackText` handling for unknown future types.
 */
sealed class ResolvedAgentUiBlock(val block: AgentUiBlock) {
    // Stage 1 Core Renderers
    class Heading(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
    class Paragraph(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
    class ListBlock(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
    class Table(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
    class Code(block: AgentUiBlock, val data: AgentCodeBlockData) : ResolvedAgentUiBlock(block)
    class Citation(block: AgentUiBlock, val data: AgentCitationData) : ResolvedAgentUiBlock(block)
    class Metrics(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
    class Chart(block: AgentUiBlock, val spec: AgentChartSpec) : ResolvedAgentUiBlock(block)
    class Diagram(block: AgentUiBlock, val data: AgentDiagramData) : ResolvedAgentUiBlock(block)
    class SvgIllustration(block: AgentUiBlock, val data: AgentSvgIllustrationData) : ResolvedAgentUiBlock(block)
    class HtmlCard(block: AgentUiBlock, val data: AgentHtmlCardData) : ResolvedAgentUiBlock(block)
    class MediaList(block: AgentUiBlock, val data: AgentMediaListData) : ResolvedAgentUiBlock(block)

    // Stage 2 Interactive & Rich Native Cards
    class Options(block: AgentUiBlock, val data: AgentOptionsCardData) : ResolvedAgentUiBlock(block)
    class Draft(block: AgentUiBlock, val data: AgentDraftCardData) : ResolvedAgentUiBlock(block)
    class Checklist(block: AgentUiBlock, val data: AgentChecklistData) : ResolvedAgentUiBlock(block)
    class Recipe(block: AgentUiBlock, val data: AgentRecipeCardData) : ResolvedAgentUiBlock(block)
    class MapCard(block: AgentUiBlock, val data: AgentMapCardData) : ResolvedAgentUiBlock(block)
    class ImageGallery(block: AgentUiBlock, val data: AgentImagesCardData) : ResolvedAgentUiBlock(block)
    class Sports(block: AgentUiBlock, val data: AgentSportsCardData) : ResolvedAgentUiBlock(block)
    class Election(block: AgentUiBlock, val data: AgentElectionCardData) : ResolvedAgentUiBlock(block)
    class Connector(block: AgentUiBlock, val data: AgentConnectorCardData) : ResolvedAgentUiBlock(block)

    // V2 Renderer Expansion Blocks (Interactive Calculators, Website Preview, Downloads & Bundles)
    class InteractiveCalculator(block: AgentUiBlock, val data: AgentInteractiveCalculatorData) : ResolvedAgentUiBlock(block)
    class Website(block: AgentUiBlock, val data: AgentWebsiteBlockData) : ResolvedAgentUiBlock(block)
    class Download(block: AgentUiBlock, val data: AgentDownloadBlockData) : ResolvedAgentUiBlock(block)
    class Bundle(block: AgentUiBlock, val data: AgentBundleBlockData) : ResolvedAgentUiBlock(block)

    // Existing v1.0 DexCalc Native Cards
    class Calculation(block: AgentUiBlock, val data: AgentCalculationCardData) : ResolvedAgentUiBlock(block)
    class PlanPreview(block: AgentUiBlock, val data: AgentPlanPreviewData) : ResolvedAgentUiBlock(block)
    class SchedulePreview(block: AgentUiBlock, val schedules: List<AgentSchedulePreviewData>) : ResolvedAgentUiBlock(block)
    class DocumentSummary(block: AgentUiBlock, val data: AgentDocumentSummaryData) : ResolvedAgentUiBlock(block)
    class DocumentReference(block: AgentUiBlock, val data: AgentDocumentReferenceData) : ResolvedAgentUiBlock(block)
    class CopyCard(block: AgentUiBlock, val data: AgentCopyCardData) : ResolvedAgentUiBlock(block)
    class PartialResult(block: AgentUiBlock, val data: AgentPartialResultData) : ResolvedAgentUiBlock(block)
    class ErrorCard(block: AgentUiBlock, val data: AgentErrorCardData) : ResolvedAgentUiBlock(block)
    class ActionButtons(block: AgentUiBlock) : ResolvedAgentUiBlock(block)

    // Unknown Block Handling: fallback text if present, otherwise skipped silently
    class UnknownWithFallback(block: AgentUiBlock, val fallbackText: String) : ResolvedAgentUiBlock(block)
    class Ignored(block: AgentUiBlock) : ResolvedAgentUiBlock(block)
}

object AgentBlockRendererRegistry {
    fun resolve(block: AgentUiBlock): ResolvedAgentUiBlock {
        return when (block.type.trim().lowercase()) {
            "heading", "h" -> ResolvedAgentUiBlock.Heading(block)
            "paragraph", "text", "markdown" -> ResolvedAgentUiBlock.Paragraph(block)
            "list" -> ResolvedAgentUiBlock.ListBlock(block)
            "table" -> ResolvedAgentUiBlock.Table(block)
            "code" -> {
                val data = block.effectiveCodeBlock
                if (data != null) ResolvedAgentUiBlock.Code(block, data)
                else fallbackOrIgnore(block)
            }
            "citation", "cite" -> {
                val data = block.effectiveCitation
                if (data != null && (data.text.isNotBlank() || data.sources.isNotEmpty())) {
                    ResolvedAgentUiBlock.Citation(block, data)
                } else {
                    fallbackOrIgnore(block)
                }
            }
            "metrics" -> ResolvedAgentUiBlock.Metrics(block)
            "chart", "line", "bar", "scatter", "area", "donut" -> {
                val spec = block.effectiveChart
                if (spec != null) ResolvedAgentUiBlock.Chart(block, spec)
                else fallbackOrIgnore(block)
            }
            "svg_illustration", "svg", "illustration" -> {
                val data = block.illustration
                if (data != null && data.svg.isNotBlank()) ResolvedAgentUiBlock.SvgIllustration(block, data)
                else fallbackOrIgnore(block)
            }
            "media_list", "image_list" -> {
                val data = block.mediaList
                if (data != null && data.items.any { it.title.isNotBlank() || it.text.isNotBlank() }) ResolvedAgentUiBlock.MediaList(block, data)
                else fallbackOrIgnore(block)
            }
            "html_card", "ui_card" -> {
                val data = block.htmlCard
                if (data != null && data.html.isNotBlank()) ResolvedAgentUiBlock.HtmlCard(block, data)
                else fallbackOrIgnore(block)
            }
            "diagram", "flow", "canvas" -> {
                val data = block.effectiveDiagram
                if (data != null && data.nodes.isNotEmpty()) ResolvedAgentUiBlock.Diagram(block, data)
                else fallbackOrIgnore(block)
            }
            "interactive_calculator", "calc", "calculator_widget", "interactive_widget" -> {
                val data = block.effectiveInteractiveCalculator
                if (data != null) ResolvedAgentUiBlock.InteractiveCalculator(block, data)
                else fallbackOrIgnore(block)
            }
            "website", "website_preview", "web_preview", "site", "html_preview" -> {
                val data = block.effectiveWebsite
                if (data != null) ResolvedAgentUiBlock.Website(block, data)
                else fallbackOrIgnore(block)
            }
            "download", "file", "file_download", "file_artifact" -> {
                val data = block.effectiveDownload
                if (data != null) ResolvedAgentUiBlock.Download(block, data)
                else fallbackOrIgnore(block)
            }
            "bundle", "zip_bundle", "project_bundle" -> {
                val data = block.effectiveBundle
                if (data != null) ResolvedAgentUiBlock.Bundle(block, data)
                else fallbackOrIgnore(block)
            }
            "options", "opts" -> {
                val data = block.effectiveOptions
                if (data != null && data.choices.isNotEmpty()) ResolvedAgentUiBlock.Options(block, data)
                else fallbackOrIgnore(block)
            }
            "draft" -> {
                val data = block.effectiveDraft
                if (data != null && data.variants.isNotEmpty()) ResolvedAgentUiBlock.Draft(block, data)
                else fallbackOrIgnore(block)
            }
            "checklist", "check" -> {
                val data = block.effectiveChecklist
                if (data != null) ResolvedAgentUiBlock.Checklist(block, data)
                else fallbackOrIgnore(block)
            }
            "recipe" -> {
                val data = block.effectiveRecipe
                if (data != null) ResolvedAgentUiBlock.Recipe(block, data)
                else fallbackOrIgnore(block)
            }
            "map" -> {
                val data = block.effectiveMap
                if (data != null) ResolvedAgentUiBlock.MapCard(block, data)
                else fallbackOrIgnore(block)
            }
            "images", "imgs" -> {
                val data = block.effectiveImageGallery
                if (data != null && data.images.isNotEmpty()) ResolvedAgentUiBlock.ImageGallery(block, data)
                else fallbackOrIgnore(block)
            }
            "sports", "score" -> {
                val data = block.effectiveSports ?: AgentSportsCardData(
                    league = block.effectiveTitle ?: "Sports",
                    providerConnected = false
                )
                ResolvedAgentUiBlock.Sports(block, data)
            }
            "election", "elect" -> {
                val data = block.effectiveElection ?: AgentElectionCardData(
                    race = block.effectiveTitle ?: "Election results",
                    asOf = block.subtitle ?: "Live feed unavailable",
                    providerConnected = false
                )
                ResolvedAgentUiBlock.Election(block, data)
            }
            "connector", "conn" -> {
                val data = block.effectiveConnector
                if (data != null && data.options.isNotEmpty()) ResolvedAgentUiBlock.Connector(block, data)
                else fallbackOrIgnore(block)
            }
            "calculation_card" -> {
                val data = block.effectiveCalculation
                if (data != null) ResolvedAgentUiBlock.Calculation(block, data)
                else fallbackOrIgnore(block)
            }
            "plan_preview", "plan" -> {
                val data = block.effectivePlan
                if (data != null) ResolvedAgentUiBlock.PlanPreview(block, data)
                else fallbackOrIgnore(block)
            }
            "schedule_preview", "schedule", "sched" -> {
                val schedules = block.effectiveSchedules
                if (schedules.isNotEmpty()) ResolvedAgentUiBlock.SchedulePreview(block, schedules)
                else fallbackOrIgnore(block)
            }
            "document_summary" -> {
                val data = block.effectiveDocument
                if (data != null) ResolvedAgentUiBlock.DocumentSummary(block, data)
                else fallbackOrIgnore(block)
            }
            "document_reference", "doc_reference", "doc_ref", "file_reference" -> {
                val data = block.effectiveDocumentReference
                if (data != null) ResolvedAgentUiBlock.DocumentReference(block, data)
                else fallbackOrIgnore(block)
            }
            "copy_card", "copy" -> {
                val data = block.effectiveCopy
                if (data != null) ResolvedAgentUiBlock.CopyCard(block, data)
                else fallbackOrIgnore(block)
            }
            "partial_result", "partial", "warning" -> {
                val data = block.effectivePartial
                if (data != null) ResolvedAgentUiBlock.PartialResult(block, data)
                else fallbackOrIgnore(block)
            }
            "error_card", "error" -> {
                val data = block.effectiveError
                if (data != null) ResolvedAgentUiBlock.ErrorCard(block, data)
                else fallbackOrIgnore(block)
            }
            "action_buttons" -> ResolvedAgentUiBlock.ActionButtons(block)
            // Security rule: never render an approval card from model-generated block JSON
            "approval", "approval_card", "appr" -> ResolvedAgentUiBlock.Ignored(block)
            else -> fallbackOrIgnore(block)
        }
    }

    private fun fallbackOrIgnore(block: AgentUiBlock): ResolvedAgentUiBlock {
        val fb = block.effectiveFallbackText
        return if (!fb.isNullOrBlank()) {
            ResolvedAgentUiBlock.UnknownWithFallback(block, fb)
        } else {
            ResolvedAgentUiBlock.Ignored(block)
        }
    }
}

// ============================================================================
// Stage 1: Rich Inline Markdown Parser (**bold**, *italic*, `code`, [label](url))
// ============================================================================

internal fun parseRichMarkdown(
    text: String,
    boldColor: Color = AgentColors.Text,
    codeBgColor: Color = AgentColors.Surface2,
    codeTextColor: Color = AgentColors.Text,
    linkColor: Color = AgentColors.Positive
): AnnotatedString = parseRichInlineMarkdown(
    text = text,
    boldColor = boldColor,
    codeBgColor = codeBgColor,
    codeTextColor = codeTextColor,
    linkColor = linkColor
)

/**
 * Validates that a URL is an explicit, well-formed `https://` web URL.
 * Rejects `javascript:`, `file:`, `intent:`, `content:`, or arbitrary navigation strings.
 */
internal fun isTrustedHttpsUrl(rawUrl: String?): Boolean {
    val clean = rawUrl?.trim() ?: return false
    if (!clean.startsWith("https://", ignoreCase = true)) return false
    return runCatching {
        val uri = Uri.parse(clean)
        val host = uri.host
        uri.scheme.equals("https", ignoreCase = true) && !host.isNullOrBlank() && host.contains('.')
    }.getOrDefault(false)
}

internal fun openValidatedHttpsUrl(context: Context, rawUrl: String?): Boolean {
    if (!isTrustedHttpsUrl(rawUrl)) return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl!!.trim())).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pm = context.packageManager
        if (pm != null && intent.resolveActivity(pm) != null) {
            context.startActivity(intent)
            true
        } else {
            context.startActivity(intent)
            true
        }
    }.getOrDefault(false)
}

// ============================================================================
// Stage 1: Unknown Block Fallback Renderer
// ============================================================================

@Composable
fun AgentUnknownBlockFallbackView(
    blockId: String,
    fallbackText: String
) {
    if (fallbackText.isBlank()) return
    Text(
        text = fallbackText,
        fontFamily = AgentInterFontFamily,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        color = AgentColors.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_fallback_$blockId")
    )
}

// ============================================================================
// Stage 1: Code Block Renderer (Monospace code + Inter label + Real Clipboard Copy)
// ============================================================================

/**
 * 5. `code` -> [AgentCodeBlock]
 * - Displays language / filename header in Inter and code body in safely escaped monospace text.
 * - Never executes generated JavaScript, HTML, or other code.
 * - Copy button copies the exact visible code content to [ClipboardManager] and provides genuine feedback.
 */
@Composable
fun AgentCodeBlock(
    blockId: String,
    codeData: AgentCodeBlockData
) {
    AgentSyntaxCodeBlock(
        blockId = blockId,
        codeData = codeData
    )
}

// ============================================================================
// Stage 1: Citation / Source Line Renderer
// ============================================================================

/** Sources live in the footer chip + bottom sheet; the inline strip stays available behind this switch. */
private const val SHOW_INLINE_SOURCE_STRIP = false

/**
 * 6. `citation` / `cite` -> [AgentCitationBlock]
 * Preserves source title/label and opens only validated `https://` URLs.
 */
@Composable
fun AgentCitationBlock(
    blockId: String,
    citation: AgentCitationData
) {
    if (!SHOW_INLINE_SOURCE_STRIP && citation.text.isBlank()) return
    val context = LocalContext.current
    var urlNotice by remember(blockId) { mutableStateOf<String?>(null) }
    var activeSourcePreview by remember(blockId) { mutableStateOf<AgentSourceLinkPreview?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_citation_$blockId"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (citation.text.isNotBlank()) {
            Text(
                text = parseRichMarkdown(citation.text, boldColor = AgentColors.SubtleText),
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = AgentColors.Muted
            )
        }

        // Sources are shown once, in the compact "N sources" chip beneath the reply (AgentSourcesChip).
        if (SHOW_INLINE_SOURCE_STRIP && citation.sources.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                citation.sources.forEachIndexed { idx, source ->
                    val isValidUrl = isTrustedHttpsUrl(source.url)
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AgentColors.Surface2)
                            .testTag("agent_citation_source_${blockId}_$idx")
                            .then(
                                if (isValidUrl) {
                                    Modifier.clickable {
                                        val cleanUrl = source.url?.trim().orEmpty()
                                        val resolvedDomain = source.domain?.trim()?.removePrefix("www.")
                                            ?.takeIf { it.isNotBlank() }
                                            ?: runCatching { android.net.Uri.parse(cleanUrl).host?.removePrefix("www.") }.getOrNull()
                                                ?.takeIf { it.isNotBlank() }
                                            ?: cleanUrl
                                        activeSourcePreview = AgentSourceLinkPreview(
                                            url = cleanUrl,
                                            title = source.title.ifBlank { resolvedDomain },
                                            domain = resolvedDomain,
                                            snippet = citation.text.takeIf { it.isNotBlank() }
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val faviconUrl = source.faviconUrl?.takeIf { it.startsWith("https://") }
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(AgentColors.Surface3),
                            contentAlignment = Alignment.Center
                        ) {
                            if (faviconUrl != null) {
                                coil.compose.AsyncImage(
                                    model = faviconUrl,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp).clip(CircleShape)
                                )
                            }
                            if (faviconUrl == null) Text(
                                text = "${idx + 1}",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text
                            )
                        }
                        Text(
                            text = source.title.ifBlank { source.domain ?: "Source ${idx + 1}" },
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isValidUrl) dexCalcLinkGreen() else AgentColors.Muted
                        )
                    }
                }
            }
        }

        val pendingSource = activeSourcePreview
        if (pendingSource != null) {
            AgentSourceLinkSheet(
                source = pendingSource,
                onDismiss = { activeSourcePreview = null },
                onOpenUrl = {
                    activeSourcePreview = null
                    val opened = openValidatedHttpsUrl(context, pendingSource.url)
                    if (!opened) {
                        urlNotice = "Could not open external link on this device."
                    }
                }
            )
        }

        if (!urlNotice.isNullOrBlank()) {
            Text(
                text = urlNotice!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 11.sp,
                color = AgentColors.Muted
            )
        }
    }
}

// ============================================================================
// Stage 1: Diagram / Process Flow Renderer (Structured Validated Nodes & Edges)
// ============================================================================

/**
 * 9. `diagram` / `flow` -> [AgentDiagramBlock]
 * Renders from structured, validated `nodes` and `edges`.
 * Never executes arbitrary scripts or treats untrusted SVG/HTML as native UI.
 * Scrolls horizontally inside its container when nodes exceed narrow phone width.
 */
@Composable
fun AgentDiagramBlock(
    blockId: String,
    diagram: AgentDiagramData
) {
    AgentV2DiagramBlock(
        blockId = blockId,
        diagram = diagram
    )
}

// ============================================================================
// Stage 2: 1. Options Card (`options` / `opts`) — Single, Multi, Rank
// ============================================================================

/**
 * Interactive Options Card (`AgentOptionsCard`).
 * - Supports `single`, `multi`, and `rank` selection modes.
 * - Allows changing selections freely before tapping `Continue`.
 * - Submitting transitions the card to a confirmed `"Got it · ..."` summary and populates/sends
 *   the chosen preference to the conversation callback.
 */
@Composable
fun AgentOptionsCard(
    blockId: String,
    options: AgentOptionsCardData,
    onSelectOptionPrompt: (String) -> Unit
) {
    val mode = options.select.trim().lowercase()
    val selectedChoices = remember(blockId) { mutableStateListOf<String>() }
    var isSubmitted by remember(blockId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_options_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isSubmitted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_options_confirmed_$blockId")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(AgentColors.Positive),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CHECK,
                        modifier = Modifier.size(18.dp),
                        color = AgentColors.InvertedText,
                        strokeWidthDp = 2.4.dp
                    )
                }
                val summary = if (mode == "rank") {
                    selectedChoices.mapIndexed { idx, item -> "${idx + 1}. $item" }.joinToString(", ")
                } else {
                    selectedChoices.joinToString(", ")
                }
                Text(
                    text = "Got it · $summary",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        } else {
            val modeSubtitle = when (mode) {
                "multi" -> "Tappable options · select one or more"
                "rank" -> "Tappable options · tap in order to rank"
                else -> "Tappable options"
            }
            Text(
                text = modeSubtitle,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )

            Text(
                text = options.question,
                fontFamily = AgentInterFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = AgentColors.Text
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                options.choices.chunked(2).forEach { rowChoices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowChoices.forEach { choice ->
                            val isSelected = choice in selectedChoices
                            val rankIndex = if (mode == "rank" && isSelected) {
                                selectedChoices.indexOf(choice) + 1
                            } else {
                                null
                            }

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(if (isSelected) AgentColors.Text else AgentColors.Surface2)
                                    .testTag("agent_option_choice_${blockId}_$choice")
                                    .clickable {
                                        when (mode) {
                                            "single" -> {
                                                if (isSelected) {
                                                    selectedChoices.clear()
                                                } else {
                                                    selectedChoices.clear()
                                                    selectedChoices.add(choice)
                                                }
                                            }
                                            "multi", "rank" -> {
                                                if (isSelected) {
                                                    selectedChoices.remove(choice)
                                                } else {
                                                    selectedChoices.add(choice)
                                                }
                                            }
                                            else -> {
                                                selectedChoices.clear()
                                                selectedChoices.add(choice)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (rankIndex != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(AgentColors.InvertedText),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "$rankIndex",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AgentColors.Text
                                        )
                                    }
                                }
                                Text(
                                    text = choice,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isSelected) AgentColors.InvertedText else AgentColors.Text
                                )
                            }
                        }
                    }
                }
            }

            val canContinue = selectedChoices.isNotEmpty()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        if (canContinue) AgentColors.Text else AgentColors.Text.copy(alpha = 0.35f)
                    )
                    .testTag("agent_options_continue_$blockId")
                    .clickable(enabled = canContinue) {
                        isSubmitted = true
                        val formattedReply = if (mode == "rank") {
                            selectedChoices.mapIndexed { idx, item -> "${idx + 1}. $item" }.joinToString(", ")
                        } else {
                            selectedChoices.joinToString(", ")
                        }
                        onSelectOptionPrompt(formattedReply)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = options.submitLabel.ifBlank { "Continue" },
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.InvertedText
                )
            }
        }
    }
}

// ============================================================================
// Stage 2: 2. Draft Card (`draft`) — Email, Message, Social with Copy & Edit
// ============================================================================

/**
 * Interactive Draft Card (`AgentDraftCard`).
 * - Displays the draft once with optional variant switcher.
 * - Copy and Edit actions operate directly on the actual (and user-edited) draft text.
 */
@Composable
fun AgentDraftCard(
    blockId: String,
    title: String?,
    draft: AgentDraftCardData
) {
    val context = LocalContext.current
    val variants = draft.variants
    if (variants.isEmpty()) return

    var selectedVariantIdx by remember(blockId) { mutableIntStateOf(0) }
    val activeVariant = variants.getOrElse(selectedVariantIdx) { variants.first() }

    val editedSubjects = remember(blockId, variants) {
        mutableStateMapOf<Int, String>().apply {
            variants.forEachIndexed { idx, v -> put(idx, v.subject.orEmpty()) }
        }
    }
    val editedBodies = remember(blockId, variants) {
        mutableStateMapOf<Int, String>().apply {
            variants.forEachIndexed { idx, v -> put(idx, v.body) }
        }
    }

    var isEditing by remember(blockId) { mutableStateOf(false) }
    var isCopied by remember(blockId, selectedVariantIdx) { mutableStateOf(false) }
    var actionNotice by remember(blockId) { mutableStateOf<String?>(null) }

    val currentSubject = editedSubjects[selectedVariantIdx] ?: activeVariant.subject.orEmpty()
    val currentBody = editedBodies[selectedVariantIdx] ?: activeVariant.body
    val isEmail = draft.kind.equals("email", ignoreCase = true) || currentSubject.isNotBlank()

    val kindHeader = title ?: when (draft.kind.lowercase()) {
        "email" -> "Message draft · email"
        "text", "message", "sms" -> "Message draft · text"
        "social", "post" -> "Message draft · social post"
        else -> "Message draft"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_draft_$blockId"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = kindHeader,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )

            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AgentColors.Surface2)
                    .testTag("agent_draft_edit_toggle_$blockId")
                    .clickable {
                        isEditing = !isEditing
                        isCopied = false
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isEditing) "Done" else "Edit",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isEditing) AgentColors.Positive else AgentColors.Text
                )
            }
        }

        if (variants.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                variants.forEachIndexed { idx, v ->
                    val isSelected = idx == selectedVariantIdx
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(if (isSelected) AgentColors.Text else AgentColors.Surface2)
                            .testTag("agent_draft_variant_${blockId}_$idx")
                            .clickable {
                                selectedVariantIdx = idx
                                isCopied = false
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = v.label.ifBlank { "Option ${idx + 1}" },
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) AgentColors.InvertedText else AgentColors.Text
                        )
                    }
                }
            }
        }

        if (isEmail) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Subject",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    color = AgentColors.Muted
                )
                if (isEditing) {
                    BasicTextField(
                        value = currentSubject,
                        onValueChange = {
                            editedSubjects[selectedVariantIdx] = it
                            isCopied = false
                        },
                        textStyle = TextStyle(
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text,
                            textAlign = TextAlign.End
                        ),
                        cursorBrush = SolidColor(AgentColors.Text),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp)
                            .testTag("agent_draft_subject_input_$blockId")
                    )
                } else {
                    Text(
                        text = currentSubject,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AgentColors.Background)
                .padding(14.dp)
        ) {
            if (isEditing) {
                BasicTextField(
                    value = currentBody,
                    onValueChange = {
                        editedBodies[selectedVariantIdx] = it
                        isCopied = false
                    },
                    textStyle = TextStyle(
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = AgentColors.Text
                    ),
                    cursorBrush = SolidColor(AgentColors.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_draft_body_input_$blockId")
                )
            } else {
                Text(
                    text = currentBody,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Color(0xFFCFCFD2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_draft_body_text_$blockId")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Surface2)
                    .testTag("agent_draft_copy_button_$blockId")
                    .clickable {
                        val fullTextToCopy = if (isEmail && currentSubject.isNotBlank()) {
                            "Subject: $currentSubject\n\n$currentBody"
                        } else {
                            currentBody
                        }
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Draft", fullTextToCopy))
                        isCopied = true
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AgentStrokeGlyph(
                    type = if (isCopied) AgentGlyphType.CHECK else AgentGlyphType.COPY,
                    modifier = Modifier.size(16.dp),
                    color = if (isCopied) AgentColors.Positive else AgentColors.Text
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isCopied) "Copied" else "Copy",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCopied) AgentColors.Positive else AgentColors.Text
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Text)
                    .testTag("agent_draft_share_button_$blockId")
                    .clickable {
                        val launched = runCatching {
                            val intent = if (isEmail) {
                                Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:${draft.recipient.orEmpty()}")
                                    putExtra(Intent.EXTRA_SUBJECT, currentSubject)
                                    putExtra(Intent.EXTRA_TEXT, currentBody)
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                            } else {
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, currentBody)
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                            }
                            val pm = context.packageManager
                            if (pm != null && intent.resolveActivity(pm) != null) {
                                context.startActivity(intent)
                                true
                            } else {
                                false
                            }
                        }.getOrDefault(false)
                        if (!launched) {
                            actionNotice = if (isEmail) {
                                "No email app is configured on this device. Use Copy above."
                            } else {
                                "Share is not available on this device. Use Copy above."
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isEmail) "Open in Mail" else "Share draft",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.InvertedText
                )
            }
        }

        if (!actionNotice.isNullOrBlank()) {
            Text(
                text = actionNotice!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_draft_notice_$blockId")
            )
        }
    }
}

// ============================================================================
// Stage 2: 4. Recipe Card (`recipe`) — Scalable Servings & Real Timer Action
// ============================================================================

/**
 * Interactive Recipe Card (`AgentRecipeCard`).
 * - Scalable servings (`1..12`) dynamically recalculating ingredient quantities.
 * - Per-step timer actions use real Android [AlarmClock.ACTION_SET_TIMER] when a timer handler
 *   activity exists on the device; otherwise clearly states that the system timer is unavailable.
 */
@Composable
fun AgentRecipeCard(
    blockId: String,
    recipe: AgentRecipeCardData
) {
    val context = LocalContext.current
    val baseServings = recipe.baseServings.coerceAtLeast(1)
    var currentServings by remember(blockId, baseServings) { mutableIntStateOf(baseServings) }
    var timerStatusMessage by remember(blockId) { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_recipe_$blockId"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Recipe card · scalable",
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted
        )

        Text(
            text = recipe.title,
            fontFamily = AgentInterFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = AgentColors.Text
        )

        // Servings Stepper: [−] N servings [+]
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .testTag("agent_recipe_decrease_$blockId")
                    .clickable {
                        currentServings = (currentServings - 1).coerceAtLeast(1)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "−",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }

            Text(
                text = "$currentServings ${if (currentServings == 1) "serving" else "servings"}",
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AgentColors.Text,
                modifier = Modifier.testTag("agent_recipe_servings_label_$blockId")
            )

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2)
                    .testTag("agent_recipe_increase_$blockId")
                    .clickable {
                        currentServings = (currentServings + 1).coerceAtMost(12)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        }

        // Scaled Ingredients
        if (recipe.ingredients.isNotEmpty()) {
            Column {
                recipe.ingredients.forEachIndexed { idx, ing ->
                    if (idx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(AgentColors.Surface2)
                        )
                    }
                    val scaledAmount = (ing.amount * currentServings.toDouble()) / baseServings.toDouble()
                    val formattedQty = formatScaledIngredientQuantity(scaledAmount, ing.unit)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ing.name,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            color = AgentColors.Text
                        )
                        Text(
                            text = formattedQty,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text,
                            modifier = Modifier.testTag("agent_recipe_ing_qty_${blockId}_${ing.id}")
                        )
                    }
                }
            }
        }

        // Preparation Steps & Per-Step Timers
        if (recipe.steps.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                recipe.steps.forEachIndexed { idx, step ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(AgentColors.Surface2),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.Text
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                if (step.title.isNotBlank()) {
                                    Text(
                                        text = step.title,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AgentColors.Text
                                    )
                                }
                                Text(
                                    text = step.text,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = AgentColors.BodyText
                                )
                            }
                        }

                        val timerSec = step.timerSeconds
                        if (timerSec != null && timerSec > 0) {
                            val minsLabel = if (timerSec >= 60 && timerSec % 60 == 0) {
                                "${timerSec / 60} min"
                            } else {
                                "${timerSec}s"
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(AgentColors.Text)
                                    .testTag("agent_recipe_timer_${blockId}_$idx")
                                    .clickable {
                                        val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                                            putExtra(AlarmClock.EXTRA_LENGTH, timerSec)
                                            putExtra(
                                                AlarmClock.EXTRA_MESSAGE,
                                                "${recipe.title} · ${step.title.ifBlank { "Step ${idx + 1}" }}"
                                            )
                                            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        val pm = context.packageManager
                                        val canHandle = pm != null && timerIntent.resolveActivity(pm) != null
                                        if (canHandle) {
                                            runCatching {
                                                context.startActivity(timerIntent)
                                                timerStatusMessage = "Opened system timer for $minsLabel."
                                            }.onFailure {
                                                timerStatusMessage = "Timer action is not available on this device."
                                            }
                                        } else {
                                            timerStatusMessage = "Timer action is not available on this device (no system timer app found)."
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Start $minsLabel timer",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.InvertedText
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!recipe.notes.isNullOrBlank()) {
            Text(
                text = recipe.notes,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted
            )
        }

        if (!timerStatusMessage.isNullOrBlank()) {
            Text(
                text = timerStatusMessage!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_recipe_timer_status_$blockId")
            )
        }
    }
}

internal fun formatScaledIngredientQuantity(amount: Double, unit: String?): String {
    val rounded = (amount * 10.0).roundToInt() / 10.0
    val numPart = if (rounded % 1.0 == 0.0) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
    val cleanUnit = unit?.trim().orEmpty()
    return if (cleanUnit.isEmpty()) numPart else "$numPart$cleanUnit"
}

// ============================================================================
// Stage 2: 5. Map / Place & Itinerary Card (`map`)
// ============================================================================

/**
 * Map / Place and Itinerary Card (`AgentMapCard`).
 * - Uses only real coordinates/place identifiers provided in the payload.
 * - Never fabricates nearby businesses or pretends sample locations are live user results.
 * - Explicitly displays an unavailable/sample notice when no live places provider is connected or
 *   when `isSample == true`.
 */
@Composable
fun AgentMapCard(
    blockId: String,
    title: String?,
    mapData: AgentMapCardData
) {
    val context = LocalContext.current
    var mapActionStatus by remember(blockId) { mutableStateOf<String?>(null) }

    val allLocations = remember(mapData) {
        if (mapData.mode.equals("itinerary", ignoreCase = true) && mapData.days.isNotEmpty()) {
            mapData.days.flatMap { it.locations }
        } else {
            mapData.locations
        }
    }
    val verifiedCoordinates = remember(allLocations) {
        allLocations.filter { it.hasValidCoordinates }
    }

    val headerLabel = buildString {
        append(
            title ?: mapData.title ?: if (mapData.mode.equals("itinerary", ignoreCase = true)) {
                "Map card · itinerary"
            } else {
                "Map card · places"
            }
        )
        if (mapData.isSample) {
            append(" (sample)")
        } else if (!mapData.providerConnected) {
            append(" · provider unavailable")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_map_$blockId"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = headerLabel,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted
        )

        if (!mapData.providerConnected || allLocations.isEmpty()) {
            Text(
                text = "Live map places are unavailable because no places provider is connected for this request.",
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_map_unavailable_$blockId")
            )
        } else {
            // Coordinate canvas preview when verified coordinates are provided
            if (verifiedCoordinates.isNotEmpty()) {
                val minLat = verifiedCoordinates.minOf { it.lat!! }
                val maxLat = verifiedCoordinates.maxOf { it.lat!! }
                val minLng = verifiedCoordinates.minOf { it.lng!! }
                val maxLng = verifiedCoordinates.maxOf { it.lng!! }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Surface2)
                        .testTag("agent_map_canvas_$blockId")
                ) {
                    val w = size.width
                    val h = size.height
                    val roadColor = Color(0xFF2E2E31)
                    val roadStroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

                    val roadPath = Path().apply {
                        moveTo(0f, h * 0.68f)
                        lineTo(w * 0.37f, h * 0.46f)
                        lineTo(w * 0.65f, h * 0.6f)
                        lineTo(w, h * 0.27f)
                        moveTo(w * 0.28f, 0f)
                        lineTo(w * 0.37f, h * 0.46f)
                        lineTo(w * 0.31f, h)
                    }
                    drawPath(roadPath, roadColor, style = roadStroke)

                    verifiedCoordinates.forEachIndexed { idx, loc ->
                        val normX = if (maxLng > minLng) {
                            ((loc.lng!! - minLng) / (maxLng - minLng)).toFloat()
                        } else {
                            (idx + 1).toFloat() / (verifiedCoordinates.size + 1).toFloat()
                        }
                        val normY = if (maxLat > minLat) {
                            1f - ((loc.lat!! - minLat) / (maxLat - minLat)).toFloat()
                        } else {
                            0.5f
                        }
                        val cx = (w * 0.18f) + normX * (w * 0.64f)
                        val cy = (h * 0.22f) + normY * (h * 0.56f)

                        drawCircle(
                            color = if (idx == 0) AgentColors.Positive else AgentColors.Text,
                            radius = 11.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }
                }
            }

            if (mapData.mode.equals("itinerary", ignoreCase = true) && mapData.days.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    mapData.days.forEachIndexed { dayIdx, day ->
                        Text(
                            text = day.title,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text,
                            modifier = Modifier.padding(top = if (dayIdx > 0) 6.dp else 0.dp)
                        )
                        day.locations.forEachIndexed { locIdx, loc ->
                            MapLocationRow(
                                blockId = blockId,
                                badgeNumber = locIdx + 1,
                                location = loc,
                                onOpenLocation = { target ->
                                    if (target.hasValidCoordinates) {
                                        val geoUri = Uri.parse(
                                            "geo:${target.lat},${target.lng}?q=${target.lat},${target.lng}(${Uri.encode(target.name)})"
                                        )
                                        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        val pm = context.packageManager
                                        if (pm != null && intent.resolveActivity(pm) != null) {
                                            runCatching { context.startActivity(intent) }
                                        } else {
                                            mapActionStatus = "No map app is installed on this device."
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                Column {
                    allLocations.forEachIndexed { idx, loc ->
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(AgentColors.Surface2)
                            )
                        }
                        MapLocationRow(
                            blockId = blockId,
                            badgeNumber = idx + 1,
                            location = loc,
                            onOpenLocation = { target ->
                                if (target.hasValidCoordinates) {
                                    val geoUri = Uri.parse(
                                        "geo:${target.lat},${target.lng}?q=${target.lat},${target.lng}(${Uri.encode(target.name)})"
                                    )
                                    val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    val pm = context.packageManager
                                    if (pm != null && intent.resolveActivity(pm) != null) {
                                        runCatching { context.startActivity(intent) }
                                    } else {
                                        mapActionStatus = "No map app is installed on this device."
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        if (!mapActionStatus.isNullOrBlank()) {
            Text(
                text = mapActionStatus!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted
            )
        }
    }
}

@Composable
private fun MapLocationRow(
    blockId: String,
    badgeNumber: Int,
    location: AgentMapLocation,
    onOpenLocation: (AgentMapLocation) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .testTag("agent_map_location_${blockId}_$badgeNumber")
            .then(
                if (location.hasValidCoordinates) {
                    Modifier.clickable { onOpenLocation(location) }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(AgentColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$badgeNumber",
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            val labelText = buildString {
                append(location.name)
                if (!location.distanceLabel.isNullOrBlank()) {
                    append(" · ")
                    append(location.distanceLabel)
                }
            }
            Text(
                text = labelText,
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                color = AgentColors.Text
            )
            val subText = location.note ?: if (location.hasValidCoordinates) {
                String.format(Locale.US, "%.4f, %.4f", location.lat, location.lng)
            } else {
                null
            }
            if (!subText.isNullOrBlank()) {
                Text(
                    text = subText,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted
                )
            }
        }
    }
}

// ============================================================================
// Stage 2: 6. Image Gallery Card (`images` / `imgs`)
// ============================================================================

private enum class GalleryAssetLoadState {
    LOADING,
    READY,
    FAILED
}

/**
 * Image Gallery Card (`AgentImageGalleryCard`).
 * - Loads actual image assets (file, content, or https URLs) and handles loading and failure states honestly.
 */
@Composable
fun AgentImageGalleryCardLegacyGrid(
    blockId: String,
    gallery: AgentImagesCardData
) {
    val images = gallery.images.take(4)
    if (images.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_images_$blockId"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        images.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    AgentGalleryImageTile(
                        blockId = blockId,
                        item = item,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        val captionLine = buildString {
            if (!gallery.query.isNullOrBlank()) {
                append(gallery.query)
            } else {
                append("Image results")
            }
            if (gallery.isSample) {
                append(" (sample)")
            }
        }
        Text(
            text = captionLine,
            fontFamily = AgentInterFontFamily,
            fontSize = 12.sp,
            color = AgentColors.Muted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun AgentGalleryImageTile(
    blockId: String,
    item: AgentGalleryImageItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bitmap by remember(item.id, item.url) { mutableStateOf<ImageBitmap?>(null) }
    var loadState by remember(item.id, item.url) {
        mutableStateOf(if (item.url.isNullOrBlank()) GalleryAssetLoadState.FAILED else GalleryAssetLoadState.LOADING)
    }

    LaunchedEffect(item.id, item.url) {
        val rawUrl = item.url?.trim()
        if (rawUrl.isNullOrBlank()) {
            loadState = GalleryAssetLoadState.FAILED
            return@LaunchedEffect
        }
        loadState = GalleryAssetLoadState.LOADING
        val loaded = withContext(Dispatchers.IO) {
            loadGalleryBitmap(context, rawUrl)
        }
        if (loaded != null) {
            bitmap = loaded.asImageBitmap()
            loadState = GalleryAssetLoadState.READY
        } else {
            loadState = GalleryAssetLoadState.FAILED
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(4f / 3f)
            .clip(RoundedCornerShape(22.dp))
            .background(AgentColors.Surface2)
            .testTag("agent_gallery_tile_${blockId}_${item.id}")
    ) {
        when (loadState) {
            GalleryAssetLoadState.READY -> {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = item.caption ?: "Image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            GalleryAssetLoadState.LOADING -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Loading…",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted
                    )
                }
            }
            GalleryAssetLoadState.FAILED -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Image unavailable",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        color = AgentColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("agent_gallery_tile_failed_${blockId}_${item.id}")
                    )
                }
            }
        }

        if (!item.caption.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = item.caption,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun loadGalleryBitmap(context: Context, uriOrUrl: String): Bitmap? {
    return runCatching {
        val uri = Uri.parse(uriOrUrl)
        val bytes = when (uri.scheme?.lowercase()) {
            "file" -> uri.path?.let { File(it).takeIf(File::exists)?.readBytes() }
            "content" -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            "https" -> {
                val conn = (URL(uriOrUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    instanceFollowRedirects = true
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { it.readBytes() }
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            else -> File(uriOrUrl).takeIf(File::exists)?.readBytes()
        } ?: return null
        if (bytes.isEmpty()) return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

// ============================================================================
// Stage 2: 7. Sports / Results Card (`sports` / `score`)
// ============================================================================

/**
 * Sports / Results Card (`AgentSportsCard`).
 * - Displays sports scores or standings ONLY when `providerConnected == true` or explicitly labeled `isSample == true`.
 * - If no live provider is connected and not sample data, explains honestly that live sports results are unavailable.
 */
@Composable
fun AgentSportsCard(
    blockId: String,
    title: String?,
    sports: AgentSportsCardData
) {
    val headerText = buildString {
        append(title ?: sports.league.ifBlank { "Sports card" })
        if (sports.isSample) {
            append(" · sample")
        } else if (!sports.providerConnected) {
            append(" · unavailable")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_sports_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = headerText,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted
        )

        if (!sports.providerConnected && !sports.isSample) {
            Text(
                text = "Live sports result unavailable — no live sports data provider is connected.",
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_sports_unavailable_$blockId")
            )
        } else {
            sports.games.forEach { game ->
                val homeLeading = (game.scoreHome ?: 0) > (game.scoreAway ?: 0)
                val awayLeading = (game.scoreAway ?: 0) > (game.scoreHome ?: 0)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = game.home,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            color = AgentColors.Muted
                        )
                        Text(
                            text = game.scoreHome?.toString() ?: "—",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (homeLeading) AgentColors.Positive else AgentColors.Text
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(AgentColors.Surface2)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = game.status,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AgentColors.Muted
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = game.away,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            color = AgentColors.Muted
                        )
                        Text(
                            text = game.scoreAway?.toString() ?: "—",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (awayLeading) AgentColors.Positive else AgentColors.Text
                        )
                    }
                }
            }

            if (sports.standings.isNotEmpty()) {
                Column {
                    sports.standings.forEachIndexed { idx, row ->
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(AgentColors.Surface2)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (row.rank != null) "${row.rank}. ${row.team}" else row.team,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                color = AgentColors.Text
                            )
                            Text(
                                text = row.record,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text
                            )
                        }
                    }
                }
            }

            if (!sports.asOf.isNullOrBlank()) {
                Text(
                    text = "As of ${sports.asOf}",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted
                )
            }
        }
    }
}

// ============================================================================
// Stage 2: 8. Election / Results Card (`election` / `elect`)
// ============================================================================

/**
 * Election / Results Card (`AgentElectionCard`).
 * - Always displays the source and `"As of ..."` line.
 * - If no verified live provider is connected and not explicitly marked as sample fixture data,
 *   explains that live election results are unavailable rather than displaying sample figures as live.
 */
@Composable
fun AgentElectionCard(
    blockId: String,
    title: String?,
    election: AgentElectionCardData
) {
    val headerLabel = buildString {
        append("Election card · ")
        append(election.source.ifBlank { "Associated Press" })
        if (election.isSample) {
            append(" (sample)")
        } else if (!election.providerConnected) {
            append(" · unavailable")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_election_$blockId"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = headerLabel,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted
        )

        if ((title ?: election.race).isNotBlank()) {
            Text(
                text = election.race.ifBlank { title.orEmpty() },
                fontFamily = AgentInterFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = AgentColors.Text
            )
        }

        if (!election.providerConnected && !election.isSample) {
            Text(
                text = "Live election results are unavailable — no verified election feed is connected.",
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_election_unavailable_$blockId")
            )
        } else {
            val maxVal = (election.rows.maxOfOrNull { it.value } ?: 100.0).coerceAtLeast(1.0)
            election.rows.forEachIndexed { idx, row ->
                val barColor = if (row.isLeading || idx == 1) AgentColors.Positive else AgentColors.Text
                val fraction = (row.value / 100.0).toFloat().coerceIn(0.04f, (row.value / maxVal).toFloat().coerceIn(0.04f, 1f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = row.label,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        color = AgentColors.Text,
                        modifier = Modifier.width(80.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(AgentColors.Surface2)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(barColor)
                        )
                    }

                    Text(
                        text = row.displayValue ?: if (row.value % 1.0 == 0.0) {
                            row.value.toInt().toString()
                        } else {
                            String.format(Locale.US, "%.1f%%", row.value)
                        },
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }

            val asOfLine = if (election.asOf.isNotBlank()) {
                "As of ${election.asOf}. Counts change."
            } else {
                "As of the latest update. Counts change."
            }
            Text(
                text = asOfLine,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_election_as_of_$blockId")
            )
        }
    }
}

// ============================================================================
// Stage 2: 9. Connector Recommendation Card (`connector` / `conn`)
// ============================================================================

/**
 * Connector Recommendation Card (`AgentConnectorCard`).
 * - Reflects only integrations the app can genuinely connect to (e.g. Supabase account in Settings).
 * - Never shows a fake "Connected!" or "Selected!" success toast for unconfigured external apps.
 */
@Composable
fun AgentConnectorCard(
    blockId: String,
    title: String?,
    connector: AgentConnectorCardData,
    onNavigateTo: (String) -> Unit
) {
    var statusNotice by remember(blockId) { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_connector_$blockId"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title ?: connector.title ?: "Connector card",
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted
        )

        connector.options.forEachIndexed { idx, opt ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
            }

            val isSupabaseIntegration = opt.id.contains("supabase", ignoreCase = true) ||
                opt.name.contains("supabase", ignoreCase = true) ||
                opt.isSupportedInApp

            val buttonLabel = when {
                opt.isConnected -> "Connected"
                isSupabaseIntegration -> opt.actionLabel ?: "Open Settings"
                else -> "Unavailable"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .testTag("agent_connector_row_${blockId}_${opt.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(AgentColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.SHIELD,
                        modifier = Modifier.size(18.dp),
                        color = AgentColors.Text
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = opt.name,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text
                    )
                    Text(
                        text = opt.reason,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted
                    )
                }

                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (isSupabaseIntegration) AgentColors.Surface3 else AgentColors.Surface2
                        )
                        .testTag("agent_connector_action_${blockId}_${opt.id}")
                        .clickable {
                            if (isSupabaseIntegration) {
                                onNavigateTo(NavRoutes.SETTINGS)
                            } else {
                                statusNotice = "${opt.name} integration is not configured in this build."
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = buttonLabel,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSupabaseIntegration) AgentColors.Text else AgentColors.Muted
                    )
                }
            }
        }

        if (!statusNotice.isNullOrBlank()) {
            Text(
                text = statusNotice!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.testTag("agent_connector_notice_$blockId")
            )
        }
    }
}
