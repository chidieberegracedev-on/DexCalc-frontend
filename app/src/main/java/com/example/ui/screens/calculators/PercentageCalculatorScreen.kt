package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.PercentageComputationDetails
import com.example.engine.PercentageEngine
import com.example.engine.PercentageMode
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
import kotlin.math.abs
import kotlin.math.max

private enum class PercentageFieldKey {
    X,
    Y
}

private data class PercentageSnapshot(
    val mode: PercentageMode,
    val xRaw: String,
    val yRaw: String
)

private data class PercentageModeMeta(
    val mode: PercentageMode,
    val title: String,
    val description: String,
    val xLabel: String,
    val xSuffix: String?,
    val yLabel: String
)

private val PERCENTAGE_MODES = listOf(
    PercentageModeMeta(
        mode = PercentageMode.PERCENT_OF_Y,
        title = "What is X% of Y?",
        description = "Find a portion, such as 15% of 250",
        xLabel = "Percentage (X)",
        xSuffix = "%",
        yLabel = "Base amount (Y)"
    ),
    PercentageModeMeta(
        mode = PercentageMode.X_IS_WHAT_PERCENT,
        title = "X is what % of Y?",
        description = "Find a share, such as 35 out of 140",
        xLabel = "Part (X)",
        xSuffix = null,
        yLabel = "Whole (Y)"
    ),
    PercentageModeMeta(
        mode = PercentageMode.PERCENT_CHANGE,
        title = "% increase or decrease",
        description = "Find the change from X to Y, such as 200 to 280",
        xLabel = "Starting value (X)",
        xSuffix = null,
        yLabel = "Ending value (Y)"
    )
)

