package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.PlanItemType
import com.example.data.db.PlanType
import com.example.data.db.SavedCalculation
import com.example.data.repository.PlanWithProgress
import com.example.ui.screens.HtmlActionButton
import com.example.ui.screens.HtmlButtonVariant
import com.example.ui.screens.HtmlFloatingBottomSheet
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlPillBadge
import com.example.ui.screens.HtmlSheetHeader
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun BoxScope.DexRenamePlanSheet(
    visible: Boolean,
    initialTitle: String,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onConfirmSave: (String) -> Unit
) {
    var name by remember(initialTitle, visible) { mutableStateOf(initialTitle) }
    var showError by remember(visible) { mutableStateOf(false) }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "Rename plan",
            subtitle = "Update the title shown across Plans, Home and Calendar.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DexLabeledInput(
                value = name,
                onValueChange = {
                    if (it.length <= 80) {
                        name = it
                        if (showError && it.isNotBlank()) showError = false
                    }
                },
                label = "Plan name",
                placeholder = "Enter a plan title",
                palette = palette,
                errorText = if (showError) "Enter a name before saving." else null,
                testTag = "rename_plan_input"
            )

            HtmlActionButton(
                text = "Save name",
                variant = HtmlButtonVariant.PRIMARY,
                palette = palette,
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isBlank()) {
                        showError = true
                    } else {
                        onConfirmSave(trimmed)
                    }
                },
                testTag = "rename_plan_confirm"
            )

            HtmlActionButton(
                text = "Cancel",
                variant = HtmlButtonVariant.SECONDARY,
                palette = palette,
                onClick = onDismiss
            )
        }
    }
}

@Composable
fun BoxScope.DexPlanOptionsSheet(
    visible: Boolean,
    planTitle: String,
    isArchived: Boolean,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onArchiveToggle: () -> Unit,
    onDelete: () -> Unit
) {
    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = planTitle,
            subtitle = "Manage this plan workspace.",
            palette = palette
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DexSheetIconOptionRow(
                title = "Rename plan",
                subtitle = "Change title",
                palette = palette,
                leadingIcon = { tint ->
                    PlanCalIcon(PlanCalIconName.EDIT, tint = tint, size = 19.dp)
                },
                onClick = {
                    onDismiss()
                    onRename()
                },
                testTag = "plan_option_rename"
            )

            if (onSchedule != null) {
                DexSheetIconOptionRow(
                    title = "Schedule milestone or review",
                    subtitle = "Add a date on Calendar",
                    palette = palette,
                    leadingIcon = { tint ->
                        HtmlIcon(HtmlIconName.CAL, tint = tint, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onSchedule()
                    },
                    testTag = "plan_option_schedule"
                )
            }

            DexSheetIconOptionRow(
                title = if (isArchived) "Restore to active" else "Archive plan",
                subtitle = if (isArchived) "Move back to your active plans" else "Hide from active view",
                palette = palette,
                leadingIcon = { tint ->
                    PlanCalIcon(
                        if (isArchived) PlanCalIconName.UNARCHIVE else PlanCalIconName.ARCHIVE,
                        tint = tint,
                        size = 19.dp
                    )
                },
                onClick = {
                    onDismiss()
                    onArchiveToggle()
                },
                testTag = "plan_option_archive"
            )

            DexSheetIconOptionRow(
                title = "Delete plan",
                subtitle = "Saved calculations stay in your library",
                palette = palette,
                isDanger = true,
                leadingIcon = { tint ->
                    HtmlIcon(HtmlIconName.TRASH, tint = tint, size = 19.dp)
                },
                onClick = {
                    onDismiss()
                    onDelete()
                },
                testTag = "plan_option_delete"
            )
        }
    }
}

