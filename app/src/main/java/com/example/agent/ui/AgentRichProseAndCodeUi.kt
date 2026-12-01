package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentCitationSource
import com.example.agent.model.AgentCodeBlockData
import com.example.agent.model.AgentCopyCardData
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Provides the response's citation sources down the tree so tapping an inline green Markdown link
 * resolves the exact source title and domain in the source confirmation sheet (Spec v1.2 §5).
 */
val LocalAgentCitationSources = staticCompositionLocalOf<List<AgentCitationSource>> { emptyList() }

/**
 * DexCalc brand green for cited/link text (high contrast on both dark and light surfaces).
 */
internal fun dexCalcLinkGreen(): Color =
    if (AgentColors.IsDark) AgentColors.Positive else Color(0xFF0A8754)

/**
 * Slightly lighter green pressed highlight for cited/link text (Spec v1.2 §5).
 */
internal fun dexCalcLinkGreenPressed(): Color =
    if (AgentColors.IsDark) Color(0xFF6EF0B2) else Color(0xFF14A86B)

internal data class AgentSourceLinkPreview(
    val url: String,
    val title: String,
    val domain: String,
    val snippet: String? = null
)

internal fun resolveSourceLinkPreview(
    url: String,
    linkLabel: String,
    citations: List<AgentCitationSource>
): AgentSourceLinkPreview {
    val cleanUrl = url.trim()
    val host = runCatching { Uri.parse(cleanUrl).host?.removePrefix("www.") }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: cleanUrl
    val matchedCitation = citations.firstOrNull { item ->
        val cUrl = item.url?.trim()
        !cUrl.isNullOrBlank() && cUrl.equals(cleanUrl, ignoreCase = true)
    } ?: citations.firstOrNull { item ->
        val cHost = item.url?.trim()?.let { runCatching { Uri.parse(it).host?.removePrefix("www.") }.getOrNull() }
            ?: item.domain?.trim()?.removePrefix("www.")
        !cHost.isNullOrBlank() && cHost.equals(host, ignoreCase = true)
    }
    val resolvedDomain = matchedCitation?.domain?.trim()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: host
    val resolvedTitle = matchedCitation?.title?.takeIf { it.isNotBlank() }
        ?: linkLabel.trim().takeIf { it.isNotBlank() && !it.startsWith("http", ignoreCase = true) }
        ?: resolvedDomain
    return AgentSourceLinkPreview(
        url = cleanUrl,
        title = resolvedTitle,
        domain = resolvedDomain,
        snippet = null
    )
}

// ============================================================================
// Part C — 2.1 Gemini-Inspired Rich Markdown Prose Parser & Renderer
// ============================================================================

/**
 * Structured block-level Markdown elements parsed from a `paragraph` / `text` / `markdown` block.
 * Ordinary bullet/numbered lists stay completely unboxed inside the response stream (never placed in
 * the rounded `list` card).
 */
sealed class AgentMarkdownElement {
    data class Heading(val level: Int, val text: String) : AgentMarkdownElement()
    data class Paragraph(val text: String) : AgentMarkdownElement()
    data class ListItem(
        val ordered: Boolean,
        val marker: String,
        val indentLevel: Int,
        val text: String,
        val continuationLines: List<String> = emptyList()
    ) : AgentMarkdownElement()
    data object HorizontalRule : AgentMarkdownElement()
}

private val HEADING_REGEX = Regex("^\\s{0,3}(#{1,3})\\s+(.+?)\\s*#*$")
private val UNORDERED_LIST_REGEX = Regex("^(\\s*)([-*+])\\s+(.+)$")
private val ORDERED_LIST_REGEX = Regex("^(\\s*)(\\d+[.)])\\s+(.+)$")
private val HR_REGEX = Regex("^\\s{0,3}(-{3,}|\\*{3,}|_{3,})\\s*$")

/**
 * Parses readable Markdown text into block-level elements:
 * - Headings (`#`, `##`, `###`)
 * - Unboxed bullet lists (`- `, `* `) including nested sub-bullets (2+ leading spaces)
 * - Unboxed numbered lists (`1. `, `1) `) including nested items
 * - Indented continuation lines under list items
 * - Multi-paragraph blank-line separation and preserved intentional single line breaks
 * - Horizontal rules (`---`, `***`)
 * Malformed Markdown degrades safely to literal paragraph text.
 */
