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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.SavedCalculation
import com.example.engine.ProfitMarginEngine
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
import kotlin.math.min
import kotlin.math.roundToInt

private enum class MarginFieldKey {
    REV,
    COGS
}

private data class MarginSnapshot(
    val revRaw: String,
    val cogsRaw: String
)

/**
 * Profit Margin Calculator migrated strictly to `DexCalc · Profit margin.html`.
 */
@Composable
fun ProfitMarginScreen(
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

    var revInput by remember { mutableStateOf("15000") }
    var cogsInput by remember { mutableStateOf("9000") }

    var committedSnapshot by remember {
        mutableStateOf(MarginSnapshot(revRaw = "15000", cogsRaw = "9000"))
    }
    var lastSavedSignature by remember { mutableStateOf<String?>(null) }
    var currentHistoryId by remember { mutableStateOf<Long?>(null) }
    var isFavorite by remember { mutableStateOf(false) }
    var isCalculating by remember { mutableStateOf(false) }

    var activePadField by remember { mutableStateOf<MarginFieldKey?>(null) }
    var localUseNativeKeyboard by remember(useDexNumericPad) { mutableStateOf(!useDexNumericPad) }

    var howCalculatedExpanded by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val revFocusRequester = remember { FocusRequester() }
    val cogsFocusRequester = remember { FocusRequester() }

    fun showToast(msg: String) {
        scope.launch {
            toastMessage = msg
            delay(1900)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun buildSignature(snap: MarginSnapshot): String {
        val rev = snap.revRaw.parseNumericDouble()
        val cost = snap.cogsRaw.parseNumericDouble()
        return "MARGIN|rev=$rev|cost=$cost"
    }

    val currentLiveSnapshot = MarginSnapshot(revRaw = revInput, cogsRaw = cogsInput)
    val displayedSnapshot = if (liveResultPreview) currentLiveSnapshot else committedSnapshot
    val isDirty = !liveResultPreview && currentLiveSnapshot != committedSnapshot

    val computation = remember(displayedSnapshot, currencySymbol) {
        ProfitMarginEngine.computeMarginDetailed(
            revenue = displayedSnapshot.revRaw.parseNumericDouble(),
            cost = displayedSnapshot.cogsRaw.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
    }

    fun formatSignedMoney(amount: Double, decimals: Int = 2): String {
        val sign = if (amount < -1e-9) "−" else ""
        return "$sign$currencySymbol${CurrencyFormatUtils.formatAmount(abs(amount), decimals, numberFormat)}"
    }

    fun formatPct(pct: Double, decimals: Int = 1): String {
        val sign = if (pct < -1e-9) "−" else ""
        return "$sign${CurrencyFormatUtils.formatNumber(abs(pct), decimals, decimals, numberFormat)}%"
    }

    fun commitCalculation(isRestored: Boolean = false) {
        val revVal = revInput.parseNumericDouble()
        if (revInput.isBlank() || revVal <= 0.0) {
            showToast("Enter your total revenue")
            return
        }

        val targetSnap = MarginSnapshot(revRaw = revInput, cogsRaw = cogsInput)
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

        val comp = ProfitMarginEngine.computeMarginDetailed(
            revenue = revVal,
            cost = cogsInput.parseNumericDouble(),
            currencySymbol = currencySymbol
        )
        committedSnapshot = targetSnap
        isCalculating = false

        val inputsSummary = "Rev: $currencySymbol$revInput | Cost: $currencySymbol$cogsInput"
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
        if (restoredState != null && restoredState.calculatorId == "MARGIN") {
            val params = restoredState.inputState.split("|")
                .filter { it.contains("=") }
                .associate {
                    val idx = it.indexOf("=")
                    it.substring(0, idx) to it.substring(idx + 1)
                }

            params["rev"]?.let { revInput = it.removeSuffix(".0").ifBlank { revInput } }
            params["cost"]?.let { cogsInput = it.removeSuffix(".0").ifBlank { cogsInput } }

            commitCalculation(isRestored = true)
            onClearRestoredState()
        }
    }

    fun getFieldValue(field: MarginFieldKey): String = when (field) {
        MarginFieldKey.REV -> revInput
        MarginFieldKey.COGS -> cogsInput
    }

    fun setFieldValue(field: MarginFieldKey, value: String) {
        when (field) {
            MarginFieldKey.REV -> revInput = value
            MarginFieldKey.COGS -> cogsInput = value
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
        label = "marginPadSpace"
    )

    val revFormatted = formatSignedMoney(computation.revenue)
    val cogsFormatted = formatSignedMoney(computation.cost)
    val gpFormatted = formatSignedMoney(computation.grossProfit)
    val marginFormatted = formatPct(computation.marginPercent)
    val markupFormatted = computation.markupPercent?.let { formatPct(it) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("profit_margin_screen")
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
                            text = "Profit margin",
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
                            text = "Gross profit, margin and markup on goods or services.",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                color = palette.mu
                            )
                        )
                        Spacer(modifier = Modifier.height(20.dp))

                        // Input Card (.card)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(palette.s1)
                                .padding(18.dp)
                        ) {
                            HtmlPillInputField(
                                label = "Total revenue",
                                rawValue = revInput,
                                prefix = currencySymbol,
                                suffix = null,
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == MarginFieldKey.REV && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "margin_rev_field",
                                focusRequester = revFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = MarginFieldKey.REV
                                },
                                onNativeValueChange = { revInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = MarginFieldKey.REV },
                                onNativeDone = { focusManager.clearFocus() },
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            HtmlPillInputField(
                                label = "Cost of goods or expenses (COGS)",
                                rawValue = cogsInput,
                                prefix = currencySymbol,
                                suffix = null,
                                placeholder = "0",
                                numberFormat = numberFormat,
                                isActive = activePadField == MarginFieldKey.COGS && !localUseNativeKeyboard,
                                useNativeKeyboard = localUseNativeKeyboard,
                                palette = palette,
                                testTag = "margin_cogs_field",
                                focusRequester = cogsFocusRequester,
                                onActivateDexPad = {
                                    localUseNativeKeyboard = false
                                    activePadField = MarginFieldKey.COGS
                                },
                                onNativeValueChange = { cogsInput = it },
                                onNativeFocusChange = { focused -> if (focused) activePadField = MarginFieldKey.COGS },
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
                                                activePadField = MarginFieldKey.REV
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("margin_switch_to_dex_pad"),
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
                                testTag = "margin_dirty_hint"
                            )

                            HtmlPrimaryCalculateButton(
                                text = "Calculate",
                                isLoading = isCalculating,
                                palette = palette,
                                testTag = "margin_calculate_button",
                                onClick = { commitCalculation() }
                            )
                        }
                    }
                }

                // Results Block (.blk)
                HtmlStaggeredBlock(delayMillis = 90) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HtmlInvertedResultCard(
                            label = "Gross profit margin",
                            statusChip = computation.statusLabel,
                            primaryValue = marginFormatted,
                            primarySuffix = null,
                            secondaryMeta = "$gpFormatted gross profit on $revFormatted revenue",
                            isStale = isDirty,
                            palette = palette,
                            testTagPrefix = "margin",
                            onCopyClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("DexCalc Profit Margin", marginFormatted))
                                showToast("Copied $marginFormatted")
                            },
                            onShareClick = {
                                val shareText = buildString {
                                    append("Gross profit margin: $marginFormatted (${computation.statusLabel})\n")
                                    append("Total revenue: $revFormatted\n")
                                    append("Cost of goods (COGS): $cogsFormatted\n")
                                    append("Gross profit: $gpFormatted\n")
                                    append("Markup: ${markupFormatted ?: "Not applicable"}")
                                }
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Profit Margin Analysis")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                val chooser = Intent.createChooser(sendIntent, "Share profit margin").apply {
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

                        // Where your revenue goes
                        HtmlSectionLabel(text = "Where your revenue goes", palette = palette)
                        MarginRevenueDistributionCard(
                            revenue = computation.revenue,
                            cost = computation.cost,
                            grossProfit = computation.grossProfit,
                            formatMoney = { formatSignedMoney(it) },
                            palette = palette
                        )

                        // How your margin compares
                        HtmlSectionLabel(text = "How your margin compares", palette = palette)
                        MarginComparisonGaugeCard(
                            marginPercent = computation.marginPercent,
                            marginFormatted = marginFormatted,
                            palette = palette
                        )

                        // Breakdown
                        HtmlSectionLabel(text = "Breakdown", palette = palette)
                        HtmlKeyValueBreakdownCard(
                            rows = listOf(
                                "Total revenue" to revFormatted,
                                "Cost of goods (COGS)" to cogsFormatted,
                                "Gross profit" to gpFormatted,
                                "Gross margin" to marginFormatted,
                                "Markup" to (markupFormatted ?: "Not applicable")
                            ),
                            palette = palette,
                            testTag = "margin_breakdown_card"
                        )

                        // What this means
                        HtmlSectionLabel(text = "What this means", palette = palette)
                        val isLoss = computation.grossProfit < 0.0
                        val interpText = if (isLoss) {
                            "Your costs of $cogsFormatted are higher than your revenue of $revFormatted, so you lose ${formatSignedMoney(-computation.grossProfit)} before other expenses."
                        } else {
                            "For every ${currencySymbol}100 in revenue, your business keeps ${formatSignedMoney(computation.marginPercent)} as gross profit. That is $gpFormatted of profit on $cogsFormatted of cost."
                        }
                        HtmlInterpretationCard(
                            text = interpText,
                            palette = palette,
                            testTag = "margin_interpretation_card"
                        )

                        // Informational note
                        HtmlInfoNoteRow(
                            text = "Gross profit only subtracts direct costs. Rent, wages and other overheads come out of it before you reach net profit.",
                            palette = palette,
                            testTag = "margin_tip_note"
                        )

                        // Compact HTML How this was calculated accordion
                        val markupClause = if (markupFormatted == null) "" else " = $markupFormatted"
                        HtmlCompactHowCalculatedAccordion(
                            expanded = howCalculatedExpanded,
                            formulaHeadline = "Margin = (revenue − cost) ÷ revenue",
                            explanationBody = "($revFormatted − $cogsFormatted) ÷ $revFormatted = $marginFormatted. Markup uses cost as the base instead: ($revFormatted − $cogsFormatted) ÷ $cogsFormatted$markupClause. The same profit gives a larger markup than margin.",
                            palette = palette,
                            toggleTestTag = "margin_how_calculated_toggle",
                            bodyTestTag = "margin_how_calculated_body",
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
                    testTag = "margin_back_button",
                    onClick = onBackClick
                )
            }
        )

        // Multi-field Dex Numeric Pad (.kp)
        val padFieldTitle = when (activePadField) {
            MarginFieldKey.REV -> "Total revenue"
            MarginFieldKey.COGS -> "Cost of goods or expenses (COGS)"
            null -> ""
        }
        val isLastField = activePadField == MarginFieldKey.COGS

        HtmlMultiFieldDexNumericPad(
            visible = isPadVisible,
            fieldTitle = padFieldTitle,
            primaryActionLabel = if (isLastField) "Calculate" else "Next",
            decimalLabel = CurrencyFormatUtils.separatorsFor(numberFormat).decimal.toString(),
            palette = palette,
            testTagPrefix = "margin",
            onDigit = { handleKeypadPress(it) },
            onDecimal = { handleKeypadPress(".") },
            onDelete = { handleKeypadPress("del") },
            onPaste = { handlePasteFromClipboard() },
            onPrimaryAction = {
                when (activePadField) {
                    MarginFieldKey.REV -> activePadField = MarginFieldKey.COGS
                    MarginFieldKey.COGS -> commitCalculation()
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
                        MarginFieldKey.REV -> revFocusRequester.requestFocus()
                        MarginFieldKey.COGS -> cogsFocusRequester.requestFocus()
                        null -> Unit
                    }
                    keyboardController?.show()
                }
            }
        )

        val saveInputsSummary = "Rev: $currencySymbol${displayedSnapshot.revRaw} • COGS: $currencySymbol${displayedSnapshot.cogsRaw}"
        CurrencySaveCalculationSheet(
            visible = showSaveSheet,
            defaultTitle = "Margin: $marginFormatted ($gpFormatted)",
            resultSummary = "$marginFormatted • $saveInputsSummary",
            palette = palette,
            onConfirmSave = { customTitle ->
                val sig = buildSignature(displayedSnapshot)
                val resultSummary = "Gross Profit Margin: $marginFormatted"
                onSaveCalculation?.invoke(customTitle, sig, saveInputsSummary, marginFormatted, resultSummary)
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
private fun MarginRevenueDistributionCard(
    revenue: Double,
    cost: Double,
    grossProfit: Double,
    formatMoney: (Double) -> String,
    palette: MoreSettingsPalette
) {
    val costPct = if (revenue > 0.0) min(100.0, max(0.0, cost / revenue * 100.0)) else 0.0
    val profitPct = max(0.0, 100.0 - costPct)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("margin_revenue_distribution_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 16.dp)
                .height(12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(max(costPct.toFloat(), 0.01f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.mu)
            )
            Box(
                modifier = Modifier
                    .weight(max(profitPct.toFloat(), 0.01f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.green)
            )
        }

        val costShare = if (revenue > 0.0) ((cost / revenue) * 100.0).roundToInt() else 0
        val profitShare = if (revenue > 0.0) ((grossProfit / revenue) * 100.0).roundToInt() else 0

        MarginLegendRow(
            dotColor = palette.mu,
            label = "Cost of goods",
            amount = formatMoney(cost),
            percent = "$costShare%",
            palette = palette
        )
        MarginLegendRow(
            dotColor = palette.green,
            label = "Gross profit",
            amount = formatMoney(grossProfit),
            percent = "$profitShare%",
            palette = palette
        )
    }
}

@Composable
private fun MarginLegendRow(
    dotColor: Color,
    label: String,
    amount: String,
    percent: String,
    palette: MoreSettingsPalette
) {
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
                color = palette.mu
            )
        )
        Text(
            text = amount,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
        Text(
            text = percent,
            textAlign = TextAlign.End,
            modifier = Modifier.width(42.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                color = palette.mu
            )
        )
    }
}

/**
 * Margin benchmark gauge matching `.gz`, `.gm`, `.gv`, `.gl`, `.gn` in `DexCalc · Profit margin.html`.
 */
@Composable
private fun MarginComparisonGaugeCard(
    marginPercent: Double,
    marginFormatted: String,
    palette: MoreSettingsPalette
) {
    val targetPos = (max(0.0, min(60.0, marginPercent)) / 60.0).toFloat()
    val animatedPos by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = tween(durationMillis = 500, easing = HtmlSpringEasing),
        label = "marginGaugePos"
    )
    val lowZoneColor = if (palette.isDark) Color(0xFF3A3A3E) else palette.s3

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("margin_comparison_card")
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val trackWidth = maxWidth
            val markerRadius = 12.dp
            val markerX = trackWidth * animatedPos - markerRadius
            val labelWidthApprox = 44.dp
            val labelX = (trackWidth * animatedPos - labelWidthApprox / 2f)
                .coerceIn(0.dp, (trackWidth - labelWidthApprox).coerceAtLeast(0.dp))

            // Floating percentage readout (.gv)
            Text(
                text = marginFormatted,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = labelWidthApprox)
                    .offset(x = labelX, y = (-26).dp)
                    .testTag("margin_gauge_value"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )

            // Zone bar (.gz)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(25f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(lowZoneColor)
                )
                Box(
                    modifier = Modifier
                        .weight(41.7f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.green.copy(alpha = 0.4f))
                )
                Box(
                    modifier = Modifier
                        .weight(33.3f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.green)
                )
            }

            // Circular marker thumb (.gm)
            Box(
                modifier = Modifier
                    .offset(x = markerX, y = (-6).dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.tx)
                    .border(4.dp, palette.s1, CircleShape)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Zone scale labels (.gl)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val trackW = maxWidth
            Text(
                text = "0%",
                modifier = Modifier.align(Alignment.CenterStart),
                style = TextStyle(fontFamily = MoreSettingsInterFont, fontSize = 12.sp, color = palette.mu)
            )
            Text(
                text = "15%",
                modifier = Modifier.offset(x = (trackW * 0.25f) - 12.dp),
                style = TextStyle(fontFamily = MoreSettingsInterFont, fontSize = 12.sp, color = palette.mu)
            )
            Text(
                text = "40%",
                modifier = Modifier.offset(x = (trackW * 0.667f) - 12.dp),
                style = TextStyle(fontFamily = MoreSettingsInterFont, fontSize = 12.sp, color = palette.mu)
            )
            Text(
                text = "60%+",
                modifier = Modifier.align(Alignment.CenterEnd),
                style = TextStyle(fontFamily = MoreSettingsInterFont, fontSize = 12.sp, color = palette.mu)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "Typical retail and product businesses sit between 15% and 40%. Ranges vary by industry, so compare against your own sector.",
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = palette.mu
            )
        )
    }
}