@Composable
fun BoxScope.DexAddToPlanMenuSheet(
    visible: Boolean,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSelectType: (PlanItemType) -> Unit,
    onScheduleClick: (() -> Unit)? = null
) {
    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "Add to plan",
            subtitle = "Choose what you’d like to add to this workspace.",
            palette = palette
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DexSheetIconOptionRow(
                title = "Note",
                subtitle = "Free text, details or reminders",
                palette = palette,
                leadingIcon = { tint -> PlanCalIcon(PlanCalIconName.NOTE, tint = tint, size = 19.dp) },
                onClick = {
                    onDismiss()
                    onSelectType(PlanItemType.NOTE)
                },
                testTag = "add_plan_type_note"
            )
            DexSheetIconOptionRow(
                title = "Checklist",
                subtitle = "Group of checkable steps",
                palette = palette,
                leadingIcon = { tint -> PlanCalIcon(PlanCalIconName.CHECKLIST, tint = tint, size = 19.dp) },
                onClick = {
                    onDismiss()
                    onSelectType(PlanItemType.CHECKLIST)
                },
                testTag = "add_plan_type_checklist"
            )
            DexSheetIconOptionRow(
                title = "Task",
                subtitle = "Action item with optional due date",
                palette = palette,
                leadingIcon = { tint -> PlanCalIcon(PlanCalIconName.TASK, tint = tint, size = 19.dp) },
                onClick = {
                    onDismiss()
                    onSelectType(PlanItemType.TASK)
                },
                testTag = "add_plan_type_task"
            )
            DexSheetIconOptionRow(
                title = "Saved calculation",
                subtitle = "Attach a calculation from your library",
                palette = palette,
                leadingIcon = { tint -> HtmlIcon(HtmlIconName.CALC, tint = tint, size = 19.dp) },
                onClick = {
                    onDismiss()
                    onSelectType(PlanItemType.CALCULATION)
                },
                testTag = "add_plan_type_calculation"
            )
            DexSheetIconOptionRow(
                title = "Metric",
                subtitle = "Target figure, budget or milestone",
                palette = palette,
                leadingIcon = { tint -> PlanCalIcon(PlanCalIconName.TREND, tint = tint, size = 19.dp) },
                onClick = {
                    onDismiss()
                    onSelectType(PlanItemType.METRIC)
                },
                testTag = "add_plan_type_metric"
            )
            if (onScheduleClick != null) {
                DexSheetIconOptionRow(
                    title = "Schedule and milestone",
                    subtitle = "Calendar deadline, payment or review",
                    palette = palette,
                    leadingIcon = { tint -> HtmlIcon(HtmlIconName.CAL, tint = tint, size = 19.dp) },
                    onClick = {
                        onDismiss()
                        onScheduleClick()
                    },
                    testTag = "add_plan_type_schedule"
                )
            }
        }
    }
}

@Composable
fun BoxScope.DexAddNoteSheet(
    visible: Boolean,
    initialTitle: String = "",
    initialBody: String = "",
    isEditing: Boolean = false,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String) -> Unit
) {
    var title by remember(visible, initialTitle) { mutableStateOf(initialTitle) }
    var body by remember(visible, initialBody) { mutableStateOf(initialBody) }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = if (isEditing) "Edit note" else "New note",
            subtitle = "Keep key context, decisions or terms alongside your numbers.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DexLabeledInput(
                value = title,
                onValueChange = { if (it.length <= 80) title = it },
                label = "Title (optional)",
                placeholder = "e.g., Filing reminders",
                palette = palette,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "note_title_input"
            )

            DexLabeledInput(
                value = body,
                onValueChange = { if (it.length <= 1000) body = it },
                label = "Note",
                placeholder = "Write your notes or details here…",
                palette = palette,
                singleLine = false,
                minHeight = 112.dp,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "note_body_input"
            )

            DexPrimaryPillButton(
                text = if (isEditing) "Update note" else "Save note",
                palette = palette,
                height = 54.dp,
                enabled = body.isNotBlank() || title.isNotBlank(),
                onClick = {
                    if (body.isNotBlank() || title.isNotBlank()) {
                        onSave(title.trim(), body.trim())
                    }
                },
                testTag = "note_save_button"
            )
        }
    }
}

@Composable
fun BoxScope.DexAddChecklistSheet(
    visible: Boolean,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSave: (title: String, initialItems: List<String>) -> Unit
) {
    var title by remember(visible) { mutableStateOf("") }
    var itemsText by remember(visible) { mutableStateOf("") }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "New checklist",
            subtitle = "Add a group of items to check off as you go.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DexLabeledInput(
                value = title,
                onValueChange = { if (it.length <= 80) title = it },
                label = "Checklist title",
                placeholder = "e.g., Required documents",
                palette = palette,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "checklist_title_input"
            )

            DexLabeledInput(
                value = itemsText,
                onValueChange = { itemsText = it },
                label = "Items (one per line)",
                placeholder = "W-2 form\nBank statements\nTax receipts",
                palette = palette,
                singleLine = false,
                minHeight = 116.dp,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "checklist_items_input"
            )

            DexPrimaryPillButton(
                text = "Create checklist",
                palette = palette,
                height = 54.dp,
                enabled = title.isNotBlank() || itemsText.isNotBlank(),
                onClick = {
                    val parsed = itemsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                    val groupTitle = title.trim().ifBlank { "Checklist" }
                    onSave(groupTitle, parsed)
                },
                testTag = "checklist_save_button"
            )
        }
    }
}

