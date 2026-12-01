package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.RoiEngine
import com.example.engine.SmartResult
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.parseNumericDouble
import com.example.ui.components.parseNumericDoubleOrNull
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
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class RoiFieldKey {
    INITIAL,
    FINAL,
    YEARS
}

private data class RoiSnapshot(
    val initialRaw: String,
    val finalRaw: String,
    val yearsRaw: String
)

/**
 * ROI Calculator migrated strictly to `DexCalc · ROI.html`.
 */
@Composable
fun RoiCalculatorScreen(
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
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var initialInput by remember { mutableStateOf("10000") }
    var finalInput by remember { mutableStateOf("14500") }
    var yearsInput by remember { mutableStateOf("3") }

    var committedSnapshot by remember {
        mutableStateOf(RoiSnapshot(initialRaw = "10000", finalRaw = "14500", yearsRaw = "3"))
    }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }
    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }

    var activePadField by remember { mutableStateOf<RoiFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }

    var selectedChartIndex by remember { mutableIntStateOf(12) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val initialFocusRequester = remember { FocusRequester() }
    val finalFocusRequester = remember { FocusRequester() }
    val yearsFocusRequester = remember { FocusRequester() }

    fun showToast(msg: String) {
        scope.launch {
            toastMessage = msg
            delay(1900)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun buildSignature(snap: RoiSnapshot): String {
        val inv = snap.initialRaw.parseNumericDouble()
        val ret = snap.finalRaw.parseNumericDouble()
        val yrs = snap.yearsRaw.parseNumericDoubleOrNull() ?: 0.0
        return "ROI|inv=$inv|ret=$ret|yrs=$yrs"
    }

    val currentLiveSnapshot = RoiSnapshot(initialRaw = initialInput, finalRaw = finalInput, yearsRaw = yearsInput)
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        RoiEngine.computeRoiDetailed(
            initialInvestment = displayedSnapshot.initialRaw.parseNumericDouble(),
            finalReturn = displayedSnapshot.finalRaw.parseNumericDouble(),
            holdingPeriodYears = displayedSnapshot.yearsRaw.parseNumericDoubleOrNull(),
            currencySymbol = currencySymbol
        )
    }

    LaunchedEffect(computation.growthSeries.size) {
        if (computation.growthSeries.isNotEmpty()) {
            selectedChartIndex = computation.growthSeries.size - 1
        }
    }

    fun formatSignedMoney(amount: Double, decimals: Int = 2): String {
        val sign = if (amount < -1e-9) "−" else ""
        return "$sign$currencySymbol${CurrencyFormatUtils.formatAmount(abs(amount), decimals, numberFormat)}"
    }

    fun formatSignedPct(pct: Double, decimals: Int = 1): String {
        val sign = when {
            pct > 1e-9 -> "+"
            pct < -1e-9 -> "−"
            else -> ""
        }
        return "$sign${CurrencyFormatUtils.formatNumber(abs(pct), decimals, decimals, numberFormat)}%"
    }

    fun formatTrimDecimal(v: Double): String {
        return if (abs(v - v.toInt().toDouble()) < 1e-6) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
        }
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val initialVal = initialInput.parseNumericDouble()
        if (initialInput.isBlank() || initialVal <= 0.0) {
            showToast("Enter your initial investment")
            return
        }

        val targetSnap = RoiSnapshot(initialRaw = initialInput, finalRaw = finalInput, yearsRaw = yearsInput)
        val targetSig = buildSignature(targetSnap)
        val isDuplicateCommitted = !isRestored &&
            !isDirty &&
            lastSavedSignature != null &&
            lastSavedSignature == targetSig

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

        val comp = RoiEngine.computeRoiDetailed(
            initialInvestment = initialVal,
            finalReturn = finalInput.parseNumericDouble(),
            holdingPeriodYears = yearsInput.parseNumericDoubleOrNull(),
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        if (comp.growthSeries.isNotEmpty()) {
            selectedChartIndex = comp.growthSeries.size - 1
        }
        isCalculating = false

        val inputsSummary = "Inv: $currencySymbol$initialInput | Ret: $currencySymbol$finalInput"
        if (autoSaveCalculations) {
            onPerformCalculation(comp.smartResult, targetSig, inputsSummary) { id ->
                currentHistoryId = id
                isFavorite = false
            }
            lastSavedSignature = targetSig
            if (!isRestored) showToast("Saved to history")
        } else {
            currentHistoryId = null
            isFavorite = false
            lastSavedSignature = targetSig
            if (!isRestored) showToast("Calculated")
        }
    }

    LaunchedEffect(restoredState) {
        if (restoredState != null && restoredState.calculatorId == "ROI") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["inv"]?.let { initialInput = it.removeSuffix(".0").ifBlank { initialInput } }
            params["ret"]?.let { finalInput = it.removeSuffix(".0").ifBlank { finalInput } }
            params["yrs"]?.let { yearsInput = if (it != "0" && it != "0.0") it.removeSuffix(".0") else "" }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: RoiFieldKey): String = when (field) {
        RoiFieldKey.INITIAL -> initialInput
        RoiFieldKey.FINAL -> finalInput
        RoiFieldKey.YEARS -> yearsInput
    }

    fun setFieldValue(field: RoiFieldKey, value: String) {
        when (field) {
            RoiFieldKey.INITIAL -> initialInput = value
            RoiFieldKey.FINAL -> finalInput = value
            RoiFieldKey.YEARS -> yearsInput = value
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
    BackHandler(enabled = isPadVisible || showSaveSheet) {
        when {
            showSaveSheet -> showSaveSheet = false
            isPadVisible -> activePadField = null
        }
    }

    val topContentOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val scrollBottomPadding by animateDpAsState(
        targetValue = if (isPadVisible) 370.dp else 60.dp,
        animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing),
        label = "roiPadSpace"
    )

    val initialFormatted = formatSignedMoney(computation.initialInvestment)
    val finalFormatted = formatSignedMoney(computation.finalReturn)
    val gainFormatted = formatSignedMoney(computation.netGain)
    val roiFormatted = formatSignedPct(computation.roiPercent, 1)
    val cagrFormatted1 = computation.cagrPercent?.let { formatSignedPct(it, 1) }
    val cagrFormatted2 = computation.cagrPercent?.let { formatSignedPct(it, 2) }
    val multFormatted = "${CurrencyFormatUtils.formatNumber(computation.growthMultiple, 2, 2, numberFormat)}x"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("roi_calculator_screen")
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
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Return on investment",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 32.sp,
                                lineHeight = 35.2.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.96).sp,
                                color = palette.tx
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Total return and annualized growth on your capital.",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                color = palette.mu
                            )
                        )
                        Spacer(modifier = Modifier.height(20.dp))

                        // Form Card (.card)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                        ) {
                            HtmlPillInputField(
                                label = "Initial investment",
                                rawValue = initialInput,
                                prefix = currencySymbol,
                                suffix = null,
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == RoiFieldKey.INITIAL && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "roi_initial_field",
                                focusRequester = initialFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = RoiFieldKey.INITIAL
                                },
                                onNativeValueChange = { initialInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = RoiFieldKey.INITIAL },
                                onNativeDone = { focusManager.clearFocus() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            HtmlPillInputField(
                                label = "Final returned value",
                                rawValue = finalInput,
                                prefix = currencySymbol,
                                suffix = null,
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == RoiFieldKey.FINAL && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "roi_final_field",
                                focusRequester = finalFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = RoiFieldKey.FINAL
                                },
                                onNativeValueChange = { finalInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = RoiFieldKey.FINAL },
                                onNativeDone = { focusManager.clearFocus() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            HtmlPillInputField(
                                label = "Holding period (optional)",
                                rawValue = yearsInput,
                                prefix = null,
                                suffix = "years",
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == RoiFieldKey.YEARS && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "roi_years_field",
                                focusRequester = yearsFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = RoiFieldKey.YEARS
                                },
                                onNativeValueChange = { yearsInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = RoiFieldKey.YEARS },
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
                                                activePadField = RoiFieldKey.INITIAL
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("roi_switch_to_dex_pad"),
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
                                testTag = "roi_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "roi_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Results Block (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val isLoss = computation.netGain < 0.0
                        val metaCagrPart = if (cagrFormatted1 != null) " · $cagrFormatted1 a year" else ""
                        HtmlInvertedResultCard(
                            label = "Total return on investment",
                            statusChip = computation.statusLabel,
                            primaryValue = roiFormatted,
                            primarySuffix = null,
                            secondaryMeta = "$gainFormatted net ${if (isLoss) "loss" else "gain"}$metaCagrPart",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "roi",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc ROI", roiFormatted))
                                showToast("Copied $roiFormatted")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Total ROI: $roiFormatted (${computation.statusLabel})\n")
                                    append("Initial investment: $initialFormatted\n")
                                    append("Final value: $finalFormatted\n")
                                    append("Net ${if (isLoss) "loss" else "gain"}: $gainFormatted\n")
                                    if (cagrFormatted1 != null) append("Annualized return (CAGR): $cagrFormatted1 / yr\n")
                                    append("Growth multiple: $multFormatted")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Return on Investment Summary")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share ROI calculation").apply {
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

                        // Invested vs returned comparison bars
                        HtmlSectionLabel(text = "Invested vs returned", palette = palette)
                        RoiComparisonBarsCard(
                            invested = computation.initialInvestment,
                            returned = computation.finalReturn,
                            investedFormatted = initialFormatted,
                            returnedFormatted = finalFormatted,
                            palette = palette
                        )

                        // Conditional Growth path interactive chart
                        if (computation.showChart && computation.growthSeries.size >= 2) {
                            HtmlSectionLabel(text = "Growth path", palette = palette)
                            val maxIdx = computation.growthSeries.size - 1
                            val safeIdx = selectedChartIndex.coerceIn(0, maxIdx)
                            val selVal = computation.growthSeries[safeIdx]
                            val selYearFraction = (safeIdx.toDouble() / maxIdx.toDouble()) * computation.holdingPeriodYears
                            val selLabel = if (safeIdx == 0) "Start" else "Year ${formatTrimDecimal(selYearFraction)}"
                            val selChangePct = if (computation.initialInvestment > 0.0) {
                                (selVal / computation.initialInvestment - 1.0) * 100.0
                            } else 0.0
                            val selGain = selVal - computation.initialInvestment
                            val seriesColor = if (computation.finalReturn >= computation.initialInvestment) palette.green else palette.red

                            val chartMeta = buildAnnotatedString {
                                append("Change ")
                                withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                    append(formatSignedPct(selChangePct, 1))
                                }
                                append(" · Gain ")
                                withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                                    append(formatSignedMoney(selGain))
                                }
                            }

                            HtmlInteractiveSeriesChartCard(
                                selectedIndex = safeIdx,
                                onSelectIndex = { selectedChartIndex = it },
                                selectedPointLabel = selLabel,
                                selectedPointPrimaryValue = formatSignedMoney(selVal),
                                selectedPointMeta = chartMeta,
                                primarySeries = computation.growthSeries,
                                secondarySeries = emptyList(),
                                primaryColor = seriesColor,
                                secondaryColor = palette.mu,
                                fillTopAlpha = 0.25f,
                                minScaleValue = min(computation.initialInvestment, computation.finalReturn) * 0.9,
                                maxScaleValue = max(computation.initialInvestment, computation.finalReturn) * 1.04,
                                axisStartLabel = "Start",
                                axisMidLabel = "Year ${formatTrimDecimal(computation.holdingPeriodYears / 2.0)}",
                                axisEndLabel = "Year ${formatTrimDecimal(computation.holdingPeriodYears)}",
                                primaryLegendLabel = "",
                                secondaryLegendLabel = "",
                                animationKey = displayedSnapshot,
                                palette = palette,
                                testTagPrefix = "roi",
                                showLegend = false,
                                captionText = "Assumes steady growth each year"
                            )
                        }

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        val holdingStr = if (computation.holdingPeriodYears > 0.0) {
                            val trimmed = formatTrimDecimal(computation.holdingPeriodYears)
                            "$trimmed ${if (abs(computation.holdingPeriodYears - 1.0) < 1e-6) "year" else "years"}"
                        } else {
                            "Not set"
                        }
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                ("Net ${if (isLoss) "loss" else "gain"}") to gainFormatted,
                                "Initial investment" to initialFormatted,
                                "Final value" to finalFormatted,
                                "Total ROI" to roiFormatted,
                                "Annualized return (CAGR)" to (cagrFormatted1?.let { "$it / yr" } ?: "Add a holding period"),
                                "Holding period" to holdingStr,
                                "Growth multiple" to multFormatted
                            ),
                            palette = palette,
                            testTag = "roi_breakdown_card"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val absGainFormatted = formatSignedMoney(abs(computation.netGain))
                        val interpSuffix = if (cagrFormatted1 != null) {
                            val trimmedY = formatTrimDecimal(computation.holdingPeriodYears)
                            val unitY = if (abs(computation.holdingPeriodYears - 1.0) < 1e-6) "year" else "years"
                            " Over $trimmedY $unitY, that works out to $cagrFormatted1 a year, compounded."
                        } else {
                            " Add a holding period to see the annualized return."
                        }
                        val interpText = "Your investment ${if (isLoss) "lost" else "returned a net"} $absGainFormatted on $initialFormatted invested ($roiFormatted in total).$interpSuffix"
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "roi_interpretation_card"
                        )

                        // Informational note
                        HtmlInfoNoteRow(
                            text = "ROI does not account for risk, fees or taxes. Compare risk-adjusted performance against alternative investments before you decide.",
                            palette = palette,
                            testTag = "roi_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val cagrSentence = if (cagrFormatted2 != null) {
                            " The annualized figure is CAGR = (final ÷ initial)^(1 ÷ years) − 1, which is $cagrFormatted2 a year."
                        } else {
                            ""
                        }
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "ROI = (final − initial) ÷ initial",
                            explanationBody = "($finalFormatted − $initialFormatted) ÷ $initialFormatted = $roiFormatted.$cagrSentence",
                            palette = palette,
                            toggleTestTag = "roi_how_calculated_toggle",
                            bodyTestTag = "roi_how_calculated_body",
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
                    testTag = "roi_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            RoiFieldKey.INITIAL -> "Initial investment"
            RoiFieldKey.FINAL -> "Final returned value"
            RoiFieldKey.YEARS -> "Holding period (optional)"
            null -> ""
        }
        val isLastField = activePadField == RoiFieldKey.YEARS

        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "roi",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    RoiFieldKey.INITIAL -> activePadField = RoiFieldKey.FINAL
                    RoiFieldKey.FINAL -> activePadField = RoiFieldKey.YEARS
                    RoiFieldKey.YEARS -> commitCalculation()
                    null -> Unit
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val target = activePadField
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                scope.launch {
                    delay(80)
                    when (target) {
                        RoiFieldKey.INITIAL -> initialFocusRequester.requestFocus()
                        RoiFieldKey.FINAL -> finalFocusRequester.requestFocus()
                        RoiFieldKey.YEARS -> yearsFocusRequester.requestFocus()
                        null -> Unit
                    }
                    keyboardController?.show()
                }
            }
        )

        val saveInputsSummary = "Inv: $currencySymbol${displayedSnapshot.initialRaw} • Ret: $currencySymbol${displayedSnapshot.finalRaw}" +
            if (displayedSnapshot.yearsRaw.isNotBlank()) " • ${displayedSnapshot.yearsRaw} yrs" else ""
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = "ROI: $roiFormatted ($gainFormatted)",
            resultSummary = "$roiFormatted • $saveInputsSummary",
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val resultSummary = "Total Return on Investment: $roiFormatted"
                onSaveCalculation?.invoke(customTitle, sig, saveInputsSummary, roiFormatted, resultSummary)
                showSaveSheet = false
                showToast("Saved to My Calculations")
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
private fun RoiComparisonBarsCard(
    invested: Double,
    returned: Double,
    investedFormatted: String,
    returnedFormatted: String,
    palette: MoreSettingsPalette
) {
    val maxVal = max(max(invested, max(0.0, returned)), 1.0)
    val investedTarget = (invested / maxVal).toFloat().coerceIn(0f, 1f)
    val returnedTarget = (max(0.0, returned) / maxVal).toFloat().coerceIn(0f, 1f)

    val investedFrac by animateFloatAsState(
        targetValue = investedTarget,
        animationSpec = tween(durationMillis = 600, easing = HtmlSpringEasing),
        label = "roiInvFrac"
    )
    val returnedFrac by animateFloatAsState(
        targetValue = returnedTarget,
        animationSpec = tween(durationMillis = 600, easing = HtmlSpringEasing),
        label = "roiRetFrac"
    )
    val returnedColor = if (returned >= invested) palette.green else palette.red

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("roi_comparison_card")
    ) {
        // Invested
        RoiComparisonTrackRow(
            label = "Invested",
            valueFormatted = investedFormatted,
            fillFraction = investedFrac,
            fillColor = palette.mu,
            palette = palette
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Returned
        RoiComparisonTrackRow(
            label = "Returned",
            valueFormatted = returnedFormatted,
            fillFraction = returnedFrac,
            fillColor = returnedColor,
            palette = palette
        )
    }
}

@Composable
private fun RoiComparisonTrackRow(
    label: String,
    valueFormatted: String,
    fillFraction: Float,
    fillColor: Color,
    palette: MoreSettingsPalette
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    color = palette.mu
                )
            )
            Text(
                text = valueFormatted,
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
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.s2)
        ) {
            if (fillFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(fillColor)
                )
            }
        }
    }
}
