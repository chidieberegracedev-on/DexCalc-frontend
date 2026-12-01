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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.SalaryEngine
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

private enum class SalaryFieldKey {
    GROSS,
    TAX,
    PENSION,
    BONUS
}

private data class SalarySnapshot(
    val isMonthly: Boolean,
    val grossRaw: String,
    val taxRaw: String,
    val pensionRaw: String,
    val bonusRaw: String
)

@Composable
fun SalaryCalculatorScreen(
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

    val grossFocusRequester = remember { FocusRequester() }
    val taxFocusRequester = remember { FocusRequester() }
    val pensionFocusRequester = remember { FocusRequester() }
    val bonusFocusRequester = remember { FocusRequester() }

    var isMonthlyInput by remember { mutableStateOf(true) }
    var grossInput by remember { mutableStateOf("6000") }
    var taxPercentInput by remember { mutableStateOf("15") }
    var pensionPercentInput by remember { mutableStateOf("8") }
    var bonusInput by remember { mutableStateOf("2500") }

    var committedSnapshot by remember {
        mutableStateOf(
            SalarySnapshot(
                isMonthly = true,
                grossRaw = "6000",
                taxRaw = "15",
                pensionRaw = "8",
                bonusRaw = "2500"
            )
        )
    }

    var activePadField by remember { mutableStateOf<SalaryFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<SalaryFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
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

    fun buildSignature(snap: SalarySnapshot): String {
        val gross = snap.grossRaw.parseNumericDouble()
        val tax = snap.taxRaw.parseNumericDouble()
        val pension = snap.pensionRaw.parseNumericDouble()
        val bonus = snap.bonusRaw.parseNumericDouble()
        return "SALARY|gross=$gross|isMonthly=${snap.isMonthly}|tax=$tax|pension=$pension|bonus=$bonus"
    }

    val currentLiveSnapshot = SalarySnapshot(
        isMonthly = isMonthlyInput,
        grossRaw = grossInput,
        taxRaw = taxPercentInput,
        pensionRaw = pensionPercentInput,
        bonusRaw = bonusInput
    )

    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        SalaryEngine.computeSalary(
            grossAmount = displayedSnapshot.grossRaw.parseNumericDouble(),
            isAnnualInput = !displayedSnapshot.isMonthly,
            taxPercentage = displayedSnapshot.taxRaw.parseNumericDouble(),
            pensionPercentage = displayedSnapshot.pensionRaw.parseNumericDouble(),
            bonusAmount = displayedSnapshot.bonusRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun formatMoney(amount: Double): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount, 2, numberFormat)}"
    }

    fun formatPercentValue(pct: Double): String {
        return if (pct % 1.0 == 0.0) pct.toInt().toString() else CurrencyFormatUtils.formatNumber(pct, 0, 2, numberFormat)
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val grossVal = grossInput.parseNumericDouble()
        val taxVal = taxPercentInput.parseNumericDouble()
        val penVal = pensionPercentInput.parseNumericDouble()

        if (grossInput.isBlank() || grossVal <= 0.0) {
            showToast("Enter your gross salary")
            return
        }
        if ((taxVal + penVal) > 100.0) {
            showToast("Tax and pension cannot exceed 100%")
            return
        }

        val targetSnap = SalarySnapshot(
            isMonthly = isMonthlyInput,
            grossRaw = grossInput,
            taxRaw = taxPercentInput,
            pensionRaw = pensionPercentInput,
            bonusRaw = bonusInput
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

        val comp = SalaryEngine.computeSalary(
            grossAmount = grossVal,
            isAnnualInput = !isMonthlyInput,
            taxPercentage = taxVal,
            pensionPercentage = penVal,
            bonusAmount = bonusInput.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        isCalculating = false

        val inputsSummary = "Gross: $currencySymbol$grossInput ${if (isMonthlyInput) "/mo" else "/yr"}"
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
        if (restoredState != null && restoredState.calculatorId == "SALARY") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["gross"]?.let { grossInput = it.removeSuffix(".0").ifBlank { grossInput } }
            params["isMonthly"]?.let { isMonthlyInput = it.toBooleanStrictOrNull() ?: true }
            params["tax"]?.let { taxPercentInput = it.removeSuffix(".0").ifBlank { taxPercentInput } }
            params["pension"]?.let { pensionPercentInput = it.removeSuffix(".0").ifBlank { pensionPercentInput } }
            params["bonus"]?.let { bonusInput = it.removeSuffix(".0").ifBlank { bonusInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: SalaryFieldKey): String = when (field) {
        SalaryFieldKey.GROSS -> grossInput
        SalaryFieldKey.TAX -> taxPercentInput
        SalaryFieldKey.PENSION -> pensionPercentInput
        SalaryFieldKey.BONUS -> bonusInput
    }

    fun setFieldValue(field: SalaryFieldKey, value: String) {
        when (field) {
            SalaryFieldKey.GROSS -> grossInput = value
            SalaryFieldKey.TAX -> taxPercentInput = value
            SalaryFieldKey.PENSION -> pensionPercentInput = value
            SalaryFieldKey.BONUS -> bonusInput = value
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
        label = "salaryPadSpace"
    )

    val netMonthlyFormatted = formatMoney(computation.monthlyNetPay)
    val netAnnualFormatted = formatMoney(computation.annualNetPay)
    val monthlyGrossFormatted = formatMoney(computation.monthlyGross)
    val monthlyTaxFormatted = formatMoney(computation.monthlyTax)
    val monthlyPensionFormatted = formatMoney(computation.monthlyPension)
    val annualBonusFormatted = formatMoney(computation.annualBonus)
    val taxPctFormatted = formatPercentValue(computation.taxPercentage)
    val penPctFormatted = formatPercentValue(computation.pensionPercentage)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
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
                            text = "Salary calculator",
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
                            text = "Your take-home pay after tax, pension and bonus.",
                            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )

                        // Form card (.card)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                                .testTag("salary_form_card")
                        ) {
                            // Monthly gross / Annual gross segmented selector (.seg)
                            HtmlSegmentedSelector(
                                options = listOf(
                                    "m" to "Monthly gross",
                                    "a" to "Annual gross"
                                ),
                                selectedKey = if (isMonthlyInput) "m" else "a",
                                palette = palette,
                                testTagPrefix = "salary_mode",
                                onSelect = { key ->
                                    isMonthlyInput = key == "m"
                                    activePadField = null
                                },
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            // Gross salary input
                            HtmlPillInputField(
                                label = if (isMonthlyInput) "Monthly gross salary" else "Annual gross salary",
                                rawValue = grossInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == SalaryFieldKey.GROSS || activeNativeField == SalaryFieldKey.GROSS,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "salary_gross_field",
                                prefix = currencySymbol,
                                focusRequester = grossFocusRequester,
                                onActivateDexPad = { activePadField = SalaryFieldKey.GROSS },
                                onNativeValueChange = { grossInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = SalaryFieldKey.GROSS
                                    else if (activeNativeField == SalaryFieldKey.GROSS) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // 2-column grid for Tax rate and Pension (.g2)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HtmlPillInputField(
                                    label = "Tax rate",
                                    rawValue = taxPercentInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == SalaryFieldKey.TAX || activeNativeField == SalaryFieldKey.TAX,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "salary_tax_field",
                                    suffix = "%",
                                    focusRequester = taxFocusRequester,
                                    onActivateDexPad = { activePadField = SalaryFieldKey.TAX },
                                    onNativeValueChange = { taxPercentInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = SalaryFieldKey.TAX
                                        else if (activeNativeField == SalaryFieldKey.TAX) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )

                                HtmlPillInputField(
                                    label = "Pension",
                                    rawValue = pensionPercentInput,
                                    numberFormat = numberFormat,
                                    isActive = activePadField == SalaryFieldKey.PENSION || activeNativeField == SalaryFieldKey.PENSION,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "salary_pension_field",
                                    suffix = "%",
                                    focusRequester = pensionFocusRequester,
                                    onActivateDexPad = { activePadField = SalaryFieldKey.PENSION },
                                    onNativeValueChange = { pensionPercentInput = it },
                                    onNativeFocusChange = { focused ->
                                        if (focused) activeNativeField = SalaryFieldKey.PENSION
                                        else if (activeNativeField == SalaryFieldKey.PENSION) activeNativeField = null
                                    },
                                    onNativeDone = { commitCalculation() },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Annual bonus or allowance input
                            HtmlPillInputField(
                                label = "Annual bonus or allowance",
                                rawValue = bonusInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == SalaryFieldKey.BONUS || activeNativeField == SalaryFieldKey.BONUS,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "salary_bonus_field",
                                prefix = currencySymbol,
                                focusRequester = bonusFocusRequester,
                                onActivateDexPad = { activePadField = SalaryFieldKey.BONUS },
                                onNativeValueChange = { bonusInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = SalaryFieldKey.BONUS
                                    else if (activeNativeField == SalaryFieldKey.BONUS) activeNativeField = null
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
                                                activePadField = SalaryFieldKey.GROSS
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("salary_switch_to_dex_pad"),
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
                                testTag = "salary_dirty_hint"
                            )

                            // Calculate button (.btn)
                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "salary_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Card + Where Your Pay Goes + Breakdown + What This Means + Note + How Calculated
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Net monthly take-home",
                            primaryValue = netMonthlyFormatted,
                            primarySuffix = " / mo",
                            secondaryMeta = "$netAnnualFormatted net a year",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "salary",
                            onCopyClick = {
                                val copyValue = "$netMonthlyFormatted / mo"
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Salary", copyValue))
                                showToast("Copied $copyValue")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Net monthly take-home: $netMonthlyFormatted / mo\n")
                                    append("Annual net pay: $netAnnualFormatted\n")
                                    append("Monthly gross: $monthlyGrossFormatted\n")
                                    append("Monthly tax ($taxPctFormatted%): $monthlyTaxFormatted\n")
                                    append("Monthly pension ($penPctFormatted%): $monthlyPensionFormatted\n")
                                    append("Annual bonus: $annualBonusFormatted")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Salary Breakdown")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share salary calculation").apply {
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

                        // Where your pay goes (.lbl + .card with .bar + .leg)
                        HtmlSectionLabel(text = "Where your pay goes", palette = palette)
                        SalaryPayDistributionCard(
                            takeHomeAmount = computation.annualNetPay,
                            taxAmount = computation.annualTax,
                            pensionAmount = computation.annualPension,
                            totalCompensation = computation.totalAnnualCompensation,
                            formatMoney = ::formatMoney,
                            palette = palette
                        )

                        // Breakdown (.lbl + .card.kvc)
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Monthly gross" to monthlyGrossFormatted,
                                "Monthly tax ($taxPctFormatted%)" to monthlyTaxFormatted,
                                "Monthly pension ($penPctFormatted%)" to monthlyPensionFormatted,
                                "Annual bonus" to annualBonusFormatted,
                                "Annual net pay" to netAnnualFormatted
                            ),
                            palette = palette,
                            testTag = "salary_breakdown_card"
                        )

                        // What this means (.lbl + .card.tx)
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpText = "Your gross salary of $monthlyGrossFormatted a month is subject to $monthlyTaxFormatted tax ($taxPctFormatted%) and $monthlyPensionFormatted pension ($penPctFormatted%). With your annual bonus, your take-home is about $netMonthlyFormatted a month."
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "salary_interpretation_card"
                        )

                        // Informational recommendation/tip (.note)
                        HtmlInfoNoteRow(
                            text = "Check whether pre-tax benefits, such as health savings or voluntary pension contributions, can lower your tax.",
                            palette = palette,
                            testTag = "salary_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "($monthlyGrossFormatted − $monthlyTaxFormatted − $monthlyPensionFormatted) × 12 + $annualBonusFormatted = $netAnnualFormatted",
                            explanationBody = "Tax and pension are taken from your monthly gross. Your bonus is added after deductions, then the annual total is divided by 12 for the monthly figure.",
                            palette = palette,
                            toggleTestTag = "salary_how_calculated_toggle",
                            bodyTestTag = "salary_how_calculated_body",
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
                    testTag = "salary_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Floating Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            SalaryFieldKey.GROSS -> if (isMonthlyInput) "Monthly gross salary" else "Annual gross salary"
            SalaryFieldKey.TAX -> "Tax rate"
            SalaryFieldKey.PENSION -> "Pension"
            SalaryFieldKey.BONUS -> "Annual bonus or allowance"
            null -> ""
        }
        val isLastSalaryField = activePadField == SalaryFieldKey.BONUS
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastSalaryField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "salary",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    SalaryFieldKey.GROSS -> activePadField = SalaryFieldKey.TAX
                    SalaryFieldKey.TAX -> activePadField = SalaryFieldKey.PENSION
                    SalaryFieldKey.PENSION -> activePadField = SalaryFieldKey.BONUS
                    SalaryFieldKey.BONUS, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: SalaryFieldKey.GROSS
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        SalaryFieldKey.GROSS -> grossFocusRequester
                        SalaryFieldKey.TAX -> taxFocusRequester
                        SalaryFieldKey.PENSION -> pensionFocusRequester
                        SalaryFieldKey.BONUS -> bonusFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Save Calculation Sheet (separate from Favorite)
        val defaultSaveTitle = "Salary: $netMonthlyFormatted / mo"
        val saveSubtitle = "Gross: $monthlyGrossFormatted / mo · Net: $netAnnualFormatted / yr"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "Gross: $currencySymbol${displayedSnapshot.grossRaw} ${if (displayedSnapshot.isMonthly) "/mo" else "/yr"} • Tax: ${displayedSnapshot.taxRaw}% • Pension: ${displayedSnapshot.pensionRaw}%"
                val resultState = "$netMonthlyFormatted / mo"
                val resultSummary = "Estimated Net Monthly Take-Home: $resultState"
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
 * "Where your pay goes" card matching `.bar` + `.leg` in `DexCalc · Salary and Tax.html`:
 * `.bar { display: flex; gap: 3px; height: 12px; margin: 2px 0 16px }`
 * `.bar div { border-radius: 6px; transition: flex .5s }`
 * `.leg { display: flex; align-items: center; gap: 10px; font-size: 14px; padding: 7px 0 }`
 * `.leg:before { width: 10px; height: 10px; border-radius: 5px; background: var(--c) }`
 */
@Composable
private fun SalaryPayDistributionCard(
    takeHomeAmount: Double,
    taxAmount: Double,
    pensionAmount: Double,
    totalCompensation: Double,
    formatMoney: (Double) -> String,
    palette: MoreSettingsPalette
) {
    val safeTakeHome = takeHomeAmount.coerceAtLeast(0.0)
    val safeTax = taxAmount.coerceAtLeast(0.0)
    val safePension = pensionAmount.coerceAtLeast(0.0)
    val denom = totalCompensation.takeIf { it > 0.0 } ?: (safeTakeHome + safeTax + safePension).takeIf { it > 0.0 } ?: 1.0

    val takeHomeWeight by animateFloatAsState(
        targetValue = (safeTakeHome / denom).toFloat().coerceAtLeast(0.02f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "barTakeHome"
    )
    val taxWeight by animateFloatAsState(
        targetValue = (safeTax / denom).toFloat().coerceAtLeast(if (safeTax > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "barTax"
    )
    val pensionWeight by animateFloatAsState(
        targetValue = (safePension / denom).toFloat().coerceAtLeast(if (safePension > 0) 0.02f else 0.001f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "barPension"
    )

    val pensionBarColor = if (palette.isDark) Color(0xFF5A5A5F) else Color(0xFF8E8E93)

    val items = listOf(
        Triple("Take-home", takeHomeAmount, palette.green),
        Triple("Tax", taxAmount, palette.tx),
        Triple("Pension", pensionAmount, pensionBarColor)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("salary_pay_distribution_card")
    ) {
        // Proportional horizontal bar (.bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp)
                .testTag("salary_pay_distribution_bar"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(takeHomeWeight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.green)
            )
            if (safeTax > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(taxWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.tx)
                )
            }
            if (safePension > 0.0) {
                Box(
                    modifier = Modifier
                        .weight(pensionWeight)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(pensionBarColor)
                )
            }
        }

        // Legend rows (.leg)
        items.forEach { (label, amount, color) ->
            val pct = if (totalCompensation > 0.0) ((amount / totalCompensation) * 100.0).roundToInt() else 0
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
                        .background(color)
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
