package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.agent.auth.AgentAuthSessionState
import com.example.data.currency.CurrencyRepository
import com.example.data.db.CalculationHistory
import com.example.data.tax.TaxEngine
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.navigation.NavRoutes
import com.example.telemetry.DexAnalytics
import com.example.telemetry.DexCrashlytics
import com.example.util.LocaleHelper
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val URL_PRIVACY_POLICY = "https://dex-calc.vercel.app/app/privacy"
private const val URL_TERMS_OF_SERVICE = "https://dex-calc.vercel.app/app/terms"
private const val URL_DATA_OVERVIEW = "https://dex-calc.vercel.app/app/data"

private sealed interface SettingsSheetType {
    data object CurrencyPicker : SettingsSheetType
    data object TaxCountryPicker : SettingsSheetType
    data object LanguagePicker : SettingsSheetType
    data object NumberFormatPicker : SettingsSheetType
    data object ReminderNotificationsPicker : SettingsSheetType
    data object PreciseRemindersPicker : SettingsSheetType
    data object ExportHistory : SettingsSheetType
    data object ClearHistoryConfirm : SettingsSheetType
    data class ExternalLinkConfirm(
        val label: String,
        val url: String
    ) : SettingsSheetType
}

@Composable
fun SettingsScreen(
    themeMode: String = "SYSTEM",
    defaultCurrency: String,
    selectedTaxCountry: String,
    appLanguage: String = "system",
    numberFormat: String = "1,234.56",
    autoSaveCalculations: Boolean = true,
    showWorkedExamples: Boolean = true,
    showRecommendations: Boolean = true,
    rememberLastInputs: Boolean = true,
    useDexNumericPad: Boolean = true,
    liveResultPreview: Boolean = false,
    analyticsEnabled: Boolean = true,
    crashlyticsEnabled: Boolean = true,
    autoRefreshRates: Boolean = true,
    historyList: List<CalculationHistory> = emptyList(),
    agentSessionState: AgentAuthSessionState = AgentAuthSessionState.Unauthenticated,
    onSignInWithSupabase: ((String, String, (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit) -> Unit)? = null,
    onSignUpWithSupabase: ((String, String, (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit) -> Unit)? = null,
    onSignOutSession: (() -> Unit)? = null,
    onSetThemeMode: (String) -> Unit = {},
    onSetDefaultCurrency: (String) -> Unit,
    onSetTaxCountry: (String) -> Unit,
    onSetAppLanguage: (String) -> Unit = {},
    onSetNumberFormat: (String) -> Unit = {},
    onSetAutoSaveCalculations: (Boolean) -> Unit = {},
    onSetShowWorkedExamples: (Boolean) -> Unit = {},
    onSetShowRecommendations: (Boolean) -> Unit = {},
    onSetRememberLastInputs: (Boolean) -> Unit = {},
    onSetUseDexNumericPad: (Boolean) -> Unit = {},
    onSetLiveResultPreview: (Boolean) -> Unit = {},
    onSetAnalyticsEnabled: (Boolean) -> Unit = {},
    onSetCrashlyticsEnabled: (Boolean) -> Unit = {},
    onSetAutoRefreshRates: (Boolean) -> Unit = {},
    onClearHistory: () -> Unit,
    onBackClick: () -> Unit,
    onNavigateTo: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()

    val appVersion = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "26.0"
        } catch (_: Exception) {
            "26.0"
        }
    }

    var activeSheet by remember { mutableStateOf<SettingsSheetType?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    // Hidden QA Diagnostics Dialog (7 taps on Version row)
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastTapTime by remember { mutableLongStateOf(0L) }
    var showDiagnosticDialog by remember { mutableStateOf(false) }

    // Reminder & Exact alarm runtime state
    val reminderScheduler = remember(context) { com.example.reminder.AndroidReminderScheduler(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkOsNotificationsGranted(): Boolean {
        val managerEnabled = try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Exception) {
            true
        }
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return managerEnabled && runtimeGranted
    }

    var reminderNotificationsOn by remember { mutableStateOf(checkOsNotificationsGranted()) }
    var preciseRemindersMode by remember {
        mutableStateOf(
            if (reminderScheduler.canScheduleExactAlarms()) "Exact" else "Standard"
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (checkOsNotificationsGranted()) {
                    // Refresh status when returning from Android settings
                    reminderNotificationsOn = true
                }
                if (reminderScheduler.canScheduleExactAlarms() && preciseRemindersMode == "Exact") {
                    preciseRemindersMode = "Exact"
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        reminderNotificationsOn = isGranted
        toastMessage = if (isGranted) "Reminder notifications enabled" else "Notification permission denied"
    }

    // SAF export launcher fallback
    var pendingExportFormat by remember { mutableStateOf("CSV") }
    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = if (pendingExportFormat == "CSV") {
                    buildExportCsv(historyList)
                } else {
                    buildExportJson(historyList)
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                DexAnalytics.logHistoryAction("export_$pendingExportFormat", historyList.size)
                toastMessage = "Exported ${historyList.size} items as $pendingExportFormat"
            } catch (e: Exception) {
                DexCrashlytics.recordException(e, "HistoryExportSaveFailed")
                toastMessage = "Export failed"
            }
        }
    }

    val currentLanguageOption = remember(appLanguage) {
        LocaleHelper.getLanguageByCode(appLanguage)
    }

    val taxDisplayValue = remember(selectedTaxCountry) {
        if (selectedTaxCountry.equals("Generic Mode", ignoreCase = true)) {
            "Generic"
        } else {
            selectedTaxCountry
        }
    }

    val numberFormatDisplayValue = remember(numberFormat) {
        if (numberFormat == "1 234.56") "1 234,56" else numberFormat
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
        ) {
            // Scrollable Settings Body (#setBody) gliding beneath the fading top bar
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = contentTopOffset,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = 52.dp
                    )
            ) {
                // Heading & Subtitle
                HtmlPageHeading(
                    title = "Settings",
                    subtitle = "Calculation, appearance and privacy.",
                    palette = palette
                )

                // B. Appearance section (.seg)
                HtmlSectionLabel(text = "Appearance", palette = palette)
                HtmlAppearanceSegmentedControl(
                    themeMode = themeMode,
                    palette = palette,
                    onSelectTheme = { newMode ->
                        onSetThemeMode(newMode)
                        DexAnalytics.logSettingChanged("theme_mode", newMode)
                    }
                )

                // C. Calculation section
                HtmlSectionLabel(text = "Calculation", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Default currency",
                        subtitle = "Used for multi-currency calculations",
                        icon = HtmlIconName.WALLET,
                        trailingValue = defaultCurrency,
                        showChevron = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "settings_default_currency_card",
                        onClick = { activeSheet = SettingsSheetType.CurrencyPicker }
                    )
                    HtmlCardRow(
                        title = "Tax country profile",
                        subtitle = "Sets default brackets and rules",
                        icon = HtmlIconName.GLOBE,
                        trailingValue = taxDisplayValue,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_tax_country_card",
                        onClick = { activeSheet = SettingsSheetType.TaxCountryPicker }
                    )
                    HtmlCardRow(
                        title = "Language",
                        subtitle = "Application interface language",
                        icon = HtmlIconName.TYPE,
                        trailingValue = currentLanguageOption.nativeName,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_language_card",
                        onClick = { activeSheet = SettingsSheetType.LanguagePicker }
                    )
                    HtmlCardRow(
                        title = "Number format",
                        subtitle = "Format for money and metrics",
                        icon = HtmlIconName.HASH,
                        trailingValue = numberFormatDisplayValue,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_number_format_card",
                        onClick = { activeSheet = SettingsSheetType.NumberFormatPicker }
                    )
                }

                // D. Behavior section
                HtmlSectionLabel(text = "Behavior", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Dex Numeric Pad",
                        subtitle = "Built-in keypad for financial input",
                        icon = HtmlIconName.PAD,
                        switchState = useDexNumericPad,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "switch_dex_numeric_pad",
                        onClick = {
                            val next = !useDexNumericPad
                            onSetUseDexNumericPad(next)
                            DexAnalytics.logSettingChanged("use_dex_numeric_pad", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Auto-save calculations",
                        subtitle = "Store results in history",
                        icon = HtmlIconName.BOOKMARK,
                        switchState = autoSaveCalculations,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_auto_save",
                        onClick = {
                            val next = !autoSaveCalculations
                            onSetAutoSaveCalculations(next)
                            DexAnalytics.logSettingChanged("auto_save_calculations", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Show worked examples",
                        subtitle = "Step-by-step breakdowns",
                        icon = HtmlIconName.LIST,
                        switchState = showWorkedExamples,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_worked_examples",
                        onClick = {
                            val next = !showWorkedExamples
                            onSetShowWorkedExamples(next)
                            DexAnalytics.logSettingChanged("show_worked_examples", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Show recommendations",
                        subtitle = "Smart financial tips and insights",
                        icon = HtmlIconName.BULB,
                        switchState = showRecommendations,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_recommendations",
                        onClick = {
                            val next = !showRecommendations
                            onSetShowRecommendations(next)
                            DexAnalytics.logSettingChanged("show_recommendations", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Remember last inputs",
                        subtitle = "Pre-fill from your previous session",
                        icon = HtmlIconName.UNDO,
                        switchState = rememberLastInputs,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_remember_inputs",
                        onClick = {
                            val next = !rememberLastInputs
                            onSetRememberLastInputs(next)
                            DexAnalytics.logSettingChanged("remember_last_inputs", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Live result preview",
                        subtitle = "Update results while you type",
                        icon = HtmlIconName.EYE,
                        switchState = liveResultPreview,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_live_preview",
                        onClick = {
                            val next = !liveResultPreview
                            onSetLiveResultPreview(next)
                            DexAnalytics.logSettingChanged("live_result_preview", next.toString())
                        }
                    )
                }

                // E. Upgrade section (.pro)
                HtmlSectionLabel(text = "Upgrade", palette = palette)
                HtmlDexCalcProCard(
                    palette = palette,
                    onUpgradeClick = {
                        DexAnalytics.logEvent("pro_early_access_clicked")
                        toastMessage = "Pro is coming soon. We’ll let you know."
                    }
                )

                // F. Reminders and widgets section
                HtmlSectionLabel(text = "Reminders and widgets", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Reminder notifications",
                        subtitle = "Notifications for scheduled tasks and dates",
                        icon = HtmlIconName.BELL,
                        trailingValue = if (reminderNotificationsOn) "On" else "Off",
                        showChevron = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "settings_reminder_notifications_row",
                        onClick = { activeSheet = SettingsSheetType.ReminderNotificationsPicker }
                    )
                    HtmlCardRow(
                        title = "Precise reminders",
                        subtitle = "Needs system access",
                        icon = HtmlIconName.CLOCK,
                        trailingValue = preciseRemindersMode,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_exact_alarm_row",
                        onClick = { activeSheet = SettingsSheetType.PreciseRemindersPicker }
                    )
                    HtmlCardRow(
                        title = "Notification settings",
                        subtitle = "Sound, vibration and channels in Android",
                        icon = HtmlIconName.SLIDERS,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_system_notifications_row",
                        onClick = {
                            openAndroidNotificationSettings(context) { fallbackMsg ->
                                toastMessage = fallbackMsg
                            }
                        }
                    )
                    HtmlCardRow(
                        title = "Widget Manager",
                        subtitle = "Add schedules and goals to your home screen",
                        icon = HtmlIconName.WIDGETS,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_widget_manager_row",
                        onClick = { onNavigateTo(NavRoutes.WIDGET_MANAGER) }
                    )
                }

                // G. Privacy and data section
                HtmlSectionLabel(text = "Privacy and data", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Data and Privacy Overview",
                        subtitle = "Calculations stay on this device",
                        icon = HtmlIconName.SHIELD,
                        showChevron = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "settings_data_privacy_overview",
                        onClick = {
                            activeSheet = SettingsSheetType.ExternalLinkConfirm(
                                label = "Data and Privacy Overview",
                                url = URL_DATA_OVERVIEW
                            )
                        }
                    )
                    HtmlCardRow(
                        title = "Anonymous analytics",
                        subtitle = "Help improve calculator precision",
                        icon = HtmlIconName.ACT,
                        switchState = analyticsEnabled,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_analytics_enabled",
                        onClick = {
                            val next = !analyticsEnabled
                            onSetAnalyticsEnabled(next)
                        }
                    )
                    HtmlCardRow(
                        title = "Crash reporting",
                        subtitle = "Send crash data so we can fix bugs",
                        icon = HtmlIconName.BUG,
                        switchState = crashlyticsEnabled,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_crashlytics_enabled",
                        onClick = {
                            val next = !crashlyticsEnabled
                            onSetCrashlyticsEnabled(next)
                        }
                    )
                    HtmlCardRow(
                        title = "Auto-refresh FX rates",
                        subtitle = "Update currency rates automatically",
                        icon = HtmlIconName.SYNC,
                        switchState = autoRefreshRates,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "switch_auto_refresh_rates",
                        onClick = {
                            val next = !autoRefreshRates
                            onSetAutoRefreshRates(next)
                            DexAnalytics.logSettingChanged("auto_refresh_rates", next.toString())
                        }
                    )
                    HtmlCardRow(
                        title = "Export calculation history",
                        subtitle = "Save as CSV or JSON",
                        icon = HtmlIconName.UP,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_export_history_card",
                        onClick = { activeSheet = SettingsSheetType.ExportHistory }
                    )
                    HtmlCardRow(
                        title = "Clear all history",
                        subtitle = "Permanently delete saved calculations",
                        icon = HtmlIconName.TRASH,
                        isDanger = true,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_clear_history_card",
                        onClick = { activeSheet = SettingsSheetType.ClearHistoryConfirm }
                    )
                }

                // H. Support section
                HtmlSectionLabel(text = "Support", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Rate on Google Play",
                        icon = HtmlIconName.STAR,
                        showExternalIcon = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "settings_rate_dexcalc",
                        onClick = {
                            openGooglePlayListing(context) { msg ->
                                toastMessage = msg
                            }
                        }
                    )
                    HtmlCardRow(
                        title = "Send direct suggestions",
                        icon = HtmlIconName.MAIL,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_send_feedback",
                        onClick = { onNavigateTo(NavRoutes.FEEDBACK) }
                    )
                    HtmlCardRow(
                        title = "Request a Calculator",
                        icon = HtmlIconName.PLUS,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_request_calculator",
                        onClick = { onNavigateTo(NavRoutes.CALCULATOR_REQUEST) }
                    )
                    HtmlCardRow(
                        title = "Frequently asked questions",
                        icon = HtmlIconName.HELP,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_faq",
                        onClick = { onNavigateTo(NavRoutes.HELP_CENTER) }
                    )
                }

                // I. About section
                HtmlSectionLabel(text = "About", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "DexCalc",
                        subtitle = "Precision financial engine for Android",
                        icon = HtmlIconName.CALC,
                        showChevron = false,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "settings_about_dexcalc_row"
                    )
                    HtmlCardRow(
                        title = "Version",
                        titleColor = palette.mu,
                        titleFontWeight = FontWeight.Medium,
                        trailingValue = appVersion,
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_version_row",
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTime > 2000L) {
                                versionTapCount = 1
                            } else {
                                versionTapCount++
                            }
                            lastTapTime = now
                            if (versionTapCount >= 7) {
                                versionTapCount = 0
                                showDiagnosticDialog = true
                            }
                        }
                    )
                    HtmlCardRow(
                        title = "Developed by",
                        titleColor = palette.mu,
                        titleFontWeight = FontWeight.Medium,
                        trailingValue = "Dex Labs",
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_developed_by_row"
                    )
                    HtmlCardRow(
                        title = "Privacy Policy",
                        icon = HtmlIconName.FILE,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_privacy_policy",
                        onClick = {
                            activeSheet = SettingsSheetType.ExternalLinkConfirm(
                                label = "Privacy Policy",
                                url = URL_PRIVACY_POLICY
                            )
                        }
                    )
                    HtmlCardRow(
                        title = "Terms of Service",
                        icon = HtmlIconName.FILE,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "settings_terms_of_service",
                        onClick = {
                            activeSheet = SettingsSheetType.ExternalLinkConfirm(
                                label = "Terms of Service",
                                url = URL_TERMS_OF_SERVICE
                            )
                        }
                    )
                }
            }

            // A. Reusable Fading Top Bar (.top) floating over scroll content
            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "settings_back_button",
                        onClick = onBackClick
                    )
                }
            )
        }

        // Bottom Sheet Overlays (.scrim + .sheet)
        val sheetSnapshot = activeSheet
        HtmlFloatingBottomSheet(
            visible = sheetSnapshot != null,
            palette = palette,
            onDismiss = { activeSheet = null }
        ) {
            when (val current = sheetSnapshot) {
                is SettingsSheetType.CurrencyPicker -> {
                    HtmlSheetHeader(
                        title = "Default currency",
                        subtitle = "Used for multi-currency calculations",
                        palette = palette
                    )
                    val priorityCodes = remember {
                        listOf("USD", "NGN", "EUR", "GBP", "CAD", "AUD", "INR", "ZAR")
                    }
                    val htmlNames = remember {
                        mapOf(
                            "USD" to "US Dollar",
                            "NGN" to "Nigerian Naira",
                            "EUR" to "Euro",
                            "GBP" to "British Pound",
                            "CAD" to "Canadian Dollar",
                            "AUD" to "Australian Dollar",
                            "INR" to "Indian Rupee",
                            "ZAR" to "South African Rand"
                        )
                    }
                    val orderedCurrencies = remember {
                        val priorityList = priorityCodes.mapNotNull { code ->
                            CurrencyRepository.SUPPORTED_CURRENCIES.find { it.code == code }
                        }
                        val remainingList = CurrencyRepository.SUPPORTED_CURRENCIES.filter {
                            it.code !in priorityCodes
                        }
                        priorityList + remainingList
                    }
                    orderedCurrencies.forEach { curr ->
                        val isSelected = curr.code.equals(defaultCurrency, ignoreCase = true)
                        val displayName = htmlNames[curr.code] ?: curr.name
                        HtmlSheetOptionRow(
                            title = curr.code,
                            subtitle = displayName,
                            selected = isSelected,
                            palette = palette,
                            testTag = "currency_option_${curr.code}",
                            onClick = {
                                onSetDefaultCurrency(curr.code)
                                DexAnalytics.logSettingChanged("default_currency", curr.code)
                                activeSheet = null
                            }
                        )
                    }
                }

                is SettingsSheetType.TaxCountryPicker -> {
                    HtmlSheetHeader(
                        title = "Tax country profile",
                        subtitle = "Sets default brackets and rules",
                        palette = palette
                    )
                    val taxOptions = remember {
                        listOf(
                            "United States" to "United States",
                            "United Kingdom" to "United Kingdom",
                            "Canada" to "Canada",
                            "Australia" to "Australia",
                            "Nigeria" to "Nigeria",
                            "Generic" to "Generic"
                        )
                    }
                    taxOptions.forEach { (displayLabel, storedValue) ->
                        val isSelected = selectedTaxCountry.equals(storedValue, ignoreCase = true) ||
                            (displayLabel == "Generic" && selectedTaxCountry.equals("Generic Mode", ignoreCase = true))
                        HtmlSheetOptionRow(
                            title = displayLabel,
                            selected = isSelected,
                            palette = palette,
                            testTag = "tax_country_option_$displayLabel",
                            onClick = {
                                onSetTaxCountry(storedValue)
                                DexAnalytics.logSettingChanged("tax_country", storedValue)
                                activeSheet = null
                            }
                        )
                    }
                }

                is SettingsSheetType.LanguagePicker -> {
                    HtmlSheetHeader(
                        title = "Language",
                        subtitle = "Application interface language",
                        palette = palette
                    )
                    LocaleHelper.SUPPORTED_LANGUAGES.forEach { lang ->
                        val isSelected = lang.code.equals(appLanguage, ignoreCase = true) ||
                            (appLanguage.isBlank() && lang.code == "system")
                        val subtitleText = if (lang.code == "system" || lang.code == "en") {
                            null
                        } else {
                            lang.englishName
                        }
                        HtmlSheetOptionRow(
                            title = lang.nativeName,
                            subtitle = subtitleText,
                            selected = isSelected,
                            palette = palette,
                            testTag = "language_option_${lang.code}",
                            onClick = {
                                onSetAppLanguage(lang.code)
                                DexAnalytics.logSettingChanged("app_language", lang.code)
                                activeSheet = null
                            }
                        )
                    }
                }

                is SettingsSheetType.NumberFormatPicker -> {
                    HtmlSheetHeader(
                        title = "Number format",
                        subtitle = "How money and metrics are written",
                        palette = palette
                    )
                    val formats = remember {
                        listOf("1,234.56", "1.234,56", "1 234,56")
                    }
                    formats.forEach { fmt ->
                        val isSelected = numberFormatDisplayValue == fmt
                        HtmlSheetOptionRow(
                            title = fmt,
                            selected = isSelected,
                            palette = palette,
                            testTag = "number_format_option_$fmt",
                            onClick = {
                                onSetNumberFormat(fmt)
                                DexAnalytics.logSettingChanged("number_format", fmt)
                                activeSheet = null
                            }
                        )
                    }
                }

                is SettingsSheetType.ReminderNotificationsPicker -> {
                    HtmlSheetHeader(
                        title = "Reminder notifications",
                        subtitle = "Alerts for scheduled tasks and dates",
                        palette = palette
                    )
                    val options = listOf("Off" to false, "On" to true)
                    options.forEach { (label, targetOn) ->
                        val isSelected = reminderNotificationsOn == targetOn
                        HtmlSheetOptionRow(
                            title = label,
                            selected = isSelected,
                            palette = palette,
                            testTag = "reminder_notifications_option_$label",
                            onClick = {
                                activeSheet = null
                                if (targetOn) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        reminderNotificationsOn = true
                                    }
                                } else {
                                    reminderNotificationsOn = false
                                }
                            }
                        )
                    }
                }

                is SettingsSheetType.PreciseRemindersPicker -> {
                    HtmlSheetHeader(
                        title = "Precise reminders",
                        subtitle = "Exact timing needs system access",
                        palette = palette
                    )
                    val options = listOf(
                        "Standard" to "Within a few minutes",
                        "Exact" to "Needs alarm permission"
                    )
                    options.forEach { (mode, desc) ->
                        val isSelected = preciseRemindersMode == mode
                        HtmlSheetOptionRow(
                            title = mode,
                            subtitle = desc,
                            selected = isSelected,
                            palette = palette,
                            testTag = "precise_reminders_option_$mode",
                            onClick = {
                                activeSheet = null
                                preciseRemindersMode = mode
                                if (mode == "Exact" && !reminderScheduler.canScheduleExactAlarms()) {
                                    openExactAlarmPermissionSettings(context)
                                }
                            }
                        )
                    }
                }

                is SettingsSheetType.ExportHistory -> {
                    HtmlSheetHeader(
                        title = "Export history",
                        subtitle = "Choose a format for your saved calculations.",
                        palette = palette
                    )
                    HtmlSheetOptionRow(
                        title = "CSV",
                        subtitle = "Opens in any spreadsheet",
                        palette = palette,
                        testTag = "export_format_csv",
                        onClick = {
                            activeSheet = null
                            toastMessage = "Exporting as CSV"
                            if (historyList.isNotEmpty()) {
                                val csv = buildExportCsv(historyList)
                                val shared = shareExportContent(context, csv, "CSV")
                                if (shared) {
                                    DexAnalytics.logHistoryAction("export_csv", historyList.size)
                                } else {
                                    pendingExportFormat = "CSV"
                                    val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                    try {
                                        saveDocumentLauncher.launch("DexCalc_History_$ts.csv")
                                    } catch (_: Exception) {}
                                }
                            }
                        }
                    )
                    HtmlSheetOptionRow(
                        title = "JSON",
                        subtitle = "For developers and backups",
                        palette = palette,
                        testTag = "export_format_json",
                        onClick = {
                            activeSheet = null
                            toastMessage = "Exporting as JSON"
                            if (historyList.isNotEmpty()) {
                                val json = buildExportJson(historyList)
                                val shared = shareExportContent(context, json, "JSON")
                                if (shared) {
                                    DexAnalytics.logHistoryAction("export_json", historyList.size)
                                } else {
                                    pendingExportFormat = "JSON"
                                    val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                    try {
                                        saveDocumentLauncher.launch("DexCalc_History_$ts.json")
                                    } catch (_: Exception) {}
                                }
                            }
                        }
                    )
                    HtmlSheetOptionRow(
                        title = "PDF",
                        subtitle = "Report layout",
                        pillText = "Pro",
                        palette = palette,
                        testTag = "export_format_pdf",
                        onClick = {
                            activeSheet = null
                            toastMessage = "Exporting as PDF… Pro only"
                        }
                    )
                }

                is SettingsSheetType.ClearHistoryConfirm -> {
                    HtmlSheetHeader(
                        title = "Clear all history?",
                        subtitle = "This permanently deletes every saved calculation on this device. It can’t be undone.",
                        palette = palette
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "cancel_clear_history_btn",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = "Clear history",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "confirm_clear_history_btn",
                            onClick = {
                                onClearHistory()
                                DexAnalytics.logHistoryAction("clear_all", historyList.size)
                                activeSheet = null
                                toastMessage = "History cleared"
                            }
                        )
                    }
                }

                is SettingsSheetType.ExternalLinkConfirm -> {
                    HtmlSheetHeader(
                        title = "Leaving DexCalc",
                        subtitle = "${current.label} opens in your browser. You’ll leave the app, and your calculations stay as they are.",
                        palette = palette
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "leaving_dexcalc_cancel_btn",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = "Continue",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "leaving_dexcalc_continue_btn",
                            onClick = {
                                val targetUrl = current.url
                                activeSheet = null
                                launchExternalUrl(context, targetUrl) { err ->
                                    toastMessage = err
                                }
                            }
                        )
                    }
                }

                null -> Unit
            }
        }

        // Top Toast Overlay (.toast)
        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }

    // Hidden 7-tap QA Diagnostics Dialog
    if (showDiagnosticDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticDialog = false },
            containerColor = palette.s1,
            titleContentColor = palette.tx,
            textContentColor = palette.mu,
            title = {
                Text(
                    text = "DexCalc QA Diagnostics",
                    fontFamily = MoreSettingsInterFont,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Version: $appVersion", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Text("Analytics Collection: ${if (analyticsEnabled) "ENABLED" else "DISABLED"}", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Text("Crashlytics Collection: ${if (crashlyticsEnabled) "ENABLED" else "DISABLED"}", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Text("Active Language: $appLanguage", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Text("Tax Country: $selectedTaxCountry", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Text("Default Currency: $defaultCurrency", fontFamily = MoreSettingsInterFont, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            DexAnalytics.logEvent("qa_diagnostic_ping")
                            toastMessage = "Diagnostic event logged"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.tx,
                            contentColor = palette.bg
                        )
                    ) {
                        Text("Send Test Analytics Event", fontFamily = MoreSettingsInterFont)
                    }
                    Button(
                        onClick = {
                            DexCrashlytics.recordException(
                                RuntimeException("DexCalc Non-Fatal Diagnostic Test Exception"),
                                "QA_Diagnostic_Menu_Trigger"
                            )
                            toastMessage = "Non-fatal exception recorded"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.s2,
                            contentColor = palette.tx
                        )
                    ) {
                        Text("Record Test Non-Fatal Exception", fontFamily = MoreSettingsInterFont)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnosticDialog = false }) {
                    Text("Close", color = palette.tx, fontFamily = MoreSettingsInterFont, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/**
 * Appearance Segmented Control matching:
 * `.seg { display: flex; background: var(--s1); border-radius: 30px; padding: 4px; height: 56px }`
 * `.seg button { flex: 1; border-radius: 26px; font-size: 15px; font-weight: 600; color: var(--mu); text-align: center }`
 * `.seg button.on { background: var(--tx); color: var(--bg) }`
 */
@Composable
private fun HtmlAppearanceSegmentedControl(
    themeMode: String,
    palette: MoreSettingsPalette,
    onSelectTheme: (String) -> Unit
) {
    val options = remember {
        listOf(
            "SYSTEM" to "System",
            "DARK" to "Dark",
            "LIGHT" to "Light"
        )
    }
    val normalizedTheme = when (themeMode.uppercase(Locale.US)) {
        "DARK" -> "DARK"
        "LIGHT" -> "LIGHT"
        else -> "SYSTEM"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(palette.s1)
            .padding(4.dp)
            .testTag("settings_appearance_segmented"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val isSelected = normalizedTheme == key
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) palette.tx else Color.Transparent,
                animationSpec = tween(durationMillis = 200),
                label = "segBg_$key"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.bg else palette.mu,
                animationSpec = tween(durationMillis = 200),
                label = "segTx_$key"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(26.dp))
                    .background(bgColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectTheme(key) }
                    )
                    .testTag("theme_segment_${key.lowercase(Locale.US)}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor
                    )
                )
            }
        }
    }
}

