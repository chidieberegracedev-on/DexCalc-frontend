package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.PlanStatus
import com.example.data.repository.PlanWithProgress
import com.example.ui.components.*
import com.example.ui.navigation.NavRoutes
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay

@Composable
fun PlansScreen(
    viewModel: MainViewModel,
    onNavigateTo: (String) -> Unit
) {
    val palette = rememberMoreSettingsPalette()

    val searchQuery by viewModel.planSearchQuery.collectAsStateWithLifecycle()
    val statusFilter by viewModel.planStatusFilter.collectAsStateWithLifecycle()
    val plansList by viewModel.plansList.collectAsStateWithLifecycle()

    var optionsPlan by remember { mutableStateOf<PlanWithProgress?>(null) }
    var editingPlan by remember { mutableStateOf<PlanWithProgress?>(null) }
    var deletingPlan by remember { mutableStateOf<PlanWithProgress?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2000L)
            toastMessage = null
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
                bottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Heading
            item(key = "header") {
                HtmlStaggeredBlock(delayMillis = 0) {
                    HtmlPageHeading(
                        title = stringResource(R.string.nav_plans),
                        subtitle = "Turn calculations, goals and next steps into workspaces you can return to.",
                        palette = palette,
                        modifier = Modifier.testTag("plans_header")
                    )
                }
            }

            // 2. Search + Filter Pills
            item(key = "search_and_filters") {
                HtmlStaggeredBlock(delayMillis = 60) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DexPillSearchField(
                            value = searchQuery,
                            onValueChange = { viewModel.setPlanSearchQuery(it) },
                            placeholder = "Search plans by title or category…",
                            palette = palette,
                            testTag = "plans_search_input"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val filters = listOf(
                                "All" to null,
                                "Active" to PlanStatus.ACTIVE.name,
                                "Archived" to PlanStatus.ARCHIVED.name
                            )

                            filters.forEach { (label, filterVal) ->
                                DexFilterChipPill(
                                    label = label,
                                    selected = statusFilter == filterVal,
                                    palette = palette,
                                    unselectedColor = palette.s1,
                                    showCheckWhenSelected = true,
                                    onClick = { viewModel.setPlanStatusFilter(filterVal) },
                                    testTag = "plans_filter_${label.lowercase()}"
                                )
                            }
                        }
                    }
                }
            }

            // 3. Overview Metric Strip (1.3fr : 1fr : 1fr) when plans exist
            if (plansList.isNotEmpty()) {
                item(key = "overview_metrics") {
                    val activeCount = plansList.count { it.plan.status == PlanStatus.ACTIVE.name }
                    val totalCalcs = plansList.sumOf { it.calculationCount }
                    val actionablePlans = plansList.filter { it.hasActionable }
                    val avgCompletion = if (actionablePlans.isEmpty()) {
                        "0%"
                    } else {
                        val avg = (actionablePlans.map { it.progressFraction }.average() * 100).toInt()
                        "$avg%"
                    }

                    HtmlStaggeredBlock(delayMillis = 120) {
                        DexThreeMetricTilesRow(
                            heroLabel = "Active plans",
                            heroValue = activeCount.toString(),
                            secondLabel = "Avg progress",
                            secondValue = avgCompletion,
                            thirdLabel = "Saved calcs",
                            thirdValue = totalCalcs.toString(),
                            palette = palette,
                            secondAccent = actionablePlans.isNotEmpty(),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            // 4. Primary Create Plan Button
            item(key = "create_plan_button") {
                HtmlStaggeredBlock(delayMillis = 160) {
                    DexPrimaryPillButton(
                        text = "New plan",
                        palette = palette,
                        height = 56.dp,
                        leadingIcon = { fg ->
                            PlanCalIcon(PlanCalIconName.PLUS_RAW, tint = fg, size = 18.dp)
                        },
                        onClick = { onNavigateTo(NavRoutes.CREATE_PLAN) },
                        modifier = Modifier.padding(top = 2.dp),
                        testTag = "plans_create_button"
                    )
                }
            }

            // 5. Empty State or Grouped Plans List
            if (plansList.isEmpty()) {
                item(key = "empty_state") {
                    HtmlStaggeredBlock(delayMillis = 200) {
                        DexSurfaceCard(
                            palette = palette,
                            padding = 28.dp,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .testTag("plans_empty_state")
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
                                        name = HtmlIconName.CLIP,
                                        tint = palette.tx,
                                        size = 24.dp
                                    )
                                }

                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matching plans" else "No plans yet",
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
                                    text = if (searchQuery.isNotBlank()) {
                                        "Try another search term or clear your status filter."
                                    } else {
                                        "Start a plan to organize calculations, checklists, tasks and deadlines together."
                                    },
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                        color = palette.mu
                                    )
                                )

                                if (searchQuery.isBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    DexPrimaryPillButton(
                                        text = "Create your first plan",
                                        palette = palette,
                                        height = 48.dp,
                                        onClick = { onNavigateTo(NavRoutes.CREATE_PLAN) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val activePlans = plansList.filter { it.plan.status == PlanStatus.ACTIVE.name }
                val archivedPlans = plansList.filter { it.plan.status == PlanStatus.ARCHIVED.name }

                if (statusFilter == null) {
                    if (activePlans.isNotEmpty()) {
                        item(key = "active_header") {
                            HtmlSectionLabel(
                                text = "Active",
                                palette = palette
                            )
                        }

                        items(activePlans, key = { it.plan.id }) { item ->
                            PlanCard(
                                planWithProgress = item,
                                onClick = { onNavigateTo(NavRoutes.planDetailRoute(item.plan.id)) },
                                onMoreClick = { optionsPlan = item },
                                onRename = { editingPlan = item },
                                onArchiveToggle = {
                                    viewModel.archivePlan(item.plan.id)
                                    toastMessage = "Plan archived"
                                },
                                onDelete = { deletingPlan = item }
                            )
                        }
                    }

                    if (archivedPlans.isNotEmpty()) {
                        item(key = "archived_header") {
                            HtmlSectionLabel(
                                text = "Archived",
                                palette = palette
                            )
                        }

                        items(archivedPlans, key = { it.plan.id }) { item ->
                            PlanCard(
                                planWithProgress = item,
                                onClick = { onNavigateTo(NavRoutes.planDetailRoute(item.plan.id)) },
                                onMoreClick = { optionsPlan = item },
                                onRename = { editingPlan = item },
                                onArchiveToggle = {
                                    viewModel.unarchivePlan(item.plan.id)
                                    toastMessage = "Plan restored to active"
                                },
                                onDelete = { deletingPlan = item }
                            )
                        }
                    }
                } else {
                    item(key = "filtered_spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    items(plansList, key = { it.plan.id }) { item ->
                        PlanCard(
                            planWithProgress = item,
                            onClick = { onNavigateTo(NavRoutes.planDetailRoute(item.plan.id)) },
                            onMoreClick = { optionsPlan = item },
                            onRename = { editingPlan = item },
                            onArchiveToggle = {
                                if (item.plan.status == PlanStatus.ARCHIVED.name) {
                                    viewModel.unarchivePlan(item.plan.id)
                                    toastMessage = "Plan restored to active"
                                } else {
                                    viewModel.archivePlan(item.plan.id)
                                    toastMessage = "Plan archived"
                                }
                            },
                            onDelete = { deletingPlan = item }
                        )
                    }
                }
            }
        }

        // Fading Top Bar with circular + creation shortcut
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            trailingAction = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.PLUS,
                    palette = palette,
                    contentDescription = "New plan",
                    testTag = "plans_top_add_button",
                    onClick = { onNavigateTo(NavRoutes.CREATE_PLAN) }
                )
            }
        )

        // Floating Glass Plan Options Sheet
        val currentOptions = optionsPlan
        DexPlanOptionsSheet(
            visible = currentOptions != null,
            planTitle = currentOptions?.plan?.title ?: "",
            isArchived = currentOptions?.plan?.status == PlanStatus.ARCHIVED.name,
            palette = palette,
            onDismiss = { optionsPlan = null },
            onRename = {
                editingPlan = currentOptions
            },
            onArchiveToggle = {
                currentOptions?.let { target ->
                    if (target.plan.status == PlanStatus.ARCHIVED.name) {
                        viewModel.unarchivePlan(target.plan.id)
                        toastMessage = "Plan restored to active"
                    } else {
                        viewModel.archivePlan(target.plan.id)
                        toastMessage = "Plan archived"
                    }
                }
            },
            onDelete = {
                deletingPlan = currentOptions
            }
        )

        // Floating Glass Rename Sheet
        val currentEditing = editingPlan
        DexRenamePlanSheet(
            visible = currentEditing != null,
            initialTitle = currentEditing?.plan?.title ?: "",
            palette = palette,
            onDismiss = { editingPlan = null },
            onConfirmSave = { newTitle ->
                currentEditing?.let {
                    viewModel.renamePlan(it.plan.id, newTitle)
                    toastMessage = "Plan renamed"
                }
                editingPlan = null
            }
        )

        // Floating Glass Delete Confirmation Sheet
        val currentDeleting = deletingPlan
        DexDeleteConfirmSheet(
            visible = currentDeleting != null,
            title = "Delete plan?",
            subtitle = "This removes “${currentDeleting?.plan?.title ?: ""}” and its workspace items. Saved calculations stay in your library.",
            confirmLabel = "Delete plan",
            palette = palette,
            onDismiss = { deletingPlan = null },
            onConfirm = {
                currentDeleting?.let {
                    viewModel.deletePlan(it.plan.id)
                    toastMessage = "Plan deleted"
                }
                deletingPlan = null
            }
        )

        // Top Toast Overlay
        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}
