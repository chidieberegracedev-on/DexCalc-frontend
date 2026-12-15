package com.example.agent.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.agent.model.AgentCitationSource
import com.example.agent.model.AgentMediaListData
import com.example.agent.model.AgentMediaListItem
import com.example.agent.model.AgentMessage

// ---------------------------------------------------------------------------------------------
// Sources: compact chip under a reply (overlapping icons + "N sources") that opens a bottom sheet.
// Only sources that the backend verified came from real research reach this list.
// ---------------------------------------------------------------------------------------------

/** A source ready to display: https URL guaranteed, domain always present. */
internal data class DisplaySource(val title: String, val url: String, val domain: String, val faviconUrl: String?)

private fun normalizedKey(url: String): String =
    url.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore("#").trimEnd('/')

private fun domainOf(url: String): String =
    runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")

/** Distinct, openable sources of one reply, in the order the answer cited them. Never invents anything. */
internal fun collectReplySources(message: AgentMessage): List<DisplaySource> {
    val blocks = message.structuredResponse?.blocks.orEmpty()
    val seen = LinkedHashMap<String, DisplaySource>()
    for (block in blocks) {
        val sources: List<AgentCitationSource> = block.effectiveCitation?.sources.orEmpty()
        for (source in sources) {
            val url = source.url?.trim().orEmpty()
            if (!isTrustedHttpsUrl(url)) continue
            val key = normalizedKey(url)
            if (seen.containsKey(key)) continue
            val domain = source.domain?.trim()?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: domainOf(url)
            if (domain.isBlank()) continue
            seen[key] = DisplaySource(
                title = source.title.trim().ifBlank { domain },
                url = url,
                domain = domain,
                faviconUrl = source.faviconUrl?.takeIf { isTrustedHttpsUrl(it) }
                    ?: "https://www.google.com/s2/favicons?domain=$domain&sz=64"
            )
        }
    }
    return seen.values.toList()
}

@Composable
private fun SourceIcon(source: DisplaySource, size: androidx.compose.ui.unit.Dp, ring: Boolean, modifier: Modifier = Modifier) {
    val base = modifier
        .size(size)
        .clip(CircleShape)
        .background(AgentColors.Surface2)
        .then(if (ring) Modifier.border(2.dp, AgentColors.Background, CircleShape) else Modifier)
    Box(modifier = base, contentAlignment = Alignment.Center) {
        // Letter fallback sits underneath, so a missing or slow favicon never leaves an empty circle.
        Text(
            text = source.domain.firstOrNull()?.uppercaseChar()?.toString().orEmpty(),
            fontSize = (size.value * 0.46f).sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.Muted
        )
        if (source.faviconUrl != null) {
            AsyncImage(
                model = source.faviconUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(CircleShape)
            )
        }
    }
}

