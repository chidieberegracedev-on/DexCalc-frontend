package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import com.example.engine.CompoundInterestEngine
import com.example.engine.SmartResult
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.parseNumericDouble
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.screens.HtmlCircleIconButton
import com.example.ui.screens.HtmlFloatingBottomSheet
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSectionLabel
import com.example.ui.screens.HtmlSheetHeader
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.HtmlStaggeredBlock
import com.example.ui.screens.HtmlTopToastOverlay
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import com.example.ui.screens.rememberMoreSettingsPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class CompoundFieldKey {
    PRINCIPAL,
    RATE,
    YEARS,
    CONTRIBUTION
}

private data class CompoundSnapshot(
    val principalRaw: String,
    val rateRaw: String,
    val yearsRaw: String,
    val contribRaw: String,
    val frequency: Int
)

private data class CompoundingFrequencyOption(
    val name: String,
    val frequency: Int
) {
    val pillLabel: String get() = "$name ($frequency/yr)"
    val subtitle: String get() = if (frequency == 1) "1 time a year" else "$frequency times a year"
}

private val COMPOUNDING_OPTIONS = listOf(
    CompoundingFrequencyOption("Annually", 1),
    CompoundingFrequencyOption("Semiannually", 2),
    CompoundingFrequencyOption("Quarterly", 4),
    CompoundingFrequencyOption("Monthly", 12),
    CompoundingFrequencyOption("Daily", 365)
)

