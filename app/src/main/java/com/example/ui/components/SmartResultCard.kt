package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.engine.SmartResult
import com.example.engine.SupportingMetric
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SmartResultCard(
    result: SmartResult,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = false,
    isOutdated: Boolean = false,
    onRecalculateClick: (() -> Unit)? = null,
    onFavoriteClick: (() -> Unit)? = null,
    onSaveClick: (() -> Unit)? = null,
    onSaveCalculation: ((title: String) -> Unit)? = null
) {
    val context = LocalContext.current
    var showHowCalculatedSheet by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }

    // Sequential subtle entrance animation stages
    var animatedStage by remember(result) { mutableIntStateOf(0) }

    LaunchedEffect(result) {
        animatedStage = 0
        delay(40)
        animatedStage = 1
        delay(40)
        animatedStage = 2
        delay(40)
        animatedStage = 3
        delay(40)
        animatedStage = 4
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardSurface)
            .border(1.dp, BorderColor, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Dirty State Indicator (Outdated Result Warning)
        AnimatedVisibility(
            visible = isOutdated,
            enter = fadeIn(animationSpec = tween(150)) + expandVertically(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(150)) + shrinkVertically(animationSpec = tween(150))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = onRecalculateClick != null) { onRecalculateClick?.invoke() },
                color = WarningAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.inputs_changed_warning),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = WarningAmber,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (onRecalculateClick != null) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.recalculate),
                            tint = WarningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 1. Hero Primary Result Card
        AnimatedVisibility(
            visible = animatedStage >= 0,
            enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                PrimaryVioletDark.copy(alpha = 0.35f),
                                CardSurfaceVariant
                            )
                        )
                    )
                    .border(1.dp, PrimaryAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = com.example.util.LocaleHelper.translateDynamic(context, result.primaryLabel).uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = PrimaryAccent,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = result.primaryResult,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 30.sp
                        )
                    )

                    // Quick Action Buttons (Save / Share / Copy / Favorite) - sized 44dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val canSave = onSaveCalculation != null || onSaveClick != null
                        if (canSave) {
                            Surface(
                                onClick = {
                                    if (onSaveCalculation != null) {
                                        showSaveSheet = true
                                    } else {
                                        onSaveClick?.invoke()
                                    }
                                },
                                shape = CircleShape,
                                color = CardSurface,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.BookmarkBorder,
                                        contentDescription = "Save calculation",
                                        tint = PrimaryAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))
                        }

                        Surface(
                            onClick = { shareTextResult(context, result) },
                            shape = CircleShape,
                            color = CardSurface,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = stringResource(R.string.share_result),
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Surface(
                            onClick = { copyTextToClipboard(context, result) },
                            shape = CircleShape,
                            color = CardSurface,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = stringResource(R.string.copy_result),
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (onFavoriteClick != null) {
                            Spacer(modifier = Modifier.width(12.dp))
                            Surface(
                                onClick = onFavoriteClick,
                                shape = CircleShape,
                                color = CardSurface,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                        contentDescription = if (isFavorite) stringResource(R.string.unfavorite) else stringResource(R.string.favorite),
                                        tint = if (isFavorite) Color(0xFFFFB800) else TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Key Breakdown (Responsive Justified Metrics Grid)
        if (result.supportingMetrics.isNotEmpty()) {
            AnimatedVisibility(
                visible = animatedStage >= 1,
                enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.key_breakdown),
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    JustifiedMetricsGrid(
                        metrics = result.supportingMetrics,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 3. Smart Interpretation
        AnimatedVisibility(
            visible = animatedStage >= 2,
            enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SecondaryBlue.copy(alpha = 0.12f))
                    .border(1.dp, SecondaryBlue.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = null,
                        tint = SecondaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.smart_interpretation),
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = SecondaryBlue,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = result.interpretation,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextPrimary,
                                lineHeight = 20.sp,
                                fontSize = 13.sp
                            )
                        )
                    }
                }
            }
        }

        // 4. Suggested Recommendation
        AnimatedVisibility(
            visible = animatedStage >= 3,
            enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SuccessGreen.copy(alpha = 0.12f))
                    .border(1.dp, SuccessGreen.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.suggested_recommendation),
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = SuccessGreen,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = com.example.util.LocaleHelper.translateDynamic(context, result.recommendation),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextPrimary,
                                lineHeight = 20.sp,
                                fontSize = 13.sp
                            )
                        )
                    }
                }
            }
        }

        // 5. Expandable Action Row ("How this was calculated")
        AnimatedVisibility(
            visible = animatedStage >= 4,
            enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }
        ) {
            Surface(
                onClick = { showHowCalculatedSheet = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = PrimaryVioletDark.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, PrimaryAccent.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = PrimaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.how_calculated),
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = PrimaryAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = stringResource(R.string.how_calculated),
                        tint = PrimaryAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    // Modal Bottom Sheet for "How this was calculated"
    if (showHowCalculatedSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHowCalculatedSheet = false },
            sheetState = sheetState,
            containerColor = CardSurface,
            scrimColor = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            HowCalculatedBottomSheetContent(
                result = result,
                onClose = { showHowCalculatedSheet = false }
            )
        }
    }

    if (showSaveSheet) {
        SaveCalculationSheet(
            calculatorTitle = result.title,
            defaultName = "${result.title} Calculation",
            onDismiss = { showSaveSheet = false },
            onConfirmSave = { customTitle ->
                showSaveSheet = false
                onSaveCalculation?.invoke(customTitle)
            }
        )
    }
}