/**
 * Upgrade card matching `.pro` in `DexCalc · More and Settings.html`:
 * `.pro { background: var(--tx); color: var(--bg); border-radius: 28px; padding: 20px }`
 * `.pro h3 { margin: 0; font-size: 20px; font-weight: 700; letter-spacing: -.02em }`
 * `.pro p { margin: 4px 0 0; font-size: 14px; color: #55555a }`
 * `.pill { font-size: 12px; font-weight: 600; background: #e4e4e6; color: #55555a; border-radius: 20px; padding: 5px 10px }`
 * `.feat { display: grid; grid-template-columns: 1fr 1fr; gap: 12px 10px; margin: 18px 0 20px }`
 * `.feat div { display: flex; gap: 9px; align-items: center; font-size: 13.5px; font-weight: 500; line-height: 1.3 }`
 * `.feat span { width: 20px; height: 20px; border-radius: 10px; background: var(--bg); color: var(--g) }`
 * `.feat .i { width: 12px; height: 12px; stroke-width: 3 }`
 */
@Composable
private fun HtmlDexCalcProCard(
    palette: MoreSettingsPalette,
    onUpgradeClick: () -> Unit
) {
    val features = remember {
        listOf(
            "100% ad-free" to "Unlimited history",
            "PDF and CSV export" to "Custom tax brackets",
            "Multi-scenario compare" to "Priority support"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.proCardBg)
            .padding(20.dp)
            .testTag("settings_pro_upgrade_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DexCalc Pro",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = palette.proCardText
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Professional toolkit for finance and business.",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.proCardSubtext
                    )
                )
            }
            HtmlPillBadge(
                text = "Early access",
                backgroundColor = palette.proPillBg,
                textColor = palette.proPillText
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            features.forEach { (leftFeature, rightFeature) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HtmlProFeatureCell(
                        text = leftFeature,
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    HtmlProFeatureCell(
                        text = rightFeature,
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        HtmlActionButton(
            text = "Upgrade to Pro · Early Access",
            variant = HtmlButtonVariant.DARK,
            palette = palette,
            testTag = "settings_pro_upgrade_button",
            onClick = onUpgradeClick
        )
    }
}

@Composable
private fun HtmlProFeatureCell(
    text: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(palette.proCheckCircleBg),
            contentAlignment = Alignment.Center
        ) {
            HtmlIcon(
                name = HtmlIconName.CHECK,
                tint = palette.green,
                size = 12.dp,
                strokeWidthFactor = 3.0f
            )
        }
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.5.sp,
                lineHeight = 17.55.sp,
                fontWeight = FontWeight.Medium,
                color = palette.proCardText
            )
        )
    }
}