@Composable
fun BoxScope.DexAddTaskSheet(
    visible: Boolean,
    initialTitle: String = "",
    initialDescription: String = "",
    initialDueDate: Long? = null,
    isEditing: Boolean = false,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, dueDate: Long?) -> Unit
) {
    var title by remember(visible, initialTitle) { mutableStateOf(initialTitle) }
    var description by remember(visible, initialDescription) { mutableStateOf(initialDescription) }
    var selectedDueDate by remember(visible, initialDueDate) { mutableStateOf(initialDueDate) }
    var showDatePicker by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = if (isEditing) "Edit task" else "New task",
            subtitle = "Track an action item with an optional due date.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DexLabeledInput(
                value = title,
                onValueChange = { if (it.length <= 120) title = it },
                label = "Task title",
                placeholder = "e.g., Review deductible expenses",
                palette = palette,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "task_title_input"
            )

            DexLabeledInput(
                value = description,
                onValueChange = { if (it.length <= 280) description = it },
                label = "Details (optional)",
                placeholder = "Additional context or notes…",
                palette = palette,
                singleLine = false,
                minHeight = 88.dp,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "task_desc_input"
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Due date",
                        modifier = Modifier.padding(start = 6.dp),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                    if (selectedDueDate != null) {
                        Text(
                            text = dateFormatter.format(Date(selectedDueDate!!)),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.green
                            )
                        )
                    }
                }

                val now = remember(visible) { System.currentTimeMillis() }
                val chips = listOf(
                    "None" to null,
                    "In 3 days" to (now + 3 * 86400_000L),
                    "In 1 week" to (now + 7 * 86400_000L),
                    "In 1 month" to (now + 30 * 86400_000L)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    chips.forEach { (label, ts) ->
                        val isSelected = (selectedDueDate == null && ts == null) ||
                            (selectedDueDate != null && ts != null && kotlin.math.abs(selectedDueDate!! - ts) < 86400_000L)
                        DexFilterChipPill(
                            label = label,
                            selected = isSelected,
                            palette = palette,
                            unselectedColor = palette.s2,
                            showCheckWhenSelected = false,
                            onClick = { selectedDueDate = ts }
                        )
                    }

                    DexFilterChipPill(
                        label = "Pick date",
                        selected = false,
                        palette = palette,
                        unselectedColor = palette.s2,
                        leadingIcon = { tint -> HtmlIcon(HtmlIconName.CAL, tint = tint, size = 14.dp) },
                        onClick = { showDatePicker = true }
                    )
                }
            }

            DexPrimaryPillButton(
                text = if (isEditing) "Update task" else "Save task",
                palette = palette,
                height = 54.dp,
                enabled = title.isNotBlank(),
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title.trim(), description.trim(), selectedDueDate)
                    }
                },
                testTag = "task_save_button"
            )
        }
    }

    if (showDatePicker) {
        DexDatePickerDialog(
            initialDateMillis = selectedDueDate ?: System.currentTimeMillis(),
            onDateSelected = { selectedDueDate = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
fun BoxScope.DexAddCalculationSheet(
    visible: Boolean,
    savedCalculations: List<SavedCalculation>,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSelectCalculation: (SavedCalculation) -> Unit
) {
    var searchQuery by remember(visible) { mutableStateOf("") }

    val filtered = remember(savedCalculations, searchQuery) {
        if (searchQuery.isBlank()) {
            savedCalculations
        } else {
            savedCalculations.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.calculatorTitle.contains(searchQuery, ignoreCase = true) ||
                    it.inputsSummary.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "Attach calculation",
            subtitle = "Link a saved result so you can open or track it here.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DexLabeledInput(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "",
                placeholder = "Search saved calculations…",
                palette = palette,
                minHeight = 50.dp,
                leadingIcon = { tint -> HtmlIcon(HtmlIconName.SEARCH, tint = tint, size = 18.dp) }
            )

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (savedCalculations.isEmpty()) {
                            "No saved calculations yet. Save a calculation result first."
                        } else {
                            "No matching calculations."
                        },
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            color = palette.mu
                        )
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { calc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(palette.s2)
                                .clickable {
                                    onDismiss()
                                    onSelectCalculation(calc)
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HtmlPillBadge(
                                        text = calc.calculatorTitle,
                                        backgroundColor = palette.s3,
                                        textColor = palette.tx
                                    )
                                }
                                Text(
                                    text = calc.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.tx
                                    )
                                )
                                Text(
                                    text = calc.resultSummary.ifBlank { calc.resultState },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        color = palette.green,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.tx),
                                contentAlignment = Alignment.Center
                            ) {
                                PlanCalIcon(
                                    name = PlanCalIconName.PLUS_RAW,
                                    tint = palette.bg,
                                    size = 16.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BoxScope.DexAddMetricSheet(
    visible: Boolean,
    initialLabel: String = "",
    initialValue: String = "",
    initialUnit: String = "",
    isEditing: Boolean = false,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSave: (label: String, value: String, unit: String) -> Unit
) {
    var label by remember(visible, initialLabel) { mutableStateOf(initialLabel) }
    var value by remember(visible, initialValue) { mutableStateOf(initialValue) }
    var unit by remember(visible, initialUnit) { mutableStateOf(initialUnit) }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = if (isEditing) "Edit metric" else "New metric",
            subtitle = "Highlight a target figure, budget cap or key amount.",
            palette = palette
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DexLabeledInput(
                value = label,
                onValueChange = { if (it.length <= 80) label = it },
                label = "Metric label",
                placeholder = "e.g., Target reserve",
                palette = palette,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "metric_label_input"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(2f)) {
                    DexLabeledInput(
                        value = value,
                        onValueChange = { if (it.length <= 30) value = it },
                        label = "Value",
                        placeholder = "e.g., 25,000",
                        palette = palette,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        testTag = "metric_value_input"
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    DexLabeledInput(
                        value = unit,
                        onValueChange = { if (it.length <= 10) unit = it },
                        label = "Prefix",
                        placeholder = "$",
                        palette = palette,
                        testTag = "metric_unit_input"
                    )
                }
            }

            DexPrimaryPillButton(
                text = if (isEditing) "Update metric" else "Save metric",
                palette = palette,
                height = 54.dp,
                enabled = label.isNotBlank() && value.isNotBlank(),
                onClick = {
                    if (label.isNotBlank() && value.isNotBlank()) {
                        onSave(label.trim(), value.trim(), unit.trim())
                    }
                },
                testTag = "metric_save_button"
            )
        }
    }
}

@Composable
fun BoxScope.DexSelectPlanSheet(
    visible: Boolean,
    activePlans: List<PlanWithProgress>,
    selectedPlanId: Long?,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onSelectPlan: (Long) -> Unit
) {
    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "Link to plan",
            subtitle = "Connect this schedule entry to a plan workspace.",
            palette = palette
        )

        if (activePlans.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No active plans yet. Create a plan first to link schedules.",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.mu
                    )
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(activePlans, key = { it.plan.id }) { item ->
                    val planType = PlanType.fromString(item.plan.type)
                    val isSelected = selectedPlanId == item.plan.id
                    DexSheetIconOptionRow(
                        title = item.plan.title,
                        subtitle = planType.displayName,
                        palette = palette,
                        selected = isSelected,
                        leadingIcon = { tint ->
                            PlanCalIcon(
                                name = planTypeIconName(planType),
                                tint = tint,
                                size = 19.dp
                            )
                        },
                        onClick = {
                            onSelectPlan(item.plan.id)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun DexSheetIconOptionRow(
    title: String,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    selected: Boolean = false,
    isDanger: Boolean = false,
    leadingIcon: (@Composable (androidx.compose.ui.graphics.Color) -> Unit)? = null,
    testTag: String? = null
) {
    val iconTint = when {
        isDanger -> palette.red
        selected -> palette.green
        else -> palette.mu
    }
    val iconBg = if (isDanger) palette.dangerIconBg else palette.s2
    val titleColor = if (isDanger) palette.red else palette.tx
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .then(tagMod)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIcon != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                leadingIcon(iconTint)
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor
                )
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = palette.mu
                    )
                )
            }
        }

        if (selected) {
            HtmlIcon(
                name = HtmlIconName.CHECK,
                tint = palette.green,
                size = 20.dp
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