/** "[icon][icon] 7 sources" — at most three overlapping icons, one per distinct website. */
@Composable
internal fun AgentSourcesChip(messageId: String, sources: List<DisplaySource>, onClick: () -> Unit) {
    if (sources.isEmpty()) return
    val icons = sources.distinctBy { it.domain }.take(3)
    val label = if (sources.size == 1) "1 source" else "${sources.size} sources"
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "Show $label" }
            .testTag("agent_sources_chip_$messageId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box {
            icons.forEachIndexed { index, source ->
                SourceIcon(
                    source = source, size = 24.dp, ring = index > 0 || icons.size > 1,
                    modifier = Modifier.offset(x = (index * 15).dp).zIndex((icons.size - index).toFloat())
                )
            }
            // Reserve the horizontal space the offset icons occupy.
            Spacer(modifier = Modifier.width((24 + (icons.size - 1) * 15).dp).height(24.dp))
        }
        Text(text = label, fontFamily = AgentInterFontFamily, fontSize = 14.sp, color = AgentColors.Muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentSourcesSheet(sources: List<DisplaySource>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = sources.size > 5)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = AgentColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().testTag("agent_sources_sheet")) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDismiss)
                        .semantics { contentDescription = "Close sources" },
                    contentAlignment = Alignment.Center
                ) { Text("✕", fontSize = 18.sp, color = AgentColors.Text) }
                Text(
                    text = "Sources", fontFamily = AgentInterFontFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.width(40.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                itemsIndexed(sources, key = { index, source -> "${index}_${source.url}" }) { index, source ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .testTag("agent_source_row_$index"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = source.title, fontFamily = AgentInterFontFamily, fontSize = 16.sp, lineHeight = 21.sp,
                            fontWeight = FontWeight.Medium, color = AgentColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SourceIcon(source = source, size = 22.dp, ring = false)
                            Text(
                                text = source.domain, fontFamily = AgentInterFontFamily, fontSize = 14.sp,
                                color = AgentColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (index < sources.lastIndex) {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(AgentColors.Surface3))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// media_list: pictures inside the explanation, beside or above the point they belong to.
// ---------------------------------------------------------------------------------------------

@Composable
fun AgentMediaListBlock(blockId: String, title: String?, data: AgentMediaListData) {
    val items = data.items.filter { it.title.isNotBlank() || it.text.isNotBlank() }
    if (items.isEmpty()) return
    var viewing by remember(blockId) { mutableStateOf<AgentMediaListItem?>(null) }
    val context = LocalContext.current
    val feature = data.layout.equals("feature", ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth().testTag("agent_block_media_list_$blockId")) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title, fontFamily = AgentInterFontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = AgentColors.Text, modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        items.forEachIndexed { index, item ->
            val hasImage = isTrustedHttpsUrl(item.imageUrl)
            val openSource: (() -> Unit)? = item.sourceUrl?.takeIf { isTrustedHttpsUrl(it) }?.let { url ->
                { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            if (index > 0) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp).height(1.dp).background(AgentColors.Surface3))
            }
            if (feature || (item.size.equals("large", ignoreCase = true) && hasImage)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasImage) {
                        AsyncImage(
                            model = item.imageUrl,
                            contentDescription = item.imageAlt.ifBlank { item.title },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).height(if (item.size == "medium") 160.dp else 210.dp)
                                .clip(RoundedCornerShape(18.dp)).background(AgentColors.Surface2)
                                .clickable { viewing = item }
                                .testTag("agent_media_image_${blockId}_$index")
                        )
                    }
                    MediaItemText(item, openSource)
                }
            } else {
                // Small contextual thumbnail beside the text (the ChatGPT-style list).
                val imageSize = when (item.size.lowercase()) { "large" -> 120.dp; "medium" -> 104.dp; else -> 92.dp }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                    if (hasImage) {
                        AsyncImage(
                            model = item.imageUrl,
                            contentDescription = item.imageAlt.ifBlank { item.title },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(imageSize).clip(RoundedCornerShape(16.dp)).background(AgentColors.Surface2)
                                .clickable { viewing = item }
                                .testTag("agent_media_image_${blockId}_$index")
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) { MediaItemText(item, openSource) }
                }
            }
        }
    }

    viewing?.let { item ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xE6000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { viewing = null },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    AsyncImage(
                        model = item.imageUrl, contentDescription = item.imageAlt.ifBlank { item.title },
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)
                    )
                    val caption = listOfNotNull(item.title.takeIf { it.isNotBlank() }, item.sourceLabel?.takeIf { it.isNotBlank() }?.let { "Source: $it" })
                        .joinToString(" · ")
                    if (caption.isNotBlank()) {
                        Text(caption, color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaItemText(item: AgentMediaListItem, openSource: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (item.title.isNotBlank()) {
            Text(
                text = item.title, fontFamily = AgentInterFontFamily, fontSize = 16.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold, color = AgentColors.Text
            )
        }
        if (item.text.isNotBlank()) {
            Text(
                text = parseRichMarkdown(item.text), fontFamily = AgentInterFontFamily, fontSize = 15.sp, lineHeight = 22.sp,
                color = AgentColors.Text
            )
        }
        if (!item.badge.isNullOrBlank()) {
            Text(
                text = item.badge, fontFamily = AgentInterFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                color = AgentColors.Positive,
                modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(10.dp))
                    .background(AgentColors.Positive.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (!item.sourceLabel.isNullOrBlank() && openSource != null) {
            Text(
                text = item.sourceLabel, fontFamily = AgentInterFontFamily, fontSize = 12.sp, color = AgentColors.Muted,
                modifier = Modifier.clickable(onClick = openSource).padding(top = 2.dp)
            )
        }
    }
}


/** Minimal "loading your chat" cue: three softly pulsing dots, shown while a reopened chat catches up with the server. */
@Composable
fun AgentHistorySyncIndicator(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "history_sync_pulse")
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("agent_history_sync_indicator")
            .semantics { contentDescription = "Loading conversation" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    animation = androidx.compose.animation.core.tween(600, delayMillis = index * 150),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                ),
                label = "history_sync_dot_$index"
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Muted.copy(alpha = alpha))
            )
        }
    }
}
