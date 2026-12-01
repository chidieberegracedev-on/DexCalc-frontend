package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.MortgageCalculationDetails
import com.example.engine.MortgageEngine
import com.example.engine.SmartResult
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.parseNumericDouble
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.screens.HtmlCircleIconButton
import com.example.ui.screens.HtmlIcon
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
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class MortgageFieldKey(val label: String) {
    PRICE("Home purchase price"),
    DOWN("Down payment"),
    RATE("Interest rate (APR)"),
    TERM("Loan term"),
    TAX("Property tax (annual)"),
    INS("Home insurance (annual)"),
    HOA("HOA or condo fee (monthly)"),
    PMI("PMI rate (under 20% down)"),
    EXTRA("Extra principal payment (monthly)")
}

private data class MortgageSnapshot(
    val priceRaw: String,
    val downRaw: String,
    val rateRaw: String,
    val termRaw: String,
    val taxRaw: String,
    val insRaw: String,
    val hoaRaw: String,
    val pmiRaw: String,
    val extraRaw: String
)

private val DOWN_PAYMENT_CHIPS = listOf(5, 10, 20, 25)
private val LOAN_TERM_CHIPS = listOf(15, 20, 30)

@Composable
fun MortgageCalculatorScreen(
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
    onToggleFavorite: (Long, Boolean) -> Unit = { _, _ -> },
    onSaveCalculation: ((title: String, inputState: String, inputsSummary: String, resultState: String, resultSummary: String) -> Unit)? = null
) {
    @Suppress("UNUSED_EXPRESSION")
    onToggleFavorite

    val palette = rememberMoreSettingsPalette()
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val priceFocusRequester = remember { FocusRequester() }
    val downFocusRequester = remember { FocusRequester() }
    val rateFocusRequester = remember { FocusRequester() }
    val termFocusRequester = remember { FocusRequester() }
    val taxFocusRequester = remember { FocusRequester() }
    val insFocusRequester = remember { FocusRequester() }
    val hoaFocusRequester = remember { FocusRequester() }
    val pmiFocusRequester = remember { FocusRequester() }
    val extraFocusRequester = remember { FocusRequester() }

    var homePriceInput by remember { mutableStateOf("400000") }
    var downPaymentInput by remember { mutableStateOf("80000") }
    var interestRateInput by remember { mutableStateOf("6.5") }
    var termYearsInput by remember { mutableStateOf("30") }
    var propertyTaxInput by remember { mutableStateOf("4800") }
    var insuranceInput by remember { mutableStateOf("1200") }
    var hoaInput by remember { mutableStateOf("0") }
    var pmiRateInput by remember { mutableStateOf("0.75") }
    var extraPaymentInput by remember { mutableStateOf("0") }

    var committedSnapshot by remember {
        mutableStateOf(
            MortgageSnapshot(
                priceRaw = "400000",
                downRaw = "80000",
                rateRaw = "6.5",
                termRaw = "30",
                taxRaw = "4800",
                insRaw = "1200",
                hoaRaw = "0",
                pmiRaw = "0.75",
                extraRaw = "0"
            )
        )
    }

    var escrowExpanded by remember { mutableStateOf(false) }
    var showAllYears by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var selectedChartIndex by remember { mutableIntStateOf(0) }

    var activePadField by remember { mutableStateOf<MortgageFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<MortgageFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }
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

    fun buildSignature(s: MortgageSnapshot): String {
        return "MORTGAGE|price=${s.priceRaw}|down=${s.downRaw}|rate=${s.rateRaw}|term=${s.termRaw}|tax=${s.taxRaw}|ins=${s.insRaw}|hoa=${s.hoaRaw}|pmi=${s.pmiRaw}|extra=${s.extraRaw}"
    }

    val currentLiveSnapshot = MortgageSnapshot(
        priceRaw = homePriceInput,
        downRaw = downPaymentInput,
        rateRaw = interestRateInput,
        termRaw = termYearsInput,
        taxRaw = propertyTaxInput,
        insRaw = insuranceInput,
        hoaRaw = hoaInput,
        pmiRaw = pmiRateInput,
        extraRaw = extraPaymentInput
    )
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        MortgageEngine.computeMortgageDetailed(
            homePrice = displayedSnapshot.priceRaw.parseNumericDouble(),
            downPayment = displayedSnapshot.downRaw.parseNumericDouble(),
            loanTermYears = displayedSnapshot.termRaw.parseNumericDouble().roundToInt(),
            annualInterestRatePercent = displayedSnapshot.rateRaw.parseNumericDouble(),
            propertyTaxAnnual = displayedSnapshot.taxRaw.parseNumericDouble(),
            insuranceAnnual = displayedSnapshot.insRaw.parseNumericDouble(),
            hoaMonthly = displayedSnapshot.hoaRaw.parseNumericDouble(),
            pmiRatePercent = displayedSnapshot.pmiRaw.parseNumericDouble(),
            extraMonthlyPayment = displayedSnapshot.extraRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun formatMoney(amount: Double, decimals: Int = 2): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount, decimals, numberFormat)}"
    }

    fun formatCompactMoney(amount: Double): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount.roundToInt().toDouble(), 0, numberFormat)}"
    }

    fun formatPercent1(pct: Double): String {
        return "${CurrencyFormatUtils.formatNumber(pct, 1, 1, numberFormat)}%"
    }

    fun formatRateClean(rate: Double): String {
        return if (rate % 1.0 == 0.0) rate.toInt().toString() else CurrencyFormatUtils.formatNumber(rate, 0, 2, numberFormat)
    }

    fun formatPayoffDuration(totalMonths: Int): String {
        return if (totalMonths % 12 != 0) {
            "$totalMonths months"
        } else {
            val yrs = totalMonths / 12
            "$yrs years"
        }
    }

    fun formatAxisYear(halfMonths: Double): String {
        val yrs = halfMonths / 12.0
        val clean = if (yrs % 1.0 == 0.0) yrs.toInt().toString() else String.format(java.util.Locale.US, "%.1f", yrs)
        return "Year $clean"
    }

    val activePadFieldOrder = remember(escrowExpanded) {
        buildList {
            add(MortgageFieldKey.PRICE)
            add(MortgageFieldKey.DOWN)
            add(MortgageFieldKey.RATE)
            add(MortgageFieldKey.TERM)
            if (escrowExpanded) {
                add(MortgageFieldKey.TAX)
                add(MortgageFieldKey.INS)
                add(MortgageFieldKey.HOA)
                add(MortgageFieldKey.PMI)
                add(MortgageFieldKey.EXTRA)
            }
        }
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val priceVal = homePriceInput.parseNumericDouble()
        val yearsVal = termYearsInput.parseNumericDouble().roundToInt()

        val targetSnap = currentLiveSnapshot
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

        if (homePriceInput.isBlank() || priceVal <= 0.0 || termYearsInput.isBlank() || yearsVal <= 0) {
            showToast("Enter a home price and loan term")
            return
        }

        activePadField = null
        focusManager.clearFocus()
        keyboardController?.hide()
        isCalculating = true

        val comp = MortgageEngine.computeMortgageDetailed(
            homePrice = priceVal,
            downPayment = downPaymentInput.parseNumericDouble(),
            loanTermYears = yearsVal,
            annualInterestRatePercent = interestRateInput.parseNumericDouble(),
            propertyTaxAnnual = propertyTaxInput.parseNumericDouble(),
            insuranceAnnual = insuranceInput.parseNumericDouble(),
            hoaMonthly = hoaInput.parseNumericDouble(),
            pmiRatePercent = pmiRateInput.parseNumericDouble(),
            extraMonthlyPayment = extraPaymentInput.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        selectedChartIndex = 0
        showAllYears = false
        isCalculating = false

        val inputsSummary = "Home: $currencySymbol$homePriceInput (Down: $currencySymbol$downPaymentInput) @ $interestRateInput% for ${termYearsInput}yrs"
        if (autoSaveCalculations) {
            onPerformCalculation(comp.smartResult, targetSignature, inputsSummary) { }
            lastSavedSignature = targetSignature
            if (!isRestored) showToast("Saved to history")
        } else {
            lastSavedSignature = targetSignature
            if (!isRestored) showToast("Calculated")
        }
    }

    LaunchedEffect(restoredState) {
        if (restoredState != null && restoredState.calculatorId == "MORTGAGE") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["price"]?.let { homePriceInput = it.removeSuffix(".0").ifBlank { homePriceInput } }
            params["down"]?.let { downPaymentInput = it.removeSuffix(".0").ifBlank { downPaymentInput } }
            params["rate"]?.let { interestRateInput = it.removeSuffix(".0").ifBlank { interestRateInput } }
            params["term"]?.let { termYearsInput = it.removeSuffix(".0").ifBlank { termYearsInput } }
            params["tax"]?.let { propertyTaxInput = it.removeSuffix(".0").ifBlank { propertyTaxInput } }
            params["ins"]?.let { insuranceInput = it.removeSuffix(".0").ifBlank { insuranceInput } }
            params["hoa"]?.let { hoaInput = it.removeSuffix(".0").ifBlank { hoaInput } }
            params["pmi"]?.let { pmiRateInput = it.removeSuffix(".0").ifBlank { pmiRateInput } }
            params["extra"]?.let { extraPaymentInput = it.removeSuffix(".0").ifBlank { extraPaymentInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: MortgageFieldKey): String = when (field) {
        MortgageFieldKey.PRICE -> homePriceInput
        MortgageFieldKey.DOWN -> downPaymentInput
        MortgageFieldKey.RATE -> interestRateInput
        MortgageFieldKey.TERM -> termYearsInput
        MortgageFieldKey.TAX -> propertyTaxInput
        MortgageFieldKey.INS -> insuranceInput
        MortgageFieldKey.HOA -> hoaInput
        MortgageFieldKey.PMI -> pmiRateInput
        MortgageFieldKey.EXTRA -> extraPaymentInput
    }

    fun setFieldValue(field: MortgageFieldKey, value: String) {
        when (field) {
            MortgageFieldKey.PRICE -> homePriceInput = value
            MortgageFieldKey.DOWN -> downPaymentInput = value
            MortgageFieldKey.RATE -> interestRateInput = value
            MortgageFieldKey.TERM -> termYearsInput = value
            MortgageFieldKey.TAX -> propertyTaxInput = value
            MortgageFieldKey.INS -> insuranceInput = value
            MortgageFieldKey.HOA -> hoaInput = value
            MortgageFieldKey.PMI -> pmiRateInput = value
            MortgageFieldKey.EXTRA -> extraPaymentInput = value
        }
    }

    fun focusRequesterFor(field: MortgageFieldKey): FocusRequester = when (field) {
        MortgageFieldKey.PRICE -> priceFocusRequester
        MortgageFieldKey.DOWN -> downFocusRequester
        MortgageFieldKey.RATE -> rateFocusRequester
        MortgageFieldKey.TERM -> termFocusRequester
        MortgageFieldKey.TAX -> taxFocusRequester
        MortgageFieldKey.INS -> insFocusRequester
        MortgageFieldKey.HOA -> hoaFocusRequester
        MortgageFieldKey.PMI -> pmiFocusRequester
        MortgageFieldKey.EXTRA -> extraFocusRequester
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
        label = "mortgagePadSpace"
    )

    val pitiFormatted = formatMoney(computation.totalMonthlyPITI)
    val piFormatted = formatMoney(computation.monthlyPrincipalInterest)
    val escrowAndPmiFormatted = formatMoney(computation.monthlyEscrowTotal + computation.monthlyPMI)
    val payoffDurationLabel = formatPayoffDuration(computation.actualPayoffMonths)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("mortgage_calculator_screen")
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
                            text = "Mortgage",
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
                            text = "Monthly housing cost, interest and payoff schedule.",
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
                                .testTag("mortgage_form_card")
                        ) {
                            HtmlPillInputField(
                                label = MortgageFieldKey.PRICE.label,
                                rawValue = homePriceInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == MortgageFieldKey.PRICE || activeNativeField == MortgageFieldKey.PRICE,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "mortgage_price_field",
                                prefix = currencySymbol,
                                focusRequester = priceFocusRequester,
                                onActivateDexPad = { activePadField = MortgageFieldKey.PRICE },
                                onNativeValueChange = { homePriceInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = MortgageFieldKey.PRICE
                                    else if (activeNativeField == MortgageFieldKey.PRICE) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // Down payment + live percentage meta + 4 percentage chips
                            HtmlPillInputField(
                                label = MortgageFieldKey.DOWN.label,
                                rawValue = downPaymentInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == MortgageFieldKey.DOWN || activeNativeField == MortgageFieldKey.DOWN,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "mortgage_down_field",
                                prefix = currencySymbol,
                                focusRequester = downFocusRequester,
                                onActivateDexPad = { activePadField = MortgageFieldKey.DOWN },
                                onNativeValueChange = { downPaymentInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = MortgageFieldKey.DOWN
                                    else if (activeNativeField == MortgageFieldKey.DOWN) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() }
                            )

                            val livePriceVal = homePriceInput.parseNumericDouble()
                            val liveDownVal = downPaymentInput.parseNumericDouble()
                            val liveDownPct = if (livePriceVal > 0.0) (liveDownVal / livePriceVal) * 100.0 else 0.0
                            val downMetaText = "${formatPercent1(liveDownPct)} of the home price" +
                                if (liveDownVal > livePriceVal && livePriceVal > 0.0) " (capped at the price)" else ""
                            Text(
                                text = downMetaText,
                                modifier = Modifier
                                    .padding(start = 4.dp, end = 4.dp, top = 8.dp)
                                    .testTag("mortgage_down_meta"),
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    color = palette.mu
                                )
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DOWN_PAYMENT_CHIPS.forEach { pct ->
                                    val isSelected = livePriceVal > 0.0 && abs(liveDownPct - pct.toDouble()) < 0.05
                                    MortgageQuickChip(
                                        label = "$pct%",
                                        selected = isSelected,
                                        palette = palette,
                                        testTag = "mortgage_down_chip_$pct",
                                        onClick = {
                                            downPaymentInput = (livePriceVal * pct / 100.0).roundToInt().toString()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // 2-col Interest Rate (APR) + Loan Term
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HtmlPillInputField(
                                    label = MortgageFieldKey.RATE.label,
                                    rawValue = interestRateInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == MortgageFieldKey.RATE || activeNativeField == MortgageFieldKey.RATE,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "mortgage_rate_field",
                                    suffix = "%",
                                    focusRequester = rateFocusRequester,
                                    onActivateDexPad = { activePadField = MortgageFieldKey.RATE },
                                    onNativeValueChange = { interestRateInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = MortgageFieldKey.RATE
                                        else if (activeNativeField == MortgageFieldKey.RATE) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )

                                HtmlPillInputField(
                                    label = MortgageFieldKey.TERM.label,
                                    rawValue = termYearsInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == MortgageFieldKey.TERM || activeNativeField == MortgageFieldKey.TERM,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "mortgage_term_field",
                                    suffix = "years",
                                    focusRequester = termFocusRequester,
                                    onActivateDexPad = { activePadField = MortgageFieldKey.TERM },
                                    onNativeValueChange = { termYearsInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = MortgageFieldKey.TERM
                                        else if (activeNativeField == MortgageFieldKey.TERM) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // 3 Loan Term chips
                            val liveTermVal = termYearsInput.parseNumericDouble()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LOAN_TERM_CHIPS.forEach { yr ->
                                    val isSelected = termYearsInput.isNotBlank() && abs(liveTermVal - yr.toDouble()) < 1e-4
                                    MortgageQuickChip(
                                        label = "$yr years",
                                        selected = isSelected,
                                        palette = palette,
                                        testTag = "mortgage_term_chip_$yr",
                                        onClick = { termYearsInput = yr.toString() },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Collapsible Taxes, insurance and escrow drawer (.esc)
                            val escrowChevRotation by animateFloatAsState(
                                targetValue = if (escrowExpanded) 180f else 0f,
                                animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing),
                                label = "mortgageEscrowChev"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 14.dp)
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(palette.s2)
                                    .clickable {
                                        escrowExpanded = !escrowExpanded
                                        if (!escrowExpanded && activePadField != null && !activePadFieldOrder.contains(activePadField)) {
                                            activePadField = null
                                        }
                                    }
                                    .padding(horizontal = 18.dp, vertical = 16.dp)
                                    .testTag("mortgage_escrow_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HtmlIcon(
                                    name = HtmlIconName.SLIDERS,
                                    tint = palette.tx,
                                    size = 20.dp
                                )
                                Text(
                                    text = "Taxes, insurance and escrow",
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.tx
                                    )
                                )
                                HtmlIcon(
                                    name = HtmlIconName.CHEV_DOWN,
                                    tint = palette.mu,
                                    size = 20.dp,
                                    modifier = Modifier.graphicsLayer { rotationZ = escrowChevRotation }
                                )
                            }

                            AnimatedVisibility(
                                visible = escrowExpanded,
                                enter = fadeIn(tween(220)) + expandVertically(),
                                exit = fadeOut(tween(180)) + shrinkVertically()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp)
                                        .testTag("mortgage_escrow_body")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        HtmlPillInputField(
                                            label = MortgageFieldKey.TAX.label,
                                            rawValue = propertyTaxInput,
                                            numberFormat = numberFormat,
                                            isActive = activePadField == MortgageFieldKey.TAX || activeNativeField == MortgageFieldKey.TAX,
                                            useNativeKeyboard = localUseNativeKeyboard,
                                            palette = palette,
                                            testTag = "mortgage_tax_field",
                                            prefix = currencySymbol,
                                            focusRequester = taxFocusRequester,
                                            onActivateDexPad = { activePadField = MortgageFieldKey.TAX },
                                            onNativeValueChange = { propertyTaxInput = it },
                                            onNativeFocusChange = { focused ->
                                                if (focused) activeNativeField = MortgageFieldKey.TAX
                                                else if (activeNativeField == MortgageFieldKey.TAX) activeNativeField = null
                                            },
                                            onNativeDone = { commitCalculation() },
                                            modifier = Modifier.weight(1f)
                                        )

                                        HtmlPillInputField(
                                            label = MortgageFieldKey.INS.label,
                                            rawValue = insuranceInput,
                                            numberFormat = numberFormat,
                                            isActive = activePadField == MortgageFieldKey.INS || activeNativeField == MortgageFieldKey.INS,
                                            useNativeKeyboard = localUseNativeKeyboard,
                                            palette = palette,
                                            testTag = "mortgage_ins_field",
                                            prefix = currencySymbol,
                                            focusRequester = insFocusRequester,
                                            onActivateDexPad = { activePadField = MortgageFieldKey.INS },
                                            onNativeValueChange = { insuranceInput = it },
                                            onNativeFocusChange = { focused ->
                                                if (focused) activeNativeField = MortgageFieldKey.INS
                                                else if (activeNativeField == MortgageFieldKey.INS) activeNativeField = null
                                            },
                                            onNativeDone = { commitCalculation() },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        HtmlPillInputField(
                                            label = MortgageFieldKey.HOA.label,
                                            rawValue = hoaInput,
                                            numberFormat = numberFormat,
                                            isActive = activePadField == MortgageFieldKey.HOA || activeNativeField == MortgageFieldKey.HOA,
                                            useNativeKeyboard = localUseNativeKeyboard,
                                            palette = palette,
                                            testTag = "mortgage_hoa_field",
                                            prefix = currencySymbol,
                                            focusRequester = hoaFocusRequester,
                                            onActivateDexPad = { activePadField = MortgageFieldKey.HOA },
                                            onNativeValueChange = { hoaInput = it },
                                            onNativeFocusChange = { focused ->
                                                if (focused) activeNativeField = MortgageFieldKey.HOA
                                                else if (activeNativeField == MortgageFieldKey.HOA) activeNativeField = null
                                            },
                                            onNativeDone = { commitCalculation() },
                                            modifier = Modifier.weight(1f)
                                        )

                                        HtmlPillInputField(
                                            label = MortgageFieldKey.PMI.label,
                                            rawValue = pmiRateInput,
                                            numberFormat = numberFormat,
                                            isActive = activePadField == MortgageFieldKey.PMI || activeNativeField == MortgageFieldKey.PMI,
                                            useNativeKeyboard = localUseNativeKeyboard,
                                            palette = palette,
                                            testTag = "mortgage_pmi_field",
                                            suffix = "%",
                                            focusRequester = pmiFocusRequester,
                                            onActivateDexPad = { activePadField = MortgageFieldKey.PMI },
                                            onNativeValueChange = { pmiRateInput = it },
                                            onNativeFocusChange = { focused ->
                                                if (focused) activeNativeField = MortgageFieldKey.PMI
                                                else if (activeNativeField == MortgageFieldKey.PMI) activeNativeField = null
                                            },
                                            onNativeDone = { commitCalculation() },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    HtmlPillInputField(
                                        label = MortgageFieldKey.EXTRA.label,
                                        rawValue = extraPaymentInput,
                                        numberFormat = numberFormat,
                                        isActive = activePadField == MortgageFieldKey.EXTRA || activeNativeField == MortgageFieldKey.EXTRA,
                                        useNativeKeyboard = localUseNativeKeyboard,
                                        palette = palette,
                                        testTag = "mortgage_extra_field",
                                        prefix = currencySymbol,
                                        focusRequester = extraFocusRequester,
                                        onActivateDexPad = { activePadField = MortgageFieldKey.EXTRA },
                                        onNativeValueChange = { extraPaymentInput = it },
                                        onNativeFocusChange = { focused ->
                                            if (focused) activeNativeField = MortgageFieldKey.EXTRA
                                            else if (activeNativeField == MortgageFieldKey.EXTRA) activeNativeField = null
                                        },
                                        onNativeDone = { commitCalculation() },
                                        modifier = Modifier.padding(bottom = 14.dp)
                                    )
                                }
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
                                                activePadField = MortgageFieldKey.PRICE
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("mortgage_switch_to_dex_pad"),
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
                                testTag = "mortgage_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "mortgage_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Sections (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val resultMeta = buildString {
                            append("Principal and interest $piFormatted\n")
                            append("Taxes, insurance and fees $escrowAndPmiFormatted")
                            if (computation.extraMonthlyPayment > 0.005) {
                                append("\nPlus ${formatMoney(computation.extraMonthlyPayment)} extra principal")
                            }
                        }
                        HtmlInvertedResultCard(
                            label = "Total monthly housing cost (PITI)",
                            primaryValue = pitiFormatted,
                            primarySuffix = " / mo",
                            secondaryMeta = resultMeta,
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "mortgage",
                            onCopyClick = {
                                val copyValue = "$pitiFormatted / mo"
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Mortgage", copyValue))
                                showToast("Copied $copyValue")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Total monthly housing cost (PITI): $pitiFormatted / mo\n")
                                    append("Home price: ${formatMoney(computation.homePrice)}\n")
                                    append("Loan amount: ${formatMoney(computation.loanAmount)}\n")
                                    append("Principal & interest: $piFormatted / mo\n")
                                    append("Taxes, insurance & fees: $escrowAndPmiFormatted / mo\n")
                                    append("Total interest over $payoffDurationLabel: ${formatMoney(computation.totalInterestPaid)}")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Mortgage Estimate")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share mortgage calculation").apply {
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

                        // Monthly payment distribution
                        val segments = remember(computation, palette) {
                            listOf(
                                Triple("Principal and interest", palette.tx, computation.monthlyPrincipalInterest),
                                Triple("Property tax", palette.mu, computation.monthlyPropertyTax),
                                Triple("Home insurance", Color(0xFF5A5A5F), computation.monthlyInsurance),
                                Triple("HOA or condo fee", Color(0xFF3A3A3E), computation.monthlyHOA),
                                Triple("PMI", palette.amber, computation.monthlyPMI)
                            ).filter { it.third > 0.005 }
                        }
                        if (segments.isNotEmpty() && computation.totalMonthlyPITI > 0.0) {
                            HtmlSectionLabel(text = "Monthly payment distribution", palette = palette)
                            MortgageDistributionCard(
                                segments = segments,
                                totalPiti = computation.totalMonthlyPITI,
                                formatMoney = { formatMoney(it) },
                                formatPct1 = { formatPercent1(it) },
                                palette = palette
                            )
                        }

                        // Loan balance over time interactive chart
                        if (computation.remainingBalanceSeries.size >= 2) {
                            HtmlSectionLabel(text = "Loan balance over time", palette = palette)
                            val maxIndex = computation.remainingBalanceSeries.size - 1
                            val safeIdx = selectedChartIndex.coerceIn(0, maxIndex)
                            val selectedBal = computation.remainingBalanceSeries.getOrElse(safeIdx) { 0.0 }
                            val selectedCumInt = computation.cumulativeInterestSeries.getOrElse(safeIdx) { 0.0 }
                            val selectedPrincipalPaid = (computation.loanAmount - selectedBal).coerceAtLeast(0.0)
                            val selectedLabel = when {
                                safeIdx == 0 -> "Start of loan"
                                safeIdx == maxIndex && computation.actualPayoffMonths % 12 != 0 -> "End of loan"
                                else -> "Year $safeIdx"
                            }
                            val chartMeta = buildAnnotatedString {
                                append("Principal paid ")
                                withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                    append(formatMoney(selectedPrincipalPaid))
                                }
                                append(" · Interest paid ")
                                withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                    append(formatMoney(selectedCumInt))
                                }
                            }
                            HtmlInteractiveSeriesChartCard(
                                selectedIndex = safeIdx,
                                onSelectIndex = { selectedChartIndex = it },
                                selectedPointLabel = selectedLabel,
                                selectedPointPrimaryValue = formatMoney(selectedBal),
                                selectedPointMeta = chartMeta,
                                primarySeries = computation.remainingBalanceSeries,
                                secondarySeries = computation.cumulativeInterestSeries,
                                primaryColor = palette.tx,
                                secondaryColor = palette.mu,
                                fillTopAlpha = 0.16f,
                                maxScaleValue = (computation.loanAmount * 1.04).coerceAtLeast(1.0),
                                axisStartLabel = "Start",
                                axisMidLabel = formatAxisYear(computation.actualPayoffMonths / 2.0),
                                axisEndLabel = formatAxisYear(computation.actualPayoffMonths.toDouble()),
                                primaryLegendLabel = "Remaining balance",
                                secondaryLegendLabel = "Interest paid so far",
                                animationKey = displayedSnapshot,
                                palette = palette,
                                testTagPrefix = "mortgage"
                            )
                        }

                        // Affordability
                        HtmlSectionLabel(text = "Affordability", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Minimum monthly income" to formatMoney(computation.requiredMonthlyIncome28),
                                "Minimum annual income" to formatMoney(computation.requiredAnnualIncome28)
                            ),
                            palette = palette,
                            testTag = "mortgage_affordability_card"
                        )
                        Text(
                            text = "The 28% rule suggests keeping your total housing cost below 28% of gross monthly income.",
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.sp,
                                lineHeight = 19.5.sp,
                                color = palette.mu
                            )
                        )

                        // Term comparison
                        HtmlSectionLabel(text = "Term comparison", palette = palette)
                        MortgageTermComparisonCard(
                            currentYears = computation.loanTermYears,
                            altYears = computation.altTermYears,
                            currentMonthly = formatMoney(computation.totalMonthlyPITI),
                            altMonthly = formatMoney(computation.altTermMonthlyPITI),
                            currentInterest = formatCompactMoney(computation.baseTermInterest),
                            altInterest = formatCompactMoney(computation.altTermTotalInterest),
                            palette = palette
                        )

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        val breakdownRows = buildList {
                            add("Principal and interest" to "$piFormatted / mo")
                            add("Property tax" to "${formatMoney(computation.monthlyPropertyTax)} / mo")
                            add("Home insurance" to "${formatMoney(computation.monthlyInsurance)} / mo")
                            add(
                                "PMI" to if (computation.monthlyPMI > 0.005) {
                                    "${formatMoney(computation.monthlyPMI)} / mo"
                                } else {
                                    "None (LTV 80% or lower)"
                                }
                            )
                            add("HOA or condo fee" to "${formatMoney(computation.monthlyHOA)} / mo")
                            add("Loan amount" to formatMoney(computation.loanAmount))
                            add("Down payment" to "${formatMoney(computation.downPayment)} (${formatPercent1(computation.downPaymentPercent)})")
                            add("Loan-to-value (LTV)" to formatPercent1(computation.ltvPercent))
                            add("Total interest paid" to formatMoney(computation.totalInterestPaid))
                            if (computation.extraMonthlyPayment > 0.005 && computation.interestSavedWithExtra > 0.005) {
                                val savedLabel = if (computation.monthsSavedWithExtra >= 12) {
                                    "${computation.monthsSavedWithExtra / 12} yr ${computation.monthsSavedWithExtra % 12} mo"
                                } else {
                                    "${computation.monthsSavedWithExtra} mo"
                                }
                                add("Interest saved by extra payments" to formatMoney(computation.interestSavedWithExtra))
                                add("Paid off $savedLabel early" to "Done in $payoffDurationLabel")
                            }
                            add("Total lifetime cost" to formatMoney(computation.totalLoanCost))
                        }
                        HtmlKeyValueBreakdownCard(
                            rows = breakdownRows,
                            palette = palette,
                            testTag = "mortgage_breakdown_card"
                        )

                        // Annual amortization schedule
                        if (computation.schedule.isNotEmpty()) {
                            HtmlSectionLabel(text = "Annual amortization schedule", palette = palette)
                            HtmlYearByYearTableCard(
                                headerCol2 = "Principal",
                                headerCol3 = "Interest",
                                headerCol4 = "Balance",
                                rows = computation.schedule.map { yr ->
                                    YearTableDisplayRow(
                                        year = yr.year,
                                        col2 = formatCompactMoney(yr.principalPaid),
                                        col3 = formatCompactMoney(yr.interestPaid),
                                        col4 = formatCompactMoney(yr.endingBalance)
                                    )
                                },
                                showAll = showAllYears,
                                onToggleShowAll = { showAllYears = !showAllYears },
                                palette = palette,
                                testTagPrefix = "mortgage"
                            )
                        }

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpText = "For a ${formatCompactMoney(computation.homePrice)} home with ${formatCompactMoney(computation.downPayment)} down (${formatPercent1(computation.downPaymentPercent)}), your total monthly payment is $pitiFormatted. Over $payoffDurationLabel at ${formatRateClean(computation.annualInterestRate)}% fixed APR, you pay ${formatMoney(computation.totalInterestPaid)} in interest."
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "mortgage_interpretation_card"
                        )

                        // Informational note
                        val pmiNote = if (computation.monthlyPMI > 0.005) {
                            val dropOffMonths = computation.pmiDropOffMonth ?: computation.actualPayoffMonths
                            "PMI of ${formatMoney(computation.monthlyPMI)} a month applies until your balance reaches 80% of the home price, after about $dropOffMonths months. Your payment then drops to ${formatMoney(computation.totalMonthlyPITI - computation.monthlyPMI)}."
                        } else {
                            "No PMI is needed because your down payment is 20% or more."
                        }
                        val interestDiff = formatCompactMoney(abs(computation.baseTermInterest - computation.altTermTotalInterest))
                        val termNote = "A ${computation.altTermYears}-year term would cost about ${formatMoney(computation.altTermMonthlyPITI)} a month and save $interestDiff in interest${if (computation.altTermYears < computation.loanTermYears) "" else " less"}."
                        HtmlInfoNoteRow(
                            text = "$pmiNote $termNote",
                            palette = palette,
                            testTag = "mortgage_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val monthlyRatePct = CurrencyFormatUtils.formatNumber(computation.monthlyRate * 100.0, 4, 4, numberFormat)
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "Payment = L × i ÷ (1 − (1 + i)^−n)",
                            explanationBody = "L is the loan (${formatMoney(computation.loanAmount)}), i is the monthly rate ($monthlyRatePct%) and n is ${computation.totalScheduledMonths} payments. PITI adds property tax and insurance divided by 12, plus any HOA fee and PMI. PMI is the loan times the PMI rate ÷ 12, charged until the balance is at or below 80% of the price. Lifetime cost is the price plus all interest, taxes, insurance, fees and PMI over the term.",
                            palette = palette,
                            toggleTestTag = "mortgage_how_calculated_toggle",
                            bodyTestTag = "mortgage_how_calculated_body",
                            onToggle = { howCalculatedExpanded = !howCalculatedExpanded }
                        )
                    }
                }
            }
        }

        // Transparent Fading Top Bar
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    testTag = "mortgage_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val currentField = activePadField
        val currentIdx = if (currentField != null) activePadFieldOrder.indexOf(currentField) else -1
        val isLastField = currentField == null || currentIdx == activePadFieldOrder.lastIndex
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = currentField?.label.orEmpty(),
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "mortgage",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                if (currentField != null && currentIdx in 0 until activePadFieldOrder.lastIndex) {
                    activePadField = activePadFieldOrder[currentIdx + 1]
                } else {
                    commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: MortgageFieldKey.PRICE
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    runCatching { focusRequesterFor(fieldToFocus).requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Save Calculation Sheet
        val defaultSaveTitle = "Mortgage: $pitiFormatted / mo"
        val saveSubtitle = "${formatCompactMoney(computation.homePrice)} · ${formatRateClean(computation.annualInterestRate)}% · ${computation.loanTermYears} yrs"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val s = displayedSnapshot
                val sig = buildSignature(s)
                val inputsSummary = "Home: $currencySymbol${s.priceRaw} (Down: $currencySymbol${s.downRaw}) @ ${s.rateRaw}% for ${s.termRaw}yrs"
                val resultState = "$pitiFormatted / mo"
                val resultSummary = "Total Monthly Housing Cost (PITI): $resultState"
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
private fun MortgageQuickChip(
    label: String,
    selected: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "mortChipScale"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) palette.tx else palette.s2,
        animationSpec = tween(180),
        label = "mortChipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) palette.bg else palette.mu,
        animationSpec = tween(180),
        label = "mortChipTx"
    )

    Box(
        modifier = modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        )
    }
}

@Composable
private fun MortgageDistributionCard(
    segments: List<Triple<String, Color, Double>>,
    totalPiti: Double,
    formatMoney: (Double) -> String,
    formatPct1: (Double) -> String,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("mortgage_distribution_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp)
                .testTag("mortgage_distribution_bar"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            segments.forEach { (_, segColor, amount) ->
                val weightVal = (amount / totalPiti).toFloat().coerceAtLeast(0.01f)
                Box(
                    modifier = Modifier
                        .weight(weightVal)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(segColor)
                )
            }
        }

        segments.forEach { (label, segColor, amount) ->
            val pct = (amount / totalPiti) * 100.0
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
                        .background(segColor)
                )
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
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
                    text = formatPct1(pct),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(52.dp),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.mu
                    )
                )
            }
        }
    }
}

@Composable
private fun MortgageTermComparisonCard(
    currentYears: Int,
    altYears: Int,
    currentMonthly: String,
    altMonthly: String,
    currentInterest: String,
    altInterest: String,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("mortgage_term_comparison_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.weight(1.1f))
            Text(
                text = "$currentYears years",
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = "$altYears years",
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
        }

        val rows = listOf(
            Triple("Monthly total", currentMonthly, altMonthly),
            Triple("Total interest", currentInterest, altInterest)
        )
        rows.forEach { (label, valCurrent, valAlt) ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1.1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.mu
                    )
                )
                Text(
                    text = valCurrent,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
                Text(
                    text = valAlt,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }
    }
}
