package com.example.agent.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentProject
import com.example.agent.model.AgentThreadMutationResult
import com.example.ui.theme.LocalDexColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

@Immutable
private data class HistoryThemePalette(
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val text1: Color,
    val text2: Color,
    val text3: Color,
    val accentGreen: Color,
    val accentAmber: Color,
    val dangerRed: Color,
    val border: Color,
    val drawerScrim: Color,
    val modalScrim: Color,
    val contextScrim: Color,
    val glassBg: Color,
    val glassBorder: Color,
    val searchGlassBg: Color,
    val inputBg: Color,
    val cancelBtnBg: Color,
    val toastBg: Color,
    val toastBorder: Color,
    val divider: Color,
    val pinTint: Color
)

private val DarkHistoryPalette = HistoryThemePalette(
    bg = Color(0xFF1E1E22),
    surface1 = Color(0xFF2A2A2F),
    surface2 = Color(0xFF3A3A40),
    text1 = Color(0xFFF2F2F7),
    text2 = Color(0xFF8E8E93),
    text3 = Color(0xFF636366),
    accentGreen = Color(0xFF14B866),
    accentAmber = Color(0xFFF5B94A),
    dangerRed = Color(0xFFFF453A),
    border = Color(0xFF34343A),
    drawerScrim = Color(0x8C000000),
    modalScrim = Color(0x6B000000),
    contextScrim = Color(0x59000000),
    glassBg = Color(0xF228282D),
    glassBorder = Color(0x1FFFFFFF),
    searchGlassBg = Color(0xE62C2C32),
    inputBg = Color(0xFF18181B),
    cancelBtnBg = Color(0xFF323237),
    toastBg = Color(0xF52E2E33),
    toastBorder = Color(0x24FFFFFF),
    divider = Color(0x12FFFFFF),
    pinTint = Color.White
)

private val LightHistoryPalette = HistoryThemePalette(
    bg = Color.White,
    surface1 = Color(0xFFF3F4F6),
    surface2 = Color(0xFFE5E7EB),
    text1 = Color(0xFF111318),
    text2 = Color(0xFF6B7280),
    text3 = Color(0xFF9CA3AF),
    accentGreen = Color(0xFF10A367),
    accentAmber = Color(0xFFD97706),
    dangerRed = Color(0xFFDC2626),
    border = Color(0xFFE5E7EB),
    drawerScrim = Color(0x52000000),
    modalScrim = Color(0x52000000),
    contextScrim = Color(0x47000000),
    glassBg = Color(0xFAFFFFFF),
    glassBorder = Color(0x14000000),
    searchGlassBg = Color(0xF5F3F4F6),
    inputBg = Color(0xFFF9FAFB),
    cancelBtnBg = Color(0xFFF3F4F6),
    toastBg = Color(0xFAFFFFFF),
    toastBorder = Color(0x1A000000),
    divider = Color(0x14000000),
    pinTint = Color(0xFF111318)
)

private val LocalHistoryPalette = staticCompositionLocalOf { DarkHistoryPalette }

private val HistoryBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.bg
private val HistorySurface1: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.surface1
private val HistorySurface2: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.surface2
private val HistoryText1: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.text1
private val HistoryText2: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.text2
private val HistoryText3: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.text3
private val HistoryAccentGreen: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.accentGreen
private val HistoryAccentAmber: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.accentAmber
private val HistoryDangerRed: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.dangerRed
private val HistoryBorder: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.border
private val HistoryDrawerScrim: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.drawerScrim
private val HistoryModalScrim: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.modalScrim
private val HistoryContextScrim: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.contextScrim
private val HistoryGlassBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.glassBg
private val HistoryGlassBorder: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.glassBorder
private val HistorySearchGlassBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.searchGlassBg
private val HistoryInputBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.inputBg
private val HistoryCancelBtnBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.cancelBtnBg
private val HistoryToastBg: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.toastBg
private val HistoryToastBorder: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.toastBorder
private val HistoryDivider: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.divider
private val HistoryPinTint: Color @Composable @ReadOnlyComposable get() = LocalHistoryPalette.current.pinTint

internal fun resolvedHistoryBackgroundColor(isDarkTheme: Boolean): Color =
    (if (isDarkTheme) DarkHistoryPalette else LightHistoryPalette).bg

/**
 * Custom round speech-bubble outline vector (`24dp x 24dp` viewport, `1.9f` stroke width)
 * so chat rows in the history list display a true circular/round chat bubble rather than
 * Material's rectangular `ChatBubbleOutline` / `Chat` boxes.
 */
private val RoundChatBubbleVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "RoundChatBubble",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).path(
        fill = null,
        stroke = SolidColor(Color.White),
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ) {
        // Lucide/Feather-style round circular speech bubble with bottom-left tail
        moveTo(21f, 11.5f)
        arcTo(8.38f, 8.38f, 0f, false, true, 20.1f, 15.3f)
        arcTo(8.5f, 8.5f, 0f, false, true, 12.5f, 20f)
        arcTo(8.38f, 8.38f, 0f, false, true, 8.7f, 19.1f)
        lineTo(3f, 21f)
        lineTo(4.9f, 15.3f)
        arcTo(8.38f, 8.38f, 0f, false, true, 4f, 11.5f)
        arcTo(8.5f, 8.5f, 0f, false, true, 8.7f, 3.9f)
        arcTo(8.38f, 8.38f, 0f, false, true, 12.5f, 3f)
        horizontalLineTo(13f)
        arcTo(8.48f, 8.48f, 0f, false, true, 21f, 11f)
        close()
    }.build()
}

/**
 * Pure time-label formatter for Chats History rows:
 * - Under 1 minute -> "Just now"
 * - Under 1 hour -> "N minutes ago" (singular "1 minute ago")
 * - Under 24 hours -> "N hours ago" (singular "1 hour ago")
 * - Under 7 days -> "N days ago" (singular "1 day ago")
 * - 7 days or older -> "MMM d, yyyy" (e.g., "Nov 18, 2026")
 */
fun formatChatHistoryTimeLabel(
    timestampMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): String {
    if (timestampMillis <= 0L) return "Just now"
    val diffMs = (nowMillis - timestampMillis).coerceAtLeast(0L)
    val minuteMs = 60_000L
    val hourMs = 60L * minuteMs
    val dayMs = 24L * hourMs

    return when {
        diffMs < minuteMs -> "Just now"
        diffMs < hourMs -> {
            val mins = (diffMs / minuteMs).coerceAtLeast(1L)
            if (mins == 1L) "1 minute ago" else "$mins minutes ago"
        }
        diffMs < dayMs -> {
            val hours = (diffMs / hourMs).coerceAtLeast(1L)
            if (hours == 1L) "1 hour ago" else "$hours hours ago"
        }
        diffMs < 7L * dayMs -> {
            val days = (diffMs / dayMs).coerceAtLeast(1L)
            if (days == 1L) "1 day ago" else "$days days ago"
        }
        else -> {
            SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(timestampMillis))
        }
    }
}

/**
 * Date bucket classification in the user's local calendar timezone matching the HTML reference:
 * - 0 days -> "Today"
 * - 1 day -> "Yesterday"
 * - 2..6 days -> "Earlier this week"
 * - >= 7 days -> "Older"
 */
internal fun classifyChatHistoryDateBucket(
    timestampMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    if (timestampMillis <= 0L) return "Today"
    val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val itemDate: LocalDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
    val dayDiff = ChronoUnit.DAYS.between(itemDate, today).coerceAtLeast(0L)
    return when {
        dayDiff == 0L -> "Today"
        dayDiff == 1L -> "Yesterday"
        dayDiff <= 6L -> "Earlier this week"
        else -> "Older"
    }
}

/**
 * Deduplicates pinned threads from regular date-grouped active threads.
 * Pinned threads (up to [pinLimit], ordered by `pinnedAt` descending) are returned first,
 * and excluded by ID from the regular active list so a pinned chat never renders twice.
 */
internal fun partitionPinnedAndRegularActiveThreads(
    threads: List<AgentConversationThread>,
    explicitPinnedThreads: List<AgentConversationThread> = emptyList(),
    pinLimit: Int = 5
): Pair<List<AgentConversationThread>, List<AgentConversationThread>> {
    val activeAll = threads.filter { !it.isIncognito && !it.isArchived }
    val pinnedFromExplicit = explicitPinnedThreads.filter { !it.isIncognito && !it.isArchived }
    val combinedPinnedById = LinkedHashMap<String, AgentConversationThread>()
    pinnedFromExplicit.forEach { t ->
        combinedPinnedById[t.conversationId] = if (t.pinnedAt != null && t.pinnedAt > 0L) {
            t
        } else {
            t.copy(pinnedAt = t.updatedAt.coerceAtLeast(1L))
        }
    }
    activeAll.filter { it.isPinned }.forEach { t ->
        if (!combinedPinnedById.containsKey(t.conversationId)) {
            combinedPinnedById[t.conversationId] = t
        }
    }
    val pinnedSorted = combinedPinnedById.values
        .sortedWith(
            compareByDescending<AgentConversationThread> { it.pinnedAt ?: 0L }
                .thenByDescending { it.updatedAt }
        )
        .take(pinLimit.coerceAtLeast(1))
    val pinnedIdSet = pinnedSorted.map { it.conversationId }.toSet()
    val regularSorted = activeAll
        .filterNot { it.conversationId in pinnedIdSet || it.isPinned }
        .sortedByDescending { it.updatedAt }
    return pinnedSorted to regularSorted
}

private sealed class HistorySubPanelMode {
    data object ProjectsList : HistorySubPanelMode()
    data class ProjectDetail(val projectId: String) : HistorySubPanelMode()
    data object ArchivedList : HistorySubPanelMode()
}