private fun openAndroidNotificationSettings(
    context: Context,
    onFallbackMessage: (String) -> Unit
) {
    try {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            onFallbackMessage("Opens Android settings")
        }
    }
}

private fun openExactAlarmPermissionSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {}
        }
    }
}

private fun openGooglePlayListing(
    context: Context,
    onMessage: (String) -> Unit
) {
    val pkg = context.packageName
    val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(marketIntent)
    } catch (_: Exception) {
        try {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
        } catch (_: Exception) {
            onMessage("Opens Google Play")
        }
    }
}

private fun launchExternalUrl(
    context: Context,
    url: String,
    onError: (String) -> Unit
) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        onError("No browser found to open link")
    }
}

private fun buildExportCsv(historyList: List<CalculationHistory>): String {
    val sb = StringBuilder()
    sb.append("ID,Calculator Type,Calculator Title,Inputs Summary,Result Summary,Favorite,Timestamp\n")
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    for (item in historyList) {
        fun esc(s: String): String = "\"${s.replace("\"", "\"\"")}\""
        val dateStr = sdf.format(Date(item.timestamp))
        sb.append(
            "${item.id},${esc(item.calculatorType)},${esc(item.calculatorTitle)},${esc(item.inputsJson)},${esc(item.resultSummary)},${item.isFavorite},${esc(dateStr)}\n"
        )
    }
    return sb.toString()
}

