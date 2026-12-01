package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.PlanItemType
import com.example.data.db.SavedCalculation
import com.example.data.repository.PlanWithProgress
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlanMenuSheet(
    onDismiss: () -> Unit,
    onSelectType: (PlanItemType) -> Unit,
    onScheduleClick: (() -> Unit)? = null
) {
    val colors = LocalDexColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add to plan",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanItemTypeOption(
                    title = "Note",
                    subtitle = "Free text, details, or reminders",
                    icon = Icons.Default.EditNote,
                    onClick = {
                        onDismiss()
                        onSelectType(PlanItemType.NOTE)
                    }
                )

                PlanItemTypeOption(
                    title = "Checklist",
                    subtitle = "Group of checkable items",
                    icon = Icons.Default.Checklist,
                    onClick = {
                        onDismiss()
                        onSelectType(PlanItemType.CHECKLIST)
                    }
                )

                PlanItemTypeOption(
                    title = "Task",
                    subtitle = "Action item with optional due date",
                    icon = Icons.Default.TaskAlt,
                    onClick = {
                        onDismiss()
                        onSelectType(PlanItemType.TASK)
                    }
                )

                PlanItemTypeOption(
                    title = "Calculation",
                    subtitle = "Attach an existing saved calculation",
                    icon = Icons.Default.Calculate,
                    onClick = {
                        onDismiss()
                        onSelectType(PlanItemType.CALCULATION)
                    }
                )

                PlanItemTypeOption(
                    title = "Metric",
                    subtitle = "Target figure, budget, or milestone",
                    icon = Icons.Default.TrendingUp,
                    onClick = {
                        onDismiss()
                        onSelectType(PlanItemType.METRIC)
                    }
                )

                if (onScheduleClick != null) {
                    PlanItemTypeOption(
                        title = "Schedule & Milestone",
                        subtitle = "Calendar deadline, payment, or review",
                        icon = Icons.Default.CalendarMonth,
                        onClick = {
                            onDismiss()
                            onScheduleClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanItemTypeOption(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val colors = LocalDexColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DexRadii.small))
            .background(colors.raisedSurface)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = DexTypography.title.copy(
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = subtitle,
                style = DexTypography.meta.copy(color = colors.secondaryText)
            )
        }
    }
}

// -------------------------------------------------------------
// 1. ADD NOTE SHEET
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddNoteSheet(
    initialTitle: String = "",
    initialBody: String = "",
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String) -> Unit
) {
    val colors = LocalDexColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var body by remember { mutableStateOf(initialBody) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = if (isEditing) "Edit Note" else "Add Note",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            DexLineInput(
                value = title,
                onValueChange = { if (it.length <= 80) title = it },
                label = "Title (Optional)",
                placeholder = "e.g., Filing Reminders"
            )

            DexLineInput(
                value = body,
                onValueChange = { if (it.length <= 1000) body = it },
                label = "Note Body",
                placeholder = "Write your notes or reminders here..."
            )

            DexPrimaryButton(
                text = if (isEditing) "Update Note" else "Save Note",
                onClick = {
                    if (body.isNotBlank() || title.isNotBlank()) {
                        onSave(title, body)
                    }
                },
                enabled = body.isNotBlank() || title.isNotBlank()
            )
        }
    }
}

// -------------------------------------------------------------
// 2. ADD CHECKLIST SHEET
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddChecklistSheet(
    onDismiss: () -> Unit,
    onSave: (title: String, initialItems: List<String>) -> Unit
) {
    val colors = LocalDexColors.current
    var title by remember { mutableStateOf("") }
    var itemsText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Add Checklist",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            DexLineInput(
                value = title,
                onValueChange = { if (it.length <= 80) title = it },
                label = "Checklist Group Title",
                placeholder = "e.g., Documents, Requirements, Steps"
            )

            DexLineInput(
                value = itemsText,
                onValueChange = { itemsText = it },
                label = "Items (One per line)",
                placeholder = "W-2 Form\nReceipts\nBank statements"
            )

            DexPrimaryButton(
                text = "Create Checklist",
                onClick = {
                    val parsedItems = itemsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                    val groupTitle = title.ifBlank { "Checklist" }
                    onSave(groupTitle, parsedItems)
                },
                enabled = title.isNotBlank() || itemsText.isNotBlank()
            )
        }
    }
}

