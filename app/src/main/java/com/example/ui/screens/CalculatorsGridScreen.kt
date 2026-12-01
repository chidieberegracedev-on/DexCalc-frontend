package com.example.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalculatorInfo
import com.example.data.CalculatorRegistry
import com.example.monetization.AdNativeView
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.HomeRedesignPalette
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.homeRedesignPalette
import java.util.Locale

data class CategoryFilter(
    val id: String,
    @StringRes val labelRes: Int
)

@Composable
fun CalculatorsGridScreen(
    favoriteKeys: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onNavigateTo: (String) -> Unit,
    onOpenSearch: () -> Unit = {},
    calculatorUsageCounts: Map<String, Int> = emptyMap(),
    hasActiveReminderBadge: Boolean = false,
    onOpenNotifications: () -> Unit = {},
    onOpenAiAssistant: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = homeRedesignPalette(LocalDexColors.current.isDark)
    val allCalculators = remember { CalculatorRegistry.allCalculators }

    var selectedCategoryId by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }

    val categoryFilters = remember {
        listOf(
            CategoryFilter("all", R.string.cat_all),
            CategoryFilter("most_used", R.string.cat_most_used),
            CategoryFilter("business", R.string.cat_business),
            CategoryFilter("personal", R.string.cat_personal),
            CategoryFilter("investing", R.string.cat_investing)
        )
    }

    val sortByRealUsageAndFav: (List<CalculatorInfo>) -> List<CalculatorInfo> = remember(favoriteKeys, calculatorUsageCounts) {
        { list ->
            list.withIndex()
                .sortedWith(
                    compareByDescending<IndexedValue<CalculatorInfo>> { calculatorUsageCounts[it.value.key] ?: 0 }
                        .thenByDescending { favoriteKeys.contains(it.value.key) }
                        .thenBy { it.index }
                )
                .map { it.value }
        }
    }

    val pinnedFavorites = remember(favoriteKeys, calculatorUsageCounts) {
        sortByRealUsageAndFav(allCalculators.filter { favoriteKeys.contains(it.key) })
    }

    val searchFiltered = remember(searchQuery, allCalculators, favoriteKeys, calculatorUsageCounts) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            allCalculators
        } else {
            sortByRealUsageAndFav(
                allCalculators.filter { calc ->
                    val title = context.getString(calc.titleRes)
                    val subtitle = context.getString(calc.subtitleRes)
                    val category = context.getString(calc.categoryRes)
                    title.contains(q, ignoreCase = true) ||
                        subtitle.contains(q, ignoreCase = true) ||
                        category.contains(q, ignoreCase = true) ||
                        calc.key.contains(q, ignoreCase = true)
                }
            )
        }
    }

    val categoryCalculators = remember(selectedCategoryId, favoriteKeys, calculatorUsageCounts) {
        when (selectedCategoryId) {
            "most_used" -> {
                val usedOnly = allCalculators.filter { (calculatorUsageCounts[it.key] ?: 0) > 0 }
                if (usedOnly.isNotEmpty()) {
                    sortByRealUsageAndFav(usedOnly)
                } else {
                    sortByRealUsageAndFav(allCalculators.filter { it.categoryRes == R.string.cat_most_used })
                }
            }
            "business" -> sortByRealUsageAndFav(allCalculators.filter { it.categoryRes == R.string.cat_business })
            "personal" -> sortByRealUsageAndFav(allCalculators.filter { it.categoryRes == R.string.cat_personal })
            "investing" -> sortByRealUsageAndFav(allCalculators.filter { it.key in listOf("COMPOUND", "ROI") })
            else -> allCalculators
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .testTag("calculators_list"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp)
        ) {
            // 1. HEADER: Calculators + Notification Bell (+ AI Sparkle when agent is enabled)
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.calculators_grid_title),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        color = palette.primaryText,
                        modifier = Modifier.testTag("calculators_header_title")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .testTag("calculators_notifications_button")
                                .clickable(
                                    role = Role.Button,
                                    onClick = onOpenNotifications
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(palette.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Notifications,
                                    contentDescription = stringResource(R.string.notifications_bell_desc),
                                    tint = palette.primaryText,
                                    modifier = Modifier.size(21.dp)
                                )
                                if (hasActiveReminderBadge) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 10.dp, end = 10.dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(palette.positiveAccent)
                                    )
                                }
                            }
                        }

                        if (onOpenAiAssistant != null) {
                            com.example.agent.ui.DexCalcSparkleButton(
                                onClick = onOpenAiAssistant,
                                palette = palette,
                                testTagName = "calculators_ai_assistant_button"
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 2. SEARCH BAR (Interactive live filter)
            item(key = "search") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.surface)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = palette.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.search_calculators_count_placeholder,
                                    allCalculators.size
                                ),
                                fontSize = 15.sp,
                                color = palette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                color = palette.primaryText
                            ),
                            cursorBrush = SolidColor(palette.primaryText),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calculators_search_input")
                        )
                    }

                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("calculators_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.calculators_clear_search),
                                tint = palette.secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // 3. CATEGORY FILTER PILLS
            item(key = "category_pills") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calculators_filter_pills"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(categoryFilters, key = { it.id }) { cat ->
                        val isSelected = cat.id == selectedCategoryId
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(if (isSelected) palette.primaryAction else palette.surface)
                                .testTag("calculators_pill_${cat.id}")
                                .clickable(role = Role.Tab) { selectedCategoryId = cat.id }
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(cat.labelRes),
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) palette.onPrimaryAction else palette.primaryText,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }

            // 4. FAVORITES SECTION (Shown in "All" when favorites exist and not searching)
            if (searchQuery.isBlank() && selectedCategoryId == "all" && pinnedFavorites.isNotEmpty()) {
                item(key = "favorites_section") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.calculators_favorites_section),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.secondaryText
                            )
                            Text(
                                text = pinnedFavorites.size.toString(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.secondaryText
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("calculators_favorites_row"),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(pinnedFavorites, key = { "fav_chip_${it.key}" }) { calc ->
                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(palette.surface)
                                        .testTag("calculators_fav_chip_${calc.key.lowercase(Locale.ROOT)}")
                                        .clickable(role = Role.Button) { onNavigateTo(calc.route) }
                                        .padding(start = 14.dp, end = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = calculatorOutlineIcon(calc.key),
                                        contentDescription = null,
                                        tint = palette.primaryText,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = stringResource(calc.titleRes),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.primaryText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }

            // 5. SEARCH RESULTS OR GROUPED CATEGORY SECTIONS
            if (searchQuery.isNotBlank()) {
                val resultsInCat = if (selectedCategoryId == "all") {
                    searchFiltered
                } else {
                    val allowedKeys = categoryCalculators.map { it.key }.toSet()
                    searchFiltered.filter { it.key in allowedKeys }
                }

                if (resultsInCat.isEmpty()) {
                    item(key = "search_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.surface)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.no_calculators_match),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primaryText
                            )
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(palette.tertiarySurface)
                                    .clickable { searchQuery = "" }
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.calculators_clear_search),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primaryText
                                )
                            }
                        }
                    }
                } else {
                    item(key = "search_results_group") {
                        CalculatorGroupSection(
                            title = stringResource(R.string.calculators_search_results),
                            calculators = resultsInCat,
                            favoriteKeys = favoriteKeys,
                            palette = palette,
                            onToggleFavorite = onToggleFavorite,
                            onNavigateTo = onNavigateTo
                        )
                    }
                }
            } else if (selectedCategoryId == "all") {
                val mostUsedGroup = sortByRealUsageAndFav(
                    allCalculators.filter { it.categoryRes == R.string.cat_most_used }
                )
                val businessGroup = sortByRealUsageAndFav(
                    allCalculators.filter { it.categoryRes == R.string.cat_business }
                )
                val personalGroup = sortByRealUsageAndFav(
                    allCalculators.filter { it.categoryRes == R.string.cat_personal }
                )

                item(key = "group_most_used") {
                    CalculatorGroupSection(
                        title = stringResource(R.string.cat_most_used),
                        calculators = mostUsedGroup,
                        favoriteKeys = favoriteKeys,
                        palette = palette,
                        onToggleFavorite = onToggleFavorite,
                        onNavigateTo = onNavigateTo
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                item(key = "native_ad_strip") {
                    AdNativeView(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        onProUpgradeClick = { onNavigateTo(NavRoutes.SETTINGS) },
                        compactStyle = true,
                        isDark = palette.isDark
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                item(key = "group_business") {
                    CalculatorGroupSection(
                        title = stringResource(R.string.cat_business),
                        calculators = businessGroup,
                        favoriteKeys = favoriteKeys,
                        palette = palette,
                        onToggleFavorite = onToggleFavorite,
                        onNavigateTo = onNavigateTo
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                item(key = "group_personal") {
                    CalculatorGroupSection(
                        title = stringResource(R.string.cat_personal),
                        calculators = personalGroup,
                        favoriteKeys = favoriteKeys,
                        palette = palette,
                        onToggleFavorite = onToggleFavorite,
                        onNavigateTo = onNavigateTo
                    )
                }
            } else {
                val selectedLabelRes = categoryFilters
                    .firstOrNull { it.id == selectedCategoryId }?.labelRes ?: R.string.cat_all

                item(key = "filtered_group_$selectedCategoryId") {
                    CalculatorGroupSection(
                        title = stringResource(selectedLabelRes),
                        calculators = categoryCalculators,
                        favoriteKeys = favoriteKeys,
                        palette = palette,
                        onToggleFavorite = onToggleFavorite,
                        onNavigateTo = onNavigateTo
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AdNativeView(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        onProUpgradeClick = { onNavigateTo(NavRoutes.SETTINGS) },
                        compactStyle = true,
                        isDark = palette.isDark
                    )
                }
            }
        }
    }
}

@Composable
private fun CalculatorGroupSection(
    title: String,
    calculators: List<CalculatorInfo>,
    favoriteKeys: Set<String>,
    palette: HomeRedesignPalette,
    onToggleFavorite: (String) -> Unit,
    onNavigateTo: (String) -> Unit
) {
    if (calculators.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(palette.surface)
        ) {
            calculators.forEachIndexed { index, calc ->
                if (index > 0) {
                    HorizontalDivider(
                        color = palette.rowDivider,
                        thickness = 1.dp
                    )
                }

                val isFav = favoriteKeys.contains(calc.key)
                val calcTitle = stringResource(calc.titleRes)
                val calcSubtitle = stringResource(calc.subtitleRes)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calculator_row_${calc.key.lowercase(Locale.ROOT)}")
                        .clickable(role = Role.Button) { onNavigateTo(calc.route) }
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = calculatorOutlineIcon(calc.key),
                            contentDescription = null,
                            tint = palette.primaryText,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = calcTitle,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = calcSubtitle,
                            fontSize = 13.sp,
                            color = palette.secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onToggleFavorite(calc.key) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("calculator_fav_toggle_${calc.key.lowercase(Locale.ROOT)}")
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (isFav) {
                                stringResource(R.string.unfavorite)
                            } else {
                                stringResource(R.string.favorite)
                            },
                            tint = if (isFav) palette.primaryText else palette.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
