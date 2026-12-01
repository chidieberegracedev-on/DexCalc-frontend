package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalculatorInfo
import com.example.data.CalculatorRegistry
import com.example.data.LearnRepository
import com.example.data.db.CalculationHistory
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchSheet(
    historyList: List<CalculationHistory>,
    onDismiss: () -> Unit,
    onNavigateTo: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val context = LocalContext.current

    val allCalculators = remember { CalculatorRegistry.allCalculators }

    val matchingCalculators = remember(query, allCalculators) {
        if (query.isBlank()) allCalculators
        else allCalculators.filter {
            val title = context.getString(it.titleRes)
            val subtitle = context.getString(it.subtitleRes)
            val cat = context.getString(it.categoryRes)
            title.contains(query, ignoreCase = true) ||
                    subtitle.contains(query, ignoreCase = true) ||
                    cat.contains(query, ignoreCase = true) ||
                    it.key.contains(query, ignoreCase = true)
        }
    }

    val matchingHistory = remember(query, historyList) {
        if (query.isBlank()) emptyList()
        else historyList.filter {
            it.calculatorTitle.contains(query, ignoreCase = true) ||
                    it.resultSummary.contains(query, ignoreCase = true) ||
                    it.calculatorType.contains(query, ignoreCase = true)
        }
    }

    val matchingLearn = remember(query) {
        if (query.isBlank()) emptyList()
        else LearnRepository.searchArticles(query)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AppBackground,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextMuted) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Search Input Header
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.search_home_placeholder), color = TextMuted) },
                leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = PrimaryAccent) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = TextPrimary)
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = CardSurface,
                    unfocusedContainerColor = CardSurface,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = PrimaryAccent
                ),
                shape = CircleShape
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                // Section 1: Matching Calculators
                if (matchingCalculators.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.search_calculators_count, matchingCalculators.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = PrimaryAccent,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        )
                    }

                    items(matchingCalculators, key = { it.key }) { calc ->
                        val calcTitle = stringResource(calc.titleRes)
                        val calcCategory = stringResource(calc.categoryRes)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardSurface)
                                .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onNavigateTo(calc.route)
                                }
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(calc.tileColor.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(imageVector = calc.icon, contentDescription = null, tint = calc.tileColor, modifier = Modifier.size(20.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = calcTitle,
                                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        )
                                        Text(
                                            text = calcCategory,
                                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontSize = 11.sp)
                                        )
                                    }
                                }
                                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Section 2: Matching History Entries
                if (matchingHistory.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.search_history_count, matchingHistory.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = SecondaryBlue,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        )
                    }

                    items(matchingHistory, key = { it.id }) { item ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardSurface)
                                .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    val route = when (item.calculatorType) {
                                        "CURRENCY" -> NavRoutes.CALC_CURRENCY
                                        "SALARY" -> NavRoutes.CALC_SALARY
                                        "COMPOUND" -> NavRoutes.CALC_COMPOUND
                                        "LOAN" -> NavRoutes.CALC_LOAN
                                        "MARGIN" -> NavRoutes.CALC_MARGIN
                                        "ROI" -> NavRoutes.CALC_ROI
                                        "BREAKEVEN" -> NavRoutes.CALC_BREAKEVEN
                                        "DISCOUNT" -> NavRoutes.CALC_DISCOUNT
                                        "PERCENTAGE" -> NavRoutes.CALC_PERCENTAGE
                                        else -> NavRoutes.CALC_TAX
                                    }
                                    onNavigateTo(route)
                                }
                                .padding(14.dp)
                        ) {
                            Column {
                                Text(
                                    text = item.calculatorTitle,
                                    style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary, fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = item.resultSummary,
                                    style = MaterialTheme.typography.bodySmall.copy(color = SecondaryBlue)
                                )
                            }
                        }
                    }
                }

                // Section 3: Matching Learn Articles
                if (matchingLearn.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.search_learn_count, matchingLearn.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = SuccessGreen,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        )
                    }

                    items(matchingLearn, key = { it.id }) { article ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardSurface)
                                .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onNavigateTo(NavRoutes.LEARN)
                                }
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = article.category.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(color = SuccessGreen, fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = article.title,
                                    style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary, fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = article.summary,
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontSize = 11.sp)
                                )
                            }
                        }
                    }
                }

                if (matchingCalculators.isEmpty() && matchingHistory.isEmpty() && matchingLearn.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.search_no_results, query),
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                            )
                        }
                    }
                }
            }
        }
    }
}