private data class HistoryToastData(
    val message: String,
    val undoThreadIds: List<String> = emptyList()
)

/**
 * Native Jetpack Compose implementation of the DexCalc AI Chat History drawer & full-screen panel.
 * Matches `DexCalc · Chat history.html` and the backend organization contract without modifying
 * the chat home screen, composer, or message rendering.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgentChatsHistoryScreen(
    threads: List<AgentConversationThread>,
    isDarkTheme: Boolean = LocalDexColors.current.isDark,
    pinnedThreads: List<AgentConversationThread> = emptyList(),
    archivedThreads: List<AgentConversationThread> = emptyList(),
    archivedCount: Int? = null,
    hasMoreArchivedThreads: Boolean = false,
    isLoadingArchivedThreads: Boolean = false,
    projects: List<AgentProject> = emptyList(),
    projectThreadsByProjectId: Map<String, List<AgentConversationThread>> = emptyMap(),
    hasMoreProjectThreadsByProjectId: Map<String, Boolean> = emptyMap(),
    isLoadingProjectThreads: Boolean = false,
    activeConversationId: String? = null,
    pinLimit: Int = 5,
    hasMoreThreads: Boolean = false,
    isLoadingMoreThreads: Boolean = false,
    isRefreshingThreads: Boolean = false,
    historyErrorMessage: String? = null,
    onRetryHistory: (() -> Unit)? = null,
    onLoadMoreThreads: (() -> Unit)? = null,
    onOpenArchivedView: (() -> Unit)? = null,
    onLoadMoreArchivedThreads: (() -> Unit)? = null,
    onOpenProjectsView: (() -> Unit)? = null,
    onLoadArtifacts: (suspend () -> List<com.example.agent.model.AgentArtifactListItem>)? = null,
    onOpenArtifact: ((com.example.agent.model.AgentArtifactListItem) -> Unit)? = null,
    onOpenProjectDetailView: ((projectId: String) -> Unit)? = null,
    onLoadMoreProjectThreads: ((projectId: String) -> Unit)? = null,
    onBackClick: () -> Unit,
    onSelectThread: (String) -> Unit,
    onNewChatClick: () -> Unit,
    onSearchThreads: (suspend (String) -> List<AgentConversationThread>)? = null,
    onSearchArchivedThreads: (suspend (String) -> List<AgentConversationThread>)? = null,
    onRenameThread: ((threadId: String, newTitle: String) -> Unit)? = null,
    onPinThread: ((threadId: String, onResult: (Result<AgentThreadMutationResult?>) -> Unit) -> Unit)? = null,
    onUnpinThread: ((threadId: String, onResult: (Result<AgentThreadMutationResult?>) -> Unit) -> Unit)? = null,
    onArchiveThreads: ((threadIds: List<String>, onResult: (Result<Int>) -> Unit) -> Unit)? = null,
    onUnarchiveThreads: ((threadIds: List<String>, onResult: (Result<Int>) -> Unit) -> Unit)? = null,
    onMoveThreadsToProject: ((threadIds: List<String>, projectId: String?, onResult: (Result<Unit>) -> Unit) -> Unit)? = null,
    onCreateProject: ((name: String, threadIds: List<String>, onResult: (Result<AgentProject>) -> Unit) -> Unit)? = null,
    onBuildShareText: (suspend (threadId: String) -> String?)? = null,
    onDeleteThread: ((threadId: String) -> Unit)? = null,
    onDeleteThreads: ((threadIds: Set<String>) -> Unit)? = null,
    onDeleteThreadsWithResult: ((threadIds: Set<String>, onResult: (Result<Set<String>>) -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var isFullWidth by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedThreadIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var subPanelMode by remember { mutableStateOf<HistorySubPanelMode?>(null) }
    var showArtifactsPanel by remember { mutableStateOf(false) }

    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<AgentConversationThread>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }

    var archivedSearchQuery by remember { mutableStateOf("") }
    var archivedSearchResults by remember { mutableStateOf<List<AgentConversationThread>>(emptyList()) }

    // Optimistic / confirmed local state overlays so list, projects, and sub-panels update immediately
    var localPinnedAtOverrides by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var localArchivedAtOverrides by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var localProjectIdOverrides by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var localTitleOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var localDeletedThreadIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var localCreatedProjects by remember { mutableStateOf<List<AgentProject>>(emptyList()) }

    // Context menu & modal sheets state
    var contextMenuThread by remember { mutableStateOf<AgentConversationThread?>(null) }
    var renameTargetThread by remember { mutableStateOf<AgentConversationThread?>(null) }
    var renameDraftText by remember { mutableStateOf("") }
    var deleteConfirmIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteConfirmSingleTitle by remember { mutableStateOf<String?>(null) }
    var moveTargetThreadIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showMoveProjectSheet by remember { mutableStateOf(false) }
    var showNewProjectSheet by remember { mutableStateOf(false) }
    var newProjectDraftName by remember { mutableStateOf("") }
    var pendingThreadIdsForNewProject by remember { mutableStateOf<List<String>>(emptyList()) }
    var showPinLimitSheet by remember { mutableStateOf(false) }

    var activeToast by remember { mutableStateOf<HistoryToastData?>(null) }

    fun showToast(message: String, undoThreadIds: List<String> = emptyList()) {
        activeToast = HistoryToastData(message = message, undoThreadIds = undoThreadIds)
    }

    LaunchedEffect(activeToast) {
        val current = activeToast ?: return@LaunchedEffect
        delay(if (current.undoThreadIds.isNotEmpty()) 4200L else 2400L)
        if (activeToast == current) {
            activeToast = null
        }
    }

    val listState = rememberLazyListState()

    BackHandler {
        when {
            showArtifactsPanel -> showArtifactsPanel = false
            contextMenuThread != null -> contextMenuThread = null
            showPinLimitSheet -> showPinLimitSheet = false
            showNewProjectSheet -> showNewProjectSheet = false
            showMoveProjectSheet -> showMoveProjectSheet = false
            renameTargetThread != null -> renameTargetThread = null
            deleteConfirmIds.isNotEmpty() -> deleteConfirmIds = emptySet()
            subPanelMode is HistorySubPanelMode.ProjectDetail -> {
                subPanelMode = HistorySubPanelMode.ProjectsList
            }
            subPanelMode != null -> {
                subPanelMode = null
                archivedSearchQuery = ""
            }
            isSelectionMode -> {
                isSelectionMode = false
                selectedThreadIds = emptySet()
            }
            isSearchActive -> {
                isSearchActive = false
                searchQuery = ""
                searchResults = emptyList()
            }
            else -> onBackClick()
        }
    }

    fun applyLocalOverrides(t: AgentConversationThread): AgentConversationThread? {
        if (t.isIncognito || t.conversationId in localDeletedThreadIds) return null
        var cur = t
        if (localTitleOverrides.containsKey(t.conversationId)) {
            cur = cur.copy(title = localTitleOverrides[t.conversationId] ?: cur.title)
        }
        if (localArchivedAtOverrides.containsKey(t.conversationId)) {
            val arch = localArchivedAtOverrides[t.conversationId]
            cur = cur.copy(
                archivedAt = arch,
                pinnedAt = if (arch != null) null else cur.pinnedAt
            )
        }
        if (localPinnedAtOverrides.containsKey(t.conversationId) && cur.archivedAt == null) {
            cur = cur.copy(pinnedAt = localPinnedAtOverrides[t.conversationId])
        }
        if (localProjectIdOverrides.containsKey(t.conversationId)) {
            cur = cur.copy(projectId = localProjectIdOverrides[t.conversationId])
        }
        return cur
    }

    val baseKnownThreadsById = remember(threads, archivedThreads, projectThreadsByProjectId) {
        val map = LinkedHashMap<String, AgentConversationThread>()
        (threads + archivedThreads + projectThreadsByProjectId.values.flatten()).forEach { t ->
            if (!t.isIncognito && !map.containsKey(t.conversationId)) {
                map[t.conversationId] = t
            }
        }
        map
    }

    // Apply local overrides over passed props
    val effectiveAllThreads = remember(
        threads,
        archivedThreads,
        localPinnedAtOverrides,
        localArchivedAtOverrides,
        localProjectIdOverrides,
        localTitleOverrides,
        localDeletedThreadIds
    ) {
        val combinedById = LinkedHashMap<String, AgentConversationThread>()
        (threads + archivedThreads).forEach { t ->
            val updated = applyLocalOverrides(t) ?: return@forEach
            combinedById[updated.conversationId] = updated
        }
        combinedById.values.toList()
    }

    val effectiveProjects = remember(
        projects,
        localCreatedProjects,
        baseKnownThreadsById,
        localArchivedAtOverrides,
        localProjectIdOverrides,
        localDeletedThreadIds
    ) {
        val byId = LinkedHashMap<String, AgentProject>()
        (localCreatedProjects + projects).forEach { p ->
            if (!byId.containsKey(p.id)) {
                byId[p.id] = p
            }
        }
        val baseCounts = baseKnownThreadsById.values
            .filter { !it.isArchived && !it.projectId.isNullOrBlank() }
            .groupingBy { it.projectId!! }
            .eachCount()
        val currentCounts = baseKnownThreadsById.values
            .mapNotNull { applyLocalOverrides(it) }
            .filter { !it.isArchived && !it.projectId.isNullOrBlank() }
            .groupingBy { it.projectId!! }
            .eachCount()
        byId.values.map { p ->
            val baseCount = baseCounts[p.id] ?: 0
            val currentCount = currentCounts[p.id] ?: 0
            val delta = currentCount - baseCount
            val resolvedCount = when {
                delta != 0 -> (p.threadCount + delta).coerceAtLeast(0)
                p.threadCount == 0 && currentCount > 0 -> currentCount
                else -> p.threadCount.coerceAtLeast(0)
            }
            p.copy(threadCount = resolvedCount)
        }
    }

    val projectNameById = remember(effectiveProjects) {
        effectiveProjects.associate { it.id to it.name }
    }

    val (dedupedPinnedThreads, dedupedRegularThreads) = remember(
        effectiveAllThreads,
        pinnedThreads,
        localPinnedAtOverrides,
        localArchivedAtOverrides,
        localProjectIdOverrides,
        localTitleOverrides,
        localDeletedThreadIds,
        pinLimit
    ) {
        val effectiveExplicitPinned = pinnedThreads.mapNotNull { t ->
            if (t.isIncognito || t.conversationId in localDeletedThreadIds) return@mapNotNull null
            val overrideArch = if (localArchivedAtOverrides.containsKey(t.conversationId)) {
                localArchivedAtOverrides[t.conversationId]
            } else {
                t.archivedAt
            }
            if (overrideArch != null) return@mapNotNull null
            val overridePin = if (localPinnedAtOverrides.containsKey(t.conversationId)) {
                localPinnedAtOverrides[t.conversationId]
            } else {
                t.pinnedAt ?: t.updatedAt.coerceAtLeast(1L)
            }
            if (overridePin == null) return@mapNotNull null
            val overrideTitle = localTitleOverrides[t.conversationId] ?: t.title
            val overrideProj = if (localProjectIdOverrides.containsKey(t.conversationId)) {
                localProjectIdOverrides[t.conversationId]
            } else {
                t.projectId
            }
            t.copy(
                title = overrideTitle,
                pinnedAt = overridePin,
                archivedAt = null,
                projectId = overrideProj
            )
        }
        partitionPinnedAndRegularActiveThreads(
            threads = effectiveAllThreads,
            explicitPinnedThreads = effectiveExplicitPinned,
            pinLimit = pinLimit
        )
    }

    val effectiveActiveThreads = remember(dedupedPinnedThreads, dedupedRegularThreads) {
        dedupedPinnedThreads + dedupedRegularThreads
    }

    val effectiveProjectThreadsByProjectId = remember(
        effectiveProjects,
        effectiveActiveThreads,
        projectThreadsByProjectId,
        localPinnedAtOverrides,
        localArchivedAtOverrides,
        localProjectIdOverrides,
        localTitleOverrides,
        localDeletedThreadIds
    ) {
        val allProjectIds = (effectiveProjects.map { it.id } + projectThreadsByProjectId.keys).distinct()
        allProjectIds.associateWith { projId ->
            val byId = LinkedHashMap<String, AgentConversationThread>()
            effectiveActiveThreads
                .filter { !it.isArchived && it.projectId == projId }
                .forEach { byId[it.conversationId] = it }
            projectThreadsByProjectId[projId].orEmpty().forEach { synced ->
                val resolved = applyLocalOverrides(synced)
                if (resolved != null && !resolved.isArchived && resolved.projectId == projId) {
                    byId.putIfAbsent(resolved.conversationId, resolved)
                }
            }
            byId.values.sortedByDescending { it.updatedAt }
        }
    }

    val effectiveArchivedThreads = remember(effectiveAllThreads) {
        effectiveAllThreads
            .filter { it.isArchived }
            .sortedWith(
                compareByDescending<AgentConversationThread> { it.archivedAt ?: 0L }
                    .thenByDescending { it.updatedAt }
            )
    }

    val verifiedArchivedCount: Int? = remember(
        archivedCount,
        archivedThreads,
        effectiveArchivedThreads,
        localArchivedAtOverrides,
        localDeletedThreadIds
    ) {
        val baseArchivedIds = archivedThreads.map { it.conversationId }.toSet()
        val deletedArchivedCount = localDeletedThreadIds.count { it in baseArchivedIds }
        when {
            localArchivedAtOverrides.isNotEmpty() || deletedArchivedCount > 0 -> {
                val base = (archivedCount ?: baseArchivedIds.size) - deletedArchivedCount
                val addedArchived = localArchivedAtOverrides.count { (id, v) -> v != null && id !in baseArchivedIds && id !in localDeletedThreadIds }
                val restoredArchived = localArchivedAtOverrides.count { (id, v) -> v == null && id in baseArchivedIds && id !in localDeletedThreadIds }
                (base + addedArchived - restoredArchived).coerceAtLeast(effectiveArchivedThreads.size).coerceAtLeast(0)
            }
            archivedCount != null -> archivedCount.coerceAtLeast(0)
            effectiveArchivedThreads.isNotEmpty() -> effectiveArchivedThreads.size
            else -> null
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isSearchActive, searchQuery, effectiveActiveThreads) {
        if (!isSearchActive) return@LaunchedEffect
        val q = searchQuery.trim()
        if (q.isBlank()) {
            searchResults = effectiveActiveThreads
            isSearching = false
            return@LaunchedEffect
        }
        val localFiltered = effectiveActiveThreads.filter { t ->
            t.title.contains(q, ignoreCase = true) ||
                t.subtitle.contains(q, ignoreCase = true) ||
                t.messages.any { it.content.contains(q, ignoreCase = true) }
        }
        searchResults = localFiltered
        if (q.length >= 2 && onSearchThreads != null) {
            isSearching = true
            delay(200L)
            val remoteMatches = runCatching { onSearchThreads(q) }.getOrDefault(localFiltered)
            searchResults = remoteMatches.mapNotNull { applyLocalOverrides(it) }.filter { !it.isArchived }
            isSearching = false
        }
    }

    LaunchedEffect(subPanelMode, archivedSearchQuery, effectiveArchivedThreads) {
        if (subPanelMode != HistorySubPanelMode.ArchivedList) return@LaunchedEffect
        val q = archivedSearchQuery.trim()
        if (q.isBlank()) {
            archivedSearchResults = effectiveArchivedThreads
            return@LaunchedEffect
        }
        val localFiltered = effectiveArchivedThreads.filter { t ->
            t.title.contains(q, ignoreCase = true) ||
                t.subtitle.contains(q, ignoreCase = true) ||
                t.messages.any { it.content.contains(q, ignoreCase = true) }
        }
        archivedSearchResults = if (onSearchArchivedThreads != null) {
            runCatching { onSearchArchivedThreads(q) }
                .getOrDefault(localFiltered)
                .mapNotNull { applyLocalOverrides(it) }
                .filter { it.isArchived }
        } else {
            localFiltered
        }
    }

    val isFilteringBySearch = isSearchActive && searchQuery.trim().isNotEmpty()
    val displayedSearchThreads = remember(
        isFilteringBySearch,
        searchResults,
        effectiveActiveThreads,
        localPinnedAtOverrides,
        localArchivedAtOverrides,
        localProjectIdOverrides,
        localTitleOverrides,
        localDeletedThreadIds
    ) {
        if (isFilteringBySearch) {
            searchResults
                .mapNotNull { applyLocalOverrides(it) }
                .filter { !it.isArchived }
                .sortedByDescending { it.updatedAt }
        } else {
            effectiveActiveThreads
        }
    }

    val groupedRegularSections = remember(dedupedRegularThreads) {
        val bucketOrder = listOf("Today", "Yesterday", "Earlier this week", "Older")
        val byBucket = dedupedRegularThreads.groupBy { thread ->
            classifyChatHistoryDateBucket(thread.updatedAt)
        }
        bucketOrder.mapNotNull { label ->
            val items = byBucket[label].orEmpty()
            if (items.isNotEmpty()) label to items else null
        }
    }

    // Infinite scroll near bottom for paginated account threads (`mode=threads&limit=50`)
    val shouldLoadMore by remember(
        hasMoreThreads,
        isLoadingMoreThreads,
        isFilteringBySearch,
        effectiveActiveThreads.size
    ) {
        derivedStateOf {
            if (isFilteringBySearch || !hasMoreThreads || isLoadingMoreThreads || effectiveActiveThreads.isEmpty()) {
                false
            } else {
                val totalItems = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                totalItems > 0 && lastVisible >= (totalItems - 4).coerceAtLeast(0)
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMoreThreads?.invoke()
        }
    }

    val targetPanelFraction by animateFloatAsState(
        targetValue = if (isFullWidth) 1f else 0.88f,
        animationSpec = tween(durationMillis = 260),
        label = "historyPanelWidthFraction"
    )
    val panelCornerRadius = if (isFullWidth) 0.dp else 28.dp

    // Actions helpers
    fun handlePinToggle(thread: AgentConversationThread) {
        val currentlyPinned = thread.isPinned
        if (currentlyPinned) {
            if (onUnpinThread != null) {
                onUnpinThread(thread.conversationId) { res ->
                    res.onSuccess {
                        localPinnedAtOverrides = localPinnedAtOverrides + (thread.conversationId to null)
                        showToast("Unpinned")
                    }.onFailure { err ->
                        showToast(err.message ?: "Couldn't unpin chat")
                    }
                }
            } else {
                localPinnedAtOverrides = localPinnedAtOverrides + (thread.conversationId to null)
                showToast("Unpinned")
            }
        } else {
            if (dedupedPinnedThreads.size >= pinLimit && dedupedPinnedThreads.none { it.conversationId == thread.conversationId }) {
                showPinLimitSheet = true
                return
            }
            if (onPinThread != null) {
                onPinThread(thread.conversationId) { res ->
                    res.onSuccess {
                        localPinnedAtOverrides = localPinnedAtOverrides + (thread.conversationId to System.currentTimeMillis())
                        showToast("Pinned to top")
                    }.onFailure { err ->
                        val msg = err.message.orEmpty()
                        if (msg.contains("PIN_LIMIT_REACHED", ignoreCase = true) ||
                            msg.contains("pin up to 5", ignoreCase = true)
                        ) {
                            showPinLimitSheet = true
                        } else {
                            val cleanReason = msg.substringAfter(": ", msg).trim()
                                .takeIf { it.isNotBlank() && it.length <= 90 }
                            showToast(cleanReason ?: "Couldn't pin chat")
                        }
                    }
                }
            } else {
                localPinnedAtOverrides = localPinnedAtOverrides + (thread.conversationId to System.currentTimeMillis())
                showToast("Pinned to top")
            }
        }
    }

    fun handleArchiveThreads(ids: List<String>) {
        val cleanIds = ids.distinct()
        if (cleanIds.isEmpty()) return
        val toastLabel = if (cleanIds.size == 1) "Archived" else "${cleanIds.size} chats archived"
        if (onArchiveThreads != null) {
            onArchiveThreads(cleanIds) { res ->
                res.onSuccess {
                    val now = System.currentTimeMillis()
                    localArchivedAtOverrides = localArchivedAtOverrides + cleanIds.associateWith { now }
                    localPinnedAtOverrides = localPinnedAtOverrides + cleanIds.associateWith { null }
                    if (isSelectionMode) {
                        isSelectionMode = false
                        selectedThreadIds = emptySet()
                    }
                    showToast(message = toastLabel, undoThreadIds = cleanIds)
                }.onFailure { err ->
                    showToast(err.message ?: "Couldn't archive chat")
                }
            }
        } else {
            val now = System.currentTimeMillis()
            localArchivedAtOverrides = localArchivedAtOverrides + cleanIds.associateWith { now }
            localPinnedAtOverrides = localPinnedAtOverrides + cleanIds.associateWith { null }
            if (isSelectionMode) {
                isSelectionMode = false
                selectedThreadIds = emptySet()
            }
            showToast(message = toastLabel, undoThreadIds = cleanIds)
        }
    }

    fun handleUnarchiveThreads(ids: List<String>, customToast: String = "Restored") {
        val cleanIds = ids.distinct()
        if (cleanIds.isEmpty()) return
        if (onUnarchiveThreads != null) {
            onUnarchiveThreads(cleanIds) { res ->
                res.onSuccess {
                    localArchivedAtOverrides = localArchivedAtOverrides + cleanIds.associateWith { null }
                    showToast(customToast)
                }.onFailure { err ->
                    showToast(err.message ?: "Couldn't restore chat")
                }
            }
        } else {
            localArchivedAtOverrides = localArchivedAtOverrides + cleanIds.associateWith { null }
            showToast(customToast)
        }
    }

    fun handleShareThread(thread: AgentConversationThread) {
        coroutineScope.launch {
            val exportText = runCatching {
                onBuildShareText?.invoke(thread.conversationId)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: buildString {
                append(thread.title.ifBlank { "Conversation" })
                if (thread.subtitle.isNotBlank()) {
                    append("\n\n").append(thread.subtitle)
                }
            }
            runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, thread.title.ifBlank { "DexCalc Conversation" })
                    putExtra(Intent.EXTRA_TEXT, exportText)
                }
                val chooser = Intent.createChooser(sendIntent, "Share chat").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }.onFailure {
                showToast("Unable to open share sheet")
            }
        }
    }

    val historyPalette = if (isDarkTheme) DarkHistoryPalette else LightHistoryPalette
    CompositionLocalProvider(LocalHistoryPalette provides historyPalette) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("agent_history_page")
    ) {
        // Dark scrim over the underlying live chat screen (`rgba(0,0,0,0.55)`)
        if (!isFullWidth) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HistoryDrawerScrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBackClick
                    )
                    .testTag("agent_history_scrim")
            )
        }

        // Right-aligned History Panel (88% drawer by default, 100% when expanded)
        val panelShape = RoundedCornerShape(
            topStart = panelCornerRadius,
            bottomStart = panelCornerRadius,
            topEnd = 0.dp,
            bottomEnd = 0.dp
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(targetPanelFraction)
                .clip(panelShape)
                .background(HistoryBg)
                .then(
                    if (!isFullWidth) {
                        Modifier.border(
                            width = 1.dp,
                            color = HistoryBorder,
                            shape = panelShape
                        )
                    } else {
                        Modifier
                    }
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("agent_history_drawer_panel")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header (Normal vs Selection Mode)
                HistoryTopHeader(
                    isSelectionMode = isSelectionMode,
                    isFullWidth = isFullWidth,
                    selectedCount = selectedThreadIds.size,
                    onBackClick = onBackClick,
                    onEnterSelectionMode = {
                        isSelectionMode = true
                        selectedThreadIds = emptySet()
                    },
                    onExitSelectionMode = {
                        isSelectionMode = false
                        selectedThreadIds = emptySet()
                    },
                    onSelectAllClick = {
                        val allIds = effectiveActiveThreads.map { it.conversationId }.toSet()
                        selectedThreadIds = if (selectedThreadIds.size == allIds.size) {
                            emptySet()
                        } else {
                            allIds
                        }
                    },
                    onToggleFullWidth = { isFullWidth = !isFullWidth }
                )

                // Main Scrollable Content Area
                val showEmptyOrErrorState = if (isFilteringBySearch) {
                    displayedSearchThreads.isEmpty() && !isSearching
                } else {
                    effectiveActiveThreads.isEmpty() && !isSearching
                }

                if (showEmptyOrErrorState && !isFilteringBySearch && !historyErrorMessage.isNullOrBlank()) {
                    // Network error state with Retry button
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("agent_chats_error_state")
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = historyErrorMessage,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            color = HistoryText2
                        )
                        if (onRetryHistory != null) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(HistorySurface1)
                                    .border(1.dp, HistoryBorder, RoundedCornerShape(24.dp))
                                    .clickable(role = Role.Button) { onRetryHistory() }
                                    .padding(horizontal = 24.dp, vertical = 12.dp)
                                    .testTag("agent_chats_retry_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Retry",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HistoryText1
                                )
                            }
                        }
                    }
                } else if (showEmptyOrErrorState && !isFilteringBySearch && isRefreshingThreads) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("agent_chats_loading_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = HistoryText2
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("agent_chats_list"),
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = 4.dp,
                            bottom = 110.dp
                        )
                    ) {
                        if (!isFilteringBySearch && !historyErrorMessage.isNullOrBlank()) {
                            item(key = "chats_error_banner") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("agent_chats_error_banner")
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(HistorySurface1)
                                        .border(1.dp, HistoryBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = historyErrorMessage,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 13.sp,
                                        color = HistoryText2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (onRetryHistory != null) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(role = Role.Button) { onRetryHistory() }
                                                .padding(horizontal = 10.dp)
                                                .testTag("agent_chats_retry_btn"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Retry",
                                                fontFamily = AgentInterFontFamily,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = HistoryText1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Top Navigation Entry Rows: Projects & Archived (when not searching and not in selection mode)
                        if (!isFilteringBySearch && !isSelectionMode) {
                            item(key = "nav_projects_row") {
                                HistoryNavEntryRow(
                                    icon = Icons.Outlined.Folder,
                                    label = "Projects",
                                    countText = effectiveProjects.size.toString(),
                                    testTag = "agent_chats_nav_projects",
                                    onClick = {
                                        onOpenProjectsView?.invoke()
                                        subPanelMode = HistorySubPanelMode.ProjectsList
                                    }
                                )
                            }
                            item(key = "nav_archived_row") {
                                HistoryNavEntryRow(
                                    icon = Icons.Outlined.Archive,
                                    label = "Archived",
                                    countText = verifiedArchivedCount?.toString(),
                                    testTag = "agent_chats_nav_archived",
                                    onClick = {
                                        onOpenArchivedView?.invoke()
                                        subPanelMode = HistorySubPanelMode.ArchivedList
                                    }
                                )
                            }
                            if (onLoadArtifacts != null) {
                                item(key = "nav_artifacts_row") {
                                    HistoryNavEntryRow(
                                        icon = Icons.Outlined.Folder,
                                        label = "Artifacts",
                                        countText = null,
                                        testTag = "agent_chats_nav_artifacts",
                                        onClick = { showArtifactsPanel = true }
                                    )
                                }
                            }
                        }

                        if (isFilteringBySearch) {
                            if (displayedSearchThreads.isEmpty() && !isSearching) {
                                item(key = "search_empty_state") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 56.dp)
                                            .testTag("agent_chats_empty_state"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No chats match \"${searchQuery.trim()}\"",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 15.sp,
                                            color = HistoryText3
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = displayedSearchThreads,
                                    key = { "search_${it.conversationId}" }
                                ) { thread ->
                                    val isSelected = thread.conversationId in selectedThreadIds
                                    val isOpenNow = !isSelectionMode &&
                                        !activeConversationId.isNullOrBlank() &&
                                        thread.conversationId == activeConversationId
                                    ChatHistoryRowItem(
                                        thread = thread,
                                        isPinnedRow = thread.isPinned,
                                        isOpenNow = isOpenNow,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        projectName = thread.projectId?.let { projectNameById[it] },
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedThreadIds = if (isSelected) {
                                                    selectedThreadIds - thread.conversationId
                                                } else {
                                                    selectedThreadIds + thread.conversationId
                                                }
                                            } else {
                                                onSelectThread(thread.conversationId)
                                            }
                                        },
                                        onLongClick = {
                                            if (!isSelectionMode) {
                                                runCatching {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                                contextMenuThread = thread
                                            }
                                        }
                                    )
                                }
                            }
                        } else if (effectiveActiveThreads.isEmpty()) {
                            item(key = "active_empty_state") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 56.dp)
                                        .testTag("agent_chats_empty_state"),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No chats yet",
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 15.sp,
                                        color = HistoryText3
                                    )
                                }
                            }
                        } else {
                            // 1. Pinned section (ordered by pinnedAt descending, excluded from regular sections)
                            if (dedupedPinnedThreads.isNotEmpty()) {
                                item(key = "section_header_pinned") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 6.dp)
                                            .testTag("agent_chats_section_pinned"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Pinned",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = HistoryText2
                                        )
                                        Text(
                                            text = "${dedupedPinnedThreads.size} of $pinLimit",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = HistoryText3,
                                            modifier = Modifier.testTag("agent_chats_pin_counter")
                                        )
                                    }
                                }
                                items(
                                    items = dedupedPinnedThreads,
                                    key = { it.conversationId }
                                ) { thread ->
                                    val isSelected = thread.conversationId in selectedThreadIds
                                    val isOpenNow = !isSelectionMode &&
                                        !activeConversationId.isNullOrBlank() &&
                                        thread.conversationId == activeConversationId
                                    ChatHistoryRowItem(
                                        thread = thread,
                                        isPinnedRow = true,
                                        isOpenNow = isOpenNow,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        projectName = thread.projectId?.let { projectNameById[it] },
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedThreadIds = if (isSelected) {
                                                    selectedThreadIds - thread.conversationId
                                                } else {
                                                    selectedThreadIds + thread.conversationId
                                                }
                                            } else {
                                                onSelectThread(thread.conversationId)
                                            }
                                        },
                                        onLongClick = {
                                            if (!isSelectionMode) {
                                                runCatching {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                                contextMenuThread = thread
                                            }
                                        }
                                    )
                                }
                            }

                            // 2. Date-grouped regular active sections: Today, Yesterday, Earlier this week, Older
                            groupedRegularSections.forEach { (bucketLabel, bucketThreads) ->
                                item(key = "section_header_$bucketLabel") {
                                    Text(
                                        text = bucketLabel,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = HistoryText2,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 6.dp)
                                            .testTag("agent_chats_section_$bucketLabel")
                                    )
                                }
                                items(
                                    items = bucketThreads,
                                    key = { it.conversationId }
                                ) { thread ->
                                    val isSelected = thread.conversationId in selectedThreadIds
                                    val isOpenNow = !isSelectionMode &&
                                        !activeConversationId.isNullOrBlank() &&
                                        thread.conversationId == activeConversationId
                                    ChatHistoryRowItem(
                                        thread = thread,
                                        isPinnedRow = false,
                                        isOpenNow = isOpenNow,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        projectName = thread.projectId?.let { projectNameById[it] },
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedThreadIds = if (isSelected) {
                                                    selectedThreadIds - thread.conversationId
                                                } else {
                                                    selectedThreadIds + thread.conversationId
                                                }
                                            } else {
                                                onSelectThread(thread.conversationId)
                                            }
                                        },
                                        onLongClick = {
                                            if (!isSelectionMode) {
                                                runCatching {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                                contextMenuThread = thread
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (isLoadingMoreThreads || isSearching) {
                            item(key = "chats_loading_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = HistoryText2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Dock (Expandable Search Pill + "+ New chat" Pill) OR Selection Mode Action Bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                HistoryBg.copy(alpha = 0f),
                                HistoryBg.copy(alpha = 0.85f),
                                HistoryBg
                            )
                        )
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)
            ) {
                if (isSelectionMode) {
                    SelectionBottomGlassActionBar(
                        hasSelection = selectedThreadIds.isNotEmpty(),
                        onArchiveClick = {
                            if (selectedThreadIds.isNotEmpty()) {
                                handleArchiveThreads(selectedThreadIds.toList())
                            }
                        },
                        onMoveClick = {
                            if (selectedThreadIds.isNotEmpty()) {
                                moveTargetThreadIds = selectedThreadIds.toList()
                                showMoveProjectSheet = true
                            }
                        },
                        onDeleteClick = {
                            if (selectedThreadIds.isNotEmpty()) {
                                val single = if (selectedThreadIds.size == 1) {
                                    val onlyId = selectedThreadIds.first()
                                    effectiveAllThreads.firstOrNull { it.conversationId == onlyId }?.title
                                } else {
                                    null
                                }
                                deleteConfirmSingleTitle = single
                                deleteConfirmIds = selectedThreadIds
                            }
                        }
                    )
                } else {
                    HistoryBottomSearchAndNewChatDock(
                        isSearchActive = isSearchActive,
                        searchQuery = searchQuery,
                        searchFocusRequester = searchFocusRequester,
                        onOpenSearch = { isSearchActive = true },
                        onSearchQueryChange = { searchQuery = it },
                        onCloseOrClearSearch = {
                            searchQuery = ""
                            searchResults = emptyList()
                            isSearchActive = false
                        },
                        onNewChatClick = onNewChatClick
                    )
                }
            }

            // Artifacts overlay: every file the agent built, across all chats.
            AnimatedVisibility(
                visible = showArtifactsPanel && onLoadArtifacts != null,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(260)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(240)),
                modifier = Modifier.fillMaxSize()
            ) {
                if (onLoadArtifacts != null) {
                    AgentArtifactsLibraryPanel(
                        loadArtifacts = onLoadArtifacts,
                        onBack = { showArtifactsPanel = false },
                        onOpen = { item -> onOpenArtifact?.invoke(item) },
                        isDarkTheme = isDarkTheme
                    )
                }
            }

            // Sub-Panel Overlay: Projects List, Project Detail, or Archived List
            AnimatedVisibility(
                visible = subPanelMode != null,
                enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(260)),
                exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(240)),
                modifier = Modifier.fillMaxSize()
            ) {
                val activeSub = subPanelMode
                if (activeSub != null) {
                    HistorySubPanelContent(
                        mode = activeSub,
                        projects = effectiveProjects,
                        allActiveThreads = effectiveActiveThreads,
                        projectThreadsByProjectId = effectiveProjectThreadsByProjectId,
                        hasMoreProjectThreadsByProjectId = hasMoreProjectThreadsByProjectId,
                        isLoadingProjectThreads = isLoadingProjectThreads,
                        archivedThreads = if (archivedSearchQuery.trim().isNotEmpty()) {
                            archivedSearchResults
                        } else {
                            effectiveArchivedThreads
                        },
                        archivedSearchQuery = archivedSearchQuery,
                        onArchivedSearchQueryChange = { archivedSearchQuery = it },
                        hasMoreArchivedThreads = hasMoreArchivedThreads,
                        isLoadingArchivedThreads = isLoadingArchivedThreads,
                        activeConversationId = activeConversationId,
                        onBack = {
                            if (activeSub is HistorySubPanelMode.ProjectDetail) {
                                subPanelMode = HistorySubPanelMode.ProjectsList
                            } else {
                                subPanelMode = null
                                archivedSearchQuery = ""
                            }
                        },
                        onNewProjectClick = {
                            pendingThreadIdsForNewProject = emptyList()
                            newProjectDraftName = ""
                            showNewProjectSheet = true
                        },
                        onOpenProjectDetail = { projectId ->
                            onOpenProjectDetailView?.invoke(projectId)
                            subPanelMode = HistorySubPanelMode.ProjectDetail(projectId)
                        },
                        onLoadMoreProjectThreads = { projectId ->
                            onLoadMoreProjectThreads?.invoke(projectId)
                        },
                        onLoadMoreArchivedThreads = {
                            onLoadMoreArchivedThreads?.invoke()
                        },
                        onSelectThread = { threadId ->
                            onSelectThread(threadId)
                        },
                        onLongPressThread = { thread ->
                            runCatching {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            contextMenuThread = thread
                        }
                    )
                }
            }

            // Long-press Floating Glass Context Menu
            contextMenuThread?.let { target ->
                HistoryFloatingContextMenu(
                    thread = target,
                    onDismiss = { contextMenuThread = null },
                    onPinToggle = {
                        contextMenuThread = null
                        handlePinToggle(target)
                    },
                    onRename = {
                        contextMenuThread = null
                        renameTargetThread = target
                        renameDraftText = target.title
                    },
                    onShare = {
                        contextMenuThread = null
                        handleShareThread(target)
                    },
                    onMoveToProject = {
                        contextMenuThread = null
                        moveTargetThreadIds = listOf(target.conversationId)
                        showMoveProjectSheet = true
                    },
                    onSelect = {
                        contextMenuThread = null
                        subPanelMode = null
                        isSelectionMode = true
                        selectedThreadIds = setOf(target.conversationId)
                    },
                    onArchive = {
                        contextMenuThread = null
                        handleArchiveThreads(listOf(target.conversationId))
                    },
                    onUnarchive = {
                        contextMenuThread = null
                        handleUnarchiveThreads(
                            ids = listOf(target.conversationId),
                            customToast = "Unarchived"
                        )
                    },
                    onDelete = {
                        contextMenuThread = null
                        deleteConfirmSingleTitle = target.title.ifBlank { "Conversation" }
                        deleteConfirmIds = setOf(target.conversationId)
                    }
                )
            }

            // Bottom Sheet 1: Rename chat
            renameTargetThread?.let { target ->
                HistoryRenameBottomSheet(
                    draftText = renameDraftText,
                    onDraftTextChange = { renameDraftText = it.take(60) },
                    onDismiss = { renameTargetThread = null },
                    onConfirm = {
                        val trimmed = renameDraftText.trim().take(60)
                        if (trimmed.isNotEmpty()) {
                            localTitleOverrides = localTitleOverrides + (target.conversationId to trimmed)
                            renameTargetThread = null
                            onRenameThread?.invoke(target.conversationId, trimmed)
                            showToast("Renamed")
                        }
                    }
                )
            }

            // Bottom Sheet 2: Delete confirmation (single or bulk)
            if (deleteConfirmIds.isNotEmpty()) {
                val idsToDelete = deleteConfirmIds
                HistoryDeleteConfirmBottomSheet(
                    count = idsToDelete.size,
                    singleChatTitle = deleteConfirmSingleTitle,
                    onDismiss = {
                        deleteConfirmIds = emptySet()
                        deleteConfirmSingleTitle = null
                    },
                    onConfirmDelete = {
                        val count = idsToDelete.size
                        deleteConfirmIds = emptySet()
                        deleteConfirmSingleTitle = null
                        if (onDeleteThreadsWithResult != null) {
                            onDeleteThreadsWithResult(idsToDelete) { res ->
                                res.onSuccess { confirmedIds ->
                                    val removed = confirmedIds.ifEmpty { idsToDelete }
                                    localDeletedThreadIds = localDeletedThreadIds + removed
                                    selectedThreadIds = selectedThreadIds - removed
                                    if (isSelectionMode) {
                                        isSelectionMode = false
                                        selectedThreadIds = emptySet()
                                    }
                                    showToast(if (removed.size == 1) "Chat deleted" else "${removed.size} chats deleted")
                                }.onFailure { err ->
                                    showToast(err.message?.takeIf { it.isNotBlank() } ?: "Couldn't delete chat")
                                }
                            }
                        } else {
                            if (count == 1 && onDeleteThread != null) {
                                onDeleteThread(idsToDelete.first())
                            } else if (onDeleteThreads != null) {
                                onDeleteThreads(idsToDelete)
                            } else if (onDeleteThread != null) {
                                idsToDelete.forEach { onDeleteThread(it) }
                            }
                            localDeletedThreadIds = localDeletedThreadIds + idsToDelete
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedThreadIds = emptySet()
                            }
                            showToast(if (count == 1) "Chat deleted" else "$count chats deleted")
                        }
                    }
                )
            }

            // Bottom Sheet 3: Move to project
            if (showMoveProjectSheet) {
                val targetThreads = effectiveAllThreads.filter { it.conversationId in moveTargetThreadIds }
                val currentSingleProjectId = if (targetThreads.size == 1) targetThreads.first().projectId else null
                val anyHasProject = targetThreads.any { !it.projectId.isNullOrBlank() }
                HistoryMoveToProjectBottomSheet(
                    projects = effectiveProjects,
                    targetCount = moveTargetThreadIds.size,
                    currentSingleProjectId = currentSingleProjectId,
                    anyHasProject = anyHasProject,
                    onDismiss = {
                        showMoveProjectSheet = false
                        moveTargetThreadIds = emptyList()
                    },
                    onSelectProject = { project ->
                        val ids = moveTargetThreadIds
                        showMoveProjectSheet = false
                        moveTargetThreadIds = emptyList()
                        if (onMoveThreadsToProject != null) {
                            onMoveThreadsToProject(ids, project.id) { res ->
                                res.onSuccess {
                                    localProjectIdOverrides = localProjectIdOverrides + ids.associateWith { project.id }
                                    if (isSelectionMode) {
                                        isSelectionMode = false
                                        selectedThreadIds = emptySet()
                                    }
                                    showToast("Moved to ${project.name}")
                                }.onFailure { err ->
                                    showToast(err.message ?: "Couldn't move to project")
                                }
                            }
                        } else {
                            localProjectIdOverrides = localProjectIdOverrides + ids.associateWith { project.id }
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedThreadIds = emptySet()
                            }
                            showToast("Moved to ${project.name}")
                        }
                    },
                    onRemoveFromProject = {
                        val ids = moveTargetThreadIds
                        showMoveProjectSheet = false
                        moveTargetThreadIds = emptyList()
                        if (onMoveThreadsToProject != null) {
                            onMoveThreadsToProject(ids, null) { res ->
                                res.onSuccess {
                                    localProjectIdOverrides = localProjectIdOverrides + ids.associateWith { null }
                                    if (isSelectionMode) {
                                        isSelectionMode = false
                                        selectedThreadIds = emptySet()
                                    }
                                    showToast("Removed from project")
                                }.onFailure { err ->
                                    showToast(err.message ?: "Couldn't remove from project")
                                }
                            }
                        } else {
                            localProjectIdOverrides = localProjectIdOverrides + ids.associateWith { null }
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedThreadIds = emptySet()
                            }
                            showToast("Removed from project")
                        }
                    },
                    onNewProjectClick = {
                        pendingThreadIdsForNewProject = moveTargetThreadIds
                        showMoveProjectSheet = false
                        newProjectDraftName = ""
                        showNewProjectSheet = true
                    }
                )
            }

            // Bottom Sheet 4: New project
            if (showNewProjectSheet) {
                HistoryNewProjectBottomSheet(
                    draftName = newProjectDraftName,
                    onDraftNameChange = { newProjectDraftName = it.take(40) },
                    onDismiss = {
                        showNewProjectSheet = false
                        pendingThreadIdsForNewProject = emptyList()
                    },
                    onConfirmCreate = {
                        val cleanName = newProjectDraftName.trim().take(40)
                        if (cleanName.isNotEmpty()) {
                            val idsToAssign = pendingThreadIdsForNewProject
                            showNewProjectSheet = false
                            pendingThreadIdsForNewProject = emptyList()
                            if (onCreateProject != null) {
                                onCreateProject(cleanName, idsToAssign) { res ->
                                    res.onSuccess { created ->
                                        localCreatedProjects = listOf(created) + localCreatedProjects.filterNot { it.id == created.id }
                                        if (idsToAssign.isNotEmpty()) {
                                            localProjectIdOverrides = localProjectIdOverrides + idsToAssign.associateWith { created.id }
                                        }
                                        if (isSelectionMode) {
                                            isSelectionMode = false
                                            selectedThreadIds = emptySet()
                                        }
                                        showToast("Created \"$cleanName\"")
                                    }.onFailure { err ->
                                        showToast(err.message ?: "Couldn't create project")
                                    }
                                }
                            } else {
                                val fallbackProj = AgentProject(
                                    id = "proj_${System.currentTimeMillis()}",
                                    name = cleanName,
                                    threadCount = idsToAssign.size
                                )
                                localCreatedProjects = listOf(fallbackProj) + localCreatedProjects
                                if (idsToAssign.isNotEmpty()) {
                                    localProjectIdOverrides = localProjectIdOverrides + idsToAssign.associateWith { fallbackProj.id }
                                }
                                if (isSelectionMode) {
                                    isSelectionMode = false
                                    selectedThreadIds = emptySet()
                                }
                                showToast("Created \"$cleanName\"")
                            }
                        }
                    }
                )
            }

            // Bottom Sheet 5: Honest 5-pin limit sheet (no fake Pro upgrade or fake waitlist submission)
            if (showPinLimitSheet) {
                HistoryPinLimitBottomSheet(
                    pinLimit = pinLimit,
                    onDismiss = { showPinLimitSheet = false }
                )
            }

            // Top Pill Toast with optional Undo action
            AnimatedVisibility(
                visible = activeToast != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            ) {
                activeToast?.let { toast ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(HistoryToastBg)
                            .border(1.dp, HistoryToastBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 18.dp, vertical = 11.dp)
                            .testTag("agent_history_toast"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = toast.message,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = HistoryText1
                        )
                        if (toast.undoThreadIds.isNotEmpty()) {
                            Text(
                                text = "Undo",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = HistoryAccentGreen,
                                modifier = Modifier
                                    .clickable(role = Role.Button) {
                                        val idsToRestore = toast.undoThreadIds
                                        activeToast = null
                                        handleUnarchiveThreads(idsToRestore, customToast = "Restored")
                                    }
                                    .testTag("agent_history_toast_undo_btn")
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun HistoryTopHeader(
    isSelectionMode: Boolean,
    isFullWidth: Boolean,
    selectedCount: Int,
    onBackClick: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onExitSelectionMode: () -> Unit,
    onSelectAllClick: () -> Unit,
    onToggleFullWidth: () -> Unit
) {
    if (isSelectionMode) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(HistorySurface1)
                    .clickable(role = Role.Button, onClick = onExitSelectionMode)
                    .semantics { contentDescription = "Cancel selection" }
                    .testTag("agent_chats_selection_close_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = HistoryText1,
                    modifier = Modifier.size(20.dp)
                )
            }

            Text(
                text = "$selectedCount selected",
                fontFamily = AgentInterFontFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = HistoryText1,
                modifier = Modifier.testTag("agent_chats_selection_count")
            )

            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onSelectAllClick)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("agent_chats_select_all_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Select all",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = HistoryText1
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isFullWidth) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(HistorySurface1)
                            .clickable(role = Role.Button, onClick = onBackClick)
                            .semantics { contentDescription = "Back to chat" }
                            .testTag("agent_history_back_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = HistoryText1,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "Chats",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = HistoryText1,
                    modifier = Modifier.testTag("agent_chats_header_title")
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Select mode button
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(HistorySurface1)
                        .clickable(role = Role.Button, onClick = onEnterSelectionMode)
                        .semantics { contentDescription = "Select chats" }
                        .testTag("agent_chats_filter_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = HistoryText1,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Expand / Shrink panel width button
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(HistorySurface1)
                        .clickable(role = Role.Button, onClick = onToggleFullWidth)
                        .semantics {
                            contentDescription = if (isFullWidth) "Shrink history panel" else "Expand history panel"
                        }
                        .testTag("agent_chats_expand_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFullWidth) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        tint = HistoryText1,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryNavEntryRow(
    icon: ImageVector,
    label: String,
    countText: String?,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = HistoryText2,
                modifier = Modifier.size(20.dp)
            )
        }

        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal,
            color = HistoryText1,
            modifier = Modifier.weight(1f)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!countText.isNullOrBlank()) {
                Text(
                    text = countText,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    color = HistoryText2,
                    modifier = Modifier.testTag("${testTag}_count")
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = HistoryText3,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatHistoryRowItem(
    thread: AgentConversationThread,
    isPinnedRow: Boolean,
    isOpenNow: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    projectName: String? = null,
    timestampMillisOverride: Long? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val displayTimestamp = timestampMillisOverride ?: thread.updatedAt
    val timeLabel = remember(displayTimestamp) {
        formatChatHistoryTimeLabel(displayTimestamp)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (isOpenNow) HistorySurface1 else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 13.dp)
            .semantics {
                contentDescription = "Open chat ${thread.title.ifBlank { "Conversation" }}, $timeLabel"
            }
            .testTag("agent_history_row_${thread.conversationId}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) HistoryAccentGreen else Color.Transparent)
                        .border(
                            width = 1.8.dp,
                            color = if (isSelected) HistoryAccentGreen else HistoryText3,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = HistoryBg,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            } else if (isPinnedRow || thread.isPinned) {
                Icon(
                    imageVector = Icons.Outlined.PushPin,
                    contentDescription = "Pinned chat",
                    tint = HistoryPinTint,
                    modifier = Modifier
                        .size(19.dp)
                        .rotate(35f)
                        .testTag("agent_history_row_pin_icon_${thread.conversationId}")
                )
            } else {
                Icon(
                    imageVector = RoundChatBubbleVector,
                    contentDescription = null,
                    tint = HistoryText2,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("agent_history_row_chat_icon_${thread.conversationId}")
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = thread.title.ifBlank { "Conversation" },
                fontFamily = AgentInterFontFamily,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Normal,
                color = HistoryText1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = timeLabel,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = HistoryText2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!projectName.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(HistorySurface1)
                            .border(1.dp, HistoryBorder, RoundedCornerShape(99.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("agent_history_row_project_${thread.conversationId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = HistoryText2,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = projectName,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = HistoryText2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isOpenNow) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(HistorySurface2)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .testTag("agent_history_open_now_${thread.conversationId}")
                    ) {
                        Text(
                            text = "Open now",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = HistoryText1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryBottomSearchAndNewChatDock(
    isSearchActive: Boolean,
    searchQuery: String,
    searchFocusRequester: FocusRequester,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseOrClearSearch: () -> Unit,
    onNewChatClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSearchActive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistorySearchGlassBg)
                    .border(1.dp, HistoryGlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp)
                    .testTag("agent_chats_search_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = HistoryText2,
                    modifier = Modifier.size(22.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search chats",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 16.sp,
                            color = HistoryText3
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = AgentInterFontFamily,
                            fontSize = 16.sp,
                            color = HistoryText1
                        ),
                        cursorBrush = SolidColor(HistoryText1),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("agent_chats_search_input")
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(HistorySurface2)
                        .clickable(role = Role.Button, onClick = onCloseOrClearSearch)
                        .semantics { contentDescription = "Close search" }
                        .testTag("agent_chats_search_close_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = HistoryText1,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else {
            // Collapsed 56dp round glass Search button
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(HistorySearchGlassBg)
                    .border(1.dp, HistoryGlassBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSearch)
                    .semantics { contentDescription = "Search chats" }
                    .testTag("agent_chats_search_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = HistoryText1,
                    modifier = Modifier.size(22.dp)
                )
            }

            // White pill "+ New chat" button
            Row(
                modifier = Modifier
                    .height(56.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryText1)
                    .clickable(role = Role.Button, onClick = onNewChatClick)
                    .padding(horizontal = 24.dp)
                    .semantics { contentDescription = "Start a new chat" }
                    .testTag("agent_chats_new_chat_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = HistoryBg,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "New chat",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    color = HistoryBg
                )
            }
        }
    }
}

@Composable
private fun SelectionBottomGlassActionBar(
    hasSelection: Boolean,
    onArchiveClick: () -> Unit,
    onMoveClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(HistoryGlassBg)
            .border(1.dp, HistoryGlassBorder, RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("agent_chats_selection_action_bar"),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SelectionActionPillButton(
            icon = Icons.Outlined.Archive,
            label = "Archive",
            tint = HistoryText1,
            enabled = hasSelection,
            testTag = "agent_chats_bulk_archive_btn",
            onClick = onArchiveClick,
            modifier = Modifier.weight(1f)
        )
        SelectionActionPillButton(
            icon = Icons.Outlined.Folder,
            label = "Move",
            tint = HistoryText1,
            enabled = hasSelection,
            testTag = "agent_chats_bulk_move_btn",
            onClick = onMoveClick,
            modifier = Modifier.weight(1f)
        )
        SelectionActionPillButton(
            icon = Icons.Rounded.DeleteOutline,
            label = "Delete",
            tint = HistoryDangerRed,
            enabled = hasSelection,
            testTag = "agent_chats_bulk_delete_btn",
            onClick = onDeleteClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SelectionActionPillButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(999.dp))
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = tint
        )
    }
}

@Composable
private fun HistorySubPanelContent(
    mode: HistorySubPanelMode,
    projects: List<AgentProject>,
    allActiveThreads: List<AgentConversationThread>,
    projectThreadsByProjectId: Map<String, List<AgentConversationThread>>,
    hasMoreProjectThreadsByProjectId: Map<String, Boolean>,
    isLoadingProjectThreads: Boolean,
    archivedThreads: List<AgentConversationThread>,
    archivedSearchQuery: String,
    onArchivedSearchQueryChange: (String) -> Unit,
    hasMoreArchivedThreads: Boolean,
    isLoadingArchivedThreads: Boolean,
    activeConversationId: String?,
    onBack: () -> Unit,
    onNewProjectClick: () -> Unit,
    onOpenProjectDetail: (String) -> Unit,
    onLoadMoreProjectThreads: (String) -> Unit,
    onLoadMoreArchivedThreads: () -> Unit,
    onSelectThread: (String) -> Unit,
    onLongPressThread: (AgentConversationThread) -> Unit
) {
    val headerTitle = when (mode) {
        is HistorySubPanelMode.ProjectsList -> "Projects"
        is HistorySubPanelMode.ProjectDetail -> {
            projects.firstOrNull { it.id == mode.projectId }?.name ?: "Project"
        }
        is HistorySubPanelMode.ArchivedList -> "Archived"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HistoryBg)
            .testTag("agent_history_sub_panel")
    ) {
        // Sub-panel header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(HistorySurface1)
                        .clickable(role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Back" }
                        .testTag("agent_history_sub_back_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = HistoryText1,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = headerTitle,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = HistoryText1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("agent_history_sub_title")
                )
            }

            if (mode is HistorySubPanelMode.ProjectsList) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(HistorySurface1)
                        .clickable(role = Role.Button, onClick = onNewProjectClick)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("agent_projects_new_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = HistoryText1,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "New",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = HistoryText1
                    )
                }
            }
        }

        when (mode) {
            is HistorySubPanelMode.ProjectsList -> {
                if (projects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No projects yet",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            color = HistoryText3
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("agent_projects_list"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        items(
                            items = projects,
                            key = { it.id }
                        ) { project ->
                            val displayCount = project.threadCount.coerceAtLeast(0)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(role = Role.Button) { onOpenProjectDetail(project.id) }
                                    .padding(horizontal = 12.dp, vertical = 13.dp)
                                    .testTag("agent_project_row_${project.id}"),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(22.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = HistoryText2,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = project.name,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 16.sp,
                                        color = HistoryText1,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$displayCount chat${if (displayCount == 1) "" else "s"}",
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 13.sp,
                                        color = HistoryText2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is HistorySubPanelMode.ProjectDetail -> {
                val projectThreads = remember(
                    mode.projectId,
                    allActiveThreads,
                    projectThreadsByProjectId
                ) {
                    projectThreadsByProjectId[mode.projectId]
                        ?: allActiveThreads
                            .filter { !it.isArchived && it.projectId == mode.projectId }
                            .sortedByDescending { it.updatedAt }
                }
                val hasMore = hasMoreProjectThreadsByProjectId[mode.projectId] == true

                if (projectThreads.isEmpty() && !isLoadingProjectThreads) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("agent_project_detail_empty"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No chats in this project",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            color = HistoryText3
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("agent_project_detail_list"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        items(
                            items = projectThreads,
                            key = { it.conversationId }
                        ) { thread ->
                            val isOpenNow = !activeConversationId.isNullOrBlank() &&
                                thread.conversationId == activeConversationId
                            ChatHistoryRowItem(
                                thread = thread,
                                isPinnedRow = thread.isPinned,
                                isOpenNow = isOpenNow,
                                isSelectionMode = false,
                                isSelected = false,
                                onClick = { onSelectThread(thread.conversationId) },
                                onLongClick = { onLongPressThread(thread) }
                            )
                        }
                        if (hasMore && !isLoadingProjectThreads) {
                            item(key = "load_more_project_threads") {
                                LaunchedEffect(mode.projectId, projectThreads.size) {
                                    onLoadMoreProjectThreads(mode.projectId)
                                }
                            }
                        }
                    }
                }
            }

            is HistorySubPanelMode.ArchivedList -> {
                Text(
                    text = "Archived chats don’t count toward your pins",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    color = HistoryText3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                )

                // Local archived search bar (searches cached/loaded archived chats locally)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(HistorySurface1)
                        .border(1.dp, HistoryBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp)
                        .testTag("agent_archived_search_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = HistoryText2,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (archivedSearchQuery.isEmpty()) {
                            Text(
                                text = "Search archived chats",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                color = HistoryText3
                            )
                        }
                        BasicTextField(
                            value = archivedSearchQuery,
                            onValueChange = onArchivedSearchQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                color = HistoryText1
                            ),
                            cursorBrush = SolidColor(HistoryText1),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_archived_search_input")
                        )
                    }
                    if (archivedSearchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onArchivedSearchQueryChange("") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear archived search",
                                tint = HistoryText2,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                if (archivedThreads.isEmpty() && !isLoadingArchivedThreads) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("agent_archived_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (archivedSearchQuery.isNotBlank()) "No matching archived chats" else "No archived chats",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            color = HistoryText3
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("agent_archived_list"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        items(
                            items = archivedThreads,
                            key = { "arch_${it.conversationId}" }
                        ) { thread ->
                            ChatHistoryRowItem(
                                thread = thread,
                                isPinnedRow = false,
                                isOpenNow = false,
                                isSelectionMode = false,
                                isSelected = false,
                                timestampMillisOverride = thread.archivedAt ?: thread.updatedAt,
                                onClick = { onSelectThread(thread.conversationId) },
                                onLongClick = { onLongPressThread(thread) }
                            )
                        }
                        if (hasMoreArchivedThreads && !isLoadingArchivedThreads && archivedSearchQuery.isBlank()) {
                            item(key = "load_more_archived_threads") {
                                LaunchedEffect(archivedThreads.size) {
                                    onLoadMoreArchivedThreads()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFloatingContextMenu(
    thread: AgentConversationThread,
    onDismiss: () -> Unit,
    onPinToggle: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMoveToProject: () -> Unit,
    onSelect: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onDelete: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HistoryContextScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("agent_history_context_menu_scrim"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(250.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(HistoryGlassBg)
                .border(1.dp, HistoryGlassBorder, RoundedCornerShape(26.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(8.dp)
                .testTag("agent_history_context_menu")
        ) {
            Text(
                text = thread.title.ifBlank { "Conversation" },
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                color = HistoryText2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .height(1.dp)
                    .background(HistoryDivider)
            )

            if (thread.isArchived) {
                ContextMenuActionRow(
                    icon = Icons.Outlined.Unarchive,
                    label = "Unarchive",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_unarchive",
                    onClick = onUnarchive
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(HistoryDivider)
                )
                ContextMenuActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = HistoryDangerRed,
                    testTag = "agent_chat_action_delete",
                    onClick = onDelete
                )
            } else {
                ContextMenuActionRow(
                    icon = Icons.Outlined.PushPin,
                    label = if (thread.isPinned) "Unpin" else "Pin chat",
                    tint = HistoryPinTint,
                    testTag = "agent_chat_action_pin",
                    onClick = onPinToggle
                )
                ContextMenuActionRow(
                    icon = Icons.Rounded.Edit,
                    label = "Rename",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_rename",
                    onClick = onRename
                )
                ContextMenuActionRow(
                    icon = Icons.Rounded.IosShare,
                    label = "Share chat",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_share",
                    onClick = onShare
                )
                ContextMenuActionRow(
                    icon = Icons.Outlined.Folder,
                    label = if (!thread.projectId.isNullOrBlank()) "Change project" else "Move to project",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_move",
                    onClick = onMoveToProject
                )
                ContextMenuActionRow(
                    icon = Icons.Rounded.CheckCircleOutline,
                    label = "Select",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_select",
                    onClick = onSelect
                )
                ContextMenuActionRow(
                    icon = Icons.Outlined.Archive,
                    label = "Archive",
                    tint = HistoryText1,
                    testTag = "agent_chat_action_archive",
                    onClick = onArchive
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(HistoryDivider)
                )
                ContextMenuActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = HistoryDangerRed,
                    testTag = "agent_chat_action_delete",
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun ContextMenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
            color = tint
        )
    }
}

@Composable
private fun HistoryGlassBottomSheetContainer(
    onDismiss: () -> Unit,
    testTag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HistoryModalScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("${testTag}_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(HistoryGlassBg)
                .border(1.dp, HistoryGlassBorder, RoundedCornerShape(32.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 22.dp, vertical = 22.dp)
                .testTag(testTag),
            content = content
        )
    }
}

@Composable
private fun HistoryRenameBottomSheet(
    draftText: String,
    onDraftTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    HistoryGlassBottomSheetContainer(
        onDismiss = onDismiss,
        testTag = "agent_chat_rename_sheet"
    ) {
        Text(
            text = "Rename chat",
            fontFamily = AgentInterFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = HistoryText1
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HistoryInputBg)
                .border(1.5.dp, HistorySurface2, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (draftText.isEmpty()) {
                Text(
                    text = "Chat title",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryText3
                )
            }
            BasicTextField(
                value = draftText,
                onValueChange = onDraftTextChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryText1
                ),
                cursorBrush = SolidColor(HistoryText1),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_chat_rename_input")
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryCancelBtnBg)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HistoryText1
                )
            }
            val canSave = draftText.trim().isNotEmpty()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryText1)
                    .alpha(if (canSave) 1f else 0.45f)
                    .clickable(enabled = canSave, role = Role.Button, onClick = onConfirm)
                    .testTag("agent_chat_rename_confirm_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Save",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HistoryBg
                )
            }
        }
    }
}

@Composable
private fun HistoryDeleteConfirmBottomSheet(
    count: Int,
    singleChatTitle: String?,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    HistoryGlassBottomSheetContainer(
        onDismiss = onDismiss,
        testTag = "agent_chat_delete_sheet"
    ) {
        Text(
            text = if (count == 1) "Delete this chat?" else "Delete $count chats?",
            fontFamily = AgentInterFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = HistoryText1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (count == 1 && !singleChatTitle.isNullOrBlank()) {
                "\"$singleChatTitle\" will be permanently removed from your history."
            } else {
                "These chats will be permanently removed from your history."
            },
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = HistoryText2
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryCancelBtnBg)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HistoryText1
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryDangerRed)
                    .clickable(role = Role.Button, onClick = onConfirmDelete)
                    .testTag("agent_chat_delete_confirm_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Delete",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun HistoryMoveToProjectBottomSheet(
    projects: List<AgentProject>,
    targetCount: Int,
    currentSingleProjectId: String?,
    anyHasProject: Boolean,
    onDismiss: () -> Unit,
    onSelectProject: (AgentProject) -> Unit,
    onRemoveFromProject: () -> Unit,
    onNewProjectClick: () -> Unit
) {
    HistoryGlassBottomSheetContainer(
        onDismiss = onDismiss,
        testTag = "agent_move_project_sheet"
    ) {
        Text(
            text = "Move to project",
            fontFamily = AgentInterFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = HistoryText1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (targetCount == 1) "Choose a project for this chat" else "Choose a project for $targetCount chats",
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            color = HistoryText2
        )
        Spacer(modifier = Modifier.height(10.dp))

        projects.forEach { project ->
            val isCurrent = !currentSingleProjectId.isNullOrBlank() && currentSingleProjectId == project.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { onSelectProject(project) }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .testTag("agent_move_project_item_${project.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = HistoryText1,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = project.name,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryText1,
                    modifier = Modifier.weight(1f)
                )
                if (isCurrent) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Assigned project",
                        tint = HistoryAccentGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // "+ New project" option
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onNewProjectClick)
                .padding(horizontal = 14.dp, vertical = 13.dp)
                .testTag("agent_move_new_project_btn"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = HistoryAccentGreen,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "New project",
                fontFamily = AgentInterFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = HistoryAccentGreen
            )
        }

        if (anyHasProject) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(1.dp)
                    .background(HistoryDivider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button, onClick = onRemoveFromProject)
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .testTag("agent_move_remove_project_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = HistoryDangerRed,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Remove from project",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryDangerRed
                )
            }
        }
    }
}

@Composable
private fun HistoryNewProjectBottomSheet(
    draftName: String,
    onDraftNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirmCreate: () -> Unit
) {
    HistoryGlassBottomSheetContainer(
        onDismiss = onDismiss,
        testTag = "agent_new_project_sheet"
    ) {
        Text(
            text = "New project",
            fontFamily = AgentInterFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = HistoryText1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Group related calculations and chats together.",
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            color = HistoryText2
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(HistoryInputBg)
                .border(1.5.dp, HistorySurface2, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (draftName.isEmpty()) {
                Text(
                    text = "Project name (e.g. Lagos duplex)",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryText3
                )
            }
            BasicTextField(
                value = draftName,
                onValueChange = onDraftNameChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    color = HistoryText1
                ),
                cursorBrush = SolidColor(HistoryText1),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_new_project_input")
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryCancelBtnBg)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HistoryText1
                )
            }
            val canCreate = draftName.trim().isNotEmpty()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HistoryText1)
                    .alpha(if (canCreate) 1f else 0.45f)
                    .clickable(enabled = canCreate, role = Role.Button, onClick = onConfirmCreate)
                    .testTag("agent_new_project_confirm_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Create",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HistoryBg
                )
            }
        }
    }
}

@Composable
private fun HistoryPinLimitBottomSheet(
    pinLimit: Int,
    onDismiss: () -> Unit
) {
    HistoryGlassBottomSheetContainer(
        onDismiss = onDismiss,
        testTag = "agent_pin_limit_sheet"
    ) {
        Text(
            text = "You’ve pinned $pinLimit chats",
            fontFamily = AgentInterFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = HistoryText1
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "You can pin up to $pinLimit active chats at the top of your history. Unpin or archive an existing pinned chat to pin another one.",
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = HistoryText2
        )
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(HistoryText1)
                .clickable(role = Role.Button, onClick = onDismiss)
                .testTag("agent_pin_limit_dismiss_btn"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Got it",
                fontFamily = AgentInterFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = HistoryBg
            )
        }
    }
}
