package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.calendar.*
import com.example.ui.screens.HtmlButtonVariant
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.rememberMoreSettingsPalette
import java.text.SimpleDateFormat
import java.util.*

// -------------------------------------------------------------
// 1. PURE COMPOSE DATE PICKER DIALOG (Dex Design Language)
// -------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DexDatePickerDialog(
    initialDateMillis: Long,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDateMillis
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        confirmButton = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis?.let { selected ->
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = selected
                        }
                        val localCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                        }
                        onDateSelected(localCal.timeInMillis)
                    }
                    onDismiss()
                }
            ) {
                Text(
                    text = "Select",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.green
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }
        },
        colors = DatePickerDefaults.colors(
            containerColor = palette.s1,
            titleContentColor = palette.mu,
            headlineContentColor = palette.tx,
            weekdayContentColor = palette.mu,
            subheadContentColor = palette.tx,
            navigationContentColor = palette.tx,
            yearContentColor = palette.tx,
            currentYearContentColor = palette.green,
            selectedYearContentColor = palette.bg,
            selectedYearContainerColor = palette.tx,
            dayContentColor = palette.tx,
            selectedDayContentColor = palette.bg,
            selectedDayContainerColor = palette.tx,
            todayContentColor = palette.green,
            todayDateBorderColor = palette.green
        )
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                containerColor = palette.s1,
                titleContentColor = palette.mu,
                headlineContentColor = palette.tx,
                weekdayContentColor = palette.mu,
                subheadContentColor = palette.tx,
                navigationContentColor = palette.tx,
                yearContentColor = palette.tx,
                currentYearContentColor = palette.green,
                selectedYearContentColor = palette.bg,
                selectedYearContainerColor = palette.tx,
                dayContentColor = palette.tx,
                selectedDayContentColor = palette.bg,
                selectedDayContainerColor = palette.tx,
                todayContentColor = palette.green,
                todayDateBorderColor = palette.green
            )
        )
    }
}

// -------------------------------------------------------------
// 2. DEX TIME PICKER DIALOG
// -------------------------------------------------------------