internal fun parseMarkdownBlocks(rawText: String): List<AgentMarkdownElement> {
    val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (normalized.isEmpty()) return emptyList()

    val lines = normalized.split('\n')
    val elements = mutableListOf<AgentMarkdownElement>()
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            elements.add(AgentMarkdownElement.Paragraph(paragraphBuffer.joinToString("\n")))
            paragraphBuffer.clear()
        }
    }

    var idx = 0
    while (idx < lines.size) {
        val rawLine = lines[idx]
        val trimmed = rawLine.trim()

        // Blank line terminates current paragraph
        if (trimmed.isEmpty()) {
            flushParagraph()
            idx += 1
            continue
        }

        // Horizontal rule
        if (HR_REGEX.matches(rawLine)) {
            flushParagraph()
            elements.add(AgentMarkdownElement.HorizontalRule)
            idx += 1
            continue
        }

        // Heading (# / ## / ###)
        val headingMatch = HEADING_REGEX.matchEntire(rawLine)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length.coerceIn(1, 3)
            val headingText = headingMatch.groupValues[2].trim()
            if (headingText.isNotEmpty()) {
                elements.add(AgentMarkdownElement.Heading(level = level, text = headingText))
            }
            idx += 1
            continue
        }

        // Unordered list item (- / * / +)
        val unorderedMatch = UNORDERED_LIST_REGEX.matchEntire(rawLine)
        if (unorderedMatch != null) {
            flushParagraph()
            val leadingSpaces = unorderedMatch.groupValues[1].replace("\t", "    ").length
            val indentLevel = (leadingSpaces / 2).coerceIn(0, 3)
            val itemText = unorderedMatch.groupValues[3].trim()
            val continuations = mutableListOf<String>()
            var nextIdx = idx + 1
            while (nextIdx < lines.size) {
                val candidate = lines[nextIdx]
                val candidateTrimmed = candidate.trim()
                if (candidateTrimmed.isEmpty()) break
                if (HEADING_REGEX.matches(candidate) ||
                    UNORDERED_LIST_REGEX.matches(candidate) ||
                    ORDERED_LIST_REGEX.matches(candidate) ||
                    HR_REGEX.matches(candidate)
                ) {
                    break
                }
                val candidateIndent = candidate.takeWhile { it == ' ' || it == '\t' }
                    .replace("\t", "    ").length
                if (candidateIndent >= 2) {
                    continuations.add(candidateTrimmed)
                    nextIdx += 1
                } else {
                    break
                }
            }
            elements.add(
                AgentMarkdownElement.ListItem(
                    ordered = false,
                    marker = if (indentLevel == 0) "•" else "○",
                    indentLevel = indentLevel,
                    text = itemText,
                    continuationLines = continuations
                )
            )
            idx = nextIdx
            continue
        }

        // Ordered list item (1. / 1))
        val orderedMatch = ORDERED_LIST_REGEX.matchEntire(rawLine)
        if (orderedMatch != null) {
            flushParagraph()
            val leadingSpaces = orderedMatch.groupValues[1].replace("\t", "    ").length
            val indentLevel = (leadingSpaces / 2).coerceIn(0, 3)
            val rawMarker = orderedMatch.groupValues[2]
            val itemText = orderedMatch.groupValues[3].trim()
            val continuations = mutableListOf<String>()
            var nextIdx = idx + 1
            while (nextIdx < lines.size) {
                val candidate = lines[nextIdx]
                val candidateTrimmed = candidate.trim()
                if (candidateTrimmed.isEmpty()) break
                if (HEADING_REGEX.matches(candidate) ||
                    UNORDERED_LIST_REGEX.matches(candidate) ||
                    ORDERED_LIST_REGEX.matches(candidate) ||
                    HR_REGEX.matches(candidate)
                ) {
                    break
                }
                val candidateIndent = candidate.takeWhile { it == ' ' || it == '\t' }
                    .replace("\t", "    ").length
                if (candidateIndent >= 2) {
                    continuations.add(candidateTrimmed)
                    nextIdx += 1
                } else {
                    break
                }
            }
            elements.add(
                AgentMarkdownElement.ListItem(
                    ordered = true,
                    marker = rawMarker,
                    indentLevel = indentLevel,
                    text = itemText,
                    continuationLines = continuations
                )
            )
            idx = nextIdx
            continue
        }

        // Ordinary paragraph line (preserves intentional single line breaks)
        paragraphBuffer.add(rawLine.trimEnd())
        idx += 1
    }

    flushParagraph()
    return elements
}

/**
 * Rich inline Markdown parser supporting:
 * - `` `inline code` `` (distinct monospace pill with subtle theme-aware surface)
 * - `**bold**` (nested `*italic*` and `` `code` `` supported safely)
 * - `*italic*` and word-boundary `_italic_`
 * - `[label](https://...)` (validated strictly via [isTrustedHttpsUrl], underlined clickable link)
 * Malformed or unclosed markers degrade safely to literal text without dropping characters.
 */