@Composable
private fun HowCalculatedBottomSheetContent(
    result: SmartResult,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scrollState = rememberScrollState()
    val assumptions = getAssumptionsForCalculator(result.calculatorType, result)
    val methodology = getMethodologyForCalculator(result.calculatorType, result)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(PrimaryVioletDark)
                        .border(1.dp, PrimaryAccent.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = PrimaryAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.how_calculated),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = com.example.util.LocaleHelper.translateDynamic(context, result.title),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary
                        )
                    )
                }
            }

            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = TextSecondary
                )
            }
        }

        HorizontalDivider(color = BorderColor)

        // 1. Formula Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Functions,
                    contentDescription = null,
                    tint = PrimaryAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.calculation_formula),
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppBackground)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = result.formula,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = PrimaryAccent,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                )
            }
        }

        // 2. Assumptions Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FactCheck,
                    contentDescription = null,
                    tint = SecondaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.assumptions_rules),
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurfaceVariant)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                assumptions.forEach { assumption ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = SecondaryBlue,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = assumption,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = TextPrimary,
                                lineHeight = 18.sp
                            )
                        )
                    }
                }
            }
        }

        // 3. Calculation Methodology
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccountTree,
                    contentDescription = null,
                    tint = TileRoi,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Calculation Methodology",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurfaceVariant)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = methodology,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextPrimary,
                        lineHeight = 19.sp
                    )
                )
            }
        }

        // 4. Worked Example Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Calculate,
                    contentDescription = null,
                    tint = SuccessGreen,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Step-by-step Worked Example",
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppBackground)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = result.workedExample,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextSecondary,
                        lineHeight = 19.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }

        // 5. Disclaimer (if present)
        if (!result.disclaimer.isNullOrEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WarningAmber.copy(alpha = 0.12f))
                    .border(1.dp, WarningAmber.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = result.disclaimer,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = WarningAmber,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun getAssumptionsForCalculator(type: String, result: SmartResult): List<String> {
    if (result.assumptions.isNotEmpty()) return result.assumptions
    return when (type.uppercase()) {
        "SALARY" -> listOf(
            "Flat income tax percentage applied uniformly across base gross salary.",
            "Statutory pension contributions deducted from gross pay prior to bonus calculation.",
            "Annual performance bonuses distributed evenly across 12 monthly pay periods."
        )
        "TAX" -> listOf(
            "Official marginal tax brackets applied progressively to taxable income.",
            "Standard single filer deductions or statutory relief allowances applied.",
            "Excludes localized municipal surcharges or non-standard tax exemptions."
        )
        "CURRENCY" -> listOf(
            "Based on live mid-market interbank exchange rates.",
            "Assumes zero foreign transaction fees, wire charges, or retail currency spreads."
        )
        "COMPOUND" -> listOf(
            "Fixed rate of annual return compounded at chosen compounding frequency.",
            "Recurring contributions deposited consistently at the end of each period.",
            "Zero account maintenance fees or tax withholdings on investment yields."
        )
        "LOAN" -> listOf(
            "Amortized loan structure with equal monthly payments comprising principal and interest.",
            "Annual interest rate remains fixed throughout the loan tenure.",
            "Zero origination fees, admin costs, or prepayment penalties."
        )
        "MARGIN" -> listOf(
            "Revenue and Cost of Goods Sold (COGS) represent direct unit or transaction economics.",
            "Excludes indirect operational overhead unless explicitly included in COGS."
        )
        "ROI" -> listOf(
            "Net return includes capital appreciation minus original invested capital.",
            "Excludes capital gains tax, trading broker commissions, or inflation adjustments."
        )
        "BREAKEVEN" -> listOf(
            "Fixed operational overhead costs remain flat regardless of production volume.",
            "Unit selling price and variable costs remain constant and linear.",
            "100% of manufactured units are sold in the operational cycle."
        )
        "DISCOUNT" -> listOf(
            "Percentage promotional markdown applied directly to original list price.",
            "Calculated prior to sales tax or shipping charges without stacking coupons."
        )
        "PERCENTAGE" -> listOf(
            "Exact linear percentage ratio or change evaluation between input values X and Y.",
            "Proportional scaling applied directly based on selected percentage mode."
        )
        else -> listOf(
            "Standard mathematical finance model.",
            "Constant rates and inputs over calculation period."
        )
    }
}

private fun getMethodologyForCalculator(type: String, result: SmartResult): String {
    if (!result.methodology.isNullOrEmpty()) return result.methodology
    return when (type.uppercase()) {
        "SALARY" -> "Gross salary is reduced by tax and pension percentages, then annual bonus is distributed across 12 months to compute net take-home pay."
        "TAX" -> "Gross income is reduced by standard deductions and allowances, then processed through progressive marginal tax brackets to compute total tax liability."
        "CURRENCY" -> "Converts source currency into base valuation using interbank exchange rates, then converts to target currency at current market rate."
        "COMPOUND" -> "Calculates future wealth accumulation using compound interest equation A = P(1 + r/n)^(nt) + PMT * (((1 + r/n)^(nt) - 1) / (r/n))."
        "LOAN" -> "Determines fixed monthly debt service using the standard annuity amortization equation M = P * (r(1+r)^n) / ((1+r)^n - 1)."
        "MARGIN" -> "Subtracts cost of goods from total revenue to compute gross profit, then divides by revenue to determine profit margin percentage."
        "ROI" -> "Subtracts initial investment from final value to determine net return, then divides net return by initial investment."
        "BREAKEVEN" -> "Divides total fixed operating overhead by unit contribution margin (Selling Price - Variable Cost) to find break-even sales volume."
        "DISCOUNT" -> "Multiplies list price by discount percentage to find total savings, then subtracts savings from original price."
        "PERCENTAGE" -> "Applies direct percentage proportion, change, or ratio evaluation between inputs X and Y based on selected operation mode."
        else -> "Performs direct mathematical evaluation using formula logic."
    }
}

private fun shareTextResult(context: Context, result: SmartResult) {
    val shareBody = """
        📊 ${result.title} — DexCalc Result
        Primary Result: ${result.primaryResult} (${result.primaryLabel})
        
        💡 Interpretation: ${result.interpretation}
        📈 Recommendation: ${result.recommendation}
        🧮 Formula: ${result.formula}
        
        Calculated with DexCalc — Business & Financial Calculator
    """.trimIndent()

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "${result.title} Result")
        putExtra(Intent.EXTRA_TEXT, shareBody)
    }
    context.startActivity(Intent.createChooser(intent, "Share DexCalc Result"))
}