@Composable
fun PercentageCalculatorScreen(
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

    val xFocusRequester = remember { FocusRequester() }
    val yFocusRequester = remember { FocusRequester() }

    var selectedMode by remember { mutableStateOf(PercentageMode.PERCENT_OF_Y) }
    val modeInputs = remember {
        mutableStateMapOf(
            PercentageMode.PERCENT_OF_Y to ("15" to "250"),
            PercentageMode.X_IS_WHAT_PERCENT to ("35" to "140"),
            PercentageMode.PERCENT_CHANGE to ("200" to "280")
        )
    }

    val currentPair = modeInputs[selectedMode] ?: ("15" to "250")
    val valXInput = currentPair.first
    val valYInput = currentPair.second

    var committedSnapshot by remember {
        mutableStateOf(
            PercentageSnapshot(
                mode = PercentageMode.PERCENT_OF_Y,
                xRaw = "15",
                yRaw = "250"
            )
        )
    }

    var activePadField by remember { mutableStateOf<PercentageFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<PercentageFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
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

    fun buildSignature(snap: PercentageSnapshot): String {
        val x = snap.xRaw.parseNumericDouble()
        val y = snap.yRaw.parseNumericDouble()
        return "PERCENTAGE|mode=${snap.mode.name}|x=$x|y=$y"
    }

    val currentLiveSnapshot = PercentageSnapshot(
        mode = selectedMode,
        xRaw = valXInput,
        yRaw = valYInput
    )
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        PercentageEngine.computePercentageDetailed(
            mode = displayedSnapshot.mode,
            valX = displayedSnapshot.xRaw.parseNumericDouble(),
            valY = displayedSnapshot.yRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun fmtN2(value: Double): String {
        val sign = if (value < -1e-9) "−" else ""
        return "$sign${CurrencyFormatUtils.formatAmount(abs(value), 2, numberFormat)}"
    }

    fun fmtSignedPct(value: Double, decimals: Int = 1): String {
        val sign = when {
            value > 1e-9 -> "+"
            value < -1e-9 -> "−"
            else -> ""
        }
        return "$sign${CurrencyFormatUtils.formatAmount(abs(value), decimals, numberFormat)}%"
    }

    fun fmtSignedN2(value: Double): String {
        val sign = if (value > 1e-9) "+" else if (value < -1e-9) "−" else ""
        return "$sign${CurrencyFormatUtils.formatAmount(abs(value), 2, numberFormat)}"
    }

    fun switchMode(newMode: PercentageMode) {
        if (newMode == selectedMode) return
        activePadField = null
        activeNativeField = null
        focusManager.clearFocus()
        keyboardController?.hide()
        selectedMode = newMode
        val pair = modeInputs[newMode] ?: ("0" to "0")
        committedSnapshot = PercentageSnapshot(
            mode = newMode,
            xRaw = pair.first,
            yRaw = pair.second
        )
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val pair = modeInputs[selectedMode] ?: ("0" to "0")
        val targetSnap = PercentageSnapshot(
            mode = selectedMode,
            xRaw = pair.first,
            yRaw = pair.second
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

        val comp = PercentageEngine.computePercentageDetailed(
            mode = selectedMode,
            valX = pair.first.parseNumericDouble(),
            valY = pair.second.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        isCalculating = false

        val inputsSummary = "X: ${pair.first} | Y: ${pair.second} (${selectedMode.name})"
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
        if (restoredState != null && restoredState.calculatorId == "PERCENTAGE") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            val targetMode = params["mode"]?.let { m ->
                PercentageMode.entries.find { it.name == m }
            } ?: selectedMode
            val existing = modeInputs[targetMode] ?: ("0" to "0")
            val rx = params["x"]?.removeSuffix(".0")?.ifBlank { existing.first } ?: existing.first
            val ry = params["y"]?.removeSuffix(".0")?.ifBlank { existing.second } ?: existing.second

            modeInputs[targetMode] = rx to ry
            selectedMode = targetMode
            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: PercentageFieldKey): String = when (field) {
        PercentageFieldKey.X -> valXInput
        PercentageFieldKey.Y -> valYInput
    }

    fun setFieldValue(field: PercentageFieldKey, value: String) {
        val current = modeInputs[selectedMode] ?: ("0" to "0")
        modeInputs[selectedMode] = when (field) {
            PercentageFieldKey.X -> value to current.second
            PercentageFieldKey.Y -> current.first to value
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
        label = "percentagePadSpace"
    )

    val activeModeMeta = PERCENTAGE_MODES.first { it.mode == selectedMode }
    val uiCopy = remember(computation, numberFormat) {
        buildPercentageUiCopy(
            comp = computation,
            fmtN2 = ::fmtN2,
            fmtSignedPct = ::fmtSignedPct,
            fmtSignedN2 = ::fmtSignedN2
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("percentage_calculator_screen")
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
                // Header + Mode Selector Card (.blk)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Percentage",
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
                            text = "Portions, shares and percentage change.",
                            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )

                        PercentageModeSelectorCard(
                            selectedMode = selectedMode,
                            onSelectMode = { switchMode(it) },
                            palette = palette
                        )
                    }
                }

                // Input Card (margin-top: 12.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(palette.s1)
                        .padding(18.dp)
                        .testTag("percentage_form_card")
                ) {
                    HtmlPillInputField(
                        label = activeModeMeta.xLabel,
                        rawValue = valXInput,
                        numberFormat = numberFormat,
                        isActive = activePadField == PercentageFieldKey.X || activeNativeField == PercentageFieldKey.X,
                        useNativeKeyboard = localUseNativeKeyboard,
                        palette = palette,
                        testTag = "percentage_x_field",
                        suffix = activeModeMeta.xSuffix,
                        focusRequester = xFocusRequester,
                        onActivateDexPad = { activePadField = PercentageFieldKey.X },
                        onNativeValueChange = { setFieldValue(PercentageFieldKey.X, it) },
                        onNativeFocusChange = { focused ->
                            if (focused) activeNativeField = PercentageFieldKey.X
                            else if (activeNativeField == PercentageFieldKey.X) activeNativeField = null
                        },
                        onNativeDone = { commitCalculation() },
                        modifier = Modifier.padding(bottom = 14.dp)
                    )

                    HtmlPillInputField(
                        label = activeModeMeta.yLabel,
                        rawValue = valYInput,
                        numberFormat = numberFormat,
                        isActive = activePadField == PercentageFieldKey.Y || activeNativeField == PercentageFieldKey.Y,
                        useNativeKeyboard = localUseNativeKeyboard,
                        palette = palette,
                        testTag = "percentage_y_field",
                        focusRequester = yFocusRequester,
                        onActivateDexPad = { activePadField = PercentageFieldKey.Y },
                        onNativeValueChange = { setFieldValue(PercentageFieldKey.Y, it) },
                        onNativeFocusChange = { focused ->
                            if (focused) activeNativeField = PercentageFieldKey.Y
                            else if (activeNativeField == PercentageFieldKey.Y) activeNativeField = null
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
                                        activePadField = PercentageFieldKey.X
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("percentage_switch_to_dex_pad"),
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
                        testTag = "percentage_dirty_hint"
                    )

                    HtmlPrimaryCalculateButton(
                        text = "Calculate",
                        isLoading = isCalculating,
                        palette = palette,
                        testTag = "percentage_calculate_button",
                        onClick = { commitCalculation() }
                    )
                }

                // Result Sections (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = uiCopy.resultLabel,
                            primaryValue = uiCopy.bigValue,
                            secondaryMeta = uiCopy.resultSubtitle,
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "percentage",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Percentage", uiCopy.bigValue))
                                showToast("Copied ${uiCopy.bigValue}")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("${uiCopy.resultLabel}: ${uiCopy.bigValue}\n")
                                    append("${uiCopy.resultSubtitle}\n")
                                    uiCopy.breakdownRows.forEach { (k, v) ->
                                        append("$k: $v\n")
                                    }
                                }.trim()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Percentage Calculation")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share percentage calculation").apply {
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

                        // Visual comparison card (omitted in Mode 2 when Y == 0)
                        if (uiCopy.visualSpec != null) {
                            HtmlSectionLabel(text = uiCopy.visualSpec.sectionTitle, palette = palette)
                            PercentageVisualCard(
                                spec = uiCopy.visualSpec,
                                palette = palette
                            )
                        }

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = uiCopy.breakdownRows,
                            palette = palette,
                            testTag = "percentage_breakdown_card"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        HtmlInterpretationCard(
                            text = uiCopy.interpretation,
                            palette = palette,
                            testTag = "percentage_interpretation_card"
                        )

                        // Informational note
                        HtmlInfoNoteRow(
                            text = uiCopy.noteText,
                            palette = palette,
                            testTag = "percentage_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = uiCopy.formulaHeadline,
                            explanationBody = uiCopy.formulaBody,
                            palette = palette,
                            toggleTestTag = "percentage_how_calculated_toggle",
                            bodyTestTag = "percentage_how_calculated_body",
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
                    testTag = "percentage_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            PercentageFieldKey.X -> activeModeMeta.xLabel
            PercentageFieldKey.Y -> activeModeMeta.yLabel
            null -> ""
        }
        val isLastField = activePadField == PercentageFieldKey.Y
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "percentage",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    PercentageFieldKey.X -> activePadField = PercentageFieldKey.Y
                    PercentageFieldKey.Y, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: PercentageFieldKey.X
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        PercentageFieldKey.X -> xFocusRequester
                        PercentageFieldKey.Y -> yFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Save Calculation Sheet
        val defaultSaveTitle = "${uiCopy.resultLabel}: ${uiCopy.bigValue}"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = uiCopy.resultSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "X: ${displayedSnapshot.xRaw} | Y: ${displayedSnapshot.yRaw} (${displayedSnapshot.mode.name})"
                val resultSummary = "${uiCopy.resultLabel}: ${uiCopy.bigValue}"
                onSaveCalculation?.invoke(customTitle, sig, inputsSummary, uiCopy.bigValue, resultSummary)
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
private fun PercentageModeSelectorCard(
    selectedMode: PercentageMode,
    onSelectMode: (PercentageMode) -> Unit,
    palette: MoreSettingsPalette
) {
    val unselectedRing = if (palette.isDark) Color(0xFF4A4A4F) else palette.mu.copy(alpha = 0.45f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("percentage_mode_selector_card")
    ) {
        PERCENTAGE_MODES.forEachIndexed { index, meta ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.s2)
                )
            }

            val isSelected = meta.mode == selectedMode
            val ringBg by animateColorAsState(
                targetValue = if (isSelected) palette.tx else Color.Transparent,
                animationSpec = tween(180),
                label = "pctModeRingBg"
            )
            val ringBorder by animateColorAsState(
                targetValue = if (isSelected) palette.tx else unselectedRing,
                animationSpec = tween(180),
                label = "pctModeRingBorder"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(if (index == 0) RoundedCornerShape(22.dp) else RoundedCornerShape(0.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectMode(meta.mode) }
                    .padding(horizontal = 12.dp, vertical = 14.dp)
                    .testTag("percentage_mode_${meta.mode.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta.title,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.16).sp,
                            color = palette.tx
                        )
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = meta.description,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            color = palette.mu
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(ringBg)
                        .border(2.dp, ringBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(palette.bg)
                        )
                    }
                }
            }
        }
    }
}

