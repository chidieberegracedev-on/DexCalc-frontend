package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.calendar.CalendarItem
import com.example.data.db.SavedCalculation
import com.example.data.repository.PlanWithProgress
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.navigation.NavRoutes
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface SavedDetailSheet {
    data object Options : SavedDetailSheet
    data object Rename : SavedDetailSheet
    data object DeleteConfirm : SavedDetailSheet
    data object AddToPlan : SavedDetailSheet
}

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
    val clipboardManager = LocalClipboardManager.current
    val palette = rememberMoreSettingsPalette()
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val activePlans by viewModel.activePlans.collectAsStateWithLifecycle()
    val linkedSchedules by viewModel
        .getCalendarItemsForSavedCalculation(calculationId)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var savedItem by remember { mutableStateOf<SavedCalculation?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf<SavedDetailSheet?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var copiedResult by remember { mutableStateOf(false) }

    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank()) {
            delay(1900L)
            toastMessage = null
        }
    }

    LaunchedEffect(copiedResult) {
        if (copiedResult) {
            delay(1800L)
            copiedResult = false
        }
    }

    fun refreshItem() {
        coroutineScope.launch {
            savedItem = viewModel.getSavedCalculation(calculationId)
            isLoading = false
        }
    }

    LaunchedEffect(calculationId) {
        refreshItem()
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("saved_calc_detail_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = palette.tx,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                savedItem == null -> {
                    SavedCalculationNotFoundState(
                        palette = palette,
                        onBackClick = onBackClick,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp)
                    )
                }

                else -> {
                    val item = savedItem!!
                    val primaryResultText = item.resultState.ifBlank { item.resultSummary }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(
                                top = contentTopOffset,
                                start = 20.dp,
                                end = 20.dp,
                                bottom = 48.dp + navBottomPadding
                            )
                    ) {
                        // Top metadata pills & title
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HtmlPillBadge(
                                text = item.calculatorTitle,
                                backgroundColor = palette.s2,
                                textColor = palette.mu
                            )
                            Text(
                                text = formatDetailDate(item.updatedAt),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.mu
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = item.title,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 28.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.84).sp,
                                color = palette.tx
                            )
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // 1. Hero Result Card
                        SavedDetailResultCard(
                            primaryResult = primaryResultText,
                            secondarySummary = item.resultSummary.takeIf {
                                it.isNotBlank() && it != item.resultState
                            },
                            copied = copiedResult,
                            palette = palette,
                            onCopyClick = {
                                val copyValue = item.resultSummary.ifBlank { item.resultState }
                                clipboardManager.setText(AnnotatedString(copyValue))
                                copiedResult = true
                                toastMessage = "Result copied"
                            }
                        )

                        // 2. Inputs Breakdown Card
                        if (item.inputsSummary.isNotBlank()) {
                            HtmlSectionLabel(text = "Inputs", palette = palette)
                            SavedDetailInputsCard(
                                inputsSummary = item.inputsSummary,
                                palette = palette
                            )
                        }

                        // 3. Scheduled Reminders & Reviews
                        if (linkedSchedules.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, end = 2.dp, top = 26.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Scheduled reminders",
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.mu
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(palette.s1)
                                        .clickable { onNavigateToSchedule?.invoke(item.id) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("detail_add_reminder_pill")
                                ) {
                                    Text(
                                        text = "Add new",
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tx
                                        )
                                    )
                                }
                            }

                            HtmlGroupedCard(palette = palette) {
                                linkedSchedules.forEachIndexed { idx, schedItem ->
                                    SavedDetailScheduleRow(
                                        item = schedItem,
                                        showTopDivider = idx > 0,
                                        palette = palette,
                                        onClick = { onNavigateToScheduleDetail?.invoke(schedItem.id) },
                                        onToggleComplete = {
                                            viewModel.toggleCalendarItemCompletion(
                                                schedItem,
                                                !schedItem.isCompleted
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // 4. Primary White Pill CTA: Recalculate
                        HtmlActionButton(
                            text = "Recalculate in ${item.calculatorTitle}",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            testTag = "saved_calc_recalculate_button",
                            modifier = Modifier.height(56.dp),
                            onClick = {
                                viewModel.prepareRecalculate(item)
                                val route = resolveCalculatorRoute(item.calculatorId)
                                onNavigateToCalculator(route)
                            }
                        )

                        // 5. Grouped Secondary Actions
                        HtmlSectionLabel(text = "Actions", palette = palette)
                        HtmlGroupedCard(palette = palette) {
                            HtmlCardRow(
                                title = "Add to plan",
                                subtitle = "Link this calculation to an active financial plan",
                                icon = HtmlIconName.CLIP,
                                showChevron = true,
                                showTopDivider = false,
                                palette = palette,
                                testTag = "saved_calc_add_to_plan_row",
                                onClick = { activeSheet = SavedDetailSheet.AddToPlan }
                            )
                            HtmlCardRow(
                                title = "Set a reminder",
                                subtitle = "Schedule a check-in or payment review date",
                                icon = HtmlIconName.CAL,
                                showChevron = true,
                                showTopDivider = true,
                                palette = palette,
                                testTag = "saved_calc_schedule_row",
                                onClick = { onNavigateToSchedule?.invoke(item.id) }
                            )
                            HtmlCardRow(
                                title = "Share summary",
                                subtitle = "Send inputs and result as plain text",
                                icon = HtmlIconName.SHARE,
                                showChevron = true,
                                showTopDivider = true,
                                palette = palette,
                                testTag = "saved_calc_share_row",
                                onClick = { shareSavedCalculation(context, item) }
                            )
                        }
                    }
                }
            }

            // Top Fading Bar
            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "saved_calc_detail_back_button",
                        onClick = onBackClick
                    )
                },
                trailingAction = {
                    if (savedItem != null) {
                        HtmlCircleIconButton(
                            icon = HtmlIconName.MORE,
                            palette = palette,
                            contentDescription = "Options",
                            testTag = "saved_calc_detail_options_button",
                            onClick = { activeSheet = SavedDetailSheet.Options }
                        )
                    }
                }
            )

            // Floating Glass Sheet — Options Menu
            val currentItem = savedItem
            HtmlFloatingBottomSheet(
                visible = activeSheet == SavedDetailSheet.Options && currentItem != null,
                palette = palette,
                onDismiss = { activeSheet = null }
            ) {
                if (currentItem != null) {
                    HtmlSheetHeader(
                        title = currentItem.title,
                        subtitle = currentItem.calculatorTitle,
                        palette = palette
                    )

                    HtmlGroupedCard(palette = palette) {
                        HtmlCardRow(
                            title = "Rename",
                            subtitle = "Give this saved result a clearer title",
                            icon = HtmlIconName.TYPE,
                            showChevron = true,
                            showTopDivider = false,
                            palette = palette,
                            testTag = "saved_calc_option_rename",
                            onClick = { activeSheet = SavedDetailSheet.Rename }
                        )
                        HtmlCardRow(
                            title = "Duplicate",
                            subtitle = "Save a copy you can adjust separately",
                            icon = HtmlIconName.COPY,
                            showChevron = true,
                            showTopDivider = true,
                            palette = palette,
                            testTag = "saved_calc_option_duplicate",
                            onClick = {
                                activeSheet = null
                                coroutineScope.launch {
                                    val newId = viewModel.duplicateSavedCalculation(calculationId)
                                    if (newId != null) {
                                        toastMessage = "Calculation duplicated"
                                    }
                                }
                            }
                        )
                        HtmlCardRow(
                            title = "Delete",
                            subtitle = "Remove permanently from your saved library",
                            icon = HtmlIconName.TRASH,
                            isDanger = true,
                            showTopDivider = true,
                            palette = palette,
                            testTag = "saved_calc_option_delete",
                            onClick = { activeSheet = SavedDetailSheet.DeleteConfirm }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    HtmlActionButton(
                        text = "Cancel",
                        variant = HtmlButtonVariant.SECONDARY,
                        palette = palette,
                        testTag = "saved_calc_options_cancel",
                        onClick = { activeSheet = null }
                    )
                }
            }

            // Floating Glass Sheet — Rename Calculation
            HtmlFloatingBottomSheet(
                visible = activeSheet == SavedDetailSheet.Rename && currentItem != null,
                palette = palette,
                onDismiss = { activeSheet = null }
            ) {
                if (currentItem != null) {
                    RenameCalculationSheetContent(
                        initialTitle = currentItem.title,
                        palette = palette,
                        onCancel = { activeSheet = null },
                        onSave = { newTitle ->
                            activeSheet = null
                            viewModel.renameSavedCalculation(
                                currentItem.id,
                                newTitle,
                                currentItem.calculatorId
                            )
                            refreshItem()
                            toastMessage = "Calculation renamed"
                        }
                    )
                }
            }

            // Floating Glass Sheet — Delete Confirmation
            HtmlFloatingBottomSheet(
                visible = activeSheet == SavedDetailSheet.DeleteConfirm && currentItem != null,
                palette = palette,
                onDismiss = { activeSheet = null }
            ) {
                if (currentItem != null) {
                    HtmlSheetHeader(
                        title = "Delete this calculation?",
                        subtitle = "“${currentItem.title}” will be removed from your saved library. This can’t be undone.",
                        palette = palette
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Cancel",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            testTag = "saved_calc_delete_cancel",
                            modifier = Modifier.weight(1f),
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = "Delete",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            testTag = "saved_calc_delete_confirm",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                activeSheet = null
                                viewModel.deleteSavedCalculation(
                                    currentItem.id,
                                    currentItem.calculatorId
                                )
                                onBackClick()
                            }
                        )
                    }
                }
            }

            // Floating Glass Sheet — Add to Plan
            HtmlFloatingBottomSheet(
                visible = activeSheet == SavedDetailSheet.AddToPlan && currentItem != null,
                palette = palette,
                onDismiss = { activeSheet = null }
            ) {
                if (currentItem != null) {
                    AddToPlanSheetContent(
                        activePlans = activePlans,
                        palette = palette,
                        onSelectPlan = { selectedPlanId ->
                            activeSheet = null
                            viewModel.addCalculationToPlan(selectedPlanId, currentItem.id) {
                                toastMessage = "Added to plan"
                            }
                            onNavigateToPlanDetail?.invoke(selectedPlanId)
                        },
                        onCreateNewPlan = {
                            activeSheet = null
                            onNavigateToCreatePlan?.invoke(currentItem.id)
                        },
                        onCancel = { activeSheet = null }
                    )
                }
            }

            // Top Floating Pill Toast
            HtmlTopToastOverlay(
                message = toastMessage,
                palette = palette
            )
        }
    }
}

