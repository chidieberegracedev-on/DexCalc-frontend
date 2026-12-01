package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.BreakEvenEngine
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
import kotlin.math.roundToLong

private enum class BreakEvenFieldKey {
    FIXED,
    VAR,
    PRICE
}

private data class BreakEvenSnapshot(
    val fixedRaw: String,
    val varRaw: String,
    val priceRaw: String
)

/**
 * Break-even Calculator migrated strictly to `DexCalc · Break-even.html`.
 */
@Composable
fun BreakEvenScreen(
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

    var fixedInput by remember { mutableStateOf("12000") }
    var varInput by remember { mutableStateOf("15") }
    var priceInput by remember { mutableStateOf("45") }

    var committedSnapshot by remember {
        mutableStateOf(BreakEvenSnapshot(fixedRaw = "12000", varRaw = "15", priceRaw = "45"))
    }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }
    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }

    var activePadField by remember { mutableStateOf<BreakEvenFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }

    var selectedChartUnits by remember { mutableLongStateOf(400L) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val fixedFocusRequester = remember { FocusRequester() }
    val varFocusRequester = remember { FocusRequester() }
    val priceFocusRequester = remember { FocusRequester() }

    fun showToast(msg: String) {
        scope.launch {
            toastMessage = msg
            delay(1900)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun buildSignature(snap: BreakEvenSnapshot): String {
        val fixed = snap.fixedRaw.parseNumericDouble()
        val variable = snap.varRaw.parseNumericDouble()
        val price = snap.priceRaw.parseNumericDouble()
        return "BREAKEVEN|fixed=$fixed|var=$variable|price=$price"
    }

    val currentLiveSnapshot = BreakEvenSnapshot(fixedRaw = fixedInput, varRaw = varInput, priceRaw = priceInput)
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        BreakEvenEngine.computeBreakEvenDetailed(
            fixedCosts = displayedSnapshot.fixedRaw.parseNumericDouble(),
            variableCostPerUnit = displayedSnapshot.varRaw.parseNumericDouble(),
            sellingPricePerUnit = displayedSnapshot.priceRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    LaunchedEffect(computation.breakEvenUnits, computation.isReachable) {
        selectedChartUnits = if (computation.isReachable) computation.breakEvenUnits else 0L
    }

    fun formatSignedMoney(amount: Double, decimals: Int = 2): String {
        val sign = if (amount < -1e-9) "−" else ""
        return "$sign$currencySymbol${CurrencyFormatUtils.formatAmount(abs(amount), decimals, numberFormat)}"
    }

    fun formatCompactMoney(amount: Double): String {
        val sign = if (amount < -1e-9) "−" else ""
        val rounded = abs(amount).roundToLong().toDouble()
        return "$sign$currencySymbol${CurrencyFormatUtils.formatAmount(rounded, 0, numberFormat)}"
    }

    fun formatWholeUnits(units: Long): String {
        return CurrencyFormatUtils.formatNumber(units.toDouble(), 0, 0, numberFormat)
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val priceVal = priceInput.parseNumericDouble()
        if (priceInput.isBlank() || priceVal <= 0.0) {
            showToast("Enter a selling price")
            return
        }

        val targetSnap = BreakEvenSnapshot(fixedRaw = fixedInput, varRaw = varInput, priceRaw = priceInput)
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

        val comp = BreakEvenEngine.computeBreakEvenDetailed(
            fixedCosts = fixedInput.parseNumericDouble(),
            variableCostPerUnit = varInput.parseNumericDouble(),
            sellingPricePerUnit = priceVal,
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        selectedChartUnits = if (comp.isReachable) comp.breakEvenUnits else 0L
        isCalculating = false

        val inputsSummary = "Fixed: $currencySymbol$fixedInput | Unit Price: $currencySymbol$priceInput"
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
        if (restoredState != null && restoredState.calculatorId == "BREAKEVEN") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["fixed"]?.let { fixedInput = it.removeSuffix(".0").ifBlank { fixedInput } }
            params["var"]?.let { varInput = it.removeSuffix(".0").ifBlank { varInput } }
            params["price"]?.let { priceInput = it.removeSuffix(".0").ifBlank { priceInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: BreakEvenFieldKey): String = when (field) {
        BreakEvenFieldKey.FIXED -> fixedInput
        BreakEvenFieldKey.VAR -> varInput
        BreakEvenFieldKey.PRICE -> priceInput
    }

    fun setFieldValue(field: BreakEvenFieldKey, value: String) {
        when (field) {
            BreakEvenFieldKey.FIXED -> fixedInput = value
            BreakEvenFieldKey.VAR -> varInput = value
            BreakEvenFieldKey.PRICE -> priceInput = value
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
        label = "breakevenPadSpace"
    )

    val unitsFormatted = formatWholeUnits(computation.breakEvenUnits)
    val fixedFormatted = formatSignedMoney(computation.fixedCosts)
    val varFormatted = formatSignedMoney(computation.variableCostPerUnit)
    val priceFormatted = formatSignedMoney(computation.sellingPricePerUnit)
    val cmFormatted = formatSignedMoney(computation.contributionMarginPerUnit)
    val revFormatted = formatSignedMoney(computation.breakEvenRevenue)
    val cmRatioFormatted = "${CurrencyFormatUtils.formatNumber(computation.contributionMarginRatioPercent, 1, 1, numberFormat)}%"
    val exactUnitsFormatted = CurrencyFormatUtils.formatNumber(computation.exactUnits, 2, 2, numberFormat)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("breakeven_screen")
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
                            text = "Break-even point",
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
                            text = "The sales volume where revenue covers your fixed costs.",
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
                                label = "Total fixed costs or overhead",
                                rawValue = fixedInput,
                                prefix = currencySymbol,
                                suffix = null,
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == BreakEvenFieldKey.FIXED && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "breakeven_fixed_field",
                                focusRequester = fixedFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = BreakEvenFieldKey.FIXED
                                },
                                onNativeValueChange = { fixedInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = BreakEvenFieldKey.FIXED },
                                onNativeDone = { focusManager.clearFocus() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // 2-column row (.g2)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HtmlPillInputField(
                                    label = "Variable cost per unit",
                                    rawValue = varInput,
                                    prefix = currencySymbol,
                                    suffix = null,
                                    placeholder = "0",
                                    numberFormat = numberFormat,
                                    isActive = activePadField == BreakEvenFieldKey.VAR && !localUseNativeKeyboard,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "breakeven_var_field",
                                    focusRequester = varFocusRequester,
                                    onActivateDexPad = {
                                        localUseNativeKeyboard = false
                                        activePadField = BreakEvenFieldKey.VAR
                                    },
                                    onNativeValueChange = { varInput = it },
                                    onNativeFocusChange = { focused -> if (focused) activePadField = BreakEvenFieldKey.VAR },
                                    onNativeDone = { focusManager.clearFocus() },
                                    modifier = Modifier.weight(1f)
                                )
                                HtmlPillInputField(
                                    label = "Selling price per unit",
                                    rawValue = priceInput,
                                    prefix = currencySymbol,
                                    suffix = null,
                                    placeholder = "0",
                                    numberFormat = numberFormat,
                                    isActive = activePadField == BreakEvenFieldKey.PRICE && !localUseNativeKeyboard,
                                    useNativeKeyboard = localUseNativeKeyboard,
                                    palette = palette,
                                    testTag = "breakeven_price_field",
                                    focusRequester = priceFocusRequester,
                                    onActivateDexPad = {
                                        localUseNativeKeyboard = false
                                        activePadField = BreakEvenFieldKey.PRICE
                                    },
                                    onNativeValueChange = { priceInput = it },
                                    onNativeFocusChange = { focused -> if (focused) activePadField = BreakEvenFieldKey.PRICE },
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
                                                activePadField = BreakEvenFieldKey.FIXED
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("breakeven_switch_to_dex_pad"),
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
                                testTag = "breakeven_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "breakeven_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Results Block (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (!computation.isReachable) {
                            val lossPerUnitMsg = if (computation.contributionMarginPerUnit < -1e-9) {
                                " Each sale currently loses ${formatSignedMoney(-computation.contributionMarginPerUnit)}."
                            } else {
                                " Each sale currently adds zero contribution margin."
                            }
                            HtmlInvertedResultCard(
                                label = "Required break-even sales volume",
                                primaryValue = "Not reachable",
                                primarySuffix = null,
                                secondaryMeta = "Your selling price ($priceFormatted) must be higher than your variable cost ($varFormatted) per unit.$lossPerUnitMsg",
                                isStale = isDirty,
                                showActions = false,
                                palette = palette,
                                testTagPrefix = "breakeven",
                                onCopyClick = {},
                                onShareClick = {}
                            )
                            HtmlInfoNoteRow(
                                text = "Raise the price or lower the variable cost until each unit adds a positive contribution. Then fixed costs can be recovered.",
                                palette = palette,
                                testTag = "breakeven_unreachable_note"
                            )
                        } else {
                            HtmlInvertedResultCard(
                                label = "Required break-even sales volume",
                                primaryValue = unitsFormatted,
                                primarySuffix = " units",
                                secondaryMeta = "$revFormatted in revenue to cover $fixedFormatted of fixed costs",
                                isStale = isDirty,
                                palette = palette,
                                testTagPrefix = "breakeven",
                                onCopyClick = {
                                    val copyText = "${computation.breakEvenUnits} units"
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Break-even", copyText))
                                    showToast("Copied $copyText")
                                },
                                onShareClick = {
                                    val shareText = buildString {
                                        append("Break-even point: $unitsFormatted units\n")
                                        append("Break-even revenue: $revFormatted\n")
                                        append("Fixed costs: $fixedFormatted\n")
                                        append("Selling price / unit: $priceFormatted\n")
                                        append("Variable cost / unit: $varFormatted\n")
                                        append("Contribution margin: $cmFormatted ($cmRatioFormatted)")
                                    }
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Break-Even Analysis")
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    val chooser = Intent.createChooser(sendIntent, "Share break-even analysis").apply {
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

                            // Interactive Revenue vs total cost chart
                            HtmlSectionLabel(text = "Revenue vs total cost", palette = palette)
                            BreakEvenChartCard(
                                selectedUnits = selectedChartUnits.coerceIn(0L, computation.maxChartUnits),
                                onSelectUnits = { selectedChartUnits = it },
                                fixedCosts = computation.fixedCosts,
                                variableCost = computation.variableCostPerUnit,
                                sellingPrice = computation.sellingPricePerUnit,
                                exactBreakEvenUnits = computation.exactUnits,
                                maxChartUnits = computation.maxChartUnits,
                                formatWholeUnits = { formatWholeUnits(it) },
                                formatSignedMoney = { formatSignedMoney(it) },
                                formatCompactMoney = { formatCompactMoney(it) },
                                animationKey = displayedSnapshot,
                                palette = palette
                            )

                            // Breakdown
                            HtmlSectionLabel(text = "Breakdown", palette = palette)
                            HtmlKeyValueBreakdownCard(
                                rows = listOf(
                                    "Break-even units" to unitsFormatted,
                                    "Break-even revenue" to revFormatted,
                                    "Fixed costs" to fixedFormatted,
                                    "Selling price per unit" to priceFormatted,
                                    "Variable cost per unit" to varFormatted,
                                    "Contribution margin per unit" to cmFormatted,
                                    "Contribution margin ratio" to cmRatioFormatted
                                ),
                                palette = palette,
                                testTag = "breakeven_breakdown_card"
                            )

                            // What this means
                            HtmlSectionLabel(text = "What this means", palette = palette)
                            HtmlInterpretationCard(
                                text = "To cover fixed costs of $fixedFormatted, you need to sell at least $unitsFormatted units at $priceFormatted each, which is $revFormatted in revenue.",
                                palette = palette,
                                testTag = "breakeven_interpretation_card"
                            )

                            // Informational note
                            val fractionalSuffix = if (abs(computation.exactUnits - computation.breakEvenUnits.toDouble()) > 1e-6) {
                                " The exact figure is $exactUnitsFormatted units, so the result is rounded up to whole units."
                            } else {
                                ""
                            }
                            HtmlInfoNoteRow(
                                text = "Every unit sold after $unitsFormatted adds $cmFormatted of profit before tax.$fractionalSuffix",
                                palette = palette,
                                testTag = "breakeven_tip_note"
                            )

                            // Compact HTML How this was calculated accordion
                            HtmlCompactHowCalculatedAccordion(
                                expanded = howCalculatedExpanded,
                                formulaHeadline = "Units = fixed costs ÷ (price − variable cost)",
                                explanationBody = "$fixedFormatted ÷ ($priceFormatted − $varFormatted) = $fixedFormatted ÷ $cmFormatted = $exactUnitsFormatted units. Revenue at that volume is units × price.",
                                palette = palette,
                                toggleTestTag = "breakeven_how_calculated_toggle",
                                bodyTestTag = "breakeven_how_calculated_body",
                                onToggle = { howCalculatedExpanded = !howCalculatedExpanded }
                            )
                        }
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
                    testTag = "breakeven_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            BreakEvenFieldKey.FIXED -> "Total fixed costs or overhead"
            BreakEvenFieldKey.VAR -> "Variable cost per unit"
            BreakEvenFieldKey.PRICE -> "Selling price per unit"
            null -> ""
        }
        val isLastField = activePadField == BreakEvenFieldKey.PRICE

        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "breakeven",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    BreakEvenFieldKey.FIXED -> activePadField = BreakEvenFieldKey.VAR
                    BreakEvenFieldKey.VAR -> activePadField = BreakEvenFieldKey.PRICE
                    BreakEvenFieldKey.PRICE -> commitCalculation()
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
                        BreakEvenFieldKey.FIXED -> fixedFocusRequester.requestFocus()
                        BreakEvenFieldKey.VAR -> varFocusRequester.requestFocus()
                        BreakEvenFieldKey.PRICE -> priceFocusRequester.requestFocus()
                        null -> Unit
                    }
                    keyboardController?.show()
                }
            }
        )

        val saveInputsSummary = "Fixed: $currencySymbol${displayedSnapshot.fixedRaw} • Price: $currencySymbol${displayedSnapshot.priceRaw} • Var: $currencySymbol${displayedSnapshot.varRaw}"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = "Break-even: $unitsFormatted units",
            resultSummary = "$unitsFormatted units • $saveInputsSummary",
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val resultSummary = "Required Break-Even Sales Volume: $unitsFormatted units"
                onSaveCalculation?.invoke(customTitle, sig, saveInputsSummary, "$unitsFormatted units", resultSummary)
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

/**
 * Interactive Revenue vs total cost chart matching `.card.ch` in `DexCalc · Break-even.html`.
 */
@Composable
private fun BreakEvenChartCard(
    selectedUnits: Long,
    onSelectUnits: (Long) -> Unit,
    fixedCosts: Double,
    variableCost: Double,
    sellingPrice: Double,
    exactBreakEvenUnits: Double,
    maxChartUnits: Long,
    formatWholeUnits: (Long) -> String,
    formatSignedMoney: (Double) -> String,
    formatCompactMoney: (Double) -> String,
    animationKey: Any,
    palette: MoreSettingsPalette
) {
    val drawProgress = remember(animationKey) { Animatable(0f) }
    LaunchedEffect(animationKey) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1000, easing = HtmlSpringEasing)
        )
    }

    val safeUnits = selectedUnits.coerceIn(0L, maxChartUnits)
    val revAtSel = safeUnits * sellingPrice
    val costAtSel = fixedCosts + safeUnits * variableCost
    val profitAtSel = revAtSel - costAtSel
    val isBreakEvenPoint = abs(profitAtSel) < 0.005
    val profitLabel = when {
        isBreakEvenPoint -> "Break-even"
        profitAtSel > 0.0 -> "+${formatSignedMoney(profitAtSel)}"
        else -> formatSignedMoney(profitAtSel)
    }
    val profitColor = when {
        isBreakEvenPoint -> palette.tx
        profitAtSel > 0.0 -> palette.green
        else -> palette.red
    }
    val crosshairColor = if (palette.isDark) Color(0xFF4A4A4F) else palette.mu.copy(alpha = 0.45f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)
            .testTag("breakeven_chart_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = "${formatWholeUnits(safeUnits)} units sold",
                modifier = Modifier.testTag("breakeven_chart_selected_label"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = profitLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("breakeven_chart_selected_value"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.44).sp,
                    color = profitColor
                )
            )
        }

        val subtitle = buildAnnotatedString {
            append("Revenue ")
            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                append(formatCompactMoney(revAtSel))
            }
            append(" · Total cost ")
            withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.SemiBold)) {
                append(formatCompactMoney(costAtSel))
            }
        }
        Text(
            text = subtitle,
            modifier = Modifier
                .padding(top = 4.dp)
                .testTag("breakeven_chart_selected_meta"),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .pointerInput(maxChartUnits) {
                    fun pickAtX(xPx: Float) {
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val frac = (xPx / widthPx).coerceIn(0f, 1f)
                        val units = (frac * maxChartUnits.toFloat()).roundToLong().coerceIn(0L, maxChartUnits)
                        onSelectUnits(units)
                    }
                    detectTapGestures { offset -> pickAtX(offset.x) }
                }
                .pointerInput(maxChartUnits) {
                    fun pickAtX(xPx: Float) {
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val frac = (xPx / widthPx).coerceIn(0f, 1f)
                        val units = (frac * maxChartUnits.toFloat()).roundToLong().coerceIn(0L, maxChartUnits)
                        onSelectUnits(units)
                    }
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        pickAtX(change.position.x)
                    }
                }
                .testTag("breakeven_chart_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxUnitsFloat = maxChartUnits.toFloat().coerceAtLeast(1f)
                val maxRevenue = (maxChartUnits * sellingPrice).coerceAtLeast(1.0)
                val maxYVal = maxOf(maxRevenue, fixedCosts + maxChartUnits * variableCost, 1.0)
                val topPad = 6.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                fun xFor(units: Double): Float = ((units / maxUnitsFloat).toFloat()).coerceIn(0f, 1f) * size.width
                fun yFor(value: Double): Float {
                    val norm = (value / maxYVal).toFloat().coerceIn(0f, 1.05f)
                    return size.height - bottomPad - norm * usableHeight
                }

                // Shaded profit zone triangle beyond break-even point
                if (exactBreakEvenUnits < maxChartUnits.toDouble()) {
                    val bx = xFor(exactBreakEvenUnits)
                    val by = yFor(exactBreakEvenUnits * sellingPrice)
                    val topRightY = yFor(maxChartUnits * sellingPrice)
                    val costRightY = yFor(fixedCosts + maxChartUnits * variableCost)
                    val profitZonePath = Path().apply {
                        moveTo(bx, by)
                        lineTo(size.width, topRightY)
                        lineTo(size.width, costRightY)
                        close()
                    }
                    drawPath(
                        path = profitZonePath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                palette.green.copy(alpha = 0.30f),
                                palette.green.copy(alpha = 0.05f)
                            ),
                            startY = topRightY,
                            endY = costRightY.coerceAtLeast(topRightY + 1f)
                        )
                    )
                }

                // Dashed total cost line
                val costPath = Path().apply {
                    moveTo(0f, yFor(fixedCosts))
                    lineTo(size.width, yFor(fixedCosts + maxChartUnits * variableCost))
                }
                drawPath(
                    path = costPath,
                    color = palette.mu,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                    )
                )

                // Animated solid revenue line
                val revPath = Path().apply {
                    moveTo(0f, yFor(0.0))
                    lineTo(size.width, yFor(maxChartUnits * sellingPrice))
                }
                clipRect(right = size.width * drawProgress.value.coerceIn(0.02f, 1f)) {
                    drawPath(
                        path = revPath,
                        color = palette.tx,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Vertical crosshair + marker dot at selected unit count
                val selX = xFor(safeUnits.toDouble())
                val selY = yFor(revAtSel)
                drawLine(
                    color = crosshairColor,
                    start = Offset(selX, 0f),
                    end = Offset(selX, size.height),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(
                    color = palette.s1,
                    radius = 7.5.dp.toPx(),
                    center = Offset(selX, selY)
                )
                drawCircle(
                    color = palette.tx,
                    radius = 4.8.dp.toPx(),
                    center = Offset(selX, selY)
                )
            }
        }

        // X-axis labels (.ax)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf(
                "0 units",
                "${formatWholeUnits((maxChartUnits / 2.0).roundToLong())} units",
                "${formatWholeUnits(maxChartUnits)} units"
            ).forEach { label ->
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        color = palette.mu
                    )
                )
            }
        }

        // 3-item Legend (.lg)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BreakEvenLegendItem("Revenue", palette.tx, palette)
            BreakEvenLegendItem("Total cost", palette.mu, palette)
            BreakEvenLegendItem("Profit zone", palette.green, palette)
        }
    }
}

@Composable
private fun BreakEvenLegendItem(
    label: String,
    dotColor: Color,
    palette: MoreSettingsPalette
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 12.sp,
                color = palette.mu
            )
        )
    }
}
