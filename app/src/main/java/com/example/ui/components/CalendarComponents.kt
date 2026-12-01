package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.calendar.AgendaGroup
import com.example.data.calendar.CalendarItem
import com.example.data.db.ScheduleType
import com.example.ui.screens.HtmlGroupedCard
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlPillBadge
import com.example.ui.screens.HtmlSectionLabel
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import com.example.ui.screens.rememberMoreSettingsPalette
import java.text.SimpleDateFormat
import java.util.*

// -------------------------------------------------------------
// 1. MONTH VIEW
// -------------------------------------------------------------

@Composable
fun MonthCalendarGrid(
    displayedYear: Int,
    displayedMonth: Int,
    selectedDateMillis: Long,
    items: List<CalendarItem>,
    onSelectDate: (Long) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()

    val calendar = Calendar.getInstance().apply {
        set(Calendar.YEAR, displayedYear)
        set(Calendar.MONTH, displayedMonth)
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val monthTitle = remember(displayedYear, displayedMonth) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(calendar.time)
    }

    val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)

    val activityMap = remember(items, displayedYear, displayedMonth) {
        val map = mutableMapOf<Int, Int>()
        val cal = Calendar.getInstance()
        items.forEach { item ->
            cal.timeInMillis = item.startAt
            if (cal.get(Calendar.YEAR) == displayedYear && cal.get(Calendar.MONTH) == displayedMonth) {
                val day = cal.get(Calendar.DAY_OF_MONTH)
                map[day] = (map[day] ?: 0) + 1
            }
        }
        map
    }

    val todayCal = Calendar.getInstance()
    val todayDay = if (todayCal.get(Calendar.YEAR) == displayedYear &&
        todayCal.get(Calendar.MONTH) == displayedMonth
    ) todayCal.get(Calendar.DAY_OF_MONTH) else -1

    val selectedCal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
    val selectedDay = if (selectedCal.get(Calendar.YEAR) == displayedYear &&
        selectedCal.get(Calendar.MONTH) == displayedMonth
    ) selectedCal.get(Calendar.DAY_OF_MONTH) else -1

    DexSurfaceCard(
        palette = palette,
        padding = 18.dp,
        modifier = modifier.testTag("calendar_month_grid")
    ) {
        // Month Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.s2)
                    .clickable(onClick = onPreviousMonth)
                    .semantics { contentDescription = "Previous month" }
                    .testTag("calendar_prev_month"),
                contentAlignment = Alignment.Center
            ) {
                PlanCalIcon(PlanCalIconName.CHEV_LEFT, tint = palette.tx, size = 18.dp)
            }

            Text(
                text = monthTitle,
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.s2)
                    .clickable(onClick = onNextMonth)
                    .semantics { contentDescription = "Next month" }
                    .testTag("calendar_next_month"),
                contentAlignment = Alignment.Center
            ) {
                HtmlIcon(HtmlIconName.CHEV, tint = palette.tx, size = 18.dp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Weekday labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { day ->
                Text(
                    text = day,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 7-column Grid
        val totalCells = ((firstDayOfWeek - 1 + daysInMonth + 6) / 7) * 7
        val rows = totalCells / 7

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    for (c in 0 until 7) {
                        val cellIndex = r * 7 + c
                        val dayNumber = cellIndex - (firstDayOfWeek - 1) + 1

                        if (dayNumber in 1..daysInMonth) {
                            val isSelected = dayNumber == selectedDay
                            val isToday = dayNumber == todayDay
                            val activityCount = activityMap[dayNumber] ?: 0

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            isSelected -> palette.tx
                                            isToday -> palette.s2
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable {
                                        val clickedCal = Calendar.getInstance().apply {
                                            set(Calendar.YEAR, displayedYear)
                                            set(Calendar.MONTH, displayedMonth)
                                            set(Calendar.DAY_OF_MONTH, dayNumber)
                                            set(Calendar.HOUR_OF_DAY, 0)
                                            set(Calendar.MINUTE, 0)
                                            set(Calendar.SECOND, 0)
                                            set(Calendar.MILLISECOND, 0)
                                        }
                                        onSelectDate(clickedCal.timeInMillis)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                            color = when {
                                                isSelected -> palette.bg
                                                isToday -> palette.green
                                                else -> palette.tx
                                            }
                                        )
                                    )

                                    if (activityCount > 0) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.padding(top = 3.dp)
                                        ) {
                                            val dotCount = activityCount.coerceAtMost(3)
                                            for (i in 0 until dotCount) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) palette.bg else palette.green)
                                                )
                                            }
                                        }
                                    } else if (isToday && !isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 3.dp)
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(palette.green)
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 2. WEEK VIEW
// -------------------------------------------------------------

