package com.example.ui.screens

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.preferences.UserSettings
import com.example.ui.components.DexFadingTopBar
import com.example.widget.ChecklistWidgetData
import com.example.widget.ChecklistWidgetItem
import com.example.widget.DexCalcWidgetUpdater
import com.example.widget.GoalWidgetItem
import com.example.widget.TodayWidgetDisplayItem
import com.example.widget.UpcomingWidgetDisplayItem
import com.example.widget.WidgetPinConfirmationReceiver
import kotlinx.coroutines.launch

@Composable
fun WidgetManagerScreen(
    onBackClick: () -> Unit,
    onNavigateToRoute: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val palette = rememberMoreSettingsPalette()
    val widgetPalette = rememberWidgetComposePalette()

    val userSettings = remember { UserSettings(context) }
    val hideAmounts by userSettings.widgetHideAmountsFlow.collectAsState(initial = false)
    val persistedSizes by userSettings.widgetSizesFlow.collectAsState(
        initial = mapOf("upcoming" to "m", "today" to "m", "goals" to "m", "checklist" to "m")
    )

    val selectedSizes = remember {
        mutableStateMapOf(
            "upcoming" to DexWidgetSize.MEDIUM,
            "today" to DexWidgetSize.MEDIUM,
            "goals" to DexWidgetSize.MEDIUM,
            "checklist" to DexWidgetSize.MEDIUM
        )
    }

    LaunchedEffect(persistedSizes) {
        persistedSizes.forEach { (id, sizeKey) ->
            selectedSizes[id] = DexWidgetSize.fromKey(sizeKey)
        }
    }

    // Track real placed widget counts from AppWidgetManager + pin confirmation receiver
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val pinCounter by WidgetPinConfirmationReceiver.pinEventsCounter.collectAsState()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val placedCounts = remember(refreshTrigger, pinCounter) {
        DexCalcWidgetUpdater.getPlacedWidgetCounts(context)
    }

    // Load real application data for widgets
    var upcomingItems by remember { mutableStateOf<List<UpcomingWidgetDisplayItem>>(emptyList()) }
    var todayItems by remember { mutableStateOf<List<TodayWidgetDisplayItem>>(emptyList()) }
    var goalsItems by remember { mutableStateOf<List<GoalWidgetItem>>(emptyList()) }
    var checklistData by remember { mutableStateOf<ChecklistWidgetData?>(null) }

    // Interactive sample checklist state when user toggles sample items inside Preview on Home Screen
    var sampleChecklistData by remember { mutableStateOf(WidgetSampleFallbackData.sampleChecklist) }

    suspend fun reloadWidgetData() {
        upcomingItems = DexCalcWidgetUpdater.loadUpcomingDisplayItems(context)
        todayItems = DexCalcWidgetUpdater.loadTodayDisplayItems(context)
        goalsItems = DexCalcWidgetUpdater.loadGoalsWidgetItems(context)
        checklistData = DexCalcWidgetUpdater.loadChecklistWidgetData(context)
    }

    LaunchedEffect(refreshTrigger, pinCounter) {
        reloadWidgetData()
    }

    val onToggleChecklistItem: (ChecklistWidgetItem) -> Unit = { item ->
        if (item.id > 0L && item.planId > 0L) {
            coroutineScope.launch {
                DexCalcWidgetUpdater.toggleChecklistItemFromWidget(
                    context = context,
                    checklistItemId = item.id,
                    planId = item.planId,
                    completed = !item.completed
                )
                reloadWidgetData()
            }
        } else {
            // Sample fallback item in Preview on Home Screen gallery
            val updatedItems = sampleChecklistData.items.map {
                if (it.id == item.id) it.copy(completed = !it.completed) else it
            }
            val doneCount = updatedItems.count { it.completed }
            val totalCount = updatedItems.size
            val pct = if (totalCount > 0) ((doneCount.toFloat() / totalCount.toFloat()) * 100f).toInt() else 0
            sampleChecklistData = sampleChecklistData.copy(
                completedCount = doneCount,
                totalCount = totalCount,
                progressPercent = pct,
                items = updatedItems
            )
        }
    }

    var showHomePreview by remember { mutableStateOf(false) }
    var addSheetWidgetType by remember { mutableStateOf<DexWidgetType?>(null) }

    BackHandler(enabled = showHomePreview || addSheetWidgetType != null) {
        when {
            addSheetWidgetType != null -> addSheetWidgetType = null
            showHomePreview -> showHomePreview = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("widget_manager_screen")
    ) {
        AnimatedContent(
            targetState = showHomePreview,
            transitionSpec = {
                if (targetState) {
                    (slideInHorizontally(tween(340, easing = HtmlSpringEasing)) { it } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(340, easing = HtmlSpringEasing)) { -it / 4 } + fadeOut(tween(200)))
                } else {
                    (slideInHorizontally(tween(340, easing = HtmlSpringEasing)) { -it / 4 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(340, easing = HtmlSpringEasing)) { it } + fadeOut(tween(200)))
                }
            },
            label = "widget_manager_view_switch"
        ) { isHomePreview ->
            if (isHomePreview) {
                WidgetHomePreviewView(
                    palette = palette,
                    widgetPalette = widgetPalette,
                    hideAmounts = hideAmounts,
                    realUpcoming = upcomingItems,
                    realToday = todayItems,
                    realGoals = goalsItems,
                    realChecklist = checklistData,
                    sampleChecklist = sampleChecklistData,
                    onToggleChecklistItem = onToggleChecklistItem,
                    onNavigateToRoute = onNavigateToRoute,
                    onBack = { showHomePreview = false }
                )
            } else {
                WidgetManagerMainListView(
                    palette = palette,
                    widgetPalette = widgetPalette,
                    hideAmounts = hideAmounts,
                    selectedSizes = selectedSizes,
                    placedCounts = placedCounts,
                    upcomingItems = upcomingItems,
                    todayItems = todayItems,
                    goalsItems = goalsItems,
                    checklistData = checklistData,
                    onSelectSize = { widgetType, size ->
                        selectedSizes[widgetType.id] = size
                        coroutineScope.launch {
                            userSettings.setWidgetSize(widgetType.id, size.key)
                        }
                    },
                    onToggleHideAmounts = { enabled ->
                        coroutineScope.launch {
                            userSettings.setWidgetHideAmounts(enabled)
                            DexCalcWidgetUpdater.updateAll(context)
                        }
                    },
                    onToggleChecklistItem = onToggleChecklistItem,
                    onOpenHomePreview = { showHomePreview = true },
                    onOpenAddSheet = { widgetType -> addSheetWidgetType = widgetType },
                    onNavigateToRoute = onNavigateToRoute,
                    onBackClick = onBackClick
                )
            }
        }

        // Floating Add Widget Bottom Sheet (.ov + .sheet)
        val activeAddWidget = addSheetWidgetType
        AnimatedVisibility(
            visible = activeAddWidget != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(20f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { addSheetWidgetType = null }
                    )
            )
        }

        AnimatedVisibility(
            visible = activeAddWidget != null,
            enter = slideInVertically(tween(340, easing = HtmlSpringEasing)) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(260, easing = HtmlSpringEasing)) { it } + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(21f)
        ) {
            if (activeAddWidget != null) {
                val chosenSize = selectedSizes[activeAddWidget.id] ?: DexWidgetSize.MEDIUM
                AddWidgetConfirmBottomSheet(
                    widgetType = activeAddWidget,
                    widgetSize = chosenSize,
                    palette = palette,
                    widgetPalette = widgetPalette,
                    hideAmounts = hideAmounts,
                    upcomingItems = upcomingItems,
                    todayItems = todayItems,
                    goalsItems = goalsItems,
                    checklistData = checklistData,
                    onToggleChecklistItem = onToggleChecklistItem,
                    onNavigateToRoute = onNavigateToRoute,
                    onCancel = { addSheetWidgetType = null },
                    onConfirmPin = {
                        addSheetWidgetType = null
                        requestSystemPinWidget(
                            context = context,
                            widgetType = activeAddWidget,
                            onPinStatusEvaluated = { refreshTrigger++ }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun WidgetManagerMainListView(
    palette: MoreSettingsPalette,
    widgetPalette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    selectedSizes: Map<String, DexWidgetSize>,
    placedCounts: Map<String, Int>,
    upcomingItems: List<UpcomingWidgetDisplayItem>,
    todayItems: List<TodayWidgetDisplayItem>,
    goalsItems: List<GoalWidgetItem>,
    checklistData: ChecklistWidgetData?,
    onSelectSize: (DexWidgetType, DexWidgetSize) -> Unit,
    onToggleHideAmounts: (Boolean) -> Unit,
    onToggleChecklistItem: (ChecklistWidgetItem) -> Unit,
    onOpenHomePreview: () -> Unit,
    onOpenAddSheet: (DexWidgetType) -> Unit,
    onNavigateToRoute: (String) -> Unit,
    onBackClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(top = statusBarTop + 66.dp, bottom = 100.dp)
        ) {
            // Heading (.h1)
            Text(
                text = "Widgets",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.9).sp,
                    color = palette.tx
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Subtitle (.sub)
            Text(
                text = "Put your plans, schedule and goals on your home screen.",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    color = palette.mu
                )
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Widget Cards
            DexWidgetType.entries.forEach { widgetType ->
                val currentSize = selectedSizes[widgetType.id] ?: DexWidgetSize.MEDIUM
                val count = placedCounts[widgetType.id] ?: 0

                WidgetCatalogCard(
                    widgetType = widgetType,
                    selectedSize = currentSize,
                    placedCount = count,
                    palette = palette,
                    widgetPalette = widgetPalette,
                    hideAmounts = hideAmounts,
                    upcomingItems = upcomingItems,
                    todayItems = todayItems,
                    goalsItems = goalsItems,
                    checklistData = checklistData,
                    onSelectSize = { size -> onSelectSize(widgetType, size) },
                    onAddClick = { onOpenAddSheet(widgetType) },
                    onToggleChecklistItem = onToggleChecklistItem,
                    onNavigateToRoute = onNavigateToRoute
                )

                Spacer(modifier = Modifier.height(14.dp))
            }

            // Privacy Section (.sec + .card + .row)
            Text(
                text = "Privacy",
                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.s1)
                    .clickable { onToggleHideAmounts(!hideAmounts) }
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag("widget_hide_amounts_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hide amounts",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.2).sp,
                            color = palette.tx
                        )
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Show •••• instead of money on your home screen",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = palette.mu
                        )
                    )
                }

                HtmlSwitch(
                    checked = hideAmounts,
                    palette = palette,
                    modifier = Modifier.testTag("widget_hide_amounts_switch")
                )
            }

            // Footer note (.foot)
            Text(
                text = "Widgets update when you change a plan, reminder or due date.",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = palette.footerText
                )
            )
        }

        // Fading top bar with Back button + "Preview on home screen" pill button
        DexFadingTopBar(
            backgroundColor = palette.bg,
            horizontalPadding = 16.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(10f),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    onClick = onBackClick,
                    testTag = "widget_manager_back_button"
                )
            },
            trailingAction = {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.s1)
                        .clickable(onClick = onOpenHomePreview)
                        .padding(horizontal = 16.dp)
                        .testTag("widget_preview_on_home_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WidgetSvgIcon(
                        type = "home",
                        tint = palette.tx,
                        size = 16.dp,
                        strokeWidthDp = 2.dp
                    )
                    Text(
                        text = "Preview on home screen",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.15).sp,
                            color = palette.tx
                        )
                    )
                }
            }
        )
    }
}