private fun buildExportJson(historyList: List<CalculationHistory>): String {
    val root = JSONObject()
    root.put("app", "DexCalc")
    root.put("exportedAt", System.currentTimeMillis())
    root.put("totalCount", historyList.size)
    val arr = JSONArray()
    for (item in historyList) {
        val obj = JSONObject()
        obj.put("id", item.id)
        obj.put("calculatorType", item.calculatorType)
        obj.put("calculatorTitle", item.calculatorTitle)
        obj.put("inputsSummary", item.inputsJson)
        obj.put("resultSummary", item.resultSummary)
        obj.put("resultValue", item.resultJson)
        obj.put("isFavorite", item.isFavorite)
        obj.put("timestamp", item.timestamp)
        arr.put(obj)
    }
    root.put("history", arr)
    return root.toString(2)
}

private fun shareExportContent(context: Context, content: String, format: String): Boolean {
    return try {
        val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val ext = if (format == "CSV") "csv" else "json"
        val mime = if (format == "CSV") "text/csv" else "application/json"
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "DexCalc_History_$ts.$ext")
        file.writeText(content, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "DexCalc Calculation History ($format)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Export Calculation History").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "DexCalc Calculation History ($format)")
                putExtra(Intent.EXTRA_TEXT, content)
            }
            val chooser = Intent.createChooser(sendIntent, "Share Calculation History").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
