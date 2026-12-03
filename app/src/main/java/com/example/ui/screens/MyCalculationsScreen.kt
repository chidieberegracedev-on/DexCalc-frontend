package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MyCalculationsScreen(
    savedList: List<SavedCalculation>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNavigateToDetail: (Long) -> Unit,
    onNavigateToCalculate: () -> Unit,
    onBackClick: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    var selectedFilter by remember { mutableStateOf("All") }
    var isSearchFocused by remember { mutableStateOf(false) }

    val categories = remember {
        listOf("All", "Tax", "Loans", "Investing", "Business", "Personal")
    }

    val filteredList = remember(savedList, selectedFilter, searchQuery) {
        savedList.filter { item ->
            val matchesCategory = when (selectedFilter) {
                "All" -> true
                "Tax" -> item.calculatorId == "TAX"
                "Loans" -> item.calculatorId in listOf("LOAN", "MORTGAGE")
                "Investing" -> item.calculatorId in listOf("COMPOUND", "ROI")
                "Business" -> item.calculatorId in listOf("MARGIN", "BREAKEVEN", "LOAN")
                "Personal" -> item.calculatorId in listOf(
                    "SALARY",
                    "CURRENCY",
                    "DISCOUNT",
                    "PERCENTAGE",
                    "MORTGAGE"
                )
                else -> true
            }
            val matchesQuery = if (searchQuery.isBlank()) {
                true
            } else {
                item.title.contains(searchQuery, ignoreCase = true) ||
                    item.calculatorTitle.contains(searchQuery, ignoreCase = true) ||
                    item.resultSummary.contains(searchQuery, ignoreCase = true) ||
                    item.inputsSummary.contains(searchQuery, ignoreCase = true)
            }
            matchesCategory && matchesQuery
        }
    }

    val hasActiveFilters = searchQuery.isNotBlank() || selectedFilter != "All"
    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val subtitleText = remember(savedList.size) {
        when (savedList.size) {
            0 -> "Save results you want to revisit or turn into plans."
            1 -> "1 saved calculation ready to revisit or recalculate."
            else -> "${savedList.size} saved calculations ready to revisit or recalculate."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("my_calculations_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("my_calculations_list"),
                contentPadding = PaddingValues(
                    top = contentTopOffset,
                    bottom = 48.dp + navBottomPadding
                )
            ) {
                // Editorial heading
                item(key = "header") {
                    HtmlPageHeading(
                        title = "My Calculations",
                        subtitle = subtitleText,
                        palette = palette,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }

                // Pill Search Bar
                item(key = "search") {
                    DexPillSearchField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = "Search saved calculations…",
                        isFocused = isSearchFocused,
                        onFocusChanged = { isSearchFocused = it },
                        palette = palette,
                        testTag = "my_calculations_search_input",
                        clearTestTag = "my_calculations_clear_search_button",
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Horizontal Bleeding Filter Chips
                item(key = "filters") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories, key = { it }) { category ->
                            DexFilterPillChip(
                                label = category,
                                selected = category == selectedFilter,
                                palette = palette,
                                testTag = "my_calculations_chip_${category.lowercase()}",
                                onClick = { selectedFilter = category }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }

                // Results or Empty State
                if (filteredList.isEmpty()) {
                    item(key = "empty_state") {
                        SavedCalculationsEmptyState(
                            hasActiveFilters = hasActiveFilters,
                            palette = palette,
                            onStartCalculating = onNavigateToCalculate,
                            onClearFilters = {
                                onSearchQueryChange("")
                                selectedFilter = "All"
                            },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    if (hasActiveFilters) {
                        item(key = "filtered_meta") {
                            val countLabel = if (filteredList.size == 1) {
                                "1 matching result"
                            } else {
                                "${filteredList.size} matching results"
                            }
                            Text(
                                text = countLabel,
                                modifier = Modifier.padding(
                                    start = 26.dp,
                                    end = 26.dp,
                                    bottom = 10.dp
                                ),
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.mu
                                )
                            )
                        }
                    }

                    items(filteredList, key = { it.id }) { item ->
                        SavedCalculationItemCard(
                            item = item,
                            palette = palette,
                            onClick = { onNavigateToDetail(item.id) },
                            modifier = Modifier.padding(
                                start = 20.dp,
                                end = 20.dp,
                                bottom = 12.dp
                            )
                        )
                    }
                }
            }

            // Fading Top Bar
            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "my_calculations_back_button",
                        onClick = onBackClick
                    )
                },
                trailingAction = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.PLUS,
                        palette = palette,
                        contentDescription = "New calculation",
                        testTag = "my_calculations_new_button",
                        onClick = onNavigateToCalculate
                    )
                }
            )
        }
    }
}

