package com.example

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.GlobalSearchSheet
import com.example.ui.components.NotificationInboxSheet
import com.example.ui.navigation.BottomNavBar
import com.example.ui.navigation.NavRoutes
import com.example.ui.screens.*
import com.example.ui.screens.calculators.*
import com.example.ui.screens.support.*
import com.example.ui.theme.DexCalcTheme
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.homeRedesignPalette
import com.example.viewmodel.MainViewModel
import com.google.android.gms.ads.MobileAds
import com.example.monetization.InterstitialAdManager
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.util.LocaleHelper
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {
            InterstitialAdManager.preload(applicationContext)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.dark(
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val appLanguage by mainViewModel.appLanguage.collectAsStateWithLifecycle()
            val baseContext = LocalContext.current
            val currentLocale = remember(appLanguage) {
                LocaleHelper.getEffectiveLocale(appLanguage)
            }
            val localizedConfiguration = remember(appLanguage, currentLocale) {
                val config = Configuration(baseContext.resources.configuration)
                config.setLocale(currentLocale)
                config.setLayoutDirection(currentLocale)
                config
            }
            val localizedContext = remember(appLanguage, currentLocale, localizedConfiguration) {
                val configContext = baseContext.createConfigurationContext(localizedConfiguration)
                object : ContextWrapper(this@MainActivity) {
                    override fun getResources(): android.content.res.Resources = configContext.resources
                    override fun getAssets(): android.content.res.AssetManager = configContext.assets
                }
            }
            val layoutDirection = if (LocaleHelper.isRtlLocale(currentLocale)) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val isDarkTheme = when (themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemDark
            }

            DisposableEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }

            CompositionLocalProvider(
                LocalConfiguration provides localizedConfiguration,
                LocalContext provides localizedContext,
                LocalLayoutDirection provides layoutDirection,
                androidx.activity.compose.LocalActivityResultRegistryOwner provides this@MainActivity
            ) {
                DexCalcTheme(darkTheme = isDarkTheme) {
                    DexCalcApp(
                        mainViewModel = mainViewModel,
                        activity = this@MainActivity
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}

@Composable
fun DexCalcApp(
    mainViewModel: MainViewModel = viewModel(),
    agentViewModel: com.example.agent.viewmodel.AgentViewModel = viewModel(),
    moneyViewModel: com.example.money.viewmodel.MoneyViewModel = viewModel(),
    activity: Activity? = null
) {
    val context = LocalContext.current
    val hostActivity = activity ?: context.findActivity()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    DisposableEffect(lifecycleOwner, agentViewModel) {
        var hasResumedOnce = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    if (hasResumedOnce) {
                        agentViewModel.onAppForegrounded()
                    } else {
                        hasResumedOnce = true
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    agentViewModel.onAppBackgrounded()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Stage A & B: Notification, Widget, and Supabase OAuth deep link handling
    LaunchedEffect(activity?.intent, activity?.intent?.data) {
        val dataUri = activity?.intent?.data
        if (dataUri != null && dataUri.scheme == "dexcalc" && dataUri.host == "auth") {
            activity.intent?.data = null
            agentViewModel.onboardingController.handleGoogleOAuthDeepLink(dataUri) {
                navController.navigate(NavRoutes.HOME) {
                    popUpTo(NavRoutes.ONBOARDING) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
        val targetRoute = activity?.intent?.getStringExtra(com.example.reminder.NotificationHelper.EXTRA_DEEP_LINK_ROUTE)
        if (!targetRoute.isNullOrBlank()) {
            activity.intent?.removeExtra(com.example.reminder.NotificationHelper.EXTRA_DEEP_LINK_ROUTE)
            navController.navigate(targetRoute) {
                launchSingleTop = true
            }
        }
    }

    val historyList by mainViewModel.historyList.collectAsStateWithLifecycle()
    val recentHistory by mainViewModel.recentHistory.collectAsStateWithLifecycle()
    val totalHistoryCount by mainViewModel.totalHistoryCount.collectAsStateWithLifecycle()
    val calculatorUsageCounts by mainViewModel.calculatorUsageCounts.collectAsStateWithLifecycle()
    val searchQuery by mainViewModel.searchQuery.collectAsStateWithLifecycle()
    val defaultCurrency by mainViewModel.defaultCurrency.collectAsStateWithLifecycle()
    val selectedTaxCountry by mainViewModel.selectedTaxCountry.collectAsStateWithLifecycle()
    val appLanguage by mainViewModel.appLanguage.collectAsStateWithLifecycle()
    val numberFormat by mainViewModel.numberFormat.collectAsStateWithLifecycle()
    val favoriteCalculators by mainViewModel.favoriteCalculators.collectAsStateWithLifecycle()
    val lastCalcState by mainViewModel.lastCalcState.collectAsStateWithLifecycle()

    val autoSaveCalculations by mainViewModel.autoSaveCalculations.collectAsStateWithLifecycle()
    val showWorkedExamples by mainViewModel.showWorkedExamples.collectAsStateWithLifecycle()
    val showRecommendations by mainViewModel.showRecommendations.collectAsStateWithLifecycle()
    val rememberLastInputs by mainViewModel.rememberLastInputs.collectAsStateWithLifecycle()
    val useDexNumericPad by mainViewModel.useDexNumericPad.collectAsStateWithLifecycle()
    val liveResultPreview by mainViewModel.liveResultPreview.collectAsStateWithLifecycle()
    val analyticsEnabled by mainViewModel.analyticsEnabled.collectAsStateWithLifecycle()
    val crashlyticsEnabled by mainViewModel.crashlyticsEnabled.collectAsStateWithLifecycle()
    val autoRefreshRates by mainViewModel.autoRefreshRates.collectAsStateWithLifecycle()
    val savedCalculationsList by mainViewModel.savedCalculationsList.collectAsStateWithLifecycle()
    val savedSearchQuery by mainViewModel.savedSearchQuery.collectAsStateWithLifecycle()
    val restoredCalculationState by mainViewModel.restoredCalculationState.collectAsStateWithLifecycle()
    val activePlans by mainViewModel.activePlans.collectAsStateWithLifecycle()
    val upcomingItems by mainViewModel.upcomingItems.collectAsStateWithLifecycle()
    val calendarAllItems by mainViewModel.calendarAllItems.collectAsStateWithLifecycle()
    val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()

    val agentConfig by agentViewModel.agentConfig.collectAsStateWithLifecycle()
    val agentState by agentViewModel.coordinatorState.collectAsStateWithLifecycle()
    val agentSessionState by agentViewModel.sessionState.collectAsStateWithLifecycle()
    val agentBackendHealth by agentViewModel.backendHealth.collectAsStateWithLifecycle()
    val onboardingUiState by agentViewModel.onboardingUiState.collectAsStateWithLifecycle()
    val startupDecision by agentViewModel.startupDecision.collectAsStateWithLifecycle()
    val accountProfile by agentViewModel.accountProfile.collectAsStateWithLifecycle()
    val isLoadingAccountProfile by agentViewModel.isLoadingAccountProfile.collectAsStateWithLifecycle()
    val isUploadingAvatar by agentViewModel.isUploadingAvatar.collectAsStateWithLifecycle()
    val memorySettings by agentViewModel.memorySettings.collectAsStateWithLifecycle()
    val isLoadingMemorySettings by agentViewModel.isLoadingMemorySettings.collectAsStateWithLifecycle()
    val memorySettingsError by agentViewModel.memorySettingsError.collectAsStateWithLifecycle()
    val memorySummary by agentViewModel.memorySummary.collectAsStateWithLifecycle()
    val isLoadingMemorySummary by agentViewModel.isLoadingMemorySummary.collectAsStateWithLifecycle()
    val memorySummaryError by agentViewModel.memorySummaryError.collectAsStateWithLifecycle()
    val savedMemories by agentViewModel.savedMemories.collectAsStateWithLifecycle()
    val isLoadingSavedMemories by agentViewModel.isLoadingSavedMemories.collectAsStateWithLifecycle()
    val savedMemoriesError by agentViewModel.savedMemoriesError.collectAsStateWithLifecycle()

    val initialStartDestination = remember {
        if (agentViewModel.startupDecision.value == com.example.ui.onboarding.StartupAuthRouteDecision.HOME_AUTHENTICATED) {
            NavRoutes.HOME
        } else {
            NavRoutes.ONBOARDING
        }
    }

    LaunchedEffect(startupDecision) {
        if (startupDecision == com.example.ui.onboarding.StartupAuthRouteDecision.HOME_AUTHENTICATED &&
            currentRoute == NavRoutes.ONBOARDING &&
            onboardingUiState.currentStep != com.example.ui.onboarding.OnboardingScreenStep.READY
        ) {
            navController.navigate(NavRoutes.HOME) {
                popUpTo(NavRoutes.ONBOARDING) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    var showSearchSheet by remember { mutableStateOf(false) }
    var showNotificationInbox by remember { mutableStateOf(false) }
    val hasMoneyActionableBadge by moneyViewModel.hasActionableBadge.collectAsStateWithLifecycle()
    var moneyRevealOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    LaunchedEffect(agentSessionState) {
        moneyViewModel.onAuthSessionChanged(agentSessionState)
    }

    // Screen view and diagnostic tracking
    LaunchedEffect(currentRoute) {
        currentRoute?.let { route ->
            com.example.telemetry.DexAnalytics.logScreenView(route)
            com.example.telemetry.DexCrashlytics.setCurrentScreen(route)
        }
    }

    LaunchedEffect(appLanguage) {
        com.example.telemetry.DexCrashlytics.setAppLanguage(appLanguage)
    }

    LaunchedEffect(selectedTaxCountry) {
        com.example.telemetry.DexCrashlytics.setCustomKey("tax_country", selectedTaxCountry)
    }

    val handleCalculationCompleted = remember(hostActivity) {
        { type: String, summary: String ->
            com.example.telemetry.DexAnalytics.logCalculationComplete(type, summary)
            val shouldShowAd = com.example.monetization.AdConfig.incrementCalculationAndShouldShowAd()
            if (shouldShowAd) {
                if (hostActivity != null && !hostActivity.isFinishing && !hostActivity.isDestroyed) {
                    android.util.Log.d("DexCalcInterstitial", "SHOW_ATTEMPT for $type")
                    InterstitialAdManager.showIfAvailable(hostActivity) {
                        // Preload next or proceed
                    }
                } else {
                    android.util.Log.w("DexCalcInterstitial", "ACTIVITY_UNAVAILABLE: Host activity unavailable, opportunity preserved")
                }
            }
        }
    }

    val currencySymbol = remember(defaultCurrency) {
        com.example.data.currency.CurrencyRepository.getCurrencyByCode(defaultCurrency).symbol
    }

    val topLevelRoutes = listOf(
        NavRoutes.HOME,
        NavRoutes.CALCULATE,
        NavRoutes.PLANS,
        NavRoutes.CALENDAR,
        NavRoutes.MORE
    )

    val navigateToRoute: (String) -> Unit = remember(navController, currentRoute) {
        { route ->
            if (route in topLevelRoutes) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = false
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            } else {
                if (route != currentRoute) {
                    navController.navigate(route) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    LaunchedEffect(navigateToRoute) {
        agentViewModel.setNavigationHandler(navigateToRoute)
    }

    val openAiAssistantCallback: (() -> Unit)? = remember(agentConfig.isAgentEnabled, navigateToRoute) {
        if (agentConfig.isAgentEnabled) {
            {
                agentViewModel.checkBackendHealth()
                navigateToRoute(NavRoutes.AI_AGENT)
            }
        } else {
            null
        }
    }

    val showBottomBar = currentRoute in topLevelRoutes
    val bannerRoutes = remember {
        listOf(
            NavRoutes.HOME,
            NavRoutes.CALCULATE,
            NavRoutes.MORE
        )
    }
    val showBanner = currentRoute in bannerRoutes && com.example.monetization.AdConfig.isAdsEnabled && com.example.monetization.AdConfig.banner_enabled

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            val dexColors = LocalDexColors.current
            val redesignPalette = homeRedesignPalette(dexColors.isDark)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(redesignPalette.bottomNavBackground)
            ) {
                if (showBanner) {
                    com.example.monetization.AdBannerView(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = redesignPalette.bottomNavBackground
                    )
                }
                if (showBottomBar) {
                    BottomNavBar(
                        currentRoute = currentRoute,
                        onNavigate = navigateToRoute
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = initialStartDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(NavRoutes.ONBOARDING) {
                com.example.ui.onboarding.DexCalcOnboardingScreen(
                    uiState = onboardingUiState,
                    controller = agentViewModel.onboardingController,
                    onFinishOnboarding = {
                        navController.navigate(NavRoutes.HOME) {
                            popUpTo(NavRoutes.ONBOARDING) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            // Top-Level Nav Screens
            composable(NavRoutes.HOME) {
                HomeScreen(
                    recentHistory = recentHistory,
                    savedCalculations = savedCalculationsList,
                    activePlans = activePlans,
                    upcomingItems = upcomingItems,
                    lastCalcState = lastCalcState,
                    favoriteKeys = favoriteCalculators,
                    calculatorUsageCounts = calculatorUsageCounts,
                    totalHistoryCount = totalHistoryCount,
                    defaultCurrencyCode = defaultCurrency,
                    onNavigateTo = navigateToRoute,
                    onOpenSearch = { showSearchSheet = true },
                    onOpenNotifications = { showNotificationInbox = true },
                    onOpenCalendarAgenda = {
                        mainViewModel.setCalendarViewMode(com.example.data.calendar.CalendarViewMode.AGENDA)
                        navigateToRoute(NavRoutes.CALENDAR)
                    },
                    onToggleScheduleComplete = { item, completed ->
                        mainViewModel.toggleCalendarItemCompletion(item, completed)
                    },
                    onUpdateScheduleReminder = { scheduleId, offset ->
                        mainViewModel.updateScheduleReminder(scheduleId, offset)
                    },
                    onToggleHistoryFavorite = { id, currentFav ->
                        mainViewModel.toggleHistoryFavorite(id, currentFav)
                    },
                    onDeleteHistoryItem = { id ->
                        mainViewModel.deleteHistoryItem(id)
                    },
                    onOpenAiAssistant = openAiAssistantCallback,
                    hasMoneyActionableBadge = hasMoneyActionableBadge,
                    onOpenMoneyManager = { walletCenter ->
                        moneyRevealOrigin = walletCenter
                        navigateToRoute(NavRoutes.MONEY_MANAGER)
                    }
                )
            }

            composable(NavRoutes.CALCULATORS) {
                CalculatorsGridScreen(
                    favoriteKeys = favoriteCalculators,
                    onToggleFavorite = { key -> mainViewModel.toggleFavoriteCalculator(key) },
                    onNavigateTo = navigateToRoute,
                    onOpenSearch = { showSearchSheet = true },
                    calculatorUsageCounts = calculatorUsageCounts,
                    hasActiveReminderBadge = upcomingItems.any { it.reminderOffsetMinutes != null },
                    onOpenNotifications = { showNotificationInbox = true },
                    onOpenAiAssistant = openAiAssistantCallback
                )
            }

            composable(NavRoutes.PLANS) {
                PlansScreen(
                    viewModel = mainViewModel,
                    onNavigateTo = navigateToRoute
                )
            }

            composable(
                route = NavRoutes.CREATE_PLAN,
            ) {
                CreatePlanScreen(
                    viewModel = mainViewModel,
                    onPlanCreated = { planId ->
                        navController.popBackStack()
                        navigateToRoute(NavRoutes.planDetailRoute(planId))
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(
                route = NavRoutes.CREATE_PLAN_WITH_CALC,
                arguments = listOf(
                    androidx.navigation.navArgument("calcId") {
                        type = androidx.navigation.NavType.LongType
                        defaultValue = 0L
                    }
                )
            ) { backStackEntry ->
                val calcId = backStackEntry.arguments?.getLong("calcId")?.takeIf { it > 0L }
                CreatePlanScreen(
                    initialCalculationId = calcId,
                    viewModel = mainViewModel,
                    onPlanCreated = { planId ->
                        navController.popBackStack()
                        navigateToRoute(NavRoutes.planDetailRoute(planId))
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(
                route = NavRoutes.PLAN_DETAIL,
                arguments = listOf(
                    androidx.navigation.navArgument("planId") {
                        type = androidx.navigation.NavType.LongType
                    }
                )
            ) { backStackEntry ->
                val planId = backStackEntry.arguments?.getLong("planId") ?: 0L
                PlanDetailScreen(
                    planId = planId,
                    viewModel = mainViewModel,
                    onNavigateToSavedCalculation = { calcId ->
                        navigateToRoute(NavRoutes.savedCalculationDetailRoute(calcId))
                    },
                    onNavigateToSchedule = { pId ->
                        navigateToRoute(NavRoutes.createScheduleRoute(planId = pId))
                    },
                    onNavigateToScheduleDetail = { schedId ->
                        navigateToRoute(NavRoutes.scheduleDetailRoute(schedId))
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.CALENDAR) {
                CalendarScreen(
                    viewModel = mainViewModel,
                    onNavigateTo = navigateToRoute
                )
            }

            composable(
                route = NavRoutes.CREATE_SCHEDULE,
                arguments = listOf(
                    androidx.navigation.navArgument("type") {
                        type = androidx.navigation.NavType.StringType
                        defaultValue = ""
                    },
                    androidx.navigation.navArgument("dateMillis") {
                        type = androidx.navigation.NavType.LongType
                        defaultValue = 0L
                    },
                    androidx.navigation.navArgument("planId") {
                        type = androidx.navigation.NavType.LongType
                        defaultValue = 0L
                    },
                    androidx.navigation.navArgument("calcId") {
                        type = androidx.navigation.NavType.LongType
                        defaultValue = 0L
                    }
                )
            ) { backStackEntry ->
                val typeStr = backStackEntry.arguments?.getString("type") ?: ""
                val schedType = if (typeStr.isNotBlank()) {
                    try { com.example.data.db.ScheduleType.valueOf(typeStr) } catch (e: Exception) { com.example.data.db.ScheduleType.TASK }
                } else com.example.data.db.ScheduleType.TASK

                val dMillis = backStackEntry.arguments?.getLong("dateMillis")?.takeIf { it > 0L }
                val pId = backStackEntry.arguments?.getLong("planId")?.takeIf { it > 0L }
                val cId = backStackEntry.arguments?.getLong("calcId")?.takeIf { it > 0L }

                CreateScheduleScreen(
                    initialType = schedType,
                    initialDateMillis = dMillis,
                    initialPlanId = pId,
                    initialCalculationId = cId,
                    viewModel = mainViewModel,
                    onScheduleCreated = {
                        navController.popBackStack()
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(
                route = NavRoutes.SCHEDULE_DETAIL,
                arguments = listOf(
                    androidx.navigation.navArgument("compoundId") {
                        type = androidx.navigation.NavType.StringType
                    }
                )
            ) { backStackEntry ->
                val compoundId = backStackEntry.arguments?.getString("compoundId") ?: ""
                ScheduleDetailScreen(
                    compoundId = compoundId,
                    viewModel = mainViewModel,
                    onNavigateToPlan = { planId ->
                        navigateToRoute(NavRoutes.planDetailRoute(planId))
                    },
                    onNavigateToSavedCalculation = { calcId ->
                        navigateToRoute(NavRoutes.savedCalculationDetailRoute(calcId))
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.MORE) {
                LaunchedEffect(agentSessionState) {
                    agentViewModel.refreshAccountProfile()
                }
                MoreScreen(
                    onNavigateTo = navigateToRoute,
                    agentSessionState = agentSessionState,
                    accountProfile = accountProfile,
                    onSignOutSession = {
                        agentViewModel.signOutSession()
                    }
                )
            }

            composable(NavRoutes.ACCOUNT) {
                AccountProfileScreen(
                    agentSessionState = agentSessionState,
                    accountProfile = accountProfile,
                    isLoadingProfile = isLoadingAccountProfile,
                    isUploadingAvatar = isUploadingAvatar,
                    memorySettings = memorySettings,
                    isLoadingMemorySettings = isLoadingMemorySettings,
                    memorySettingsError = memorySettingsError,
                    memorySummary = memorySummary,
                    isLoadingMemorySummary = isLoadingMemorySummary,
                    memorySummaryError = memorySummaryError,
                    savedMemories = savedMemories,
                    isLoadingSavedMemories = isLoadingSavedMemories,
                    savedMemoriesError = savedMemoriesError,
                    onRefreshProfile = { agentViewModel.refreshAccountProfile() },
                    onUpdateDisplayName = { newName, onDone ->
                        agentViewModel.updateAccountDisplayName(newName, onDone)
                    },
                    onUpdatePreferredName = { newPref, onDone ->
                        agentViewModel.updateAccountPreferredName(newPref, onDone)
                    },
                    onUploadAvatar = { bytes, mime, onDone ->
                        agentViewModel.uploadAccountAvatar(bytes, mime, onDone)
                    },
                    onRemoveCustomAvatar = { onDone ->
                        agentViewModel.removeAccountCustomAvatar(onDone)
                    },
                    onLoadMemorySettings = {
                        agentViewModel.loadMemorySettings()
                    },
                    onSetMemoryEnabled = { enabled, consent, onDone ->
                        agentViewModel.setMemoryEnabledState(enabled, consent, onDone)
                    },
                    onSetMemoryIncognito = { incognito, onDone ->
                        agentViewModel.setMemoryIncognitoState(incognito, onDone)
                    },
                    onLoadMemorySummary = { refresh ->
                        agentViewModel.loadMemorySummary(refresh)
                    },
                    onLoadSavedMemories = { query ->
                        agentViewModel.loadSavedMemories(query)
                    },
                    onSaveMemoryItem = { content, category, onDone ->
                        agentViewModel.saveMemory(content, category, onDone)
                    },
                    onUpdateMemoryItem = { id, content, category, onDone ->
                        agentViewModel.updateMemory(id, content, category, onDone)
                    },
                    onDeleteMemoryItem = { id, onDone ->
                        agentViewModel.deleteMemory(id, onDone)
                    },
                    onDeleteAllMemories = { onDone ->
                        agentViewModel.deleteAllMemories(onDone)
                    },
                    onExportMemories = { onDone ->
                        agentViewModel.exportMemories(onDone)
                    },
                    onSignOutConfirmed = {
                        agentViewModel.signOutSession()
                        navController.navigate(NavRoutes.ONBOARDING) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onDeleteAccountConfirmed = { confirmEmail, onDone ->
                        agentViewModel.deleteUserAccount(confirmEmail) { res ->
                            onDone(res)
                            if (res.isSuccess) {
                                navController.navigate(NavRoutes.ONBOARDING) {
                                    popUpTo(0) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    },
                    onNavigateTo = { route -> navigateToRoute(route) },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.HISTORY) {
                HistoryScreen(
                    historyList = historyList,
                    totalHistoryCount = totalHistoryCount,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { query -> mainViewModel.setSearchQuery(query) },
                    onToggleFavorite = { id, isFav -> mainViewModel.toggleHistoryFavorite(id, isFav) },
                    onDeleteHistoryItem = { id -> mainViewModel.deleteHistoryItem(id) },
                    onRestoreHistoryItem = { item -> mainViewModel.restoreHistoryItem(item) },
                    onRepeatHistoryItem = { item ->
                        val route = mainViewModel.prepareRepeatHistory(item)
                        navigateToRoute(route)
                    },
                    onSaveHistoryItem = { item ->
                        mainViewModel.saveCalculation(
                            title = item.calculatorTitle,
                            calculatorId = item.calculatorType,
                            calculatorTitle = item.calculatorTitle,
                            inputState = item.inputState,
                            inputsSummary = item.inputsJson,
                            resultState = item.resultJson,
                            resultSummary = item.resultSummary,
                            currencyContext = currencySymbol
                        )
                    },
                    onDeleteBatchHistory = { ids -> mainViewModel.deleteHistoryItems(ids) },
                    onClearAll = { mainViewModel.clearAllHistory() },
                    onBackClick = { navController.popBackStack() },
                    onNavigateTo = navigateToRoute
                )
            }

            composable(NavRoutes.MY_CALCULATIONS) {
                MyCalculationsScreen(
                    savedList = savedCalculationsList,
                    searchQuery = savedSearchQuery,
                    onSearchQueryChange = { query -> mainViewModel.setSavedSearchQuery(query) },
                    onNavigateToDetail = { id ->
                        navigateToRoute(NavRoutes.savedCalculationDetailRoute(id))
                    },
                    onNavigateToCalculate = {
                        navigateToRoute(NavRoutes.CALCULATE)
                    },
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }

            composable(
                route = NavRoutes.SAVED_CALCULATION_DETAIL,
                arguments = listOf(
                    androidx.navigation.navArgument("calculationId") {
                        type = androidx.navigation.NavType.LongType
                    }
                )
            ) { backStackEntry ->
                val calcId = backStackEntry.arguments?.getLong("calculationId") ?: 0L
                SavedCalculationDetailScreen(
                    calculationId = calcId,
                    viewModel = mainViewModel,
                    onNavigateToCalculator = { calcRoute ->
                        navigateToRoute(calcRoute)
                    },
                    onNavigateToCreatePlan = { cId ->
                        navigateToRoute(NavRoutes.createPlanRoute(cId))
                    },
                    onNavigateToPlanDetail = { pId ->
                        navigateToRoute(NavRoutes.planDetailRoute(pId))
                    },
                    onNavigateToSchedule = { cId ->
                        navigateToRoute(NavRoutes.createScheduleRoute(calcId = cId))
                    },
                    onNavigateToScheduleDetail = { schedId ->
                        navigateToRoute(NavRoutes.scheduleDetailRoute(schedId))
                    },
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }

            composable(NavRoutes.LEARN) {
                LearnScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.SETTINGS) {
                SettingsScreen(
                    themeMode = themeMode,
                    defaultCurrency = defaultCurrency,
                    selectedTaxCountry = selectedTaxCountry,
                    appLanguage = appLanguage,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    showWorkedExamples = showWorkedExamples,
                    showRecommendations = showRecommendations,
                    rememberLastInputs = rememberLastInputs,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    analyticsEnabled = analyticsEnabled,
                    crashlyticsEnabled = crashlyticsEnabled,
                    autoRefreshRates = autoRefreshRates,
                    historyList = historyList,
                    agentSessionState = agentSessionState,
                    onSignInWithSupabase = { email, password, onDone ->
                        agentViewModel.signInWithSupabase(email, password, onDone)
                    },
                    onSignUpWithSupabase = { email, password, onDone ->
                        agentViewModel.signUpWithSupabase(email, password, onDone)
                    },
                    onSignOutSession = {
                        agentViewModel.signOutSession()
                    },
                    onSetThemeMode = { mode -> mainViewModel.setThemeMode(mode) },
                    onSetDefaultCurrency = { curr -> mainViewModel.setDefaultCurrency(curr) },
                    onSetTaxCountry = { country -> mainViewModel.setTaxCountry(country) },
                    onSetAppLanguage = { lang -> mainViewModel.setAppLanguage(lang) },
                    onSetNumberFormat = { fmt -> mainViewModel.setNumberFormat(fmt) },
                    onSetAutoSaveCalculations = { enabled -> mainViewModel.setAutoSaveCalculations(enabled) },
                    onSetShowWorkedExamples = { enabled -> mainViewModel.setShowWorkedExamples(enabled) },
                    onSetShowRecommendations = { enabled -> mainViewModel.setShowRecommendations(enabled) },
                    onSetRememberLastInputs = { enabled -> mainViewModel.setRememberLastInputs(enabled) },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onSetLiveResultPreview = { enabled -> mainViewModel.setLiveResultPreview(enabled) },
                    onSetAnalyticsEnabled = { enabled -> mainViewModel.setAnalyticsEnabled(enabled) },
                    onSetCrashlyticsEnabled = { enabled -> mainViewModel.setCrashlyticsEnabled(enabled) },
                    onSetAutoRefreshRates = { enabled -> mainViewModel.setAutoRefreshRates(enabled) },
                    onClearHistory = { mainViewModel.clearAllHistory() },
                    onBackClick = { navController.popBackStack() },
                    onNavigateTo = { route -> navigateToRoute(route) }
                )
            }

            composable(NavRoutes.WIDGET_MANAGER) {
                com.example.ui.screens.WidgetManagerScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToRoute = { route -> navigateToRoute(route) }
                )
            }

            // Phase 1 Calculators
            composable(NavRoutes.CALC_TAX) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("TAX") }
                TaxCalculatorScreen(
                    initialCountry = selectedTaxCountry,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onSelectTaxCountry = { country -> mainViewModel.setTaxCountry(country) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "TAX",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("TAX", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "TAX",
                            calculatorTitle = "Tax Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // TaxCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_CURRENCY) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("CURRENCY") }
                CurrencyConverterScreen(
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    defaultCurrency = defaultCurrency,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    autoRefreshRates = autoRefreshRates,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "CURRENCY",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("CURRENCY", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "CURRENCY",
                            calculatorTitle = "Currency Converter",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // CurrencyConverterScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_SALARY) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("SALARY") }
                SalaryCalculatorScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "SALARY",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("SALARY", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "SALARY",
                            calculatorTitle = "Salary Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // SalaryCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_COMPOUND) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("COMPOUND") }
                CompoundInterestScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "COMPOUND",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("COMPOUND", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "COMPOUND",
                            calculatorTitle = "Compound Interest Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // CompoundInterestScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            // Phase 2 Calculators
            composable(NavRoutes.CALC_MORTGAGE) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("MORTGAGE") }
                MortgageCalculatorScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "MORTGAGE",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("MORTGAGE", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "MORTGAGE",
                            calculatorTitle = "Mortgage Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // MortgageCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_LOAN) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("LOAN") }
                BusinessLoanScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "LOAN",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("LOAN", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "LOAN",
                            calculatorTitle = "Business Loan Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // BusinessLoanScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_MARGIN) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("MARGIN") }
                ProfitMarginScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "MARGIN",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("MARGIN", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "MARGIN",
                            calculatorTitle = "Profit Margin Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // ProfitMarginScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_ROI) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("ROI") }
                RoiCalculatorScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "ROI",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("ROI", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "ROI",
                            calculatorTitle = "ROI Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // RoiCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_BREAKEVEN) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("BREAKEVEN") }
                BreakEvenScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "BREAKEVEN",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("BREAKEVEN", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "BREAKEVEN",
                            calculatorTitle = "Break-Even Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // BreakEvenScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_DISCOUNT) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("DISCOUNT") }
                DiscountCalculatorScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "DISCOUNT",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("DISCOUNT", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "DISCOUNT",
                            calculatorTitle = "Discount Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // DiscountCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            composable(NavRoutes.CALC_PERCENTAGE) {
                LaunchedEffect(Unit) { com.example.telemetry.DexAnalytics.logCalculatorOpen("PERCENTAGE") }
                PercentageCalculatorScreen(
                    currencySymbol = currencySymbol,
                    numberFormat = numberFormat,
                    autoSaveCalculations = autoSaveCalculations,
                    useDexNumericPad = useDexNumericPad,
                    liveResultPreview = liveResultPreview,
                    restoredState = restoredCalculationState,
                    onClearRestoredState = { mainViewModel.clearRestoredCalculationState() },
                    onSetUseDexNumericPad = { enabled -> mainViewModel.setUseDexNumericPad(enabled) },
                    onBackClick = { navController.popBackStack() },
                    onPerformCalculation = { res, signature, inputsSummary, onIdGenerated ->
                        val summary = "${com.example.util.LocaleHelper.translateDynamic(context, res.primaryLabel)}: ${res.primaryResult}"
                        val isNew = mainViewModel.processCalculation(
                            calculatorType = "PERCENTAGE",
                            calculatorTitle = com.example.util.LocaleHelper.translateDynamic(context, res.title),
                            inputSignature = signature,
                            inputsSummary = inputsSummary,
                            resultSummary = summary,
                            resultJson = res.primaryResult,
                            onRecordIdReady = onIdGenerated
                        )
                        if (isNew) {
                            handleCalculationCompleted("PERCENTAGE", summary)
                        }
                    },
                    onToggleFavorite = { id, fav -> mainViewModel.setHistoryFavorite(id, fav) },
                    onSaveCalculation = { title, inputState, inputsSummary, resultState, resultSummary ->
                        mainViewModel.saveCalculation(
                            title = title,
                            calculatorId = "PERCENTAGE",
                            calculatorTitle = "Percentage Calculator",
                            inputState = inputState,
                            inputsSummary = inputsSummary,
                            resultState = resultState,
                            resultSummary = resultSummary,
                            currencyContext = currencySymbol,
                            onSaved = {
                                // PercentageCalculatorScreen displays its native top pill toast
                            }
                        )
                    }
                )
            }

            // Support & Feedback System
            composable(NavRoutes.FEEDBACK) {
                SendFeedbackScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.CALCULATOR_REQUEST) {
                CalculatorRequestScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.HELP_CENTER) {
                HelpCenterScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToArticle = { articleId ->
                        navigateToRoute(NavRoutes.helpArticleRoute(articleId))
                    },
                    onNavigateToRoute = { route ->
                        navigateToRoute(route)
                    }
                )
            }

            composable(NavRoutes.HELP_ARTICLE) { backStackEntry ->
                val articleId = backStackEntry.arguments?.getString("articleId") ?: ""
                HelpArticleScreen(
                    articleId = articleId,
                    onBackClick = { navController.popBackStack() },
                    onNavigateToRoute = { route ->
                        navigateToRoute(route)
                    }
                )
            }

            // Full-Screen DexCalc AI Agent Screen
            composable(NavRoutes.AI_AGENT) {
                LaunchedEffect(Unit) {
                    agentViewModel.checkBackendHealth()
                    agentViewModel.onAppForegrounded()
                }
                val agentAccountProfile by agentViewModel.accountProfile.collectAsStateWithLifecycle()
                com.example.agent.ui.DexCalcAgentScreen(
                    userName = com.example.agent.ui.AgentHomeCopy.firstName(
                        preferredName = agentAccountProfile?.preferredName,
                        displayName = agentAccountProfile?.displayName?.takeIf { it.isNotBlank() }
                            ?: (agentSessionState as? com.example.agent.auth.AgentAuthSessionState.AuthenticatedUser)?.displayName
                    ),
                    state = agentState,
                    sessionState = agentSessionState,
                    backendHealth = agentBackendHealth,
                    currentRoute = currentRoute,
                    onBackClick = { navController.popBackStack() },
                    onSendPrompt = { prompt, attachments ->
                        agentViewModel.sendPrompt(prompt, currentRoute, attachments)
                    },
                    onRetry = {
                        agentViewModel.retryLastAction()
                    },
                    onCancelRun = {
                        agentViewModel.cancelRun()
                    },
                    onStartNewConversation = {
                        agentViewModel.startNewConversation()
                    },
                    onSelectConversationThread = { convId ->
                        agentViewModel.loadConversationThread(convId)
                    },
                    onApproveRequest = { approvalId, approved ->
                        agentViewModel.approveOrRejectAction(approvalId, approved)
                    },
                    onExecuteToolRequest = { toolReq ->
                        agentViewModel.executeActionTool(toolReq)
                    },
                    onExecuteToolRequestWithResult = { toolReq, onResult ->
                        agentViewModel.executeActionTool(toolReq, onResult)
                    },
                    onUpdateDraftPrompt = { text ->
                        agentViewModel.updateDraftPrompt(text)
                    },
                    onAddDraftAttachment = { attachment ->
                        agentViewModel.addDraftAttachment(attachment, autoUpload = true)
                    },
                    onRemoveDraftAttachment = { attachmentId ->
                        agentViewModel.removeDraftAttachment(attachmentId)
                    },
                    onRetryDraftAttachmentUpload = { attachmentId ->
                        agentViewModel.retryDraftAttachmentUpload(attachmentId)
                    },
                    onLoadOlderMessages = {
                        agentViewModel.loadOlderMessages()
                    },
                    onRefreshAccountThreads = {
                        agentViewModel.syncAccountThreads()
                    },
                    onLoadMoreAccountThreads = {
                        agentViewModel.loadMoreAccountThreads()
                    },
                    onNavigateTo = { route ->
                        navigateToRoute(route)
                    },
                    onSignInWithSupabase = { email, password, onDone ->
                        agentViewModel.signInWithSupabase(email, password, onDone)
                    },
                    onSignUpWithSupabase = { email, password, onDone ->
                        agentViewModel.signUpWithSupabase(email, password, onDone)
                    },
                    onSignOutSession = {
                        agentViewModel.signOutSession()
                    },
                    onSetSessionToken = { token ->
                        agentViewModel.setAuthenticatedSession(
                            userId = "supabase_user",
                            email = null,
                            accessToken = token
                        )
                    },
                    artifactRepository = agentViewModel.agentRepository,
                    onLoadLibrary = { kind, query, reset ->
                        agentViewModel.loadLibrary(kind = kind, query = query, reset = reset)
                    },
                    onLoadMoreLibrary = {
                        agentViewModel.loadMoreLibrary()
                    },
                    onToggleLibrarySelection = { uploadId ->
                        agentViewModel.toggleLibrarySelection(uploadId)
                    },
                    onClearLibrarySelection = {
                        agentViewModel.clearLibrarySelection()
                    },
                    onAddSelectedLibraryItemsToDraft = {
                        agentViewModel.addSelectedLibraryItemsToDraft()
                    },
                    onResolveFreshLibraryUpload = { uploadId ->
                        agentViewModel.resolveFreshLibraryUpload(uploadId, forceRefresh = true)
                    },
                    onDownloadAttachmentForPreview = { attachment ->
                        agentViewModel.downloadAttachmentForPreview(attachment)
                    },
                    onSubmitMessageFeedback = { message, targetRating, onDone ->
                        agentViewModel.submitMessageFeedback(message, targetRating, onDone)
                    },
                    onRegenerateMessage = { message ->
                        agentViewModel.regenerateAssistantMessage(message, currentRoute)
                    },
                    onSearchThreads = { query ->
                        agentViewModel.searchThreads(query)
                    },
                    onSearchArchivedThreads = { query ->
                        agentViewModel.searchArchivedThreads(query)
                    },
                    onOpenArchivedView = {
                        agentViewModel.syncArchivedThreads()
                    },
                    onLoadMoreArchivedThreads = {
                        agentViewModel.loadMoreArchivedThreads()
                    },
                    onOpenProjectsView = {
                        agentViewModel.syncProjects()
                    },
                    onOpenProjectDetailView = { projectId ->
                        agentViewModel.syncProjectThreads(projectId)
                    },
                    onLoadMoreProjectThreads = { projectId ->
                        agentViewModel.loadMoreProjectThreads(projectId)
                    },
                    onRenameThread = { threadId, newTitle ->
                        agentViewModel.renameThread(threadId, newTitle)
                    },
                    onPinThread = { threadId, onResult ->
                        agentViewModel.pinThread(threadId, onResult)
                    },
                    onUnpinThread = { threadId, onResult ->
                        agentViewModel.unpinThread(threadId, onResult)
                    },
                    onArchiveThreads = { threadIds, onResult ->
                        agentViewModel.archiveThreads(threadIds, onResult)
                    },
                    onUnarchiveThreads = { threadIds, onResult ->
                        agentViewModel.unarchiveThreads(threadIds, onResult)
                    },
                    onMoveThreadsToProject = { threadIds, projectId, onResult ->
                        agentViewModel.moveThreadsToProject(threadIds, projectId, onResult)
                    },
                    onCreateProject = { name, threadIds, onResult ->
                        agentViewModel.createProject(name, threadIds, onResult)
                    },
                    onBuildShareText = { threadId ->
                        agentViewModel.buildShareableConversationText(threadId)
                    },
                    onDeleteThread = { threadId ->
                        agentViewModel.deleteThread(threadId)
                    },
                    onDeleteThreads = { threadIds ->
                        agentViewModel.deleteThreads(threadIds)
                    },
                    onDeleteThreadsWithResult = { threadIds, onResult ->
                        agentViewModel.deleteThreadsWithResult(threadIds, onResult)
                    },
                    onRenameArtifact = { artifactId, newTitle ->
                        agentViewModel.renameArtifact(artifactId, newTitle)
                    },
                    onDeleteArtifact = { artifactId ->
                        agentViewModel.deleteArtifact(artifactId)
                    },
                    onAskAiToChangeArtifact = { docRef ->
                        agentViewModel.attachDocumentReferenceToComposer(docRef)
                    }
                )
            }

            // Full-Screen Native Money Manager Module
            composable(NavRoutes.MONEY_MANAGER) {
                com.example.money.ui.MoneyManagerScreen(
                    viewModel = moneyViewModel,
                    revealOriginInRoot = moneyRevealOrigin,
                    defaultAppCurrency = defaultCurrency,
                    showSplashInitially = true,
                    onBackToDexCalc = { navController.popBackStack() }
                )
            }
        }

        // Global Search Sheet Modal
        if (showSearchSheet) {
            GlobalSearchSheet(
                historyList = historyList,
                onDismiss = { showSearchSheet = false },
                onNavigateTo = { route ->
                    showSearchSheet = false
                    navigateToRoute(route)
                }
            )
        }

        // Notification & Reminders Inbox Sheet
        if (showNotificationInbox) {
            NotificationInboxSheet(
                calendarAllItems = calendarAllItems,
                onDismiss = { showNotificationInbox = false },
                onNavigateTo = { route ->
                    showNotificationInbox = false
                    navigateToRoute(route)
                }
            )
        }
    }
}
