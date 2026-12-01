package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.BusinessLoanEngine
import com.example.engine.SmartResult
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.parseNumericDouble
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.screens.HtmlCircleIconButton
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSectionLabel
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.HtmlStaggeredBlock
import com.example.ui.screens.HtmlTopToastOverlay
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import com.example.ui.screens.rememberMoreSettingsPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class LoanFieldKey {
    AMOUNT,
    RATE,
    TERM
}

private data class LoanSnapshot(
    val amountRaw: String,
    val rateRaw: String,
    val termRaw: String
)

@Composable
fun BusinessLoanScreen(
    currencySymbol: String = "$",
    numberFormat: String = "1,234.56",
    autoSaveCalculations: Boolean = true,
    useDexNumericPad: Boolean = true,
    liveResultPreview: Boolean = false,
    restoredState: SavedCalculation? = null,
    onClearRestoredState: () -> Unit = {},
    onSetUseDexNumericPad: ((Boolean) -> Unit)? = null,
    onBackClick: () -> Unit,
    onPerformCalculation: (SmartResult, String, String, (Long) -> Unit) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onSaveCalculation: ((title: String, inputState: String, inputsSummary: String, resultState: String, resultSummary: String) -> Unit)? = null
) {
    val palette = rememberMoreSettingsPalette()
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val amountFocusRequester = remember { FocusRequester() }
    val rateFocusRequester = remember { FocusRequester() }
    val termFocusRequester = remember { FocusRequester() }

    var loanAmountInput by remember { mutableStateOf("50000") }
    var interestRateInput by remember { mutableStateOf("8.5") }
    var termYearsInput by remember { mutableStateOf("5") }

    var committedSnapshot by remember {
        mutableStateOf(LoanSnapshot(amountRaw = "50000", rateRaw = "8.5", termRaw = "5"))
    }

    var activePadField by remember { mutableStateOf<LoanFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<LoanFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var showAllYears by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }
    var selectedChartIndex by remember { mutableIntStateOf(0) }

    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }

    fun showToast(msg: String) {
        toastMessage = msg
        toastSeq++
    }

    LaunchedEffect(toastSeq) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    fun buildSignature(snap: LoanSnapshot): String {
        val amount = snap.amountRaw.parseNumericDouble()
        val rate = snap.rateRaw.parseNumericDouble()
        val years = snap.termRaw.parseNumericDouble()
        return "LOAN|amount=$amount|rate=$rate|years=$years"
    }

    val currentLiveSnapshot = LoanSnapshot(
        amountRaw = loanAmountInput,
        rateRaw = interestRateInput,
        termRaw = termYearsInput
    )
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        BusinessLoanEngine.computeLoanDetailed(
            loanAmount = displayedSnapshot.amountRaw.parseNumericDouble(),
            annualInterestRatePercent = displayedSnapshot.rateRaw.parseNumericDouble(),
            loanTermYears = displayedSnapshot.termRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun formatMoney(amount: Double, decimals: Int = 2): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount, decimals, numberFormat)}"
    }

    fun formatCompactMoney(amount: Double): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount.roundToInt().toDouble(), 0, numberFormat)}"
    }

    fun formatRateStr(rate: Double): String {
        return if (rate % 1.0 == 0.0) rate.toInt().toString() else CurrencyFormatUtils.formatNumber(rate, 0, 2, numberFormat)
    }

    fun formatTermLabel(totalMonths: Int): String {
        return if (totalMonths % 12 != 0) {
            "$totalMonths months"
        } else {
            val yrs = totalMonths / 12
            "$yrs year${if (yrs == 1) "" else "s"}"
        }
    }

    fun formatAxisYear(halfMonths: Double): String {
        val yrs = halfMonths / 12.0
        val clean = if (yrs % 1.0 == 0.0) yrs.toInt().toString() else String.format(java.util.Locale.US, "%.1f", yrs)
        return "Year $clean"
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val amountVal = loanAmountInput.parseNumericDouble()
        val rateVal = interestRateInput.parseNumericDouble()
        val termVal = termYearsInput.parseNumericDouble()

        if (loanAmountInput.isBlank() || amountVal <= 0.0 || termYearsInput.isBlank() || termVal <= 0.0) {
            showToast("Enter a loan amount and term")
            return
        }

        val targetSnap = LoanSnapshot(
            amountRaw = loanAmountInput,
            rateRaw = interestRateInput,
            termRaw = termYearsInput
        )
        val targetSignature = buildSignature(targetSnap)

        val isDuplicateCommitted = !isRestored &&
            !isDirty &&
            lastSavedSignature != null &&
            lastSavedSignature == targetSignature

        if (isDuplicateCommitted) {
            activePadField = null
            focusManager.clearFocus()
            keyboardController?.hide()
            showToast("Already up to date")
            return
        }

        activePadField = null
        focusManager.clearFocus()
        keyboardController?.hide()
        isCalculating = true

        val comp = BusinessLoanEngine.computeLoanDetailed(
            loanAmount = amountVal,
            annualInterestRatePercent = rateVal,
            loanTermYears = termVal,
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        selectedChartIndex = 0
        showAllYears = false
        isCalculating = false

        val inputsSummary = "Loan: $currencySymbol$loanAmountInput @ $interestRateInput% for ${termYearsInput}yrs"
        if (autoSaveCalculations) {
            onPerformCalculation(comp.smartResult, targetSignature, inputsSummary) { id ->
                currentHistoryId = id
                isFavorite = false
            }
            lastSavedSignature = targetSignature
            if (!isRestored) {
                showToast("Saved to history")
            }
        } else {
            currentHistoryId = null
            isFavorite = false
            lastSavedSignature = targetSignature
            if (!isRestored) {
                showToast("Calculated")
            }
        }
    }

    // Handle restored calculation from My Calculations / History
    LaunchedEffect(restoredState) {
        if (restoredState != null && restoredState.calculatorId == "LOAN") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["amount"]?.let { loanAmountInput = it.removeSuffix(".0").ifBlank { loanAmountInput } }
            params["rate"]?.let { interestRateInput = it.removeSuffix(".0").ifBlank { interestRateInput } }
            params["years"]?.let { termYearsInput = it.removeSuffix(".0").ifBlank { termYearsInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: LoanFieldKey): String = when (field) {
        LoanFieldKey.AMOUNT -> loanAmountInput
        LoanFieldKey.RATE -> interestRateInput
        LoanFieldKey.TERM -> termYearsInput
    }

    fun setFieldValue(field: LoanFieldKey, value: String) {
        when (field) {
            LoanFieldKey.AMOUNT -> loanAmountInput = value
            LoanFieldKey.RATE -> interestRateInput = value
            LoanFieldKey.TERM -> termYearsInput = value
        }
    }

    fun handleKeypadPress(key: String) {
        val field = activePadField ?: return
        var current = getFieldValue(field)
        when (key) {
            "del" -> current = current.dropLast(1)
            "." -> {
                if (current.contains('.')) return
                current = (current.ifEmpty { "0" }) + "."
            }
            else -> {
                val parts = current.split(".", limit = 2)
                if (parts.size == 2 && parts[1].length >= 2) return
                if (parts.size == 1 && parts[0].length >= 12) return
                current = if (current == "0") key else current + key
            }
        }
        setFieldValue(field, current)
    }

    fun handlePasteFromClipboard() {
        val field = activePadField ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val sanitized = CurrencyFormatUtils.sanitizeRawInput(clipText, numberFormat)
        if (sanitized.isEmpty()) {
            showToast("Nothing to paste")
        } else {
            setFieldValue(field, sanitized)
        }
    }

    val isPadVisible = activePadField != null && !localUseNativeKeyboard
    val topContentOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val scrollBottomPadding by animateDpAsState(
        targetValue = if (isPadVisible) 370.dp else 60.dp,
        animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing),
        label = "loanPadSpace"
    )

    val monthlyFormatted = formatMoney(computation.monthlyPayment)
    val totalRepaidFormatted = formatMoney(computation.totalRepayment)
    val totalInterestFormatted = formatMoney(computation.totalInterest)
    val principalFormatted = formatMoney(computation.principal)
    val rateFormatted = formatRateStr(computation.annualRatePercent)
    val termLabel = formatTermLabel(computation.totalMonths)
    val ratioFormatted = "${CurrencyFormatUtils.formatNumber(computation.interestRatioPercent, 1, 1, numberFormat)}%"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("business_loan_screen")
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = topContentOffset,
                        bottom = scrollBottomPadding
                    )
            ) {
                // Header + Form Card (.blk)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Business loan",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 32.sp,
                                lineHeight = 35.2.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.96).sp,
                                color = palette.tx
                            )
                        )
                        Text(
                            text = "Monthly repayments, interest cost and debt service.",
                            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                                .testTag("loan_form_card")
                        ) {
                            HtmlPillInputField(
                                label = "Loan amount",
                                rawValue = loanAmountInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == LoanFieldKey.AMOUNT || activeNativeField == LoanFieldKey.AMOUNT,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "loan_amount_field",
                                prefix = currencySymbol,
                                focusRequester = amountFocusRequester,
                                onActivateDexPad = { activePadField = LoanFieldKey.AMOUNT },
                                onNativeValueChange = { loanAmountInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = LoanFieldKey.AMOUNT
                                    else if (activeNativeField == LoanFieldKey.AMOUNT) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HtmlPillInputField(
                                    label = "Interest rate (APR)",
                                    rawValue = interestRateInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == LoanFieldKey.RATE || activeNativeField == LoanFieldKey.RATE,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "loan_rate_field",
                                    suffix = "%",
                                    focusRequester = rateFocusRequester,
                                    onActivateDexPad = { activePadField = LoanFieldKey.RATE },
                                    onNativeValueChange = { interestRateInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = LoanFieldKey.RATE
                                        else if (activeNativeField == LoanFieldKey.RATE) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )

                                HtmlPillInputField(
                                    label = "Term",
                                    rawValue = termYearsInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == LoanFieldKey.TERM || activeNativeField == LoanFieldKey.TERM,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "loan_term_field",
                                    suffix = "years",
                                    focusRequester = termFocusRequester,
                                    onActivateDexPad = { activePadField = LoanFieldKey.TERM },
                                    onNativeValueChange = { termYearsInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = LoanFieldKey.TERM
                                        else if (activeNativeField == LoanFieldKey.TERM) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (localUseNativeKeyboard) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Text(
                                        text = "Use Dex pad",
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                focusManager.clearFocus()
                                                keyboardController?.hide()
                                                localUseNativeKeyboard = false
                                                onSetUseDexNumericPad?.invoke(true)
                                                activePadField = LoanFieldKey.AMOUNT
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("loan_switch_to_dex_pad"),
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tx
                                        )
                                    )
                                }
                            }

                            HtmlDirtyHint(
                                visible = isDirty,
                                palette = palette,
                                testTag = "loan_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "loan_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Sections (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Estimated monthly repayment",
                            primaryValue = monthlyFormatted,
                            primarySuffix = " / mo",
                            secondaryMeta = "$totalRepaidFormatted repaid over $termLabel",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "loan",
                            onCopyClick = {
                                val copyValue = "$monthlyFormatted / mo"
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Business Loan", copyValue))
                                showToast("Copied $copyValue")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Business loan repayment: $monthlyFormatted / mo\n")
                                    append("Loan amount: $principalFormatted\n")
                                    append("Interest rate (APR): $rateFormatted%\n")
                                    append("Term: $termLabel (${computation.totalMonths} payments)\n")
                                    append("Total repayment: $totalRepaidFormatted\n")
                                    append("Total interest: $totalInterestFormatted ($ratioFormatted ratio)")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Business Loan Estimate")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share loan calculation").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                val ok = runCatching { context.startActivity(chooser) }.isSuccess
                                if (!ok) showToast("Unable to open share sheet")
                            },
                            onSaveClick = {
                                activePadField = null
                                focusManager.clearFocus()
                                showSaveSheet = true
                            }
                        )

                        // Where your repayment goes
                        HtmlSectionLabel(text = "Where your repayment goes", palette = palette)
                        LoanRepaymentDistributionCard(
                            principal = computation.principal,
                            interest = computation.totalInterest,
                            totalRepayment = computation.totalRepayment,
                            formatMoney = { formatMoney(it) },
                            palette = palette
                        )

                        // Interactive Balance over time chart
                        HtmlSectionLabel(text = "Balance over time", palette = palette)
                        val maxIndex = (computation.remainingBalanceSeries.size - 1).coerceAtLeast(0)
                        val safeIdx = selectedChartIndex.coerceIn(0, maxIndex)
                        val selectedBalance = computation.remainingBalanceSeries.getOrElse(safeIdx) { 0.0 }
                        val selectedCumInterest = computation.cumulativeInterestSeries.getOrElse(safeIdx) { 0.0 }
                        val selectedPrincipalPaid = (computation.principal - selectedBalance).coerceAtLeast(0.0)
                        val selectedPointLabel = when {
                            safeIdx == 0 -> "Start of loan"
                            safeIdx == maxIndex && computation.totalMonths % 12 != 0 -> "End of term"
                            else -> "Year $safeIdx"
                        }
                        val chartMeta = buildAnnotatedString {
                            append("Principal paid ")
                            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                append(formatMoney(selectedPrincipalPaid))
                            }
                            append(" · Interest paid ")
                            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                append(formatMoney(selectedCumInterest))
                            }
                        }
                        HtmlInteractiveSeriesChartCard(
                            selectedIndex = safeIdx,
                            onSelectIndex = { selectedChartIndex = it },
                            selectedPointLabel = selectedPointLabel,
                            selectedPointPrimaryValue = formatMoney(selectedBalance),
                            selectedPointMeta = chartMeta,
                            primarySeries = computation.remainingBalanceSeries,
                            secondarySeries = computation.cumulativeInterestSeries,
                            primaryColor = palette.tx,
                            secondaryColor = palette.mu,
                            fillTopAlpha = 0.16f,
                            maxScaleValue = computation.principal * 1.04,
                            axisStartLabel = "Start",
                            axisMidLabel = formatAxisYear(computation.totalMonths / 2.0),
                            axisEndLabel = formatAxisYear(computation.totalMonths.toDouble()),
                            primaryLegendLabel = "Remaining balance",
                            secondaryLegendLabel = "Interest paid so far",
                            animationKey = displayedSnapshot,
                            palette = palette,
                            testTagPrefix = "loan"
                        )

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Loan amount" to principalFormatted,
                                "Interest rate (APR)" to "$rateFormatted%",
                                "Term" to "$termLabel · ${computation.totalMonths} payments",
                                "Total repayment" to totalRepaidFormatted,
                                "Total interest" to totalInterestFormatted,
                                "Interest ratio" to ratioFormatted
                            ),
                            palette = palette,
                            testTag = "loan_breakdown_card"
                        )

                        // Year by year table
                        HtmlSectionLabel(text = "Year by year", palette = palette)
                        HtmlYearByYearTableCard(
                            headerCol2 = "Principal",
                            headerCol3 = "Interest",
                            headerCol4 = "Balance",
                            rows = computation.yearlyRows.map { row ->
                                YearTableDisplayRow(
                                    year = row.year,
                                    col2 = formatCompactMoney(row.principalPaid),
                                    col3 = formatCompactMoney(row.interestPaid),
                                    col4 = formatCompactMoney(row.remainingBalance)
                                )
                            },
                            showAll = showAllYears,
                            onToggleShowAll = { showAllYears = !showAllYears },
                            palette = palette,
                            testTagPrefix = "loan"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpText = "For a $principalFormatted business loan over $termLabel at $rateFormatted% APR, your monthly payment is $monthlyFormatted. Over the term you pay $totalInterestFormatted in interest, which is $ratioFormatted of what you borrowed."
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "loan_interpretation_card"
                        )

                        // Informational note
                        val noteText = if (computation.interestRatioPercent > 50.0) {
                            "Total interest exceeds 50% of the principal ($ratioFormatted). Shortening the term or securing a lower APR would substantially reduce total borrowing cost. Lender fees are not included."
                        } else {
                            "Keep cash reserves that cover several months of repayments, so debt service never strains working capital. Lender fees are not included in this estimate."
                        }
                        HtmlInfoNoteRow(
                            text = noteText,
                            palette = palette,
                            testTag = "loan_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val monthlyRatePct = CurrencyFormatUtils.formatNumber(computation.monthlyRate * 100.0, 4, 4, numberFormat)
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "Payment = P × i ÷ (1 − (1 + i)^−n)",
                            explanationBody = "P is the loan amount, i is the monthly rate (APR ÷ 12 = $monthlyRatePct%) and n is the number of monthly payments (${computation.totalMonths}). Each payment first covers that month's interest, and the rest reduces the balance.",
                            palette = palette,
                            toggleTestTag = "loan_how_calculated_toggle",
                            bodyTestTag = "loan_how_calculated_body",
                            onToggle = { howCalculatedExpanded = !howCalculatedExpanded }
                        )
                    }
                }
            }
        }

        // Fading Top Bar (Back button only)
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    testTag = "loan_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            LoanFieldKey.AMOUNT -> "Loan amount"
            LoanFieldKey.RATE -> "Interest rate (APR)"
            LoanFieldKey.TERM -> "Term"
            null -> ""
        }
        val isLastField = activePadField == LoanFieldKey.TERM
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "loan",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    LoanFieldKey.AMOUNT -> activePadField = LoanFieldKey.RATE
                    LoanFieldKey.RATE -> activePadField = LoanFieldKey.TERM
                    LoanFieldKey.TERM, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: LoanFieldKey.AMOUNT
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        LoanFieldKey.AMOUNT -> amountFocusRequester
                        LoanFieldKey.RATE -> rateFocusRequester
                        LoanFieldKey.TERM -> termFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Save Calculation Sheet (separate from Favorite)
        val defaultSaveTitle = "Loan: $monthlyFormatted / mo"
        val saveSubtitle = "$principalFormatted @ $rateFormatted% for $termLabel"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "Loan: $currencySymbol${displayedSnapshot.amountRaw} @ ${displayedSnapshot.rateRaw}% for ${displayedSnapshot.termRaw}yrs"
                val resultState = "$monthlyFormatted / mo"
                val resultSummary = "Estimated Monthly Repayment: $resultState"
                onSaveCalculation?.invoke(customTitle, sig, inputsSummary, resultState, resultSummary)
                showSaveSheet = false
                showToast("Calculation saved")
            },
            onDismiss = { showSaveSheet = false }
        )

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