@Composable
fun DexTimePickerDialog(
    title: String = "Set time",
    initialHour: Int = 10,
    initialMinute: Int = 0,
    onTimeSelected: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    var is24Hour by remember { mutableStateOf(false) }

    var isPm by remember { mutableStateOf(initialHour >= 12) }
    var hour12 by remember {
        val h = if (initialHour % 12 == 0) 12 else initialHour % 12
        mutableIntStateOf(h)
    }
    var minute by remember { mutableIntStateOf(initialMinute) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .shadow(
                    elevation = 24.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(RoundedCornerShape(32.dp))
                .background(palette.s1)
                .border(1.dp, palette.sheetBorder, RoundedCornerShape(32.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = palette.tx
                    )
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.s2)
                        .clickable { is24Hour = !is24Hour }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (is24Hour) "24h" else "12h",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tx
                        )
                    )
                }
            }

            // Time stepper surface
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.s2)
                    .padding(vertical = 16.dp, horizontal = 12.dp)
            ) {
                TimeStepperUnit(
                    value = if (is24Hour) {
                        val h24 = if (isPm) (if (hour12 == 12) 12 else hour12 + 12) else (if (hour12 == 12) 0 else hour12)
                        String.format(Locale.getDefault(), "%02d", h24)
                    } else {
                        String.format(Locale.getDefault(), "%02d", hour12)
                    },
                    unit = "h",
                    onIncrement = {
                        if (is24Hour) {
                            var h = if (isPm) (if (hour12 == 12) 12 else hour12 + 12) else (if (hour12 == 12) 0 else hour12)
                            h = (h + 1) % 24
                            isPm = h >= 12
                            hour12 = if (h % 12 == 0) 12 else h % 12
                        } else {
                            hour12 = if (hour12 == 12) 1 else hour12 + 1
                        }
                    },
                    onDecrement = {
                        if (is24Hour) {
                            var h = if (isPm) (if (hour12 == 12) 12 else hour12 + 12) else (if (hour12 == 12) 0 else hour12)
                            h = if (h == 0) 23 else h - 1
                            isPm = h >= 12
                            hour12 = if (h % 12 == 0) 12 else h % 12
                        } else {
                            hour12 = if (hour12 == 1) 12 else hour12 - 1
                        }
                    }
                )

                Text(
                    text = ":",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.tx
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                TimeStepperUnit(
                    value = String.format(Locale.getDefault(), "%02d", minute),
                    unit = "m",
                    onIncrement = { minute = (minute + 5) % 60 },
                    onDecrement = { minute = if (minute < 5) 55 else minute - 5 }
                )

                if (!is24Hour) {
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(false to "AM", true to "PM").forEach { (pmValue, label) ->
                            val selected = isPm == pmValue
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) palette.tx else palette.s3)
                                    .clickable { isPm = pmValue }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) palette.bg else palette.mu
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Quick presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quick presets",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                val presets = listOf(
                    "9:00 AM" to Pair(9, 0),
                    "12:00 PM" to Pair(12, 0),
                    "2:00 PM" to Pair(14, 0),
                    "5:00 PM" to Pair(17, 0),
                    "8:00 PM" to Pair(20, 0)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (label, time) ->
                        val current24 = if (isPm) (if (hour12 == 12) 12 else hour12 + 12) else (if (hour12 == 12) 0 else hour12)
                        val isActive = current24 == time.first && minute == time.second
                        DexFilterChipPill(
                            label = label,
                            selected = isActive,
                            palette = palette,
                            height = 38.dp,
                            unselectedColor = palette.s2,
                            onClick = {
                                val (h, m) = time
                                isPm = h >= 12
                                hour12 = if (h % 12 == 0) 12 else h % 12
                                minute = m
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    DexPrimaryPillButton(
                        text = "Cancel",
                        palette = palette,
                        height = 50.dp,
                        variant = HtmlButtonVariant.SECONDARY,
                        onClick = onDismiss
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DexPrimaryPillButton(
                        text = "Confirm",
                        palette = palette,
                        height = 50.dp,
                        variant = HtmlButtonVariant.PRIMARY,
                        onClick = {
                            val computedHour = if (isPm) {
                                if (hour12 == 12) 12 else hour12 + 12
                            } else {
                                if (hour12 == 12) 0 else hour12
                            }
                            onTimeSelected(computedHour, minute)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeStepperUnit(
    value: String,
    unit: String,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.s3)
                .clickable(onClick = onIncrement)
                .semantics { contentDescription = "Increase $unit" },
            contentAlignment = Alignment.Center
        ) {
            PlanCalIcon(PlanCalIconName.CHEV_UP, tint = palette.tx, size = 16.dp)
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.68).sp,
                    color = palette.tx
                )
            )
            Text(
                text = unit,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.mu
                ),
                modifier = Modifier.padding(bottom = 5.dp, start = 2.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.s3)
                .clickable(onClick = onDecrement)
                .semantics { contentDescription = "Decrease $unit" },
            contentAlignment = Alignment.Center
        ) {
            PlanCalIcon(PlanCalIconName.CHEV_DOWN, tint = palette.tx, size = 16.dp)
        }
    }
}

