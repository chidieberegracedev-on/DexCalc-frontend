package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentMemoryExportData
import com.example.agent.model.AgentMemoryItem
import com.example.agent.model.AgentMemorySettings
import com.example.agent.model.AgentMemorySummary
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import kotlinx.coroutines.delay

/**
 * Nested subpage for "What DexCalc knows about you" (`GET /api/v1/agent/memory?mode=summary`).
 *
 * Strict behavior rules:
 * - Viewing the summary never requires turning memory on or off.
 * - Existing summary content remains visible even when memory is paused.
 * - Never auto-regenerates, resets, or overwrites the summary on open.
 * - Never fabricates sample data when the summary is empty.
 */
@Composable
fun AccountAiSummarySubscreen(
    summary: AgentMemorySummary?,
    isLoading: Boolean,
    errorMessage: String?,
    palette: MoreSettingsPalette,
    onRefreshSummary: (Boolean) -> Unit,
    onOpenSavedMemories: () -> Unit,
    onOpenDataControls: () -> Unit,
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }

    // Fetch existing summary on open without regenerating or mutating memory state
    LaunchedEffect(Unit) {
        onRefreshSummary(false)
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("account_ai_summary_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = contentTopOffset,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = 52.dp
                    )
            ) {
                HtmlPageHeading(
                    title = "What DexCalc knows about you",
                    subtitle = "Your AI context summary built from saved memories and preferences.",
                    palette = palette
                )

                // Overview & Refresh row
                HtmlSectionLabel(text = "Overview", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    val countLabel = when (val count = summary?.memoryCount ?: 0) {
                        0 -> "None saved"
                        1 -> "1 memory"
                        else -> "$count memories"
                    }
                    HtmlCardRow(
                        title = "Saved memories used",
                        subtitle = summary?.updatedAt?.let { "Last updated $it" } ?: "Synced with your DexCalc account",
                        icon = HtmlIconName.BOOKMARK,
                        trailingValue = countLabel,
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        palette = palette,
                        testTag = "ai_summary_memory_count_row"
                    )
                    HtmlCardRow(
                        title = if (isLoading) "Refreshing summary…" else "Refresh summary",
                        subtitle = "Fetch the latest summary from DexCalc AI",
                        icon = HtmlIconName.SYNC,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "ai_summary_refresh_button",
                        onClick = {
                            if (!isLoading) {
                                onRefreshSummary(true)
                            }
                        }
                    )
                }

                HtmlSectionLabel(text = "Summary", palette = palette)

                if (isLoading && summary == null) {
                    HtmlGroupedCard(palette = palette) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = palette.tx,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Loading your summary…",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    color = palette.mu
                                )
                            )
                        }
                    }
                } else if (!errorMessage.isNullOrBlank() && summary == null) {
                    HtmlGroupedCard(palette = palette) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Couldn’t load summary",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tx
                                )
                            )
                            Text(
                                text = errorMessage,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.mu
                                )
                            )
                            HtmlActionButton(
                                text = "Retry",
                                variant = HtmlButtonVariant.SECONDARY,
                                palette = palette,
                                testTag = "ai_summary_retry_button",
                                onClick = { onRefreshSummary(false) }
                            )
                        }
                    }
                } else if (summary == null || summary.isEmpty) {
                    HtmlGroupedCard(palette = palette) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp)
                                .testTag("ai_summary_empty_state"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No summary yet",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tx
                                )
                            )
                            Text(
                                text = "DexCalc doesn’t have a summary for you yet. As you save memories or share preferences in DexCalc AI, an organized summary of what DexCalc knows will appear here.",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.5.sp,
                                    color = palette.mu
                                )
                            )
                        }
                    }
                } else {
                    if (summary.summary.isNotBlank()) {
                        HtmlGroupedCard(
                            palette = palette,
                            modifier = Modifier.testTag("ai_summary_content_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = summary.summary,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        lineHeight = 22.5.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = palette.tx
                                    )
                                )
                            }
                        }
                    }

                    summary.sections.forEach { section ->
                        HtmlSectionLabel(text = section.title, palette = palette)
                        HtmlGroupedCard(palette = palette) {
                            section.items.forEachIndexed { idx, point ->
                                HtmlCardRow(
                                    title = point,
                                    icon = HtmlIconName.SPARK,
                                    showChevron = false,
                                    showTopDivider = idx > 0,
                                    titleFontWeight = FontWeight.Medium,
                                    palette = palette
                                )
                            }
                        }
                    }
                }

                HtmlSectionLabel(text = "Related controls", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Saved memories",
                        subtitle = "Review, edit or remove individual facts",
                        icon = HtmlIconName.BOOKMARK,
                        showChevron = true,
                        palette = palette,
                        testTag = "ai_summary_open_memories_row",
                        onClick = onOpenSavedMemories
                    )
                    HtmlCardRow(
                        title = "Data controls",
                        subtitle = "Memory status, export and deletion",
                        icon = HtmlIconName.DB,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "ai_summary_open_data_controls_row",
                        onClick = onOpenDataControls
                    )
                }
            }

            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "ai_summary_back_button",
                        onClick = onBackClick
                    )
                }
            )
        }
    }
}