@Composable
fun WeekViewTimeline(
    weekStartDateMillis: Long,
    selectedDateMillis: Long,
    items: List<CalendarItem>,
    onSelectDate: (Long) -> Unit,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onItemClick: (CalendarItem) -> Unit,
    onToggleComplete: (CalendarItem) -> Unit = {},
    onCreateSchedule: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()

    val weekDays = remember(weekStartDateMillis) {
        val days = mutableListOf<Triple<String, Int, Long>>()
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val c = Calendar.getInstance().apply { timeInMillis = weekStartDateMillis }
        for (i in 0 until 7) {
            days.add(Triple(dayFormat.format(c.time), c.get(Calendar.DAY_OF_MONTH), c.timeInMillis))
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        days
    }

    val weekTitle = remember(weekStartDateMillis) {
        val startCal = Calendar.getInstance().apply { timeInMillis = weekStartDateMillis }
        val endCal = Calendar.getInstance().apply {
            timeInMillis = weekStartDateMillis
            add(Calendar.DAY_OF_YEAR, 6)
        }
        val sdf = SimpleDateFormat("MMM d", Locale.getDefault())
        "${sdf.format(startCal.time)} – ${sdf.format(endCal.time)}, ${endCal.get(Calendar.YEAR)}"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DexSurfaceCard(palette = palette, padding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.s2)
                        .clickable(onClick = onPreviousWeek)
                        .semantics { contentDescription = "Previous week" },
                    contentAlignment = Alignment.Center
                ) {
                    PlanCalIcon(PlanCalIconName.CHEV_LEFT, tint = palette.tx, size = 16.dp)
                }

                Text(
                    text = weekTitle,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        color = palette.tx
                    )
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.s2)
                        .clickable(onClick = onNextWeek)
                        .semantics { contentDescription = "Next week" },
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(HtmlIconName.CHEV, tint = palette.tx, size = 16.dp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                weekDays.forEach { (dayName, dayNum, dayMillis) ->
                    val isSelected = isSameDay(dayMillis, selectedDateMillis)
                    val isToday = isSameDay(dayMillis, System.currentTimeMillis())
                    val hasItems = items.any { isSameDay(it.startAt, dayMillis) }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                when {
                                    isSelected -> palette.tx
                                    isToday -> palette.s2
                                    else -> Color.Transparent
                                }
                            )
                            .clickable { onSelectDate(dayMillis) }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = dayName.take(3),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelected) palette.proCardSubtext else palette.mu
                            )
                        )
                        Text(
                            text = dayNum.toString(),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    isSelected -> palette.bg
                                    isToday -> palette.green
                                    else -> palette.tx
                                }
                            )
                        )
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        hasItems && isSelected -> palette.bg
                                        hasItems -> palette.green
                                        else -> Color.Transparent
                                    }
                                )
                        )
                    }
                }
            }
        }

        val dayItems = remember(items, selectedDateMillis) {
            items.filter { isSameDay(it.startAt, selectedDateMillis) }
        }

        if (dayItems.isEmpty()) {
            WideEmptyStateCard(
                title = "Clear for this day",
                subtitle = "No tasks, events, reminders or financial dates scheduled.",
                ctaText = "Schedule something",
                onCtaClick = onCreateSchedule
            )
        } else {
            HtmlGroupedCard(palette = palette) {
                dayItems.forEachIndexed { idx, item ->
                    CalendarGroupedRow(
                        item = item,
                        palette = palette,
                        showTopDivider = idx > 0,
                        onClick = { onItemClick(item) },
                        onToggleComplete = { onToggleComplete(item) }
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 3. DAY / TIMELINE VIEW
// -------------------------------------------------------------

@Composable
fun DayTimelineView(
    dateMillis: Long,
    items: List<CalendarItem>,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onItemClick: (CalendarItem) -> Unit,
    onToggleComplete: (CalendarItem) -> Unit,
    onCreateSchedule: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()
    val dayFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }
    val dayTitle = remember(dateMillis) {
        val isToday = isSameDay(dateMillis, System.currentTimeMillis())
        if (isToday) "Today · ${dayFormat.format(Date(dateMillis))}" else dayFormat.format(Date(dateMillis))
    }

    val dayItems = remember(items, dateMillis) {
        items.filter { isSameDay(it.startAt, dateMillis) }.sortedBy { it.startAt }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DexSurfaceCard(palette = palette, padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.s2)
                        .clickable(onClick = onPreviousDay)
                        .semantics { contentDescription = "Previous day" },
                    contentAlignment = Alignment.Center
                ) {
                    PlanCalIcon(PlanCalIconName.CHEV_LEFT, tint = palette.tx, size = 16.dp)
                }

                Text(
                    text = dayTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.tx
                    )
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.s2)
                        .clickable(onClick = onNextDay)
                        .semantics { contentDescription = "Next day" },
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(HtmlIconName.CHEV, tint = palette.tx, size = 16.dp)
                }
            }
        }

        if (dayItems.isEmpty()) {
            WideEmptyStateCard(
                title = "You’re clear for this day",
                subtitle = "Nothing is scheduled for ${dayFormat.format(Date(dateMillis))}.",
                ctaText = "Schedule something",
                onCtaClick = onCreateSchedule
            )
        } else {
            HtmlGroupedCard(palette = palette) {
                dayItems.forEachIndexed { idx, item ->
                    CalendarGroupedRow(
                        item = item,
                        palette = palette,
                        showTopDivider = idx > 0,
                        onClick = { onItemClick(item) },
                        onToggleComplete = { onToggleComplete(item) }
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 4. AGENDA VIEW
// -------------------------------------------------------------

@Composable
fun AgendaViewList(
    agendaGroups: List<AgendaGroup>,
    onItemClick: (CalendarItem) -> Unit,
    onToggleComplete: (CalendarItem) -> Unit,
    onCreateSchedule: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()

    if (agendaGroups.isEmpty()) {
        WideEmptyStateCard(
            title = "Nothing coming up",
            subtitle = "Your schedule is clear. Add tasks, reminders, events or financial dates to plan ahead.",
            ctaText = "Schedule something",
            onCtaClick = onCreateSchedule
        )
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            agendaGroups.forEach { group ->
                HtmlSectionLabel(
                    text = group.title,
                    palette = palette
                )

                HtmlGroupedCard(palette = palette) {
                    group.items.forEachIndexed { idx, item ->
                        CalendarGroupedRow(
                            item = item,
                            palette = palette,
                            showTopDivider = idx > 0,
                            showDateTile = true,
                            onClick = { onItemClick(item) },
                            onToggleComplete = { onToggleComplete(item) }
                        )
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 5. GROUPED CALENDAR ROW + BACKWARD-COMPATIBLE CalendarItemRow
// -------------------------------------------------------------

@Composable
fun CalendarGroupedRow(
    item: CalendarItem,
    palette: MoreSettingsPalette,
    showTopDivider: Boolean,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
    modifier: Modifier = Modifier,
    showDateTile: Boolean = false
) {
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showDateTile) {
                DexDateTile(
                    timestampMillis = item.startAt,
                    palette = palette,
                    inverted = isSameDay(item.startAt, System.currentTimeMillis())
                )
            } else if (item.type == ScheduleType.TASK) {
                DexCircleCheckToggle(
                    checked = item.isCompleted,
                    palette = palette,
                    onToggle = onToggleComplete
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.s2),
                    contentAlignment = Alignment.Center
                ) {
                    PlanCalIcon(
                        name = scheduleTypeIconName(item.type),
                        tint = if (item.type == ScheduleType.FINANCIAL_DATE) palette.green else palette.tx,
                        size = 18.dp
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isCompleted) palette.mu else palette.tx,
                        textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    )
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val timeLabel = if (item.allDay) "All day" else timeFormat.format(Date(item.startAt))
                    Text(
                        text = "${item.type.displayName} · $timeLabel",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            color = palette.mu
                        )
                    )

                    if (!item.linkedPlanTitle.isNullOrBlank()) {
                        HtmlPillBadge(
                            text = item.linkedPlanTitle,
                            backgroundColor = palette.s2,
                            textColor = palette.mu
                        )
                    }
                }
            }

            if (item.amount != null && item.amount > 0) {
                val curr = item.currencyCode ?: "$"
                Text(
                    text = "$curr${String.format(Locale.getDefault(), "%,.2f", item.amount)}",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.green
                    )
                )
            }

            if (showDateTile && item.type == ScheduleType.TASK) {
                DexCircleCheckToggle(
                    checked = item.isCompleted,
                    palette = palette,
                    onToggle = onToggleComplete
                )
            } else {
                HtmlIcon(
                    name = HtmlIconName.CHEV,
                    tint = palette.chevron,
                    size = 18.dp
                )
            }
        }
    }
}

@Composable
fun CalendarItemRow(
    item: CalendarItem,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()
    DexSurfaceCard(
        palette = palette,
        padding = 4.dp,
        cornerRadius = 24.dp,
        modifier = modifier
    ) {
        CalendarGroupedRow(
            item = item,
            palette = palette,
            showTopDivider = false,
            onClick = onClick,
            onToggleComplete = onToggleComplete
        )
    }
}

// -------------------------------------------------------------
// 6. EMPTY STATE CARD
// -------------------------------------------------------------

@Composable
fun WideEmptyStateCard(
    title: String,
    subtitle: String,
    ctaText: String? = null,
    onCtaClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()

    DexSurfaceCard(
        palette = palette,
        padding = 28.dp,
        modifier = modifier.testTag("calendar_empty_state")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(palette.s2),
                contentAlignment = Alignment.Center
            ) {
                HtmlIcon(
                    name = HtmlIconName.CAL,
                    tint = palette.tx,
                    size = 24.dp
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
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
                    text = subtitle,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = palette.mu
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            if (!ctaText.isNullOrBlank() && onCtaClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                DexPrimaryPillButton(
                    text = ctaText,
                    palette = palette,
                    height = 48.dp,
                    onClick = onCtaClick
                )
            }
        }
    }
}

// -------------------------------------------------------------
// 7. FLOATING GLASS SPEED DIAL FAB
// -------------------------------------------------------------

@Composable
fun CalendarCreationFab(
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectType: (ScheduleType) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberMoreSettingsPalette()
    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 45f else 0f,
        animationSpec = tween(durationMillis = 220, easing = HtmlSpringEasing),
        label = "fab_rotation"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(180)) + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(140)) + shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 216.dp)
                    .shadow(
                        elevation = 20.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = Color.Black.copy(alpha = 0.5f),
                        spotColor = Color.Black.copy(alpha = 0.5f)
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.sheetSurface)
                    .border(1.dp, palette.sheetBorder, RoundedCornerShape(28.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SpeedDialMenuRow(
                    label = "Financial Date",
                    icon = PlanCalIconName.PAYMENTS,
                    accentTint = palette.green,
                    palette = palette,
                    onClick = { onSelectType(ScheduleType.FINANCIAL_DATE) }
                )
                SpeedDialMenuRow(
                    label = "Reminder",
                    icon = PlanCalIconName.TARGET,
                    accentTint = palette.tx,
                    palette = palette,
                    onClick = { onSelectType(ScheduleType.REMINDER) }
                )
                SpeedDialMenuRow(
                    label = "Task",
                    icon = PlanCalIconName.TASK,
                    accentTint = palette.tx,
                    palette = palette,
                    onClick = { onSelectType(ScheduleType.TASK) }
                )
                SpeedDialMenuRow(
                    label = "Event",
                    icon = PlanCalIconName.FOLDER_CLEAR,
                    accentTint = palette.tx,
                    palette = palette,
                    onClick = { onSelectType(ScheduleType.EVENT) }
                )
            }
        }

        Surface(
            onClick = onToggleExpand,
            shape = CircleShape,
            color = palette.tx,
            contentColor = palette.bg,
            shadowElevation = 10.dp,
            modifier = Modifier
                .size(56.dp)
                .testTag("calendar_fab")
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlanCalIcon(
                    name = PlanCalIconName.PLUS_RAW,
                    tint = palette.bg,
                    size = 22.dp,
                    contentDescription = if (isExpanded) "Close creation menu" else "Create schedule",
                    modifier = Modifier.rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun SpeedDialMenuRow(
    label: String,
    icon: PlanCalIconName,
    accentTint: Color,
    palette: MoreSettingsPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.s2),
            contentAlignment = Alignment.Center
        ) {
            PlanCalIcon(icon, tint = accentTint, size = 16.dp)
        }
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
    }
}

private fun isSameDay(t1: Long, t2: Long): Boolean {
    val c1 = Calendar.getInstance().apply { timeInMillis = t1 }
    val c2 = Calendar.getInstance().apply { timeInMillis = t2 }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}
