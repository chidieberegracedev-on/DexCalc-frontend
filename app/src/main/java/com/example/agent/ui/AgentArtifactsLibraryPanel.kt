package com.example.agent.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentArtifactListItem
import com.example.agent.network.AgentApiResult
import com.example.agent.repository.AgentRepository
import com.example.ui.theme.LocalDexColors
import java.util.Locale
import java.util.concurrent.TimeUnit

@Immutable
private data class ArtifactsThemePalette(
    val isDark: Boolean,
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val chipUnselected: Color,
    val text: Color,
    val invertedText: Color,
    val muted: Color,
    val accent: Color
)

private val DarkArtifactsPalette = ArtifactsThemePalette(
    isDark = true,
    bg = Color(0xFF0E0E0F),
    surface1 = Color(0xFF1B1B1D),
    surface2 = Color(0xFF262628),
    chipUnselected = Color(0xFF1B1B1D),
    text = Color(0xFFF5F5F5),
    invertedText = Color(0xFF0E0E0F),
    muted = Color(0xFF8E8E93),
    accent = Color(0xFF22E07A)
)

private val LightArtifactsPalette = ArtifactsThemePalette(
    isDark = false,
    bg = Color(0xFFF7F8FA),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEF1F5),
    chipUnselected = Color(0xFFEAECEF),
    text = Color(0xFF101318),
    invertedText = Color(0xFFFFFFFF),
    muted = Color(0xFF647084),
    accent = Color(0xFF10A367)
)

internal fun resolvedArtifactsBackgroundColor(isDarkTheme: Boolean): Color =
    (if (isDarkTheme) DarkArtifactsPalette else LightArtifactsPalette).bg

internal fun resolvedArtifactsCardColor(isDarkTheme: Boolean): Color =
    (if (isDarkTheme) DarkArtifactsPalette else LightArtifactsPalette).surface1

private fun buildStrokeIcon(
    name: String,
    strokeWidth: Float = 1.9f,
    builder: androidx.compose.ui.graphics.vector.ImageVector.Builder.() -> Unit
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply(builder).build()

private val ArtifactsArrowBackIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsArrowBack") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(15f, 18f)
            lineTo(9f, 12f)
            lineTo(15f, 6f)
        }
    }
}

private val ArtifactsCheckIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsCheck") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(20f, 6f)
            lineTo(9f, 17f)
            lineTo(4f, 12f)
        }
    }
}

private val ArtifactsChevronRightIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsChevronRight") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(9f, 18f)
            lineTo(15f, 12f)
            lineTo(9f, 6f)
        }
    }
}

private val ArtifactsGlobeIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsGlobe") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // Outer circle
            moveTo(12f, 2f)
            arcTo(10f, 10f, 0f, true, true, 11.99f, 2f)
            close()
            // Equator
            moveTo(2f, 12f)
            horizontalLineTo(22f)
            // Meridian ellipse approximation
            moveTo(12f, 2f)
            curveTo(14.5f, 4.7f, 15.9f, 8.2f, 16f, 12f)
            curveTo(15.9f, 15.8f, 14.5f, 19.3f, 12f, 22f)
            curveTo(9.5f, 19.3f, 8.1f, 15.8f, 8f, 12f)
            curveTo(8.1f, 8.2f, 9.5f, 4.7f, 12f, 2f)
        }
    }
}

private val ArtifactsDocumentIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsDocument") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(14.5f, 2f)
            horizontalLineTo(6f)
            arcTo(2f, 2f, 0f, false, false, 4f, 4f)
            verticalLineTo(20f)
            arcTo(2f, 2f, 0f, false, false, 6f, 22f)
            horizontalLineTo(18f)
            arcTo(2f, 2f, 0f, false, false, 20f, 20f)
            verticalLineTo(7.5f)
            close()
            moveTo(14f, 2f)
            verticalLineTo(8f)
            horizontalLineTo(20f)
            moveTo(16f, 13f)
            horizontalLineTo(8f)
            moveTo(16f, 17f)
            horizontalLineTo(8f)
            moveTo(10f, 9f)
            horizontalLineTo(8f)
        }
    }
}

private val ArtifactsTableIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsTable") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(5f, 3f)
            horizontalLineTo(19f)
            arcTo(2f, 2f, 0f, false, true, 21f, 5f)
            verticalLineTo(19f)
            arcTo(2f, 2f, 0f, false, true, 19f, 21f)
            horizontalLineTo(5f)
            arcTo(2f, 2f, 0f, false, true, 3f, 19f)
            verticalLineTo(5f)
            arcTo(2f, 2f, 0f, false, true, 5f, 3f)
            close()
            moveTo(3f, 9f)
            horizontalLineTo(21f)
            moveTo(3f, 15f)
            horizontalLineTo(21f)
            moveTo(9f, 9f)
            verticalLineTo(21f)
        }
    }
}