private sealed interface SavedMemoriesSheetState {
    data object CreateMemory : SavedMemoriesSheetState
    data class EditMemory(val item: AgentMemoryItem) : SavedMemoriesSheetState
    data class DeleteMemoryConfirm(val item: AgentMemoryItem) : SavedMemoriesSheetState
}

/**
 * Nested subpage for "Saved memories" (`GET /api/v1/agent/memory?mode=list` and `POST /api/v1/agent/memory`
 * with `save`, `update`, `delete`).
 */
@Composable
fun AccountSavedMemoriesSubscreen(
    memories: List<AgentMemoryItem>,
    isLoading: Boolean,
    errorMessage: String?,
    palette: MoreSettingsPalette,
    onLoadMemories: (String?) -> Unit,
    onSaveMemory: (String, String?, (Result<AgentMemoryItem>) -> Unit) -> Unit,
    onUpdateMemory: (String, String, String?, (Result<AgentMemoryItem>) -> Unit) -> Unit,
    onDeleteMemory: (String, (Result<Boolean>) -> Unit) -> Unit,
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }

    var searchQuery by remember { mutableStateOf("") }
    var activeSheet by remember { mutableStateOf<SavedMemoriesSheetState?>(null) }
    var draftContent by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("") }
    var isMutating by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onLoadMemories(null)
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    val filteredMemories = remember(memories, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            memories
        } else {
            memories.filter { item ->
                item.content.contains(q, ignoreCase = true) ||
                    (item.category?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("account_saved_memories_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = contentTopOffset,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = 52.dp
                    )
            ) {
                HtmlPageHeading(
                    title = "Saved memories",
                    subtitle = "Facts and preferences DexCalc AI remembers across conversations.",
                    palette = palette
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Search bar + Add button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(palette.s1)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlIcon(
                            name = HtmlIconName.SEARCH,
                            tint = palette.mu,
                            size = 18.dp
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search memories…",
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        color = palette.mu
                                    )
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { next ->
                                    searchQuery = next
                                    onLoadMemories(next.trim().takeIf { it.isNotEmpty() })
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    color = palette.tx
                                ),
                                cursorBrush = SolidColor(palette.tx),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saved_memories_search_input")
                            )
                        }
                    }

                    HtmlCircleIconButton(
                        icon = HtmlIconName.PLUS,
                        palette = palette,
                        contentDescription = "Add memory",
                        testTag = "saved_memories_add_button",
                        onClick = {
                            draftContent = ""
                            draftCategory = ""
                            activeSheet = SavedMemoriesSheetState.CreateMemory
                        }
                    )
                }

                HtmlSectionLabel(
                    text = if (filteredMemories.isEmpty()) "Memories" else "Memories (${filteredMemories.size})",
                    palette = palette
                )

                if (isLoading && memories.isEmpty()) {
                    HtmlGroupedCard(palette = palette) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = palette.tx,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Loading saved memories…",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    color = palette.mu
                                )
                            )
                        }
                    }
                } else if (!errorMessage.isNullOrBlank() && memories.isEmpty()) {
                    HtmlGroupedCard(palette = palette) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Couldn’t load saved memories",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tx
                                )
                            )
                            Text(
                                text = errorMessage,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    color = palette.mu
                                )
                            )
                            HtmlActionButton(
                                text = "Retry",
                                variant = HtmlButtonVariant.SECONDARY,
                                palette = palette,
                                testTag = "saved_memories_retry_button",
                                onClick = { onLoadMemories(searchQuery.trim().takeIf { it.isNotEmpty() }) }
                            )
                        }
                    }
                } else if (filteredMemories.isEmpty()) {
                    HtmlGroupedCard(palette = palette) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp)
                                .testTag("saved_memories_empty_state"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matching memories" else "No saved memories yet",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tx
                                )
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Try a different search term or add a new memory."
                                } else {
                                    "Add a memory manually or ask DexCalc AI to remember important financial context, tax preferences, or business details."
                                },
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.mu
                                )
                            )
                            if (searchQuery.isBlank()) {
                                HtmlActionButton(
                                    text = "Add a memory",
                                    variant = HtmlButtonVariant.SECONDARY,
                                    palette = palette,
                                    testTag = "saved_memories_empty_add_btn",
                                    onClick = {
                                        draftContent = ""
                                        draftCategory = ""
                                        activeSheet = SavedMemoriesSheetState.CreateMemory
                                    }
                                )
                            }
                        }
                    }
                } else {
                    HtmlGroupedCard(palette = palette) {
                        filteredMemories.forEachIndexed { index, item ->
                            val sub = listOfNotNull(
                                item.category?.takeIf { it.isNotBlank() },
                                item.updatedAt?.takeIf { it.isNotBlank() } ?: item.createdAt?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ").takeIf { it.isNotBlank() }

                            HtmlCardRow(
                                title = item.content,
                                subtitle = sub,
                                icon = HtmlIconName.BOOKMARK,
                                showChevron = true,
                                showTopDivider = index > 0,
                                palette = palette,
                                testTag = "saved_memory_row_${item.id}",
                                onClick = {
                                    draftContent = item.content
                                    draftCategory = item.category.orEmpty()
                                    activeSheet = SavedMemoriesSheetState.EditMemory(item)
                                }
                            )
                        }
                    }
                }
            }

            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "saved_memories_back_button",
                        onClick = onBackClick
                    )
                }
            )
        }

        val sheetSnapshot = activeSheet
        HtmlFloatingBottomSheet(
            visible = sheetSnapshot != null,
            palette = palette,
            onDismiss = { if (!isMutating) activeSheet = null }
        ) {
            when (val current = sheetSnapshot) {
                is SavedMemoriesSheetState.CreateMemory -> {
                    HtmlSheetHeader(
                        title = "New memory",
                        subtitle = "Save a fact or preference for DexCalc AI to remember.",
                        palette = palette
                    )
                    AccountSheetTextInput(
                        value = draftContent,
                        onValueChange = { draftContent = it.take(500) },
                        placeholder = "e.g., My fiscal year ends in March and I file in Nigeria",
                        palette = palette,
                        singleLine = false,
                        testTag = "memory_create_input"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_create_cancel_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isMutating) "Saving…" else "Save",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_create_save_button",
                            onClick = {
                                val trimmed = draftContent.trim()
                                if (trimmed.isEmpty()) {
                                    toastMessage = "Enter a memory to save"
                                } else if (!isMutating) {
                                    isMutating = true
                                    onSaveMemory(trimmed, draftCategory.trim().takeIf { it.isNotEmpty() }) { res ->
                                        isMutating = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "Memory saved"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t save memory"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is SavedMemoriesSheetState.EditMemory -> {
                    HtmlSheetHeader(
                        title = "Edit memory",
                        subtitle = "Update or delete this saved memory.",
                        palette = palette
                    )
                    AccountSheetTextInput(
                        value = draftContent,
                        onValueChange = { draftContent = it.take(500) },
                        placeholder = "Memory details",
                        palette = palette,
                        singleLine = false,
                        testTag = "memory_edit_input"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Delete",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_delete_button",
                            onClick = {
                                activeSheet = SavedMemoriesSheetState.DeleteMemoryConfirm(current.item)
                            }
                        )
                        HtmlActionButton(
                            text = if (isMutating) "Saving…" else "Save",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_edit_save_button",
                            onClick = {
                                val trimmed = draftContent.trim()
                                if (trimmed.isEmpty()) {
                                    toastMessage = "Memory cannot be empty"
                                } else if (!isMutating) {
                                    isMutating = true
                                    onUpdateMemory(
                                        current.item.id,
                                        trimmed,
                                        draftCategory.trim().takeIf { it.isNotEmpty() }
                                    ) { res ->
                                        isMutating = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "Memory updated"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t update memory"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is SavedMemoriesSheetState.DeleteMemoryConfirm -> {
                    HtmlSheetHeader(
                        title = "Delete this memory?",
                        subtitle = "DexCalc AI will no longer use this memory in future conversations.",
                        palette = palette
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_delete_cancel_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isMutating) "Deleting…" else "Delete",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_delete_confirm_button",
                            onClick = {
                                if (!isMutating) {
                                    isMutating = true
                                    onDeleteMemory(current.item.id) { res ->
                                        isMutating = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "Memory deleted"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t delete memory"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                null -> Unit
            }
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

private sealed interface DataControlsSheetState {
    data object ConsentRequired : DataControlsSheetState
    data object DeleteAllConfirm : DataControlsSheetState
    data class ExportReady(val exportData: AgentMemoryExportData) : DataControlsSheetState
}

/**
 * Nested subpage for "Data controls" (`GET /api/v1/agent/memory?mode=settings`,
 * `POST /api/v1/agent/memory` `set_enabled`, `set_incognito`, `delete_all`, and `GET ?mode=export`).
 *
 * CRITICAL MEMORY STATE RULES:
 * - Never assumes memory is OFF by default.
 * - Never sends `set_enabled` automatically when opening the screen.
 * - Retrieves actual settings from `GET /api/v1/agent/memory?mode=settings` and displays an error with Retry if the GET fails.
 * - Requires explicit user review and consent before enabling memory for the first time.
 * - Pausing memory sends `{"action": "set_enabled", "enabled": false}` without deleting existing memories.
 */
@Composable
fun AccountDataControlsSubscreen(
    memorySettings: AgentMemorySettings?,
    isLoadingSettings: Boolean,
    settingsErrorMessage: String?,
    palette: MoreSettingsPalette,
    onLoadSettings: () -> Unit,
    onSetMemoryEnabled: (Boolean, Boolean?, (Result<AgentMemorySettings>) -> Unit) -> Unit,
    onSetMemoryIncognito: (Boolean, (Result<AgentMemorySettings>) -> Unit) -> Unit,
    onExportMemories: ((Result<AgentMemoryExportData>) -> Unit) -> Unit,
    onDeleteAllMemories: ((Result<Boolean>) -> Unit) -> Unit,
    onOpenSavedMemories: () -> Unit,
    onOpenAiSummary: () -> Unit,
    onBackClick: () -> Unit
) {
    BackHandler { onBackClick() }

    val context = LocalContext.current
    var activeSheet by remember { mutableStateOf<DataControlsSheetState?>(null) }
    var isMutating by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    // Fetch real memory settings on open; NEVER send set_enabled automatically
    LaunchedEffect(Unit) {
        onLoadSettings()
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("account_data_controls_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = contentTopOffset,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = 52.dp
                    )
            ) {
                HtmlPageHeading(
                    title = "Data controls",
                    subtitle = "Manage DexCalc AI memory, consent, export and deletion.",
                    palette = palette
                )

                HtmlSectionLabel(text = "Memory status", palette = palette)

                if (isLoadingSettings && memorySettings == null) {
                    HtmlGroupedCard(palette = palette) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                                .testTag("data_controls_loading_state"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = palette.tx,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Checking memory settings…",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    color = palette.mu
                                )
                            )
                        }
                    }
                } else if (memorySettings == null) {
                    // Error state — never display a false OFF toggle if settings could not be fetched
                    HtmlGroupedCard(palette = palette) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                                .testTag("data_controls_error_state"),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Couldn’t load memory settings",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tx
                                )
                            )
                            Text(
                                text = settingsErrorMessage ?: "Unable to verify your current memory status from the server.",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.mu
                                )
                            )
                            HtmlActionButton(
                                text = "Retry",
                                variant = HtmlButtonVariant.SECONDARY,
                                palette = palette,
                                testTag = "data_controls_retry_button",
                                onClick = onLoadSettings
                            )
                        }
                    }
                } else {
                    HtmlGroupedCard(palette = palette) {
                        HtmlCardRow(
                            title = "Current status",
                            subtitle = if (memorySettings.enabled) {
                                "DexCalc AI can remember helpful context across chats"
                            } else {
                                "Memory is paused. Existing memories are preserved"
                            },
                            icon = HtmlIconName.SPARK,
                            palette = palette,
                            testTag = "data_controls_status_row",
                            trailingContent = {
                                HtmlActiveIndicator(
                                    text = memorySettings.statusDisplayLabel,
                                    dotColor = if (memorySettings.enabled) palette.green else palette.amber
                                )
                            }
                        )
                        HtmlCardRow(
                            title = "Personalized memory",
                            subtitle = if (memorySettings.enabled) {
                                "Tap to pause without deleting saved memories"
                            } else {
                                "Allow DexCalc AI to save and recall your preferences"
                            },
                            icon = HtmlIconName.DB,
                            switchState = memorySettings.enabled,
                            showTopDivider = true,
                            palette = palette,
                            testTag = "data_controls_memory_toggle",
                            onClick = {
                                if (isMutating) return@HtmlCardRow
                                if (!memorySettings.enabled) {
                                    // Enabling memory: check if explicit consent is required
                                    if (!memorySettings.consentAccepted) {
                                        activeSheet = DataControlsSheetState.ConsentRequired
                                    } else {
                                        isMutating = true
                                        onSetMemoryEnabled(true, true) { res ->
                                            isMutating = false
                                            res.onSuccess {
                                                toastMessage = "Memory enabled"
                                            }.onFailure { err ->
                                                toastMessage = err.message ?: "Couldn’t enable memory"
                                            }
                                        }
                                    }
                                } else {
                                    // Pausing memory: sends enabled=false without deleting existing memories
                                    isMutating = true
                                    onSetMemoryEnabled(false, null) { res ->
                                        isMutating = false
                                        res.onSuccess {
                                            toastMessage = "Memory paused"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t pause memory"
                                        }
                                    }
                                }
                            }
                        )
                        HtmlCardRow(
                            title = "Incognito by default",
                            subtitle = "Start chats without reading or saving memories",
                            icon = HtmlIconName.EYE,
                            switchState = memorySettings.incognito,
                            showTopDivider = true,
                            palette = palette,
                            testTag = "data_controls_incognito_toggle",
                            onClick = {
                                if (isMutating) return@HtmlCardRow
                                val next = !memorySettings.incognito
                                isMutating = true
                                onSetMemoryIncognito(next) { res ->
                                    isMutating = false
                                    res.onSuccess {
                                        toastMessage = if (next) "Incognito enabled" else "Incognito turned off"
                                    }.onFailure { err ->
                                        toastMessage = err.message ?: "Couldn’t update incognito mode"
                                    }
                                }
                            }
                        )
                    }
                }

                HtmlSectionLabel(text = "Your memory data", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Saved memories",
                        subtitle = "View, search, add, edit or delete individual items",
                        icon = HtmlIconName.BOOKMARK,
                        showChevron = true,
                        palette = palette,
                        testTag = "data_controls_open_memories_row",
                        onClick = onOpenSavedMemories
                    )
                    HtmlCardRow(
                        title = "What DexCalc knows about you",
                        subtitle = "View your organized AI context summary",
                        icon = HtmlIconName.BULB,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "data_controls_open_summary_row",
                        onClick = onOpenAiSummary
                    )
                    HtmlCardRow(
                        title = "Export memory data",
                        subtitle = "Download or share your saved memories as JSON",
                        icon = HtmlIconName.UP,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "data_controls_export_row",
                        onClick = {
                            if (!isMutating) {
                                isMutating = true
                                onExportMemories { res ->
                                    isMutating = false
                                    res.onSuccess { data ->
                                        activeSheet = DataControlsSheetState.ExportReady(data)
                                    }.onFailure { err ->
                                        toastMessage = err.message ?: "Couldn’t export memory data"
                                    }
                                }
                            }
                        }
                    )
                    HtmlCardRow(
                        title = "Delete all memories",
                        subtitle = "Permanently erase all saved memories and summary",
                        icon = HtmlIconName.TRASH,
                        isDanger = true,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "data_controls_delete_all_row",
                        onClick = {
                            activeSheet = DataControlsSheetState.DeleteAllConfirm
                        }
                    )
                }

                HtmlSectionLabel(text = "How memory & privacy work", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                            .testTag("data_controls_privacy_explanation"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "You control what DexCalc AI remembers",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tx
                            )
                        )
                        Text(
                            text = "• When memory is enabled, DexCalc AI can remember helpful details you share (such as your preferred name, default currency, tax jurisdiction, or financial goals) to give more relevant answers.\n" +
                                "• Pausing memory stops DexCalc AI from saving new memories while keeping your existing saved memories intact.\n" +
                                "• In Incognito mode, chats do not save new memories or reference your saved memory profile.\n" +
                                "• You can edit or delete any individual memory, export a copy of your data, or delete all memories at any time.",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = palette.mu
                            )
                        )
                    }
                }
            }

            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "data_controls_back_button",
                        onClick = onBackClick
                    )
                }
            )
        }

        val sheetSnapshot = activeSheet
        HtmlFloatingBottomSheet(
            visible = sheetSnapshot != null,
            palette = palette,
            onDismiss = { if (!isMutating) activeSheet = null }
        ) {
            when (val current = sheetSnapshot) {
                is DataControlsSheetState.ConsentRequired -> {
                    Column(modifier = Modifier.testTag("memory_consent_sheet")) {
                        HtmlSheetHeader(
                            title = "Enable personalized memory?",
                            subtitle = "When enabled, DexCalc AI can save and recall helpful context from your conversations—such as your preferred name, tax profile, and financial preferences—to tailor future responses. You can review, pause, export, or delete your memories at any time in Data controls.",
                            palette = palette
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HtmlActionButton(
                                text = "Not now",
                                variant = HtmlButtonVariant.SECONDARY,
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                testTag = "memory_consent_cancel_button",
                                onClick = { activeSheet = null }
                            )
                            HtmlActionButton(
                                text = if (isMutating) "Enabling…" else "Agree and enable",
                                variant = HtmlButtonVariant.PRIMARY,
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                testTag = "memory_consent_accept_button",
                                onClick = {
                                    if (!isMutating) {
                                        isMutating = true
                                        onSetMemoryEnabled(true, true) { res ->
                                            isMutating = false
                                            res.onSuccess {
                                                activeSheet = null
                                                toastMessage = "Memory enabled"
                                            }.onFailure { err ->
                                                toastMessage = err.message ?: "Couldn’t enable memory"
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                is DataControlsSheetState.DeleteAllConfirm -> {
                    HtmlSheetHeader(
                        title = "Delete all memories?",
                        subtitle = "This permanently deletes all saved memories and your AI summary from your DexCalc account. This action can’t be undone.",
                        palette = palette
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "cancel_delete_all_memories_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isMutating) "Deleting…" else "Delete all",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "confirm_delete_all_memories_button",
                            onClick = {
                                if (!isMutating) {
                                    isMutating = true
                                    onDeleteAllMemories { res ->
                                        isMutating = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "All memories deleted"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t delete memories"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is DataControlsSheetState.ExportReady -> {
                    HtmlSheetHeader(
                        title = "Memory export ready",
                        subtitle = "Copy or share your exported DexCalc AI memory data (JSON).",
                        palette = palette
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.s1)
                            .padding(14.dp)
                            .testTag("memory_export_json_preview")
                    ) {
                        Text(
                            text = current.exportData.rawJson.take(600),
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = palette.mu
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Copy JSON",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_export_copy_button",
                            onClick = {
                                runCatching {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("DexCalc Memory Export", current.exportData.rawJson))
                                }
                                activeSheet = null
                                toastMessage = "Copied memory export"
                            }
                        )
                        HtmlActionButton(
                            text = "Share",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "memory_export_share_button",
                            onClick = {
                                val jsonText = current.exportData.rawJson
                                activeSheet = null
                                runCatching {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "DexCalc AI Memory Export")
                                        putExtra(Intent.EXTRA_TEXT, jsonText)
                                    }
                                    val chooser = Intent.createChooser(sendIntent, "Export Memory Data").apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(chooser)
                                }.onFailure {
                                    toastMessage = "Export ready"
                                }
                            }
                        )
                    }
                }

                null -> Unit
            }
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

/**
 * Rounded sheet input field matching `.sq` in `DexCalc · More and Settings (1).html`:
 * `.sq { display: flex; align-items: center; background: var(--s1); border-radius: 26px; height: 56px; padding: 0 18px; margin: 0 8px 14px }`
 */
@Composable
internal fun AccountSheetTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: MoreSettingsPalette,
    testTag: String,
    singleLine: Boolean = true
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 14.dp)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(palette.s1)
            .border(1.dp, palette.s2, RoundedCornerShape(26.dp))
            .padding(horizontal = 18.dp, vertical = if (singleLine) 0.dp else 14.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    color = palette.mu
                )
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                color = palette.tx
            ),
            cursorBrush = SolidColor(palette.tx),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