@Composable
fun CompoundInterestScreen(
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

    val principalFocusRequester = remember { FocusRequester() }
    val rateFocusRequester = remember { FocusRequester() }
    val yearsFocusRequester = remember { FocusRequester() }
    val contribFocusRequester = remember { FocusRequester() }

    var principalInput by remember { mutableStateOf("10000") }
    var rateInput by remember { mutableStateOf("8.5") }
    var yearsInput by remember { mutableStateOf("10") }
    var monthlyContribInput by remember { mutableStateOf("300") }
    var selectedFrequency by remember { mutableIntStateOf(12) }

    var committedSnapshot by remember {
        mutableStateOf(
            CompoundSnapshot(
                principalRaw = "10000",
                rateRaw = "8.5",
                yearsRaw = "10",
                contribRaw = "300",
                frequency = 12
            )
        )
    }

    var activePadField by remember { mutableStateOf<CompoundFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<CompoundFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var showFreqSheet by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var showAllYears by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }
    var selectedChartYear by remember { mutableIntStateOf(10) }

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

    fun buildSignature(snap: CompoundSnapshot): String {
        val p = snap.principalRaw.parseNumericDouble()
        val r = snap.rateRaw.parseNumericDouble()
        val y = snap.yearsRaw.parseNumericDouble().roundToInt().coerceIn(1, 50)
        val m = snap.contribRaw.parseNumericDouble()
        return "COMPOUND|p=$p|r=$r|y=$y|m=$m|freq=${snap.frequency}"
    }

    val currentLiveSnapshot = CompoundSnapshot(
        principalRaw = principalInput,
        rateRaw = rateInput,
        yearsRaw = yearsInput,
        contribRaw = monthlyContribInput,
        frequency = selectedFrequency
    )
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        CompoundInterestEngine.computeCompoundDetailed(
            principal = displayedSnapshot.principalRaw.parseNumericDouble(),
            annualRatePercent = displayedSnapshot.rateRaw.parseNumericDouble(),
            years = displayedSnapshot.yearsRaw.parseNumericDouble().roundToInt().coerceIn(1, 50),
            compoundingFrequency = displayedSnapshot.frequency,
            monthlyContribution = displayedSnapshot.contribRaw.parseNumericDouble(),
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

    fun commitCalculation(isRestored: Boolean = false) {
        val pVal = principalInput.parseNumericDouble()
        val rVal = rateInput.parseNumericDouble()
        val yRaw = yearsInput.parseNumericDouble()
        val yVal = yRaw.roundToInt().coerceIn(1, 50)
        val mVal = monthlyContribInput.parseNumericDouble()

        if ((principalInput.isBlank() || pVal <= 0.0) && (monthlyContribInput.isBlank() || mVal <= 0.0)) {
            showToast("Enter a deposit or contribution")
            return
        }
        if (yearsInput.isBlank() || yRaw <= 0.0) {
            showToast("Enter investment period in years")
            return
        }

        val targetSnap = CompoundSnapshot(
            principalRaw = principalInput,
            rateRaw = rateInput,
            yearsRaw = yearsInput,
            contribRaw = monthlyContribInput,
            frequency = selectedFrequency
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

        val comp = CompoundInterestEngine.computeCompoundDetailed(
            principal = pVal,
            annualRatePercent = rVal,
            years = yVal,
            compoundingFrequency = selectedFrequency,
            monthlyContribution = mVal,
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        selectedChartYear = comp.years
        showAllYears = false
        isCalculating = false

        val inputsSummary = "P: $currencySymbol$principalInput | $yVal yrs @ ${rateInput}%"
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
        if (restoredState != null && restoredState.calculatorId == "COMPOUND") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["p"]?.let { principalInput = it.removeSuffix(".0").ifBlank { principalInput } }
            params["r"]?.let { rateInput = it.removeSuffix(".0").ifBlank { rateInput } }
            params["y"]?.let { yearsInput = it.removeSuffix(".0").ifBlank { yearsInput } }
            params["m"]?.let { monthlyContribInput = it.removeSuffix(".0").ifBlank { monthlyContribInput } }
            params["freq"]?.toIntOrNull()?.let { f ->
                if (COMPOUNDING_OPTIONS.any { it.frequency == f }) {
                    selectedFrequency = f
                }
            }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: CompoundFieldKey): String = when (field) {
        CompoundFieldKey.PRINCIPAL -> principalInput
        CompoundFieldKey.RATE -> rateInput
        CompoundFieldKey.YEARS -> yearsInput
        CompoundFieldKey.CONTRIBUTION -> monthlyContribInput
    }

    fun setFieldValue(field: CompoundFieldKey, value: String) {
        when (field) {
            CompoundFieldKey.PRINCIPAL -> principalInput = value
            CompoundFieldKey.RATE -> rateInput = value
            CompoundFieldKey.YEARS -> yearsInput = value
            CompoundFieldKey.CONTRIBUTION -> monthlyContribInput = value
        }
    }

    fun handleKeypadPress(key: String) {
        val field = activePadField ?: return
        var current = getFieldValue(field)
        when (key) {
            "del" -> current = current.dropLast(1)
            "." -> {
                if (field == CompoundFieldKey.YEARS || current.contains('.')) return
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
        val clean = if (field == CompoundFieldKey.YEARS) sanitized.substringBefore(".") else sanitized
        if (clean.isEmpty()) {
            showToast("Nothing to paste")
        } else {
            setFieldValue(field, clean)
        }
    }

    val isPadVisible = activePadField != null && !localUseNativeKeyboard
    val topContentOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val scrollBottomPadding by animateDpAsState(
        targetValue = if (isPadVisible) 370.dp else 60.dp,
        animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing),
        label = "compoundPadSpace"
    )

    val selectedFreqOption = remember(selectedFrequency) {
        COMPOUNDING_OPTIONS.find { it.frequency == selectedFrequency } ?: COMPOUNDING_OPTIONS[3]
    }
    val displayedFreqOption = remember(computation.compoundingFrequency) {
        COMPOUNDING_OPTIONS.find { it.frequency == computation.compoundingFrequency } ?: COMPOUNDING_OPTIONS[3]
    }

    val fvFormatted = formatMoney(computation.futureValue)
    val interestFormatted = formatMoney(computation.totalInterestEarned)
    val principalFormatted = formatMoney(computation.principal)
    val contribFormatted = formatMoney(computation.monthlyContribution)
    val totalContribFormatted = formatMoney(computation.totalContributions)
    val multiplierFormatted = "${CurrencyFormatUtils.formatNumber(computation.growthMultiplier, 2, 2, numberFormat)}x"
    val eayFormatted = "${CurrencyFormatUtils.formatNumber(computation.effectiveAnnualYieldPercent, 2, 2, numberFormat)}%"
    val rateFormatted = formatRateStr(computation.annualRatePercent)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("compound_interest_screen")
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
                            text = "Compound interest",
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
                            text = "Project long-term growth with monthly contributions.",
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
                                .testTag("compound_form_card")
                        ) {
                            HtmlPillInputField(
                                label = "Initial principal deposit",
                                rawValue = principalInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == CompoundFieldKey.PRINCIPAL || activeNativeField == CompoundFieldKey.PRINCIPAL,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "compound_principal_field",
                                prefix = currencySymbol,
                                focusRequester = principalFocusRequester,
                                onActivateDexPad = { activePadField = CompoundFieldKey.PRINCIPAL },
                                onNativeValueChange = { principalInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = CompoundFieldKey.PRINCIPAL
                                    else if (activeNativeField == CompoundFieldKey.PRINCIPAL) activeNativeField = null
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
                                    label = "Annual rate",
                                    rawValue = rateInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == CompoundFieldKey.RATE || activeNativeField == CompoundFieldKey.RATE,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "compound_rate_field",
                                    suffix = "%",
                                    focusRequester = rateFocusRequester,
                                    onActivateDexPad = { activePadField = CompoundFieldKey.RATE },
                                    onNativeValueChange = { rateInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = CompoundFieldKey.RATE
                                        else if (activeNativeField == CompoundFieldKey.RATE) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )

                                HtmlPillInputField(
                                    label = "Period",
                                    rawValue = yearsInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == CompoundFieldKey.YEARS || activeNativeField == CompoundFieldKey.YEARS,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "compound_years_field",
                                    suffix = "years",
                                    focusRequester = yearsFocusRequester,
                                    onActivateDexPad = { activePadField = CompoundFieldKey.YEARS },
                                    onNativeValueChange = { yearsInput = it.substringBefore(".") },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = CompoundFieldKey.YEARS
                                        else if (activeNativeField == CompoundFieldKey.YEARS) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            HtmlPillInputField(
                                label = "Monthly additional contribution",
                                rawValue = monthlyContribInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == CompoundFieldKey.CONTRIBUTION || activeNativeField == CompoundFieldKey.CONTRIBUTION,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "compound_contrib_field",
                                prefix = currencySymbol,
                                focusRequester = contribFocusRequester,
                                onActivateDexPad = { activePadField = CompoundFieldKey.CONTRIBUTION },
                                onNativeValueChange = { monthlyContribInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = CompoundFieldKey.CONTRIBUTION
                                    else if (activeNativeField == CompoundFieldKey.CONTRIBUTION) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // Compounding frequency selector (.fld + .fl + .in.sel)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                            ) {
                                Text(
                                    text = "Compounding frequency",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.mu
                                    )
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(30.dp))
                                        .background(palette.s2)
                                        .clickable {
                                            activePadField = null
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            showFreqSheet = true
                                        }
                                        .padding(horizontal = 20.dp)
                                        .testTag("compound_freq_selector"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = selectedFreqOption.pillLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tx
                                        )
                                    )
                                    HtmlIcon(
                                        name = HtmlIconName.CHEV_DOWN,
                                        tint = palette.mu,
                                        size = 20.dp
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
                                                activePadField = CompoundFieldKey.PRINCIPAL
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("compound_switch_to_dex_pad"),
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
                                testTag = "compound_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "compound_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Sections (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Estimated future balance",
                            primaryValue = fvFormatted,
                            primarySuffix = null,
                            secondaryMeta = "$interestFormatted interest · $multiplierFormatted your contributions",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "compound",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Compound Interest", fvFormatted))
                                showToast("Copied $fvFormatted")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Estimated future balance: $fvFormatted\n")
                                    append("Initial deposit: $principalFormatted\n")
                                    append("Monthly contribution: $contribFormatted\n")
                                    append("Period: ${computation.years} years @ $rateFormatted% (${displayedFreqOption.pillLabel})\n")
                                    append("Total contributions: $totalContribFormatted\n")
                                    append("Total interest earned: $interestFormatted ($multiplierFormatted)")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Compound Interest Growth")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share compound projection").apply {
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

                        // Interactive Growth over time chart
                        HtmlSectionLabel(text = "Growth over time", palette = palette)
                        val maxYr = (computation.balanceSeries.size - 1).coerceAtLeast(0)
                        val safeYear = selectedChartYear.coerceIn(0, maxYr)
                        val selBalance = computation.balanceSeries.getOrElse(safeYear) { 0.0 }
                        val selContrib = computation.contributionSeries.getOrElse(safeYear) { 0.0 }
                        val selInterest = (selBalance - selContrib).coerceAtLeast(0.0)
                        val chartMeta = buildAnnotatedString {
                            append("Contributions ")
                            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                append(formatMoney(selContrib))
                            }
                            append(" · Interest ")
                            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                append(formatMoney(selInterest))
                            }
                        }
                        HtmlInteractiveSeriesChartCard(
                            selectedIndex = safeYear,
                            onSelectIndex = { selectedChartYear = it },
                            selectedPointLabel = "Year $safeYear",
                            selectedPointPrimaryValue = formatMoney(selBalance),
                            selectedPointMeta = chartMeta,
                            primarySeries = computation.balanceSeries,
                            secondarySeries = computation.contributionSeries,
                            primaryColor = palette.green,
                            secondaryColor = palette.mu,
                            fillTopAlpha = 0.28f,
                            maxScaleValue = computation.futureValue * 1.06,
                            axisStartLabel = "Year 0",
                            axisMidLabel = "Year ${(computation.years / 2.0).roundToInt()}",
                            axisEndLabel = "Year ${computation.years}",
                            primaryLegendLabel = "Balance",
                            secondaryLegendLabel = "Contributions",
                            animationKey = displayedSnapshot,
                            palette = palette,
                            testTagPrefix = "compound"
                        )

                        // Where the balance comes from
                        HtmlSectionLabel(text = "Where the balance comes from", palette = palette)
                        CompoundBalanceSourcesCard(
                            initialDeposit = computation.principal,
                            recurringContributions = computation.totalRecurringContributions,
                            interestEarned = computation.totalInterestEarned,
                            futureBalance = computation.futureValue,
                            formatMoney = { formatMoney(it) },
                            palette = palette
                        )

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Initial deposit" to principalFormatted,
                                "Monthly contribution" to contribFormatted,
                                "Total contributions" to totalContribFormatted,
                                "Total interest earned" to interestFormatted,
                                "Growth multiplier" to multiplierFormatted,
                                "Effective annual yield" to eayFormatted
                            ),
                            palette = palette,
                            testTag = "compound_breakdown_card"
                        )

                        // Year by year table
                        HtmlSectionLabel(text = "Year by year", palette = palette)
                        val yearRows = (1..computation.years).map { y ->
                            val contribAtY = computation.contributionSeries.getOrElse(y) { 0.0 }
                            val balAtY = computation.balanceSeries.getOrElse(y) { 0.0 }
                            val intAtY = (balAtY - contribAtY).coerceAtLeast(0.0)
                            YearTableDisplayRow(
                                year = y,
                                col2 = formatCompactMoney(contribAtY),
                                col3 = formatCompactMoney(intAtY),
                                col4 = formatCompactMoney(balAtY)
                            )
                        }
                        HtmlYearByYearTableCard(
                            headerCol2 = "Contributed",
                            headerCol3 = "Interest",
                            headerCol4 = "Balance",
                            rows = yearRows,
                            showAll = showAllYears,
                            col3AccentColor = palette.green,
                            onToggleShowAll = { showAllYears = !showAllYears },
                            palette = palette,
                            testTagPrefix = "compound"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpText = "Over ${computation.years} years at $rateFormatted% with $contribFormatted a month, your investment grows to $fvFormatted. Of that, $interestFormatted is compound interest."
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "compound_interpretation_card"
                        )

                        // Informational note
                        HtmlInfoNoteRow(
                            text = "Reinvesting interest and contributing consistently speeds up compounding, especially in later years. Returns are not guaranteed, and this is an estimate.",
                            palette = palette,
                            testTag = "compound_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val totalMonths = computation.years * 12
                        val effMonthlyPct = CurrencyFormatUtils.formatNumber(computation.effectiveMonthlyRate * 100.0, 4, 4, numberFormat)
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "Balance = (balance + $contribFormatted) × (1 + $effMonthlyPct%), repeated $totalMonths times",
                            explanationBody = "The monthly rate comes from your annual rate and compounding frequency: (1 + rate ÷ ${computation.compoundingFrequency})^(${computation.compoundingFrequency} ÷ 12) − 1. Contributions are added at the start of each month. Periods are rounded to whole years.",
                            palette = palette,
                            toggleTestTag = "compound_how_calculated_toggle",
                            bodyTestTag = "compound_how_calculated_body",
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
                    testTag = "compound_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            CompoundFieldKey.PRINCIPAL -> "Initial principal deposit"
            CompoundFieldKey.RATE -> "Annual rate"
            CompoundFieldKey.YEARS -> "Period"
            CompoundFieldKey.CONTRIBUTION -> "Monthly additional contribution"
            null -> ""
        }
        val isLastField = activePadField == CompoundFieldKey.CONTRIBUTION
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "compound",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    CompoundFieldKey.PRINCIPAL -> activePadField = CompoundFieldKey.RATE
                    CompoundFieldKey.RATE -> activePadField = CompoundFieldKey.YEARS
                    CompoundFieldKey.YEARS -> activePadField = CompoundFieldKey.CONTRIBUTION
                    CompoundFieldKey.CONTRIBUTION, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: CompoundFieldKey.PRINCIPAL
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        CompoundFieldKey.PRINCIPAL -> principalFocusRequester
                        CompoundFieldKey.RATE -> rateFocusRequester
                        CompoundFieldKey.YEARS -> yearsFocusRequester
                        CompoundFieldKey.CONTRIBUTION -> contribFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Compounding Frequency Bottom Sheet (.sheet)
        CompoundingFrequencyBottomSheet(
            visible = showFreqSheet,
            selectedFrequency = selectedFrequency,
            palette = palette,
            onSelectFrequency = { freq ->
                selectedFrequency = freq
                showFreqSheet = false
            },
            onDismiss = { showFreqSheet = false }
        )

        // Save Calculation Sheet (separate from Favorite)
        val defaultSaveTitle = "Compound: $fvFormatted"
        val saveSubtitle = "$principalFormatted + $contribFormatted/mo · ${computation.years} yrs @ $rateFormatted%"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "P: $currencySymbol${displayedSnapshot.principalRaw} • ${displayedSnapshot.yearsRaw} yrs @ ${displayedSnapshot.rateRaw}% • $currencySymbol${displayedSnapshot.contribRaw}/mo"
                val resultState = fvFormatted
                val resultSummary = "Total: $fvFormatted"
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
private fun CompoundBalanceSourcesCard(
    initialDeposit: Double,
    recurringContributions: Double,
    interestEarned: Double,
    futureBalance: Double,
    formatMoney: (Double) -> String,
    palette: MoreSettingsPalette
) {
    val safeInit = initialDeposit.coerceAtLeast(0.0)
    val safeRec = recurringContributions.coerceAtLeast(0.0)
    val safeInt = interestEarned.coerceAtLeast(0.0)
    val denom = futureBalance.takeIf { it > 0.0 } ?: (safeInit + safeRec + safeInt).takeIf { it > 0.0 } ?: 1.0

    val initWeight by animateFloatAsState(
        targetValue = (safeInit / denom).toFloat().coerceAtLeast(if (safeInit > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "compBarInit"
    )
    val recWeight by animateFloatAsState(
        targetValue = (safeRec / denom).toFloat().coerceAtLeast(if (safeRec > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "compBarRec"
    )
    val intWeight by animateFloatAsState(
        targetValue = (safeInt / denom).toFloat().coerceAtLeast(if (safeInt > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "compBarInt"
    )

    val initColor = if (palette.isDark) Color(0xFF5A5A5F) else Color(0xFF8E8E93)
    val items = listOf(
        Triple("Initial deposit", safeInit, initColor),
        Triple("Monthly contributions", safeRec, palette.tx),
        Triple("Interest earned", safeInt, palette.green)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("compound_balance_sources_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp)
                .testTag("compound_balance_sources_bar"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (safeInit > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(initWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(initColor)
                )
            }
            if (safeRec > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(recWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.tx)
                )
            }
            if (safeInt > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(intWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.green)
                )
            }
        }

        items.forEach { (label, amount, dotColor) ->
            val pct = if (futureBalance > 0.0) ((amount / futureBalance) * 100.0).roundToInt() else 0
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

@Composable
private fun BoxScope.CompoundingFrequencyBottomSheet(
    visible: Boolean,
    selectedFrequency: Int,
    palette: MoreSettingsPalette,
    onSelectFrequency: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        Text(
            text = "Compounding frequency",
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = palette.tx
            )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("compound_freq_sheet"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            COMPOUNDING_OPTIONS.forEach { option ->
                val isSelected = option.frequency == selectedFrequency
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) palette.s2 else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectFrequency(option.frequency) }
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("compound_freq_option_${option.frequency}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.name,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tx
                            )
                        )
                        Text(
                            text = option.subtitle,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                    }
                    if (isSelected) {
                        HtmlIcon(
                            name = HtmlIconName.CHECK,
                            tint = palette.green,
                            size = 20.dp
                        )
                    }
                }
            }
        }
    }
}