private fun copyTextToClipboard(context: Context, result: SmartResult) {
    val text = "${result.title}: ${result.primaryResult} (${result.primaryLabel})\nInterpretation: ${result.interpretation}"
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText("DexCalc Result", text)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "Copied result to clipboard", Toast.LENGTH_SHORT).show()
}

@Composable
fun JustifiedMetricsGrid(
    metrics: List<SupportingMetric>,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val rows = remember(metrics) { chunkMetricsIntoRows(metrics) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { rowMetrics ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowMetrics.forEach { metric ->
                    val contentWeight = (metric.label.length * 1.1f + metric.value.length * 0.9f).coerceAtLeast(10f)

                    Box(
                        modifier = Modifier
                            .weight(contentWeight)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardSurfaceVariant)
                            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = com.example.util.LocaleHelper.translateDynamic(context, metric.label),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = metric.value,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun chunkMetricsIntoRows(metrics: List<SupportingMetric>): List<List<SupportingMetric>> {
    if (metrics.isEmpty()) return emptyList()

    val rows = mutableListOf<List<SupportingMetric>>()
    var currentRow = mutableListOf<SupportingMetric>()
    var currentScore = 0

    for (metric in metrics) {
        val score = (metric.label.length + metric.value.length).coerceAtLeast(10)
        if (currentRow.isNotEmpty() && (currentRow.size >= 3 || currentScore + score > 38)) {
            rows.add(currentRow)
            currentRow = mutableListOf()
            currentScore = 0
        }
        currentRow.add(metric)
        currentScore += score
    }
    if (currentRow.isNotEmpty()) {
        rows.add(currentRow)
    }

    if (rows.size >= 2) {
        val lastRow = rows.last()
        val secondLastRow = rows[rows.size - 2]
        if (lastRow.size == 1 && secondLastRow.size == 3) {
            val newSecondLast = secondLastRow.take(2)
            val newLast = listOf(secondLastRow.last(), lastRow.first())
            rows[rows.size - 2] = newSecondLast
            rows[rows.size - 1] = newLast
        }
    }

    return rows
}

