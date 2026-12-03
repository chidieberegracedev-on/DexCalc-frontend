package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.LearnArticle
import com.example.data.LearnRepository
import com.example.telemetry.DexAnalytics
import com.example.telemetry.DexCrashlytics
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.util.LocaleHelper

@Composable
fun LearnScreen(
    initialArticleId: String? = null,
    onBackClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()

    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var selectedArticle by remember { mutableStateOf<LearnArticle?>(null) }
    var lastOpenedArticle by remember { mutableStateOf<LearnArticle?>(null) }
    var showAboutSheet by remember { mutableStateOf(false) }

    if (selectedArticle != null) {
        lastOpenedArticle = selectedArticle
    }

    LaunchedEffect(initialArticleId) {
        if (!initialArticleId.isNullOrEmpty()) {
            val match = LearnRepository.articles.find { it.id == initialArticleId }
            if (match != null) {
                selectedArticle = match
                lastOpenedArticle = match
            }
        }
    }

    // Handle system back across nested sheets, full-screen reader, and list screen
    val shouldInterceptBack = showAboutSheet || selectedArticle != null || onBackClick != null
    BackHandler(enabled = shouldInterceptBack) {
        when {
            showAboutSheet -> showAboutSheet = false
            selectedArticle != null -> selectedArticle = null
            else -> onBackClick?.invoke()
        }
    }

    val filteredArticles = remember(selectedCategoryFilter, searchQuery) {
        val byCategory = if (selectedCategoryFilter == "All") {
            LearnRepository.articles
        } else {
            LearnRepository.articles.filter {
                it.category.equals(selectedCategoryFilter, ignoreCase = true)
            }
        }
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            byCategory
        } else {
            byCategory.filter { article ->
                article.title.contains(trimmed, ignoreCase = true) ||
                    article.category.contains(trimmed, ignoreCase = true) ||
                    article.summary.contains(trimmed, ignoreCase = true) ||
                    article.fullContent.contains(trimmed, ignoreCase = true)
            }
        }
    }

    val showFeaturedSpotlight = selectedCategoryFilter == "All" &&
        searchQuery.isBlank() &&
        filteredArticles.size > 1
    val featuredArticle = if (showFeaturedSpotlight) filteredArticles.first() else null
    val listArticles = if (showFeaturedSpotlight) filteredArticles.drop(1) else filteredArticles

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val minReadLabel = stringResource(R.string.dyn_min_read)

    fun openArticle(article: LearnArticle) {
        selectedArticle = article
        lastOpenedArticle = article
        DexAnalytics.logLearnArticleOpen(article.id, article.category)
        DexCrashlytics.log("Opened Learn Article: ${article.id}")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("learn_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            // Main Knowledge Center List
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("learn_article_list"),
                contentPadding = PaddingValues(
                    top = contentTopOffset,
                    bottom = 48.dp + navBottomPadding
                )
            ) {
                // Editorial Heading
                item(key = "learn_heading") {
                    HtmlPageHeading(
                        title = stringResource(R.string.learn_title),
                        subtitle = stringResource(R.string.learn_subtitle),
                        palette = palette,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }

                // Pill Search Bar
                item(key = "learn_search") {
                    DexPillSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search guides and topics…",
                        isFocused = isSearchFocused,
                        onFocusChanged = { isSearchFocused = it },
                        palette = palette,
                        testTag = "learn_search_input",
                        clearTestTag = "learn_clear_search_button",
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Horizontal Bleeding Category Pills
                item(key = "learn_categories") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(LearnRepository.categories, key = { it }) { cat ->
                            val displayCat = when (cat.lowercase()) {
                                "all" -> stringResource(R.string.category_all)
                                "business" -> stringResource(R.string.category_business)
                                "personal" -> stringResource(R.string.category_personal)
                                "investing" -> stringResource(R.string.category_investing)
                                else -> LocaleHelper.translateDynamic(context, cat)
                            }
                            DexFilterPillChip(
                                label = displayCat,
                                selected = cat == selectedCategoryFilter,
                                palette = palette,
                                testTag = "learn_category_chip_${cat.lowercase().replace(" ", "_")}",
                                onClick = { selectedCategoryFilter = cat }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }

                if (filteredArticles.isEmpty()) {
                    item(key = "learn_empty") {
                        LearnEmptySearchState(
                            palette = palette,
                            onReset = {
                                searchQuery = ""
                                selectedCategoryFilter = "All"
                            },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    if (featuredArticle != null) {
                        item(key = "featured_${featuredArticle.id}") {
                            FeaturedLearnGuideCard(
                                article = featuredArticle,
                                categoryLabel = LocaleHelper.translateDynamic(
                                    context,
                                    featuredArticle.category
                                ),
                                readTimeText = "${featuredArticle.readTimeMinutes} $minReadLabel",
                                palette = palette,
                                onClick = { openArticle(featuredArticle) },
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }

                        item(key = "all_guides_label") {
                            HtmlSectionLabel(
                                text = "All guides",
                                palette = palette,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    }

                    items(listArticles, key = { it.id }) { article ->
                        LearnArticleCard(
                            article = article,
                            categoryLabel = LocaleHelper.translateDynamic(context, article.category),
                            readTimeText = "${article.readTimeMinutes} $minReadLabel",
                            palette = palette,
                            onClick = { openArticle(article) },
                            modifier = Modifier.padding(
                                start = 20.dp,
                                end = 20.dp,
                                bottom = 12.dp
                            )
                        )
                    }
                }
            }

            // Top Fading Bar for List Screen
            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = if (onBackClick != null) {
                    {
                        HtmlCircleIconButton(
                            icon = HtmlIconName.BACK,
                            palette = palette,
                            contentDescription = stringResource(R.string.back),
                            testTag = "learn_back_button",
                            onClick = onBackClick
                        )
                    }
                } else {
                    null
                },
                trailingAction = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.INFO,
                        palette = palette,
                        contentDescription = stringResource(R.string.learn_about_title),
                        testTag = "learn_about_button",
                        onClick = { showAboutSheet = true }
                    )
                }
            )

            // Nested Page 1: Full-Screen Sliding Article Reader (Dex Design Language: no half-height sheets for full screens)
            AnimatedVisibility(
                visible = selectedArticle != null,
                enter = slideInHorizontally(
                    initialOffsetX = { fullWidth -> (fullWidth * 0.6f).toInt() },
                    animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
                ) + fadeIn(animationSpec = tween(220)),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> (fullWidth * 0.6f).toInt() },
                    animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing)
                ) + fadeOut(animationSpec = tween(180)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(12f)
            ) {
                val activeArticle = selectedArticle ?: lastOpenedArticle
                if (activeArticle != null) {
                    LearnArticleReaderPage(
                        article = activeArticle,
                        categoryLabel = LocaleHelper.translateDynamic(context, activeArticle.category),
                        readTimeText = "${activeArticle.readTimeMinutes} $minReadLabel",
                        minReadLabel = minReadLabel,
                        palette = palette,
                        onBack = { selectedArticle = null },
                        onOpenRelatedArticle = { related -> openArticle(related) },
                        onShare = { shareLearnArticle(context, activeArticle) }
                    )
                }
            }

            // Nested UI 2: Floating Glass About Knowledge Center Sheet
            HtmlFloatingBottomSheet(
                visible = showAboutSheet,
                palette = palette,
                onDismiss = { showAboutSheet = false }
            ) {
                LearnAboutSheetContent(
                    palette = palette,
                    onDismiss = { showAboutSheet = false }
                )
            }
        }
    }
}

@Composable
private fun FeaturedLearnGuideCard(
    article: LearnArticle,
    categoryLabel: String,
    readTimeText: String,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "featuredGuideScale"
    )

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
            .testTag("learn_featured_article_${article.id}")
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HtmlActiveIndicator(
                text = "Featured guide",
                dotColor = palette.green,
                textColor = palette.green
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HtmlIcon(
                    name = HtmlIconName.CLOCK,
                    tint = palette.mu,
                    size = 13.dp
                )
                Text(
                    text = readTimeText,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }
        }

        Text(
            text = article.title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.44).sp,
                color = palette.tx
            )
        )

        Text(
            text = article.summary,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.s2)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HtmlPillBadge(
                text = categoryLabel,
                backgroundColor = palette.s2,
                textColor = palette.mu
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.tx)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Read guide",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.bg
                    )
                )
                HtmlIcon(
                    name = HtmlIconName.CHEV,
                    tint = palette.bg,
                    size = 14.dp
                )
            }
        }
    }
}

