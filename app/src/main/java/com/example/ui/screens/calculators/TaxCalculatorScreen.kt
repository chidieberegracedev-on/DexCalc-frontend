package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.db.SavedCalculation
import com.example.data.tax.TaxEngine
import com.example.data.tax.TaxProfile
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
import java.util.Locale

private enum class TaxFieldKey {
    INCOME,
    CUSTOM_RATE,
    DEDUCTION
}

private data class TaxSnapshot(
    val countryName: String,
    val filingStatusId: String?,
    val incomeRaw: String,
    val customRateRaw: String,
    val deductionRaw: String
)

@Composable
fun TaxCalculatorScreen(
    initialCountry: String = "Nigeria",
    numberFormat: String = "1,234.56",
    autoSaveCalculations: Boolean = true,
    useDexNumericPad: Boolean = true,
    liveResultPreview: Boolean = false,
    restoredState: SavedCalculation? = null,
    onClearRestoredState: () -> Unit = {},
    onSetUseDexNumericPad: ((Boolean) -> Unit)? = null,
    onSelectTaxCountry: ((String) -> Unit)? = null,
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

    val incomeFocusRequester = remember { FocusRequester() }
    val rateFocusRequester = remember { FocusRequester() }
    val deductionFocusRequester = remember { FocusRequester() }

    val resolvedInitialProfile = remember(initialCountry) {
        TaxEngine.SUPPORTED_PRESETS.find {
            it.country.equals(initialCountry, ignoreCase = true) ||
                it.countryCode.equals(initialCountry, ignoreCase = true)
        } ?: TaxEngine.PRESET_NIGERIA
    }

    var selectedProfile by remember(resolvedInitialProfile.countryCode) {
        mutableStateOf(resolvedInitialProfile)
    }
    var selectedFilingStatusId by remember(resolvedInitialProfile.countryCode) {
        mutableStateOf(resolvedInitialProfile.filingStatuses.firstOrNull()?.id)
    }
    var incomeInput by remember {
        mutableStateOf(
            if (resolvedInitialProfile.countryCode.equals("NG", ignoreCase = true)) "12000000" else "120000"
        )
    }
    var customRateInput by remember { mutableStateOf("15") }
    var deductionInput by remember { mutableStateOf("0") }

    var committedSnapshot by remember {
        mutableStateOf(
            TaxSnapshot(
                countryName = resolvedInitialProfile.country,
                filingStatusId = resolvedInitialProfile.filingStatuses.firstOrNull()?.id,
                incomeRaw = if (resolvedInitialProfile.countryCode.equals("NG", ignoreCase = true)) "12000000" else "120000",
                customRateRaw = "15",
                deductionRaw = "0"
            )
        )
    }

    var activePadField by remember { mutableStateOf<TaxFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<TaxFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var showCountrySheet by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }

    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableStateOf(0) }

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

    fun resolveProfileByName(name: String): TaxProfile {
        return TaxEngine.SUPPORTED_PRESETS.find {
            it.country.equals(name, ignoreCase = true) ||
                it.countryCode.equals(name, ignoreCase = true)
        } ?: TaxEngine.PRESET_NIGERIA
    }

    fun buildSignature(snap: TaxSnapshot): String {
        val prof = resolveProfileByName(snap.countryName)
        val inc = snap.incomeRaw.parseNumericDouble()
        val ded = snap.deductionRaw.parseNumericDouble()
        val rate = if (prof.isGeneric) snap.customRateRaw.parseNumericDouble() else null
        return "TAX|country=${prof.country}|filingStatus=${snap.filingStatusId ?: "DEFAULT"}|income=$inc|manualRate=${rate ?: "AUTO"}|manualDed=$ded"
    }

    val currentLiveSnapshot = TaxSnapshot(
        countryName = selectedProfile.country,
        filingStatusId = selectedFilingStatusId,
        incomeRaw = incomeInput,
        customRateRaw = customRateInput,
        deductionRaw = deductionInput
    )

    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val displayedProfile = remember(displayedSnapshot.countryName) {
        resolveProfileByName(displayedSnapshot.countryName)
    }

    val computation = remember(displayedSnapshot, displayedProfile) {
        TaxEngine.computeTaxDetailed(
            grossIncome = displayedSnapshot.incomeRaw.parseNumericDouble(),
            profile = displayedProfile,
            selectedFilingStatusId = displayedSnapshot.filingStatusId,
            manualTaxRate = if (displayedProfile.isGeneric) displayedSnapshot.customRateRaw.parseNumericDouble() else null,
            manualDeduction = displayedSnapshot.deductionRaw.parseNumericDouble()
        )
    }

    val activeCurrencySymbol = selectedProfile.currencySymbol
    val displayedCurrencySymbol = displayedProfile.currencySymbol

    fun formatMoney(amount: Double, decimals: Int = 2): String {
        return "$displayedCurrencySymbol${CurrencyFormatUtils.formatAmount(amount, decimals, numberFormat)}"
    }

    fun formatPercent(pct: Double, decimals: Int = 2): String {
        return "${CurrencyFormatUtils.formatNumber(pct, decimals, decimals, numberFormat)}%"
    }

    fun formatBandRate(pct: Double): String {
        val clean = if (pct % 1.0 == 0.0) pct.toInt().toString() else CurrencyFormatUtils.formatNumber(pct, 0, 2, numberFormat)
        return "$clean%"
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val incVal = incomeInput.parseNumericDouble()
        val dedVal = deductionInput.parseNumericDouble()
        val rateVal = customRateInput.parseNumericDouble()

        if (incomeInput.isBlank() || incVal <= 0.0) {
            showToast("Enter your annual income")
            return
        }
        if (dedVal < 0.0) {
            showToast("Enter valid deductions")
            return
        }
        if (selectedProfile.isGeneric && (customRateInput.isBlank() || rateVal < 0.0 || rateVal > 100.0)) {
            showToast("Enter a tax rate between 0% and 100%")
            return
        }

        val targetSnap = TaxSnapshot(
            countryName = selectedProfile.country,
            filingStatusId = selectedFilingStatusId,
            incomeRaw = incomeInput,
            customRateRaw = customRateInput,
            deductionRaw = deductionInput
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

        val comp = TaxEngine.computeTaxDetailed(
            grossIncome = incVal,
            profile = selectedProfile,
            selectedFilingStatusId = selectedFilingStatusId,
            manualTaxRate = if (selectedProfile.isGeneric) rateVal else null,
            manualDeduction = dedVal
        )
        committedSnapshot = targetSnap
        isCalculating = false

        val inputsSummary = "${selectedProfile.country} (${selectedProfile.currency}) • Income: ${selectedProfile.currencySymbol}$incomeInput"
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
        if (restoredState != null && restoredState.calculatorId == "TAX") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["country"]?.let { cName ->
                val prof = resolveProfileByName(cName)
                selectedProfile = prof
                onSelectTaxCountry?.invoke(prof.country)
            }
            params["filingStatus"]?.let { fs ->
                selectedFilingStatusId = if (fs == "DEFAULT" || fs.isBlank()) {
                    selectedProfile.filingStatuses.firstOrNull()?.id
                } else {
                    fs
                }
            }
            params["income"]?.let { incomeInput = it.removeSuffix(".0").ifBlank { incomeInput } }
            params["manualRate"]?.let { mr ->
                if (mr != "AUTO" && mr.isNotBlank()) {
                    customRateInput = mr.removeSuffix(".0")
                }
            }
            params["manualDed"]?.let { md ->
                deductionInput = md.removeSuffix(".0").ifBlank { "0" }
            }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: TaxFieldKey): String = when (field) {
        TaxFieldKey.INCOME -> incomeInput
        TaxFieldKey.CUSTOM_RATE -> customRateInput
        TaxFieldKey.DEDUCTION -> deductionInput
    }

    fun setFieldValue(field: TaxFieldKey, value: String) {
        when (field) {
            TaxFieldKey.INCOME -> incomeInput = value
            TaxFieldKey.CUSTOM_RATE -> customRateInput = value
            TaxFieldKey.DEDUCTION -> deductionInput = value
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
        label = "taxPadSpace"
    )

    val totalTaxFormatted = formatMoney(computation.totalTax, 2)
    val netTakeHomeFormatted = formatMoney(computation.netTakeHome, 2)
    val grossIncomeFormatted = formatMoney(computation.grossIncome, 2)
    val grossIncomeCompact = formatMoney(computation.grossIncome, 0)
    val taxableBaseFormatted = formatMoney(computation.taxableBase, 2)
    val taxableBaseCompact = formatMoney(computation.taxableBase, 0)
    val totalDeductionsFormatted = formatMoney(computation.totalDeductions, 2)
    val totalDeductionsCompact = formatMoney(computation.totalDeductions, 0)
    val effectiveRateFormatted = formatPercent(computation.effectiveRatePercent, 2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("tax_calculator_screen")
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
                // Header + Country Selector + Form Card (.blk)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Tax calculator",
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
                            text = "Estimate your tax using country bracket rules.",
                            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )

                        // Tax regime country selector (.cty)
                        TaxCountrySelectorButton(
                            profile = selectedProfile,
                            palette = palette,
                            onClick = {
                                activePadField = null
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                showCountrySheet = true
                            }
                        )

                        // Form card (.card)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                                .testTag("tax_form_card")
                        ) {
                            // Filing status segmented selector when country supports multiple statuses (e.g. US)
                            if (selectedProfile.filingStatuses.isNotEmpty()) {
                                val options = selectedProfile.filingStatuses.map { status ->
                                    val shortLabel = when (status.id) {
                                        "JOINT" -> "Joint"
                                        "HEAD_OF_HOUSEHOLD" -> "Head"
                                        else -> status.label
                                    }
                                    status.id to shortLabel
                                }
                                HtmlSegmentedSelector(
                                    options = options,
                                    selectedKey = selectedFilingStatusId ?: options.first().first,
                                    palette = palette,
                                    testTagPrefix = "tax_filing_status",
                                    onSelect = { key ->
                                        selectedFilingStatusId = key
                                        activePadField = null
                                    },
                                    modifier = Modifier.padding(bottom = 16.dp)
                                )
                            }

                            // Annual gross income
                            HtmlPillInputField(
                                label = "Annual gross income",
                                rawValue = incomeInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == TaxFieldKey.INCOME || activeNativeField == TaxFieldKey.INCOME,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "tax_income_field",
                                prefix = activeCurrencySymbol,
                                focusRequester = incomeFocusRequester,
                                onActivateDexPad = { activePadField = TaxFieldKey.INCOME },
                                onNativeValueChange = { incomeInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = TaxFieldKey.INCOME
                                    else if (activeNativeField == TaxFieldKey.INCOME) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // Custom tax rate when Generic Mode is selected
                            if (selectedProfile.isGeneric) {
                                HtmlPillInputField(
                                    label = "Custom tax rate",
                                    rawValue = customRateInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == TaxFieldKey.CUSTOM_RATE || activeNativeField == TaxFieldKey.CUSTOM_RATE,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "tax_rate_field",
                                    suffix = "%",
                                    focusRequester = rateFocusRequester,
                                    onActivateDexPad = { activePadField = TaxFieldKey.CUSTOM_RATE },
                                    onNativeValueChange = { customRateInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = TaxFieldKey.CUSTOM_RATE
                                        else if (activeNativeField == TaxFieldKey.CUSTOM_RATE) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.padding(bottom = 14.dp)
                                )
                            }

                            // Additional deductions or expenses (optional)
                            HtmlPillInputField(
                                label = "Additional deductions or expenses (optional)",
                                rawValue = deductionInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == TaxFieldKey.DEDUCTION || activeNativeField == TaxFieldKey.DEDUCTION,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "tax_deduction_field",
                                prefix = activeCurrencySymbol,
                                focusRequester = deductionFocusRequester,
                                onActivateDexPad = { activePadField = TaxFieldKey.DEDUCTION },
                                onNativeValueChange = { deductionInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = TaxFieldKey.DEDUCTION
                                    else if (activeNativeField == TaxFieldKey.DEDUCTION) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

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
                                                activePadField = TaxFieldKey.INCOME
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("tax_switch_to_dex_pad"),
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tx
                                        )
                                    )
                                }
                            }

                            // Dirty hint (.hint)
                            HtmlDirtyHint(
                                visible = isDirty,
                                palette = palette,
                                testTag = "tax_dirty_hint"
                            )

                            // Calculate button (.btn)
                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "tax_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Card + Tax by Band + Breakdown + What This Means + Note + How Calculated
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Estimated total tax",
                            primaryValue = totalTaxFormatted,
                            primarySuffix = null,
                            secondaryMeta = "$effectiveRateFormatted effective rate · $netTakeHomeFormatted net",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "tax",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Tax", totalTaxFormatted))
                                showToast("Copied $totalTaxFormatted")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Tax regime: ${displayedProfile.country} (${displayedProfile.currency})\n")
                                    append("Estimated total tax: $totalTaxFormatted\n")
                                    append("Effective rate: $effectiveRateFormatted\n")
                                    append("Gross income: $grossIncomeFormatted\n")
                                    append("Total deductions: −$totalDeductionsFormatted\n")
                                    append("Taxable base: $taxableBaseFormatted\n")
                                    append("Net take-home: $netTakeHomeFormatted")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Tax Estimate (${displayedProfile.country})")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share tax calculation").apply {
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

                        // Tax by band (.lbl + .card with .band rows)
                        HtmlSectionLabel(text = "Tax by band", palette = palette)
                        TaxByBandCard(
                            computation = computation,
                            formatMoneyCompact = { amt -> formatMoney(amt, 0) },
                            formatBandRate = ::formatBandRate,
                            palette = palette
                        )

                        // Breakdown (.lbl + .card.kvc)
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        val breakdownRows = buildList {
                            add("Gross income" to grossIncomeFormatted)
                            computation.deductionLines.forEach { line ->
                                add(line.label to "−${formatMoney(line.amount, 2)}")
                            }
                            add("Total deductions" to "−$totalDeductionsFormatted")
                            add("Taxable base" to taxableBaseFormatted)
                            add("Net take-home" to netTakeHomeFormatted)
                            add("Effective rate" to effectiveRateFormatted)
                        }
                        HtmlKeyValueBreakdownCard(
                            rows = breakdownRows,
                            palette = palette,
                            testTag = "tax_breakdown_card"
                        )

                        // What this means (.lbl + .card.tx)
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpText = "Out of $grossIncomeCompact gross income, statutory reliefs and deductions reduce your taxable base to $taxableBaseCompact. You pay $totalTaxFormatted in tax ($effectiveRateFormatted of gross) and keep $netTakeHomeFormatted."
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "tax_interpretation_card"
                        )

                        // Informational recommendation/tip (.note)
                        HtmlInfoNoteRow(
                            text = "Document pension, NHF, life assurance or deductible business expenses to reduce your taxable base legally.",
                            palette = palette,
                            testTag = "tax_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val taxAccBody = when {
                            displayedProfile.country.equals("Nigeria", ignoreCase = true) ->
                                "Relief is ₦200,000 plus 20% of gross. Pension is 8% of gross. The taxable base is then taxed band by band, from 7% up to 24%."
                            displayedProfile.isGeneric ->
                                "Deductions are subtracted from gross income, then the remaining taxable base is taxed at ${formatBandRate(displayedSnapshot.customRateRaw.parseNumericDouble())}."
                            else ->
                                "${computation.ruleExplanation} The taxable base is then taxed band by band across progressive brackets."
                        }
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "$grossIncomeCompact − $totalDeductionsCompact = $taxableBaseCompact taxable",
                            explanationBody = taxAccBody,
                            palette = palette,
                            toggleTestTag = "tax_how_calculated_toggle",
                            bodyTestTag = "tax_how_calculated_body",
                            onToggle = { howCalculatedExpanded = !howCalculatedExpanded }
                        )
                    }
                }
            }
        }

        // Fading Top Bar (Back button only — NO Salary/Tax tab switch)
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    testTag = "tax_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Floating Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            TaxFieldKey.INCOME -> "Annual gross income"
            TaxFieldKey.CUSTOM_RATE -> "Custom tax rate"
            TaxFieldKey.DEDUCTION -> "Additional deductions or expenses (optional)"
            null -> ""
        }
        val padPrimaryLabel = when (activePadField) {
            TaxFieldKey.INCOME -> if (selectedProfile.isGeneric) "Next" else "Calculate"
            TaxFieldKey.CUSTOM_RATE -> "Calculate"
            TaxFieldKey.DEDUCTION -> "Calculate"
            null -> "Calculate"
        }
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = padPrimaryLabel,
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "tax",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    TaxFieldKey.INCOME -> {
                        if (selectedProfile.isGeneric) {
                            activePadField = TaxFieldKey.CUSTOM_RATE
                        } else {
                            commitCalculation()
                        }
                    }
                    TaxFieldKey.CUSTOM_RATE, TaxFieldKey.DEDUCTION, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: TaxFieldKey.INCOME
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        TaxFieldKey.INCOME -> incomeFocusRequester
                        TaxFieldKey.CUSTOM_RATE -> rateFocusRequester
                        TaxFieldKey.DEDUCTION -> deductionFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Country selection bottom sheet (.sheet)
        TaxCountryBottomSheet(
            visible = showCountrySheet,
            selectedCountryCode = selectedProfile.countryCode,
            palette = palette,
            onSelectProfile = { profile ->
                if (!profile.isSupported) {
                    showCountrySheet = false
                    showToast("${profile.country} rules are planned")
                } else {
                    selectedProfile = profile
                    selectedFilingStatusId = profile.filingStatuses.firstOrNull()?.id
                    onSelectTaxCountry?.invoke(profile.country)
                    showCountrySheet = false
                    showToast("${profile.country} (${profile.currency}) selected")
                }
            },
            onDismiss = { showCountrySheet = false }
        )

        // Save Calculation Sheet (separate from Favorite)
        val defaultSaveTitle = "${displayedProfile.country} Tax: $totalTaxFormatted"
        val saveSubtitle = "Gross: $grossIncomeFormatted · Net: $netTakeHomeFormatted"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "${displayedProfile.country} (${displayedProfile.currency}) • Income: $displayedCurrencySymbol${displayedSnapshot.incomeRaw}"
                val resultState = totalTaxFormatted
                val resultSummary = "Estimated Total Tax: $totalTaxFormatted ($effectiveRateFormatted effective rate)"
                onSaveCalculation?.invoke(customTitle, sig, inputsSummary, resultState, resultSummary)
                showSaveSheet = false
                showToast("Calculation saved")
            },
            onDismiss = { showSaveSheet = false }
        )

        // Top Pill Toast (.toast)
        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

