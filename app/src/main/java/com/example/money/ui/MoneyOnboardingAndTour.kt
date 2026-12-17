package com.example.money.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyOnboardingCatalog
import com.example.ui.theme.OnboardingInterFamily
import kotlinx.coroutines.delay
import java.math.BigDecimal
import kotlin.math.hypot
import kotlin.math.max

private class CircularRevealShape(
    private val center: Offset,
    private val radiusPx: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path().apply {
            addOval(
                Rect(
                    left = center.x - radiusPx,
                    top = center.y - radiusPx,
                    right = center.x + radiusPx,
                    bottom = center.y + radiusPx
                )
            )
        }
        return Outline.Generic(path)
    }
}

/**
 * Circular reveal growing from the Home wallet button center, followed by the ~4.3s splash
 * displaying the user's real last-30-day totals (or neutral placeholders for a new user).
 */
@Composable
fun MoneySplashOverlay(
    revealOriginInRoot: Offset,
    hasUserRecords: Boolean,
    income30d: BigDecimal,
    spent30d: BigDecimal,
    totalBalance: BigDecimal,
    currencyCode: String,
    palette: MoneyPalette,
    onFinishSplash: () -> Unit,
    onBackToHome: () -> Unit
) {
    BackHandler { onBackToHome() }

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val revealProgress = remember { Animatable(0f) }
    val heroAlpha = remember { Animatable(0f) }
    val heroOffsetDp = remember { Animatable(22f) }
    val cardsAlpha = remember { Animatable(0f) }
    val cardsOffsetDp = remember { Animatable(36f) }
    var dismissed by remember { mutableStateOf(false) }

    val finishOnce: () -> Unit = {
        if (!dismissed) {
            dismissed = true
            onFinishSplash()
        }
    }

    LaunchedEffect(Unit) {
        revealProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(Unit) {
        delay(350)
        heroAlpha.animateTo(1f, tween(550))
    }
    LaunchedEffect(Unit) {
        delay(350)
        heroOffsetDp.animateTo(0f, tween(600, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(900)
        cardsAlpha.animateTo(1f, tween(600))
    }
    LaunchedEffect(Unit) {
        delay(900)
        cardsOffsetDp.animateTo(0f, tween(650, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(4300)
        finishOnce()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_float")
    val floatOffset1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "c1"
    )
    val floatOffset2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse),
        label = "c2"
    )

    val center = remember(revealOriginInRoot, containerSize) {
        if (revealOriginInRoot != Offset.Zero) revealOriginInRoot
        else Offset(containerSize.width * 0.8f, containerSize.height * 0.08f)
    }
    val maxRadius = remember(center, containerSize) {
        val w = containerSize.width.toFloat().coerceAtLeast(1080f)
        val h = containerSize.height.toFloat().coerceAtLeast(2200f)
        max(
            max(hypot(center.x, center.y), hypot(w - center.x, center.y)),
            max(hypot(center.x, h - center.y), hypot(w - center.x, h - center.y))
        ) * 1.15f
    }

    val incomeLabel = if (hasUserRecords) {
        "+${MoneyCurrencies.format(income30d, currencyCode, decimals = 0, includeNegativeSign = false)}"
    } else {
        "—"
    }
    val spentLabel = if (hasUserRecords) {
        "−${MoneyCurrencies.format(spent30d, currencyCode, decimals = 0, includeNegativeSign = false)}"
    } else {
        "—"
    }
    val balanceLabel = if (hasUserRecords) {
        MoneyCurrencies.format(totalBalance, currencyCode, decimals = 0)
    } else {
        "—"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .clip(CircularRevealShape(center, maxRadius * revealProgress.value))
            .background(palette.surface)
            .testTag("money_splash_overlay")
            .clickable(onClick = finishOnce)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier
                    .alpha(heroAlpha.value)
                    .offset(y = heroOffsetDp.value.dp)
            ) {
                Text(
                    text = "MONEY MANAGER",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                    color = palette.positiveAccent
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Your money,\nfinally clear.",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 38.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.1).sp,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Track what comes in, see where it goes, and stay in control.",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = palette.secondaryText
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(cardsAlpha.value)
                    .offset(y = cardsOffsetDp.value.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SplashPreviewRowCard(
                    label = "Income",
                    value = incomeLabel,
                    containerColor = palette.secondarySurface,
                    labelColor = palette.secondaryText,
                    valueColor = palette.positiveAccent,
                    borderColor = palette.divider,
                    modifier = Modifier.offset(y = floatOffset1.dp)
                )
                SplashPreviewRowCard(
                    label = "Spent",
                    value = spentLabel,
                    containerColor = palette.secondarySurface,
                    labelColor = palette.secondaryText,
                    valueColor = palette.primaryText,
                    borderColor = palette.divider,
                    modifier = Modifier.offset(y = floatOffset2.dp)
                )
                SplashPreviewRowCard(
                    label = "Balance",
                    value = balanceLabel,
                    containerColor = palette.primaryAction,
                    labelColor = palette.onPrimaryAction.copy(alpha = 0.72f),
                    valueColor = palette.onPrimaryAction,
                    borderColor = Color.Transparent
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Opening your wallet…",
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("money_splash_skip")
                    .clickable(role = Role.Button, onClick = finishOnce)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Skip",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.secondaryText
                )
            }
        }
    }
}

@Composable
private fun SplashPreviewRowCard(
    label: String,
    value: String,
    containerColor: Color,
    labelColor: Color,
    valueColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(containerColor)
            .then(
                if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, RoundedCornerShape(26.dp))
                else Modifier
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor
        )
        Text(
            text = value,
            fontFamily = OnboardingInterFamily,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = valueColor
        )
    }
}

/**
 * 5-step Onboarding (`0..4`) plus the mandatory AI Data Access notice (`step == 5`) per section 5.3.
 */
@Composable
fun MoneyOnboardingOverlay(
    step: Int,
    selectedGoals: Set<String>,
    trackingMethod: String?,
    currencyCode: String,
    startingBalanceInput: String,
    budgetInput: String,
    palette: MoneyPalette,
    onBackStep: () -> Unit,
    onSkip: () -> Unit,
    onNextStep: () -> Unit,
    onToggleGoal: (String) -> Unit,
    onSelectTrackingMethod: (String) -> Unit,
    onSelectQuickCurrency: (String) -> Unit,
    onOpenCurrencyPicker: () -> Unit,
    onStartingBalanceChange: (String) -> Unit,
    onBudgetChange: (String) -> Unit,
    onDecideAiAccess: (tier: String, startTourAfter: Boolean) -> Unit
) {
    BackHandler {
        if (step > 0) onBackStep() else onSkip()
    }

    val scrollState = rememberScrollState()
    var wantTourOnAiNotice by remember { mutableStateOf(true) }

    val canContinue = when (step) {
        1 -> selectedGoals.isNotEmpty()
        2 -> !trackingMethod.isNullOrBlank()
        else -> true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("money_onboarding_overlay")
    ) {
        // Header row: Back button (when step > 0) and Skip button (steps 0..4)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (step > 0) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .testTag("money_onboarding_back")
                        .clickable(role = Role.Button, onClick = onBackStep),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }

            if (step < 5) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .testTag("money_onboarding_skip")
                        .clickable(role = Role.Button, onClick = onSkip)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Skip",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(scrollState)
                .padding(top = 8.dp, bottom = 16.dp)
        ) {
            when (step) {
                0 -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface)
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MoneyIcons.resolve("wallet"),
                            contentDescription = "Money Manager",
                            tint = palette.primaryText,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Take control of your money.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                        color = palette.primaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "A simple way to track your income, manage expenses and understand your financial habits.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = palette.secondaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    val ticks = listOf(
                        "Quick transactions" to "Record income and expenses in seconds.",
                        "Smart categories" to "Organize with categories you can customize.",
                        "Spending insights" to "See where your money goes."
                    )
                    ticks.forEachIndexed { idx, (title, sub) ->
                        if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                        OnboardingCheckRow(title = title, subtitle = sub, palette = palette)
                    }
                }

                1 -> {
                    Text(
                        text = "What do you want to achieve?",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Pick all that apply. We’ll set things up for you.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    MoneyOnboardingCatalog.goals.forEach { goal ->
                        val selected = selectedGoals.contains(goal.key)
                        OnboardingOptionCard(
                            selected = selected,
                            icon = goal.icon,
                            title = goal.title,
                            subtitle = goal.subtitle,
                            palette = palette,
                            testTagName = "onboarding_goal_${goal.key}",
                            onClick = { onToggleGoal(goal.key) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                2 -> {
                    Text(
                        text = "How do you track money today?",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "This helps us get you started.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    MoneyOnboardingCatalog.trackingMethods.forEach { method ->
                        val selected = trackingMethod == method.key
                        OnboardingOptionCard(
                            selected = selected,
                            icon = method.icon,
                            title = method.title,
                            subtitle = "",
                            palette = palette,
                            testTagName = "onboarding_tracking_${method.key}",
                            onClick = { onSelectTrackingMethod(method.key) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                3 -> {
                    Text(
                        text = "Set your starting point",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Already have money? Add it so your balance starts right. You can set other accounts anytime in Manage → Accounts.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Currency",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneyCurrencyChipsRow(
                        selectedCode = currencyCode,
                        palette = palette,
                        onSelectQuick = onSelectQuickCurrency,
                        onOpenMore = onOpenCurrencyPicker
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Starting balance",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneyStyledTextField(
                        value = startingBalanceInput,
                        onValueChange = onStartingBalanceChange,
                        placeholder = "0.00",
                        keyboardType = KeyboardType.Decimal,
                        palette = palette,
                        testTagName = "onboarding_starting_balance_input"
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Monthly spending budget (optional)",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneyStyledTextField(
                        value = budgetInput,
                        onValueChange = onBudgetChange,
                        placeholder = "For example 1,500",
                        keyboardType = KeyboardType.Decimal,
                        palette = palette,
                        testTagName = "onboarding_budget_input"
                    )
                }

                4 -> {
                    val intro = MoneyOnboardingCatalog.trackingByKey(trackingMethod.orEmpty())?.planIntro
                        ?: "Let’s get started."
                    Text(
                        text = "Here’s your plan",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = intro,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    val orderedGoals = MoneyOnboardingCatalog.goals.filter { selectedGoals.contains(it.key) }
                    orderedGoals.forEachIndexed { idx, goal ->
                        if (idx > 0) HorizontalDivider(color = palette.rowDivider)
                        OnboardingCheckRow(
                            title = goal.title,
                            subtitle = goal.planDescription,
                            palette = palette
                        )
                    }
                }

                5 -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MoneyIcons.resolve("star"),
                            contentDescription = "AI data access",
                            tint = palette.positiveAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "DexCalc AI data access",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "DexCalc AI can read your transactions and notes to give you personal advice. This is sent to our AI provider to answer you. You can change this any time.",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.surface)
                            .padding(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Choose what AI can read",
                                fontFamily = OnboardingInterFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primaryText
                            )
                            Text(
                                text = "• Allow (recommended): totals, categories, goals & notes\n• Summary only: totals, category shares & goals (no notes)\n• Turn off: DexCalc AI never sees ledger data",
                                fontFamily = OnboardingInterFamily,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
            }
        }

        // Bottom dots + primary/secondary actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            if (step < 5) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    for (i in 0..4) {
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (i == step) 18.dp else 6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (i == step) palette.primaryText else palette.ringTrack)
                        )
                    }
                }
            }

            when (step) {
                in 0..3 -> {
                    val btnLabel = if (step == 0) "Get started" else "Continue"
                    MoneyPrimaryPillButton(
                        text = btnLabel,
                        enabled = canContinue,
                        palette = palette,
                        testTagName = "money_onboarding_continue",
                        onClick = onNextStep
                    )
                }
                4 -> {
                    MoneyPrimaryPillButton(
                        text = "Show me around",
                        enabled = true,
                        palette = palette,
                        testTagName = "money_onboarding_show_tour",
                        onClick = {
                            wantTourOnAiNotice = true
                            onNextStep()
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneySecondaryPillButton(
                        text = "Skip the tour",
                        palette = palette,
                        testTagName = "money_onboarding_skip_tour",
                        onClick = {
                            wantTourOnAiNotice = false
                            onNextStep()
                        }
                    )
                }
                5 -> {
                    MoneyPrimaryPillButton(
                        text = "Allow (recommended)",
                        enabled = true,
                        palette = palette,
                        testTagName = "money_ai_consent_full",
                        onClick = { onDecideAiAccess("full", wantTourOnAiNotice) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneySecondaryPillButton(
                        text = "Summary only",
                        palette = palette,
                        testTagName = "money_ai_consent_summary",
                        onClick = { onDecideAiAccess("summary", wantTourOnAiNotice) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MoneyOutlinePillButton(
                        text = "Turn off",
                        palette = palette,
                        testTagName = "money_ai_consent_off",
                        onClick = { onDecideAiAccess("off", wantTourOnAiNotice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingCheckRow(
    title: String,
    subtitle: String,
    palette: MoneyPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.positiveAccent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = palette.onPrimaryAction,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = OnboardingInterFamily,
                    fontSize = 12.sp,
                    color = palette.secondaryText
                )
            }
        }
    }
}

@Composable
private fun OnboardingOptionCard(
    selected: Boolean,
    icon: String,
    title: String,
    subtitle: String,
    palette: MoneyPalette,
    testTagName: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (selected) palette.secondarySurface else palette.surface)
            .border(
                width = 1.5.dp,
                color = if (selected) palette.primaryText else Color.Transparent,
                shape = RoundedCornerShape(26.dp)
            )
            .testTag(testTagName)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) palette.tertiarySurface else palette.secondarySurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = MoneyIcons.resolve(icon),
                contentDescription = null,
                tint = palette.secondaryText,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = OnboardingInterFamily,
                    fontSize = 12.sp,
                    color = palette.secondaryText
                )
            }
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) palette.positiveAccent else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (selected) palette.positiveAccent else palette.ringTrack,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = palette.onPrimaryAction,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private data class TourStepSpec(
    val title: String,
    val body: String
)

private val tourSteps = listOf(
    TourStepSpec(
        title = "Your overview",
        body = "Balance, budget and where your money went, at a glance."
    ),
    TourStepSpec(
        title = "Log in seconds",
        body = "Tap + to add income or an expense. Amount first, then category."
    ),
    TourStepSpec(
        title = "See your patterns",
        body = "Day, week, month or a custom range. Export when you need to share."
    ),
    TourStepSpec(
        title = "Make it yours",
        body = "Create categories with your own icons, plus manage accounts, goals and subscriptions."
    ),
    TourStepSpec(
        title = "Settings live here",
        body = "Opening balances, currency, budget and AI access."
    )
)

/**
 * 5-step Spotlight Guided Tour overlay matching section 3.11.
 */
@Composable
fun MoneyGuidedTourOverlay(
    stepIndex: Int,
    targetBoundsInRoot: Rect?,
    palette: MoneyPalette,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    BackHandler { onSkip() }

    val spec = tourSteps.getOrNull(stepIndex) ?: return
    val density = LocalDensity.current
    var rootSize by remember { mutableStateOf(IntSize.Zero) }

    val padPx = with(density) { 6.dp.toPx() }
    val cutout = targetBoundsInRoot?.let {
        Rect(
            left = it.left - padPx,
            top = it.top - padPx,
            right = it.right + padPx,
            bottom = it.bottom + padPx
        )
    }
    val placeBelow = (cutout?.top ?: 0f) < (rootSize.height * 0.45f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSize = it }
            .testTag("money_tour_overlay")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawRect(Color.Black.copy(alpha = 0.68f))
            if (cutout != null && cutout.width > 0f && cutout.height > 0f) {
                val radius = minOf(cutout.height / 2f, with(density) { 26.dp.toPx() })
                translate(cutout.left, cutout.top) {
                    drawRoundRect(
                        color = Color.Transparent,
                        size = Size(cutout.width, cutout.height),
                        cornerRadius = CornerRadius(radius, radius),
                        blendMode = BlendMode.Clear
                    )
                }
            }
        }

        val tooltipModifier = if (cutout != null && rootSize.height > 0) {
            if (placeBelow) {
                val topDp: Dp = with(density) { (cutout.bottom + 18.dp.toPx()).toDp() }
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topDp)
            } else {
                val bottomDp: Dp = with(density) { (rootSize.height - cutout.top + 18.dp.toPx()).toDp() }
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomDp)
            }
        } else {
            Modifier.align(Alignment.Center)
        }

        Column(
            modifier = tooltipModifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(palette.surface)
                .padding(18.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                for (j in tourSteps.indices) {
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (j == stepIndex) 18.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (j == stepIndex) palette.primaryText else palette.ringTrack)
                    )
                }
            }

            Text(
                text = spec.title,
                fontFamily = OnboardingInterFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = spec.body,
                fontFamily = OnboardingInterFamily,
                fontSize = 14.sp,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .testTag("money_tour_skip")
                        .clickable(role = Role.Button, onClick = onSkip)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Skip tour",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.primaryAction)
                        .testTag("money_tour_next")
                        .clickable(role = Role.Button, onClick = onNext)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (stepIndex == tourSteps.lastIndex) "Done" else "Next",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onPrimaryAction
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoneyCurrencyChipsRow(
    selectedCode: String,
    palette: MoneyPalette,
    onSelectQuick: (String) -> Unit,
    onOpenMore: () -> Unit
) {
    val quickCodes = MoneyCurrencies.quickCodes
    val isQuick = quickCodes.contains(selectedCode.uppercase())
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        quickCodes.forEach { code ->
            val selected = selectedCode.equals(code, ignoreCase = true)
            val sym = MoneyCurrencies.symbolFor(code)
            MoneyChip(
                label = "$sym $code",
                selected = selected,
                palette = palette,
                testTagName = "currency_chip_$code",
                onClick = { onSelectQuick(code) }
            )
        }
        MoneyChip(
            label = if (isQuick) "More" else selectedCode,
            selected = !isQuick,
            palette = palette,
            trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            testTagName = "currency_chip_more",
            onClick = onOpenMore
        )
    }
}

@Composable
fun MoneyChip(
    label: String,
    selected: Boolean,
    palette: MoneyPalette,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) palette.primaryAction else palette.secondarySurface)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (selected) palette.onPrimaryAction else palette.primaryText,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) palette.onPrimaryAction else palette.primaryText,
            maxLines = 1
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = if (selected) palette.onPrimaryAction else palette.primaryText,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun MoneyStyledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: MoneyPalette,
    keyboardType: KeyboardType = KeyboardType.Text,
    testTagName: String? = null,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = {
            Text(
                text = placeholder,
                fontFamily = OnboardingInterFamily,
                color = palette.secondaryText
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(25.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = palette.secondarySurface,
            unfocusedContainerColor = palette.surface,
            focusedBorderColor = palette.divider,
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = palette.primaryText,
            unfocusedTextColor = palette.primaryText,
            cursorColor = palette.positiveAccent
        ),
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
    )
}

@Composable
fun MoneyPrimaryPillButton(
    text: String,
    enabled: Boolean = true,
    palette: MoneyPalette,
    testTagName: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                if (enabled) palette.primaryAction
                else palette.primaryAction.copy(alpha = 0.35f)
            )
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = OnboardingInterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.onPrimaryAction
        )
    }
}

@Composable
fun MoneySecondaryPillButton(
    text: String,
    palette: MoneyPalette,
    testTagName: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.secondarySurface)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = OnboardingInterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText
        )
    }
}

@Composable
fun MoneyOutlinePillButton(
    text: String,
    palette: MoneyPalette,
    testTagName: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .border(1.5.dp, palette.divider, RoundedCornerShape(28.dp))
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = OnboardingInterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText
        )
    }
}