@Composable
private fun LearnArticleCard(
    article: LearnArticle,
    categoryLabel: String,
    readTimeText: String,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "articleCardScale"
    )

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
            .testTag("learn_article_card_${article.id}")
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HtmlPillBadge(
                text = categoryLabel,
                backgroundColor = palette.s2,
                textColor = palette.mu
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HtmlIcon(
                    name = HtmlIconName.CLOCK,
                    tint = palette.mu,
                    size = 13.dp
                )
                Text(
                    text = readTimeText,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }
        }

        Text(
            text = article.title,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.36).sp,
                color = palette.tx
            )
        )

        Text(
            text = article.summary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                lineHeight = 20.5.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.s2)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Read guide",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
            HtmlIcon(
                name = HtmlIconName.CHEV,
                tint = palette.chevron,
                size = 16.dp
            )
        }
    }
}

@Composable
private fun LearnArticleReaderPage(
    article: LearnArticle,
    categoryLabel: String,
    readTimeText: String,
    minReadLabel: String,
    palette: MoreSettingsPalette,
    onBack: () -> Unit,
    onOpenRelatedArticle: (LearnArticle) -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(article.id) {
        DexAnalytics.logLearnArticleOpen(article.id, article.title)
        scrollState.scrollTo(0)
    }

    val readProgress by remember {
        derivedStateOf {
            if (scrollState.maxValue <= 0) 0f
            else (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
        }
    }
    val animatedProgress by animateFloatAsState(
        targetValue = readProgress,
        animationSpec = tween(durationMillis = 120),
        label = "readerProgress"
    )

    val parsedBlocks = remember(article.id, article.fullContent) {
        parseArticleContentBlocks(article.fullContent)
    }

    val relatedArticles = remember(article.id, article.category) {
        val sameCategory = LearnRepository.articles.filter {
            it.id != article.id && it.category.equals(article.category, ignoreCase = true)
        }
        val others = LearnRepository.articles.filter {
            it.id != article.id && !it.category.equals(article.category, ignoreCase = true)
        }
        (sameCategory + others).take(2)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("learn_article_reader")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    top = contentTopOffset,
                    start = 20.dp,
                    end = 20.dp,
                    bottom = 48.dp + navBottomPadding
                )
        ) {
            // Category + Read Time metadata row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HtmlPillBadge(
                    text = categoryLabel,
                    backgroundColor = palette.s2,
                    textColor = palette.tx
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HtmlIcon(
                        name = HtmlIconName.CLOCK,
                        tint = palette.mu,
                        size = 14.dp
                    )
                    Text(
                        text = readTimeText,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Article Headline
            Text(
                text = article.title,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 28.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.84).sp,
                    color = palette.tx
                )
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Overview Lead Callout Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.s1)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Overview",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.mu
                    )
                )
                Text(
                    text = article.summary,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.tx
                    )
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Parsed Structured Article Body
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                parsedBlocks.forEach { block ->
                    when (block) {
                        is ArticleBlock.Section -> {
                            ArticleSectionBlock(block = block, palette = palette)
                        }
                        is ArticleBlock.Callout -> {
                            ArticleCalloutBlock(block = block, palette = palette)
                        }
                        is ArticleBlock.Paragraph -> {
                            Text(
                                text = block.text,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    lineHeight = 25.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.tx.copy(alpha = 0.92f)
                                )
                            )
                        }
                    }
                }
            }

            // Up Next / Continue Reading
            if (relatedArticles.isNotEmpty()) {
                HtmlSectionLabel(text = "Continue reading", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    relatedArticles.forEachIndexed { idx, related ->
                        val relCat = LocaleHelper.translateDynamic(context, related.category)
                        HtmlCardRow(
                            title = related.title,
                            subtitle = "$relCat · ${related.readTimeMinutes} $minReadLabel",
                            icon = HtmlIconName.BOOK,
                            showChevron = true,
                            showTopDivider = idx > 0,
                            palette = palette,
                            testTag = "learn_related_article_${related.id}",
                            onClick = { onOpenRelatedArticle(related) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            HtmlActionButton(
                text = "Done reading",
                variant = HtmlButtonVariant.PRIMARY,
                palette = palette,
                testTag = "learn_reader_done_button",
                onClick = onBack
            )
        }

        // Fading Top Bar with Reading Progress Indicator
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = stringResource(R.string.back),
                    testTag = "learn_reader_back_button",
                    onClick = onBack
                )
            },
            centerContent = {
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.s2)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress.coerceAtLeast(0.08f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.green)
                    )
                }
            },
            trailingAction = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.SHARE,
                    palette = palette,
                    contentDescription = "Share guide",
                    testTag = "learn_reader_share_button",
                    onClick = onShare
                )
            }
        )
    }
}