internal fun parseRichInlineMarkdown(
    text: String,
    boldColor: Color = AgentColors.Text,
    codeBgColor: Color = AgentColors.Surface2,
    codeTextColor: Color = AgentColors.Text,
    linkColor: Color = AgentColors.Positive
): AnnotatedString {
    return buildAnnotatedString {
        appendInlineMarkdown(
            text = text,
            boldColor = boldColor,
            codeBgColor = codeBgColor,
            codeTextColor = codeTextColor,
            linkColor = linkColor,
            inBold = false
        )
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    boldColor: Color,
    codeBgColor: Color,
    codeTextColor: Color,
    linkColor: Color,
    inBold: Boolean
) {
    var idx = 0
    val len = text.length
    while (idx < len) {
        when {
            // 1. Inline code: `code`
            text[idx] == '`' -> {
                val closeIdx = text.indexOf('`', idx + 1)
                if (closeIdx != -1 && closeIdx > idx + 1 && !text.substring(idx + 1, closeIdx).contains('\n')) {
                    val codeStr = text.substring(idx + 1, closeIdx)
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            background = codeBgColor,
                            color = codeTextColor,
                            fontWeight = FontWeight.Medium
                        )
                    ) {
                        append("\u2009")
                        append(codeStr)
                        append("\u2009")
                    }
                    idx = closeIdx + 1
                } else {
                    append('`')
                    idx += 1
                }
            }

            // 2. Bold: **bold**
            !inBold && text.startsWith("**", idx) -> {
                val closeIdx = text.indexOf("**", idx + 2)
                if (closeIdx != -1 && closeIdx > idx + 2) {
                    val inner = text.substring(idx + 2, closeIdx)
                    withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)) {
                        appendInlineMarkdown(
                            text = inner,
                            boldColor = boldColor,
                            codeBgColor = codeBgColor,
                            codeTextColor = codeTextColor,
                            linkColor = linkColor,
                            inBold = true
                        )
                    }
                    idx = closeIdx + 2
                } else {
                    append("**")
                    idx += 2
                }
            }

            // 3. Markdown link: [label](https://...)
            text[idx] == '[' -> {
                val closeBracket = text.indexOf("](", idx + 1)
                val closeParen = if (closeBracket != -1) text.indexOf(')', closeBracket + 2) else -1
                if (closeBracket != -1 && closeParen != -1 && closeBracket > idx + 1) {
                    val label = text.substring(idx + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (isTrustedHttpsUrl(url)) {
                        pushStringAnnotation(tag = "URL", annotation = url)
                        withStyle(
                            SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline
                            )
                        ) {
                            append(label)
                        }
                        pop()
                    } else {
                        // Unsafe or non-HTTPS link degrades safely to non-clickable label text
                        append(label)
                    }
                    idx = closeParen + 1
                } else {
                    append('[')
                    idx += 1
                }
            }

            // 4. Italic with asterisk: *italic* (not starting with space and not **)
            text[idx] == '*' && !text.startsWith("**", idx) -> {
                val nextChar = text.getOrNull(idx + 1)
                val closeIdx = text.indexOf('*', idx + 1)
                if (nextChar != null &&
                    nextChar != ' ' &&
                    closeIdx != -1 &&
                    closeIdx > idx + 1 &&
                    text[closeIdx - 1] != ' ' &&
                    !text.substring(idx + 1, closeIdx).contains('\n')
                ) {
                    val italicContent = text.substring(idx + 1, closeIdx)
                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic,
                            fontWeight = if (inBold) FontWeight.Bold else null,
                            color = if (inBold) boldColor else Color.Unspecified
                        )
                    ) {
                        append(italicContent)
                    }
                    idx = closeIdx + 1
                } else {
                    append('*')
                    idx += 1
                }
            }

            // 5. Italic with underscore at word boundary: _italic_ (never splits snake_case_identifiers)
            text[idx] == '_' -> {
                val prevIsWord = idx > 0 && (text[idx - 1].isLetterOrDigit())
                val nextChar = text.getOrNull(idx + 1)
                val closeIdx = text.indexOf('_', idx + 1)
                val afterCloseIsWord = closeIdx != -1 && closeIdx + 1 < len && text[closeIdx + 1].isLetterOrDigit()
                if (!prevIsWord &&
                    !afterCloseIsWord &&
                    nextChar != null &&
                    nextChar != ' ' &&
                    nextChar != '_' &&
                    closeIdx != -1 &&
                    closeIdx > idx + 1 &&
                    text[closeIdx - 1] != ' ' &&
                    !text.substring(idx + 1, closeIdx).contains('\n')
                ) {
                    val italicContent = text.substring(idx + 1, closeIdx)
                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic,
                            fontWeight = if (inBold) FontWeight.Bold else null,
                            color = if (inBold) boldColor else Color.Unspecified
                        )
                    ) {
                        append(italicContent)
                    }
                    idx = closeIdx + 1
                } else {
                    append('_')
                    idx += 1
                }
            }

            else -> {
                val nextSpecial = listOf(
                    text.indexOf('`', idx),
                    text.indexOf('*', idx),
                    text.indexOf('[', idx),
                    text.indexOf('_', idx)
                ).filter { it != -1 }.minOrNull() ?: len
                if (nextSpecial > idx) {
                    append(text.substring(idx, nextSpecial))
                    idx = nextSpecial
                } else {
                    append(text[idx])
                    idx += 1
                }
            }
        }
    }
}

/**
 * Compact source confirmation bottom sheet (Spec v1.2 §5):
 * displays source title, clean domain, optional snippet, and an explicit Open button.
 * Tapping an inline link NEVER opens an external browser silently.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentSourceLinkSheet(
    source: AgentSourceLinkPreview,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AgentColors.Surface1,
        contentColor = AgentColors.Text
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("agent_source_link_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(dexCalcLinkGreen().copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = dexCalcLinkGreen()
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.title,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("agent_source_sheet_title")
                    )
                    Text(
                        text = source.domain,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = dexCalcLinkGreen(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("agent_source_sheet_domain")
                    )
                }
            }

            if (!source.snippet.isNullOrBlank()) {
                Text(
                    text = source.snippet,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = AgentColors.Muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AgentColors.Surface2)
                        .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .testTag("agent_source_sheet_close_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Close",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Text
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(AgentColors.Text)
                        .clickable(role = Role.Button) {
                            onDismiss()
                            onOpenUrl(source.url)
                        }
                        .semantics { contentDescription = "Open ${source.domain} in browser" }
                        .testTag("agent_source_sheet_open_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Open",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.InvertedText
                    )
                }
            }
        }
    }
}

/**
 * Clickable rich Markdown text line supporting DexCalc green underlined links with a lighter green
 * pressed highlight and a compact source confirmation sheet on tap (Spec v1.2 §5).
 */