@Composable
private fun LoanRepaymentDistributionCard(
    principal: Double,
    interest: Double,
    totalRepayment: Double,
    formatMoney: (Double) -> String,
    palette: MoreSettingsPalette
) {
    val safePrincipal = principal.coerceAtLeast(0.0)
    val safeInterest = interest.coerceAtLeast(0.0)
    val denom = totalRepayment.takeIf { it > 0.0 } ?: (safePrincipal + safeInterest).takeIf { it > 0.0 } ?: 1.0

    val principalWeight by animateFloatAsState(
        targetValue = (safePrincipal / denom).toFloat().coerceAtLeast(0.02f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "loanBarPrincipal"
    )
    val interestWeight by animateFloatAsState(
        targetValue = (safeInterest / denom).toFloat().coerceAtLeast(if (safeInterest > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "loanBarInterest"
    )

    val items = listOf(
        Triple("Principal", safePrincipal, palette.tx),
        Triple("Interest", safeInterest, palette.mu)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("loan_repayment_distribution_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp)
                .testTag("loan_repayment_distribution_bar"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(principalWeight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.tx)
            )
            if (safeInterest > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(interestWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.mu)
                )
            }
        }

        items.forEach { (label, amount, dotColor) ->
            val pct = if (totalRepayment > 0.0) ((amount / totalRepayment) * 100.0).roundToInt() else 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
                Text(
                    text = formatMoney(amount),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
                Text(
                    text = "$pct%",
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(46.dp),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }
        }
    }
}