@Composable
private fun ArticleSectionBlock(
    block: ArticleBlock.Section,
    palette: MoreSettingsPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!block.heading.isNullOrBlank()) {
            Text(
                text = block.heading,
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.38).sp,
                    color = palette.tx
                )
            )
        }

        block.lines.forEach { line ->
            when (line) {
                is ArticleLine.Plain -> {
                    Text(
                        text = line.text,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.Normal,
                            color = palette.tx.copy(alpha = 0.92f)
                        )
                    )
                }

                is ArticleLine.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 9.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.green)
                        )
                        FormattedLeadText(
                            text = line.text,
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is ArticleLine.Numbered -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(palette.s2),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = line.number,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.tx
                                )
                            )
                        }
                        FormattedLeadText(
                            text = line.text,
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleCalloutBlock(
    block: ArticleBlock.Callout,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.s1)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HtmlActiveIndicator(
            text = block.label,
            dotColor = palette.green,
            textColor = palette.green
        )
        Text(
            text = block.body,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Normal,
                color = palette.tx
            )
        )
    }
}

@Composable
private fun FormattedLeadText(
    text: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    val colonIdx = text.indexOf(':')
    val styled = remember(text, palette.tx, palette.mu) {
        buildAnnotatedString {
            if (colonIdx in 1..42 && colonIdx < text.length - 1) {
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                ) {
                    append(text.substring(0, colonIdx + 1))
                }
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Normal,
                        color = palette.tx.copy(alpha = 0.88f)
                    )
                ) {
                    append(text.substring(colonIdx + 1))
                }
            } else {
                append(text)
            }
        }
    }

    Text(
        text = styled,
        modifier = modifier,
        style = TextStyle(
            fontFamily = MoreSettingsInterFont,
            fontSize = 15.sp,
            lineHeight = 23.5.sp,
            color = palette.tx.copy(alpha = 0.92f)
        )
    )
}