@Composable
private fun WidgetCatalogCard(
    widgetType: DexWidgetType,
    selectedSize: DexWidgetSize,
    placedCount: Int,
    palette: MoreSettingsPalette,
    widgetPalette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    upcomingItems: List<UpcomingWidgetDisplayItem>,
    todayItems: List<TodayWidgetDisplayItem>,
    goalsItems: List<GoalWidgetItem>,
    checklistData: ChecklistWidgetData?,
    onSelectSize: (DexWidgetSize) -> Unit,
    onAddClick: () -> Unit,
    onToggleChecklistItem: (ChecklistWidgetItem) -> Unit,
    onNavigateToRoute: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("widget_card_${widgetType.id}")
    ) {
        // Header (.whead)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.s2),
                contentAlignment = Alignment.Center
            ) {
                WidgetSvgIcon(
                    type = widgetType.svgIconKey(),
                    tint = palette.tx,
                    size = 20.dp,
                    strokeWidthDp = 1.9.dp
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = widgetType.title,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp,
                            color = palette.tx
                        )
                    )
                    if (widgetType.isNew) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.s2)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "New",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.mu
                                )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = widgetType.description,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.mu
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Live preview stage (.stage)
        WidgetPreviewStage {
            DexWidgetPreviewCard(
                widgetType = widgetType,
                widgetSize = selectedSize,
                palette = widgetPalette,
                hideAmounts = hideAmounts,
                upcomingItems = upcomingItems,
                todayItems = todayItems,
                goalsItems = goalsItems,
                checklistData = checklistData,
                onToggleChecklistItem = onToggleChecklistItem,
                onNavigateToRoute = onNavigateToRoute
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Size selector chips (.szs)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DexWidgetSize.entries.forEach { sizeOption ->
                val isSelected = selectedSize == sizeOption
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(if (isSelected) palette.tx else palette.s2)
                        .clickable { onSelectSize(sizeOption) }
                        .testTag("widget_size_${widgetType.id}_${sizeOption.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sizeOption.label,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.1).sp,
                            color = if (isSelected) palette.bg else palette.mu
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Footer (.wfoot): placed status + "Add to Home" button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isActive = placedCount > 0
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.testTag("widget_status_${widgetType.id}")
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isActive) palette.green else Color(0xFF5A5A5F))
                )
                Text(
                    text = if (isActive) "$placedCount on home screen" else "Not on home screen",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isActive) palette.tx else palette.mu
                    )
                )
            }

            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.tx)
                    .clickable(onClick = onAddClick)
                    .padding(horizontal = 20.dp)
                    .testTag("widget_add_btn_${widgetType.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WidgetSvgIcon(
                    type = "plus",
                    tint = palette.bg,
                    size = 16.dp,
                    strokeWidthDp = 2.4.dp
                )
                Text(
                    text = "Add to Home",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = palette.bg
                    )
                )
            }
        }
    }
}

