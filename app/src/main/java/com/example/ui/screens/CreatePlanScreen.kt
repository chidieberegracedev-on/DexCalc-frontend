package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.PlanType
import com.example.ui.components.*
import com.example.viewmodel.MainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreatePlanScreen(
    initialCalculationId: Long? = null,
    viewModel: MainViewModel,
    onPlanCreated: (planId: Long) -> Unit,
    onBackClick: () -> Unit
) {
    val palette = rememberMoreSettingsPalette()
    val scrollState = rememberScrollState()

    var planTitle by remember { mutableStateOf("") }
    var planDescription by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(PlanType.FINANCIAL_PLAN) }
    var titleError by remember { mutableStateOf<String?>(null) }

    val topOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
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
            // 1. Heading
            HtmlStaggeredBlock(delayMillis = 0) {
                HtmlPageHeading(
                    title = "New plan",
                    subtitle = "Organize goals, calculations, checklists and milestones in one workspace.",
                    palette = palette,
                    modifier = Modifier.testTag("create_plan_header")
                )
            }

            if (initialCalculationId != null) {
                HtmlStaggeredBlock(delayMillis = 40) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(palette.s1)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.green)
                        )
                        Text(
                            text = "Your saved calculation will be attached once created.",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.tx
                            )
                        )
                    }
                }
            }

            // 2. Category Selector (48.dp Selectable Chips)
            HtmlStaggeredBlock(delayMillis = 80) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Category", palette = palette)
                    DexSurfaceCard(palette = palette, padding = 16.dp) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlanType.values().forEach { type ->
                                val isSelected = selectedType == type
                                DexFilterChipPill(
                                    label = type.displayName,
                                    selected = isSelected,
                                    palette = palette,
                                    height = 44.dp,
                                    unselectedColor = palette.s2,
                                    showCheckWhenSelected = true,
                                    leadingIcon = { tint ->
                                        PlanCalIcon(
                                            name = planTypeIconName(type),
                                            tint = tint,
                                            size = 15.dp
                                        )
                                    },
                                    onClick = { selectedType = type },
                                    testTag = "create_plan_type_${type.name.lowercase()}"
                                )
                            }
                        }
                    }
                }
            }

            // 3. Name & Description Inputs
            HtmlStaggeredBlock(delayMillis = 140) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Details", palette = palette)
                    DexSurfaceCard(palette = palette, padding = 18.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            DexLabeledInput(
                                value = planTitle,
                                onValueChange = {
                                    if (it.length <= 80) {
                                        planTitle = it
                                        if (titleError != null && it.isNotBlank()) titleError = null
                                    }
                                },
                                label = "Plan name",
                                placeholder = when (selectedType) {
                                    PlanType.TAX_PLAN -> "e.g., 2027 Tax Plan"
                                    PlanType.SAVINGS_PLAN -> "e.g., Emergency Fund"
                                    PlanType.DEBT_PAYOFF -> "e.g., Card Payoff"
                                    PlanType.MONTHLY_BUDGET -> "e.g., Household Budget"
                                    PlanType.BUSINESS_PLAN -> "e.g., Q2 Retail Launch"
                                    else -> "e.g., Home Purchase Plan"
                                },
                                palette = palette,
                                errorText = titleError,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                testTag = "create_plan_name_input"
                            )

                            DexLabeledInput(
                                value = planDescription,
                                onValueChange = { if (it.length <= 280) planDescription = it },
                                label = "Description (optional)",
                                placeholder = "Briefly describe what you’re aiming to accomplish…",
                                palette = palette,
                                singleLine = false,
                                minHeight = 104.dp,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                testTag = "create_plan_description_input"
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 4. Primary Create CTA
            HtmlStaggeredBlock(delayMillis = 200) {
                DexPrimaryPillButton(
                    text = "Create plan",
                    palette = palette,
                    height = 60.dp,
                    enabled = planTitle.trim().isNotBlank(),
                    onClick = {
                        val finalTitle = planTitle.trim()
                        if (finalTitle.isBlank()) {
                            titleError = "Give your plan a name to continue."
                        } else {
                            viewModel.createPlan(
                                title = finalTitle,
                                description = planDescription.trim(),
                                type = selectedType.name
                            ) { newPlanId ->
                                if (initialCalculationId != null) {
                                    viewModel.addCalculationToPlan(newPlanId, initialCalculationId)
                                }
                                onPlanCreated(newPlanId)
                            }
                        }
                    },
                    testTag = "create_plan_submit_button"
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
                    testTag = "create_plan_back_button",
                    onClick = onBackClick
                )
            }
        )
    }
}