@Composable
private fun LearnAboutSheetContent(
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit
) {
    val topics = remember {
        listOf(
            "Taxes and progressive bracket rules",
            "Business finance and profit margins",
            "Investing and compound growth",
            "Salary and net take-home pay",
            "Cash flow and break-even analysis",
            "Loan amortization and mortgages"
        )
    }

    HtmlSheetHeader(
        title = stringResource(R.string.learn_about_title),
        subtitle = stringResource(R.string.learn_about_desc),
        palette = palette
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.s1)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Topics covered",
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.mu
            )
        )

        topics.forEach { topic ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(palette.green.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.CHECK,
                        tint = palette.green,
                        size = 12.dp,
                        strokeWidthFactor = 2.4f
                    )
                }
                Text(
                    text = topic,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.tx
                    )
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HtmlIcon(
            name = HtmlIconName.CLOCK,
            tint = palette.mu,
            size = 16.dp
        )
        Text(
            text = "Most guides take 2 to 4 minutes to read.",
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.mu
            )
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    HtmlActionButton(
        text = "Got it",
        variant = HtmlButtonVariant.PRIMARY,
        palette = palette,
        testTag = "learn_about_got_it_button",
        onClick = onDismiss
    )
}

@Composable
private fun LearnEmptySearchState(
    palette: MoreSettingsPalette,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 24.dp, vertical = 36.dp)
            .testTag("learn_empty_state"),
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
                name = HtmlIconName.BOOK,
                tint = palette.tx,
                size = 24.dp
            )
        }

        Text(
            text = "No guides match that search",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = palette.tx
            )
        )

        Text(
            text = "Try a different keyword or browse all topics.",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(4.dp))

        HtmlActionButton(
            text = "Show all guides",
            variant = HtmlButtonVariant.PRIMARY,
            palette = palette,
            testTag = "learn_reset_filters_button",
            onClick = onReset
        )
    }
}