/**
 * Tax regime country selector button matching `.cty` in `DexCalc · Salary and Tax.html`:
 * `.cty { width: 100%; display: flex; align-items: center; gap: 14px; background: var(--s1); border-radius: 26px; padding: 14px 18px; margin-bottom: 12px }`
 * `.cty .flg { width: 40px; height: 40px; border-radius: 20px; background: var(--s2); display: flex; align-items: center; justify-content: center; font-size: 20px }`
 * `.cty b { display: block; font-size: 16px; font-weight: 600 }`
 * `.cty small { color: var(--mu); font-size: 13px }`
 * `.cty .tag { font-size: 12px; font-weight: 600; color: var(--mu) }`
 */
@Composable
private fun TaxCountrySelectorButton(
    profile: TaxProfile,
    palette: MoreSettingsPalette,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "ctyScale"
    )
    val flagEmoji = remember(profile.countryCode) { countryCodeToFlag(profile.countryCode) }
    val statusTag = when {
        profile.isGeneric -> "Custom rate"
        profile.isSupported -> "Verified"
        else -> "Planned"
    }

    Row(
        modifier = Modifier
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(26.dp))
            .background(palette.s1)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("tax_country_selector"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.s2),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = flagEmoji,
                fontSize = 20.sp
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Tax regime country",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )
            Text(
                text = if (profile.isGeneric) profile.country else "${profile.country} (${profile.currency})",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
        }

        Text(
            text = statusTag,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.mu
            )
        )

        HtmlIcon(
            name = HtmlIconName.CHEV_DOWN,
            tint = palette.mu,
            size = 18.dp
        )
    }
}