@Composable
internal fun AgentClickableMarkdownText(
    annotatedText: AnnotatedString,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val citations = LocalAgentCitationSources.current
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pressedRange by remember(annotatedText) { mutableStateOf<IntRange?>(null) }
    var activeSourcePreview by remember { mutableStateOf<AgentSourceLinkPreview?>(null) }
    val pressedLinkColor = dexCalcLinkGreenPressed()

    val hasLinks = remember(annotatedText) {
        annotatedText.getStringAnnotations(tag = "URL", start = 0, end = annotatedText.length).isNotEmpty()
    }

    val renderedAnnotated = remember(annotatedText, pressedRange, pressedLinkColor) {
        val range = pressedRange
        if (range == null || range.first < 0 || range.last > annotatedText.length || range.first >= range.last) {
            annotatedText
        } else {
            buildAnnotatedString {
                append(annotatedText)
                addStyle(
                    style = SpanStyle(
                        color = pressedLinkColor,
                        textDecoration = TextDecoration.Underline
                    ),
                    start = range.first,
                    end = range.last
                )
            }
        }
    }

    val linkModifier = if (hasLinks) {
        Modifier.pointerInput(annotatedText, citations) {
            detectTapGestures(
                onPress = { pressOffset ->
                    val layout = textLayoutResult
                    val hit = if (layout != null) {
                        val charOffset = layout.getOffsetForPosition(pressOffset)
                        annotatedText
                            .getStringAnnotations(tag = "URL", start = charOffset, end = charOffset)
                            .firstOrNull()
                    } else {
                        null
                    }
                    if (hit != null) {
                        pressedRange = hit.start..hit.end
                    }
                    try {
                        tryAwaitRelease()
                    } finally {
                        pressedRange = null
                    }
                },
                onTap = { tapOffset ->
                    val layout = textLayoutResult ?: return@detectTapGestures
                    val charOffset = layout.getOffsetForPosition(tapOffset)
                    annotatedText
                        .getStringAnnotations(tag = "URL", start = charOffset, end = charOffset)
                        .firstOrNull()
                        ?.let { urlAnnotation ->
                            val label = runCatching {
                                annotatedText.text.substring(urlAnnotation.start, urlAnnotation.end)
                            }.getOrDefault("")
                            activeSourcePreview = resolveSourceLinkPreview(
                                url = urlAnnotation.item,
                                linkLabel = label,
                                citations = citations
                            )
                        }
                }
            )
        }
    } else {
        Modifier
    }

    Text(
        text = renderedAnnotated,
        fontFamily = AgentInterFontFamily,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        letterSpacing = letterSpacing,
        color = color,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier.then(linkModifier)
    )

    activeSourcePreview?.let { preview ->
        AgentSourceLinkSheet(
            source = preview,
            onDismiss = { activeSourcePreview = null },
            onOpenUrl = { url -> openValidatedHttpsUrl(context, url) }
        )
    }
}

/**
 * Renders full Gemini-inspired unboxed rich Markdown prose inside a `paragraph` / `text` / `markdown` block.
 * - Body text: `17.sp` Inter, `27.sp` line height (~1.59x)
 * - Section headings (`#`, `##`, `###`) with crisp weight & hierarchy
 * - Unboxed bullet (`•` / nested `○`) and numbered (`1.`, `1)`) lists with hanging indents and
 *   indented continuation lines
 * - Inline code pills, bold, italic, and validated clickable HTTPS links
 * - Optional progressive reveal for newly completed replies (instant for history & reduced motion)
 */