/**
 * Preview on Home Screen experience.
 * Notice:
 * - Has Back button + Filled/Empty segmented toggle in the top bar.
 * - Does NOT have a standalone Dark/Light theme toggle (automatically syncs with DexCalc's global theme).
 * - Does NOT render a simulated phone bezel, status bar, fake app icons (Camera, Notes, Phone, Maps), or dock.
 * - Shows a 3-page HorizontalPager of the 4 DexCalc widgets in realistic home-screen arrangements.
 */
@Composable
private fun WidgetHomePreviewView(
    palette: MoreSettingsPalette,
    widgetPalette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    realUpcoming: List<UpcomingWidgetDisplayItem>,
    realToday: List<TodayWidgetDisplayItem>,
    realGoals: List<GoalWidgetItem>,
    realChecklist: ChecklistWidgetData?,
    sampleChecklist: ChecklistWidgetData,
    onToggleChecklistItem: (ChecklistWidgetItem) -> Unit,
    onNavigateToRoute: (String) -> Unit,
    onBack: () -> Unit
) {
    var isEmptyMode by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val coroutineScope = rememberCoroutineScope()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scrollState = rememberScrollState()

    val previewUpcoming = if (isEmptyMode) {
        emptyList()
    } else {
        realUpcoming.ifEmpty { WidgetSampleFallbackData.sampleUpcoming }
    }
    val previewToday = if (isEmptyMode) {
        emptyList()
    } else {
        realToday.ifEmpty { WidgetSampleFallbackData.sampleToday }
    }
    val previewGoals = if (isEmptyMode) {
        emptyList()
    } else {
        realGoals.ifEmpty { WidgetSampleFallbackData.sampleGoals }
    }
    val previewChecklist = if (isEmptyMode) {
        null
    } else {
        realChecklist ?: sampleChecklist
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("widget_home_preview_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(top = statusBarTop + 68.dp, bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("widget_home_preview_pager"),
                pageSpacing = 14.dp,
                verticalAlignment = Alignment.Top
            ) { page ->
                WidgetPreviewStage(
                    modifier = Modifier.testTag("widget_home_preview_page_$page")
                ) {
                    when (page) {
                        0 -> {
                            // Page 1: Today (Medium) + Upcoming (Medium)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DexWidgetPreviewCard(
                                    widgetType = DexWidgetType.TODAY,
                                    widgetSize = DexWidgetSize.MEDIUM,
                                    palette = widgetPalette,
                                    hideAmounts = hideAmounts,
                                    upcomingItems = previewUpcoming,
                                    todayItems = previewToday,
                                    goalsItems = previewGoals,
                                    checklistData = previewChecklist,
                                    onToggleChecklistItem = onToggleChecklistItem,
                                    onNavigateToRoute = onNavigateToRoute
                                )
                                DexWidgetPreviewCard(
                                    widgetType = DexWidgetType.UPCOMING,
                                    widgetSize = DexWidgetSize.MEDIUM,
                                    palette = widgetPalette,
                                    hideAmounts = hideAmounts,
                                    upcomingItems = previewUpcoming,
                                    todayItems = previewToday,
                                    goalsItems = previewGoals,
                                    checklistData = previewChecklist,
                                    onToggleChecklistItem = onToggleChecklistItem,
                                    onNavigateToRoute = onNavigateToRoute
                                )
                            }
                        }
                        1 -> {
                            // Page 2: Plans and goals (Large) + Plan checklist (Medium)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DexWidgetPreviewCard(
                                    widgetType = DexWidgetType.GOALS,
                                    widgetSize = DexWidgetSize.LARGE,
                                    palette = widgetPalette,
                                    hideAmounts = hideAmounts,
                                    upcomingItems = previewUpcoming,
                                    todayItems = previewToday,
                                    goalsItems = previewGoals,
                                    checklistData = previewChecklist,
                                    onToggleChecklistItem = onToggleChecklistItem,
                                    onNavigateToRoute = onNavigateToRoute
                                )
                                DexWidgetPreviewCard(
                                    widgetType = DexWidgetType.CHECKLIST,
                                    widgetSize = DexWidgetSize.MEDIUM,
                                    palette = widgetPalette,
                                    hideAmounts = hideAmounts,
                                    upcomingItems = previewUpcoming,
                                    todayItems = previewToday,
                                    goalsItems = previewGoals,
                                    checklistData = previewChecklist,
                                    onToggleChecklistItem = onToggleChecklistItem,
                                    onNavigateToRoute = onNavigateToRoute
                                )
                            }
                        }
                        else -> {
                            // Page 3: 2x2 grid of Small widgets (Today, Upcoming, Plans and goals, Plan checklist)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    DexWidgetPreviewCard(
                                        widgetType = DexWidgetType.TODAY,
                                        widgetSize = DexWidgetSize.SMALL,
                                        palette = widgetPalette,
                                        hideAmounts = hideAmounts,
                                        upcomingItems = previewUpcoming,
                                        todayItems = previewToday,
                                        goalsItems = previewGoals,
                                        checklistData = previewChecklist,
                                        onToggleChecklistItem = onToggleChecklistItem,
                                        onNavigateToRoute = onNavigateToRoute,
                                        fillGridWidth = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DexWidgetPreviewCard(
                                        widgetType = DexWidgetType.UPCOMING,
                                        widgetSize = DexWidgetSize.SMALL,
                                        palette = widgetPalette,
                                        hideAmounts = hideAmounts,
                                        upcomingItems = previewUpcoming,
                                        todayItems = previewToday,
                                        goalsItems = previewGoals,
                                        checklistData = previewChecklist,
                                        onToggleChecklistItem = onToggleChecklistItem,
                                        onNavigateToRoute = onNavigateToRoute,
                                        fillGridWidth = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    DexWidgetPreviewCard(
                                        widgetType = DexWidgetType.GOALS,
                                        widgetSize = DexWidgetSize.SMALL,
                                        palette = widgetPalette,
                                        hideAmounts = hideAmounts,
                                        upcomingItems = previewUpcoming,
                                        todayItems = previewToday,
                                        goalsItems = previewGoals,
                                        checklistData = previewChecklist,
                                        onToggleChecklistItem = onToggleChecklistItem,
                                        onNavigateToRoute = onNavigateToRoute,
                                        fillGridWidth = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DexWidgetPreviewCard(
                                        widgetType = DexWidgetType.CHECKLIST,
                                        widgetSize = DexWidgetSize.SMALL,
                                        palette = widgetPalette,
                                        hideAmounts = hideAmounts,
                                        upcomingItems = previewUpcoming,
                                        todayItems = previewToday,
                                        goalsItems = previewGoals,
                                        checklistData = previewChecklist,
                                        onToggleChecklistItem = onToggleChecklistItem,
                                        onNavigateToRoute = onNavigateToRoute,
                                        fillGridWidth = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Page indicator dots (.pdots)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { index ->
                    val isCurrent = pagerState.currentPage == index
                    val dotWidth by animateDpAsState(
                        targetValue = if (isCurrent) 16.dp else 6.dp,
                        animationSpec = tween(220),
                        label = "pdot_width"
                    )
                    Box(
                        modifier = Modifier
                            .width(dotWidth)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (isCurrent) palette.tx else palette.mu.copy(alpha = 0.45f)
                            )
                            .clickable {
                                coroutineScope.launch { pagerState.animateScrollToPage(index) }
                            }
                            .testTag("widget_preview_dot_$index")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Swipe to preview widget layouts",
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    color = palette.footerText
                )
            )
        }

        // Top Bar: Back button + Filled/Empty segmented pill (No standalone Dark/Light switch)
        DexFadingTopBar(
            backgroundColor = palette.bg,
            horizontalPadding = 16.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(10f),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back to Widgets",
                    onClick = onBack,
                    testTag = "widget_home_preview_back_button"
                )
            },
            trailingAction = {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.s1)
                        .padding(4.dp)
                        .testTag("widget_home_preview_mode_toggle"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val modes = listOf(false to "Filled", true to "Empty")
                    modes.forEach { (emptyFlag, label) ->
                        val active = isEmptyMode == emptyFlag
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) palette.s2 else Color.Transparent)
                                .clickable { isEmptyMode = emptyFlag }
                                .padding(horizontal = 14.dp)
                                .testTag("widget_preview_mode_${label.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) palette.tx else palette.mu
                                )
                            )
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun AddWidgetConfirmBottomSheet(
    widgetType: DexWidgetType,
    widgetSize: DexWidgetSize,
    palette: MoreSettingsPalette,
    widgetPalette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    upcomingItems: List<UpcomingWidgetDisplayItem>,
    todayItems: List<TodayWidgetDisplayItem>,
    goalsItems: List<GoalWidgetItem>,
    checklistData: ChecklistWidgetData?,
    onToggleChecklistItem: (ChecklistWidgetItem) -> Unit,
    onNavigateToRoute: (String) -> Unit,
    onCancel: () -> Unit,
    onConfirmPin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(12.dp)
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(32.dp),
                ambientColor = Color.Black.copy(alpha = 0.6f),
                spotColor = Color.Black.copy(alpha = 0.6f)
            )
            .clip(RoundedCornerShape(32.dp))
            .background(palette.sheetSurface)
            .border(1.dp, palette.sheetBorder, RoundedCornerShape(32.dp))
            .padding(18.dp)
            .testTag("widget_add_confirm_sheet")
    ) {
        // Grab handle (.grab)
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .align(Alignment.CenterHorizontally)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "Add widget",
            modifier = Modifier.padding(horizontal = 6.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = palette.tx
            )
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "${widgetType.title} · ${widgetSize.label}. Android will ask where to place it on your home screen.",
            modifier = Modifier.padding(horizontal = 6.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(14.dp))

        WidgetPreviewStage {
            DexWidgetPreviewCard(
                widgetType = widgetType,
                widgetSize = widgetSize,
                palette = widgetPalette,
                hideAmounts = hideAmounts,
                upcomingItems = upcomingItems,
                todayItems = todayItems,
                goalsItems = goalsItems,
                checklistData = checklistData,
                onToggleChecklistItem = onToggleChecklistItem,
                onNavigateToRoute = onNavigateToRoute
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(palette.s2)
                    .clickable(onClick = onCancel)
                    .testTag("widget_sheet_cancel_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(palette.tx)
                    .clickable(onClick = onConfirmPin)
                    .testTag("widget_sheet_confirm_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Add widget",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.bg
                    )
                )
            }
        }
    }
}

