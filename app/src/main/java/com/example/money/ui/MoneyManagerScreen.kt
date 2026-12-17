package com.example.money.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.domain.MoneyAccountSummary
import com.example.money.domain.MoneyCategorySpend
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyGoalSummary
import com.example.money.domain.MoneyHistoryFilter
import com.example.money.domain.MoneyHistoryGroup
import com.example.money.domain.MoneyManageSection
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyOnboardingCatalog
import com.example.money.domain.MoneyOverviewSummary
import com.example.money.domain.MoneyReportPeriod
import com.example.money.domain.MoneyReportSummary
import com.example.money.domain.MoneySubscriptionSummary
import com.example.money.domain.MoneyTab
import com.example.money.data.repository.MoneyRepository
import com.example.money.sync.MoneySyncStatus
import com.example.money.viewmodel.MoneySheetState
import com.example.money.viewmodel.MoneyUiState
import com.example.money.viewmodel.MoneyViewModel
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.OnboardingInterFamily
import java.math.BigDecimal

@Composable
fun MoneyManagerScreen(
    viewModel: MoneyViewModel,
    revealOriginInRoot: Offset,
    defaultAppCurrency: String,
    showSplashInitially: Boolean,
    onBackToDexCalc: () -> Unit
) {
    val isDark = LocalDexColors.current.isDark
    val palette = remember(isDark) { MoneyPalette.fromDexTheme(isDark) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showSplash by remember(showSplashInitially) { mutableStateOf(showSplashInitially) }

    LaunchedEffect(defaultAppCurrency) {
        viewModel.syncDefaultCurrencyFromApp(defaultAppCurrency)
    }
    LaunchedEffect(Unit) {
        viewModel.onEnterMoneyManager()
    }

    val tourBounds = remember { mutableStateMapOf<Int, Rect>() }

    BackHandler(enabled = state.activeSheet !is MoneySheetState.None || state.showCurrencyPicker || state.tourStepIndex != null || state.showOnboarding || showSplash || state.activeTab != MoneyTab.OVERVIEW) {
        when {
            showSplash -> showSplash = false
            state.showCurrencyPicker -> viewModel.closeCurrencyPicker()
            state.activeSheet !is MoneySheetState.None -> viewModel.dismissSheet()
            state.tourStepIndex != null -> viewModel.skipTour()
            state.showOnboarding -> {
                if (state.onboardingStep > 0) viewModel.previousOnboardingStep()
                else viewModel.skipOnboarding()
            }
            state.activeTab != MoneyTab.OVERVIEW -> viewModel.selectTab(MoneyTab.OVERVIEW)
            else -> onBackToDexCalc()
        }
    }

    val overview = state.overview
    val hasRecords = (state.workspace?.transactions?.isNotEmpty() == true) ||
        (state.workspace?.accounts?.any { it.openingBalanceCents != 0L } == true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("money_manager_root")
    ) {
        // Main workspace UI (always rendered beneath splash/onboarding/tour for smooth transitions & spotlight bounds)
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar with Back and Settings
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.background, palette.background.copy(alpha = 0.92f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("money_back_button")
                            .clickable(role = Role.Button, onClick = onBackToDexCalc),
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
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.money_back_to_dexcalc),
                                tint = palette.primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    MoneySyncStatusPill(
                        syncStatus = state.syncStatus,
                        pendingSyncCount = state.pendingSyncCount,
                        userId = state.userId,
                        palette = palette,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 8.dp),
                        onClick = { viewModel.syncNow() }
                    )

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .onGloballyPositioned { coords ->
                                tourBounds[4] = coords.boundsInRoot()
                            }
                            .testTag("money_settings_button")
                            .clickable(role = Role.Button) { viewModel.openSettingsSheet() },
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
                                imageVector = MoneyIcons.resolve("settings"),
                                contentDescription = stringResource(R.string.money_settings_desc),
                                tint = palette.primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Tab body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 4.dp, bottom = 128.dp)
                ) {
                    when (state.activeTab) {
                        MoneyTab.OVERVIEW -> MoneyOverviewTab(
                            state = state,
                            palette = palette,
                            onSelectCheckinOption = { idx ->
                                state.checkinPrompt?.let { prompt ->
                                    viewModel.selectCheckinOption(prompt, idx)
                                }
                            },
                            onAdvanceCheckin = { viewModel.advanceCheckinFeedback() },
                            onReviewFlaggedSubs = { viewModel.openManageSection(MoneyManageSection.SUBSCRIPTIONS) },
                            onOpenGoal = { goal -> viewModel.openGoalSheet(goal) },
                            onSeeAllHistory = { viewModel.selectTab(MoneyTab.HISTORY) },
                            onOpenTransaction = { tx -> viewModel.openEditTransactionSheet(tx) }
                        )

                        MoneyTab.HISTORY -> MoneyHistoryTab(
                            state = state,
                            palette = palette,
                            onQueryChange = viewModel::setHistoryQuery,
                            onFilterChange = viewModel::setHistoryFilter,
                            onOpenTransaction = viewModel::openEditTransactionSheet
                        )

                        MoneyTab.REPORTS -> MoneyReportsTab(
                            state = state,
                            palette = palette,
                            onPeriodChange = viewModel::setReportPeriod,
                            onCustomDateChange = viewModel::setCustomDateRange,
                            onExportCsv = { viewModel.exportCsv(allData = false) },
                            onExportPdf = viewModel::exportPdf,
                            onShareSummary = viewModel::shareSummary
                        )

                        MoneyTab.MANAGE -> MoneyManageTab(
                            state = state,
                            palette = palette,
                            onSelectSection = viewModel::selectManageSection,
                            onNewAccount = { viewModel.openAccountSheet(null) },
                            onEditAccount = { acc -> viewModel.openAccountSheet(acc) },
                            onNewGoal = { viewModel.openGoalSheet(null) },
                            onEditGoal = { g -> viewModel.openGoalSheet(g) },
                            onNewSubscription = { viewModel.openSubscriptionSheet(null) },
                            onEditSubscription = { s -> viewModel.openSubscriptionSheet(s) },
                            onKeepSubscription = viewModel::keepSubscription,
                            onCancelSubscription = viewModel::cancelSubscription,
                            onNewCategory = { viewModel.openCategorySheet(null, "expense") },
                            onEditCategory = { c -> viewModel.openCategorySheet(c, c.kind) }
                        )
                    }
                }
            }
        }

        // Floating pill bottom navigation bar
        MoneyFloatingBottomBar(
            activeTab = state.activeTab,
            palette = palette,
            onSelectTab = viewModel::selectTab,
            onAddTransaction = viewModel::openNewTransactionSheet,
            onTabBounds = { stepIdx, rect -> tourBounds[stepIdx] = rect },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .widthIn(max = 560.dp)
        )

        // Active modal bottom sheet
        MoneyActiveSheetHost(
            sheetState = state.activeSheet,
            currencyCode = state.currencyCode,
            accounts = state.workspace?.accounts.orEmpty(),
            categories = state.workspace?.categories.orEmpty(),
            goalSummaries = state.goalSummaries,
            monthlyBudget = overview?.budgetAmount,
            aiDataAccessTier = state.aiDataAccessTier,
            aiAccessDecidedAt = state.aiAccessDecidedAt,
            syncStatus = state.syncStatus,
            pendingSyncCount = state.pendingSyncCount,
            userId = state.userId,
            palette = palette,
            onDismiss = viewModel::dismissSheet,
            onSaveTransaction = viewModel::saveTransaction,
            onDeleteTransaction = viewModel::deleteTransaction,
            onSaveAccount = viewModel::saveAccount,
            onDeleteAccount = viewModel::deleteAccount,
            onSaveGoal = viewModel::saveGoal,
            onAddGoalContribution = viewModel::addGoalContribution,
            onDeleteGoal = viewModel::deleteGoal,
            onSaveSubscription = viewModel::saveSubscription,
            onDeleteSubscription = viewModel::deleteSubscription,
            onSaveCategory = viewModel::saveCategory,
            onDeleteCategory = viewModel::deleteCategory,
            onSelectQuickCurrency = viewModel::selectCurrency,
            onOpenCurrencyPicker = viewModel::openCurrencyPicker,
            onOpenOpeningBalances = viewModel::openOpeningBalancesFromSettings,
            onUpdateBudget = viewModel::updateMonthlyBudget,
            onUpdateAiAccess = viewModel::updateAiDataAccess,
            onSyncNow = viewModel::syncNow,
            onTakeTourAgain = viewModel::startTour,
            onRedoSetup = viewModel::redoSetupQuestions,
            onExportAllCsv = { viewModel.exportCsv(allData = true) },
            onBackToDexCalc = {
                viewModel.dismissSheet()
                onBackToDexCalc()
            }
        )

        // First-run onboarding overlay (5 steps + AI notice)
        if (state.showOnboarding && !showSplash) {
            MoneyOnboardingOverlay(
                step = state.onboardingStep,
                selectedGoals = state.onboardingSelectedGoals,
                trackingMethod = state.onboardingTrackingMethod,
                currencyCode = state.currencyCode,
                startingBalanceInput = state.onboardingStartingBalanceInput,
                budgetInput = state.onboardingBudgetInput,
                palette = palette,
                onBackStep = viewModel::previousOnboardingStep,
                onSkip = viewModel::skipOnboarding,
                onNextStep = viewModel::nextOnboardingStep,
                onToggleGoal = viewModel::toggleOnboardingGoal,
                onSelectTrackingMethod = viewModel::selectOnboardingTrackingMethod,
                onSelectQuickCurrency = viewModel::selectCurrency,
                onOpenCurrencyPicker = viewModel::openCurrencyPicker,
                onStartingBalanceChange = viewModel::setOnboardingStartingBalance,
                onBudgetChange = viewModel::setOnboardingBudget,
                onDecideAiAccess = { tier, startTourAfter ->
                    viewModel.finishOnboardingAndDecideAiAccess(
                        tier = tier,
                        startTourAfter = startTourAfter
                    )
                }
            )
        }

        // Full-screen searchable 55-currency picker
        if (state.showCurrencyPicker) {
            MoneyCurrencyPickerOverlay(
                selectedCode = state.currencyCode,
                palette = palette,
                onSelectCurrency = viewModel::selectCurrency,
                onClose = viewModel::closeCurrencyPicker
            )
        }

        // Spotlight guided tour overlay (steps 0..4)
        val tourStep = state.tourStepIndex
        if (tourStep != null && !showSplash && !state.showOnboarding && !state.showCurrencyPicker) {
            MoneyGuidedTourOverlay(
                stepIndex = tourStep,
                targetBoundsInRoot = tourBounds[tourStep],
                palette = palette,
                onNext = viewModel::advanceTour,
                onSkip = viewModel::skipTour
            )
        }

        // Circular reveal + 4.3s Splash overlay
        if (showSplash) {
            MoneySplashOverlay(
                revealOriginInRoot = revealOriginInRoot,
                hasUserRecords = hasRecords,
                income30d = overview?.income30d ?: MoneyMath.ZERO,
                spent30d = overview?.spent30d ?: MoneyMath.ZERO,
                totalBalance = overview?.totalBalance ?: MoneyMath.ZERO,
                currencyCode = state.currencyCode,
                palette = palette,
                onFinishSplash = { showSplash = false },
                onBackToHome = {
                    showSplash = false
                    onBackToDexCalc()
                }
            )
        }

        // Top pill toast notification
        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.primaryAction)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .testTag("money_toast_pill")
            ) {
                Text(
                    text = state.toastMessage.orEmpty(),
                    fontFamily = OnboardingInterFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.onPrimaryAction
                )
            }
        }
    }
}