/**
 * Progressive "Tax by band" card matching `.band` in `DexCalc · Salary and Tax.html`:
 * `.band { padding: 12px 0 }`
 * `.band + .band { border-top: 1px solid var(--s2) }`
 * `.band .bt { display: flex; justify-content: space-between; font-size: 14px; margin-bottom: 8px }`
 * `.band .bt span { color: var(--mu) }`
 * `.band .bt b { font-weight: 600 }`
 * `.band .tr { height: 6px; border-radius: 3px; background: var(--s2); overflow: hidden }`
 * `.band .fl2 { height: 100%; border-radius: 3px; background: var(--tx); transition: width .5s }`
 */
@Composable
private fun TaxByBandCard(
    computation: TaxEngine.TaxComputation,
    formatMoneyCompact: (Double) -> String,
    formatBandRate: (Double) -> String,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("tax_bands_card")
    ) {
        if (computation.bands.isEmpty() || computation.taxableBase <= 0.0) {
            Text(
                text = "No taxable income after deductions.",
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .testTag("tax_bands_empty"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )
        } else {
            val totalTax = computation.totalTax
            computation.bands.forEachIndexed { index, band ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.s2)
                    )
                }

                val targetFraction = if (totalTax > 0.0) {
                    (band.taxAmount / totalTax).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animatedFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
                    label = "bandFill_$index"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .testTag("tax_band_row_$index")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatBandRate(band.ratePercent)} on ${formatMoneyCompact(band.taxableAmount)}",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                        Text(
                            text = formatMoneyCompact(band.taxAmount),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.tx
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.s2)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(palette.tx)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating searchable Tax Regime Country Bottom Sheet matching `.scrim` + `.sheet` in `DexCalc · Salary and Tax.html`.
 */
