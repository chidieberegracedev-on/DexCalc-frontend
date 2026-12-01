package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CalculatorRegistry
import com.example.data.db.CalculationHistory
import com.example.telemetry.DexAnalytics
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L

internal fun groupHistoryForDisplay(
    items: List<CalculationHistory>,
    nowMillis: Long = System.currentTimeMillis()
): List<Pair<String, List<CalculationHistory>>> {
    if (items.isEmpty()) return emptyList()
    val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    val groups = LinkedHashMap<String, MutableList<CalculationHistory>>()
    items.sortedByDescending { it.timestamp }.forEach { item ->
        val label = if ((nowMillis - item.timestamp) <= SEVEN_DAYS_MILLIS) {
            "Last 7 days"
        } else {
            monthFormat.format(Date(item.timestamp))
        }
        groups.getOrPut(label) { mutableListOf() }.add(item)
    }
    return groups.entries.map { it.key to it.value }
}

private data class HistoryToastState(
    val message: String,
    val actionLabel: String? = null,
    val isUndoDelete: Boolean = false
)

@Composable
fun HistoryScreen(
    historyList: List<CalculationHistory>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    onRestoreHistoryItem: (CalculationHistory) -> Unit = {},
    onRepeatHistoryItem: ((CalculationHistory) -> Unit)? = null,
    onSaveHistoryItem: ((CalculationHistory) -> Unit)? = null,
    onDeleteBatchHistory: (Set<Long>) -> Unit = {},
    onClearAll: () -> Unit = {},
    onBackClick: () -> Unit = {},
    onNavigateTo: (String) -> Unit = {},
    totalHistoryCount: Int = historyList.size
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()
    val listState = rememberLazyListState()
    val topBarContentOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    var selectedCategory by remember { mutableStateOf(HistoryCategoryFilter.ALL) }
    var activeMenuItemId by remember { mutableStateOf<Long?>(null) }
    var selectedDetailItemId by remember { mutableStateOf<Long?>(null) }
    var pendingUndoDelete by remember { mutableStateOf<CalculationHistory?>(null) }
    var toastState by remember { mutableStateOf<HistoryToastState?>(null) }

    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    val menuAnchorBounds = remember { mutableStateMapOf<Long, Rect>() }

    // Effective total count ignores temporary search filtering when caller provides totalHistoryCount
    val effectiveTotalCount = maxOf(totalHistoryCount, historyList.size)

    // Filter items by selected category and query cleanly across title, result, and inputs
    val filteredItems = remember(historyList, selectedCategory, searchQuery) {
        val trimmed = searchQuery.trim()
        historyList.filter { item ->
            val categoryMatch = when (selectedCategory) {
                HistoryCategoryFilter.ALL -> true
                HistoryCategoryFilter.FAVORITES -> item.isFavorite
                else -> historyCategoryForCalculator(item.calculatorType) == selectedCategory
            }
            if (!categoryMatch) return@filter false
            if (trimmed.isEmpty()) return@filter true

            val parsed = parseHistoryDisplay(item)
            val calcInfo = CalculatorRegistry.getInfo(item.calculatorType)
            val registryTitle = context.getString(calcInfo.titleRes)
            item.calculatorTitle.contains(trimmed, ignoreCase = true) ||
                registryTitle.contains(trimmed, ignoreCase = true) ||
                item.resultSummary.contains(trimmed, ignoreCase = true) ||
                item.resultJson.contains(trimmed, ignoreCase = true) ||
                item.inputsJson.contains(trimmed, ignoreCase = true) ||
                parsed.heroValue.contains(trimmed, ignoreCase = true) ||
                parsed.caption.contains(trimmed, ignoreCase = true)
        }
    }

    val groupedItems = remember(filteredItems) {
        groupHistoryForDisplay(filteredItems)
    }

    val activeMenuItem = remember(activeMenuItemId, historyList) {
        activeMenuItemId?.let { id -> historyList.find { it.id == id } }
    }
    val selectedDetailItem = remember(selectedDetailItemId, historyList) {
        selectedDetailItemId?.let { id -> historyList.find { it.id == id } }
    }

    // Close overflow menu when list scrolls (matching HTML `#sc.addEventListener('scroll', ...)`)
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                activeMenuItemId = null
            }
    }

    // Auto-dismiss top floating pill toast (4.5s for Undo delete, 1.8s otherwise)
    LaunchedEffect(toastState) {
        val currentToast = toastState ?: return@LaunchedEffect
        delay(if (currentToast.isUndoDelete) 4500L else 1800L)
        if (toastState == currentToast) {
            toastState = null
            if (currentToast.isUndoDelete) {
                pendingUndoDelete = null
            }
        }
    }

    fun copyHistoryResult(item: CalculationHistory) {
        val parsed = parseHistoryDisplay(item)
        val valueToCopy = parsed.heroValue.ifBlank { item.resultSummary }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DexCalc Result", valueToCopy))
        DexAnalytics.logEvent("result_copied", mapOf("calculator_type" to item.calculatorType))
        toastState = HistoryToastState(message = "Copied $valueToCopy")
    }

    fun shareHistoryResult(item: CalculationHistory) {
        val calcInfo = CalculatorRegistry.getInfo(item.calculatorType)
        val title = item.calculatorTitle.ifBlank { context.getString(calcInfo.titleRes) }
        val shareText = buildString {
            appendLine(title)
            append(item.resultSummary.ifBlank { item.resultJson })
            if (item.inputsJson.isNotBlank()) {
                appendLine()
                append(item.inputsJson)
            }
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, shareText)
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Calculation"))
        DexAnalytics.logEvent("result_shared", mapOf("calculator_type" to item.calculatorType))
    }

    fun toggleFavoriteWithToast(item: CalculationHistory) {
        val newFav = !item.isFavorite
        onToggleFavorite(item.id, item.isFavorite)
        toastState = HistoryToastState(
            message = if (newFav) "Added to favorites" else "Removed from favorites"
        )
    }

    fun deleteWithUndo(item: CalculationHistory) {
        pendingUndoDelete = item
        onDeleteHistoryItem(item.id)
        DexAnalytics.logHistoryAction("single_delete", 1)
        toastState = HistoryToastState(
            message = "Deleted from history",
            actionLabel = "Undo",
            isUndoDelete = true
        )
    }

    fun repeatItem(item: CalculationHistory) {
        if (onRepeatHistoryItem != null) {
            onRepeatHistoryItem(item)
        } else {
            onNavigateTo(CalculatorRegistry.getInfo(item.calculatorType).route)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .onGloballyPositioned { coords ->
                rootBounds = coords.boundsInRoot()
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .testTag("history_list"),
            contentPadding = PaddingValues(
                top = topBarContentOffset,
                bottom = 60.dp,
                start = 20.dp,
                end = 20.dp
            )
        ) {
            // Heading, Dynamic Subtitle, Search Pill & Filter Chips
            item(key = "history_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                ) {
                    Text(
                        text = "History",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 32.sp,
                            lineHeight = 35.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.96).sp,
                            color = palette.tx
                        ),
                        modifier = Modifier.testTag("history_title")
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    val subtitleText = when (effectiveTotalCount) {
                        0 -> "Nothing saved yet"
                        1 -> "1 saved calculation"
                        else -> "$effectiveTotalCount saved calculations"
                    }
                    Text(
                        text = subtitleText,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Normal,
                            color = palette.mu
                        ),
                        modifier = Modifier.testTag("history_count_subtitle")
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Rounded Search Pill (.sq)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(palette.s1)
                            .padding(start = 18.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HistoryActionVectorIcon(
                            icon = HistoryActionIcon.SEARCH,
                            tint = palette.mu,
                            size = 20.dp
                        )

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search your calculations",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = palette.mu
                                    )
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                cursorBrush = SolidColor(palette.tx),
                                textStyle = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.tx
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Search history" }
                                    .testTag("history_search_input")
                            )
                        }

                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(palette.s2)
                                    .clickable(role = Role.Button) { onSearchQueryChange("") }
                                    .semantics { contentDescription = "Clear search" }
                                    .testTag("history_search_clear"),
                                contentAlignment = Alignment.Center
                            ) {
                                HistoryActionVectorIcon(
                                    icon = HistoryActionIcon.CLEAR,
                                    tint = palette.tx,
                                    size = 18.dp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Horizontally Scrollable Filter Chips (.chips)
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_filter_chips"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(HistoryCategoryFilter.entries) { filter ->
                            HistoryFilterChip(
                                label = filter.label,
                                selected = selectedCategory == filter,
                                palette = palette,
                                testTag = "history_filter_${filter.name.lowercase(Locale.US)}",
                                onClick = { selectedCategory = filter }
                            )
                        }
                    }
                }
            }

            if (groupedItems.isEmpty()) {
                item(key = "history_empty_state") {
                    val emptyTitle = when {
                        effectiveTotalCount == 0 && historyList.isEmpty() -> "No history yet"
                        selectedCategory == HistoryCategoryFilter.FAVORITES && searchQuery.isBlank() -> "No favorites yet"
                        else -> "No matches found"
                    }
                    val emptyDesc = when {
                        effectiveTotalCount == 0 && historyList.isEmpty() ->
                            "Your calculations will appear here after you run them."
                        selectedCategory == HistoryCategoryFilter.FAVORITES && searchQuery.isBlank() ->
                            "Tap the menu on a result and choose Favorite."
                        else ->
                            "Try a different search or filter."
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 60.dp, horizontal = 20.dp)
                            .testTag("history_empty_state"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = emptyTitle,
                            textAlign = TextAlign.Center,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.tx
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = emptyDesc,
                            textAlign = TextAlign.Center,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                lineHeight = 22.5.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                    }
                }
            } else {
                groupedItems.forEach { (groupLabel, groupRows) ->
                    item(key = "group_header_$groupLabel") {
                        Text(
                            text = groupLabel,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.mu
                            ),
                            modifier = Modifier
                                .padding(start = 6.dp, end = 6.dp, top = 26.dp, bottom = 10.dp)
                                .testTag("history_group_${groupLabel.lowercase(Locale.US).replace(" ", "_")}")
                        )
                    }

                    item(key = "group_card_$groupLabel") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                        ) {
                            groupRows.forEachIndexed { index, item ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = palette.s2
                                    )
                                }
                                HistoryEntryRow(
                                    item = item,
                                    palette = palette,
                                    onCardClick = { selectedDetailItemId = item.id },
                                    onRepeatClick = { repeatItem(item) },
                                    onMoreClick = { activeMenuItemId = item.id },
                                    onMorePositioned = { bounds -> menuAnchorBounds[item.id] = bounds }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Subtle Fading Top Bar with Circular Back Button
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    testTag = "history_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Contextual Floating-Glass Overflow Menu
        HistoryOverflowMenuOverlay(
            item = activeMenuItem,
            anchorBounds = activeMenuItemId?.let { menuAnchorBounds[it] },
            rootBounds = rootBounds,
            palette = palette,
            onDismiss = { activeMenuItemId = null },
            onToggleFavorite = { target ->
                activeMenuItemId = null
                toggleFavoriteWithToast(target)
            },
            onCopyResult = { target ->
                activeMenuItemId = null
                copyHistoryResult(target)
            },
            onShareResult = { target ->
                activeMenuItemId = null
                shareHistoryResult(target)
            },
            onDeleteItem = { target ->
                activeMenuItemId = null
                deleteWithUndo(target)
            }
        )

        // Saved Calculation Result Detail Sheet when selecting a History Entry
        HistoryResultDetailSheet(
            item = selectedDetailItem,
            palette = palette,
            onDismiss = { selectedDetailItemId = null },
            onRepeat = { target ->
                selectedDetailItemId = null
                repeatItem(target)
            },
            onToggleFavorite = { target ->
                toggleFavoriteWithToast(target)
            },
            onCopy = { target ->
                copyHistoryResult(target)
            },
            onShare = { target ->
                shareHistoryResult(target)
            },
            onSaveToMyCalculations = if (onSaveHistoryItem != null) {
                { target ->
                    onSaveHistoryItem(target)
                    selectedDetailItemId = null
                    toastState = HistoryToastState(message = "Saved to My Calculations")
                }
            } else {
                null
            }
        )

        // Floating Top Pill Toast with Undo support
        HtmlTopToastOverlay(
            message = toastState?.message,
            palette = palette,
            actionLabel = toastState?.actionLabel,
            onAction = if (toastState?.isUndoDelete == true && pendingUndoDelete != null) {
                {
                    pendingUndoDelete?.let { restored ->
                        onRestoreHistoryItem(restored)
                        pendingUndoDelete = null
                        toastState = HistoryToastState(message = "Restored")
                    }
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun HistoryFilterChip(
    label: String,
    selected: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "chipScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) palette.tx else palette.s1,
        animationSpec = tween(200),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) palette.bg else palette.mu,
        animationSpec = tween(200),
        label = "chipText"
    )

    Box(
        modifier = Modifier
            .height(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(19.dp))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 16.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        )
    }
}

@Composable
private fun HistoryEntryRow(
    item: CalculationHistory,
    palette: MoreSettingsPalette,
    onCardClick: () -> Unit,
    onRepeatClick: () -> Unit,
    onMoreClick: () -> Unit,
    onMorePositioned: (Rect) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault()) }
    val calcInfo = remember(item.calculatorType) { CalculatorRegistry.getInfo(item.calculatorType) }
    val localizedTitle = stringResource(calcInfo.titleRes)
    val displayTitle = item.calculatorTitle.ifBlank { localizedTitle }
    val parsed = remember(item.resultSummary, item.resultJson, item.inputsJson) {
        parseHistoryDisplay(item)
    }

    val repeatInteraction = remember { MutableInteractionSource() }
    val repeatPressed by repeatInteraction.collectIsPressedAsState()
    val repeatScale by animateFloatAsState(
        targetValue = if (repeatPressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "repeatScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 14.dp)
            .testTag("history_item_${item.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 44dp circular calculator icon
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.s2),
                contentAlignment = Alignment.Center
            ) {
                HistoryCalculatorVectorIcon(
                    calculatorType = item.calculatorType,
                    tint = palette.tx,
                    size = 20.dp
                )
            }

            // Middle content column (.tx)
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                    if (item.isFavorite) {
                        HistoryActionVectorIcon(
                            icon = HistoryActionIcon.STAR,
                            tint = palette.amber,
                            size = 13.dp,
                            filled = true,
                            modifier = Modifier.testTag("history_fav_star_${item.id}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = parsed.heroValue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.44).sp,
                        color = palette.tx
                    )
                )

                if (parsed.caption.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = parsed.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            color = palette.mu
                        )
                    )
                }
            }

            // Three-dot overflow button (.mb: 36dp circle, offset -6dp top/end)
            Box(
                modifier = Modifier
                    .offset(x = 6.dp, y = (-6).dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMoreClick)
                    .onGloballyPositioned { coords ->
                        onMorePositioned(coords.boundsInRoot())
                    }
                    .semantics { contentDescription = "More options" }
                    .testTag("history_more_button_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                HistoryActionVectorIcon(
                    icon = HistoryActionIcon.MORE,
                    tint = palette.mu,
                    size = 20.dp
                )
            }
        }

        // Bottom row (.r2): timestamp left + Repeat pill button right, aligned under text column (58dp start)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 58.dp, top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dateFormat.format(Date(item.timestamp)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )

            Row(
                modifier = Modifier
                    .height(36.dp)
                    .graphicsLayer {
                        scaleX = repeatScale
                        scaleY = repeatScale
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.s2)
                    .clickable(
                        interactionSource = repeatInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onRepeatClick
                    )
                    .padding(horizontal = 14.dp)
                    .testTag("history_repeat_button_${item.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                HistoryActionVectorIcon(
                    icon = HistoryActionIcon.REPEAT,
                    tint = palette.tx,
                    size = 16.dp
                )
                Text(
                    text = "Repeat",
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }
    }
}