@Composable
private fun SavedDetailResultCard(
    primaryResult: String,
    secondarySummary: String?,
    copied: Boolean,
    palette: MoreSettingsPalette,
    onCopyClick: () -> Unit
) {
    val copyInteraction = remember { MutableInteractionSource() }
    val copyPressed by copyInteraction.collectIsPressedAsState()
    val copyScale by animateFloatAsState(
        targetValue = if (copyPressed) 0.95f else 1f,
        animationSpec = tween(110),
        label = "copyScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Result",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )

            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = copyScale
                        scaleY = copyScale
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.s2)
                    .clickable(
                        interactionSource = copyInteraction,
                        indication = null,
                        onClick = onCopyClick
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("saved_calc_copy_result_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HtmlIcon(
                    name = if (copied) HtmlIconName.CHECK else HtmlIconName.COPY,
                    tint = if (copied) palette.green else palette.tx,
                    size = 14.dp
                )
                Text(
                    text = if (copied) "Copied" else "Copy",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (copied) palette.green else palette.tx
                    )
                )
            }
        }

        Text(
            text = primaryResult,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.56).sp,
                color = palette.tx
            )
        )

        if (!secondarySummary.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
            Text(
                text = secondarySummary,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )
        }
    }
}

@Composable
private fun SavedDetailInputsCard(
    inputsSummary: String,
    palette: MoreSettingsPalette
) {
    val inputLines = remember(inputsSummary) {
        inputsSummary
            .split("•", ",", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    HtmlGroupedCard(palette = palette) {
        if (inputLines.isEmpty()) {
            Text(
                text = inputsSummary,
                modifier = Modifier.padding(18.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = palette.tx
                )
            )
        } else {
            inputLines.forEachIndexed { index, line ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.s2)
                    )
                }

                val colonIdx = line.indexOf(':')
                if (colonIdx in 1 until line.length - 1) {
                    val label = line.substring(0, colonIdx).trim()
                    val value = line.substring(colonIdx + 1).trim()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                        Text(
                            text = value,
                            textAlign = TextAlign.End,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tx
                            )
                        )
                    }
                } else {
                    Text(
                        text = line,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.tx
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedDetailScheduleRow(
    item: CalendarItem,
    showTopDivider: Boolean,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    onToggleComplete: () -> Unit
) {
    val monthText = remember(item.startAt) {
        SimpleDateFormat("MMM", Locale.getDefault()).format(Date(item.startAt)).uppercase(Locale.getDefault())
    }
    val dayText = remember(item.startAt) {
        SimpleDateFormat("d", Locale.getDefault()).format(Date(item.startAt))
    }
    val subtitleText = remember(item.startAt, item.allDay, item.recurrence) {
        val timePart = if (item.allDay) {
            "All day"
        } else {
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(item.startAt))
        }
        val recurrencePart = item.recurrence
            .takeIf { it.isNotBlank() && !it.equals("NONE", ignoreCase = true) }
            ?.let { raw ->
                if (raw.startsWith("CUSTOM:")) "Custom repeat"
                else raw.lowercase(Locale.getDefault()).replaceFirstChar { it.uppercase() }
            }
        if (recurrencePart != null) "$timePart · $recurrencePart" else timePart
    }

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
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 44dp Date Tile (Dex Design Language: radius 14, month caption + day number)
            Column(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.s2),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = monthText,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        color = palette.mu
                    )
                )
                Text(
                    text = dayText,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.tx
                    )
                )
            }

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
                Text(
                    text = subtitleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }

            // Completion toggle with generous 44dp touch target
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleComplete)
                    .semantics {
                        contentDescription = if (item.isCompleted) "Mark incomplete" else "Mark complete"
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (item.isCompleted) palette.green else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (item.isCompleted) palette.green else palette.s3,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isCompleted) {
                        HtmlIcon(
                            name = HtmlIconName.CHECK,
                            tint = palette.bg,
                            size = 14.dp,
                            strokeWidthFactor = 2.4f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameCalculationSheetContent(
    initialTitle: String,
    palette: MoreSettingsPalette,
    onCancel: () -> Unit,
    onSave: (String) -> Unit
) {
    var titleInput by remember(initialTitle) { mutableStateOf(initialTitle) }
    var isFocused by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }

    HtmlSheetHeader(
        title = "Rename calculation",
        subtitle = "Choose a clear title so it’s easy to find later.",
        palette = palette
    )

    val borderColor = when {
        showError -> palette.red
        isFocused -> palette.s3
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s2)
            .border(1.5.dp, borderColor, RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = titleInput,
            onValueChange = {
                titleInput = it
                if (showError && it.isNotBlank()) showError = false
            },
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = palette.tx
            ),
            cursorBrush = SolidColor(palette.tx),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused }
                .testTag("saved_calc_rename_input"),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (titleInput.isEmpty()) {
                        Text(
                            text = "Enter a name",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                color = palette.mu
                            )
                        )
                    }
                    innerTextField()
                }
            }
        )
    }

    if (showError) {
        Text(
            text = "Enter a title before saving.",
            modifier = Modifier.padding(start = 18.dp, top = 6.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = palette.red
            )
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HtmlActionButton(
            text = "Cancel",
            variant = HtmlButtonVariant.SECONDARY,
            palette = palette,
            testTag = "saved_calc_rename_cancel",
            modifier = Modifier.weight(1f),
            onClick = onCancel
        )
        HtmlActionButton(
            text = "Save",
            variant = HtmlButtonVariant.PRIMARY,
            palette = palette,
            testTag = "saved_calc_rename_save",
            modifier = Modifier.weight(1f),
            onClick = {
                val trimmed = titleInput.trim()
                if (trimmed.isEmpty()) {
                    showError = true
                } else {
                    onSave(trimmed)
                }
            }
        )
    }
}

