package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.calendar.*
import com.example.data.db.ScheduleType
import com.example.telemetry.DexAnalytics
import com.example.ui.components.*
import com.example.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateScheduleScreen(
    initialType: ScheduleType = ScheduleType.TASK,
    initialDateMillis: Long? = null,
    initialHour: Int? = null,
    initialMinute: Int? = null,
    initialPlanId: Long? = null,
    initialCalculationId: Long? = null,
    viewModel: MainViewModel,
    onScheduleCreated: (Long) -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()
    val scrollState = rememberScrollState()

    val activePlans by viewModel.activePlans.collectAsStateWithLifecycle()
    val savedCalculations by viewModel.savedCalculationsList.collectAsStateWithLifecycle()

    var title by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(initialType) }

    val defaultStartHour = remember(initialHour) {
        initialHour?.takeIf { it in 0..23 } ?: run {
            val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (nowHour < 23) nowHour + 1 else 23
        }
    }
    val defaultStartMinute = remember(initialHour, initialMinute) {
        initialMinute?.takeIf { it in 0..59 } ?: run {
            val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (initialHour == null && nowHour == 23) 55 else 0
        }
    }
    val defaultCal = remember(initialDateMillis) {
        Calendar.getInstance().apply {
            if (initialDateMillis != null && initialDateMillis > 0L) {
                timeInMillis = initialDateMillis
            }
        }
    }
    var selectedDateCal by remember { mutableStateOf(defaultCal) }
    var startHour by remember { mutableIntStateOf(defaultStartHour) }
    var startMinute by remember { mutableIntStateOf(defaultStartMinute) }
    var endHour by remember { mutableIntStateOf((defaultStartHour + 1).coerceAtMost(23)) }
    var endMinute by remember { mutableIntStateOf(defaultStartMinute) }
    var allDay by remember { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var showRecurrenceSheet by remember { mutableStateOf(false) }
    var showCustomRecurrenceSheet by remember { mutableStateOf(false) }
    var showPlanSheet by remember { mutableStateOf(false) }
    var showCalcSheet by remember { mutableStateOf(false) }
    var showReminderSheet by remember { mutableStateOf(false) }
    var showNotificationPermissionSheet by remember { mutableStateOf(false) }

    val registryOwner = LocalActivityResultRegistryOwner.current
    val notificationPermissionLauncher = if (registryOwner != null) {
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val activity = context.findActivity()
                val shouldShowRationale = activity?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        it,
                        Manifest.permission.POST_NOTIFICATIONS
                    )
                } ?: false
                if (!shouldShowRationale) {
                    openAppNotificationSettings(context)
                }
            }
        }
    } else null

    var reminderOffsetMinutes by remember {
        mutableStateOf<Int?>(if (initialType == ScheduleType.REMINDER) 0 else null)
    }

    var recurrenceRuleString by remember { mutableStateOf("NONE") }
    var customRule by remember {
        mutableStateOf(CustomRecurrenceRule.defaultForDate(selectedDateCal.timeInMillis))
    }

    var linkedPlanId by remember { mutableStateOf(initialPlanId) }
    var linkedSavedCalcId by remember { mutableStateOf(initialCalculationId) }

    var amountText by remember { mutableStateOf("") }
    var currencyCode by remember { mutableStateOf("$") }
    var categoryText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf<String?>(null) }

    val dateFormat = remember { SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    LaunchedEffect(initialCalculationId) {
        if (initialCalculationId != null && title.isBlank()) {
            val calc = savedCalculations.find { it.id == initialCalculationId }
            if (calc != null) {
                title = "Review ${calc.title}"
            }
        }
    }

    val submitSchedule = {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) {
            titleError = "Give this entry a title before saving."
        } else {
            val startMillis = Calendar.getInstance().apply {
                timeInMillis = selectedDateCal.timeInMillis
                if (allDay) {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                } else {
                    set(Calendar.HOUR_OF_DAY, startHour)
                    set(Calendar.MINUTE, startMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }.timeInMillis

            val endMillis = if (selectedType == ScheduleType.EVENT && !allDay) {
                Calendar.getInstance().apply {
                    timeInMillis = selectedDateCal.timeInMillis
                    set(Calendar.HOUR_OF_DAY, endHour)
                    set(Calendar.MINUTE, endMinute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            } else null

            val parsedAmount = amountText.toDoubleOrNull()

            viewModel.createScheduleEntry(
                type = selectedType,
                title = trimmedTitle,
                description = description.trim(),
                startAt = startMillis,
                endAt = endMillis,
                allDay = allDay,
                recurrence = recurrenceRuleString,
                linkedPlanId = linkedPlanId,
                linkedSavedCalculationId = linkedSavedCalcId,
                amount = parsedAmount,
                currencyCode = currencyCode.ifBlank { "$" },
                category = categoryText.trim().ifBlank { null },
                reminderOffsetMinutes = reminderOffsetMinutes,
                onCreated = { newId -> onScheduleCreated(newId) }
            )
        }
    }

    val topOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = topOffset,
                    bottom = 36.dp
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Page Heading
            HtmlStaggeredBlock(delayMillis = 0) {
                HtmlPageHeading(
                    title = "New schedule",
                    subtitle = "Set a deadline, payment reminder or plan milestone.",
                    palette = palette,
                    modifier = Modifier.testTag("create_schedule_header")
                )
            }

            // 2. Title Input Card
            HtmlStaggeredBlock(delayMillis = 50) {
                DexSurfaceCard(
                    palette = palette,
                    padding = 18.dp,
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    DexLabeledInput(
                        value = title,
                        onValueChange = {
                            if (it.length <= 100) {
                                title = it
                                if (titleError != null && it.isNotBlank()) titleError = null
                            }
                        },
                        label = "Title",
                        placeholder = when (selectedType) {
                            ScheduleType.TASK -> "e.g., Gather tax documents"
                            ScheduleType.REMINDER -> "e.g., Review investment portfolio"
                            ScheduleType.EVENT -> "e.g., Financial advisory meeting"
                            ScheduleType.FINANCIAL_DATE -> "e.g., Quarterly tax payment"
                        },
                        palette = palette,
                        errorText = titleError,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        testTag = "create_schedule_title_input"
                    )
                }
            }

            // 3. Type Selector
            HtmlStaggeredBlock(delayMillis = 90) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Type", palette = palette)
                    DexSurfaceCard(palette = palette, padding = 14.dp) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScheduleType.values().forEach { type ->
                                val isSelected = selectedType == type
                                DexFilterChipPill(
                                    label = type.displayName,
                                    selected = isSelected,
                                    palette = palette,
                                    height = 44.dp,
                                    unselectedColor = palette.s2,
                                    showCheckWhenSelected = true,
                                    leadingIcon = { tint ->
                                        PlanCalIcon(
                                            name = scheduleTypeIconName(type),
                                            tint = tint,
                                            size = 15.dp
                                        )
                                    },
                                    onClick = {
                                        selectedType = type
                                        if (type == ScheduleType.REMINDER && reminderOffsetMinutes == null) {
                                            reminderOffsetMinutes = 0
                                        }
                                    },
                                    testTag = "create_schedule_type_${type.name.lowercase()}"
                                )
                            }
                        }
                    }
                }
            }

            // 4. Date, Time, Repeat & Reminder Card
            HtmlStaggeredBlock(delayMillis = 130) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Timing and reminders", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        // Date row
                        HtmlCardRow(
                            title = "Date",
                            palette = palette,
                            icon = HtmlIconName.CAL,
                            trailingValue = dateFormat.format(selectedDateCal.time),
                            trailingValueColor = palette.green,
                            showChevron = true,
                            showTopDivider = false,
                            testTag = "create_schedule_date_row",
                            onClick = { showDatePicker = true }
                        )

                        // All-day toggle row
                        HtmlCardRow(
                            title = "All-day",
                            palette = palette,
                            icon = HtmlIconName.CLOCK,
                            switchState = allDay,
                            showTopDivider = true,
                            testTag = "create_schedule_all_day_row",
                            onClick = { allDay = !allDay }
                        )

                        if (!allDay) {
                            val startCal = Calendar.getInstance().apply {
                                set(Calendar.HOUR_OF_DAY, startHour)
                                set(Calendar.MINUTE, startMinute)
                            }
                            HtmlCardRow(
                                title = if (selectedType == ScheduleType.EVENT) "Start time" else "Time",
                                palette = palette,
                                trailingValue = timeFormat.format(startCal.time),
                                trailingValueColor = palette.tx,
                                showChevron = true,
                                showTopDivider = true,
                                testTag = "create_schedule_start_time_row",
                                onClick = { showStartTimePicker = true }
                            )

                            if (selectedType == ScheduleType.EVENT) {
                                val endCal = Calendar.getInstance().apply {
                                    set(Calendar.HOUR_OF_DAY, endHour)
                                    set(Calendar.MINUTE, endMinute)
                                }
                                HtmlCardRow(
                                    title = "End time",
                                    palette = palette,
                                    trailingValue = timeFormat.format(endCal.time),
                                    trailingValueColor = palette.tx,
                                    showChevron = true,
                                    showTopDivider = true,
                                    testTag = "create_schedule_end_time_row",
                                    onClick = { showEndTimePicker = true }
                                )
                            }
                        }

                        // Repeat row
                        HtmlCardRow(
                            title = "Repeat",
                            palette = palette,
                            icon = HtmlIconName.SYNC,
                            trailingValue = formatRecurrenceSummary(
                                recurrenceRuleString,
                                startAtMillis = selectedDateCal.timeInMillis
                            ),
                            trailingValueColor = if (recurrenceRuleString != "NONE") palette.green else palette.mu,
                            showChevron = true,
                            showTopDivider = true,
                            testTag = "create_schedule_repeat_row",
                            onClick = { showRecurrenceSheet = true }
                        )

                        // Reminder row
                        val reminderLabel = when (reminderOffsetMinutes) {
                            null -> stringResource(R.string.reminder_offset_none)
                            0 -> stringResource(R.string.reminder_offset_at_time)
                            5 -> stringResource(R.string.reminder_offset_5m)
                            15 -> stringResource(R.string.reminder_offset_15m)
                            30 -> stringResource(R.string.reminder_offset_30m)
                            60 -> stringResource(R.string.reminder_offset_1h)
                            1440 -> stringResource(R.string.reminder_offset_1d)
                            else -> "${reminderOffsetMinutes}m before"
                        }
                        HtmlCardRow(
                            title = stringResource(R.string.reminder_label),
                            palette = palette,
                            icon = HtmlIconName.BELL,
                            iconTint = if (reminderOffsetMinutes != null) palette.green else palette.mu,
                            trailingValue = reminderLabel,
                            trailingValueColor = if (reminderOffsetMinutes != null) palette.green else palette.mu,
                            showChevron = true,
                            showTopDivider = true,
                            testTag = "create_schedule_reminder_row",
                            onClick = { showReminderSheet = true }
                        )
                    }

                    if (reminderOffsetMinutes != null &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        Spacer(modifier = Modifier.height(10.dp))
                        DexWarningCard(
                            text = stringResource(R.string.permission_notification_off_banner),
                            palette = palette,
                            actionLabel = "Enable",
                            onActionClick = { showNotificationPermissionSheet = true }
                        )
                    }
                }
            }

            // 5. Financial Details (only when Financial Date is selected)
            if (selectedType == ScheduleType.FINANCIAL_DATE) {
                HtmlStaggeredBlock(delayMillis = 160) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlSectionLabel(text = "Amount and category", palette = palette)
                        DexSurfaceCard(palette = palette, padding = 18.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(modifier = Modifier.weight(2f)) {
                                        DexLabeledInput(
                                            value = amountText,
                                            onValueChange = { amountText = it },
                                            label = "Amount (optional)",
                                            placeholder = "e.g., 250.00",
                                            palette = palette,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            testTag = "create_schedule_amount_input"
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        DexLabeledInput(
                                            value = currencyCode,
                                            onValueChange = { currencyCode = it },
                                            label = "Currency",
                                            placeholder = "$",
                                            palette = palette,
                                            testTag = "create_schedule_currency_input"
                                        )
                                    }
                                }

                                DexLabeledInput(
                                    value = categoryText,
                                    onValueChange = { categoryText = it },
                                    label = "Category (optional)",
                                    placeholder = "e.g., Rent, Tax, Loan, Subscription",
                                    palette = palette,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                    testTag = "create_schedule_category_input"
                                )
                            }
                        }
                    }
                }
            }

            // 6. Workspace Connections
            HtmlStaggeredBlock(delayMillis = 190) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Connect to workspace", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        val planTitle = activePlans.find { it.plan.id == linkedPlanId }?.plan?.title
                        HtmlCardRow(
                            title = planTitle ?: "Link to plan",
                            subtitle = if (planTitle != null) "Linked plan" else "Optional workspace connection",
                            palette = palette,
                            icon = HtmlIconName.CLIP,
                            iconTint = if (planTitle != null) palette.green else palette.mu,
                            showChevron = linkedPlanId == null,
                            showTopDivider = false,
                            trailingContent = if (linkedPlanId != null) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(palette.s2)
                                            .clickable { linkedPlanId = null }
                                            .semantics { contentDescription = "Clear linked plan" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PlanCalIcon(PlanCalIconName.CLOSE, tint = palette.mu, size = 14.dp)
                                    }
                                }
                            } else null,
                            testTag = "create_schedule_link_plan_row",
                            onClick = { showPlanSheet = true }
                        )

                        val calcTitle = savedCalculations.find { it.id == linkedSavedCalcId }?.title
                        HtmlCardRow(
                            title = calcTitle ?: "Link saved calculation",
                            subtitle = if (calcTitle != null) "Linked calculation" else "Optional calculation reference",
                            palette = palette,
                            icon = HtmlIconName.CALC,
                            iconTint = if (calcTitle != null) palette.green else palette.mu,
                            showChevron = linkedSavedCalcId == null,
                            showTopDivider = true,
                            trailingContent = if (linkedSavedCalcId != null) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(palette.s2)
                                            .clickable { linkedSavedCalcId = null }
                                            .semantics { contentDescription = "Clear linked calculation" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PlanCalIcon(PlanCalIconName.CLOSE, tint = palette.mu, size = 14.dp)
                                    }
                                }
                            } else null,
                            testTag = "create_schedule_link_calc_row",
                            onClick = { showCalcSheet = true }
                        )
                    }
                }
            }

            // 7. Notes Input
            HtmlStaggeredBlock(delayMillis = 220) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Notes", palette = palette)
                    DexSurfaceCard(palette = palette, padding = 18.dp) {
                        DexLabeledInput(
                            value = description,
                            onValueChange = { if (it.length <= 300) description = it },
                            label = "Description (optional)",
                            placeholder = "Add any notes or context…",
                            palette = palette,
                            singleLine = false,
                            minHeight = 96.dp,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            testTag = "create_schedule_description_input"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 8. Primary Save CTA
            HtmlStaggeredBlock(delayMillis = 240) {
                DexPrimaryPillButton(
                    text = "Save schedule",
                    palette = palette,
                    height = 60.dp,
                    enabled = title.trim().isNotBlank(),
                    onClick = submitSchedule,
                    testTag = "create_schedule_submit_button"
                )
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
                    contentDescription = "Close",
                    testTag = "create_schedule_back_button",
                    onClick = onBackClick
                )
            },
            trailingAction = {
                val canSave = title.trim().isNotBlank()
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .alpha(if (canSave) 1f else 0.4f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (canSave) palette.tx else palette.s1)
                        .clickable(enabled = canSave, onClick = submitSchedule)
                        .padding(horizontal = 18.dp)
                        .testTag("create_schedule_top_save_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSave) palette.bg else palette.mu
                        )
                    )
                }
            }
        )

        // Pickers & Floating Glass Sheets
        if (showDatePicker) {
            DexDatePickerDialog(
                initialDateMillis = selectedDateCal.timeInMillis,
                onDateSelected = { newDateMillis ->
                    selectedDateCal = Calendar.getInstance().apply { timeInMillis = newDateMillis }
                },
                onDismiss = { showDatePicker = false }
            )
        }

        if (showStartTimePicker) {
            DexTimePickerDialog(
                title = if (selectedType == ScheduleType.EVENT) "Start time" else "Time",
                initialHour = startHour,
                initialMinute = startMinute,
                onTimeSelected = { h, m ->
                    startHour = h
                    startMinute = m
                },
                onDismiss = { showStartTimePicker = false }
            )
        }

        if (showEndTimePicker) {
            DexTimePickerDialog(
                title = "End time",
                initialHour = endHour,
                initialMinute = endMinute,
                onTimeSelected = { h, m ->
                    endHour = h
                    endMinute = m
                },
                onDismiss = { showEndTimePicker = false }
            )
        }

        // Standard Recurrence Floating Glass Sheet
        HtmlFloatingBottomSheet(
            visible = showRecurrenceSheet,
            palette = palette,
            onDismiss = { showRecurrenceSheet = false }
        ) {
            HtmlSheetHeader(
                title = "Repeat frequency",
                subtitle = "Choose how often this schedule repeats.",
                palette = palette
            )

            val options = listOf(
                "NONE" to "Does not repeat",
                "DAILY" to "Every day",
                "WEEKLY" to "Every week",
                "MONTHLY" to "Every month",
                "YEARLY" to "Every year",
                "CUSTOM" to "Custom…"
            )

            options.forEach { (code, label) ->
                val isSelected = when (code) {
                    "CUSTOM" -> recurrenceRuleString.startsWith("CUSTOM:")
                    else -> recurrenceRuleString == code
                }
                HtmlSheetOptionRow(
                    title = label,
                    palette = palette,
                    selected = isSelected,
                    onClick = {
                        showRecurrenceSheet = false
                        if (code == "CUSTOM") {
                            showCustomRecurrenceSheet = true
                        } else {
                            recurrenceRuleString = code
                        }
                    }
                )
            }
        }

        if (showCustomRecurrenceSheet) {
            CustomRecurrenceSheet(
                initialRule = customRule,
                startAtMillis = selectedDateCal.timeInMillis,
                onDismiss = { showCustomRecurrenceSheet = false },
                onSaveRule = { rule ->
                    customRule = rule
                    recurrenceRuleString = rule.toRuleString()
                    showCustomRecurrenceSheet = false
                }
            )
        }

        DexSelectPlanSheet(
            visible = showPlanSheet,
            activePlans = activePlans,
            selectedPlanId = linkedPlanId,
            palette = palette,
            onDismiss = { showPlanSheet = false },
            onSelectPlan = { pId ->
                linkedPlanId = pId
                showPlanSheet = false
            }
        )

        DexAddCalculationSheet(
            visible = showCalcSheet,
            savedCalculations = savedCalculations,
            palette = palette,
            onDismiss = { showCalcSheet = false },
            onSelectCalculation = { calc ->
                linkedSavedCalcId = calc.id
                showCalcSheet = false
            }
        )

        // Reminder Floating Glass Sheet
        HtmlFloatingBottomSheet(
            visible = showReminderSheet,
            palette = palette,
            onDismiss = { showReminderSheet = false }
        ) {
            HtmlSheetHeader(
                title = stringResource(R.string.reminder_label),
                subtitle = "Pick when you want to be notified.",
                palette = palette
            )

            val reminderOptions = listOf(
                null to stringResource(R.string.reminder_offset_none),
                0 to stringResource(R.string.reminder_offset_at_time),
                5 to stringResource(R.string.reminder_offset_5m),
                15 to stringResource(R.string.reminder_offset_15m),
                30 to stringResource(R.string.reminder_offset_30m),
                60 to stringResource(R.string.reminder_offset_1h),
                1440 to stringResource(R.string.reminder_offset_1d)
            )

            reminderOptions.forEach { (offset, label) ->
                HtmlSheetOptionRow(
                    title = label,
                    palette = palette,
                    selected = reminderOffsetMinutes == offset,
                    onClick = {
                        reminderOffsetMinutes = offset
                        showReminderSheet = false
                        if (offset != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                showNotificationPermissionSheet = true
                            }
                        }
                    }
                )
            }
        }

        // Notification Permission Floating Glass Sheet
        HtmlFloatingBottomSheet(
            visible = showNotificationPermissionSheet,
            palette = palette,
            onDismiss = { showNotificationPermissionSheet = false }
        ) {
            HtmlSheetHeader(
                title = stringResource(R.string.permission_notification_title),
                subtitle = stringResource(R.string.permission_notification_desc),
                palette = palette
            )
            Column(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HtmlActionButton(
                    text = stringResource(R.string.permission_notification_enable),
                    variant = HtmlButtonVariant.PRIMARY,
                    palette = palette,
                    onClick = {
                        showNotificationPermissionSheet = false
                        requestOrOpenNotificationPermission(
                            context = context,
                            permissionLauncher = notificationPermissionLauncher?.let { launcher ->
                                { perm: String -> launcher.launch(perm) }
                            }
                        )
                    }
                )
                HtmlActionButton(
                    text = stringResource(R.string.permission_notification_not_now),
                    variant = HtmlButtonVariant.SECONDARY,
                    palette = palette,
                    onClick = { showNotificationPermissionSheet = false }
                )
            }
        }
    }
}

internal fun requestOrOpenNotificationPermission(
    context: Context,
    permissionLauncher: ((String) -> Unit)? = null
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            if (!androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                openAppNotificationSettings(context)
            }
            return
        }

        if (permissionLauncher != null) {
            DexAnalytics.logEvent("notification_permission_requested", mapOf("source" to "create_schedule_launcher"))
            permissionLauncher(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        val activity = context.findActivity()
        if (activity != null) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                1001
            )
            DexAnalytics.logEvent("notification_permission_requested", mapOf("source" to "create_schedule_activity"))
        } else {
            openAppNotificationSettings(context)
        }
    } else {
        openAppNotificationSettings(context)
    }
}

internal fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

internal tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}