@Composable
fun AgentRichMarkdownProse(
    text: String,
    tone: String = "normal",
    blockId: String = "paragraph",
    animateReveal: Boolean = false,
    onRevealTick: (() -> Unit)? = null,
    animationsDisabledOverride: Boolean? = null,
    revealKeyPrefix: String = "",
    bodyFontSize: TextUnit = 17.sp,
    bodyLineHeight: TextUnit = 27.sp,
    modifier: Modifier = Modifier
) {
    if (text.isBlank()) return
    val context = LocalContext.current
    val animationsDisabled = animationsDisabledOverride ?: remember(context) {
        isSystemAnimationsDisabled(context)
    }

    val textColor = when (tone.trim().lowercase(Locale.US)) {
        "muted" -> AgentColors.Muted
        "positive" -> AgentColors.Positive
        "warning" -> AgentColors.Warning
        "critical" -> AgentColors.Error
        else -> AgentColors.Text
    }
    val boldColor = if (tone.equals("normal", ignoreCase = true)) AgentColors.Text else textColor
    val codeBgColor = if (AgentColors.IsDark) Color(0xFF26272B) else Color(0xFFEBECEF)
    val codeTextColor = AgentColors.Text
    val linkColor = dexCalcLinkGreen()

    val elements = remember(text) { parseMarkdownBlocks(text) }
    if (elements.isEmpty()) return

    // Progressive reveal for newly completed replies:
    // - Simple single-paragraph prose delegates to smooth typewriter reveal.
    // - Multi-element rich Markdown reveals element-by-element smoothly without breaking Markdown syntax.
    val revealKey = "${revealKeyPrefix}_$blockId"
    var visibleElementCount by remember(revealKey, text, animateReveal, animationsDisabled) {
        mutableIntStateOf(
            if (animateReveal && !animationsDisabled && elements.size > 1) 1 else elements.size
        )
    }

    LaunchedEffect(revealKey, elements.size, animateReveal, animationsDisabled) {
        if (!animateReveal || animationsDisabled || elements.size <= 1) {
            visibleElementCount = elements.size
            return@LaunchedEffect
        }
        while (visibleElementCount < elements.size) {
            delay(48L)
            visibleElementCount = (visibleElementCount + 1).coerceAtMost(elements.size)
            onRevealTick?.invoke()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_block_paragraph_$blockId"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val countToShow = visibleElementCount.coerceIn(0, elements.size)
        for (idx in 0 until countToShow) {
            when (val element = elements[idx]) {
                is AgentMarkdownElement.Heading -> {
                    val (headingSize, headingLineHeight, topSpace) = when (element.level) {
                        1 -> Triple(22.sp, 29.sp, if (idx == 0) 0.dp else 8.dp)
                        3 -> Triple(17.5.sp, 24.sp, if (idx == 0) 0.dp else 4.dp)
                        else -> Triple(19.5.sp, 26.sp, if (idx == 0) 0.dp else 6.dp)
                    }
                    val parsed = remember(element.text, boldColor, codeBgColor, codeTextColor, linkColor) {
                        parseRichInlineMarkdown(
                            text = element.text,
                            boldColor = boldColor,
                            codeBgColor = codeBgColor,
                            codeTextColor = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    AgentClickableMarkdownText(
                        annotatedText = parsed,
                        color = AgentColors.Text,
                        fontSize = headingSize,
                        lineHeight = headingLineHeight,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topSpace)
                            .testTag("agent_md_heading_${blockId}_$idx")
                    )
                }

                is AgentMarkdownElement.Paragraph -> {
                    if (elements.size == 1 && animateReveal && !animationsDisabled) {
                        AgentTypewriterParagraphText(
                            fullText = element.text,
                            textColor = textColor,
                            boldColor = boldColor,
                            animateReveal = true,
                            revealKey = "${revealKey}_$idx",
                            onRevealTick = onRevealTick,
                            animationsDisabledOverride = animationsDisabledOverride,
                            parseMarkdown = { raw, bColor ->
                                parseRichInlineMarkdown(
                                    text = raw,
                                    boldColor = bColor,
                                    codeBgColor = codeBgColor,
                                    codeTextColor = codeTextColor,
                                    linkColor = linkColor
                                )
                            },
                            modifier = Modifier.testTag("agent_paragraph_part_${blockId}_$idx")
                        )
                    } else {
                        val parsed = remember(element.text, boldColor, codeBgColor, codeTextColor, linkColor) {
                            parseRichInlineMarkdown(
                                text = element.text,
                                boldColor = boldColor,
                                codeBgColor = codeBgColor,
                                codeTextColor = codeTextColor,
                                linkColor = linkColor
                            )
                        }
                        AgentClickableMarkdownText(
                            annotatedText = parsed,
                            color = textColor,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_paragraph_part_${blockId}_$idx")
                        )
                    }
                }

                is AgentMarkdownElement.ListItem -> {
                    val indentDp = (element.indentLevel * 20).dp
                    val parsedMain = remember(element.text, boldColor, codeBgColor, codeTextColor, linkColor) {
                        parseRichInlineMarkdown(
                            text = element.text,
                            boldColor = boldColor,
                            codeBgColor = codeBgColor,
                            codeTextColor = codeTextColor,
                            linkColor = linkColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp)
                            .testTag("agent_md_list_item_${blockId}_$idx"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        val markerWidth = if (element.ordered) 26.dp else 14.dp
                        Text(
                            text = element.marker,
                            fontFamily = AgentInterFontFamily,
                            fontSize = if (element.ordered) 16.sp else 17.sp,
                            lineHeight = bodyLineHeight,
                            fontWeight = if (element.ordered) FontWeight.Medium else FontWeight.Normal,
                            color = AgentColors.Text,
                            modifier = Modifier.widthIn(min = markerWidth)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AgentClickableMarkdownText(
                                annotatedText = parsedMain,
                                color = textColor,
                                fontSize = bodyFontSize,
                                lineHeight = bodyLineHeight
                            )
                            element.continuationLines.forEach { contLine ->
                                val parsedCont = remember(contLine, boldColor, codeBgColor, codeTextColor, linkColor) {
                                    parseRichInlineMarkdown(
                                        text = contLine,
                                        boldColor = boldColor,
                                        codeBgColor = codeBgColor,
                                        codeTextColor = codeTextColor,
                                        linkColor = linkColor
                                    )
                                }
                                AgentClickableMarkdownText(
                                    annotatedText = parsedCont,
                                    color = textColor,
                                    fontSize = bodyFontSize,
                                    lineHeight = bodyLineHeight
                                )
                            }
                        }
                    }
                }

                AgentMarkdownElement.HorizontalRule -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(AgentColors.Surface2)
                    )
                }
            }
        }
    }
}

// ============================================================================
// Part C — 2.2 Warm-Neutral / Bronze-Tinted Copyable Prose Card (`copy_card`)
// ============================================================================

/**
 * Renders `copy_card` deliverables (stories, emails, bios, scripts, templates, captions)
 * in readable **Inter** typography on a warm-neutral/bronze-tinted card surface with a small
 * uppercase category label and a working Copy button that copies exact `copy.text` only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentPartCCopyCard(
    blockId: String,
    title: String?,
    copy: AgentCopyCardData
) {
    val context = LocalContext.current
    var isCopied by remember(blockId, copy.text) { mutableStateOf(false) }
    var isExpanded by remember(blockId, copy.text) { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val rawKind = copy.kind?.trim()?.takeIf { it.isNotBlank() }
    val rawFormat = copy.format?.trim()?.takeIf { it.isNotBlank() }
    val language = (rawKind ?: rawFormat ?: copy.label.takeIf { it.isNotBlank() } ?: "text")
        .replace('_', ' ')
        .lowercase(Locale.US)
        .replaceFirstChar { it.titlecase(Locale.US) }
    val codeLanguages = setOf(
        "bash", "sh", "shell", "json", "jsonc", "yaml", "yml", "xml", "html", "css",
        "javascript", "typescript", "js", "ts", "kotlin", "java", "python", "py", "sql",
        "markdown", "md", "schema", "graphql", "toml", "ini", "diff", "dockerfile"
    )
    val isCodeLike = copy.effectiveFormat in setOf("code", "csv") ||
        rawKind?.lowercase(Locale.US) in codeLanguages ||
        rawFormat?.lowercase(Locale.US) in codeLanguages
    val isMarkdown = copy.effectiveFormat == "markdown"
    val cardBackground = if (AgentColors.IsDark) Color(0xFF111214) else Color(0xFFF5F6F7)
    val displayLabel = if (isCodeLike) language else copy.effectiveCategoryLabel
    val displayTitle = title?.trim()?.takeIf { it.isNotBlank() && !it.equals(displayLabel, true) }

    fun copyText() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(displayLabel, copy.text))
            isCopied = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBackground)
            .testTag("agent_block_copy_$blockId"),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayLabel,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted,
                modifier = Modifier
                    .weight(1f)
                    .testTag("agent_copy_card_label_$blockId")
            )
            if (!isCopied) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy $displayLabel",
                    tint = AgentColors.SubtleText,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = ::copyText)
                        .padding(10.dp)
                        .testTag("agent_copy_card_copy_$blockId")
                )
            } else {
                Text(
                    text = "Copied",
                    color = AgentColors.Positive,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .testTag("agent_copy_card_copied_$blockId")
                )
            }
            Icon(
                imageVector = Icons.Outlined.OpenInFull,
                contentDescription = "Expand $displayLabel",
                tint = AgentColors.SubtleText,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { isExpanded = true }
                    .padding(10.dp)
                    .testTag("agent_copy_card_expand_$blockId")
            )
        }

        if (!displayTitle.isNullOrBlank() && !isCodeLike) {
            Text(
                text = displayTitle,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }

        if (isMarkdown) {
            AgentRichMarkdownProse(
                text = copy.text,
                tone = "normal",
                blockId = "${blockId}_copy_md",
                animateReveal = false,
                bodyFontSize = 15.sp,
                bodyLineHeight = 23.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("agent_copy_card_body_$blockId")
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("agent_copy_card_body_$blockId")
            ) {
                SelectionContainer {
                    Text(
                        text = copy.text,
                        fontFamily = if (isCodeLike) FontFamily.Monospace else AgentInterFontFamily,
                        fontSize = if (isCodeLike) 13.sp else 15.sp,
                        lineHeight = if (isCodeLike) 20.sp else 23.sp,
                        color = AgentColors.Text,
                        softWrap = !isCodeLike
                    )
                }
            }
        }
    }

    if (isExpanded) {
        ModalBottomSheet(
            onDismissRequest = { isExpanded = false },
            sheetState = sheetState,
            containerColor = cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayLabel,
                        color = AgentColors.Text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy all",
                        tint = AgentColors.SubtleText,
                        modifier = Modifier
                            .size(42.dp)
                            .clickable(role = Role.Button, onClick = ::copyText)
                            .padding(10.dp)
                    )
                }
                SelectionContainer {
                    if (isMarkdown) {
                        AgentRichMarkdownProse(
                            text = copy.text,
                            tone = "normal",
                            blockId = "${blockId}_expanded_md",
                            animateReveal = false,
                            bodyFontSize = 15.sp,
                            bodyLineHeight = 23.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                        )
                    } else {
                        Text(
                            text = copy.text,
                            fontFamily = if (isCodeLike) FontFamily.Monospace else AgentInterFontFamily,
                            fontSize = if (isCodeLike) 13.sp else 15.sp,
                            lineHeight = if (isCodeLike) 20.sp else 23.sp,
                            color = AgentColors.Text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                                .verticalScroll(rememberScrollState()),
                            softWrap = !isCodeLike
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// Part C — 2.2 Syntax-Highlighted Code Block (`code`)
// ============================================================================

private data class CodeSyntaxPalette(
    val base: Color,
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val typeOrKey: Color,
    val tag: Color,
    val punctuation: Color
)

private fun codeSyntaxPalette(isDark: Boolean): CodeSyntaxPalette = if (isDark) {
    CodeSyntaxPalette(
        base = Color(0xFFE3E6EC),
        keyword = Color(0xFFC792EA),
        string = Color(0xFF9CCC65),
        comment = Color(0xFF7B8494),
        number = Color(0xFFF78C6C),
        typeOrKey = Color(0xFF82AAFF),
        tag = Color(0xFFFF757F),
        punctuation = Color(0xFF9AA3B2)
    )
} else {
    CodeSyntaxPalette(
        base = Color(0xFF24292F),
        keyword = Color(0xFF8250DF),
        string = Color(0xFF1A7F37),
        comment = Color(0xFF6E7781),
        number = Color(0xFFBC4C00),
        typeOrKey = Color(0xFF0550AE),
        tag = Color(0xFF116329),
        punctuation = Color(0xFF57606A)
    )
}

private val COMMON_CODE_KEYWORDS = setOf(
    // JS / TS
    "const", "let", "var", "function", "return", "import", "export", "from", "default",
    "async", "await", "try", "catch", "finally", "throw", "new", "class", "extends",
    "implements", "interface", "type", "enum", "if", "else", "for", "while", "do",
    "switch", "case", "break", "continue", "typeof", "instanceof", "in", "of", "as",
    "true", "false", "null", "undefined", "void",
    // Kotlin / Java
    "fun", "val", "data", "sealed", "object", "companion", "package", "private", "public",
    "internal", "protected", "override", "suspend", "when", "is", "by", "lateinit",
    // Python
    "def", "lambda", "with", "yield", "pass", "raise", "except", "elif", "None", "True",
    "False", "and", "or", "not", "self",
    // SQL
    "select", "where", "insert", "into", "values", "update", "set", "delete", "create",
    "table", "alter", "drop", "join", "left", "right", "inner", "outer", "on", "group",
    "order", "limit", "distinct", "having", "union", "index", "primary", "key",
    // Bash / CSS
    "echo", "fi", "then", "done", "esac", "export", "local"
)

/**
 * Pure, safe, theme-aware syntax highlighter for `code` blocks (JSON, TypeScript/JavaScript,
 * Kotlin, Python, SQL, HTML, CSS, Bash, YAML, etc.). Never executes code.
 */
internal fun highlightCodeSyntax(
    code: String,
    language: String,
    isDark: Boolean
): AnnotatedString {
    val palette = codeSyntaxPalette(isDark)
    val lang = language.trim().lowercase(Locale.US)
    val isJson = lang == "json" || lang == "jsonc"
    val isSql = lang == "sql" || lang == "postgres" || lang == "postgresql"
    val isHashCommentLang = lang in setOf("python", "py", "bash", "sh", "shell", "zsh", "yaml", "yml", "toml", "ruby")
    val isMarkup = lang in setOf("html", "xml", "svg", "jsx", "tsx")

    return buildAnnotatedString {
        var i = 0
        val n = code.length
        while (i < n) {
            val ch = code[i]
            when {
                // Line comments: // ...
                ch == '/' && i + 1 < n && code[i + 1] == '/' -> {
                    val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                    withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }

                // Block comments: /* ... */
                ch == '/' && i + 1 < n && code[i + 1] == '*' -> {
                    val close = code.indexOf("*/", i + 2)
                    val end = if (close == -1) n else close + 2
                    withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }

                // HTML comments: <!-- ... -->
                isMarkup && code.startsWith("<!--", i) -> {
                    val close = code.indexOf("-->", i + 4)
                    val end = if (close == -1) n else close + 3
                    withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }

                // SQL line comments: -- ...
                isSql && ch == '-' && i + 1 < n && code[i + 1] == '-' -> {
                    val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                    withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }

                // Python / Bash / YAML comments: # ...
                isHashCommentLang && ch == '#' -> {
                    val end = code.indexOf('\n', i).let { if (it == -1) n else it }
                    withStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }

                // Quoted strings ("...", '...', `...`)
                ch == '"' || ch == '\'' || ch == '`' -> {
                    val quote = ch
                    var j = i + 1
                    while (j < n) {
                        val cj = code[j]
                        if (cj == '\\' && j + 1 < n) {
                            j += 2
                            continue
                        }
                        if (cj == quote) {
                            j += 1
                            break
                        }
                        if (quote != '`' && cj == '\n') {
                            break
                        }
                        j += 1
                    }
                    val token = code.substring(i, j)
                    // Detect JSON property key: `"key":`
                    var lookahead = j
                    while (lookahead < n && (code[lookahead] == ' ' || code[lookahead] == '\t')) {
                        lookahead += 1
                    }
                    val isJsonKey = (isJson || quote == '"') && lookahead < n && code[lookahead] == ':'
                    val style = if (isJsonKey) {
                        SpanStyle(color = palette.typeOrKey, fontWeight = FontWeight.Medium)
                    } else {
                        SpanStyle(color = palette.string)
                    }
                    withStyle(style) {
                        append(token)
                    }
                    i = j
                }

                // HTML/XML tag names: <div, </div
                isMarkup && ch == '<' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '/') -> {
                    var j = i + 1
                    if (j < n && code[j] == '/') j += 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '-' || code[j] == ':')) {
                        j += 1
                    }
                    withStyle(SpanStyle(color = palette.tag, fontWeight = FontWeight.Medium)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }

                // Numeric literals
                ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit()) -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) {
                        j += 1
                    }
                    withStyle(SpanStyle(color = palette.number)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }

                // Identifiers / keywords / types
                ch.isLetter() || ch == '_' || ch == '$' || ch == '@' -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '$')) {
                        j += 1
                    }
                    val word = code.substring(i, j)
                    val lowerWord = word.lowercase(Locale.US)
                    val color = when {
                        ch == '@' -> palette.keyword
                        isSql && lowerWord in COMMON_CODE_KEYWORDS -> palette.keyword
                        word in COMMON_CODE_KEYWORDS -> palette.keyword
                        word.firstOrNull()?.isUpperCase() == true -> palette.typeOrKey
                        else -> palette.base
                    }
                    val weight = if (color == palette.keyword) FontWeight.Medium else FontWeight.Normal
                    withStyle(SpanStyle(color = color, fontWeight = weight)) {
                        append(word)
                    }
                    i = j
                }

                // Brackets & punctuation
                ch in "{}[]():;,." -> {
                    withStyle(SpanStyle(color = palette.punctuation)) {
                        append(ch)
                    }
                    i += 1
                }

                else -> {
                    withStyle(SpanStyle(color = palette.base)) {
                        append(ch)
                    }
                    i += 1
                }
            }
        }
    }
}

