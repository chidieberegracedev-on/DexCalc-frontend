package com.example.agent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure time-label formatter for Spec v1.2 §3.3 Chats History rows:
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
 * Full-screen Chats history screen matching DexCalc AI Chat Spec v1.2 §3.3 & §3.4:
 * - Top bar: back arrow left, centered "Chats", filter icon right ("Select chats" multi-select).
 * - Flat unboxed LazyColumn (~24dp spacing), left outline chat bubble icon, 1-line ellipsized
 *   title, muted time label underneath, NO response preview text.
 * - Long press row: Rename and Delete (with confirmation).
 * - Bottom left: round search button (backend `mode=search&q=...` + local fallback).
 * - Bottom right: white pill `+ New chat` button.
 * - Empty state: single line + `New chat` button.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AgentChatsHistoryScreen(
    threads: List<AgentConversationThread>,
    hasMoreThreads: Boolean = false,
    isLoadingMoreThreads: Boolean = false,
    isRefreshingThreads: Boolean = false,
    historyErrorMessage: String? = null,
    onRetryHistory: (() -> Unit)? = null,
    onLoadMoreThreads: (() -> Unit)? = null,
    onBackClick: () -> Unit,
    onSelectThread: (String) -> Unit,
    onNewChatClick: () -> Unit,
    onSearchThreads: (suspend (String) -> List<AgentConversationThread>)? = null,
    onRenameThread: ((threadId: String, newTitle: String) -> Unit)? = null,
    onDeleteThread: ((threadId: String) -> Unit)? = null,
    onDeleteThreads: ((threadIds: Set<String>) -> Unit)? = null
) {
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedThreadIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showFilterMenu by remember { mutableStateOf(false) }

    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<AgentConversationThread>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }

    var actionSheetThread by remember { mutableStateOf<AgentConversationThread?>(null) }
    var renameTargetThread by remember { mutableStateOf<AgentConversationThread?>(null) }
    var renameDraftText by remember { mutableStateOf("") }
    var deleteConfirmIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteConfirmLabel by remember { mutableStateOf("") }

    val listState = rememberLazyListState()

    BackHandler {
        when {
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

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isSearchActive, searchQuery, threads) {
        if (!isSearchActive) return@LaunchedEffect
        val q = searchQuery.trim()
        if (q.isBlank()) {
            searchResults = threads
            isSearching = false
            return@LaunchedEffect
        }
        val localFiltered = threads.filter { t ->
            t.title.contains(q, ignoreCase = true) ||
                t.messages.any { it.content.contains(q, ignoreCase = true) }
        }
        searchResults = localFiltered
        if (q.length >= 2 && onSearchThreads != null) {
            isSearching = true
            delay(220L)
            searchResults = runCatching { onSearchThreads(q) }.getOrDefault(localFiltered)
            isSearching = false
        }
    }

    val displayedThreads = remember(threads, isSearchActive, searchQuery, searchResults) {
        val raw = if (isSearchActive && searchQuery.trim().isNotEmpty()) {
            searchResults
        } else {
            threads
        }
        raw.filter { !it.isIncognito }.sortedByDescending { it.updatedAt }
    }

    // Infinite scroll near bottom for paginated account threads (`mode=threads&limit=30`)
    val shouldLoadMore by remember(hasMoreThreads, isLoadingMoreThreads, isSearchActive, displayedThreads.size) {
        derivedStateOf {
            if (isSearchActive || !hasMoreThreads || isLoadingMoreThreads || displayedThreads.isEmpty()) {
                false
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (displayedThreads.size - 5).coerceAtLeast(0)
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMoreThreads?.invoke()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AgentColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("agent_history_page")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: back left, centered "Chats", filter icon right
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedThreadIds = emptySet()
                            } else {
                                onBackClick()
                            }
                        }
                        .semantics {
                            contentDescription = if (isSelectionMode) "Cancel selection" else "Back to chat"
                        }
                        .testTag("agent_history_back_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSelectionMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = AgentColors.Text,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Text(
                    text = if (isSelectionMode) "${selectedThreadIds.size} selected" else "Chats",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag("agent_chats_header_title")
                )

                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    if (isSelectionMode) {
                        val canDelete = selectedThreadIds.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(enabled = canDelete, role = Role.Button) {
                                    deleteConfirmIds = selectedThreadIds
                                    deleteConfirmLabel = if (selectedThreadIds.size == 1) {
                                        "Delete this chat?"
                                    } else {
                                        "Delete ${selectedThreadIds.size} chats?"
                                    }
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("agent_chats_bulk_delete_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Delete",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (canDelete) AgentColors.Error else AgentColors.Muted
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { showFilterMenu = true }
                                .semantics { contentDescription = "Chat list options" }
                                .testTag("agent_chats_filter_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = null,
                                tint = AgentColors.Text,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showFilterMenu,
                            onDismissRequest = { showFilterMenu = false },
                            containerColor = AgentColors.Surface1
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Select chats",
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 15.sp,
                                        color = AgentColors.Text
                                    )
                                },
                                onClick = {
                                    showFilterMenu = false
                                    isSelectionMode = true
                                    selectedThreadIds = emptySet()
                                },
                                modifier = Modifier.testTag("agent_chats_select_chats_menu_item")
                            )
                        }
                    }
                }
            }

            if (displayedThreads.isEmpty() && !isSearching) {
                if (!isSearchActive && !historyErrorMessage.isNullOrBlank()) {
                    // Never show an empty history state when the network request failed — show error + Retry
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 48.dp)
                            .testTag("agent_chats_error_state"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = historyErrorMessage,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            color = AgentColors.Muted
                        )
                        if (onRetryHistory != null) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(AgentColors.Surface1)
                                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(24.dp))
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
                                    color = AgentColors.Text
                                )
                            }
                        }
                    }
                } else if (!isSearchActive && isRefreshingThreads) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("agent_chats_loading_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = AgentColors.Muted
                        )
                    }
                } else {
                    // Spec v1.2 §3.3 Empty state: one line + New chat button
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 48.dp)
                            .testTag("agent_chats_empty_state"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (isSearchActive && searchQuery.isNotBlank()) {
                                "No matching chats"
                            } else {
                                "No chats yet"
                            },
                            fontFamily = AgentInterFontFamily,
                            fontSize = 16.sp,
                            color = AgentColors.Muted
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        NewChatWhitePillButton(
                            onClick = onNewChatClick,
                            testTag = "agent_chats_empty_new_chat_btn"
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("agent_chats_list"),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 12.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    if (!isSearchActive && !historyErrorMessage.isNullOrBlank()) {
                        item(key = "chats_error_banner") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AgentColors.Surface1)
                                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("agent_chats_error_banner"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = historyErrorMessage,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 13.sp,
                                    color = AgentColors.Muted,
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
                                            color = AgentColors.Text
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = displayedThreads,
                        key = { it.conversationId }
                    ) { thread ->
                        val isSelected = thread.conversationId in selectedThreadIds
                        ChatHistoryFlatRow(
                            thread = thread,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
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
                                    actionSheetThread = thread
                                }
                            }
                        )
                    }

                    if (isLoadingMoreThreads || isSearching) {
                        item(key = "chats_loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = AgentColors.Muted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom overlay bar: subtle fade + round Search left + white pill "+ New chat" right
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            AgentColors.Background.copy(alpha = 0f),
                            AgentColors.Background.copy(alpha = 0.88f),
                            AgentColors.Background
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            if (isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(AgentColors.Surface1)
                        .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(26.dp))
                        .padding(horizontal = 16.dp)
                        .testTag("agent_chats_search_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = AgentColors.Muted,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search chats",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.sp,
                                color = AgentColors.Muted
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.sp,
                                color = AgentColors.Text
                            ),
                            cursorBrush = SolidColor(AgentColors.Text),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .testTag("agent_chats_search_input")
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                if (searchQuery.isNotEmpty()) {
                                    searchQuery = ""
                                } else {
                                    isSearchActive = false
                                }
                            }
                            .semantics { contentDescription = "Close search" }
                            .testTag("agent_chats_search_close_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = AgentColors.Muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Bottom-left round Search button
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(AgentColors.Surface1)
                            .border(1.dp, AgentColors.ComposerBorder, CircleShape)
                            .clickable(role = Role.Button) { isSearchActive = true }
                            .semantics { contentDescription = "Search chats" }
                            .testTag("agent_chats_search_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = AgentColors.Text,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Bottom-right white pill "+ New chat" button
                    NewChatWhitePillButton(
                        onClick = onNewChatClick,
                        testTag = "agent_chats_new_chat_btn"
                    )
                }
            }
        }
    }

    // Long-press thread action sheet: Rename and Delete
    actionSheetThread?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { actionSheetThread = null },
            sheetState = sheetState,
            containerColor = AgentColors.Surface1,
            contentColor = AgentColors.Text
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = target.title.ifBlank { "Conversation" },
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) {
                            actionSheetThread = null
                            renameTargetThread = target
                            renameDraftText = target.title
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("agent_chat_action_rename"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = AgentColors.Text,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Rename",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Text
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) {
                            actionSheetThread = null
                            deleteConfirmIds = setOf(target.conversationId)
                            deleteConfirmLabel = "Delete \"${target.title.ifBlank { "this chat" }}\"?"
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("agent_chat_action_delete"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = AgentColors.Error,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Delete",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Error
                    )
                }
            }
        }
    }

    // Rename thread dialog
    renameTargetThread?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTargetThread = null },
            containerColor = AgentColors.Surface1,
            title = {
                Text(
                    text = "Rename chat",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            },
            text = {
                OutlinedTextField(
                    value = renameDraftText,
                    onValueChange = { renameDraftText = it.take(120) },
                    singleLine = true,
                    placeholder = { Text("Chat title", color = AgentColors.Muted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AgentColors.Text,
                        unfocusedTextColor = AgentColors.Text,
                        focusedBorderColor = AgentColors.Text,
                        unfocusedBorderColor = AgentColors.ComposerBorder,
                        cursorColor = AgentColors.Text
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_chat_rename_input")
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameDraftText.trim().isNotEmpty(),
                    onClick = {
                        val trimmed = renameDraftText.trim()
                        renameTargetThread = null
                        onRenameThread?.invoke(target.conversationId, trimmed)
                    },
                    modifier = Modifier.testTag("agent_chat_rename_confirm_btn")
                ) {
                    Text("Save", color = AgentColors.Text, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetThread = null }) {
                    Text("Cancel", color = AgentColors.Muted)
                }
            }
        )
    }

    // Delete confirmation dialog (single or multi-select)
    if (deleteConfirmIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { deleteConfirmIds = emptySet() },
            containerColor = AgentColors.Surface1,
            title = {
                Text(
                    text = deleteConfirmLabel.ifBlank { "Delete chat?" },
                    fontFamily = AgentInterFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            },
            text = {
                Text(
                    text = "This removes the chat from your history. This action cannot be undone.",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    color = AgentColors.Muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ids = deleteConfirmIds
                        deleteConfirmIds = emptySet()
                        if (ids.size == 1 && onDeleteThread != null) {
                            onDeleteThread(ids.first())
                        } else if (onDeleteThreads != null) {
                            onDeleteThreads(ids)
                        } else if (onDeleteThread != null) {
                            ids.forEach { onDeleteThread(it) }
                        }
                        if (isSelectionMode) {
                            isSelectionMode = false
                            selectedThreadIds = emptySet()
                        }
                    },
                    modifier = Modifier.testTag("agent_chat_delete_confirm_btn")
                ) {
                    Text("Delete", color = AgentColors.Error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmIds = emptySet() }) {
                    Text("Cancel", color = AgentColors.Muted)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatHistoryFlatRow(
    thread: AgentConversationThread,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val timeLabel = remember(thread.updatedAt) {
        formatChatHistoryTimeLabel(thread.updatedAt)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .semantics {
                contentDescription = "Open chat ${thread.title.ifBlank { "Conversation" }}, $timeLabel"
            }
            .testTag("agent_history_row_${thread.conversationId}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.padding(top = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) AgentColors.Positive else AgentColors.Muted,
                    modifier = Modifier.size(21.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    tint = AgentColors.Muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = thread.title.ifBlank { "Conversation" },
                fontFamily = AgentInterFontFamily,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Normal,
                color = AgentColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeLabel,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                color = AgentColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NewChatWhitePillButton(
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(AgentColors.Text)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics { contentDescription = "Start a new chat" }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = AgentColors.InvertedText,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = "New chat",
            fontFamily = AgentInterFontFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.InvertedText
        )
    }
}