// -------------------------------------------------------------
// 3. ADD TASK SHEET
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskSheet(
    initialTitle: String = "",
    initialDescription: String = "",
    initialDueDate: Long? = null,
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, dueDate: Long?) -> Unit
) {
    val colors = LocalDexColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var description by remember { mutableStateOf(initialDescription) }
    var selectedDueDate by remember { mutableStateOf(initialDueDate) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = if (isEditing) "Edit Task" else "Add Task",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            DexLineInput(
                value = title,
                onValueChange = { if (it.length <= 120) title = it },
                label = "Task Title",
                placeholder = "e.g., Review deductible expenses"
            )

            DexLineInput(
                value = description,
                onValueChange = { if (it.length <= 280) description = it },
                label = "Details (Optional)",
                placeholder = "Additional context or notes..."
            )

            // Due Date Quick Selection
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Due Date (Optional)",
                    style = DexTypography.label.copy(color = colors.secondaryText)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val now = System.currentTimeMillis()
                    val calendar = Calendar.getInstance()

                    val chips = listOf(
                        "None" to null,
                        "In 3 Days" to (now + 3 * 86400_000L),
                        "In 1 Week" to (now + 7 * 86400_000L),
                        "In 1 Month" to (now + 30 * 86400_000L)
                    )

                    chips.forEach { (label, timestamp) ->
                        val isSelected = (selectedDueDate == null && timestamp == null) ||
                                (selectedDueDate != null && timestamp != null && Math.abs(selectedDueDate!! - timestamp) < 86400_000L)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(DexRadii.pill))
                                .background(if (isSelected) colors.primary else colors.raisedSurface)
                                .clickable { selectedDueDate = timestamp }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = DexTypography.meta.copy(
                                    color = if (isSelected) colors.primaryText else colors.secondaryText,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }

            DexPrimaryButton(
                text = if (isEditing) "Update Task" else "Save Task",
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title, description, selectedDueDate)
                    }
                },
                enabled = title.isNotBlank()
            )
        }
    }
}

// -------------------------------------------------------------
// 4. ADD CALCULATION SHEET (Picks from user's Saved Calculations)
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCalculationSheet(
    savedCalculations: List<SavedCalculation>,
    onDismiss: () -> Unit,
    onSelectCalculation: (SavedCalculation) -> Unit
) {
    val colors = LocalDexColors.current
    var searchQuery by remember { mutableStateOf("") }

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Attach Saved Calculation",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            DexSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search saved calculations..."
            )

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (savedCalculations.isEmpty()) "No saved calculations found. Calculate and save a result first." else "No matching calculations.",
                        style = DexTypography.body.copy(color = colors.mutedText)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { calc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(DexRadii.small))
                                .background(colors.raisedSurface)
                                .clickable {
                                    onDismiss()
                                    onSelectCalculation(calc)
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(DexRadii.pill))
                                            .background(colors.surface)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = calc.calculatorTitle,
                                            style = DexTypography.meta.copy(
                                                color = colors.primary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                    Text(
                                        text = calc.title,
                                        style = DexTypography.title.copy(
                                            color = colors.primaryText,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }

                                Text(
                                    text = calc.resultSummary.ifBlank { calc.resultState },
                                    style = DexTypography.body.copy(
                                        color = colors.secondaryText,
                                        fontSize = 13.sp
                                    )
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.AddCircleOutline,
                                contentDescription = "Attach",
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// 5. ADD METRIC SHEET
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMetricSheet(
    initialLabel: String = "",
    initialValue: String = "",
    initialUnit: String = "",
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (label: String, value: String, unit: String) -> Unit
) {
    val colors = LocalDexColors.current
    var label by remember { mutableStateOf(initialLabel) }
    var value by remember { mutableStateOf(initialValue) }
    var unit by remember { mutableStateOf(initialUnit) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = if (isEditing) "Edit Metric" else "Add Metric",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            DexLineInput(
                value = label,
                onValueChange = { if (it.length <= 80) label = it },
                label = "Metric Label",
                placeholder = "e.g., Estimated Income, Target Savings, Budget"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.weight(2f)) {
                    DexLineInput(
                        value = value,
                        onValueChange = { if (it.length <= 30) value = it },
                        label = "Value",
                        placeholder = "e.g., 85,000"
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    DexLineInput(
                        value = unit,
                        onValueChange = { if (it.length <= 10) unit = it },
                        label = "Unit / Prefix",
                        placeholder = "$"
                    )
                }
            }

            DexPrimaryButton(
                text = if (isEditing) "Update Metric" else "Save Metric",
                onClick = {
                    if (label.isNotBlank() && value.isNotBlank()) {
                        onSave(label, value, unit)
                    }
                },
                enabled = label.isNotBlank() && value.isNotBlank()
            )
        }
    }
}

// -------------------------------------------------------------
// 6. SELECT PLAN SHEET (Used from Saved Calculation Detail)
// -------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectPlanSheet(
    activePlans: List<PlanWithProgress>,
    onDismiss: () -> Unit,
    onSelectPlan: (planId: Long) -> Unit,
    onCreateNewPlan: () -> Unit
) {
    val colors = LocalDexColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DexSpacing.standardPadding)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add Calculation to Plan",
                style = DexTypography.h2.copy(color = colors.primaryText)
            )

            // Option 1: Create New Plan
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(DexRadii.small))
                    .background(colors.primary)
                    .clickable {
                        onDismiss()
                        onCreateNewPlan()
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = colors.primaryText
                )
                Text(
                    text = "Create New Plan",
                    style = DexTypography.label.copy(
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            if (activePlans.isNotEmpty()) {
                Text(
                    text = "Or choose an existing plan:",
                    style = DexTypography.meta.copy(color = colors.secondaryText)
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(activePlans, key = { it.plan.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(DexRadii.small))
                                .background(colors.raisedSurface)
                                .clickable {
                                    onDismiss()
                                    onSelectPlan(item.plan.id)
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = item.plan.title,
                                    style = DexTypography.title.copy(
                                        color = colors.primaryText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                Text(
                                    text = item.plan.type.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                                    style = DexTypography.meta.copy(color = colors.secondaryText)
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = colors.mutedText
                            )
                        }
                    }
                }
            }
        }
    }
}