private data class PercentageBarRow(
    val leftLabel: String,
    val rightValue: String,
    val widthFraction: Float,
    val barColor: Color?
)

private data class PercentageVisualSpec(
    val sectionTitle: String,
    val rows: List<PercentageBarRow>,
    val caption: String? = null
)

private data class PercentageUiCopy(
    val resultLabel: String,
    val bigValue: String,
    val resultSubtitle: String,
    val visualSpec: PercentageVisualSpec?,
    val breakdownRows: List<Pair<String, String>>,
    val interpretation: String,
    val noteText: String,
    val formulaHeadline: String,
    val formulaBody: String
)

private fun buildPercentageUiCopy(
    comp: PercentageComputationDetails,
    fmtN2: (Double) -> String,
    fmtSignedPct: (Double, Int) -> String,
    fmtSignedN2: (Double) -> String
): PercentageUiCopy {
    val x = comp.valX
    val y = comp.valY
    return when (comp.mode) {
        PercentageMode.PERCENT_OF_Y -> {
            val res = comp.resultValue ?: 0.0
            PercentageUiCopy(
                resultLabel = "${fmtN2(x)}% of ${fmtN2(y)}",
                bigValue = fmtN2(res),
                resultSubtitle = "${fmtN2(y)} plus ${fmtN2(x)}% is ${fmtN2(comp.basePlusPortion)}",
                visualSpec = PercentageVisualSpec(
                    sectionTitle = "Portion of the base",
                    rows = listOf(
                        PercentageBarRow(
                            leftLabel = "${fmtN2(res)} of ${fmtN2(y)}",
                            rightValue = "${fmtN2(x)}%",
                            widthFraction = (x / 100.0).toFloat().coerceIn(0f, 1f),
                            barColor = null // green
                        )
                    ),
                    caption = if (x > 100.0) {
                        "The percentage is above 100%, so the portion is larger than the base."
                    } else null
                ),
                breakdownRows = listOf(
                    "Percentage (X)" to "${fmtN2(x)}%",
                    "Base value (Y)" to fmtN2(y),
                    "Calculated portion" to fmtN2(res),
                    "Base plus ${fmtN2(x)}%" to fmtN2(comp.basePlusPortion),
                    "Base minus ${fmtN2(x)}%" to fmtN2(comp.baseMinusPortion)
                ),
                interpretation = "${fmtN2(x)}% of ${fmtN2(y)} equals ${fmtN2(res)}. Adding it to the base gives ${fmtN2(comp.basePlusPortion)}, and taking it off gives ${fmtN2(comp.baseMinusPortion)}.",
                noteText = "Useful for tax, tips, discounts, commissions and equity splits.",
                formulaHeadline = "Portion = (X ÷ 100) × Y",
                formulaBody = "(${fmtN2(x)} ÷ 100) × ${fmtN2(y)} = ${fmtN2(res)}."
            )
        }

        PercentageMode.X_IS_WHAT_PERCENT -> {
            val r = comp.resultValue
            val remPct = comp.remainderPercent
            PercentageUiCopy(
                resultLabel = "${fmtN2(x)} out of ${fmtN2(y)}",
                bigValue = if (r == null) "Not defined" else "${fmtN2(r)}%",
                resultSubtitle = if (r == null) {
                    "The whole (Y) cannot be zero."
                } else {
                    "${fmtN2(comp.remainder)} remains, which is ${fmtN2(remPct ?: 0.0)}% of the whole"
                },
                visualSpec = if (r == null) null else PercentageVisualSpec(
                    sectionTitle = "Share of the whole",
                    rows = listOf(
                        PercentageBarRow(
                            leftLabel = "${fmtN2(x)} of ${fmtN2(y)}",
                            rightValue = "${fmtN2(r)}%",
                            widthFraction = (r / 100.0).toFloat().coerceIn(0f, 1f),
                            barColor = null // green
                        )
                    )
                ),
                breakdownRows = listOf(
                    "Part (X)" to fmtN2(x),
                    "Whole (Y)" to fmtN2(y),
                    "Share of whole" to (if (r == null) "Not defined" else "${fmtN2(r)}%"),
                    "Remainder" to fmtN2(comp.remainder),
                    "Remainder share" to (if (remPct == null) "Not defined" else "${fmtN2(remPct)}%")
                ),
                interpretation = if (r == null) {
                    "Enter a whole amount above zero to find the share."
                } else {
                    "${fmtN2(x)} is ${fmtN2(r)}% of ${fmtN2(y)}. The remaining ${fmtN2(comp.remainder)} makes up the other ${fmtN2(remPct ?: 0.0)}%."
                },
                noteText = "Useful for budget shares, completion rates and market share.",
                formulaHeadline = "Share = (X ÷ Y) × 100",
                formulaBody = "(${fmtN2(x)} ÷ ${fmtN2(y)}) × 100 " +
                    if (r == null) "is undefined when Y is zero." else "= ${fmtN2(r)}%."
            )
        }

        PercentageMode.PERCENT_CHANGE -> {
            val r = comp.resultValue
            val up = comp.absChange >= 0.0
            val mx = max(max(x, y), 1.0)
            val back = comp.returnChangePercent
            PercentageUiCopy(
                resultLabel = "${if (up) "Increase" else "Decrease"} from ${fmtN2(x)} to ${fmtN2(y)}",
                bigValue = if (r == null) "Not defined" else fmtSignedPct(r, 1),
                resultSubtitle = if (r == null) {
                    "The starting value (X) cannot be zero."
                } else {
                    "${fmtN2(abs(comp.absChange))} ${if (up) "higher" else "lower"} than where you started"
                },
                visualSpec = PercentageVisualSpec(
                    sectionTitle = "Start vs end",
                    rows = listOf(
                        PercentageBarRow(
                            leftLabel = "Start",
                            rightValue = fmtN2(x),
                            widthFraction = (x / mx).toFloat().coerceIn(0f, 1f),
                            barColor = Color(0xFF8E8E93)
                        ),
                        PercentageBarRow(
                            leftLabel = "End",
                            rightValue = fmtN2(y),
                            widthFraction = (y / mx).toFloat().coerceIn(0f, 1f),
                            barColor = if (up) null else Color(0xFFFF6B6B)
                        )
                    )
                ),
                breakdownRows = listOf(
                    "Starting value (X)" to fmtN2(x),
                    "Ending value (Y)" to fmtN2(y),
                    "Absolute change" to fmtSignedN2(comp.absChange),
                    "Percentage change" to (if (r == null) "Not defined" else fmtSignedPct(r, 2)),
                    "Change needed to return" to (if (back == null) "Not defined" else fmtSignedPct(back, 2))
                ),
                interpretation = if (r == null) {
                    "Enter a starting value above zero to find the change."
                } else {
                    "The value ${if (up) "rose" else "fell"} from ${fmtN2(x)} to ${fmtN2(y)}, a change of ${fmtSignedPct(r, 1)}. To get back to ${fmtN2(x)}, it would need to move ${back?.let { fmtSignedPct(it, 1) } ?: "—"}."
                },
                noteText = "A fall needs a larger rise to recover. A 50% drop needs a 100% rise to get back.",
                formulaHeadline = "Change = ((Y − X) ÷ X) × 100",
                formulaBody = "((${fmtN2(y)} − ${fmtN2(x)}) ÷ ${fmtN2(x)}) × 100 " +
                    if (r == null) "is undefined when X is zero." else "= ${fmtSignedPct(r, 2)}."
            )
        }
    }
}

@Composable
private fun PercentageVisualCard(
    spec: PercentageVisualSpec,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("percentage_visual_card")
    ) {
        spec.rows.forEachIndexed { idx, row ->
            if (idx > 0) Spacer(modifier = Modifier.height(16.dp))
            val animatedWidth by animateFloatAsState(
                targetValue = row.widthFraction.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 550, easing = HtmlSpringEasing),
                label = "pctVisualFill$idx"
            )
            val fillColor = row.barColor ?: palette.green

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.leftLabel,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.mu
                    )
                )
                Text(
                    text = row.rightValue,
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
                if (animatedWidth > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(fillColor)
                    )
                }
            }
        }

        if (!spec.caption.isNullOrBlank()) {
            Text(
                text = spec.caption,
                modifier = Modifier.padding(top = 14.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    lineHeight = 19.5.sp,
                    color = palette.mu
                )
            )
        }
    }
}