@Composable
private fun AddToPlanSheetContent(
    activePlans: List<PlanWithProgress>,
    palette: MoreSettingsPalette,
    onSelectPlan: (Long) -> Unit,
    onCreateNewPlan: () -> Unit,
    onCancel: () -> Unit
) {
    HtmlSheetHeader(
        title = "Add to a plan",
        subtitle = if (activePlans.isNotEmpty()) {
            "Pick an existing plan or start a new one from this result."
        } else {
            "You don’t have an active plan yet. Start one using this calculation."
        },
        palette = palette
    )

    if (activePlans.isNotEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            activePlans.forEach { planItem ->
                val formattedType = planItem.plan.type
                    .replace("_", " ")
                    .lowercase(Locale.getDefault())
                    .replaceFirstChar { it.uppercase() }

                HtmlSheetOptionRow(
                    title = planItem.plan.title,
                    subtitle = formattedType,
                    palette = palette,
                    testTag = "saved_calc_select_plan_${planItem.plan.id}",
                    onClick = { onSelectPlan(planItem.plan.id) }
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
    }

    HtmlActionButton(
        text = "Create a new plan",
        variant = HtmlButtonVariant.PRIMARY,
        palette = palette,
        testTag = "saved_calc_create_new_plan",
        onClick = onCreateNewPlan
    )

    Spacer(modifier = Modifier.height(8.dp))

    HtmlActionButton(
        text = "Cancel",
        variant = HtmlButtonVariant.SECONDARY,
        palette = palette,
        testTag = "saved_calc_add_to_plan_cancel",
        onClick = onCancel
    )
}

@Composable
private fun SavedCalculationNotFoundState(
    palette: MoreSettingsPalette,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(palette.s2),
            contentAlignment = Alignment.Center
        ) {
            HtmlIcon(
                name = HtmlIconName.INFO,
                tint = palette.tx,
                size = 24.dp
            )
        }

        Text(
            text = "Calculation not found",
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
            text = "This saved calculation may have been removed.",
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(6.dp))

        HtmlActionButton(
            text = "Go back",
            variant = HtmlButtonVariant.PRIMARY,
            palette = palette,
            testTag = "saved_calc_not_found_back",
            onClick = onBackClick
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
        appendLine(item.title)
        appendLine(item.calculatorTitle)
        appendLine()
        if (item.inputsSummary.isNotBlank()) {
            appendLine("Inputs")
            appendLine(item.inputsSummary)
            appendLine()
        }
        appendLine("Result")
        appendLine(item.resultSummary.ifBlank { item.resultState })
        appendLine()
        appendLine("Calculated with DexCalc")
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    context.startActivity(Intent.createChooser(intent, "Share calculation"))
}

private fun formatDetailDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
    return sdf.format(Date(timestamp))
}
