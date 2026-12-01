package com.example.ui.screens.calculators

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.currency.CurrencyInfo
import com.example.data.currency.HistoricalSeriesState
import com.example.ui.screens.HtmlActionButton
import com.example.ui.screens.HtmlButtonVariant
import com.example.ui.screens.HtmlFloatingBottomSheet
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSheetHeader
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Pure formatting helpers respecting the user's `numberFormat` preference:
 * - `"1,234.56"` -> grouping `,`, decimal `.`
 * - `"1.234,56"` -> grouping `.`, decimal `,`
 * - `"1 234,56"` -> grouping ` `, decimal `,`
 */
internal object CurrencyFormatUtils {

    data class Separators(val grouping: Char, val decimal: Char)

    fun separatorsFor(numberFormat: String): Separators = when (numberFormat.trim()) {
        "1.234,56" -> Separators(grouping = '.', decimal = ',')
        "1 234,56" -> Separators(grouping = ' ', decimal = ',')
        else -> Separators(grouping = ',', decimal = '.')
    }

    fun formatNumber(
        value: Double,
        minDecimals: Int,
        maxDecimals: Int,
        numberFormat: String
    ): String {
        if (!value.isFinite()) return "0"
        val sep = separatorsFor(numberFormat)
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = sep.grouping
            decimalSeparator = sep.decimal
        }
        val df = DecimalFormat("#,##0", symbols).apply {
            minimumFractionDigits = minDecimals.coerceAtLeast(0)
            maximumFractionDigits = maxDecimals.coerceAtLeast(minDecimals)
            roundingMode = RoundingMode.HALF_UP
            isGroupingUsed = true
        }
        return df.format(value)
    }

    fun formatAmount(value: Double, decimalDigits: Int, numberFormat: String): String {
        return formatNumber(value, decimalDigits, decimalDigits, numberFormat)
    }

    fun formatRate(rate: Double, numberFormat: String): String {
        return if (rate < 0.01) {
            formatInverseRate(rate, numberFormat)
        } else {
            formatNumber(rate, 2, 4, numberFormat)
        }
    }

    fun formatInverseRate(rate: Double, numberFormat: String): String {
        if (!rate.isFinite() || rate <= 0.0) return "0"
        val sep = separatorsFor(numberFormat)
        return if (rate < 1.0) {
            val rounded = BigDecimal.valueOf(rate)
                .round(MathContext(3, RoundingMode.HALF_UP))
                .stripTrailingZeros()
                .toPlainString()
            if (sep.decimal == '.') rounded else rounded.replace('.', sep.decimal)
        } else {
            formatNumber(rate, 2, 4, numberFormat)
        }
    }

    /**
     * Formats an in-progress raw canonical input string (e.g. `"1000.5"` -> `"1,000.5"` or `"1.000,5"`).
     */
    fun formatDisplayInput(raw: String, numberFormat: String): String {
        if (raw.isEmpty()) return ""
        val sep = separatorsFor(numberFormat)
        val parts = raw.split(".", limit = 2)
        val intPart = parts[0].ifEmpty { "0" }
        val groupedInt = groupIntegerDigits(intPart, sep.grouping)
        return if (parts.size == 2) {
            "$groupedInt${sep.decimal}${parts[1]}"
        } else {
            groupedInt
        }
    }

    private fun groupIntegerDigits(digits: String, grouping: Char): String {
        if (digits.length <= 3) return digits
        val sb = StringBuilder(digits.length + digits.length / 3)
        val firstGroupLen = digits.length % 3
        var idx = 0
        if (firstGroupLen > 0) {
            sb.append(digits, 0, firstGroupLen)
            idx = firstGroupLen
            if (idx < digits.length) sb.append(grouping)
        }
        while (idx < digits.length) {
            sb.append(digits, idx, idx + 3)
            idx += 3
            if (idx < digits.length) sb.append(grouping)
        }
        return sb.toString()
    }

    /**
     * Sanitizes user-typed or pasted text into canonical numeric representation (`digits` + single `.`).
     */
    fun sanitizeRawInput(input: String, numberFormat: String = "1,234.56"): String {
        val sep = separatorsFor(numberFormat)
        val normalized = if (sep.decimal == ',') {
            // If user typed a comma as decimal separator (e.g., "1.234,56" -> "1234.56")
            if (input.contains(',')) {
                input.replace(".", "").replace(" ", "").replace(',', '.')
            } else {
                input.replace(" ", "")
            }
        } else {
            input.replace(",", "").replace(" ", "")
        }

        val sb = StringBuilder()
        var dotSeen = false
        for (ch in normalized) {
            when {
                ch.isDigit() -> sb.append(ch)
                ch == '.' && !dotSeen -> {
                    dotSeen = true
                    if (sb.isEmpty()) sb.append('0')
                    sb.append('.')
                }
            }
        }
        val result = sb.toString()
        val parts = result.split(".", limit = 2)
        val intPart = parts[0].take(12)
        return if (parts.size == 2) {
            "$intPart.${parts[1].take(4)}"
        } else {
            intPart
        }
    }

    /**
     * Formats ISO `"yyyy-MM-dd"` to HTML-style `"17 Nov 2026"`.
     */
    fun formatRateDate(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(isoDate) ?: return isoDate
            SimpleDateFormat("d MMM yyyy", Locale.US).format(date)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun formatPercentDelta(delta: Double): String {
        val sign = if (delta >= 0.0) "+" else "-"
        return String.format(Locale.US, "%s%.1f%%", sign, abs(delta))
    }
}