@Composable
internal fun DexPillSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isFocused: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    palette: MoreSettingsPalette,
    testTag: String,
    clearTestTag: String,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isFocused) palette.s2 else palette.s1
    val borderColor = if (isFocused) palette.s3 else Color.Transparent

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(bgColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(26.dp))
            .padding(start = 18.dp, end = if (value.isNotEmpty()) 10.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HtmlIcon(
            name = HtmlIconName.SEARCH,
            tint = palette.mu,
            size = 18.dp
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = palette.tx
            ),
            cursorBrush = SolidColor(palette.tx),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { onFocusChanged(it.isFocused) }
                .testTag(testTag),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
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
                    innerTextField()
                }
            }
        )

        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.s3)
                    .clickable { onValueChange("") }
                    .semantics { contentDescription = "Clear search" }
                    .testTag(clearTestTag),
                contentAlignment = Alignment.Center
            ) {
                DexCloseGlyph(
                    tint = palette.tx,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
internal fun DexCloseGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val inset = stroke * 0.5f
        drawLine(
            color = tint,
            start = Offset(inset, inset),
            end = Offset(size.width - inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(size.width - inset, inset),
            end = Offset(inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun DexFilterPillChip(
    label: String,
    selected: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "chipScale"
    )

    val bgColor = if (selected) palette.tx else palette.s1
    val textColor = if (selected) palette.bg else palette.mu

    Box(
        modifier = modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor
            )
        )
    }
}

@Composable
private fun SavedCalculationItemCard(
    item: SavedCalculation,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "savedCardScale"
    )

    val parsedResult = remember(item.resultSummary, item.resultState) {
        parseSavedResultDisplay(item.resultSummary, item.resultState)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag("saved_calc_card_${item.id}")
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Metadata Row: Calculator type pill + saved date
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HtmlPillBadge(
                text = item.calculatorTitle,
                backgroundColor = palette.s2,
                textColor = palette.mu
            )

            Text(
                text = formatSavedRelativeDate(item.updatedAt),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
        }

        // Title + Optional Inputs Summary
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                    color = palette.tx
                )
            )

            if (item.inputsSummary.isNotBlank()) {
                Text(
                    text = item.inputsSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }
        }

        // Hairline separator matching Dex calculation cards
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.s2)
        )

        // Result Row + Neutral Circle Chevron
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!parsedResult.label.isNullOrBlank()) {
                    Text(
                        text = parsedResult.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                }
                Text(
                    text = parsedResult.value,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 21.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.42).sp,
                        color = palette.tx
                    )
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.s2),
                contentAlignment = Alignment.Center
            ) {
                HtmlIcon(
                    name = HtmlIconName.CHEV,
                    tint = palette.tx,
                    size = 16.dp,
                    contentDescription = "Open calculation"
                )
            }
        }
    }
}

@Composable
private fun SavedCalculationsEmptyState(
    hasActiveFilters: Boolean,
    palette: MoreSettingsPalette,
    onStartCalculating: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 24.dp, vertical = 36.dp)
            .testTag("my_calculations_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(palette.s2),
            contentAlignment = Alignment.Center
        ) {
            HtmlIcon(
                name = if (hasActiveFilters) HtmlIconName.SEARCH else HtmlIconName.BOOKMARK,
                tint = palette.tx,
                size = 24.dp
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = if (hasActiveFilters) "No matching calculations" else "No saved calculations yet",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = palette.tx
            )
        )

        Text(
            text = if (hasActiveFilters) {
                "Try a different keyword or switch back to All."
            } else {
                "Save results from any calculator so you can revisit, compare, or turn them into plans."
            },
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.5.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(6.dp))

        HtmlActionButton(
            text = if (hasActiveFilters) "Clear filters" else "Start calculating",
            variant = HtmlButtonVariant.PRIMARY,
            palette = palette,
            testTag = if (hasActiveFilters) "my_calculations_clear_filters_button" else "my_calculations_start_button",
            onClick = if (hasActiveFilters) onClearFilters else onStartCalculating
        )
    }
}

private data class ParsedSavedResult(
    val label: String?,
    val value: String
)

private fun parseSavedResultDisplay(
    resultSummary: String,
    resultState: String
): ParsedSavedResult {
    val raw = resultSummary.ifBlank { resultState }.trim()
    val colonIdx = raw.indexOf(':')
    return if (colonIdx in 1 until raw.length - 1) {
        val label = raw.substring(0, colonIdx).trim()
        val value = raw.substring(colonIdx + 1).trim()
        if (value.isNotEmpty() && label.length <= 32) {
            ParsedSavedResult(label = label, value = value)
        } else {
            ParsedSavedResult(label = null, value = raw)
        }
    } else {
        ParsedSavedResult(label = null, value = raw)
    }
}

private fun formatSavedRelativeDate(timestamp: Long): String {
    val diff = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    val days = diff / (1000L * 60L * 60L * 24L)
    return when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days < 7L -> "$days days ago"
        else -> {
            val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            sdf.format(Date(timestamp))
        }
    }
}