private val ArtifactsCodeIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsCode") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(16f, 18f)
            lineTo(22f, 12f)
            lineTo(16f, 6f)
            moveTo(8f, 6f)
            lineTo(2f, 12f)
            lineTo(8f, 18f)
        }
    }
}

private val ArtifactsFileIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsFile") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(15f, 2f)
            horizontalLineTo(6f)
            arcTo(2f, 2f, 0f, false, false, 4f, 4f)
            verticalLineTo(20f)
            arcTo(2f, 2f, 0f, false, false, 6f, 22f)
            horizontalLineTo(18f)
            arcTo(2f, 2f, 0f, false, false, 20f, 20f)
            verticalLineTo(7f)
            close()
            moveTo(14f, 2f)
            verticalLineTo(7f)
            horizontalLineTo(20f)
        }
    }
}

private val ArtifactsFolderEmptyIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsFolderEmpty") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(20f, 20f)
            arcTo(2f, 2f, 0f, false, false, 22f, 18f)
            verticalLineTo(8f)
            arcTo(2f, 2f, 0f, false, false, 20f, 6f)
            horizontalLineTo(12.1f)
            arcTo(2f, 2f, 0f, false, true, 10.4f, 5.1f)
            lineTo(9.6f, 3.9f)
            arcTo(2f, 2f, 0f, false, false, 7.9f, 3f)
            horizontalLineTo(4f)
            arcTo(2f, 2f, 0f, false, false, 2f, 5f)
            verticalLineTo(18f)
            arcTo(2f, 2f, 0f, false, false, 4f, 20f)
            close()
        }
    }
}

private val ArtifactsRefreshIcon: ImageVector by lazy {
    buildStrokeIcon("ArtifactsRefresh") {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(3f, 12f)
            arcTo(9f, 9f, 0f, true, true, 5.64f, 18.36f)
            moveTo(3f, 21f)
            verticalLineTo(15f)
            horizontalLineTo(9f)
        }
    }
}

/** Loads up to `maxItems` of the user's artifacts across every chat (newest first), following the cursor. */
internal suspend fun loadAllArtifacts(repository: AgentRepository, maxItems: Int = 150): List<AgentArtifactListItem> {
    val items = ArrayList<AgentArtifactListItem>()
    var beforeCreatedAt: String? = null
    var beforeId: String? = null
    while (items.size < maxItems) {
        val result = repository.listArtifacts(limit = 50, beforeCreatedAt = beforeCreatedAt, beforeId = beforeId)
        if (result !is AgentApiResult.Success) {
            if (items.isEmpty()) throw IllegalStateException("Could not load artifacts")
            break
        }
        items += result.data.effectiveArtifacts
        val cursor = result.data.nextCursor
        if (!result.data.hasMore || cursor == null) break
        beforeCreatedAt = cursor.beforeCreatedAt
        beforeId = cursor.beforeId
    }
    return items.distinctBy { it.effectiveArtifactId }
}

private enum class ArtifactFilter(val label: String) { ALL("All"), WEBSITES("Websites"), DOCUMENTS("Documents"), FILES("Files") }

private fun AgentArtifactListItem.formatLabel(): String =
    (format?.takeIf { it.isNotBlank() } ?: artifactType?.takeIf { it.isNotBlank() }
        ?: fileName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() } ?: "FILE")
        .trim().uppercase(Locale.US)

private fun AgentArtifactListItem.matches(filter: ArtifactFilter): Boolean {
    val label = formatLabel()
    val isWebsite = artifactType.equals("website", true) || label == "WEBSITE"
    val isDocument = label in setOf("PDF", "DOCX", "DOC", "RTF", "ODT", "MD", "MARKDOWN", "TXT")
    return when (filter) {
        ArtifactFilter.ALL -> true
        ArtifactFilter.WEBSITES -> isWebsite
        ArtifactFilter.DOCUMENTS -> isDocument
        ArtifactFilter.FILES -> !isWebsite && !isDocument
    }
}

internal fun formatArtifactSize(bytes: Long?): String? {
    val size = bytes?.takeIf { it > 0 } ?: return null
    return when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", size / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
    }
}

internal fun formatArtifactAge(createdAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String? {
    if (createdAtMillis <= 0L) return null
    val minutes = TimeUnit.MILLISECONDS.toMinutes((nowMillis - createdAtMillis).coerceAtLeast(0))
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 60 * 24 -> "${minutes / 60}h ago"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d ago"
        else -> "${minutes / (60 * 24 * 7)}w ago"
    }
}

private fun iconForArtifactFormat(label: String, isWebsite: Boolean): ImageVector {
    if (isWebsite) return ArtifactsGlobeIcon
    return when (label) {
        "PDF", "DOCX", "DOC", "RTF", "ODT", "MD", "MARKDOWN", "TXT" -> ArtifactsDocumentIcon
        "XLSX", "XLS", "CSV", "TSV" -> ArtifactsTableIcon
        "JSON", "YAML", "YML", "XML", "HTML", "HTM", "CSS", "JS", "JSX", "TS", "TSX", "KT", "PY", "SQL" -> ArtifactsCodeIcon
        else -> ArtifactsFileIcon
    }
}