/**
 * HTML-faithful `Last 30 days` chart card (`.card.ch`) using real Frankfurter historical points
 * and an honest unavailable state whenever historical data cannot be fetched.
 */
@Composable
internal fun CurrencyTrendChartCard(
    fromCode: String,
    toCode: String,
    seriesState: HistoricalSeriesState,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag("currency_chart_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$fromCode to $toCode",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
            when (seriesState) {
                is HistoricalSeriesState.Available -> {
                    val deltaColor = if (seriesState.changePercent >= 0.0) palette.green else palette.red
                    Text(
                        text = CurrencyFormatUtils.formatPercentDelta(seriesState.changePercent),
                        modifier = Modifier.testTag("currency_chart_delta"),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = deltaColor
                        )
                    )
                }
                is HistoricalSeriesState.Loading -> {
                    Text(
                        text = "Loading…",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                }
                is HistoricalSeriesState.Unavailable -> {
                    Text(
                        text = "Unavailable",
                        modifier = Modifier.testTag("currency_chart_unavailable_badge"),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                }
            }
        }

        when (seriesState) {
            is HistoricalSeriesState.Available -> {
                val strokeColor = if (seriesState.changePercent >= 0.0) palette.green else palette.red
                val progress = remember(seriesState.points) { Animatable(0f) }
                LaunchedEffect(seriesState.points) {
                    progress.snapTo(0f)
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 1000, easing = HtmlSpringEasing)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .testTag("currency_chart_canvas")
                ) {
                    val pts = seriesState.points
                    if (pts.size < 2) return@Canvas
                    val minVal = pts.minOf { it.rate }
                    val maxVal = pts.maxOf { it.rate }
                    val span = (maxVal - minVal).takeIf { it > 1e-12 } ?: (maxVal * 0.01).coerceAtLeast(0.0001)
                    val padMin = minVal - span * 0.12
                    val padMax = maxVal + span * 0.12
                    val range = (padMax - padMin).coerceAtLeast(1e-12)

                    val stepX = size.width / (pts.size - 1).coerceAtLeast(1)
                    val topPad = 8.dp.toPx()
                    val bottomPad = 10.dp.toPx()
                    val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    val offsets = pts.mapIndexed { index, pt ->
                        val x = index * stepX
                        val normY = ((pt.rate - padMin) / range).toFloat().coerceIn(0f, 1f)
                        val y = topPad + (1f - normY) * usableHeight
                        Offset(x, y)
                    }

                    val linePath = Path().apply {
                        moveTo(offsets.first().x, offsets.first().y)
                        for (i in 1 until offsets.size) {
                            lineTo(offsets[i].x, offsets[i].y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }

                    val revealWidth = size.width * progress.value
                    clipRect(right = revealWidth) {
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                0.0f to strokeColor.copy(alpha = 0.28f),
                                1.0f to strokeColor.copy(alpha = 0.0f)
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = strokeColor,
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val rangeLabel = buildString {
                    append(CurrencyFormatUtils.formatRateDate(seriesState.startDate))
                    append(" – ")
                    append(CurrencyFormatUtils.formatRateDate(seriesState.endDate))
                    append(" · Frankfurter reference rates")
                }
                Text(
                    text = rangeLabel,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }
            is HistoricalSeriesState.Loading -> {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.s2.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Loading 30-day reference history…",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                }
            }
            is HistoricalSeriesState.Unavailable -> {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = seriesState.reason,
                    modifier = Modifier.testTag("currency_chart_unavailable_text"),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }
        }
    }
}

/**
 * Floating translucent Dex Numeric Pad matching `.kp` in `DexCalc · Currency converter.html`.
 */
@Composable
internal fun BoxScope.CurrencyDexNumericPad(
    visible: Boolean,
    currencyCode: String,
    decimalLabel: String,
    palette: MoreSettingsPalette,
    onDigit: (String) -> Unit,
    onDecimal: () -> Unit,
    onDelete: () -> Unit,
    onPaste: () -> Unit,
    onConvert: () -> Unit,
    onCollapse: () -> Unit,
    onSwitchToStandardKeyboard: () -> Unit
) {
    if (visible) {
        BackHandler { onCollapse() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight * 1.25f).toInt() },
            animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> (fullHeight * 1.25f).toInt() },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(180)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(12f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(RoundedCornerShape(32.dp))
                .background(palette.sheetSurface)
                .border(
                    width = 1.dp,
                    color = palette.sheetBorder,
                    shape = RoundedCornerShape(32.dp)
                )
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { /* consume taps inside pad */ })
                }
                .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)
                .testTag("currency_dex_keypad")
        ) {
            // Header row (.kh)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCollapse)
                        .semantics { contentDescription = "Hide keypad" }
                        .testTag("currency_keypad_collapse"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.CHEV_DOWN,
                        tint = palette.mu,
                        size = 20.dp
                    )
                }

                Text(
                    text = "Amount in $currencyCode",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSwitchToStandardKeyboard)
                        .semantics { contentDescription = "Use standard keyboard" }
                        .testTag("currency_keypad_switch_keyboard"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.KEYBOARD,
                        tint = palette.mu,
                        size = 20.dp
                    )
                }
            }

            // 4-column key grid (.kg)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Row 1: 1, 2, 3, Del
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KeypadButton(
                        label = "1",
                        palette = palette,
                        testTag = "currency_key_1",
                        onClick = { onDigit("1") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadButton(
                        label = "2",
                        palette = palette,
                        testTag = "currency_key_2",
                        onClick = { onDigit("2") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadButton(
                        label = "3",
                        palette = palette,
                        testTag = "currency_key_3",
                        onClick = { onDigit("3") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadIconButton(
                        icon = HtmlIconName.DEL,
                        contentDescription = "Delete",
                        palette = palette,
                        testTag = "currency_key_del",
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 2: 4, 5, 6, Paste
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KeypadButton(
                        label = "4",
                        palette = palette,
                        testTag = "currency_key_4",
                        onClick = { onDigit("4") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadButton(
                        label = "5",
                        palette = palette,
                        testTag = "currency_key_5",
                        onClick = { onDigit("5") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadButton(
                        label = "6",
                        palette = palette,
                        testTag = "currency_key_6",
                        onClick = { onDigit("6") },
                        modifier = Modifier.weight(1f)
                    )
                    KeypadButton(
                        label = "Paste",
                        palette = palette,
                        isMeta = true,
                        testTag = "currency_key_paste",
                        onClick = onPaste,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Rows 3–4: left 3 columns ([7,8,9] + [., 0(span 2)]), right 1 column Convert (span 2 rows)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(3f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KeypadButton(
                                label = "7",
                                palette = palette,
                                testTag = "currency_key_7",
                                onClick = { onDigit("7") },
                                modifier = Modifier.weight(1f)
                            )
                            KeypadButton(
                                label = "8",
                                palette = palette,
                                testTag = "currency_key_8",
                                onClick = { onDigit("8") },
                                modifier = Modifier.weight(1f)
                            )
                            KeypadButton(
                                label = "9",
                                palette = palette,
                                testTag = "currency_key_9",
                                onClick = { onDigit("9") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KeypadButton(
                                label = decimalLabel,
                                palette = palette,
                                testTag = "currency_key_decimal",
                                onClick = onDecimal,
                                modifier = Modifier.weight(1f)
                            )
                            KeypadButton(
                                label = "0",
                                palette = palette,
                                testTag = "currency_key_0",
                                onClick = { onDigit("0") },
                                modifier = Modifier.weight(2f)
                            )
                        }
                    }

                    // Tall Convert button spanning 2 rows (54 + 8 + 54 = 116.dp)
                    val convertInteraction = remember { MutableInteractionSource() }
                    val isConvertPressed by convertInteraction.collectIsPressedAsState()
                    val convertScale by animateFloatAsState(
                        targetValue = if (isConvertPressed) 0.96f else 1f,
                        animationSpec = tween(110),
                        label = "keyConvertScale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(116.dp)
                            .graphicsLayer {
                                scaleX = convertScale
                                scaleY = convertScale
                            }
                            .clip(RoundedCornerShape(27.dp))
                            .background(palette.tx)
                            .clickable(
                                interactionSource = convertInteraction,
                                indication = null,
                                onClick = onConvert
                            )
                            .testTag("currency_key_convert"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Convert",
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.bg
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMeta: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "keyScale"
    )
    Box(
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(27.dp))
            .background(if (isMeta) palette.s3 else palette.s2)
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
                fontSize = if (isMeta) 14.sp else 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
    }
}

@Composable
private fun KeypadIconButton(
    icon: HtmlIconName,
    contentDescription: String,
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
        label = "keyIconScale"
    )
    Box(
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(27.dp))
            .background(palette.s3)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        HtmlIcon(
            name = icon,
            tint = palette.tx,
            size = 20.dp
        )
    }
}

/**
 * Floating translucent Currency Picker Bottom Sheet matching `.sheet` + `.sq` + `.opt`
 * in `DexCalc · Currency converter.html`, backed by a real [LazyColumn] over all ~154 currencies.
 */
@Composable
internal fun BoxScope.CurrencyPickerFloatingSheet(
    visible: Boolean,
    title: String,
    selectedCode: String,
    currencies: List<CurrencyInfo>,
    palette: MoreSettingsPalette,
    onSelect: (CurrencyInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember(visible) { mutableStateOf("") }

    if (visible) {
        BackHandler { onDismiss() }
    }

    val filtered = remember(searchQuery, currencies) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            currencies
        } else {
            currencies.filter {
                it.code.contains(q, ignoreCase = true) ||
                    it.name.contains(q, ignoreCase = true) ||
                    it.symbol.contains(q, ignoreCase = true)
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(260)),
        exit = fadeOut(animationSpec = tween(240)),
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
                .testTag("currency_picker_scrim")
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(220)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> (fullHeight * 1.2f).toInt() },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(200)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(21f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 10.dp)
                .fillMaxHeight(0.78f),
            verticalArrangement = Arrangement.Bottom
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(32.dp),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                    .clip(RoundedCornerShape(32.dp))
                    .background(palette.sheetSurface)
                    .border(
                        width = 1.dp,
                        color = palette.sheetBorder,
                        shape = RoundedCornerShape(32.dp)
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { /* consume taps inside sheet */ })
                    }
                    .padding(top = 20.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)
                    .testTag("currency_picker_sheet")
            ) {
                Text(
                    text = title,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = palette.tx
                    )
                )

                // Search bar (.sq)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.s1)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HtmlIcon(
                        name = HtmlIconName.SEARCH,
                        tint = palette.mu,
                        size = 20.dp
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search currency",
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 16.sp,
                                    color = palette.mu
                                )
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.tx
                            ),
                            cursorBrush = SolidColor(palette.green),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("currency_picker_search")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (filtered.isEmpty()) {
                    Text(
                        text = "No currency matches that search.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            color = palette.mu
                        )
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(filtered, key = { it.code }) { currency ->
                            val isSelected = currency.code.equals(selectedCode, ignoreCase = true)
                            CurrencyPickerOptionRow(
                                currency = currency,
                                isSelected = isSelected,
                                palette = palette,
                                onClick = { onSelect(currency) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyPickerOptionRow(
    currency: CurrencyInfo,
    isSelected: Boolean,
    palette: MoreSettingsPalette,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val rowBg = if (isPressed) palette.s2 else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("currency_option_${currency.code}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = currency.flagEmoji,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp),
            style = TextStyle(fontSize = 24.sp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = currency.code,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
            Text(
                text = currency.name,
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

/**
 * HTML-styled floating bottom sheet for saving a currency calculation into "My Calculations".
 */
@Composable
internal fun BoxScope.CurrencySaveCalculationSheet(
    visible: Boolean,
    defaultTitle: String,
    resultSummary: String,
    palette: MoreSettingsPalette,
    onConfirmSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var titleInput by remember(visible, defaultTitle) { mutableStateOf(defaultTitle) }

    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        HtmlSheetHeader(
            title = "Save calculation",
            subtitle = resultSummary,
            palette = palette
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(palette.s1)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (titleInput.isEmpty()) {
                Text(
                    text = "Calculation title",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        color = palette.mu
                    )
                )
            }
            BasicTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.tx
                ),
                cursorBrush = SolidColor(palette.green),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val finalTitle = titleInput.trim().ifEmpty { defaultTitle }
                        onConfirmSave(finalTitle)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("currency_save_title_input")
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HtmlActionButton(
                text = "Cancel",
                variant = HtmlButtonVariant.SECONDARY,
                palette = palette,
                onClick = onDismiss,
                testTag = "currency_save_cancel_button",
                modifier = Modifier.weight(1f)
            )
            HtmlActionButton(
                text = "Save",
                variant = HtmlButtonVariant.PRIMARY,
                palette = palette,
                onClick = {
                    val finalTitle = titleInput.trim().ifEmpty { defaultTitle }
                    onConfirmSave(finalTitle)
                },
                testTag = "currency_save_confirm_button",
                modifier = Modifier.weight(1f)
            )
        }
    }
}
