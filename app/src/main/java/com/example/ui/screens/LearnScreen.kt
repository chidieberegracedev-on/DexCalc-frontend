package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.LearnArticle
import com.example.data.LearnRepository
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(
    initialArticleId: String? = null,
    onBackClick: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalDexColors.current
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var selectedArticle by remember { mutableStateOf<LearnArticle?>(null) }
    var showAboutSheet by remember { mutableStateOf(false) }

    if (onBackClick != null) {
        BackHandler {
            if (selectedArticle != null) {
                selectedArticle = null
            } else {
                onBackClick()
            }
        }
    }

    LaunchedEffect(initialArticleId) {
        if (!initialArticleId.isNullOrEmpty()) {
            selectedArticle = LearnRepository.articles.find { it.id == initialArticleId }
        }
    }

    val filteredArticles = remember(selectedCategoryFilter) {
        if (selectedCategoryFilter == "All") {
            LearnRepository.articles
        } else {
            LearnRepository.articles.filter { it.category.equals(selectedCategoryFilter, ignoreCase = true) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onBackClick != null) {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                tint = colors.primaryText
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.learn_title),
                        style = DexTypography.h1.copy(
                            color = colors.primaryText,
                            fontSize = 22.sp
                        )
                    )
                },
                actions = {
                    IconButton(onClick = { showAboutSheet = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.learn_about_title),
                            tint = colors.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        },
        containerColor = colors.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.learn_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
            )

            // Category Filter Scrollable Chips Row (Border Removed)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(LearnRepository.categories) { cat ->
                    val isSelected = cat == selectedCategoryFilter
                    val displayCat = when (cat.lowercase()) {
                        "all" -> stringResource(R.string.category_all)
                        "business" -> stringResource(R.string.category_business)
                        "personal" -> stringResource(R.string.category_personal)
                        "investing" -> stringResource(R.string.category_investing)
                        else -> com.example.util.LocaleHelper.translateDynamic(androidx.compose.ui.platform.LocalContext.current, cat)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isSelected) PrimaryAccent else CardSurface)
                            .clickable { selectedCategoryFilter = cat }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = displayCat,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = if (isSelected) TextPrimary else TextSecondary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp)
            ) {
                items(filteredArticles) { article ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CardSurface)
                            .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
                            .clickable {
                                selectedArticle = article
                                com.example.telemetry.DexAnalytics.logLearnArticleOpen(article.id, article.category)
                                com.example.telemetry.DexCrashlytics.log("Opened Learn Article: ${article.id}")
                            }
                            .padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = com.example.util.LocaleHelper.translateDynamic(context, article.category).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = TextMuted,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.8.sp
                                    )
                                )
                                Text(
                                    text = "${article.readTimeMinutes} " + stringResource(R.string.dyn_min_read),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = TextMuted,
                                        fontSize = 11.sp
                                    )
                                )
                            }

                            Text(
                                text = article.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )

                            Text(
                                text = article.summary,
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                            )
                        }
                    }
                }
            }
        }
    }

    // About Knowledge Center Modal Sheet
    if (showAboutSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAboutSheet = false },
            containerColor = CardSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.learn_about_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    IconButton(onClick = { showAboutSheet = false }) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = TextPrimary)
                    }
                }

                Text(
                    text = stringResource(R.string.learn_about_desc),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextSecondary,
                        lineHeight = 20.sp
                    )
                )

                Text(
                    text = "Topics Covered:",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )

                val topics = listOf(
                    "Taxes & global bracket engines",
                    "Business finance & profit margins",
                    "Investing & compound growth strategies",
                    "Salary & net income optimization",
                    "Cash flow & break-even analysis",
                    "Profit and pricing calculation rules"
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topics.forEach { topic ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(PrimaryAccent)
                            )
                            Text(
                                text = topic,
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                            )
                        }
                    }
                }

                HorizontalDivider(color = BorderColor)

                Text(
                    text = "⏱ Most articles take 2–4 minutes to read.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextMuted,
                        fontWeight = FontWeight.Medium
                    )
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Article Reader Modal Sheet
    selectedArticle?.let { article ->
        LaunchedEffect(article.id) {
            com.example.telemetry.DexAnalytics.logLearnArticleOpen(article.id, article.title)
        }

        ModalBottomSheet(
            onDismissRequest = { selectedArticle = null },
            containerColor = CardSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = com.example.util.LocaleHelper.translateDynamic(context, article.category).uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = PrimaryAccent,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    IconButton(onClick = { selectedArticle = null }) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = TextPrimary)
                    }
                }

                Text(
                    text = article.title,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                )

                HorizontalDivider(color = BorderColor)

                Text(
                    text = article.fullContent,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextPrimary,
                        lineHeight = 22.sp
                    )
                )

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}
