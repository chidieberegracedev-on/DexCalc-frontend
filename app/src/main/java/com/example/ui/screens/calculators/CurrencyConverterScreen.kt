package com.example.ui.screens.calculators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.currency.CurrencyInfo
import com.example.data.currency.CurrencyRepository
import com.example.data.currency.FreshnessStatus
import com.example.data.currency.HistoricalSeriesState
import com.example.data.db.SavedCalculation
import com.example.engine.SmartResult
import com.example.telemetry.DexAnalytics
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

private data class ConversionSnapshot(
    val rawAmount: String,
    val fromCode: String,
    val toCode: String
)

private enum class PickerSide { FROM, TO }

@Composable
fun CurrencyConverterScreen(
    useDexNumericPad: Boolean = true,
    liveResultPreview: Boolean = false,
    defaultCurrency: String = "USD",
    numberFormat: String = "1,234.56",
    autoSaveCalculations: Boolean = true,
    autoRefreshRates: Boolean = true,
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
    val nativeInputFocusRequester = remember { FocusRequester() }
    val rateState by CurrencyRepository.rateState.collectAsStateWithLifecycle()

    val initialFromCode = remember(defaultCurrency) {
        defaultCurrency.trim().uppercase().ifBlank { "USD" }
    }
    val initialToCode = remember(initialFromCode) {
        if (initialFromCode == "NGN") "USD" else "NGN"
    }

    var amountInput by remember { mutableStateOf("1000") }
    var fromCurrency by remember { mutableStateOf(CurrencyRepository.getCurrencyByCode(initialFromCode)) }
    var toCurrency by remember { mutableStateOf(CurrencyRepository.getCurrencyByCode(initialToCode)) }

    var committedSnapshot by remember {
        mutableStateOf(ConversionSnapshot("1000", fromCurrency.code, toCurrency.code))
    }

    var activePickerSide by remember { mutableStateOf<PickerSide?>(null) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var isPadOpen by remember { mutableStateOf(false) }
    var isNativeInputFocused by remember { mutableStateOf(false) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }
    var isConverting by remember { mutableStateOf(false) }
    var howCalculatedExpanded by remember { mutableStateOf(false) }

    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableStateOf(0) }
    var swapRotationTarget by remember { mutableFloatStateOf(0f) }

    var historicalState by remember { mutableStateOf<HistoricalSeriesState>(HistoricalSeriesState.Loading) }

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

    fun buildSignature(rawAmt: String, from: String, to: String): String {
        val amount = rawAmt.parseNumericDouble()
        return "CURRENCY|from=$from|to=$to|amount=$amount"
    }

    val displayedSnapshot = if (liveResultPreview) {
        ConversionSnapshot(
            rawAmount = amountInput.ifBlank { "0" },
            fromCode = fromCurrency.code,
            toCode = toCurrency.code
        )
    } else {
        committedSnapshot
    }

    val isDirty = !liveResultPreview && (
        amountInput != committedSnapshot.rawAmount ||
            fromCurrency.code != committedSnapshot.fromCode ||
            toCurrency.code != committedSnapshot.toCode
        )

    val computation = remember(displayedSnapshot, rateState) {
        val amt = displayedSnapshot.rawAmount.parseNumericDouble()
        CurrencyRepository.computeConversion(
            amount = amt,
            fromCurrencyCode = displayedSnapshot.fromCode,
            toCurrencyCode = displayedSnapshot.toCode
        )
    }

    fun commitConversion(isRestored: Boolean = false) {
        val parsedAmount = amountInput.parseNumericDouble()
        if (amountInput.isBlank() || parsedAmount <= 0.0) {
            showToast("Enter an amount to convert")
            return
        }

        val targetSignature = buildSignature(amountInput, fromCurrency.code, toCurrency.code)
        val isDuplicateCommitted = !isRestored &&
            !isDirty &&
            lastSavedSignature != null &&
            lastSavedSignature == targetSignature

        if (isDuplicateCommitted) {
            isPadOpen = false
            focusManager.clearFocus()
            keyboardController?.hide()
            showToast("Already up to date")
            return
        }

        isPadOpen = false
        focusManager.clearFocus()
        keyboardController?.hide()
        isConverting = true

        val comp = CurrencyRepository.computeConversion(
            amount = parsedAmount,
            fromCurrencyCode = fromCurrency.code,
            toCurrencyCode = toCurrency.code
        )
        committedSnapshot = ConversionSnapshot(amountInput, fromCurrency.code, toCurrency.code)
        isConverting = false

        if (!comp.isAvailable) {
            currentHistoryId = null
            isFavorite = false
            if (!isRestored) {
                showToast("Exchange rates unavailable")
            }
            return
        }

        val inputsSummary = "Convert ${fromCurrency.symbol}$amountInput ${fromCurrency.code} → ${toCurrency.code}"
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
                showToast("Converted")
            }
        }
    }

    // Handle restored calculation state from My Calculations / History
    LaunchedEffect(restoredState) {
        if (restoredState != null && restoredState.calculatorId == "CURRENCY") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["from"]?.let { fromCurrency = CurrencyRepository.getCurrencyByCode(it) }
            params["to"]?.let { toCurrency = CurrencyRepository.getCurrencyByCode(it) }
            params["amount"]?.let { raw ->
                val clean = raw.removeSuffix(".0").ifBlank { amountInput }
                amountInput = clean
            }
            commitConversion(isRestored = true)
            onClearRestoredState()
        }
    }

    // Auto-refresh exchange rates on entry if preference enabled and cache is stale
    LaunchedEffect(autoRefreshRates) {
        if (autoRefreshRates && !CurrencyRepository.isCacheFresh()) {
            CurrencyRepository.refreshRates(force = false)
        }
    }

    // Load real 30-day historical series from Frankfurter v2 for the active pair
    LaunchedEffect(displayedSnapshot.fromCode, displayedSnapshot.toCode, rateState.rateDate, rateState.status) {
        historicalState = HistoricalSeriesState.Loading
        historicalState = CurrencyRepository.fetchHistoricalSeries(
            fromCurrencyCode = displayedSnapshot.fromCode,
            toCurrencyCode = displayedSnapshot.toCode,
            days = 30
        )
    }

    fun handleKeypadPress(key: String) {
        var next = amountInput
        when (key) {
            "del" -> next = next.dropLast(1)
            "." -> {
                if (next.contains('.')) return
                next = (next.ifEmpty { "0" }) + "."
            }
            else -> {
                val parts = next.split(".", limit = 2)
                if (parts.size == 2 && parts[1].length >= 2) return
                if (parts.size == 1 && parts[0].length >= 12) return
                next = if (next == "0") key else next + key
            }
        }
        amountInput = next
    }

    fun handlePasteFromClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val sanitized = CurrencyFormatUtils.sanitizeRawInput(clipText, numberFormat)
        if (sanitized.isEmpty()) {
            showToast("Nothing to paste")
        } else {
            amountInput = sanitized
        }
    }

    val topContentOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)
    val scrollBottomPadding by animateDpAsState(
        targetValue = if (isPadOpen) 360.dp else 60.dp,
        animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing),
        label = "padBottomSpace"
    )

    val swapRotation by animateFloatAsState(
        targetValue = swapRotationTarget,
        animationSpec = tween(durationMillis = 350, easing = HtmlSpringEasing),
        label = "swapRotation"
    )

    val refreshSpinTransition = rememberInfiniteTransition(label = "refreshSpin")
    val refreshAngle by refreshSpinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "refreshAngle"
    )

    val displayedTo = computation.toInfo
    val displayedFrom = computation.fromInfo
    val convertedFormatted = computation.convertedAmount?.let {
        "${displayedTo.symbol}${CurrencyFormatUtils.formatAmount(it, displayedTo.decimalDigits, numberFormat)}"
    } ?: if (computation.missingCurrencyCode != null) {
        "Rate unavailable"
    } else {
        "Unavailable"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Scrollable content underneath fading top bar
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
                // Header & live status row (Block 0)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Currency converter",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 32.sp,
                                lineHeight = 35.2.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.96).sp,
                                color = palette.tx
                            )
                        )

                        val dotColor = when {
                            rateState.isRefreshing -> palette.amber
                            rateState.status == FreshnessStatus.FRESH -> palette.green
                            rateState.status == FreshnessStatus.STALE_CACHED -> palette.amber
                            else -> palette.red
                        }
                        val statusPrimary = when {
                            rateState.isRefreshing -> "Updating rates"
                            rateState.status == FreshnessStatus.FRESH -> "Live reference"
                            rateState.status == FreshnessStatus.STALE_CACHED -> "Cached reference"
                            else -> "Rates unavailable"
                        }
                        val formattedDate = CurrencyFormatUtils.formatRateDate(rateState.rateDate)
                        val statusSecondary = when {
                            rateState.isRefreshing -> " · Frankfurter"
                            rateState.status == FreshnessStatus.UNAVAILABLE -> " · Tap refresh to retry"
                            formattedDate.isNotEmpty() -> " · Frankfurter · $formattedDate"
                            else -> " · Frankfurter"
                        }

                        Row(
                            modifier = Modifier
                                .padding(top = 10.dp, bottom = 22.dp)
                                .clickable(
                                    enabled = rateState.status == FreshnessStatus.UNAVAILABLE && !rateState.isRefreshing
                                ) {
                                    coroutineScope.launch {
                                        val ok = CurrencyRepository.refreshRates(force = true)
                                        showToast(if (ok) "Rates updated" else "Unable to refresh rates")
                                    }
                                }
                                .testTag("currency_live_status"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(dotColor)
                            )
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = palette.tx, fontWeight = FontWeight.Medium)) {
                                        append(statusPrimary)
                                    }
                                    withStyle(SpanStyle(color = palette.mu, fontWeight = FontWeight.Medium)) {
                                        append(statusSecondary)
                                    }
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp
                                )
                            )
                        }
                    }
                }

                // From Card + Swap Button + Inverted To Card + Convert Button (Block 1)
                HtmlStaggeredBlock(delayMillis = 80) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val isFromActive = isPadOpen || isNativeInputFocused
                        val fromBg by animateColorAsState(
                            targetValue = if (isFromActive) palette.s2 else palette.s1,
                            animationSpec = tween(200),
                            label = "fromCardBg"
                        )
                        val fromBorder by animateColorAsState(
                            targetValue = if (isFromActive) palette.s3 else Color.Transparent,
                            animationSpec = tween(200),
                            label = "fromCardBorder"
                        )
                        val fromPillBg = if (isFromActive) palette.s3 else palette.s2

                        // FROM CARD (.cc.f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(fromBg)
                                .border(1.5.dp, fromBorder, RoundedCornerShape(28.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (!localUseNativeKeyboard) {
                                        isPadOpen = true
                                        coroutineScope.launch { scrollState.animateScrollTo(0) }
                                    } else {
                                        runCatching { nativeInputFocusRequester.requestFocus() }
                                    }
                                }
                                .padding(18.dp)
                                .testTag("currency_from_card")
                        ) {
                            Text(
                                text = "From",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.mu
                                )
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CurrencyPillButton(
                                    currency = fromCurrency,
                                    backgroundColor = fromPillBg,
                                    textColor = palette.tx,
                                    chevronTint = palette.mu,
                                    testTag = "currency_from_picker_button",
                                    onClick = {
                                        isPadOpen = false
                                        focusManager.clearFocus()
                                        activePickerSide = PickerSide.FROM
                                    }
                                )

                                // Amount wrapper (.amtw)
                                val formattedDisplay = CurrencyFormatUtils.formatDisplayInput(amountInput, numberFormat)
                                val amountFontSize = when {
                                    formattedDisplay.length > 11 -> 24.sp
                                    formattedDisplay.length > 8 -> 28.sp
                                    else -> 34.sp
                                }

                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Text(
                                        text = fromCurrency.symbol,
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.mu
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))

                                    if (!localUseNativeKeyboard) {
                                        // Dex Numeric Pad mode display with blinking green caret when open
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End,
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            Text(
                                                text = formattedDisplay.ifEmpty { "0" },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.End,
                                                modifier = Modifier.testTag("currency_amount_display"),
                                                style = TextStyle(
                                                    fontFamily = MoreSettingsInterFont,
                                                    fontSize = amountFontSize,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = (-0.68).sp,
                                                    color = if (formattedDisplay.isEmpty()) palette.inputPlaceholder else palette.tx
                                                )
                                            )
                                            if (isPadOpen) {
                                                BlinkingCaret(color = palette.green)
                                            }
                                        }
                                    } else {
                                        // Standard keyboard input mode
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            if (amountInput.isEmpty()) {
                                                Text(
                                                    text = "0",
                                                    textAlign = TextAlign.End,
                                                    style = TextStyle(
                                                        fontFamily = MoreSettingsInterFont,
                                                        fontSize = 34.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = (-0.68).sp,
                                                        color = palette.inputPlaceholder
                                                    )
                                                )
                                            }
                                            BasicTextField(
                                                value = amountInput,
                                                onValueChange = { raw ->
                                                    amountInput = CurrencyFormatUtils.sanitizeRawInput(raw, numberFormat)
                                                },
                                                singleLine = true,
                                                textStyle = TextStyle(
                                                    fontFamily = MoreSettingsInterFont,
                                                    fontSize = amountFontSize,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = (-0.68).sp,
                                                    color = palette.tx,
                                                    textAlign = TextAlign.End
                                                ),
                                                cursorBrush = SolidColor(palette.green),
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Decimal,
                                                    imeAction = ImeAction.Done
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onDone = { commitConversion() }
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(nativeInputFocusRequester)
                                                    .onFocusChanged { isNativeInputFocused = it.isFocused }
                                                    .testTag("currency_amount_input")
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${fromCurrency.code} · ${fromCurrency.name}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = palette.mu
                                    )
                                )
                                if (localUseNativeKeyboard) {
                                    Text(
                                        text = "Use Dex pad",
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                focusManager.clearFocus()
                                                keyboardController?.hide()
                                                localUseNativeKeyboard = false
                                                onSetUseDexNumericPad?.invoke(true)
                                                isPadOpen = true
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("currency_switch_to_dex_pad"),
                                        style = TextStyle(
                                            fontFamily = MoreSettingsInterFont,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.tx
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Quick amount chips (.chips)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("100", "500", "1000", "5000").forEach { quickVal ->
                                    QuickAmountChip(
                                        label = CurrencyFormatUtils.formatDisplayInput(quickVal, numberFormat),
                                        backgroundColor = fromPillBg,
                                        textColor = palette.tx,
                                        testTag = "currency_chip_$quickVal",
                                        onClick = { amountInput = quickVal }
                                    )
                                }
                            }
                        }

                        // CENTRAL SWAP GAP & BUTTON (.gap + .swap)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .zIndex(2f),
                            contentAlignment = Alignment.Center
                        ) {
                            val swapInteraction = remember { MutableInteractionSource() }
                            val isSwapPressed by swapInteraction.collectIsPressedAsState()
                            val swapScale by animateFloatAsState(
                                targetValue = if (isSwapPressed) 0.92f else 1f,
                                animationSpec = tween(110),
                                label = "swapScale"
                            )

                            Box(
                                modifier = Modifier
                                    .requiredSize(48.dp)
                                    .graphicsLayer {
                                        scaleX = swapScale
                                        scaleY = swapScale
                                        rotationZ = swapRotation
                                    }
                                    .clip(CircleShape)
                                    .background(palette.s3)
                                    .border(4.dp, palette.bg, CircleShape)
                                    .clickable(
                                        interactionSource = swapInteraction,
                                        indication = null
                                    ) {
                                        val oldFrom = fromCurrency
                                        val oldTo = toCurrency
                                        fromCurrency = oldTo
                                        toCurrency = oldFrom
                                        swapRotationTarget += 180f
                                        DexAnalytics.logCurrencySwap(oldFrom.code, oldTo.code)
                                    }
                                    .semantics { contentDescription = "Swap currencies" }
                                    .testTag("currency_swap_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                HtmlIcon(
                                    name = HtmlIconName.SWAP,
                                    tint = palette.tx,
                                    size = 20.dp
                                )
                            }
                        }

                        // INVERTED LIGHT TO CARD (.cc.inv)
                        val resultAlpha by animateFloatAsState(
                            targetValue = if (isDirty) 0.28f else 1f,
                            animationSpec = tween(250),
                            label = "resultAlpha"
                        )
                        val resultFontSize = when {
                            convertedFormatted.length > 16 -> 22.sp
                            convertedFormatted.length > 13 -> 26.sp
                            convertedFormatted.length > 10 -> 30.sp
                            else -> 34.sp
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.proCardBg)
                                .padding(18.dp)
                                .testTag("currency_to_card")
                        ) {
                            Text(
                                text = "To",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.proCardSubtext
                                )
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CurrencyPillButton(
                                    currency = toCurrency,
                                    backgroundColor = palette.proPillBg,
                                    textColor = palette.proCardText,
                                    chevronTint = palette.proCardSubtext,
                                    testTag = "currency_to_picker_button",
                                    onClick = {
                                        isPadOpen = false
                                        focusManager.clearFocus()
                                        activePickerSide = PickerSide.TO
                                    }
                                )

                                Text(
                                    text = convertedFormatted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier
                                        .weight(1f)
                                        .graphicsLayer { alpha = resultAlpha }
                                        .testTag("currency_result_value"),
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = resultFontSize,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.68).sp,
                                        color = palette.proCardText
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val rateMetaText = if (computation.isAvailable && computation.rateMultiplier != null) {
                                "1 ${displayedFrom.code} = ${CurrencyFormatUtils.formatRate(computation.rateMultiplier, numberFormat)} ${displayedTo.code}"
                            } else if (computation.missingCurrencyCode != null) {
                                "Rate for ${computation.missingCurrencyCode} is not available"
                            } else {
                                "Offline · Connect to fetch reference rates"
                            }

                            Text(
                                text = rateMetaText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("currency_result_rate_meta"),
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.proCardSubtext
                                )
                            )

                            // Divider + Action pills (.acts)
                            Spacer(modifier = Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(palette.invDivider)
                            )
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                InvertedActionPill(
                                    icon = HtmlIconName.COPY,
                                    label = "Copy",
                                    palette = palette,
                                    testTag = "currency_copy_button",
                                    onClick = {
                                        if (!computation.isAvailable) {
                                            showToast("Nothing to copy")
                                            return@InvertedActionPill
                                        }
                                        val textToCopy = "$convertedFormatted ${displayedTo.code}"
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Conversion", textToCopy))
                                        showToast("Copied $textToCopy")
                                    }
                                )

                                InvertedActionPill(
                                    icon = HtmlIconName.SHARE,
                                    label = "Share",
                                    palette = palette,
                                    testTag = "currency_share_button",
                                    onClick = {
                                        if (!computation.isAvailable) {
                                            showToast("Exchange rates unavailable")
                                            return@InvertedActionPill
                                        }
                                        val formattedInputAmt = CurrencyFormatUtils.formatAmount(
                                            computation.amount,
                                            displayedFrom.decimalDigits,
                                            numberFormat
                                        )
                                        val shareBody = buildString {
                                            append("${displayedFrom.symbol}$formattedInputAmt ${displayedFrom.code} = $convertedFormatted ${displayedTo.code}\n")
                                            append("Rate: $rateMetaText")
                                            if (computation.rateDate.isNotBlank()) {
                                                append("\nDate: ${CurrencyFormatUtils.formatRateDate(computation.rateDate)} (Frankfurter)")
                                            }
                                        }
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "Currency Conversion (${displayedFrom.code} → ${displayedTo.code})")
                                            putExtra(Intent.EXTRA_TEXT, shareBody)
                                        }
                                        val chooser = Intent.createChooser(sendIntent, "Share conversion").apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        val launched = runCatching { context.startActivity(chooser) }.isSuccess
                                        if (!launched) {
                                            showToast("Unable to open share sheet")
                                        }
                                    }
                                )

                                InvertedActionPill(
                                    icon = HtmlIconName.BOOKMARK,
                                    label = "Save",
                                    palette = palette,
                                    testTag = "currency_save_button",
                                    onClick = {
                                        if (!computation.isAvailable) {
                                            showToast("Exchange rates unavailable")
                                        } else {
                                            isPadOpen = false
                                            focusManager.clearFocus()
                                            showSaveSheet = true
                                        }
                                    }
                                )
                            }
                        }

                        // Dirty inputs amber hint (.hint)
                        AnimatedVisibility(
                            visible = isDirty,
                            enter = fadeIn(tween(180)) + expandVertically(),
                            exit = fadeOut(tween(150)) + shrinkVertically()
                        ) {
                            Text(
                                text = "Inputs changed. Tap Convert to update the result.",
                                modifier = Modifier
                                    .padding(start = 6.dp, end = 6.dp, top = 12.dp)
                                    .testTag("currency_dirty_hint"),
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.amber
                                )
                            )
                        }

                        // Primary Convert Button (.btn)
                        Spacer(modifier = Modifier.height(14.dp))
                        val convertInteraction = remember { MutableInteractionSource() }
                        val isConvertPressed by convertInteraction.collectIsPressedAsState()
                        val convertScale by animateFloatAsState(
                            targetValue = if (isConvertPressed) 0.96f else 1f,
                            animationSpec = tween(120),
                            label = "convertBtnScale"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .graphicsLayer {
                                    scaleX = convertScale
                                    scaleY = convertScale
                                }
                                .clip(RoundedCornerShape(30.dp))
                                .background(palette.tx)
                                .clickable(
                                    interactionSource = convertInteraction,
                                    indication = null,
                                    enabled = !isConverting,
                                    onClick = { commitConversion() }
                                )
                                .testTag("currency_convert_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isConverting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = palette.bg,
                                    trackColor = palette.bg.copy(alpha = 0.2f)
                                )
                            } else {
                                Text(
                                    text = "Convert",
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.bg
                                    )
                                )
                            }
                        }
                    }
                }

                // Rate Details, Last 30 Days, What This Means, Note, How This Was Calculated (Block 2)
                HtmlStaggeredBlock(delayMillis = 160) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Rate details
                        HtmlSectionLabel(text = "Rate details", palette = palette)
                        val rateText = computation.rateMultiplier?.let {
                            "1 ${displayedFrom.code} = ${CurrencyFormatUtils.formatRate(it, numberFormat)} ${displayedTo.code}"
                        } ?: "Unavailable"
                        val inverseText = computation.inverseRate?.let {
                            "1 ${displayedTo.code} = ${CurrencyFormatUtils.formatInverseRate(it, numberFormat)} ${displayedFrom.code}"
                        } ?: "Unavailable"
                        val rateDateLabel = CurrencyFormatUtils.formatRateDate(computation.rateDate)
                            .ifEmpty { if (computation.isSameCurrency) "Same currency" else "Unavailable" }
                        val sourceLabel = when {
                            computation.isSameCurrency -> "Fixed 1:1 ratio"
                            rateState.status == FreshnessStatus.FRESH -> "Frankfurter reference rates"
                            rateState.status == FreshnessStatus.STALE_CACHED -> "Cached offline rates"
                            else -> "Frankfurter v2 API"
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                                .testTag("currency_rate_details_card")
                        ) {
                            RateDetailRow("Exchange rate", rateText, palette, showTopDivider = false)
                            RateDetailRow("Inverse rate", inverseText, palette, showTopDivider = true)
                            RateDetailRow("Rate date", rateDateLabel, palette, showTopDivider = true)
                            RateDetailRow("Source", sourceLabel, palette, showTopDivider = true)
                        }

                        // Last 30 days
                        HtmlSectionLabel(text = "Last 30 days", palette = palette)
                        CurrencyTrendChartCard(
                            fromCode = displayedFrom.code,
                            toCode = displayedTo.code,
                            seriesState = historicalState,
                            palette = palette
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val interpretationText = if (
                            computation.isAvailable &&
                            computation.convertedAmount != null &&
                            computation.rateMultiplier != null
                        ) {
                            val fmtInput = CurrencyFormatUtils.formatAmount(
                                computation.amount,
                                displayedFrom.decimalDigits,
                                numberFormat
                            )
                            val fmtOut = CurrencyFormatUtils.formatAmount(
                                computation.convertedAmount,
                                displayedTo.decimalDigits,
                                numberFormat
                            )
                            val fmtRate = CurrencyFormatUtils.formatRate(computation.rateMultiplier, numberFormat)
                            "${displayedFrom.symbol}$fmtInput ${displayedFrom.code} converts to ${displayedTo.symbol}$fmtOut ${displayedTo.code} at 1 ${displayedFrom.code} = $fmtRate ${displayedTo.code}."
                        } else {
                            computation.smartResult.interpretation
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                                .testTag("currency_interpretation_card")
                        ) {
                            Text(
                                text = interpretationText,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 15.sp,
                                    lineHeight = 23.25.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.tx
                                )
                            )
                        }

                        // Informational note (.note)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            HtmlIcon(
                                name = HtmlIconName.INFO,
                                tint = palette.mu,
                                size = 20.dp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Text(
                                text = "Reference rates are published once per working day. Confirm the live rate with your bank or provider before a large transfer.",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.mu
                                )
                            )
                        }

                        // Compact HTML How this was calculated accordion
                        val currencyAccHeadline: String
                        val currencyAccBody: String
                        if (
                            computation.isAvailable &&
                            computation.convertedAmount != null &&
                            computation.rateMultiplier != null
                        ) {
                            val fmtA = CurrencyFormatUtils.formatAmount(
                                computation.amount,
                                displayedFrom.decimalDigits,
                                numberFormat
                            )
                            val fmtR = CurrencyFormatUtils.formatRate(computation.rateMultiplier, numberFormat)
                            val fmtRes = CurrencyFormatUtils.formatAmount(
                                computation.convertedAmount,
                                displayedTo.decimalDigits,
                                numberFormat
                            )
                            currencyAccHeadline = "$fmtA ${displayedFrom.code} × $fmtR = $fmtRes ${displayedTo.code}"
                            currencyAccBody = "The amount is multiplied by the reference rate for the pair. Banks and transfer services add their own margin, so the rate you receive can differ."
                        } else {
                            currencyAccHeadline = "Rate unavailable for ${displayedFrom.code} → ${displayedTo.code}"
                            currencyAccBody = computation.smartResult.workedExample
                        }
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = currencyAccHeadline,
                            explanationBody = currencyAccBody,
                            palette = palette,
                            toggleTestTag = "currency_how_calculated_toggle",
                            bodyTestTag = "currency_how_calculated_body",
                            onToggle = { howCalculatedExpanded = !howCalculatedExpanded }
                        )
                    }
                }
            }
        }

        // Fading Gradient Top Bar (Back + Refresh)
        DexFadingTopBar(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                HtmlCircleIconButton(
                    icon = HtmlIconName.BACK,
                    palette = palette,
                    contentDescription = "Back",
                    testTag = "currency_back_button",
                    onClick = onBackClick
                )
            },
            trailingAction = {
                val refreshInteraction = remember { MutableInteractionSource() }
                val isRefreshPressed by refreshInteraction.collectIsPressedAsState()
                val refreshScale by animateFloatAsState(
                    targetValue = if (isRefreshPressed) 0.96f else 1f,
                    animationSpec = tween(120),
                    label = "refreshScale"
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            scaleX = refreshScale
                            scaleY = refreshScale
                        }
                        .clip(CircleShape)
                        .background(palette.s1)
                        .clickable(
                            interactionSource = refreshInteraction,
                            indication = null,
                            enabled = !rateState.isRefreshing
                        ) {
                            coroutineScope.launch {
                                val updated = CurrencyRepository.refreshRates(force = true)
                                showToast(
                                    if (updated) "Rates updated" else "Unable to refresh rates"
                                )
                            }
                        }
                        .semantics { contentDescription = "Refresh rates" }
                        .testTag("currency_refresh_button"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.SYNC,
                        tint = palette.tx,
                        size = 20.dp,
                        modifier = Modifier.graphicsLayer {
                            if (rateState.isRefreshing) {
                                rotationZ = refreshAngle
                            }
                        }
                    )
                }
            }
        )

        // Floating Dex Numeric Pad (.kp)
        CurrencyDexNumericPad(
            visible = isPadOpen && !localUseNativeKeyboard,
            currencyCode = fromCurrency.code,
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onConvert = { commitConversion() },
            onCollapse = { isPadOpen = false },
            onSwitchToStandardKeyboard = {
                isPadOpen = false
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    runCatching { nativeInputFocusRequester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Searchable Currency Picker Sheet (.sheet)
        CurrencyPickerFloatingSheet(
            visible = activePickerSide != null,
            title = if (activePickerSide == PickerSide.FROM) "Convert from" else "Convert to",
            selectedCode = if (activePickerSide == PickerSide.FROM) fromCurrency.code else toCurrency.code,
            currencies = CurrencyRepository.ALL_CURRENCIES,
            palette = palette,
            onSelect = { selected ->
                val side = activePickerSide
                if (side == PickerSide.FROM) {
                    if (selected.code == toCurrency.code) {
                        toCurrency = fromCurrency
                    }
                    fromCurrency = selected
                } else if (side == PickerSide.TO) {
                    if (selected.code == fromCurrency.code) {
                        fromCurrency = toCurrency
                    }
                    toCurrency = selected
                }
                activePickerSide = null
            },
            onDismiss = { activePickerSide = null }
        )

        // Save Calculation Sheet (separate from Favorite)
        val defaultSaveTitle = "Currency: ${displayedFrom.code} → ${displayedTo.code}"
        val saveSubtitle = "${displayedFrom.symbol}${displayedSnapshot.rawAmount} ${displayedFrom.code} = $convertedFormatted ${displayedTo.code}"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot.rawAmount, displayedFrom.code, displayedTo.code)
                val inputsSummary = "Convert ${displayedFrom.symbol}${displayedSnapshot.rawAmount} ${displayedFrom.code} → ${displayedTo.code}"
                val resultState = "$convertedFormatted ${displayedTo.code}"
                val resultSummary = "Converted Value: $resultState"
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

@Composable
private fun CurrencyPillButton(
    currency: CurrencyInfo,
    backgroundColor: Color,
    textColor: Color,
    chevronTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "curPillScale"
    )

    Row(
        modifier = Modifier
            .height(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(22.dp))
            .background(backgroundColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(start = 10.dp, end = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = currency.flagEmoji,
            style = TextStyle(fontSize = 20.sp, lineHeight = 20.sp)
        )
        Text(
            text = currency.code,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        )
        HtmlIcon(
            name = HtmlIconName.CHEV_DOWN,
            tint = chevronTint,
            size = 16.dp
        )
    }
}

@Composable
private fun QuickAmountChip(
    label: String,
    backgroundColor: Color,
    textColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "chipScale"
    )

    Box(
        modifier = Modifier
            .height(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(backgroundColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = textColor
            )
        )
    }
}

@Composable
private fun InvertedActionPill(
    icon: HtmlIconName,
    label: String,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    filled: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "invActScale"
    )

    Row(
        modifier = Modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(palette.invActionBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        HtmlIcon(
            name = icon,
            tint = palette.proCardText,
            size = 17.dp,
            filled = filled
        )
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.proCardText
            )
        )
    }
}

@Composable
private fun RateDetailRow(
    label: String,
    value: String,
    palette: MoreSettingsPalette,
    showTopDivider: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.mu
                )
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = value,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
        }
    }
}

@Composable
private fun BlinkingCaret(color: Color) {
    val transition = rememberInfiniteTransition(label = "caret")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "caretAlpha"
    )
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .width(2.5.dp)
            .height(28.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(2.dp))
            .background(color)
    )
}