/**
 * Invokes Android's real AppWidgetManager.requestPinAppWidget flow.
 * Does NOT show a fake "Widget added to your home screen" toast or increment any fake count unless
 * Android confirms pinning via the PendingIntent callback or AppWidgetManager IDs.
 */
fun requestSystemPinWidget(
    context: Context,
    widgetType: DexWidgetType,
    onPinStatusEvaluated: () -> Unit = {}
) {
    try {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, widgetType.receiverClass)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported) {
            val callbackIntent = Intent(context, WidgetPinConfirmationReceiver::class.java).apply {
                putExtra(WidgetPinConfirmationReceiver.EXTRA_WIDGET_ID, widgetType.id)
                putExtra(WidgetPinConfirmationReceiver.EXTRA_WIDGET_TITLE, widgetType.title)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val successCallback = PendingIntent.getBroadcast(
                context,
                widgetType.ordinal + 4100,
                callbackIntent,
                flags
            )
            val requested = appWidgetManager.requestPinAppWidget(provider, null, successCallback)
            if (!requested) {
                Toast.makeText(
                    context,
                    "Long-press your Home screen → Widgets → DexCalc to place ${widgetType.title}",
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            Toast.makeText(
                context,
                "Long-press your Home screen → Widgets → DexCalc to place ${widgetType.title}",
                Toast.LENGTH_LONG
            ).show()
        }
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "Long-press your Home screen → Widgets → DexCalc to place ${widgetType.title}",
            Toast.LENGTH_LONG
        ).show()
    } finally {
        onPinStatusEvaluated()
    }
}