// -------------------------------------------------------------
// 3. CUSTOM RECURRENCE BUILDER SHEET
// -------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomRecurrenceSheet(
    initialRule: CustomRecurrenceRule,
    startAtMillis: Long,
    onDismiss: () -> Unit,
    onSaveRule: (CustomRecurrenceRule) -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    val scrollState = rememberScrollState()

    var frequency by remember { mutableStateOf(initialRule.frequency) }
    var interval by remember { mutableIntStateOf(initialRule.interval) }
    var selectedDays by remember { mutableStateOf(initialRule.selectedDaysOfWeek.toMutableSet()) }

    var monthlyMode by remember { mutableStateOf(initialRule.monthlyMode) }
    var dayOfMonth by remember { mutableIntStateOf(initialRule.dayOfMonth) }
    var weekdayPosition by remember { mutableStateOf(initialRule.weekdayPosition) }
    var weekdayForPos by remember { mutableIntStateOf(initialRule.weekdayForPos) }

    var endMode by remember { mutableStateOf(initialRule.endMode) }
    var endAtMillis by remember { mutableStateOf(initialRule.endAtMillis) }
    var occurrencesCount by remember { mutableIntStateOf(initialRule.occurrencesCount ?: 10) }

    var showEndDatePicker by remember { mutableStateOf(false) }

    val currentRule = remember(
        frequency,
        interval,
        selectedDays,
        monthlyMode,
        dayOfMonth,
        weekdayPosition,
        weekdayForPos,
        endMode,
        endAtMillis,
        occurrencesCount
    ) {
        CustomRecurrenceRule(
            frequency = frequency,
            interval = interval,
            selectedDaysOfWeek = selectedDays,
            monthlyMode = monthlyMode,
            dayOfMonth = dayOfMonth,
            weekdayPosition = weekdayPosition,
            weekdayForPos = weekdayForPos,
            yearlyMonth = initialRule.yearlyMonth,
            yearlyDayOfMonth = initialRule.yearlyDayOfMonth,
            endMode = endMode,
            endAtMillis = endAtMillis,
            occurrencesCount = occurrencesCount
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.s1,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.s3)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Custom repeat",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = palette.tx
                    )
                )
                Text(
                    text = "Set a custom interval, weekday pattern and end rule.",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.mu
                    )
                )
            }

            // 1. Repeat every [ N ] [ Frequency ]
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Repeat every",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.s2)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.s3)
                                .clickable { if (interval > 1) interval -= 1 }
                                .semantics { contentDescription = "Decrease interval" },
                            contentAlignment = Alignment.Center
                        ) {
                            PlanCalIcon(PlanCalIconName.MINUS, tint = palette.tx, size = 14.dp)
                        }

                        Text(
                            text = interval.toString(),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.tx
                            )
                        )

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.s3)
                                .clickable { if (interval < 99) interval += 1 }
                                .semantics { contentDescription = "Increase interval" },
                            contentAlignment = Alignment.Center
                        ) {
                            PlanCalIcon(PlanCalIconName.PLUS_RAW, tint = palette.tx, size = 14.dp)
                        }
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RecurrenceFrequency.values().forEach { freq ->
                            val isSelected = frequency == freq
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(if (isSelected) palette.tx else palette.s2)
                                    .clickable { frequency = freq },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = when (freq) {
                                        RecurrenceFrequency.DAYS -> "Day"
                                        RecurrenceFrequency.WEEKS -> "Wk"
                                        RecurrenceFrequency.MONTHS -> "Mo"
                                        RecurrenceFrequency.YEARS -> "Yr"
                                    },
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) palette.bg else palette.mu
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 2. Weekly weekday pills
            if (frequency == RecurrenceFrequency.WEEKS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Repeat on",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )

                    val daysOfWeek = listOf(
                        Calendar.SUNDAY to "S",
                        Calendar.MONDAY to "M",
                        Calendar.TUESDAY to "T",
                        Calendar.WEDNESDAY to "W",
                        Calendar.THURSDAY to "T",
                        Calendar.FRIDAY to "F",
                        Calendar.SATURDAY to "S"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        daysOfWeek.forEach { (calDay, letter) ->
                            val isSelected = selectedDays.contains(calDay)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(if (isSelected) palette.tx else palette.s2)
                                    .clickable {
                                        val newSet = selectedDays.toMutableSet()
                                        if (isSelected) {
                                            if (newSet.size > 1) newSet.remove(calDay)
                                        } else {
                                            newSet.add(calDay)
                                        }
                                        selectedDays = newSet
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) palette.bg else palette.tx
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 3. Monthly repeat mode
            if (frequency == RecurrenceFrequency.MONTHS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Monthly rule",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(palette.s2)
                    ) {
                        val isDayOfMonth = monthlyMode == MonthlyRecurrenceMode.DAY_OF_MONTH
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { monthlyMode = MonthlyRecurrenceMode.DAY_OF_MONTH }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Monthly on day $dayOfMonth",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    fontWeight = if (isDayOfMonth) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.tx
                                )
                            )
                            if (isDayOfMonth) {
                                HtmlIcon(HtmlIconName.CHECK, tint = palette.green, size = 18.dp)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.s3)
                        )

                        val isWeekdayPos = monthlyMode == MonthlyRecurrenceMode.WEEKDAY_POSITION
                        val posLabel = "${weekdayPosition.displayName} ${getDayNameShort(weekdayForPos)}"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { monthlyMode = MonthlyRecurrenceMode.WEEKDAY_POSITION }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Monthly on the $posLabel",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    fontWeight = if (isWeekdayPos) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.tx
                                )
                            )
                            if (isWeekdayPos) {
                                HtmlIcon(HtmlIconName.CHECK, tint = palette.green, size = 18.dp)
                            }
                        }
                    }
                }
            }

            // 4. Ends section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Ends",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.s2)
                ) {
                    RecurrenceEndMode.values().forEachIndexed { idx, mode ->
                        if (idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(palette.s3)
                            )
                        }
                        val isSelected = endMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    endMode = mode
                                    if (mode == RecurrenceEndMode.ON_DATE && endAtMillis == null) {
                                        endAtMillis = startAtMillis + (90L * 86400_000L)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when (mode) {
                                    RecurrenceEndMode.NEVER -> "Never"
                                    RecurrenceEndMode.ON_DATE -> {
                                        if (endAtMillis != null) {
                                            val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                                            "On ${sdf.format(Date(endAtMillis!!))}"
                                        } else "On date…"
                                    }
                                    RecurrenceEndMode.AFTER_COUNT -> "After $occurrencesCount times"
                                },
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = palette.tx
                                )
                            )

                            if (isSelected) {
                                if (mode == RecurrenceEndMode.ON_DATE) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(palette.s3)
                                            .clickable { showEndDatePicker = true }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = "Change",
                                            style = TextStyle(
                                                fontFamily = MoreSettingsInterFont,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.green
                                            )
                                        )
                                    }
                                } else if (mode == RecurrenceEndMode.AFTER_COUNT) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(palette.s3)
                                                .clickable { if (occurrencesCount > 1) occurrencesCount -= 1 },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            PlanCalIcon(PlanCalIconName.MINUS, tint = palette.tx, size = 12.dp)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(palette.s3)
                                                .clickable { if (occurrencesCount < 99) occurrencesCount += 1 },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            PlanCalIcon(PlanCalIconName.PLUS_RAW, tint = palette.tx, size = 12.dp)
                                        }
                                    }
                                } else {
                                    HtmlIcon(HtmlIconName.CHECK, tint = palette.green, size = 18.dp)
                                }
                            }
                        }
                    }
                }
            }

            // 5. Live summary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.s2)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Summary",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
                Text(
                    text = formatRecurrenceSummary(currentRule.toRuleString(), startAtMillis = startAtMillis),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.green
                    )
                )
            }

            DexPrimaryPillButton(
                text = "Done",
                palette = palette,
                height = 56.dp,
                onClick = {
                    onSaveRule(currentRule)
                    onDismiss()
                }
            )
        }
    }

    if (showEndDatePicker) {
        DexDatePickerDialog(
            initialDateMillis = endAtMillis ?: (startAtMillis + (90L * 86400_000L)),
            onDateSelected = { endAtMillis = it },
            onDismiss = { showEndDatePicker = false }
        )
    }
}

private fun getDayNameShort(calendarDay: Int): String {
    return when (calendarDay) {
        Calendar.SUNDAY -> "Sunday"
        Calendar.MONDAY -> "Monday"
        Calendar.TUESDAY -> "Tuesday"
        Calendar.WEDNESDAY -> "Wednesday"
        Calendar.THURSDAY -> "Thursday"
        Calendar.FRIDAY -> "Friday"
        Calendar.SATURDAY -> "Saturday"
        else -> "Day"
    }
}
