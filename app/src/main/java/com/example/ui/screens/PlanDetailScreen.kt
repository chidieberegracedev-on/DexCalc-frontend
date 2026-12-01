package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.calendar.CalendarItem
import com.example.data.db.*
import com.example.ui.components.*
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PlanDetailScreen(
    planId: Long,
    viewModel: MainViewModel,
    onNavigateToSavedCalculation: (Long) -> Unit,
    onNavigateToSchedule: ((Long) -> Unit)? = null,
    onNavigateToScheduleDetail: ((String) -> Unit)? = null,
    onBackClick: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()

    val planDetail by viewModel.getPlanDetail(planId).collectAsStateWithLifecycle(initialValue = null)
    val savedCalculations by viewModel.savedCalculationsList.collectAsStateWithLifecycle()
    val linkedScheduleItems by viewModel.getCalendarItemsForPlan(planId).collectAsStateWithLifecycle(initialValue = emptyList())

    var showOptionsSheet by remember { mutableStateOf(false) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showDeleteSheet by remember { mutableStateOf(false) }
    var showAddMenuSheet by remember { mutableStateOf(false) }

    var showAddNoteSheet by remember { mutableStateOf(false) }
    var showAddChecklistSheet by remember { mutableStateOf(false) }
    var showAddTaskSheet by remember { mutableStateOf(false) }
    var showAddCalculationSheet by remember { mutableStateOf(false) }
    var showAddMetricSheet by remember { mutableStateOf(false) }

    var editingNoteItem by remember { mutableStateOf<PlanItem?>(null) }
    var editingTaskItem by remember { mutableStateOf<PlanItem?>(null) }
    var editingMetricItem by remember { mutableStateOf<PlanItem?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2000L)
            toastMessage = null
        }
    }

    val topOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val data = planDetail

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        if (data == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = palette.tx)
            }
        } else {
            val plan = data.plan
            val planType = PlanType.fromString(plan.type)
            val isArchived = plan.status == PlanStatus.ARCHIVED.name

            val calcCount = data.items.count { it.item.type == PlanItemType.CALCULATION.name }
            val metricCount = data.items.count { it.item.type == PlanItemType.METRIC.name }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = topOffset,
                    bottom = 128.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Header Meta + Plan Title + Subtitle
                item(key = "header") {
                    HtmlStaggeredBlock(delayMillis = 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(palette.s1)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        PlanCalIcon(
                                            name = planTypeIconName(planType),
                                            tint = palette.tx,
                                            size = 14.dp
                                        )
                                        Text(
                                            text = planType.displayName,
                                            style = TextStyle(
                                                fontFamily = MoreSettingsInterFont,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.tx
                                            )
                                        )
                                    }

                                    if (isArchived) {
                                        HtmlPillBadge(
                                            text = "Archived",
                                            backgroundColor = palette.s1,
                                            textColor = palette.mu
                                        )
                                    } else {
                                        HtmlActiveIndicator(
                                            text = "Active",
                                            dotColor = palette.green
                                        )
                                    }
                                }

                                Text(
                                    text = formatPlanDetailDate(plan.updatedAt),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 12.sp,
                                        color = palette.mu
                                    )
                                )
                            }

                            HtmlPageHeading(
                                title = plan.title,
                                subtitle = plan.description.ifBlank { "Workspace items, calculations and dates." },
                                palette = palette,
                                modifier = Modifier.testTag("plan_detail_title")
                            )
                        }
                    }
                }

                // 2. Progress Ring & Workspace Metric Tiles
                if (data.hasActionable || data.items.isNotEmpty() || linkedScheduleItems.isNotEmpty()) {
                    item(key = "progress_and_metrics") {
                        HtmlStaggeredBlock(delayMillis = 70) {
                            Column(
                                modifier = Modifier.padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (data.hasActionable) {
                                    DexSurfaceCard(
                                        palette = palette,
                                        padding = 18.dp,
                                        modifier = Modifier.testTag("plan_progress_card")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            DexProgressRing(
                                                fraction = data.progressFraction,
                                                palette = palette,
                                                size = 64.dp,
                                                strokeWidth = 7.dp
                                            )

                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "Plan progress",
                                                    style = TextStyle(
                                                        fontFamily = MoreSettingsInterFont,
                                                        fontSize = 20.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = (-0.4).sp,
                                                        color = palette.tx
                                                    )
                                                )
                                                Text(
                                                    text = data.progressSummary,
                                                    style = TextStyle(
                                                        fontFamily = MoreSettingsInterFont,
                                                        fontSize = 14.sp,
                                                        color = palette.mu
                                                    )
                                                )
                                                DexProgressBar(
                                                    fraction = data.progressFraction,
                                                    palette = palette,
                                                    trackColor = palette.s2,
                                                    fillColor = palette.green
                                                )
                                            }
                                        }
                                    }
                                }

                                DexThreeMetricTilesRow(
                                    heroLabel = "Items",
                                    heroValue = data.items.size.toString(),
                                    secondLabel = "Calcs",
                                    secondValue = calcCount.toString(),
                                    thirdLabel = if (metricCount > 0) "Metrics" else "Dates",
                                    thirdValue = (if (metricCount > 0) metricCount else linkedScheduleItems.size).toString(),
                                    palette = palette
                                )
                            }
                        }
                    }
                }

                // 3. Scheduled Milestones (Grouped --s1 card with Date Tiles)
                if (linkedScheduleItems.isNotEmpty()) {
                    item(key = "scheduled_milestones_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Scheduled milestones",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.mu
                                )
                            )
                            if (onNavigateToSchedule != null) {
                                Text(
                                    text = "+ Add date",
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onNavigateToSchedule(planId) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.green
                                    )
                                )
                            }
                        }
                    }

                    item(key = "scheduled_milestones_card") {
                        HtmlGroupedCard(palette = palette) {
                            linkedScheduleItems.forEachIndexed { idx, schedItem ->
                                PlanScheduleRow(
                                    item = schedItem,
                                    palette = palette,
                                    showTopDivider = idx > 0,
                                    onClick = { onNavigateToScheduleDetail?.invoke(schedItem.id) },
                                    onToggleComplete = {
                                        viewModel.toggleCalendarItemCompletion(schedItem, !schedItem.isCompleted)
                                    }
                                )
                            }
                        }
                    }
                }

                // 4. Plan Items or Empty Workspace Card
                if (data.items.isEmpty()) {
                    item(key = "empty_items") {
                        DexSurfaceCard(
                            palette = palette,
                            padding = 28.dp,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .testTag("plan_detail_empty")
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
                                        name = HtmlIconName.PLUS,
                                        tint = palette.tx,
                                        size = 24.dp
                                    )
                                }

                                Text(
                                    text = "Workspace is ready",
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
                                    text = "Add notes, checklists, tasks, target metrics or saved calculations to organize your plan.",
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                        color = palette.mu
                                    )
                                )
                            }
                        }
                    }
                } else {
                    item(key = "items_label") {
                        HtmlSectionLabel(text = "Workspace items", palette = palette)
                    }

                    items(data.items, key = { it.item.id }) { itemWithDetails ->
                        val item = itemWithDetails.item

                        when (item.type) {
                            PlanItemType.NOTE.name -> {
                                PlanNoteCard(
                                    item = item,
                                    palette = palette,
                                    onEdit = { editingNoteItem = item },
                                    onDelete = {
                                        viewModel.deletePlanItem(item.id, planId)
                                        toastMessage = "Note removed"
                                    }
                                )
                            }
                            PlanItemType.CHECKLIST.name -> {
                                PlanChecklistCard(
                                    parentItem = item,
                                    checklistItems = itemWithDetails.checklistItems,
                                    palette = palette,
                                    onAddItem = { text -> viewModel.addChecklistItem(planId, item.id, text) },
                                    onToggleItem = { chId, comp -> viewModel.toggleChecklistItem(chId, planId, comp) },
                                    onDeleteItem = { chId -> viewModel.deleteChecklistItem(chId, planId) },
                                    onDeleteGroup = {
                                        viewModel.deletePlanItem(item.id, planId)
                                        toastMessage = "Checklist removed"
                                    }
                                )
                            }
                            PlanItemType.TASK.name -> {
                                PlanTaskCard(
                                    item = item,
                                    palette = palette,
                                    onToggle = { comp -> viewModel.toggleTask(item.id, planId, comp) },
                                    onEdit = { editingTaskItem = item },
                                    onDelete = {
                                        viewModel.deletePlanItem(item.id, planId)
                                        toastMessage = "Task removed"
                                    }
                                )
                            }
                            PlanItemType.CALCULATION.name -> {
                                PlanCalculationCard(
                                    savedCalculation = itemWithDetails.savedCalculation,
                                    palette = palette,
                                    onOpenCalculation = {
                                        item.savedCalculationId?.let { onNavigateToSavedCalculation(it) }
                                    },
                                    onDelete = {
                                        viewModel.deletePlanItem(item.id, planId)
                                        toastMessage = "Calculation detached"
                                    }
                                )
                            }
                            PlanItemType.METRIC.name -> {
                                PlanMetricCard(
                                    item = item,
                                    palette = palette,
                                    onEdit = { editingMetricItem = item },
                                    onDelete = {
                                        viewModel.deletePlanItem(item.id, planId)
                                        toastMessage = "Metric removed"
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Floating CTA Bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.45f to palette.bg.copy(alpha = 0.92f),
                            1.0f to palette.bg
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                DexPrimaryPillButton(
                    text = "Add to plan",
                    palette = palette,
                    height = 60.dp,
                    leadingIcon = { fg ->
                        PlanCalIcon(PlanCalIconName.PLUS_RAW, tint = fg, size = 18.dp)
                    },
                    onClick = { showAddMenuSheet = true },
                    testTag = "plan_detail_add_button"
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
                    contentDescription = "Back",
                    testTag = "plan_detail_back_button",
                    onClick = onBackClick
                )
            },
            trailingAction = if (data != null) {
                {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HtmlCircleIconButton(
                            icon = HtmlIconName.PLUS,
                            palette = palette,
                            contentDescription = "Add to plan",
                            testTag = "plan_detail_top_add_button",
                            onClick = { showAddMenuSheet = true }
                        )
                        HtmlCircleIconButton(
                            icon = HtmlIconName.MORE,
                            palette = palette,
                            contentDescription = "Plan options",
                            testTag = "plan_detail_more_button",
                            onClick = { showOptionsSheet = true }
                        )
                    }
                }
            } else null
        )

        // Nested Floating Glass Sheets
        if (data != null) {
            val currentPlan = data.plan
            val isArchived = currentPlan.status == PlanStatus.ARCHIVED.name

            DexPlanOptionsSheet(
                visible = showOptionsSheet,
                planTitle = currentPlan.title,
                isArchived = isArchived,
                palette = palette,
                onDismiss = { showOptionsSheet = false },
                onRename = { showRenameSheet = true },
                onSchedule = if (onNavigateToSchedule != null) {
                    { onNavigateToSchedule(currentPlan.id) }
                } else null,
                onArchiveToggle = {
                    if (isArchived) {
                        viewModel.unarchivePlan(currentPlan.id)
                        toastMessage = "Plan restored to active"
                    } else {
                        viewModel.archivePlan(currentPlan.id)
                        toastMessage = "Plan archived"
                    }
                },
                onDelete = { showDeleteSheet = true }
            )

            DexRenamePlanSheet(
                visible = showRenameSheet,
                initialTitle = currentPlan.title,
                palette = palette,
                onDismiss = { showRenameSheet = false },
                onConfirmSave = { newTitle ->
                    showRenameSheet = false
                    viewModel.renamePlan(currentPlan.id, newTitle)
                    toastMessage = "Plan renamed"
                }
            )

            DexDeleteConfirmSheet(
                visible = showDeleteSheet,
                title = "Delete plan?",
                subtitle = "This removes “${currentPlan.title}” and its workspace items. Saved calculations stay in your library.",
                confirmLabel = "Delete plan",
                palette = palette,
                onDismiss = { showDeleteSheet = false },
                onConfirm = {
                    showDeleteSheet = false
                    viewModel.deletePlan(currentPlan.id)
                    onBackClick()
                }
            )
        }

        DexAddToPlanMenuSheet(
            visible = showAddMenuSheet,
            palette = palette,
            onDismiss = { showAddMenuSheet = false },
            onSelectType = { selectedType ->
                showAddMenuSheet = false
                when (selectedType) {
                    PlanItemType.NOTE -> showAddNoteSheet = true
                    PlanItemType.CHECKLIST -> showAddChecklistSheet = true
                    PlanItemType.TASK -> showAddTaskSheet = true
                    PlanItemType.CALCULATION -> showAddCalculationSheet = true
                    PlanItemType.METRIC -> showAddMetricSheet = true
                }
            },
            onScheduleClick = if (onNavigateToSchedule != null) {
                { onNavigateToSchedule(planId) }
            } else null
        )

        DexAddNoteSheet(
            visible = showAddNoteSheet,
            palette = palette,
            onDismiss = { showAddNoteSheet = false },
            onSave = { title, body ->
                showAddNoteSheet = false
                viewModel.addNoteToPlan(planId, title, body)
                toastMessage = "Note added"
            }
        )

        DexAddNoteSheet(
            visible = editingNoteItem != null,
            initialTitle = editingNoteItem?.title ?: "",
            initialBody = editingNoteItem?.body ?: "",
            isEditing = true,
            palette = palette,
            onDismiss = { editingNoteItem = null },
            onSave = { title, body ->
                editingNoteItem?.let { note ->
                    viewModel.updateNoteInPlan(note.id, planId, title, body)
                    toastMessage = "Note updated"
                }
                editingNoteItem = null
            }
        )

        DexAddChecklistSheet(
            visible = showAddChecklistSheet,
            palette = palette,
            onDismiss = { showAddChecklistSheet = false },
            onSave = { title, initialItems ->
                showAddChecklistSheet = false
                viewModel.addChecklistToPlan(planId, title, initialItems)
                toastMessage = "Checklist created"
            }
        )

        DexAddTaskSheet(
            visible = showAddTaskSheet,
            palette = palette,
            onDismiss = { showAddTaskSheet = false },
            onSave = { title, description, dueDate ->
                showAddTaskSheet = false
                viewModel.addTaskToPlan(planId, title, description, dueDate)
                toastMessage = "Task added"
            }
        )

        DexAddTaskSheet(
            visible = editingTaskItem != null,
            initialTitle = editingTaskItem?.title ?: "",
            initialDescription = editingTaskItem?.body ?: "",
            initialDueDate = editingTaskItem?.dueDate,
            isEditing = true,
            palette = palette,
            onDismiss = { editingTaskItem = null },
            onSave = { title, description, dueDate ->
                editingTaskItem?.let { task ->
                    viewModel.updateTaskInPlan(task.id, planId, title, description, dueDate)
                    toastMessage = "Task updated"
                }
                editingTaskItem = null
            }
        )

        DexAddCalculationSheet(
            visible = showAddCalculationSheet,
            savedCalculations = savedCalculations,
            palette = palette,
            onDismiss = { showAddCalculationSheet = false },
            onSelectCalculation = { calc ->
                showAddCalculationSheet = false
                viewModel.addCalculationToPlan(planId, calc.id) {
                    toastMessage = "Calculation attached"
                }
            }
        )

        DexAddMetricSheet(
            visible = showAddMetricSheet,
            palette = palette,
            onDismiss = { showAddMetricSheet = false },
            onSave = { label, value, unit ->
                showAddMetricSheet = false
                viewModel.addMetricToPlan(planId, label, value, unit)
                toastMessage = "Metric saved"
            }
        )

        DexAddMetricSheet(
            visible = editingMetricItem != null,
            initialLabel = editingMetricItem?.title ?: "",
            initialValue = editingMetricItem?.value ?: "",
            initialUnit = editingMetricItem?.unit ?: "",
            isEditing = true,
            palette = palette,
            onDismiss = { editingMetricItem = null },
            onSave = { label, value, unit ->
                editingMetricItem?.let { metric ->
                    viewModel.updateMetricInPlan(metric.id, planId, label, value, unit)
                    toastMessage = "Metric updated"
                }
                editingMetricItem = null
            }
        )

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

@Composable
private fun PlanScheduleRow(
    item: CalendarItem,
    palette: MoreSettingsPalette,
    showTopDivider: Boolean,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxWidth()) {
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
            DexDateTile(
                timestampMillis = item.startAt,
                palette = palette
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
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
                val timeLabel = if (item.allDay) "All day" else timeFormat.format(Date(item.startAt))
                val amountPart = if (item.amount != null && item.amount > 0) {
                    val curr = item.currencyCode ?: "$"
                    " · $curr${String.format(Locale.getDefault(), "%,.2f", item.amount)}"
                } else ""
                Text(
                    text = "${item.type.displayName} · $timeLabel$amountPart",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = if (item.amount != null && item.amount > 0) palette.green else palette.mu
                    )
                )
            }

            if (item.type == ScheduleType.TASK) {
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
private fun PlanNoteCard(
    item: PlanItem,
    palette: MoreSettingsPalette,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    DexSurfaceCard(palette = palette, padding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.s2),
                    contentAlignment = Alignment.Center
                ) {
                    PlanCalIcon(PlanCalIconName.NOTE, tint = palette.mu, size = 16.dp)
                }
                Text(
                    text = item.title.ifBlank { "Note" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.25).sp,
                        color = palette.tx
                    )
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallCardIconButton(
                    icon = { PlanCalIcon(PlanCalIconName.EDIT, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Edit note",
                    onClick = onEdit
                )
                SmallCardIconButton(
                    icon = { HtmlIcon(HtmlIconName.TRASH, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Delete note",
                    onClick = onDelete
                )
            }
        }

        if (item.body.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = item.body,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    color = palette.mu
                )
            )
        }
    }
}

@Composable
private fun PlanChecklistCard(
    parentItem: PlanItem,
    checklistItems: List<PlanChecklistItem>,
    palette: MoreSettingsPalette,
    onAddItem: (text: String) -> Unit,
    onToggleItem: (id: Long, completed: Boolean) -> Unit,
    onDeleteItem: (id: Long) -> Unit,
    onDeleteGroup: () -> Unit
) {
    var newItemText by remember { mutableStateOf("") }
    var showAddInput by remember { mutableStateOf(false) }

    val doneCount = checklistItems.count { it.completed }
    val totalCount = checklistItems.size

    DexSurfaceCard(palette = palette, padding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.s2),
                    contentAlignment = Alignment.Center
                ) {
                    PlanCalIcon(PlanCalIconName.CHECKLIST, tint = palette.mu, size = 16.dp)
                }
                Column {
                    Text(
                        text = parentItem.title.ifBlank { "Checklist" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.25).sp,
                            color = palette.tx
                        )
                    )
                    if (totalCount > 0) {
                        Text(
                            text = "$doneCount of $totalCount completed",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 12.sp,
                                color = if (doneCount == totalCount) palette.green else palette.mu
                            )
                        )
                    }
                }
            }

            SmallCardIconButton(
                icon = { HtmlIcon(HtmlIconName.TRASH, tint = palette.mu, size = 16.dp) },
                palette = palette,
                contentDescription = "Delete checklist",
                onClick = onDeleteGroup
            )
        }

        if (checklistItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            checklistItems.forEach { ch ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.s2)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleItem(ch.id, !ch.completed) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DexCircleCheckToggle(
                        checked = ch.completed,
                        palette = palette,
                        onToggle = { onToggleItem(ch.id, !ch.completed) }
                    )

                    Text(
                        text = ch.text,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 15.sp,
                            color = if (ch.completed) palette.mu else palette.tx,
                            textDecoration = if (ch.completed) TextDecoration.LineThrough else TextDecoration.None
                        )
                    )

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { onDeleteItem(ch.id) }
                            .semantics { contentDescription = "Remove checklist item" },
                        contentAlignment = Alignment.Center
                    ) {
                        PlanCalIcon(PlanCalIconName.CLOSE, tint = palette.mu, size = 14.dp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (showAddInput) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    DexLabeledInput(
                        value = newItemText,
                        onValueChange = { newItemText = it },
                        label = "",
                        placeholder = "Add a step…",
                        palette = palette,
                        minHeight = 46.dp,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (newItemText.isNotBlank()) palette.tx else palette.s2)
                        .clickable(enabled = newItemText.isNotBlank()) {
                            onAddItem(newItemText.trim())
                            newItemText = ""
                        }
                        .semantics { contentDescription = "Confirm checklist item" },
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.CHECK,
                        tint = if (newItemText.isNotBlank()) palette.bg else palette.mu,
                        size = 18.dp
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.s2)
                    .clickable { showAddInput = true }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PlanCalIcon(PlanCalIconName.PLUS_RAW, tint = palette.tx, size = 14.dp)
                Text(
                    text = "Add step",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }
    }
}

