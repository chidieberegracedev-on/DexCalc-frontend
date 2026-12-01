package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.calendar.CalendarItem
import com.example.data.calendar.CalendarItemSource
import com.example.data.calendar.formatRecurrenceSummary
import com.example.data.db.ScheduleType
import com.example.ui.components.*
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ScheduleDetailScreen(
    compoundId: String,
    viewModel: MainViewModel,
    onNavigateToPlan: (Long) -> Unit,
    onNavigateToSavedCalculation: (Long) -> Unit,
    onBackClick: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    val scrollState = rememberScrollState()

    var item by remember { mutableStateOf<CalendarItem?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showDeleteSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2000L)
            toastMessage = null
        }
    }

    LaunchedEffect(compoundId) {
        item = viewModel.getCalendarItemById(compoundId)
        isLoading = false
    }

    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val topOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.tx)
            }
        } else if (item == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                WideEmptyStateCard(
                    title = "Schedule entry not found",
                    subtitle = "It may have been removed or rescheduled.",
                    ctaText = "Go back",
                    onCtaClick = onBackClick
                )
            }
        } else {
            val currentItem = item!!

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
                // 1. Header Metadata + Title + Date Tile
                HtmlStaggeredBlock(delayMillis = 0) {
                    DexSurfaceCard(palette = palette, padding = 18.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(palette.s2)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PlanCalIcon(
                                    name = scheduleTypeIconName(currentItem.type),
                                    tint = if (currentItem.type == ScheduleType.FINANCIAL_DATE) palette.green else palette.tx,
                                    size = 14.dp
                                )
                                Text(
                                    text = currentItem.type.displayName,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.tx
                                    )
                                )
                            }

                            if (currentItem.isCompleted) {
                                HtmlActiveIndicator(
                                    text = "Completed",
                                    dotColor = palette.green
                                )
                            } else {
                                HtmlActiveIndicator(
                                    text = "Scheduled",
                                    dotColor = palette.amber,
                                    textColor = palette.mu
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            DexDateTile(
                                timestampMillis = currentItem.startAt,
                                palette = palette,
                                inverted = !currentItem.isCompleted
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = currentItem.title,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 22.sp,
                                        lineHeight = 27.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.44).sp,
                                        color = if (currentItem.isCompleted) palette.mu else palette.tx,
                                        textDecoration = if (currentItem.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                )
                                val dateStr = dateFormat.format(Date(currentItem.startAt))
                                val timeStr = if (currentItem.allDay) {
                                    "All day"
                                } else if (currentItem.endAt != null) {
                                    "${timeFormat.format(Date(currentItem.startAt))} – ${timeFormat.format(Date(currentItem.endAt))}"
                                } else {
                                    timeFormat.format(Date(currentItem.startAt))
                                }
                                Text(
                                    text = "$dateStr · $timeStr",
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 14.sp,
                                        color = palette.mu
                                    )
                                )
                            }
                        }
                    }
                }

                // 2. Inverted Hero Financial Amount Card (if Financial Date with amount)
                if (currentItem.amount != null && currentItem.amount > 0) {
                    HtmlStaggeredBlock(delayMillis = 70) {
                        val curr = currentItem.currencyCode ?: "$"
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.proCardBg)
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = currentItem.category?.takeIf { it.isNotBlank() } ?: "Scheduled amount",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.proCardSubtext
                                )
                            )
                            Text(
                                text = "$curr${String.format(Locale.getDefault(), "%,.2f", currentItem.amount)}",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.6).sp,
                                    color = palette.proCardText
                                )
                            )
                        }
                    }
                }

                // 3. Schedule Details Card
                HtmlStaggeredBlock(delayMillis = 120) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlSectionLabel(text = "Schedule details", palette = palette)
                        HtmlGroupedCard(palette = palette) {
                            val repeatText = if (currentItem.recurrence != "NONE" && currentItem.recurrence.isNotBlank()) {
                                formatRecurrenceSummary(currentItem.recurrence, startAtMillis = currentItem.startAt)
                            } else {
                                "Does not repeat"
                            }
                            HtmlCardRow(
                                title = "Repeat",
                                palette = palette,
                                icon = HtmlIconName.SYNC,
                                trailingValue = repeatText,
                                trailingValueColor = if (currentItem.recurrence != "NONE" && currentItem.recurrence.isNotBlank()) palette.green else palette.mu,
                                showTopDivider = false
                            )

                            val hasReminder = currentItem.reminderOffsetMinutes != null
                            val reminderText = when (currentItem.reminderOffsetMinutes) {
                                null -> "No reminder"
                                0 -> "At time of event"
                                5 -> "5 minutes before"
                                15 -> "15 minutes before"
                                30 -> "30 minutes before"
                                60 -> "1 hour before"
                                1440 -> "1 day before"
                                else -> "${currentItem.reminderOffsetMinutes}m before"
                            }
                            HtmlCardRow(
                                title = "Reminder",
                                palette = palette,
                                icon = HtmlIconName.BELL,
                                iconTint = if (hasReminder) palette.green else palette.mu,
                                trailingValue = reminderText,
                                trailingValueColor = if (hasReminder) palette.green else palette.mu,
                                showTopDivider = true
                            )
                        }
                    }
                }

                // 4. Connected Workspace Items
                if (currentItem.linkedPlanId != null || currentItem.linkedSavedCalculationId != null) {
                    HtmlStaggeredBlock(delayMillis = 160) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HtmlSectionLabel(text = "Connected workspace", palette = palette)
                            HtmlGroupedCard(palette = palette) {
                                var needsDivider = false
                                if (currentItem.linkedPlanId != null) {
                                    HtmlCardRow(
                                        title = currentItem.linkedPlanTitle ?: "Financial Plan",
                                        subtitle = "Linked plan",
                                        palette = palette,
                                        icon = HtmlIconName.CLIP,
                                        iconTint = palette.green,
                                        showChevron = true,
                                        showTopDivider = false,
                                        testTag = "schedule_detail_plan_row",
                                        onClick = { onNavigateToPlan(currentItem.linkedPlanId) }
                                    )
                                    needsDivider = true
                                }

                                if (currentItem.linkedSavedCalculationId != null) {
                                    HtmlCardRow(
                                        title = currentItem.linkedSavedCalculationTitle ?: "Saved calculation",
                                        subtitle = "Linked calculation",
                                        palette = palette,
                                        icon = HtmlIconName.CALC,
                                        iconTint = palette.green,
                                        showChevron = true,
                                        showTopDivider = needsDivider,
                                        testTag = "schedule_detail_calc_row",
                                        onClick = { onNavigateToSavedCalculation(currentItem.linkedSavedCalculationId) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Notes
                if (currentItem.description.isNotBlank()) {
                    HtmlStaggeredBlock(delayMillis = 190) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HtmlSectionLabel(text = "Notes", palette = palette)
                            DexSurfaceCard(palette = palette, padding = 18.dp) {
                                Text(
                                    text = currentItem.description,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp,
                                        color = palette.tx
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 6. Toggle Completion Primary CTA
                HtmlStaggeredBlock(delayMillis = 220) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DexPrimaryPillButton(
                            text = if (currentItem.isCompleted) "Mark as incomplete" else "Mark as complete",
                            palette = palette,
                            height = 60.dp,
                            variant = if (currentItem.isCompleted) HtmlButtonVariant.SECONDARY else HtmlButtonVariant.PRIMARY,
                            leadingIcon = { fg ->
                                HtmlIcon(
                                    name = if (currentItem.isCompleted) HtmlIconName.UNDO else HtmlIconName.CHECK,
                                    tint = fg,
                                    size = 18.dp
                                )
                            },
                            onClick = {
                                val nextState = !currentItem.isCompleted
                                viewModel.toggleCalendarItemCompletion(currentItem, nextState)
                                item = currentItem.copy(isCompleted = nextState)
                                toastMessage = if (nextState) "Marked complete" else "Marked incomplete"
                            },
                            testTag = "schedule_detail_toggle_complete"
                        )
                    }
                }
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
                    contentDescription = "Back",
                    testTag = "schedule_detail_back_button",
                    onClick = onBackClick
                )
            },
            trailingAction = if (item != null) {
                {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.MORE,
                        palette = palette,
                        contentDescription = "Schedule options",
                        testTag = "schedule_detail_more_button",
                        onClick = { showOptionsSheet = true }
                    )
                }
            } else null
        )

        // Floating Glass Options Sheet
        item?.let { current ->
            HtmlFloatingBottomSheet(
                visible = showOptionsSheet,
                palette = palette,
                onDismiss = { showOptionsSheet = false }
            ) {
                HtmlSheetHeader(
                    title = current.title,
                    subtitle = "Manage this schedule entry.",
                    palette = palette
                )

                DexSheetIconOptionRow(
                    title = if (current.isCompleted) "Mark as incomplete" else "Mark as complete",
                    palette = palette,
                    leadingIcon = { tint ->
                        HtmlIcon(
                            name = if (current.isCompleted) HtmlIconName.UNDO else HtmlIconName.CHECK,
                            tint = tint,
                            size = 19.dp
                        )
                    },
                    onClick = {
                        showOptionsSheet = false
                        val nextState = !current.isCompleted
                        viewModel.toggleCalendarItemCompletion(current, nextState)
                        item = current.copy(isCompleted = nextState)
                        toastMessage = if (nextState) "Marked complete" else "Marked incomplete"
                    }
                )

                DexSheetIconOptionRow(
                    title = "Delete schedule item",
                    subtitle = "Remove this item from Calendar",
                    palette = palette,
                    isDanger = true,
                    leadingIcon = { tint -> HtmlIcon(HtmlIconName.TRASH, tint = tint, size = 19.dp) },
                    onClick = {
                        showOptionsSheet = false
                        showDeleteSheet = true
                    }
                )
            }

            DexDeleteConfirmSheet(
                visible = showDeleteSheet,
                title = "Delete schedule item?",
                subtitle = "This removes “${current.title}” from your schedule.",
                confirmLabel = "Delete item",
                palette = palette,
                onDismiss = { showDeleteSheet = false },
                onConfirm = {
                    showDeleteSheet = false
                    when (current.source) {
                        CalendarItemSource.SCHEDULE_ENTRY -> {
                            viewModel.deleteScheduleEntry(current.rawId) { onBackClick() }
                        }
                        CalendarItemSource.PLAN_TASK -> {
                            viewModel.deletePlanTask(current.rawId) { onBackClick() }
                        }
                    }
                }
            )
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}
