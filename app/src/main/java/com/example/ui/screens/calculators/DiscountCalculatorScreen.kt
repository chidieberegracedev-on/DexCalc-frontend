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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.engine.DiscountEngine
import com.example.engine.DiscountLevelRow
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

private enum class DiscountFieldKey {
    PRICE,
    RATE
}

private data class DiscountSnapshot(
    val priceRaw: String,
    val discountRaw: String
)

private val QUICK_DISCOUNT_RATES = listOf(10, 20, 25, 30, 50)

@Composable
fun DiscountCalculatorScreen(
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
    val rateFocusRequester = remember { FocusRequester() }

    var originalPriceInput by remember { mutableStateOf("120") }
    var discountPercentInput by remember { mutableStateOf("25") }

    var committedSnapshot by remember {
        mutableStateOf(DiscountSnapshot(priceRaw = "120", discountRaw = "25"))
    }

    var activePadField by remember { mutableStateOf<DiscountFieldKey?>(null) }
    var activeNativeField by remember { mutableStateOf<DiscountFieldKey?>(null) }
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

    fun buildSignature(snap: DiscountSnapshot): String {
        val price = snap.priceRaw.parseNumericDouble()
        val discount = snap.discountRaw.parseNumericDouble()
        return "DISCOUNT|price=$price|discount=$discount"
    }

    val currentLiveSnapshot = DiscountSnapshot(
        priceRaw = originalPriceInput,
        discountRaw = discountPercentInput
    )
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        DiscountEngine.computeDiscountDetailed(
            originalPrice = displayedSnapshot.priceRaw.parseNumericDouble(),
            discountPercent = displayedSnapshot.discountRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun formatMoney(amount: Double, decimals: Int = 2): String {
        return "$currencySymbol${CurrencyFormatUtils.formatAmount(amount, decimals, numberFormat)}"
    }

    fun formatPercent(pct: Double): String {
        return "${CurrencyFormatUtils.formatNumber(pct, 0, 2, numberFormat)}%"
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val priceVal = originalPriceInput.parseNumericDouble()
        val rateVal = discountPercentInput.parseNumericDouble()

        val targetSnap = DiscountSnapshot(
            priceRaw = originalPriceInput,
            discountRaw = discountPercentInput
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

        if (originalPriceInput.isBlank() || priceVal <= 0.0) {
            showToast("Enter the original price")
            return
        }
        if (rateVal > 100.0) {
            showToast("A discount cannot be above 100%")
            return
        }

        activePadField = null
        focusManager.clearFocus()
        keyboardController?.hide()
        isCalculating = true

        val comp = DiscountEngine.computeDiscountDetailed(
            originalPrice = priceVal,
            discountPercent = rateVal,
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        isCalculating = false

        val inputsSummary = "Price: $currencySymbol$originalPriceInput | Discount: $discountPercentInput%"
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
        if (restoredState != null && restoredState.calculatorId == "DISCOUNT") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["price"]?.let { originalPriceInput = it.removeSuffix(".0").ifBlank { originalPriceInput } }
            params["discount"]?.let { discountPercentInput = it.removeSuffix(".0").ifBlank { discountPercentInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: DiscountFieldKey): String = when (field) {
        DiscountFieldKey.PRICE -> originalPriceInput
        DiscountFieldKey.RATE -> discountPercentInput
    }

    fun setFieldValue(field: DiscountFieldKey, value: String) {
        when (field) {
            DiscountFieldKey.PRICE -> originalPriceInput = value
            DiscountFieldKey.RATE -> discountPercentInput = value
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
        label = "discountPadSpace"
    )

    val finalPriceFormatted = formatMoney(computation.finalPrice)
    val savingsFormatted = formatMoney(computation.savingsAmount)
    val originalPriceFormatted = formatMoney(computation.originalPrice)
    val discountPctFormatted = formatPercent(computation.discountPercent)
    val payPctFormatted = formatPercent(computation.payPercent)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("discount_calculator_screen")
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
                // Header + Input Form Card (.blk)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Discount",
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
                            text = "Your savings and final price after a markdown.",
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
                                .testTag("discount_form_card")
                        ) {
                            HtmlPillInputField(
                                label = "Original list price",
                                rawValue = originalPriceInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == DiscountFieldKey.PRICE || activeNativeField == DiscountFieldKey.PRICE,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "discount_price_field",
                                prefix = currencySymbol,
                                focusRequester = priceFocusRequester,
                                onActivateDexPad = { activePadField = DiscountFieldKey.PRICE },
                                onNativeValueChange = { originalPriceInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = DiscountFieldKey.PRICE
                                    else if (activeNativeField == DiscountFieldKey.PRICE) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            HtmlPillInputField(
                                label = "Discount rate",
                                rawValue = discountPercentInput,
                                numberFormat = numberFormat,
                                isActive = activePadField == DiscountFieldKey.RATE || activeNativeField == DiscountFieldKey.RATE,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "discount_rate_field",
                                suffix = "%",
                                focusRequester = rateFocusRequester,
                                onActivateDexPad = { activePadField = DiscountFieldKey.RATE },
                                onNativeValueChange = { discountPercentInput = it },
                                onNativeFocusChange = { focused ->
                                    if (focused) activeNativeField = DiscountFieldKey.RATE
                                    else if (activeNativeField == DiscountFieldKey.RATE) activeNativeField = null
                                },
                                onNativeDone = { commitCalculation() }
                            )

                            // Quick percentage chips (.chips)
                            val liveRateVal = discountPercentInput.parseNumericDouble()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QUICK_DISCOUNT_RATES.forEach { pct ->
                                    val isSelected = discountPercentInput.isNotBlank() && abs(liveRateVal - pct.toDouble()) < 1e-4
                                    DiscountQuickChip(
                                        label = "${pct}%",
                                        selected = isSelected,
                                        palette = palette,
                                        testTag = "discount_chip_$pct",
                                        onClick = { discountPercentInput = pct.toString() },
                                        modifier = Modifier.weight(1f)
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
                                                activePadField = DiscountFieldKey.PRICE
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("discount_switch_to_dex_pad"),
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
                                testTag = "discount_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "discount_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Result Sections (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Final discounted price",
                            primaryValue = finalPriceFormatted,
                            secondaryMeta = "You save $savingsFormatted on $originalPriceFormatted",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "discount",
                            statusChip = "$discountPctFormatted off",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Discount", finalPriceFormatted))
                                showToast("Copied $finalPriceFormatted")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Final discounted price: $finalPriceFormatted\n")
                                    append("Original list price: $originalPriceFormatted\n")
                                    append("Discount applied: $discountPctFormatted\n")
                                    append("Total savings: $savingsFormatted")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Discount Estimate")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share discount calculation").apply {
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

                        // What you pay vs what you save
                        HtmlSectionLabel(text = "What you pay vs what you save", palette = palette)
                        DiscountPayVsSaveCard(
                            payAmount = finalPriceFormatted,
                            saveAmount = savingsFormatted,
                            payPercent = computation.payPercent,
                            savePercent = computation.discountPercent,
                            payPctLabel = payPctFormatted,
                            savePctLabel = discountPctFormatted,
                            palette = palette
                        )

                        // Compare discount levels
                        HtmlSectionLabel(text = "Compare discount levels", palette = palette)
                        DiscountComparisonTableCard(
                            levels = computation.comparisonLevels,
                            formatMoney = { formatMoney(it) },
                            formatPct = { formatPercent(it) },
                            palette = palette
                        )

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Original list price" to originalPriceFormatted,
                                "Discount applied" to discountPctFormatted,
                                "Total savings" to savingsFormatted,
                                "Final price" to finalPriceFormatted,
                                "You pay" to "$payPctFormatted of list price"
                            ),
                            palette = palette,
                            testTag = "discount_breakdown_card"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        HtmlInterpretationCard(
                            text = "With a $discountPctFormatted discount on $originalPriceFormatted, you save $savingsFormatted and pay a final price of $finalPriceFormatted.",
                            palette = palette,
                            testTag = "discount_interpretation_card"
                        )

                        // Informational note
                        HtmlInfoNoteRow(
                            text = "Compare prices across sellers or bulk tiers to find the best deal. Taxes and shipping are not included in this estimate.",
                            palette = palette,
                            testTag = "discount_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "Final price = price − (price × discount ÷ 100)",
                            explanationBody = "$originalPriceFormatted × $discountPctFormatted = $savingsFormatted saved. $originalPriceFormatted − $savingsFormatted = $finalPriceFormatted.",
                            palette = palette,
                            toggleTestTag = "discount_how_calculated_toggle",
                            bodyTestTag = "discount_how_calculated_body",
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
                    testTag = "discount_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            DiscountFieldKey.PRICE -> "Original list price"
            DiscountFieldKey.RATE -> "Discount rate"
            null -> ""
        }
        val isLastField = activePadField == DiscountFieldKey.RATE
        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "discount",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    DiscountFieldKey.PRICE -> activePadField = DiscountFieldKey.RATE
                    DiscountFieldKey.RATE, null -> commitCalculation()
                }
            },
            onCollapse = { activePadField = null },
            onSwitchToStandardKeyboard = {
                val fieldToFocus = activePadField ?: DiscountFieldKey.PRICE
                activePadField = null
                localUseNativeKeyboard = true
                onSetUseDexNumericPad?.invoke(false)
                showToast("Using the standard keyboard")
                coroutineScope.launch {
                    delay(80)
                    val requester = when (fieldToFocus) {
                        DiscountFieldKey.PRICE -> priceFocusRequester
                        DiscountFieldKey.RATE -> rateFocusRequester
                    }
                    runCatching { requester.requestFocus() }
                    keyboardController?.show()
                }
            }
        )

        // Save Calculation Sheet
        val defaultSaveTitle = "Discount: $finalPriceFormatted"
        val saveSubtitle = "$discountPctFormatted off $originalPriceFormatted · Save $savingsFormatted"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = defaultSaveTitle,
            resultSummary = saveSubtitle,
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val inputsSummary = "Price: $currencySymbol${displayedSnapshot.priceRaw} | Discount: ${displayedSnapshot.discountRaw}%"
                val resultSummary = "Final Discounted Price: $finalPriceFormatted"
                onSaveCalculation?.invoke(customTitle, sig, inputsSummary, finalPriceFormatted, resultSummary)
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
private fun DiscountQuickChip(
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
        label = "discChipScale"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) palette.tx else palette.s2,
        animationSpec = tween(180),
        label = "discChipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) palette.bg else palette.mu,
        animationSpec = tween(180),
        label = "discChipTx"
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
private fun DiscountPayVsSaveCard(
    payAmount: String,
    saveAmount: String,
    payPercent: Double,
    savePercent: Double,
    payPctLabel: String,
    savePctLabel: String,
    palette: MoreSettingsPalette
) {
    val payWeight by animateFloatAsState(
        targetValue = payPercent.toFloat().coerceAtLeast(0.01f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "discPayWeight"
    )
    val saveWeight by animateFloatAsState(
        targetValue = savePercent.toFloat().coerceAtLeast(0.01f),
        animationSpec = tween(durationMillis = 450, easing = HtmlSpringEasing),
        label = "discSaveWeight"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("discount_pay_save_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp)
                .testTag("discount_pay_save_bar"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(payWeight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.tx)
            )
            Box(
                modifier = Modifier
                    .weight(saveWeight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.green)
            )
        }

        val items = listOf(
            Triple("You pay", payAmount, payPctLabel to palette.tx),
            Triple("You save", saveAmount, savePctLabel to palette.green)
        )
        items.forEach { (label, amountStr, pctAndColor) ->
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
                        .background(pctAndColor.second)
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
                    text = amountStr,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
                Text(
                    text = pctAndColor.first,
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
private fun DiscountComparisonTableCard(
    levels: List<DiscountLevelRow>,
    formatMoney: (Double) -> String,
    formatPct: (Double) -> String,
    palette: MoreSettingsPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("discount_levels_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Discount",
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = "You pay",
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
                text = "You save",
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

        levels.forEach { row ->
            val rowModifier = if (row.isCurrentRate) {
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.s2)
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .testTag("discount_level_row_active")
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .testTag("discount_level_row_${row.ratePercent.toInt()}")
            }
            Row(
                modifier = rowModifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatPct(row.ratePercent),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
                Text(
                    text = formatMoney(row.youPay),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        color = palette.tx
                    )
                )
                Text(
                    text = formatMoney(row.youSave),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = if (row.isCurrentRate) FontWeight.SemiBold else FontWeight.Normal,
                        color = palette.green
                    )
                )
            }
        }
    }
}
