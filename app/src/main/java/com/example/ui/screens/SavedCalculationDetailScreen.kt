package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.SavedCalculation
import com.example.ui.components.*
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedCalculationDetailScreen(
    calculationId: Long,
    viewModel: MainViewModel,
    onNavigateToCalculator: (String) -> Unit,
    onNavigateToCreatePlan: ((Long) -> Unit)? = null,
    onNavigateToPlanDetail: ((Long) -> Unit)? = null,
    onNavigateToSchedule: ((Long) -> Unit)? = null,
    onNavigateToScheduleDetail: ((String) -> Unit)? = null,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalDexColors.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()

    val activePlans by viewModel.activePlans.collectAsStateWithLifecycle()
    val linkedSchedules by viewModel.getCalendarItemsForSavedCalculation(calculationId).collectAsStateWithLifecycle(initialValue = emptyList())

    var savedItem by remember { mutableStateOf<SavedCalculation?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAddToPlanSheet by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    fun refreshItem() {
        coroutineScope.launch {
            savedItem = viewModel.getSavedCalculation(calculationId)
            isLoading = false
        }
    }

    LaunchedEffect(calculationId) {
        refreshItem()
    }

    Scaffold(
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = savedItem?.title ?: "Saved Calculation",
                        style = DexTypography.h2.copy(color = colors.primaryText),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.primaryText
                        )
                    }
                },
                actions = {
                    if (savedItem != null) {
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Options",
                                    tint = colors.primaryText
                                )
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                modifier = Modifier.background(colors.surface)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Rename",
                                            style = DexTypography.body.copy(color = colors.primaryText)
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = null,
                                            tint = colors.primary
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showRenameSheet = true
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Duplicate",
                                            style = DexTypography.body.copy(color = colors.primaryText)
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = null,
                                            tint = colors.primary
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        coroutineScope.launch {
                                            val newId = viewModel.duplicateSavedCalculation(calculationId)
                                            if (newId != null) {
                                                snackbarHostState.showSnackbar("Calculation duplicated")
                                            }
                                        }
                                    }
                                )

                                HorizontalDivider(color = colors.divider)

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Delete",
                                            style = DexTypography.body.copy(color = Color(0xFFEF4444))
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = Color(0xFFEF4444)
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        showDeleteDialog = true
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background)
            )
        }
    ) { innerPadding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.primary)
            }
        } else {
            val item = savedItem
            if (item == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    DexEmptyState(
                        title = "Calculation not found",
                        description = "This saved calculation may have been deleted.",
                        icon = Icons.Default.ErrorOutline,
                        actionText = "Go back",
                        onActionClick = onBackClick
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(scrollState)
                        .padding(horizontal = DexSpacing.standardPadding)
                        .padding(top = 8.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(DexSpacing.sectionGap)
                ) {
                    // 1. Primary Result Card (Card rule: no border, surface contrast, large radius)
                    DexCard(
                        backgroundColor = colors.surface,
                        cornerRadius = DexRadii.large,
                        padding = DexSpacing.featuredPadding
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(DexRadii.pill))
                                        .background(colors.raisedSurface)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = item.calculatorTitle,
                                        style = DexTypography.meta.copy(
                                            color = colors.primary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    )
                                }

                                Text(
                                    text = formatDetailDate(context, item.updatedAt),
                                    style = DexTypography.meta.copy(color = colors.mutedText)
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Text(
                                text = "RESULT",
                                style = DexTypography.meta.copy(
                                    color = colors.secondaryText,
                                    letterSpacing = 1.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )

                            Text(
                                text = item.resultState.ifBlank { item.resultSummary },
                                style = DexTypography.h1.copy(
                                    color = colors.primaryText,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )

                            if (item.resultSummary.isNotBlank() && item.resultSummary != item.resultState) {
                                Text(
                                    text = item.resultSummary,
                                    style = DexTypography.body.copy(
                                        color = colors.secondaryText,
                                        fontSize = 14.sp
                                    )
                                )
                            }
                        }
                    }

                    // 2. Structured Inputs Breakdown Card
                    if (item.inputsSummary.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(DexSpacing.cardGap)) {
                            DexSectionHeader(
                                title = "Calculation Inputs",
                                subtitle = "Parameters used to generate this result"
                            )

                            DexCard(
                                backgroundColor = colors.surface,
                                cornerRadius = DexRadii.large,
                                padding = DexSpacing.standardPadding
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val inputLines = item.inputsSummary.split("•", ",", ";")
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }

                                    if (inputLines.isEmpty()) {
                                        Text(
                                            text = item.inputsSummary,
                                            style = DexTypography.body.copy(color = colors.primaryText)
                                        )
                                    } else {
                                        inputLines.forEachIndexed { index, line ->
                                            val parts = line.split(":")
                                            if (parts.size >= 2) {
                                                val label = parts[0].trim()
                                                val value = parts.subList(1, parts.size).joinToString(":").trim()
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = DexTypography.meta.copy(color = colors.secondaryText)
                                                    )
                                                    Text(
                                                        text = value,
                                                        style = DexTypography.body.copy(
                                                            color = colors.primaryText,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = line,
                                                    style = DexTypography.body.copy(color = colors.primaryText)
                                                )
                                            }

                                            if (index < inputLines.size - 1) {
                                                HorizontalDivider(color = colors.divider, thickness = 0.8.dp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2b. Scheduled Reminders & Reviews (Phase 4 integration)
                    if (linkedSchedules.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DexSectionHeader(
                                title = "Scheduled Reviews & Dates",
                                subtitle = "${linkedSchedules.size} reminder(s) set",
                                actionText = "+ New",
                                onActionClick = { onNavigateToSchedule?.invoke(item.id) }
                            )

                            linkedSchedules.forEach { schedItem ->
                                CalendarItemRow(
                                    item = schedItem,
                                    onClick = { onNavigateToScheduleDetail?.invoke(schedItem.id) },
                                    onToggleComplete = {
                                        viewModel.toggleCalendarItemCompletion(schedItem, !schedItem.isCompleted)
                                    }
                                )
                            }
                        }
                    }

                    // 3. Primary Actions: Recalculate (Primary), Add to Plan & Share (Secondary)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DexPrimaryButton(
                            text = "Recalculate in ${item.calculatorTitle}",
                            icon = Icons.Default.Refresh,
                            onClick = {
                                viewModel.prepareRecalculate(item)
                                val route = resolveCalculatorRoute(item.calculatorId)
                                onNavigateToCalculator(route)
                            }
                        )

                        DexSecondaryAction(
                            text = "Add to Plan",
                            icon = Icons.Default.AddChart,
                            onClick = {
                                showAddToPlanSheet = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        DexSecondaryAction(
                            text = "Schedule / Set Reminder",
                            icon = Icons.Default.CalendarMonth,
                            onClick = {
                                onNavigateToSchedule?.invoke(item.id)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        DexSecondaryAction(
                            text = "Share Calculation",
                            icon = Icons.Default.Share,
                            onClick = {
                                shareSavedCalculation(context, item)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    // Rename Bottom Sheet / Dialog (Line-based input)
    if (showRenameSheet && savedItem != null) {
        val currentItem = savedItem!!
        SaveCalculationSheet(
            calculatorTitle = currentItem.calculatorTitle,
            defaultName = currentItem.title,
            onDismiss = { showRenameSheet = false },
            onConfirmSave = { newTitle ->
                showRenameSheet = false
                viewModel.renameSavedCalculation(currentItem.id, newTitle, currentItem.calculatorId)
                refreshItem()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Calculation renamed")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog && savedItem != null) {
        val currentItem = savedItem!!
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(DexRadii.large),
            title = {
                Text(
                    text = "Delete calculation?",
                    style = DexTypography.h2.copy(color = colors.primaryText)
                )
            },
            text = {
                Text(
                    text = "\"${currentItem.title}\"\n\nThis saved calculation will be removed from your library.",
                    style = DexTypography.body.copy(color = colors.secondaryText)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteSavedCalculation(currentItem.id, currentItem.calculatorId)
                        onBackClick()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(DexRadii.small)
                ) {
                    Text(
                        text = "Delete",
                        style = DexTypography.label.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(
                        text = "Cancel",
                        style = DexTypography.label.copy(color = colors.secondaryText)
                    )
                }
            }
        )
    }

    // Add to Plan Bottom Sheet
    if (showAddToPlanSheet && savedItem != null) {
        val currentCalc = savedItem!!
        SelectPlanSheet(
            activePlans = activePlans,
            onDismiss = { showAddToPlanSheet = false },
            onSelectPlan = { selectedPlanId ->
                showAddToPlanSheet = false
                viewModel.addCalculationToPlan(selectedPlanId, currentCalc.id) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Added to Plan")
                    }
                }
                onNavigateToPlanDetail?.invoke(selectedPlanId)
            },
            onCreateNewPlan = {
                showAddToPlanSheet = false
                if (onNavigateToCreatePlan != null) {
                    onNavigateToCreatePlan(currentCalc.id)
                }
            }
        )
    }
}

private fun resolveCalculatorRoute(calcId: String): String {
    return when (calcId) {
        "CURRENCY" -> NavRoutes.CALC_CURRENCY
        "SALARY" -> NavRoutes.CALC_SALARY
        "COMPOUND" -> NavRoutes.CALC_COMPOUND
        "LOAN" -> NavRoutes.CALC_LOAN
        "MORTGAGE" -> NavRoutes.CALC_MORTGAGE
        "MARGIN" -> NavRoutes.CALC_MARGIN
        "ROI" -> NavRoutes.CALC_ROI
        "BREAKEVEN" -> NavRoutes.CALC_BREAKEVEN
        "DISCOUNT" -> NavRoutes.CALC_DISCOUNT
        "PERCENTAGE" -> NavRoutes.CALC_PERCENTAGE
        else -> NavRoutes.CALC_TAX
    }
}

private fun shareSavedCalculation(context: Context, item: SavedCalculation) {
    val shareText = buildString {
        appendLine("📊 ${item.title}")
        appendLine(item.calculatorTitle)
        appendLine()
        if (item.inputsSummary.isNotBlank()) {
            appendLine("Inputs:")
            appendLine(item.inputsSummary)
            appendLine()
        }
        appendLine("Result:")
        appendLine(item.resultSummary.ifBlank { item.resultState })
        appendLine()
        appendLine("Calculated with DexCalc")
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, "Share Calculation"))
}

private fun formatDetailDate(context: Context, timestamp: Long): String {
    val sdf = java.text.SimpleDateFormat("MMM d, yyyy • h:mm a", java.util.Locale.getDefault())
    return sdf.format(java.util.Date(timestamp))
}
