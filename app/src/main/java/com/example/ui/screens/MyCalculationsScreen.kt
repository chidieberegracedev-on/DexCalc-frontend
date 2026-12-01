package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.db.SavedCalculation
import com.example.ui.components.DexCard
import com.example.ui.components.DexEmptyState
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyCalculationsScreen(
    savedList: List<SavedCalculation>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNavigateToDetail: (Long) -> Unit,
    onNavigateToCalculate: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalDexColors.current
    var selectedFilter by remember { mutableStateOf("All") }

    val categories = listOf("All", "Tax", "Loans", "Investing", "Business", "Personal")

    val filteredList = remember(savedList, selectedFilter, searchQuery) {
        savedList.filter { item ->
            val matchesCategory = when (selectedFilter) {
                "All" -> true
                "Tax" -> item.calculatorId == "TAX"
                "Loans" -> item.calculatorId in listOf("LOAN", "MORTGAGE")
                "Investing" -> item.calculatorId in listOf("COMPOUND", "ROI")
                "Business" -> item.calculatorId in listOf("MARGIN", "BREAKEVEN", "LOAN")
                "Personal" -> item.calculatorId in listOf("SALARY", "CURRENCY", "DISCOUNT", "PERCENTAGE", "MORTGAGE")
                else -> true
            }
            val matchesQuery = if (searchQuery.isBlank()) true else {
                item.title.contains(searchQuery, ignoreCase = true) ||
                        item.calculatorTitle.contains(searchQuery, ignoreCase = true) ||
                        item.resultSummary.contains(searchQuery, ignoreCase = true)
            }
            matchesCategory && matchesQuery
        }
    }

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "My Calculations",
                        style = DexTypography.h1.copy(color = colors.primaryText)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.primaryText
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = DexSpacing.standardPadding),
            verticalArrangement = Arrangement.spacedBy(DexSpacing.cardGap)
        ) {
            // Search Input (Clean filled surface, no border)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(DexRadii.small))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = colors.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                    androidx.compose.foundation.text.BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        textStyle = DexTypography.body.copy(color = colors.primaryText),
                        singleLine = true,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search saved calculations…",
                                        style = DexTypography.body.copy(color = colors.mutedText)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            }

            // Category Filter Pills
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    val isSelected = cat == selectedFilter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(DexRadii.pill))
                            .background(if (isSelected) colors.primary else colors.surface)
                            .clickable { selectedFilter = cat }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = cat,
                            style = DexTypography.label.copy(
                                color = if (isSelected) colors.primaryText else colors.secondaryText,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        )
                    }
                }
            }

            // Saved Calculations List or Empty State
            if (filteredList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    DexEmptyState(
                        title = if (searchQuery.isBlank() && selectedFilter == "All") "No saved calculations yet" else "No matching calculations",
                        description = if (searchQuery.isBlank() && selectedFilter == "All") "Save calculations you want to keep and come back to later." else "Try adjusting your search or category filter.",
                        icon = Icons.Default.BookmarkBorder,
                        actionText = if (searchQuery.isBlank() && selectedFilter == "All") "Start calculating" else null,
                        onActionClick = onNavigateToCalculate
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(DexSpacing.cardGap),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp)
                ) {
                    items(filteredList, key = { it.id }) { item ->
                        SavedCalculationItemCard(
                            item = item,
                            onClick = { onNavigateToDetail(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedCalculationItemCard(
    item: SavedCalculation,
    onClick: () -> Unit
) {
    val colors = LocalDexColors.current
    val context = LocalContext.current

    DexCard(
        backgroundColor = colors.surface,
        cornerRadius = DexRadii.large,
        padding = DexSpacing.standardPadding,
        onClick = onClick
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top Row: Title + Calculator Type Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = DexTypography.title.copy(
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.raisedSurface)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = item.calculatorTitle,
                        style = DexTypography.meta.copy(
                            color = colors.secondaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    )
                }
            }

            // Inputs summary if present
            if (item.inputsSummary.isNotBlank()) {
                Text(
                    text = item.inputsSummary,
                    style = DexTypography.meta.copy(
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Bottom Row: Result value + Saved timestamp + Open chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.resultSummary.ifBlank { item.resultState },
                        style = DexTypography.h2.copy(
                            color = colors.primaryText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatSavedDate(context, item.updatedAt),
                        style = DexTypography.meta.copy(
                            color = colors.mutedText,
                            fontSize = 11.sp
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.raisedSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open calculation",
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun formatSavedDate(context: Context, timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val seconds = diff / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24

    return when {
        days == 0L -> "Saved today"
        days == 1L -> "Saved yesterday"
        days < 7L -> "Saved $days days ago"
        else -> {
            val sdf = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
            "Saved on ${sdf.format(java.util.Date(timestamp))}"
        }
    }
}