private sealed interface ArticleBlock {
    data class Paragraph(val text: String) : ArticleBlock
    data class Callout(val label: String, val body: String) : ArticleBlock
    data class Section(val heading: String?, val lines: List<ArticleLine>) : ArticleBlock
}

private sealed interface ArticleLine {
    data class Plain(val text: String) : ArticleLine
    data class Bullet(val text: String) : ArticleLine
    data class Numbered(val number: String, val text: String) : ArticleLine
}

private fun parseArticleContentBlocks(raw: String): List<ArticleBlock> {
    val chunks = raw
        .replace("\r\n", "\n")
        .split(Regex("\n\\s*\n"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val numberedRegex = Regex("^(\\d+)\\.\\s+(.*)$")

    return chunks.map { chunk ->
        val rawLines = chunk.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rawLines.size == 1 && !rawLines[0].startsWith("•") && !numberedRegex.matches(rawLines[0])) {
            ArticleBlock.Paragraph(rawLines[0])
        } else {
            val firstLine = rawLines.first()
            val hasHeading = firstLine.endsWith(":") &&
                !firstLine.startsWith("•") &&
                !numberedRegex.matches(firstLine) &&
                rawLines.size > 1

            val heading = if (hasHeading) firstLine.removeSuffix(":").trim() else null
            val bodyLines = if (hasHeading) rawLines.drop(1) else rawLines

            val isCalloutHeading = heading != null && (
                heading.equals("Key Takeaway", ignoreCase = true) ||
                    heading.equals("Pro Tip", ignoreCase = true)
                )

            if (isCalloutHeading && bodyLines.none { it.startsWith("•") || numberedRegex.matches(it) }) {
                ArticleBlock.Callout(
                    label = heading!!,
                    body = bodyLines.joinToString("\n")
                )
            } else {
                val parsedLines = bodyLines.map { line ->
                    val numberedMatch = numberedRegex.matchEntire(line)
                    when {
                        line.startsWith("•") -> ArticleLine.Bullet(line.removePrefix("•").trim())
                        numberedMatch != null -> ArticleLine.Numbered(
                            number = numberedMatch.groupValues[1],
                            text = numberedMatch.groupValues[2].trim()
                        )
                        else -> ArticleLine.Plain(line)
                    }
                }
                ArticleBlock.Section(heading = heading, lines = parsedLines)
            }
        }
    }
}

private fun shareLearnArticle(context: Context, article: LearnArticle) {
    val shareText = buildString {
        appendLine(article.title)
        appendLine("${article.category} · ${article.readTimeMinutes} min read")
        appendLine()
        appendLine(article.summary)
        appendLine()
        appendLine(article.fullContent)
        appendLine()
        appendLine("From DexCalc Financial Knowledge Center")
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, article.title)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, "Share guide"))
}