@Composable
private fun TaxCountryBottomSheet(
    visible: Boolean,
    selectedCountryCode: String,
    palette: MoreSettingsPalette,
    onSelectProfile: (TaxProfile) -> Unit,
    onDismiss: () -> Unit
) {
    if (visible) {
        BackHandler { onDismiss() }
    }

    var searchQuery by remember(visible) { mutableStateOf("") }
    val allProfiles = remember { TaxEngine.ALL_PRESETS }
    val filteredProfiles = remember(searchQuery, allProfiles) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            allProfiles
        } else {
            allProfiles.filter {
                it.country.lowercase(Locale.US).contains(q) ||
                    it.currency.lowercase(Locale.US).contains(q) ||
                    it.countryCode.lowercase(Locale.US).contains(q)
            }
        }
    }

    // Scrim (.scrim)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(180)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
                .testTag("tax_country_sheet_scrim")
        )
    }

    // Floating sheet (.sheet)
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(220)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(180)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(21f)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 10.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp)
                    .heightIn(max = 580.dp)
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(34.dp),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                    .clip(RoundedCornerShape(34.dp))
                    .background(palette.sheetSurface)
                    .border(1.dp, palette.sheetBorder, RoundedCornerShape(34.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { /* consume taps inside sheet */ })
                    }
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp)
                    .testTag("tax_country_sheet")
            ) {
                // Grab handle (.grab)
                Box(
                    modifier = Modifier
                        .padding(bottom = 14.dp)
                        .size(width = 40.dp, height = 5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.s3)
                        .align(Alignment.CenterHorizontally)
                )

                // Title + Close button (.sh)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tax regime country",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.38).sp,
                            color = palette.tx
                        )
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.s2)
                            .clickable(onClick = onDismiss)
                            .testTag("tax_country_sheet_close"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.mu
                            )
                        )
                    }
                }

                // Search bar (.ssearch)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.s2)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HtmlIcon(
                        name = HtmlIconName.SEARCH,
                        tint = palette.mu,
                        size = 18.dp
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search country or currency",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = if (palette.isDark) Color(0xFF55555A) else palette.inputPlaceholder
                                )
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.tx
                            ),
                            cursorBrush = SolidColor(palette.green),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tax_country_search")
                        )
                    }
                }

                // Country list (.slist + .opt)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(filteredProfiles, key = { it.countryCode }) { profile ->
                        val isSelected = profile.countryCode.equals(selectedCountryCode, ignoreCase = true)
                        val flag = countryCodeToFlag(profile.countryCode)
                        val subtitle = when {
                            profile.isGeneric -> "${profile.currency} · Custom rate"
                            profile.isSupported -> "${profile.currency} · Verified rules"
                            else -> "${profile.currency} · Planned"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isSelected) palette.s2 else Color.Transparent)
                                .clickable { onSelectProfile(profile) }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("tax_country_option_${profile.countryCode}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(palette.s3),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = flag, fontSize = 19.sp)
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.country,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.tx
                                    )
                                )
                                Text(
                                    text = subtitle,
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
    }
}

internal fun countryCodeToFlag(code: String): String {
    if (code.equals("GEN", ignoreCase = true) || code.length != 2) return "🌐"
    val upper = code.uppercase(Locale.US)
    val first = Character.codePointAt(upper, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(upper, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}