/**
 * Every file the agent has built for the user, across all chats, styled in the Dex Design Language
 * with full Dark and Light theme support. Tapping a card opens the full-screen viewer.
 */
@Composable
internal fun AgentArtifactsLibraryPanel(
    loadArtifacts: suspend () -> List<AgentArtifactListItem>,
    onBack: () -> Unit,
    onOpen: (AgentArtifactListItem) -> Unit,
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = LocalDexColors.current.isDark
) {
    val palette = if (isDarkTheme) DarkArtifactsPalette else LightArtifactsPalette

    var items by remember { mutableStateOf<List<AgentArtifactListItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(ArtifactFilter.ALL) }

    LaunchedEffect(reloadToken) {
        isLoading = true
        loadFailed = false
        runCatching { loadArtifacts() }
            .onSuccess { items = it }
            .onFailure { loadFailed = true }
        isLoading = false
    }

    val visible = remember(items, filter) { items.filter { it.matches(filter) } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("agent_artifacts_panel")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 20.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Back" }
                    .testTag("agent_artifacts_back_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.surface1),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ArtifactsArrowBackIcon,
                        contentDescription = null,
                        tint = palette.text,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Artifacts",
                fontFamily = AgentInterFontFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.44).sp,
                color = palette.text
            )
            if (items.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.surface2)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items.size.toString(),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.muted
                    )
                }
            }
        }

        if (items.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 20.dp)
            ) {
                items(ArtifactFilter.values().toList()) { option ->
                    val selected = option == filter
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) palette.text else palette.chipUnselected,
                        animationSpec = tween(durationMillis = 180),
                        label = "artifact_chip_bg"
                    )
                    val chipTextColor by animateColorAsState(
                        targetValue = if (selected) palette.invertedText else palette.text,
                        animationSpec = tween(durationMillis = 180),
                        label = "artifact_chip_text"
                    )
                    Row(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(chipBg)
                            .clickable(role = Role.Tab) { filter = option }
                            .padding(
                                start = if (selected) 12.dp else 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 8.dp
                            )
                            .testTag("agent_artifacts_filter_${option.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = ArtifactsCheckIcon,
                                contentDescription = null,
                                tint = chipTextColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = option.label,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = chipTextColor
                        )
                    }
                }
            }
        }

        when {
            isLoading && items.isEmpty() -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = palette.muted
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Loading your files…",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    color = palette.muted,
                    textAlign = TextAlign.Center
                )
            }

            loadFailed && items.isEmpty() -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.surface1),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ArtifactsRefreshIcon,
                        contentDescription = null,
                        tint = palette.muted,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Couldn’t load your files",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.text)
                        .clickable(role = Role.Button) { reloadToken++ }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Try again",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.invertedText
                    )
                }
            }

            items.isEmpty() -> CenteredEmptyState(
                text = "Websites, PDFs and files DexCalc AI builds for you will appear here.",
                palette = palette
            )

            visible.isEmpty() -> CenteredEmptyState(
                text = "Nothing in this filter yet.",
                palette = palette
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.effectiveArtifactId.ifBlank { it.hashCode().toString() } }) { item ->
                    ArtifactListCard(
                        item = item,
                        palette = palette,
                        onClick = { onOpen(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CenteredEmptyState(
    text: String,
    palette: ArtifactsThemePalette
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(palette.surface1),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = ArtifactsFolderEmptyIcon,
                contentDescription = null,
                tint = palette.muted,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = text,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = palette.muted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ArtifactListCard(
    item: AgentArtifactListItem,
    palette: ArtifactsThemePalette,
    onClick: () -> Unit
) {
    val label = item.formatLabel()
    val visual = artifactVisualFor(label)
    val meta = listOfNotNull(
        visual.kindLabel,
        formatArtifactSize(item.byteSize),
        item.version?.takeIf { it > 1 }?.let { "v$it" },
        formatArtifactAge(item.createdAt)
    ).joinToString(" · ")
    val iconTileBg = if (visual.isWebsite) {
        palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.12f)
    } else {
        palette.surface2
    }
    val iconTint = if (visual.isWebsite) palette.accent else palette.text
    val leadingIcon = iconForArtifactFormat(label = label, isWebsite = visual.isWebsite)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.surface1)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("agent_artifact_card_${item.effectiveArtifactId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconTileBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.effectiveTitle,
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = meta,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = ArtifactsChevronRightIcon,
            contentDescription = null,
            tint = palette.muted.copy(alpha = 0.72f),
            modifier = Modifier.size(16.dp)
        )
    }
}