@Composable
private fun PlanTaskCard(
    item: PlanItem,
    palette: MoreSettingsPalette,
    onToggle: (completed: Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    DexSurfaceCard(palette = palette, padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DexCircleCheckToggle(
                checked = item.completed,
                palette = palette,
                onToggle = { onToggle(!item.completed) }
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.completed) palette.mu else palette.tx,
                        textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None
                    )
                )

                if (item.body.isNotBlank()) {
                    Text(
                        text = item.body,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            color = palette.mu
                        )
                    )
                }

                if (item.dueDate != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        HtmlIcon(HtmlIconName.CAL, tint = palette.green, size = 12.dp)
                        Text(
                            text = "Due ${formatTaskDueDate(item.dueDate)}",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.green
                            )
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallCardIconButton(
                    icon = { PlanCalIcon(PlanCalIconName.EDIT, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Edit task",
                    onClick = onEdit
                )
                SmallCardIconButton(
                    icon = { HtmlIcon(HtmlIconName.TRASH, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Delete task",
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun PlanCalculationCard(
    savedCalculation: SavedCalculation?,
    palette: MoreSettingsPalette,
    onOpenCalculation: () -> Unit,
    onDelete: () -> Unit
) {
    DexSurfaceCard(palette = palette, padding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HtmlPillBadge(
                text = savedCalculation?.calculatorTitle ?: "Saved calculation",
                backgroundColor = palette.s2,
                textColor = palette.tx
            )

            SmallCardIconButton(
                icon = { HtmlIcon(HtmlIconName.TRASH, tint = palette.mu, size = 16.dp) },
                palette = palette,
                contentDescription = "Detach calculation",
                onClick = onDelete
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (savedCalculation != null) {
            Text(
                text = savedCalculation.title,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )

            if (savedCalculation.inputsSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = savedCalculation.inputsSummary,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = palette.mu
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = savedCalculation.resultState.ifBlank { savedCalculation.resultSummary },
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.48).sp,
                    color = palette.green
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            DexPrimaryPillButton(
                text = "Open calculation",
                palette = palette,
                height = 44.dp,
                variant = HtmlButtonVariant.SECONDARY,
                onClick = onOpenCalculation
            )
        } else {
            Text(
                text = "Referenced calculation has been removed.",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    color = palette.mu
                )
            )
        }
    }
}

@Composable
private fun PlanMetricCard(
    item: PlanItem,
    palette: MoreSettingsPalette,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    DexSurfaceCard(palette = palette, padding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                val displayVal = if (item.unit.isNotBlank()) "${item.unit}${item.value}" else item.value
                Text(
                    text = displayVal,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.52).sp,
                        color = palette.tx
                    )
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallCardIconButton(
                    icon = { PlanCalIcon(PlanCalIconName.EDIT, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Edit metric",
                    onClick = onEdit
                )
                SmallCardIconButton(
                    icon = { HtmlIcon(HtmlIconName.TRASH, tint = palette.mu, size = 16.dp) },
                    palette = palette,
                    contentDescription = "Delete metric",
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun SmallCardIconButton(
    icon: @Composable () -> Unit,
    palette: MoreSettingsPalette,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(palette.s2)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}

private fun formatPlanDetailDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    return "Updated ${sdf.format(Date(timestamp))}"
}

private fun formatTaskDueDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    return sdf.format(Date(timestamp))
}