@Composable
fun MoneySyncStatusPill(
    syncStatus: MoneySyncStatus,
    pendingSyncCount: Int,
    userId: String,
    palette: MoneyPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isGuestUser = userId == MoneyRepository.LOCAL_USER_ID || userId.startsWith("guest:")
    val label: String
    val dotColor: Color
    val isSpinning = syncStatus is MoneySyncStatus.Syncing

    when {
        isGuestUser || syncStatus is MoneySyncStatus.LocalOnly -> {
            label = "Local only"
            dotColor = palette.secondaryText
        }
        syncStatus is MoneySyncStatus.Syncing -> {
            label = if (pendingSyncCount > 0) "Syncing · $pendingSyncCount" else "Syncing"
            dotColor = palette.positiveAccent
        }
        syncStatus is MoneySyncStatus.Synced -> {
            val effectivePending = maxOf(pendingSyncCount, syncStatus.pendingCount)
            label = if (effectivePending > 0) "$effectivePending pending" else "Synced"
            dotColor = if (effectivePending > 0) Color(0xFFF59E0B) else palette.positiveAccent
        }
        syncStatus is MoneySyncStatus.Offline -> {
            val count = maxOf(pendingSyncCount, syncStatus.pendingCount)
            label = if (count > 0) "Offline · $count" else "Offline"
            dotColor = Color(0xFFF59E0B)
        }
        syncStatus is MoneySyncStatus.AuthRequired -> {
            label = "Sign in to sync"
            dotColor = palette.destructiveAccent
        }
        syncStatus is MoneySyncStatus.Error -> {
            label = "Sync paused · Retry"
            dotColor = palette.destructiveAccent
        }
        else -> {
            label = if (pendingSyncCount > 0) "$pendingSyncCount pending" else "Ready"
            dotColor = palette.secondaryText
        }
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .testTag("money_sync_status_pill")
            .clickable(enabled = !isSpinning, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.surface)
                .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSpinning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = palette.positiveAccent
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MoneyFloatingBottomBar(
    activeTab: MoneyTab,
    palette: MoneyPalette,
    onSelectTab: (MoneyTab) -> Unit,
    onAddTransaction: () -> Unit,
    onTabBounds: (Int, Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(palette.surface.copy(alpha = 0.92f))
            .border(1.dp, palette.navBorder, RoundedCornerShape(32.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MoneyNavBarButton(
            label = "Overview",
            icon = "home",
            selected = activeTab == MoneyTab.OVERVIEW,
            palette = palette,
            testTagName = "money_nav_overview",
            modifier = Modifier.onGloballyPositioned { onTabBounds(0, it.boundsInRoot()) },
            onClick = { onSelectTab(MoneyTab.OVERVIEW) }
        )
        MoneyNavBarButton(
            label = "History",
            icon = "list",
            selected = activeTab == MoneyTab.HISTORY,
            palette = palette,
            testTagName = "money_nav_history",
            onClick = { onSelectTab(MoneyTab.HISTORY) }
        )
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(palette.primaryAction)
                .onGloballyPositioned { onTabBounds(1, it.boundsInRoot()) }
                .testTag("money_nav_add")
                .clickable(role = Role.Button, onClick = onAddTransaction),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.money_add_tx_desc),
                tint = palette.onPrimaryAction,
                modifier = Modifier.size(24.dp)
            )
        }
        MoneyNavBarButton(
            label = "Reports",
            icon = "bars",
            selected = activeTab == MoneyTab.REPORTS,
            palette = palette,
            testTagName = "money_nav_reports",
            modifier = Modifier.onGloballyPositioned { onTabBounds(2, it.boundsInRoot()) },
            onClick = { onSelectTab(MoneyTab.REPORTS) }
        )
        MoneyNavBarButton(
            label = "Manage",
            icon = "grid",
            selected = activeTab == MoneyTab.MANAGE,
            palette = palette,
            testTagName = "money_nav_manage",
            modifier = Modifier.onGloballyPositioned { onTabBounds(3, it.boundsInRoot()) },
            onClick = { onSelectTab(MoneyTab.MANAGE) }
        )
    }
}

@Composable
private fun MoneyNavBarButton(
    label: String,
    icon: String,
    selected: Boolean,
    palette: MoneyPalette,
    testTagName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) palette.secondarySurface else Color.Transparent)
            .testTag(testTagName)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = MoneyIcons.resolve(icon),
            contentDescription = label,
            tint = if (selected) palette.primaryText else palette.secondaryText,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.primaryText else palette.secondaryText,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyOverviewTab(
    state: MoneyUiState,
    palette: MoneyPalette,
    onSelectCheckinOption: (Int) -> Unit,
    onAdvanceCheckin: () -> Unit,
    onReviewFlaggedSubs: () -> Unit,
    onOpenGoal: (MoneyGoalSummary) -> Unit,
    onSeeAllHistory: () -> Unit,
    onOpenTransaction: (MoneyTransactionEntity) -> Unit
) {
    val overview: MoneyOverviewSummary = state.overview ?: return
    val categoriesById = remember(state.workspace?.categories) {
        state.workspace?.categories?.associateBy { it.id }.orEmpty()
    }
    val currency = state.currencyCode

    Text(
        text = "Overview",
        fontFamily = OnboardingInterFamily,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
        color = palette.primaryText,
        modifier = Modifier.testTag("money_overview_title")
    )
    Text(
        text = "Last 30 days",
        fontFamily = OnboardingInterFamily,
        fontSize = 15.sp,
        color = palette.secondaryText
    )
    Spacer(modifier = Modifier.height(16.dp))

    // 3 Metric Tiles: Est. balance (inverted), Income (green), Spent
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyTile(
            label = "Est. balance",
            value = MoneyCurrencies.format(overview.totalBalance, currency, 2),
            inverted = true,
            valueColor = palette.onPrimaryAction,
            palette = palette,
            modifier = Modifier.weight(1.3f)
        )
        MoneyTile(
            label = "Income",
            value = MoneyCurrencies.format(overview.income30d, currency, 0),
            inverted = false,
            valueColor = palette.positiveAccent,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Spent",
            value = MoneyCurrencies.format(overview.spent30d, currency, 0),
            inverted = false,
            valueColor = palette.primaryText,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }

    // 1. Check-in Card
    val feedback = state.checkinFeedbackText
    val prompt = state.checkinPrompt
    if (feedback != null) {
        MoneyCard(palette = palette) {
            Text(
                text = "Check-in",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = feedback,
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                color = palette.primaryText
            )
            Spacer(modifier = Modifier.height(12.dp))
            MoneySecondaryPillButton(
                text = if (state.checkinStepIndex < 3) "Next question" else "Done",
                palette = palette,
                onClick = onAdvanceCheckin
            )
        }
    } else if (prompt != null) {
        MoneyCard(palette = palette) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Quick check-in",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText
                )
                Text(
                    text = "${prompt.displayNumber} of ${prompt.totalCount}",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = prompt.promptText,
                fontFamily = OnboardingInterFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = palette.primaryText
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                prompt.options.forEachIndexed { idx, opt ->
                    MoneyChip(
                        label = opt.label,
                        selected = false,
                        palette = palette,
                        onClick = { onSelectCheckinOption(idx) }
                    )
                }
            }
        }
    }

    // 2. Focus block: Budget card (if set) + Onboarding Goals focus + Top Spend
    val budget = overview.budgetAmount
    val budgetDiff = overview.budgetRemainingOrOver
    if (budget != null && budgetDiff != null) {
        MoneyCard(palette = palette) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Monthly budget",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText
                )
                val diffFormatted = MoneyCurrencies.format(budgetDiff, currency, 0)
                Text(
                    text = if (overview.isOverBudget) "Over by $diffFormatted" else "$diffFormatted left",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (overview.isOverBudget) palette.destructiveAccent else palette.secondaryText
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row {
                Text(
                    text = MoneyCurrencies.format(overview.spent30d, currency, 0),
                    fontFamily = OnboardingInterFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryText,
                    modifier = Modifier.alignByBaseline()
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "of ${MoneyCurrencies.format(budget, currency, 0)}",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText,
                    modifier = Modifier.alignByBaseline()
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            MoneyProgressBar(
                fraction = overview.budgetProgressFraction,
                fillColor = if (overview.isOverBudget) palette.destructiveAccent else palette.positiveAccent,
                trackColor = palette.ringTrack,
                height = 8.dp
            )
        }
    }

    if (overview.goalFocusStats.isNotEmpty()) {
        MoneyCard(palette = palette) {
            Text(
                text = "Your goals",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            overview.goalFocusStats.forEachIndexed { idx, stat ->
                if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stat.label,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = stat.valueText,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
            }
        }
    }

    val topSpend = overview.topSpendCategory
    if (topSpend != null) {
        MoneyCard(palette = palette) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MoneyIconCircle(iconKey = topSpend.categoryIcon, palette = palette)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${topSpend.categoryName} is your top spend",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = "${topSpend.percent}% of what you spent in the last 30 days.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
            }
        }
    }

    // 3. Extras: Flagged subscriptions + First incomplete goal
    if (overview.flaggedSubsYearlySavings > BigDecimal.ZERO) {
        val yearlyText = MoneyCurrencies.format(overview.flaggedSubsYearlySavings, currency, 0)
        MoneyCard(palette = palette) {
            Text(
                text = "Subscriptions",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "You could save $yearlyText a year",
                fontFamily = OnboardingInterFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Some subscriptions look unused.",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(12.dp))
            MoneySecondaryPillButton(
                text = "Review them",
                palette = palette,
                onClick = onReviewFlaggedSubs
            )
        }
    }

    val firstGoal = overview.firstIncompleteGoal
    if (firstGoal != null) {
        MoneyCard(
            palette = palette,
            onClick = { onOpenGoal(firstGoal) }
        ) {
            Text(
                text = "Goal",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${firstGoal.goal.name} is ${firstGoal.progressPercent}% there. ${MoneyCurrencies.format(firstGoal.remainingAmount, currency, 0)} to go.",
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            Spacer(modifier = Modifier.height(8.dp))
            MoneyProgressBar(
                fraction = firstGoal.progressFraction,
                fillColor = palette.positiveAccent,
                trackColor = palette.ringTrack,
                height = 8.dp
            )
        }
    }

    // 4. "Where it went"
    MoneyCard(palette = palette) {
        Text(
            text = "Where it went",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        Spacer(modifier = Modifier.height(6.dp))
        CategoryBreakdownList(
            items = overview.categoryBreakdown30d,
            currencyCode = currency,
            palette = palette
        )
    }

    // 5. "Recent"
    MoneyCard(palette = palette) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onSeeAllHistory)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "See all",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText
                )
            }
        }
        if (overview.recentTransactions.isEmpty()) {
            Text(
                text = "No transactions yet. Tap + to add your first one.",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText,
                modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            val todayIso = MoneyDate.todayIso()
            overview.recentTransactions.forEachIndexed { idx, tx ->
                if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                TransactionListRow(
                    tx = tx,
                    category = categoriesById[tx.categoryId],
                    currencyCode = currency,
                    todayIso = todayIso,
                    palette = palette,
                    onClick = { onOpenTransaction(tx) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyHistoryTab(
    state: MoneyUiState,
    palette: MoneyPalette,
    onQueryChange: (String) -> Unit,
    onFilterChange: (MoneyHistoryFilter) -> Unit,
    onOpenTransaction: (MoneyTransactionEntity) -> Unit
) {
    val categoriesById = remember(state.workspace?.categories) {
        state.workspace?.categories?.associateBy { it.id }.orEmpty()
    }
    val todayIso = MoneyDate.todayIso()

    Text(
        text = "History",
        fontFamily = OnboardingInterFamily,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
        color = palette.primaryText,
        modifier = Modifier.testTag("money_history_title")
    )
    Text(
        text = "Search, filter and edit.",
        fontFamily = OnboardingInterFamily,
        fontSize = 15.sp,
        color = palette.secondaryText
    )
    Spacer(modifier = Modifier.height(14.dp))

    MoneyStyledTextField(
        value = state.historyQuery,
        onValueChange = onQueryChange,
        placeholder = "Search notes or categories",
        palette = palette,
        testTagName = "money_history_search"
    )
    Spacer(modifier = Modifier.height(12.dp))

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyHistoryFilter.entries.forEach { filter ->
            MoneyChip(
                label = filter.label,
                selected = state.historyFilter == filter,
                palette = palette,
                testTagName = "history_filter_${filter.key}",
                onClick = { onFilterChange(filter) }
            )
        }
    }

    if (state.historyGroups.isEmpty()) {
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "No transactions match. Try another search.",
            fontFamily = OnboardingInterFamily,
            fontSize = 15.sp,
            color = palette.secondaryText
        )
    } else {
        state.historyGroups.forEach { group: MoneyHistoryGroup ->
            Text(
                text = group.headerLabel,
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText,
                modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
            )
            group.items.forEachIndexed { idx, tx ->
                if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                TransactionListRow(
                    tx = tx,
                    category = categoriesById[tx.categoryId],
                    currencyCode = state.currencyCode,
                    todayIso = todayIso,
                    palette = palette,
                    onClick = { onOpenTransaction(tx) }
                )
            }
        }
    }
}

@Composable
private fun MoneyReportsTab(
    state: MoneyUiState,
    palette: MoneyPalette,
    onPeriodChange: (MoneyReportPeriod) -> Unit,
    onCustomDateChange: (String, String) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
    onShareSummary: () -> Unit
) {
    val context = LocalContext.current
    val report: MoneyReportSummary = state.reportSummary ?: return
    val currency = state.currencyCode

    Text(
        text = "Reports",
        fontFamily = OnboardingInterFamily,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp,
        color = palette.primaryText,
        modifier = Modifier.testTag("money_reports_title")
    )
    Text(
        text = "Review any period.",
        fontFamily = OnboardingInterFamily,
        fontSize = 15.sp,
        color = palette.secondaryText
    )
    Spacer(modifier = Modifier.height(14.dp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyReportPeriod.entries.forEach { p ->
            MoneyChip(
                label = p.label,
                selected = state.reportPeriod == p,
                palette = palette,
                testTagName = "reports_period_${p.key.lowercase()}",
                onClick = { onPeriodChange(p) }
            )
        }
    }

    if (state.reportPeriod == MoneyReportPeriod.CUSTOM) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(palette.surface)
                    .clickable(role = Role.Button) {
                        showAndroidDatePicker(context, state.customStartDate) { picked ->
                            onCustomDateChange(picked, state.customEndDate)
                        }
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = state.customStartDate,
                    fontFamily = OnboardingInterFamily,
                    fontSize = 14.sp,
                    color = palette.primaryText
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(palette.surface)
                    .clickable(role = Role.Button) {
                        showAndroidDatePicker(context, state.customEndDate) { picked ->
                            onCustomDateChange(state.customStartDate, picked)
                        }
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = state.customEndDate,
                    fontFamily = OnboardingInterFamily,
                    fontSize = 14.sp,
                    color = palette.primaryText
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyTile(
            label = "Net",
            value = MoneyCurrencies.format(report.net, currency, 0),
            inverted = true,
            valueColor = palette.onPrimaryAction,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Income",
            value = MoneyCurrencies.format(report.income, currency, 0),
            inverted = false,
            valueColor = palette.positiveAccent,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Spent",
            value = MoneyCurrencies.format(report.spent, currency, 0),
            inverted = false,
            valueColor = palette.primaryText,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }

    MoneyCard(palette = palette) {
        Text(
            text = "Income vs spent",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        MoneyReportBarChart(
            buckets = report.buckets,
            palette = palette
        )
    }

    MoneyCard(palette = palette) {
        Text(
            text = "By category",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        Spacer(modifier = Modifier.height(6.dp))
        CategoryBreakdownList(
            items = report.categoryBreakdown,
            currencyCode = currency,
            palette = palette
        )
    }

    MoneyCard(palette = palette) {
        Text(
            text = "Export and share",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExportActionButton(
                label = "CSV",
                withDownloadIcon = true,
                palette = palette,
                testTagName = "reports_export_csv",
                modifier = Modifier.weight(1f),
                onClick = onExportCsv
            )
            ExportActionButton(
                label = "PDF",
                withDownloadIcon = true,
                palette = palette,
                testTagName = "reports_export_pdf",
                modifier = Modifier.weight(1f),
                onClick = onExportPdf
            )
            ExportActionButton(
                label = "Share",
                withDownloadIcon = false,
                palette = palette,
                testTagName = "reports_export_share",
                modifier = Modifier.weight(1f),
                onClick = onShareSummary
            )
        }
    }
}

@Composable
private fun ExportActionButton(
    label: String,
    withDownloadIcon: Boolean,
    palette: MoneyPalette,
    testTagName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(palette.secondarySurface)
            .testTag(testTagName)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        if (withDownloadIcon) {
            Icon(
                imageVector = MoneyIcons.resolve("dl"),
                contentDescription = null,
                tint = palette.primaryText,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText
        )
    }
}

@Composable
private fun MoneyManageTab(
    state: MoneyUiState,
    palette: MoneyPalette,
    onSelectSection: (MoneyManageSection) -> Unit,
    onNewAccount: () -> Unit,
    onEditAccount: (MoneyAccountSummary) -> Unit,
    onNewGoal: () -> Unit,
    onEditGoal: (MoneyGoalSummary) -> Unit,
    onNewSubscription: () -> Unit,
    onEditSubscription: (MoneySubscriptionSummary) -> Unit,
    onKeepSubscription: (String) -> Unit,
    onCancelSubscription: (String) -> Unit,
    onNewCategory: () -> Unit,
    onEditCategory: (MoneyCategoryEntity) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyManageSection.entries.forEach { section ->
            MoneyChip(
                label = section.label,
                selected = state.manageSection == section,
                palette = palette,
                testTagName = "manage_chip_${section.key}",
                onClick = { onSelectSection(section) }
            )
        }
    }

    when (state.manageSection) {
        MoneyManageSection.ACCOUNTS -> ManageAccountsView(
            accounts = state.accountSummaries,
            totalBalance = state.overview?.totalBalance ?: MoneyMath.ZERO,
            currencyCode = state.currencyCode,
            palette = palette,
            onNew = onNewAccount,
            onEdit = onEditAccount
        )
        MoneyManageSection.GOALS -> ManageGoalsView(
            goals = state.goalSummaries,
            currencyCode = state.currencyCode,
            palette = palette,
            onNew = onNewGoal,
            onEdit = onEditGoal
        )
        MoneyManageSection.SUBSCRIPTIONS -> ManageSubscriptionsView(
            subs = state.subscriptionSummaries,
            currencyCode = state.currencyCode,
            palette = palette,
            onNew = onNewSubscription,
            onEdit = onEditSubscription,
            onKeep = onKeepSubscription,
            onCancel = onCancelSubscription
        )
        MoneyManageSection.CATEGORIES -> ManageCategoriesView(
            categories = state.workspace?.categories.orEmpty(),
            transactions = state.workspace?.transactions.orEmpty(),
            palette = palette,
            onNew = onNewCategory,
            onEdit = onEditCategory
        )
    }
}

@Composable
private fun ManageHeader(
    title: String,
    subtitle: String,
    palette: MoneyPalette,
    newButtonTag: String,
    onNewClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OnboardingInterFamily,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
                color = palette.primaryText
            )
            Text(
                text = subtitle,
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                color = palette.secondaryText
            )
        }
        Row(
            modifier = Modifier
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.primaryAction)
                .testTag(newButtonTag)
                .clickable(role = Role.Button, onClick = onNewClick)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = palette.onPrimaryAction,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "New",
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.onPrimaryAction
            )
        }
    }
}

@Composable
private fun ManageAccountsView(
    accounts: List<MoneyAccountSummary>,
    totalBalance: BigDecimal,
    currencyCode: String,
    palette: MoneyPalette,
    onNew: () -> Unit,
    onEdit: (MoneyAccountSummary) -> Unit
) {
    val segmentColors = remember(palette) { accountSegmentColors(palette) }
    ManageHeader(
        title = "Accounts",
        subtitle = "All your money in one place.",
        palette = palette,
        newButtonTag = "manage_new_account",
        onNewClick = onNew
    )
    MoneyCard(palette = palette) {
        MoneyAccountsDonutChart(
            accounts = accounts,
            totalBalance = totalBalance,
            currencyCode = currencyCode,
            palette = palette
        )
    }
    MoneyCard(palette = palette) {
        Text(
            text = "My accounts",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        accounts.forEachIndexed { idx, summary ->
            if (idx > 0) HorizontalDivider(color = palette.rowDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable(role = Role.Button) { onEdit(summary) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(segmentColors[idx % segmentColors.size])
                )
                MoneyIconCircle(iconKey = summary.account.icon, palette = palette)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.account.name,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = MoneyOnboardingCatalog.accountTypeLabel(summary.account.type),
                        fontFamily = OnboardingInterFamily,
                        fontSize = 12.sp,
                        color = palette.secondaryText
                    )
                }
                Text(
                    text = MoneyCurrencies.format(summary.balance, currencyCode, 2),
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText
                )
            }
        }
    }
}

@Composable
private fun ManageGoalsView(
    goals: List<MoneyGoalSummary>,
    currencyCode: String,
    palette: MoneyPalette,
    onNew: () -> Unit,
    onEdit: (MoneyGoalSummary) -> Unit
) {
    ManageHeader(
        title = "Goals",
        subtitle = "Save for what matters.",
        palette = palette,
        newButtonTag = "manage_new_goal",
        onNewClick = onNew
    )
    Spacer(modifier = Modifier.height(12.dp))
    val totalSaved = goals.fold(MoneyMath.ZERO) { acc, g -> acc + g.savedAmount }
    val completedCount = goals.count { it.isCompleted }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyTile(
            label = "Total saved",
            value = MoneyCurrencies.format(totalSaved, currencyCode, 0),
            inverted = true,
            valueColor = palette.onPrimaryAction,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Completed goals",
            value = "$completedCount/${goals.size}",
            inverted = false,
            valueColor = palette.primaryText,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }

    if (goals.isEmpty()) {
        MoneyCard(palette = palette) {
            Text(
                text = "No goals yet. Tap + New to start saving toward something specific.",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText
            )
        }
    } else {
        goals.forEach { goalSummary ->
            MoneyCard(palette = palette, onClick = { onEdit(goalSummary) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MoneyIconCircle(iconKey = goalSummary.goal.icon, palette = palette)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = goalSummary.goal.name,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                        val noteOrPace = listOfNotNull(
                            goalSummary.goal.note.takeIf { it.isNotBlank() },
                            goalSummary.paceLabel
                        ).joinToString(" · ")
                        if (noteOrPace.isNotBlank()) {
                            Text(
                                text = noteOrPace,
                                fontFamily = OnboardingInterFamily,
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                    Text(
                        text = MoneyCurrencies.format(goalSummary.targetAmount, currencyCode, 0),
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = MoneyCurrencies.format(goalSummary.savedAmount, currencyCode, 0),
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (goalSummary.isCompleted) palette.positiveAccent else palette.primaryText
                    )
                    Text(
                        text = "${goalSummary.progressPercent}%",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                MoneyProgressBar(
                    fraction = goalSummary.progressFraction,
                    fillColor = palette.positiveAccent,
                    trackColor = palette.ringTrack,
                    height = 6.dp
                )
            }
        }
    }
}

@Composable
private fun ManageSubscriptionsView(
    subs: List<MoneySubscriptionSummary>,
    currencyCode: String,
    palette: MoneyPalette,
    onNew: () -> Unit,
    onEdit: (MoneySubscriptionSummary) -> Unit,
    onKeep: (String) -> Unit,
    onCancel: (String) -> Unit
) {
    ManageHeader(
        title = "Subscriptions",
        subtitle = "Know what renews and what you use.",
        palette = palette,
        newButtonTag = "manage_new_sub",
        onNewClick = onNew
    )
    Spacer(modifier = Modifier.height(12.dp))

    val monthlyTotal = subs.fold(MoneyMath.ZERO) { acc, s -> acc + s.monthlyCost }
    val yearlyTotal = subs.fold(MoneyMath.ZERO) { acc, s -> acc + s.yearlyCost }
    val flagged = subs.filter { it.isFlagged }
    val flaggedSavings = flagged.fold(MoneyMath.ZERO) { acc, s -> acc + s.yearlyCost }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyTile(
            label = "Per month",
            value = MoneyCurrencies.format(monthlyTotal, currencyCode, 0),
            inverted = true,
            valueColor = palette.onPrimaryAction,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Per year",
            value = MoneyCurrencies.format(yearlyTotal, currencyCode, 0),
            inverted = false,
            valueColor = palette.primaryText,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        MoneyTile(
            label = "Could save",
            value = MoneyCurrencies.format(flaggedSavings, currencyCode, 0),
            inverted = false,
            valueColor = palette.positiveAccent,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }

    flagged.forEach { sub ->
        val yearlyLabel = MoneyCurrencies.format(sub.yearlyCost, currencyCode, 0)
        MoneyCard(palette = palette) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.secondarySurface),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sub.subscription.name.firstOrNull()?.uppercase() ?: "S",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Still using ${sub.subscription.name}?",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = "No use in ${sub.daysSinceLastUsed} days. Cancelling could save $yearlyLabel a year.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.secondarySurface)
                        .clickable(role = Role.Button) { onKeep(sub.subscription.id) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Keep it",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.primaryAction)
                        .clickable(role = Role.Button) { onCancel(sub.subscription.id) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "I cancelled it",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onPrimaryAction
                    )
                }
            }
        }
    }

    MoneyCard(palette = palette) {
        Text(
            text = "Upcoming",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )
        if (subs.isEmpty()) {
            Text(
                text = "No active subscriptions yet.",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText,
                modifier = Modifier.padding(top = 6.dp)
            )
        } else {
            subs.forEachIndexed { idx, sub ->
                if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onEdit(sub) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = sub.subscription.name.firstOrNull()?.uppercase() ?: "S",
                            fontFamily = OnboardingInterFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.primaryText
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = sub.subscription.name,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                        val cycleLabel = sub.subscription.cycle.replaceFirstChar { it.uppercase() }
                        val flagSuffix = if (sub.isFlagged) " · rarely used" else ""
                        Text(
                            text = "${sub.dueLabel} · $cycleLabel$flagSuffix",
                            fontFamily = OnboardingInterFamily,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                    Text(
                        text = MoneyCurrencies.format(sub.amount, currencyCode, 2),
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageCategoriesView(
    categories: List<MoneyCategoryEntity>,
    transactions: List<MoneyTransactionEntity>,
    palette: MoneyPalette,
    onNew: () -> Unit,
    onEdit: (MoneyCategoryEntity) -> Unit
) {
    ManageHeader(
        title = "Categories",
        subtitle = "Make them yours.",
        palette = palette,
        newButtonTag = "manage_new_category",
        onNewClick = onNew
    )
    val countByCat = remember(transactions) {
        transactions.groupingBy { it.categoryId }.eachCount()
    }
    listOf("expense" to "Expense", "income" to "Income").forEach { (kind, heading) ->
        val items = categories.filter { it.kind == kind }
        MoneyCard(palette = palette) {
            Text(
                text = heading,
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            items.forEachIndexed { idx, cat ->
                if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                val count = countByCat[cat.id] ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(role = Role.Button) { onEdit(cat) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MoneyIconCircle(iconKey = cat.icon, palette = palette)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cat.name,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                        Text(
                            text = "$count transactions",
                            fontFamily = OnboardingInterFamily,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Edit ${cat.name}",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBreakdownList(
    items: List<MoneyCategorySpend>,
    currencyCode: String,
    palette: MoneyPalette
) {
    if (items.isEmpty()) {
        Text(
            text = "Nothing recorded in this period.",
            fontFamily = OnboardingInterFamily,
            fontSize = 14.sp,
            color = palette.secondaryText,
            modifier = Modifier.padding(top = 4.dp)
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.categoryName,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText
                    )
                    Row {
                        Text(
                            text = MoneyCurrencies.format(item.amount, currencyCode, 2),
                            fontFamily = OnboardingInterFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText
                        )
                        Text(
                            text = " · ${item.percent}%",
                            fontFamily = OnboardingInterFamily,
                            fontSize = 14.sp,
                            color = palette.secondaryText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                MoneyProgressBar(
                    fraction = (item.percent / 100f).coerceIn(0f, 1f),
                    fillColor = palette.positiveAccent,
                    trackColor = palette.ringTrack,
                    height = 6.dp
                )
            }
        }
    }
}

@Composable
private fun TransactionListRow(
    tx: MoneyTransactionEntity,
    category: MoneyCategoryEntity?,
    currencyCode: String,
    todayIso: String,
    palette: MoneyPalette,
    onClick: () -> Unit
) {
    val catName = category?.name ?: "Other"
    val amount = MoneyMath.centsToBigDecimal(tx.amountCents)
    val isIncome = tx.kind == "income"
    val formatted = MoneyCurrencies.format(amount, currencyCode, 2, includeNegativeSign = false)
    val signedText = if (isIncome) "+$formatted" else "−$formatted"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MoneyIconCircle(iconKey = category?.icon ?: "coin", palette = palette)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tx.note.ifBlank { catName },
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$catName · ${MoneyDate.formatDateHeader(tx.occurredOn, todayIso)}",
                fontFamily = OnboardingInterFamily,
                fontSize = 12.sp,
                color = palette.secondaryText
            )
        }
        Text(
            text = signedText,
            fontFamily = OnboardingInterFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isIncome) palette.positiveAccent else palette.primaryText
        )
    }
}

@Composable
private fun MoneyTile(
    label: String,
    value: String,
    inverted: Boolean,
    valueColor: Color,
    palette: MoneyPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (inverted) palette.primaryAction else palette.surface)
            .padding(14.dp)
    ) {
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (inverted) palette.onPrimaryAction.copy(alpha = 0.72f) else palette.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = OnboardingInterFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MoneyCard(
    palette: MoneyPalette,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surface)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .padding(18.dp),
        content = content
    )
}

@Composable
private fun MoneyIconCircle(
    iconKey: String,
    palette: MoneyPalette
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(palette.secondarySurface),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = MoneyIcons.resolve(iconKey),
            contentDescription = MoneyIcons.labelFor(iconKey),
            tint = palette.secondaryText,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun MoneyProgressBar(
    fraction: Float,
    fillColor: Color,
    trackColor: Color,
    height: androidx.compose.ui.unit.Dp
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(height / 2))
                .background(fillColor)
        )
    }
}
