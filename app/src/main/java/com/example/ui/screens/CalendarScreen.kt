package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.calendar.CalendarViewMode
import com.example.data.db.ScheduleType
import com.example.ui.components.*
import com.example.ui.navigation.NavRoutes
import com.example.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun CalendarScreen(
    viewModel: MainViewModel,
    onNavigateTo: (String) -> Unit
) {
    val palette = rememberMoreSettingsPalette()

    val viewMode by viewModel.calendarViewMode.collectAsStateWithLifecycle()
    val selectedDateMillis by viewModel.calendarSelectedDate.collectAsStateWithLifecycle()
    val searchQuery by viewModel.calendarSearchQuery.collectAsStateWithLifecycle()
    val typeFilter by viewModel.calendarTypeFilter.collectAsStateWithLifecycle()

    val allCalendarItems by viewModel.calendarAllItems.collectAsStateWithLifecycle()
    val selectedDayItems by viewModel.selectedDayItems.collectAsStateWithLifecycle()
    val agendaGroups by viewModel.calendarAgendaGroups.collectAsStateWithLifecycle()

    val initialCal = remember { Calendar.getInstance().apply { timeInMillis = selectedDateMillis } }
    var displayedYear by remember { mutableIntStateOf(initialCal.get(Calendar.YEAR)) }
    var displayedMonth by remember { mutableIntStateOf(initialCal.get(Calendar.MONTH)) }

    var weekStartMillis by remember(selectedDateMillis) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    var isFabExpanded by remember { mutableStateOf(false) }

    val dayFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }

    val filteredAllItems = remember(allCalendarItems, typeFilter, searchQuery) {
        allCalendarItems.filter { item ->
            val matchesType = typeFilter == null || item.type == typeFilter
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                (item.linkedPlanTitle?.contains(searchQuery, ignoreCase = true) == true) ||
                item.description.contains(searchQuery, ignoreCase = true)
            matchesType && matchesQuery
        }
    }

    val filteredSelectedItems = remember(selectedDayItems, typeFilter, searchQuery) {
        selectedDayItems.filter { item ->
            val matchesType = typeFilter == null || item.type == typeFilter
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                (item.linkedPlanTitle?.contains(searchQuery, ignoreCase = true) == true) ||
                item.description.contains(searchQuery, ignoreCase = true)
            matchesType && matchesQuery
        }
    }

    val topOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = topOffset,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Heading
            item(key = "header") {
                HtmlStaggeredBlock(delayMillis = 0) {
                    HtmlPageHeading(
                        title = stringResource(R.string.nav_calendar),
                        subtitle = "Deadlines, payment schedules and plan reviews.",
                        palette = palette,
                        modifier = Modifier.testTag("calendar_header")
                    )
                }
            }

            // 2. Search, Segmented View Mode, Filter Chips
            item(key = "controls") {
                HtmlStaggeredBlock(delayMillis = 60) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DexPillSearchField(
                            value = searchQuery,
                            onValueChange = { viewModel.setCalendarSearchQuery(it) },
                            placeholder = "Search schedule by title or plan…",
                            palette = palette,
                            testTag = "calendar_search_input"
                        )

                        // Segmented View Mode Switcher ([ Month | Week | Day | Agenda ])
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(palette.s1)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CalendarViewMode.values().forEach { mode ->
                                val isSelected = viewMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(if (isSelected) palette.tx else Color.Transparent)
                                        .clickable { viewModel.setCalendarViewMode(mode) }
                                        .testTag("calendar_mode_${mode.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSelected) palette.bg else palette.mu
                                        )
                                    )
                                }
                            }
                        }

                        // Filter Chips (scrollable horizontally, bleeding to edge)
                        val typeFilters = listOf(
                            "All" to null,
                            "Tasks" to ScheduleType.TASK,
                            "Reminders" to ScheduleType.REMINDER,
                            "Events" to ScheduleType.EVENT,
                            "Dates" to ScheduleType.FINANCIAL_DATE
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            typeFilters.forEach { (label, type) ->
                                DexFilterChipPill(
                                    label = label,
                                    selected = typeFilter == type,
                                    palette = palette,
                                    height = 38.dp,
                                    unselectedColor = palette.s1,
                                    showCheckWhenSelected = true,
                                    onClick = { viewModel.setCalendarTypeFilter(type) },
                                    testTag = "calendar_filter_${label.lowercase()}"
                                )
                            }
                        }
                    }
                }
            }

            // 3. Main Calendar View Body
            when (viewMode) {
                CalendarViewMode.MONTH -> {
                    item(key = "month_grid") {
                        HtmlStaggeredBlock(delayMillis = 120) {
                            MonthCalendarGrid(
                                displayedYear = displayedYear,
                                displayedMonth = displayedMonth,
                                selectedDateMillis = selectedDateMillis,
                                items = filteredAllItems,
                                onSelectDate = { dateMillis ->
                                    viewModel.setCalendarSelectedDate(dateMillis)
                                },
                                onPreviousMonth = {
                                    if (displayedMonth == 0) {
                                        displayedMonth = 11
                                        displayedYear -= 1
                                    } else {
                                        displayedMonth -= 1
                                    }
                                },
                                onNextMonth = {
                                    if (displayedMonth == 11) {
                                        displayedMonth = 0
                                        displayedYear += 1
                                    } else {
                                        displayedMonth += 1
                                    }
                                }
                            )
                        }
                    }

                    item(key = "selected_day_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dayFormat.format(Date(selectedDateMillis)),
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.mu
                                )
                            )
                            Text(
                                text = if (filteredSelectedItems.isEmpty()) "Clear" else "${filteredSelectedItems.size} item${if (filteredSelectedItems.size == 1) "" else "s"}",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (filteredSelectedItems.isEmpty()) palette.mu else palette.green
                                )
                            )
                        }
                    }

                    if (filteredSelectedItems.isEmpty()) {
                        item(key = "selected_day_empty") {
                            WideEmptyStateCard(
                                title = "You’re clear for this day",
                                subtitle = "Nothing is scheduled for ${dayFormat.format(Date(selectedDateMillis))}.",
                                ctaText = "Schedule something",
                                onCtaClick = {
                                    onNavigateTo(NavRoutes.createScheduleRoute(dateMillis = selectedDateMillis))
                                }
                            )
                        }
                    } else {
                        item(key = "selected_day_list_card") {
                            HtmlGroupedCard(palette = palette) {
                                filteredSelectedItems.forEachIndexed { idx, item ->
                                    CalendarGroupedRow(
                                        item = item,
                                        palette = palette,
                                        showTopDivider = idx > 0,
                                        onClick = { onNavigateTo(NavRoutes.scheduleDetailRoute(item.id)) },
                                        onToggleComplete = {
                                            viewModel.toggleCalendarItemCompletion(item, !item.isCompleted)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                CalendarViewMode.WEEK -> {
                    item(key = "week_timeline") {
                        WeekViewTimeline(
                            weekStartDateMillis = weekStartMillis,
                            selectedDateMillis = selectedDateMillis,
                            items = filteredAllItems,
                            onSelectDate = { dateMillis ->
                                viewModel.setCalendarSelectedDate(dateMillis)
                            },
                            onPreviousWeek = {
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = weekStartMillis
                                    add(Calendar.DAY_OF_YEAR, -7)
                                }
                                weekStartMillis = cal.timeInMillis
                            },
                            onNextWeek = {
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = weekStartMillis
                                    add(Calendar.DAY_OF_YEAR, 7)
                                }
                                weekStartMillis = cal.timeInMillis
                            },
                            onItemClick = { item ->
                                onNavigateTo(NavRoutes.scheduleDetailRoute(item.id))
                            },
                            onToggleComplete = { item ->
                                viewModel.toggleCalendarItemCompletion(item, !item.isCompleted)
                            },
                            onCreateSchedule = {
                                onNavigateTo(NavRoutes.createScheduleRoute(dateMillis = selectedDateMillis))
                            }
                        )
                    }
                }

                CalendarViewMode.DAY -> {
                    item(key = "day_timeline") {
                        DayTimelineView(
                            dateMillis = selectedDateMillis,
                            items = filteredAllItems,
                            onPreviousDay = {
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = selectedDateMillis
                                    add(Calendar.DAY_OF_YEAR, -1)
                                }
                                viewModel.setCalendarSelectedDate(cal.timeInMillis)
                            },
                            onNextDay = {
                                val cal = Calendar.getInstance().apply {
                                    timeInMillis = selectedDateMillis
                                    add(Calendar.DAY_OF_YEAR, 1)
                                }
                                viewModel.setCalendarSelectedDate(cal.timeInMillis)
                            },
                            onItemClick = { item ->
                                onNavigateTo(NavRoutes.scheduleDetailRoute(item.id))
                            },
                            onToggleComplete = { item ->
                                viewModel.toggleCalendarItemCompletion(item, !item.isCompleted)
                            },
                            onCreateSchedule = {
                                onNavigateTo(NavRoutes.createScheduleRoute(dateMillis = selectedDateMillis))
                            }
                        )
                    }
                }

                CalendarViewMode.AGENDA -> {
                    item(key = "agenda_list") {
                        AgendaViewList(
                            agendaGroups = agendaGroups,
                            onItemClick = { item ->
                                onNavigateTo(NavRoutes.scheduleDetailRoute(item.id))
                            },
                            onToggleComplete = { item ->
                                viewModel.toggleCalendarItemCompletion(item, !item.isCompleted)
                            },
                            onCreateSchedule = {
                                onNavigateTo(NavRoutes.createScheduleRoute())
                            }
                        )
                    }
                }
            }
        }

        // Fading Top Bar with Today shortcut & + Add button
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            trailingAction = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(palette.s1)
                            .clickable {
                                val today = Calendar.getInstance()
                                displayedYear = today.get(Calendar.YEAR)
                                displayedMonth = today.get(Calendar.MONTH)
                                viewModel.setCalendarSelectedDate(today.timeInMillis)
                            }
                            .padding(horizontal = 16.dp)
                            .testTag("calendar_today_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Today",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tx
                            )
                        )
                    }

                    HtmlCircleIconButton(
                        icon = HtmlIconName.PLUS,
                        palette = palette,
                        contentDescription = "New schedule",
                        testTag = "calendar_top_add_button",
                        onClick = {
                            onNavigateTo(NavRoutes.createScheduleRoute(dateMillis = selectedDateMillis))
                        }
                    )
                }
            }
        )

        // Scrim when FAB speed dial is open
        if (isFabExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { isFabExpanded = false }
            )
        }

        // Floating Glass Creation Speed Dial
        CalendarCreationFab(
            isExpanded = isFabExpanded,
            onToggleExpand = { isFabExpanded = !isFabExpanded },
            onSelectType = { type ->
                isFabExpanded = false
                onNavigateTo(NavRoutes.createScheduleRoute(type = type, dateMillis = selectedDateMillis))
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 16.dp)
        )
    }
}