/**
 * Gemini-inspired syntax-highlighted `code` block card:
 * - Clean header strip with language label (and optional filename) + working Copy button
 * - Copies exact `codeData.content` (never label/language/metadata)
 * - Theme-aware syntax highlighting, horizontal scrolling, text selection (`SelectionContainer`)
 * - Never executes generated code
 */
@Composable
fun AgentSyntaxCodeBlock(
    blockId: String,
    codeData: AgentCodeBlockData
) {
    val context = LocalContext.current
    val isDark = AgentColors.IsDark
    var copyFeedback by remember(blockId, codeData.content) { mutableStateOf<String?>(null) }
    val horizontalScroll = rememberScrollState()

    val cardBg = if (isDark) Color(0xFF15171A) else Color(0xFFF6F7F9)
    val headerBg = if (isDark) Color(0xFF1E2025) else Color(0xFFECEFF4)
    val cardBorder = if (isDark) Color(0xFF2B2E36) else Color(0xFFE0E4EC)
    val shape = RoundedCornerShape(20.dp)

    val cleanLang = codeData.language.trim().ifBlank { "text" }
    val headerLabel = buildString {
        if (!codeData.fileName.isNullOrBlank()) {
            append(codeData.fileName)
            if (!cleanLang.equals("text", ignoreCase = true) && !contains(cleanLang, ignoreCase = true)) {
                append(" · ")
                append(cleanLang.lowercase(Locale.US))
            }
        } else if (!cleanLang.equals("text", ignoreCase = true)) {
            append(cleanLang.lowercase(Locale.US))
        } else {
            append(codeData.label.ifBlank { "code" })
        }
    }

    val highlightedCode = remember(codeData.content, cleanLang, isDark) {
        highlightCodeSyntax(
            code = codeData.content,
            language = cleanLang,
            isDark = isDark
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(1.dp, cardBorder, shape)
            .testTag("agent_block_code_$blockId")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = headerLabel,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("agent_code_header_$blockId")
            )

            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDark) Color(0xFF2B2E36) else Color(0xFFE1E5EE))
                    .testTag("agent_code_copy_button_$blockId")
                    .clickable(role = Role.Button) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    codeData.fileName ?: cleanLang,
                                    codeData.content
                                )
                            )
                            copyFeedback = "Copied"
                        } else {
                            copyFeedback = "Copy failed"
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .semantics { contentDescription = "Copy $headerLabel code" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                AgentStrokeGlyph(
                    type = if (copyFeedback == "Copied") AgentGlyphType.CHECK else AgentGlyphType.COPY,
                    modifier = Modifier.size(13.dp),
                    color = if (copyFeedback == "Copied") AgentColors.Positive else AgentColors.Text
                )
                Text(
                    text = copyFeedback ?: "Copy",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (copyFeedback == "Copied") AgentColors.Positive else AgentColors.Text
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScroll)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("agent_code_content_$blockId")
        ) {
            SelectionContainer {
                Text(
                    text = highlightedCode,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp
                )
            }
        }
    }
}
