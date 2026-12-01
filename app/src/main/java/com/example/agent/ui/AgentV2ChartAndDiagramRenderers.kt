package com.example.agent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.agent.model.AgentChartDateRange
import com.example.agent.model.AgentChartPoint
import com.example.agent.model.AgentChartSeries
import com.example.agent.model.AgentChartSpec
import com.example.agent.model.AgentDiagramData
import com.example.agent.model.AgentDiagramEdge
import com.example.agent.model.AgentDiagramGroup
import com.example.agent.model.AgentDiagramNode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================================
// 1. V2 Chart Renderer & Local Statistics Calculator
// ============================================================================

/**
 * Locally calculated statistics from the visible chart dataset.
 * Never populated from AI-fabricated summary strings.
 */
data class LocalChartStatistics(
    val high: Double,
    val low: Double,
    val average: Double,
    val changePercent: Double,
    val startValue: Double,
    val latestValue: Double
)

/**
 * Deterministically computes High, Low, Average, and percentage Change from [points].
 */
fun computeLocalChartStatistics(points: List<AgentChartPoint>): LocalChartStatistics {
    val valid = points.filter { it.value.isFinite() }
    if (valid.isEmpty()) {
        return LocalChartStatistics(
            high = 0.0,
            low = 0.0,
            average = 0.0,
            changePercent = 0.0,
            startValue = 0.0,
            latestValue = 0.0
        )
    }
    val high = valid.maxOf { it.value }
    val low = valid.minOf { it.value }
    val average = valid.sumOf { it.value } / valid.size.toDouble()
    val start = valid.first().value
    val latest = valid.last().value
    val changePct = if (abs(start) > 1e-9) {
        ((latest - start) / abs(start)) * 100.0
    } else {
        0.0
    }
    return LocalChartStatistics(
        high = high,
        low = low,
        average = average,
        changePercent = changePct,
        startValue = start,
        latestValue = latest
    )
}

/**
 * Formats a numeric chart value with optional prefix and suffix (`$88k`, `$1,250`, `42.5%`).
 */
fun formatChartDisplayValue(
    value: Double,
    prefix: String? = null,
    suffix: String? = null,
    compactLargeNumbers: Boolean = false
): String {
    if (!value.isFinite()) return "${prefix.orEmpty()}0${suffix.orEmpty()}"
    val p = prefix.orEmpty()
    val s = suffix.orEmpty()
    val absVal = abs(value)
    val sign = if (value < 0) "-" else ""
    val formattedCore = when {
        compactLargeNumbers && absVal >= 1_000_000.0 -> {
            val m = absVal / 1_000_000.0
            if (m % 1.0 == 0.0) String.format(Locale.US, "%.0fM", m)
            else String.format(Locale.US, "%.1fM", m)
        }
        compactLargeNumbers && absVal >= 10_000.0 -> {
            val k = absVal / 1_000.0
            if (k % 1.0 == 0.0) String.format(Locale.US, "%.0fk", k)
            else String.format(Locale.US, "%.1fk", k)
        }
        absVal % 1.0 == 0.0 -> String.format(Locale.US, "%,.0f", absVal)
        else -> String.format(Locale.US, "%,.2f", absVal).trimEnd('0').trimEnd('.')
    }
    return "$sign$p$formattedCore$s"
}

/**
 * Formats a signed percentage change string (`+110%`, `-12%`, `0%`).
 */
fun formatSignedPercentChange(changePercent: Double): String {
    if (!changePercent.isFinite()) return "0%"
    val rounded = changePercent.roundToInt()
    return when {
        rounded > 0 -> "+$rounded%"
        rounded < 0 -> "$rounded%"
        else -> "0%"
    }
}

/**
 * V2 Enhanced Chart Renderer supporting `line`, `bar`, `scatter`, `area`, and `donut`
 * with touch/drag point inspection, smooth/straight/stepped line interpolation, date-range controls,
 * locally calculated High/Low/Average/Change statistics, and optional temporary inline data editing.
 */
@Composable
fun AgentV2ChartBlock(
    blockId: String,
    title: String?,
    description: String?,
    badgeText: String? = null,
    chart: AgentChartSpec
) {
    val baseResolvedSeries = remember(chart) {
        chart.series.map { s -> s to s.resolvedPoints(chart.xLabels) }
            .filter { pair -> pair.second.any { it.value.isFinite() } }
    }
    val primaryBasePair = baseResolvedSeries.firstOrNull() ?: return
    val primaryBaseSeries = primaryBasePair.first
    val basePrimaryPoints = primaryBasePair.second.filter { it.value.isFinite() }
    if (basePrimaryPoints.isEmpty()) return

    // Temporary in-memory editable overrides for primary series points (never modifies saved records)
    val editedPointOverrides = remember(blockId, chart) { mutableStateMapOf<Int, Double>() }
    val editDraftTextMap = remember(blockId, chart) { mutableStateMapOf<Int, String>() }
    var isEditingData by remember(blockId) { mutableStateOf(false) }

    // Date range options: use explicit spec dateRanges when showRangeSelector is true (no auto-generated pills when omitted)
    val availableRanges = remember(chart, basePrimaryPoints.size) {
        if (!chart.isRangeSelectorVisible) {
            emptyList()
        } else {
            chart.effectiveDateRanges
        }
    }

    var selectedRangeId by remember(blockId, availableRanges) {
        val defaultId = chart.defaultDateRange
            ?: chart.interaction?.defaultRange
            ?: availableRanges.lastOrNull()?.effectiveId
            ?: "ALL"
        mutableStateOf(defaultId)
    }

    val activePointCount = remember(selectedRangeId, availableRanges, basePrimaryPoints.size) {
        val matched = availableRanges.firstOrNull {
            it.effectiveId.equals(selectedRangeId, ignoreCase = true) ||
                it.effectiveLabel.equals(selectedRangeId, ignoreCase = true)
        }
        (matched?.effectivePointCount ?: basePrimaryPoints.size).coerceIn(1, basePrimaryPoints.size)
    }

    // Apply temporary edits and slice by selected date range
    val resolvedSeries: List<Pair<AgentChartSeries, List<AgentChartPoint>>> =
        baseResolvedSeries.mapIndexed { sIdx, (seriesObj, rawPts) ->
            val withEdits = if (sIdx == 0) {
                rawPts.mapIndexed { idx, pt ->
                    val overrideVal = editedPointOverrides[idx]
                    if (overrideVal != null && overrideVal.isFinite()) pt.copy(value = overrideVal) else pt
                }
            } else {
                rawPts
            }
            val startIdx = (withEdits.size - activePointCount).coerceAtLeast(0)
            seriesObj to withEdits.subList(startIdx, withEdits.size)
        }

    val points = resolvedSeries.first().second
    if (points.isEmpty()) return

    var inspectedIndex by remember(blockId, selectedRangeId, points.size) {
        mutableStateOf<Int?>(null)
    }

    val stats = remember(points) { computeLocalChartStatistics(points) }
    val activePointIndex = (inspectedIndex ?: points.lastIndex).coerceIn(0, points.lastIndex)
    val activePoint = points[activePointIndex]

    val activeComparisonPct = remember(activePoint, stats.startValue) {
        if (abs(stats.startValue) > 1e-9) {
            ((activePoint.value - stats.startValue) / abs(stats.startValue)) * 100.0
        } else {
            0.0
        }
    }

    val drawProgress = remember(blockId) { Animatable(0f) }
    LaunchedEffect(blockId) {
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
        )
    }

    val seriesPalette = listOf(
        AgentColors.Positive,
        Color(0xFF4DA3FF),
        AgentColors.Warning,
        Color(0xFFA78BFA)
    )

    val valuePrefix = chart.valuePrefix ?: if (chart.currencyCode == "USD") "$" else ""
    val valueSuffix = chart.valueSuffix.orEmpty()
    val chartType = chart.effectiveChartType

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_chart_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row: Title + Sample Badge, Headline Value + Delta Pill, and Takeaway / Inspection Caption
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val baseTitle = title ?: primaryBaseSeries.effectiveLabel.ifBlank { "Chart" }
                val headerLabel = if (chart.isSample && !baseTitle.contains("sample", ignoreCase = true) && badgeText == null) {
                    "$baseTitle · sample"
                } else {
                    baseTitle
                }
                Text(
                    text = headerLabel,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )

                val headlineDisplay = if (inspectedIndex != null || editedPointOverrides.isNotEmpty() || selectedRangeId != availableRanges.lastOrNull()?.effectiveId) {
                    formatChartDisplayValue(activePoint.value, valuePrefix, valueSuffix)
                } else {
                    chart.headline?.takeIf { it.isNotBlank() }
                        ?: formatChartDisplayValue(activePoint.value, valuePrefix, valueSuffix)
                }

                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = headlineDisplay,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        color = AgentColors.Text,
                        modifier = Modifier.testTag("agent_chart_headline_$blockId")
                    )

                    if (points.size > 1 && chartType != "donut") {
                        val deltaStr = "${formatSignedPercentChange(activeComparisonPct)} vs start"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AgentColors.Surface2)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("agent_chart_delta_badge_$blockId")
                        ) {
                            Text(
                                text = deltaStr,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AgentColors.Muted
                            )
                        }
                    }
                }

                val takeawayLine = when {
                    inspectedIndex != null -> "${activePoint.label} · inspecting (${formatChartDisplayValue(activePoint.value, valuePrefix, valueSuffix)})"
                    !description.isNullOrBlank() -> description
                    !chart.takeaway.isNullOrBlank() -> chart.takeaway
                    chart.isInspectable && chartType != "donut" -> "${activePoint.label} · latest. Drag on the chart to inspect"
                    else -> null
                }
                if (!takeawayLine.isNullOrBlank()) {
                    Text(
                        text = takeawayLine,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = AgentColors.Muted,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .testTag("agent_chart_takeaway_$blockId")
                    )
                }
            }

            val pill = badgeText ?: if (chart.isSample) "Sample" else null
            if (!pill.isNullOrBlank()) {
                AgentPillBadge(text = pill)
            }
        }

        // Multi-series Legend + Optional Axis Labels
        if ((chart.legendVisible || resolvedSeries.size > 1) && resolvedSeries.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.testTag("agent_chart_legend_$blockId")
            ) {
                resolvedSeries.forEachIndexed { idx, (s, _) ->
                    val sColor = seriesPalette[idx % seriesPalette.size]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(sColor)
                        )
                        Text(
                            text = s.effectiveLabel.ifBlank { "Series ${idx + 1}" },
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.SubtleText
                        )
                    }
                }
            }
        }

        val allPoints = resolvedSeries.flatMap { it.second }
        val rawMin = allPoints.minOfOrNull { it.value } ?: 0.0
        val rawMax = allPoints.maxOfOrNull { it.value } ?: 1.0
        val spread = (rawMax - rawMin).coerceAtLeast(1.0)
        val minVal = if (chartType == "bar") rawMin.coerceAtMost(0.0) else (rawMin - spread * 0.14)
        val maxVal = (rawMax + spread * 0.14).coerceAtLeast(minVal + 1.0)

        when (chartType) {
            "donut" -> {
                val total = points.sumOf { it.value.coerceAtLeast(0.0) }.coerceAtLeast(1.0)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .testTag("agent_chart_canvas_donut_$blockId"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Canvas(modifier = Modifier.size(116.dp)) {
                        val strokeWidth = 18.dp.toPx()
                        var startAngle = -90f
                        points.forEachIndexed { idx, pt ->
                            val sweep = ((pt.value.coerceAtLeast(0.0) / total) * 360.0 * drawProgress.value).toFloat()
                            drawArc(
                                color = seriesPalette[idx % seriesPalette.size],
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                            )
                            startAngle += sweep
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        points.forEachIndexed { idx, pt ->
                            val c = seriesPalette[idx % seriesPalette.size]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { inspectedIndex = idx },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                    )
                                    Text(
                                        text = pt.label,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 12.sp,
                                        color = AgentColors.SubtleText
                                    )
                                }
                                Text(
                                    text = formatChartDisplayValue(pt.value, valuePrefix, valueSuffix),
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.Text
                                )
                            }
                        }
                    }
                }
            }

            "bar" -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(144.dp)
                            .testTag("agent_chart_canvas_bar_$blockId")
                            .pointerInput(points.size, chart.isInspectable) {
                                if (!chart.isInspectable) return@pointerInput
                                detectTapGestures { offset ->
                                    if (size.width > 0 && points.isNotEmpty()) {
                                        val idx = ((offset.x / size.width.toFloat()) * points.size)
                                            .toInt()
                                            .coerceIn(0, points.lastIndex)
                                        inspectedIndex = idx
                                    }
                                }
                            }
                            .pointerInput(points.size, chart.isInspectable) {
                                if (!chart.isInspectable) return@pointerInput
                                detectDragGestures(
                                    onDragEnd = { inspectedIndex = null },
                                    onDragCancel = { inspectedIndex = null }
                                ) { change, _ ->
                                    change.consume()
                                    if (size.width > 0 && points.isNotEmpty()) {
                                        val idx = ((change.position.x / size.width.toFloat()) * points.size)
                                            .toInt()
                                            .coerceIn(0, points.lastIndex)
                                        inspectedIndex = idx
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val topPad = 10.dp.toPx()
                        val bottomPad = 6.dp.toPx()
                        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
                        drawHorizontalGridLines(topPad, usableH, w)

                        val groupCount = points.size.coerceAtLeast(1)
                        val seriesCount = resolvedSeries.size.coerceAtLeast(1)
                        val slotWidth = w / groupCount.toFloat()
                        val totalClusterWidth = (slotWidth * 0.68f).coerceIn(10.dp.toPx(), 48.dp.toPx())
                        val singleBarWidth = (totalClusterWidth / seriesCount.toFloat()).coerceAtLeast(4.dp.toPx())

                        resolvedSeries.forEachIndexed { sIdx, (_, sPoints) ->
                            val sColor = seriesPalette[sIdx % seriesPalette.size]
                            sPoints.forEachIndexed { idx, pt ->
                                val norm = ((pt.value - minVal) / (maxVal - minVal)).toFloat().coerceIn(0.05f, 1f)
                                val barH = usableH * norm * drawProgress.value
                                val clusterLeft = idx * slotWidth + (slotWidth - totalClusterWidth) / 2f
                                val left = clusterLeft + sIdx * singleBarWidth
                                val top = topPad + (usableH - barH)
                                val isSelected = inspectedIndex == idx
                                drawRoundRect(
                                    color = if (isSelected && sIdx == 0) AgentColors.Text else sColor,
                                    topLeft = Offset(left, top),
                                    size = Size((singleBarWidth - 2.dp.toPx()).coerceAtLeast(3.dp.toPx()), barH),
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                )
                            }
                        }
                    }

                    ChartYAxisTicksColumn(
                        minVal = minVal,
                        maxVal = maxVal,
                        valuePrefix = valuePrefix,
                        valueSuffix = valueSuffix
                    )
                }
            }

            "scatter" -> {
                val xMin = allPoints.mapIndexed { i, p -> p.xValue ?: p.secondaryValue ?: i.toDouble() }.minOrNull() ?: 0.0
                val xMax = (allPoints.mapIndexed { i, p -> p.xValue ?: p.secondaryValue ?: i.toDouble() }.maxOrNull() ?: 1.0)
                    .coerceAtLeast(xMin + 1.0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(144.dp)
                            .testTag("agent_chart_canvas_scatter_$blockId")
                            .pointerInput(points.size, chart.isInspectable) {
                                if (!chart.isInspectable) return@pointerInput
                                detectTapGestures { offset ->
                                    if (size.width > 0 && points.isNotEmpty()) {
                                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val idx = (ratio * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                                        inspectedIndex = idx
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val padX = 12.dp.toPx()
                        val topPad = 12.dp.toPx()
                        val bottomPad = 10.dp.toPx()
                        val usableW = (w - padX * 2f).coerceAtLeast(1f)
                        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
                        drawHorizontalGridLines(topPad, usableH, w)

                        resolvedSeries.forEachIndexed { sIdx, (_, sPoints) ->
                            val sColor = seriesPalette[sIdx % seriesPalette.size]
                            sPoints.forEachIndexed { pIdx, pt ->
                                val rawX = pt.xValue ?: pt.secondaryValue ?: pIdx.toDouble()
                                val normX = ((rawX - xMin) / (xMax - xMin)).toFloat().coerceIn(0f, 1f)
                                val normY = ((pt.value - minVal) / (maxVal - minVal)).toFloat().coerceIn(0f, 1f)
                                val cx = padX + usableW * normX
                                val cy = topPad + usableH * (1f - normY)
                                val isHighlighted = (inspectedIndex ?: sPoints.lastIndex) == pIdx && sIdx == 0
                                drawCircle(
                                    color = sColor.copy(alpha = 0.28f * drawProgress.value),
                                    radius = if (isHighlighted) 9.dp.toPx() else 7.dp.toPx(),
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = if (isHighlighted) Color.White else sColor,
                                    radius = (4.5.dp.toPx() * drawProgress.value).coerceAtLeast(2f),
                                    center = Offset(cx, cy)
                                )
                            }
                        }
                    }

                    ChartYAxisTicksColumn(
                        minVal = minVal,
                        maxVal = maxVal,
                        valuePrefix = valuePrefix,
                        valueSuffix = valueSuffix
                    )
                }
            }

            else -> {
                // "line" or "area" with smooth cubic Bezier / straight / stepped interpolation, right Y-axis labels, and touch/drag inspection
                val showAreaFill = chart.showAreaFill
                    ?: chart.interaction?.showAreaFill
                    ?: (chartType == "area" || resolvedSeries.size == 1)
                val showPoints = chart.showPoints ?: chart.interaction?.showPoints ?: false
                val lineStyleMode = chart.effectiveLineStyle

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(148.dp)
                            .testTag("agent_chart_canvas_line_$blockId")
                            .pointerInput(points.size, chart.isInspectable) {
                                if (!chart.isInspectable) return@pointerInput
                                detectTapGestures { offset ->
                                    if (size.width > 0 && points.isNotEmpty()) {
                                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val idx = (ratio * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                                        inspectedIndex = if (inspectedIndex == idx) null else idx
                                    }
                                }
                            }
                            .pointerInput(points.size, chart.isInspectable) {
                                if (!chart.isInspectable) return@pointerInput
                                detectDragGestures(
                                    onDragEnd = { inspectedIndex = null },
                                    onDragCancel = { inspectedIndex = null }
                                ) { change, _ ->
                                    change.consume()
                                    if (size.width > 0 && points.isNotEmpty()) {
                                        val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val idx = (ratio * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                                        inspectedIndex = idx
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val padX = 10.dp.toPx()
                        val topPad = 12.dp.toPx()
                        val bottomPad = 10.dp.toPx()
                        val usableW = (w - padX * 2f).coerceAtLeast(1f)
                        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                        drawHorizontalGridLines(topPad, usableH, w)

                        resolvedSeries.forEachIndexed { sIdx, (sObj, sPoints) ->
                            if (sPoints.isEmpty()) return@forEachIndexed
                            val sColor = seriesPalette[sIdx % seriesPalette.size]
                            val seriesLineStyle = sObj.lineStyle?.lowercase() ?: lineStyleMode
                            val offsets = if (sPoints.size == 1) {
                                listOf(
                                    Offset(padX, topPad + usableH * 0.5f),
                                    Offset(w - padX, topPad + usableH * 0.5f)
                                )
                            } else {
                                sPoints.mapIndexed { idx, pt ->
                                    val x = padX + (idx.toFloat() / (sPoints.size - 1).toFloat()) * usableW
                                    val normalized = ((pt.value - minVal) / (maxVal - minVal)).toFloat().coerceIn(0f, 1f)
                                    val y = topPad + usableH * (1f - normalized)
                                    Offset(x, y)
                                }
                            }

                            val strokePath = buildSeriesLinePath(offsets, seriesLineStyle)

                            clipRect(right = w * drawProgress.value) {
                                if (showAreaFill && sIdx == 0) {
                                    val fillPath = Path().apply {
                                        addPath(strokePath)
                                        lineTo(offsets.last().x, topPad + usableH)
                                        lineTo(offsets.first().x, topPad + usableH)
                                        close()
                                    }
                                    drawPath(
                                        path = fillPath,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                sColor.copy(alpha = 0.28f),
                                                sColor.copy(alpha = 0.0f)
                                            ),
                                            startY = topPad,
                                            endY = topPad + usableH
                                        )
                                    )
                                }
                                drawPath(
                                    path = strokePath,
                                    color = sColor,
                                    style = Stroke(
                                        width = 2.6.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }

                            if (showPoints && drawProgress.value > 0.85f) {
                                offsets.forEach { ptOffset ->
                                    drawCircle(
                                        color = sColor,
                                        radius = 3.dp.toPx(),
                                        center = ptOffset
                                    )
                                }
                            }

                            if (sIdx == 0 && drawProgress.value > 0.85f) {
                                val highlightIdx = (inspectedIndex ?: offsets.lastIndex).coerceIn(0, offsets.lastIndex)
                                val highlightPt = offsets[highlightIdx]

                                // Vertical dashed inspection line
                                if (inspectedIndex != null) {
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.35f),
                                        start = Offset(highlightPt.x, topPad),
                                        end = Offset(highlightPt.x, topPad + usableH),
                                        strokeWidth = 1.2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                                    )
                                }

                                drawCircle(
                                    color = sColor.copy(alpha = 0.32f),
                                    radius = 8.dp.toPx(),
                                    center = highlightPt
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 5.dp.toPx(),
                                    center = highlightPt
                                )
                            }
                        }
                    }

                    ChartYAxisTicksColumn(
                        minVal = minVal,
                        maxVal = maxVal,
                        valuePrefix = valuePrefix,
                        valueSuffix = valueSuffix
                    )
                }
            }
        }

        // Bottom X-Axis Labels Row
        if (chartType != "donut" && points.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 42.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val labelsToShow = when {
                    points.size <= 6 -> points.map { it.label }
                    points.size >= 10 -> points.filterIndexed { idx, _ -> idx % 2 == 0 }.map { it.label }
                    else -> listOf(points.first().label, points[points.size / 2].label, points.last().label)
                }
                labelsToShow.forEach { lbl ->
                    Text(
                        text = lbl,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        color = AgentColors.Muted
                    )
                }
            }
        }

        // Optional Axis Titles
        if (!chart.xAxisLabel.isNullOrBlank() || !chart.yAxisLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (!chart.xAxisLabel.isNullOrBlank()) {
                    val xTitle = if (!chart.xUnit.isNullOrBlank()) "${chart.xAxisLabel} (${chart.xUnit})" else chart.xAxisLabel
                    Text(
                        text = xTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        color = AgentColors.Muted
                    )
                }
                if (!chart.yAxisLabel.isNullOrBlank()) {
                    val yTitle = if (!chart.yUnit.isNullOrBlank()) "${chart.yAxisLabel} (${chart.yUnit})" else chart.yAxisLabel
                    Text(
                        text = yTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        color = AgentColors.Muted
                    )
                }
            }
        }

        // Date Range Selector Pills & "Edit data" Toggle Row
        if (availableRanges.isNotEmpty() || chart.isDataEditingAllowed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    availableRanges.forEach { range ->
                        val rId = range.effectiveId
                        val isSelected = rId.equals(selectedRangeId, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isSelected) AgentColors.Text else AgentColors.Surface2)
                                .testTag("agent_chart_range_${blockId}_$rId")
                                .clickable {
                                    selectedRangeId = rId
                                    inspectedIndex = null
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = range.effectiveLabel,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) AgentColors.InvertedText else AgentColors.Text
                            )
                        }
                    }
                }

                if (chart.isDataEditingAllowed) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isEditingData) AgentColors.Text else AgentColors.Surface2)
                            .testTag("agent_chart_edit_toggle_$blockId")
                            .clickable { isEditingData = !isEditingData }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isEditingData) "Done" else "Edit data",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isEditingData) AgentColors.InvertedText else AgentColors.Text
                        )
                    }
                }
            }
        }

        // Locally Computed Statistics Row (High, Low, Average, Change)
        if (chart.isStatisticsVisible && points.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_chart_stats_row_$blockId"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChartStatTile(
                    label = "High",
                    value = formatChartDisplayValue(stats.high, valuePrefix, valueSuffix),
                    testTag = "agent_chart_stat_high_$blockId",
                    modifier = Modifier.weight(1f)
                )
                ChartStatTile(
                    label = "Low",
                    value = formatChartDisplayValue(stats.low, valuePrefix, valueSuffix),
                    testTag = "agent_chart_stat_low_$blockId",
                    modifier = Modifier.weight(1f)
                )
                val allWholeNumbers = points.all { it.value % 1.0 == 0.0 }
                val displayAverage = if (allWholeNumbers) stats.average.roundToInt().toDouble() else stats.average
                ChartStatTile(
                    label = "Average",
                    value = formatChartDisplayValue(displayAverage, valuePrefix, valueSuffix),
                    testTag = "agent_chart_stat_average_$blockId",
                    modifier = Modifier.weight(1f)
                )
                ChartStatTile(
                    label = "Change",
                    value = formatSignedPercentChange(stats.changePercent),
                    testTag = "agent_chart_stat_change_$blockId",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Temporary Inline Data Editing Grid (3 columns, shown only when allowDataEditing && isEditingData)
        if (chart.isDataEditingAllowed && isEditingData) {
            val editRows = basePrimaryPoints.mapIndexed { idx, pt -> idx to pt }.chunked(3)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("agent_chart_edit_grid_$blockId"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                editRows.forEach { rowEntries ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowEntries.forEach { (pointIdx, origPt) ->
                            val currentNumeric = editedPointOverrides[pointIdx] ?: origPt.value
                            val currentText = editDraftTextMap[pointIdx] ?: if (currentNumeric % 1.0 == 0.0) {
                                currentNumeric.toLong().toString()
                            } else {
                                currentNumeric.toString()
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AgentColors.Surface2)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = origPt.label,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 11.sp,
                                    color = AgentColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                BasicTextField(
                                    value = currentText,
                                    onValueChange = { rawInput ->
                                        editDraftTextMap[pointIdx] = rawInput
                                        val parsed = rawInput.trim().replace(",", "").toDoubleOrNull()
                                        if (parsed != null && parsed.isFinite()) {
                                            editedPointOverrides[pointIdx] = parsed
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AgentColors.Text
                                    ),
                                    cursorBrush = SolidColor(AgentColors.Positive),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("agent_chart_edit_cell_${blockId}_$pointIdx")
                                )
                            }
                        }
                        repeat(3 - rowEntries.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartStatTile(
    label: String,
    value: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AgentColors.Surface2)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 11.sp,
            color = AgentColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = AgentColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChartYAxisTicksColumn(
    minVal: Double,
    maxVal: Double,
    valuePrefix: String,
    valueSuffix: String
) {
    val ticks = remember(minVal, maxVal) {
        listOf(
            maxVal,
            minVal + (maxVal - minVal) * 0.66,
            minVal + (maxVal - minVal) * 0.33,
            minVal
        )
    }
    Column(
        modifier = Modifier
            .height(144.dp)
            .padding(start = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End
    ) {
        ticks.forEach { t ->
            Text(
                text = formatChartDisplayValue(t, valuePrefix, valueSuffix, compactLargeNumbers = true),
                fontFamily = AgentInterFontFamily,
                fontSize = 10.sp,
                color = AgentColors.Muted,
                maxLines = 1
            )
        }
    }
}

private fun DrawScope.drawHorizontalGridLines(
    topPad: Float,
    usableH: Float,
    width: Float
) {
    val gridColor = Color(0xFF262628)
    for (i in 0..3) {
        val y = topPad + usableH * (i / 3f)
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(width, y),
            strokeWidth = 1.dp.toPx()
        )
    }
}

private fun buildSeriesLinePath(offsets: List<Offset>, lineStyle: String): Path {
    val path = Path()
    if (offsets.isEmpty()) return path
    path.moveTo(offsets.first().x, offsets.first().y)
    if (offsets.size == 1) return path

    when (lineStyle) {
        "straight" -> {
            for (i in 1 until offsets.size) {
                path.lineTo(offsets[i].x, offsets[i].y)
            }
        }
        "stepped" -> {
            for (i in 0 until offsets.size - 1) {
                val curr = offsets[i]
                val next = offsets[i + 1]
                val midX = (curr.x + next.x) * 0.5f
                path.lineTo(midX, curr.y)
                path.lineTo(midX, next.y)
                path.lineTo(next.x, next.y)
            }
        }
        else -> {
            // Smooth cubic Bezier curve
            for (i in 0 until offsets.size - 1) {
                val curr = offsets[i]
                val next = offsets[i + 1]
                val controlDx = (next.x - curr.x) * 0.42f
                path.cubicTo(
                    curr.x + controlDx,
                    curr.y,
                    next.x - controlDx,
                    next.y,
                    next.x,
                    next.y
                )
            }
        }
    }
    return path
}

// ============================================================================
// 2. V2 Layered Diagram Layout Engine & Interactive Canvas Sheet
// ============================================================================

/**
 * Computed position and dimension for a single node in the layered diagram canvas.
 */
data class PositionedDiagramNode(
    val node: AgentDiagramNode,
    val layerIndex: Int,
    val rowIndexInLayer: Int,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val groupTitle: String?
)

/**
 * Computed group/column header in the layered diagram canvas.
 */
data class PositionedDiagramGroupHeader(
    val id: String,
    val label: String,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float
)

/**
 * Complete layout of an [AgentDiagramData] graph in dp coordinates.
 */
data class ComputedDiagramLayout(
    val nodes: List<PositionedDiagramNode>,
    val nodeById: Map<String, PositionedDiagramNode>,
    val groupHeaders: List<PositionedDiagramGroupHeader>,
    val canvasWidthDp: Float,
    val canvasHeightDp: Float,
    val isVertical: Boolean,
    val layerCount: Int
)

/**
 * Real layered graph layout engine (Sugiyama / topological BFS rank assignment + barycenter ordering).
 * - Preserves explicit `(x, y)` coordinates when provided by the backend.
 * - Automatically computes clean multi-column / multi-row coordinates when `x` or `y` is null,
 *   never collapsing a 15-node architecture diagram into a single tiny row of boxes.
 * - Supports both `horizontal` (left-to-right stages) and `vertical` (top-to-bottom stages) layouts.
 */
fun computeLayeredDiagramLayout(diagram: AgentDiagramData): ComputedDiagramLayout {
    val rawNodes = diagram.nodes
    if (rawNodes.isEmpty()) {
        return ComputedDiagramLayout(
            nodes = emptyList(),
            nodeById = emptyMap(),
            groupHeaders = emptyList(),
            canvasWidthDp = 360f,
            canvasHeightDp = 220f,
            isVertical = diagram.isVerticalLayout,
            layerCount = 0
        )
    }

    val isVert = diagram.isVerticalLayout
    val nodeWidthDp = 128f
    val nodeHeightDp = 42f
    val colSpacingDp = if (isVert) 156f else 172f
    val rowSpacingDp = if (isVert) 84f else 58f
    val padLeftDp = 24f
    val padTopDp = if (diagram.groups.isNotEmpty() || rawNodes.any { it.effectiveGroup != null }) 48f else 24f

    // 1. Check if all nodes already have explicit x & y coordinates
    val allHaveExplicitXY = rawNodes.all { it.x != null && it.y != null && it.x.isFinite() && it.y.isFinite() }
    if (allHaveExplicitXY) {
        val minX = rawNodes.minOf { it.x ?: 0.0 }.toFloat()
        val minY = rawNodes.minOf { it.y ?: 0.0 }.toFloat()
        val maxX = rawNodes.maxOf { it.x ?: 0.0 }.toFloat()
        val maxY = rawNodes.maxOf { it.y ?: 0.0 }.toFloat()
        // If coordinates are normalized (0..1 or 0..10), scale them to dp; otherwise use them directly as dp
        val scaleX = if (maxX - minX <= 12f) colSpacingDp else 1f
        val scaleY = if (maxY - minY <= 12f) rowSpacingDp else 1f

        val positioned = rawNodes.mapIndexed { idx, n ->
            val nx = padLeftDp + ((n.x!!.toFloat() - minX) * scaleX)
            val ny = padTopDp + ((n.y!!.toFloat() - minY) * scaleY)
            PositionedDiagramNode(
                node = n,
                layerIndex = n.column ?: 0,
                rowIndexInLayer = n.row ?: idx,
                xDp = nx,
                yDp = ny,
                widthDp = nodeWidthDp,
                heightDp = nodeHeightDp,
                groupTitle = n.effectiveGroup
            )
        }
        val byId = positioned.associateBy { it.node.id }
        val totalW = (positioned.maxOfOrNull { it.xDp + it.widthDp } ?: 360f) + padLeftDp
        val totalH = (positioned.maxOfOrNull { it.yDp + it.heightDp } ?: 220f) + 24f
        return ComputedDiagramLayout(
            nodes = positioned,
            nodeById = byId,
            groupHeaders = emptyList(),
            canvasWidthDp = totalW.coerceAtLeast(360f),
            canvasHeightDp = totalH.coerceAtLeast(200f),
            isVertical = isVert,
            layerCount = positioned.map { it.xDp }.distinct().size.coerceAtLeast(1)
        )
    }

    // 2. Assign layer (rank) index for each node from groups, explicit column, or topological BFS
    val orderedGroups: List<AgentDiagramGroup> = if (diagram.groups.isNotEmpty()) {
        diagram.groups.sortedBy { it.order ?: Int.MAX_VALUE }
    } else {
        rawNodes.mapNotNull { it.effectiveGroup }
            .distinct()
            .mapIndexed { idx, g -> AgentDiagramGroup(id = g, label = g, order = idx) }
    }
    val groupRankMap: Map<String, Int> = orderedGroups.mapIndexed { idx, g ->
        g.id.lowercase() to idx
    }.toMap() + orderedGroups.mapIndexed { idx, g ->
        g.effectiveLabel.lowercase() to idx
    }.toMap()

    val rankById = mutableMapOf<String, Int>()
    val incomingMap = mutableMapOf<String, MutableList<String>>()
    val outgoingMap = mutableMapOf<String, MutableList<String>>()
    rawNodes.forEach { n ->
        incomingMap[n.id] = mutableListOf()
        outgoingMap[n.id] = mutableListOf()
    }
    diagram.edges.forEach { e ->
        if (e.from in outgoingMap && e.to in incomingMap && e.from != e.to) {
            outgoingMap[e.from]?.add(e.to)
            incomingMap[e.to]?.add(e.from)
        }
    }

    rawNodes.forEach { n ->
        val explicitCol = n.column
        val groupKey = n.effectiveGroup?.lowercase()
        val gRank = if (groupKey != null) groupRankMap[groupKey] else null
        if (explicitCol != null && explicitCol >= 0) {
            rankById[n.id] = explicitCol
        } else if (gRank != null) {
            rankById[n.id] = gRank
        }
    }

    // Topological longest-path rank assignment for any unranked nodes
    if (rankById.size < rawNodes.size) {
        if (diagram.edges.isEmpty()) {
            // No edges and no groups: distribute into balanced columns (max 4 per column when > 5 nodes)
            val perLayer = if (rawNodes.size <= 5) 1 else 3
            rawNodes.forEachIndexed { idx, n ->
                rankById.putIfAbsent(n.id, idx / perLayer)
            }
        } else {
            val roots = rawNodes.filter { incomingMap[it.id].isNullOrEmpty() }
                .ifEmpty { listOf(rawNodes.first()) }
            val queue = ArrayDeque<String>()
            roots.forEach { r ->
                rankById.putIfAbsent(r.id, 0)
                queue.add(r.id)
            }
            var visits = 0
            val maxVisits = rawNodes.size * (diagram.edges.size + 2)
            while (queue.isNotEmpty() && visits < maxVisits) {
                visits++
                val currId = queue.removeFirst()
                val currRank = rankById[currId] ?: 0
                outgoingMap[currId].orEmpty().forEach { nextId ->
                    val nextNode = rawNodes.firstOrNull { it.id == nextId }
                    val fixedGroupRank = nextNode?.effectiveGroup?.lowercase()?.let { groupRankMap[it] }
                    val targetRank = fixedGroupRank ?: max(rankById[nextId] ?: 0, currRank + 1)
                    if (rankById[nextId] != targetRank) {
                        rankById[nextId] = targetRank
                        queue.add(nextId)
                    }
                }
            }
            rawNodes.forEachIndexed { idx, n ->
                rankById.putIfAbsent(n.id, idx % max(2, min(5, rawNodes.size)))
            }
        }
    }

    // Normalize layer indices to 0..L-1
    val distinctRanks = rankById.values.distinct().sorted()
    val rankCompression = distinctRanks.withIndex().associate { (normIdx, origRank) -> origRank to normIdx }
    val nodesByLayer = mutableMapOf<Int, MutableList<AgentDiagramNode>>()
    rawNodes.forEach { n ->
        val normLayer = rankCompression[rankById[n.id] ?: 0] ?: 0
        nodesByLayer.getOrPut(normLayer) { mutableListOf() }.add(n)
    }

    val layerCount = (nodesByLayer.keys.maxOrNull() ?: 0) + 1

    // 3. Barycenter ordering within each layer to minimize edge crossings
    val rowOrderById = mutableMapOf<String, Float>()
    for (layerIdx in 0 until layerCount) {
        val layerNodes = nodesByLayer[layerIdx].orEmpty()
        layerNodes.forEachIndexed { idx, n ->
            rowOrderById[n.id] = (n.row ?: idx).toFloat()
        }
    }
    for (layerIdx in 1 until layerCount) {
        val layerNodes = nodesByLayer[layerIdx] ?: continue
        layerNodes.sortWith(
            compareBy<AgentDiagramNode> { it.row ?: Int.MAX_VALUE }
                .thenBy { n ->
                    val preds = incomingMap[n.id].orEmpty().mapNotNull { rowOrderById[it] }
                    if (preds.isNotEmpty()) preds.average().toFloat() else (rowOrderById[n.id] ?: 0f)
                }
        )
        layerNodes.forEachIndexed { idx, n ->
            rowOrderById[n.id] = idx.toFloat()
        }
    }

    val maxNodesInAnyLayer = (nodesByLayer.values.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)

    // 4. Compute dp coordinates centered per layer
    val positionedNodes = mutableListOf<PositionedDiagramNode>()
    val groupHeaders = mutableListOf<PositionedDiagramGroupHeader>()

    for (layerIdx in 0 until layerCount) {
        val layerNodes = nodesByLayer[layerIdx].orEmpty()
        val countInLayer = layerNodes.size.coerceAtLeast(1)
        val groupObj = orderedGroups.getOrNull(layerIdx)
        val groupLabel = groupObj?.effectiveLabel
            ?: layerNodes.firstNotNullOfOrNull { it.effectiveGroup }

        if (!isVert) {
            val layerX = padLeftDp + layerIdx * colSpacingDp
            val totalSpanHeight = (maxNodesInAnyLayer - 1) * rowSpacingDp + nodeHeightDp
            val layerHeight = (countInLayer - 1) * rowSpacingDp + nodeHeightDp
            val startY = padTopDp + (totalSpanHeight - layerHeight) / 2f

            if (!groupLabel.isNullOrBlank()) {
                groupHeaders.add(
                    PositionedDiagramGroupHeader(
                        id = groupObj?.id ?: "grp_$layerIdx",
                        label = groupLabel.uppercase(Locale.US),
                        xDp = layerX,
                        yDp = 14f,
                        widthDp = nodeWidthDp
                    )
                )
            }

            layerNodes.forEachIndexed { rIdx, node ->
                positionedNodes.add(
                    PositionedDiagramNode(
                        node = node,
                        layerIndex = layerIdx,
                        rowIndexInLayer = rIdx,
                        xDp = layerX,
                        yDp = startY + rIdx * rowSpacingDp,
                        widthDp = nodeWidthDp,
                        heightDp = nodeHeightDp,
                        groupTitle = groupLabel
                    )
                )
            }
        } else {
            // Vertical layout: layers progress top-to-bottom, nodes within a layer spread left-to-right
            val layerY = padTopDp + layerIdx * rowSpacingDp
            val totalSpanWidth = (maxNodesInAnyLayer - 1) * colSpacingDp + nodeWidthDp
            val layerWidth = (countInLayer - 1) * colSpacingDp + nodeWidthDp
            val startX = padLeftDp + (totalSpanWidth - layerWidth) / 2f

            if (!groupLabel.isNullOrBlank()) {
                groupHeaders.add(
                    PositionedDiagramGroupHeader(
                        id = groupObj?.id ?: "grp_$layerIdx",
                        label = groupLabel.uppercase(Locale.US),
                        xDp = padLeftDp,
                        yDp = (layerY - 22f).coerceAtLeast(6f),
                        widthDp = nodeWidthDp
                    )
                )
            }

            layerNodes.forEachIndexed { cIdx, node ->
                positionedNodes.add(
                    PositionedDiagramNode(
                        node = node,
                        layerIndex = layerIdx,
                        rowIndexInLayer = cIdx,
                        xDp = startX + cIdx * colSpacingDp,
                        yDp = layerY,
                        widthDp = nodeWidthDp,
                        heightDp = nodeHeightDp,
                        groupTitle = groupLabel
                    )
                )
            }
        }
    }

    val totalW = (positionedNodes.maxOfOrNull { it.xDp + it.widthDp } ?: 360f) + padLeftDp
    val totalH = (positionedNodes.maxOfOrNull { it.yDp + it.heightDp } ?: 220f) + 28f

    return ComputedDiagramLayout(
        nodes = positionedNodes,
        nodeById = positionedNodes.associateBy { it.node.id },
        groupHeaders = groupHeaders,
        canvasWidthDp = totalW.coerceAtLeast(360f),
        canvasHeightDp = totalH.coerceAtLeast(180f),
        isVertical = isVert,
        layerCount = layerCount
    )
}

/**
 * V2 Enhanced Diagram & Interactive Canvas Renderer (`diagram` / `canvas` / `flow`).
 * - Simple linear flows (`nodes.size <= 5 && groups.isEmpty()`) show the clean connected pill chain
 *   plus an `Expand` action to inspect on the full interactive canvas.
 * - Multi-stage / grouped / large diagrams (e.g. 15-node architecture diagrams) show the dark `#0E0E0F`
 *   scaled layered overview canvas with group headers, node count pill (`15 nodes`), and full-width
 *   `+ Expand` button that opens the near-full-height (~92%) interactive diagram canvas sheet.
 */
@Composable
fun AgentV2DiagramBlock(
    blockId: String,
    diagram: AgentDiagramData
) {
    if (diagram.nodes.isEmpty()) return

    var selectedNodeId by remember(blockId, diagram.highlight) {
        mutableStateOf(diagram.highlight ?: diagram.nodes.first().id)
    }
    var isExpandedSheetOpen by remember(blockId) { mutableStateOf(false) }

    val layout = remember(diagram) { computeLayeredDiagramLayout(diagram) }
    val isMultiLayerCanvas = diagram.nodes.size > 5 ||
        diagram.groups.isNotEmpty() ||
        diagram.nodes.any { it.effectiveGroup != null || it.x != null || it.y != null } ||
        diagram.expandable == true

    val useFlowStack = diagram.nodes.size <= 10 && diagram.groups.isEmpty()

    val selectedNode = diagram.nodes.firstOrNull { it.id == selectedNodeId } ?: diagram.nodes.first()
    val connectedIncoming = remember(selectedNode.id, diagram.edges, diagram.nodes) {
        diagram.edges.filter { it.to == selectedNode.id }.mapNotNull { e ->
            diagram.nodes.firstOrNull { it.id == e.from }?.effectiveLabel ?: e.from
        }
    }
    val connectedOutgoing = remember(selectedNode.id, diagram.edges, diagram.nodes) {
        diagram.edges.filter { it.from == selectedNode.id }.mapNotNull { e ->
            diagram.nodes.firstOrNull { it.id == e.to }?.effectiveLabel ?: e.to
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_diagram_$blockId"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row: Title + Node count / Sample pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = diagram.effectiveTitle,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
                if (!diagram.description.isNullOrBlank()) {
                    Text(
                        text = diagram.description,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.SubtleText,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AgentColors.Surface2)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("agent_diagram_node_count_$blockId")
                ) {
                    Text(
                        text = "${diagram.nodes.size} nodes",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Muted
                    )
                }
                if (diagram.isSample) {
                    AgentPillBadge(text = "Sample")
                }
            }
        }

        if (useFlowStack) {
            // Clean stacked flow (boxes + arrows) for ordinary diagrams.
            AgentDiagramFlowStack(
                blockId = blockId,
                diagram = diagram,
                selectedNodeId = selectedNode.id,
                onSelectNode = { clickedId -> selectedNodeId = clickedId }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedNode.effectiveDescription ?: selectedNode.effectiveLabel,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AgentColors.Surface2)
                        .testTag("agent_diagram_expand_button_$blockId")
                        .clickable { isExpandedSheetOpen = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Expand",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        } else if (isMultiLayerCanvas) {
            // Inline Scaled Layered Canvas Preview (matches Screenshot_20261122-182340 & 182347)
            DiagramInlineLayeredPreview(
                blockId = blockId,
                diagram = diagram,
                layout = layout,
                selectedNodeId = selectedNode.id,
                onSelectNode = { clickedId -> selectedNodeId = clickedId },
                onOpenExpanded = { isExpandedSheetOpen = true }
            )

            // Full-width white pill "+ Expand" button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(AgentColors.Text)
                    .testTag("agent_diagram_expand_button_$blockId")
                    .clickable { isExpandedSheetOpen = true },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.PLUS,
                    modifier = Modifier.size(16.dp),
                    color = AgentColors.InvertedText
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Expand",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.InvertedText
                )
            }
        } else {
            // Compact Flow Row for 2..5 node linear flow diagrams + Expand link
            val scrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .padding(vertical = 4.dp)
                    .testTag("agent_diagram_nodes_row_$blockId"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                diagram.nodes.forEachIndexed { idx, node ->
                    val isHighlighted = node.id == selectedNode.id
                    if (idx > 0) {
                        val edgeLabel = diagram.edges.firstOrNull {
                            it.from == diagram.nodes[idx - 1].id && it.to == node.id
                        }?.label
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.dp)
                                    .background(AgentColors.BorderStrong)
                            )
                            if (!edgeLabel.isNullOrBlank()) {
                                Text(
                                    text = edgeLabel,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 10.sp,
                                    color = AgentColors.Muted,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(12.dp)
                                        .height(2.dp)
                                        .background(AgentColors.BorderStrong)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 42.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isHighlighted) AgentColors.Text else AgentColors.Surface2)
                            .border(
                                width = 1.dp,
                                color = if (isHighlighted) AgentColors.Text else AgentColors.BorderStrong,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { selectedNodeId = node.id }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("agent_diagram_node_${blockId}_${node.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = node.effectiveLabel,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isHighlighted) AgentColors.InvertedText else AgentColors.Text
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val summaryConn = buildList {
                    if (connectedIncoming.isNotEmpty()) add("From: ${connectedIncoming.joinToString(", ")}")
                    if (connectedOutgoing.isNotEmpty()) add("To: ${connectedOutgoing.joinToString(", ")}")
                }.joinToString(" · ")
                Text(
                    text = summaryConn.ifBlank { selectedNode.effectiveDescription ?: selectedNode.effectiveLabel },
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AgentColors.Surface2)
                        .testTag("agent_diagram_expand_button_$blockId")
                        .clickable { isExpandedSheetOpen = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Expand",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        }
    }

    if (isExpandedSheetOpen) {
        AgentExpandedDiagramSheet(
            blockId = blockId,
            diagram = diagram,
            initialSelectedNodeId = selectedNode.id,
            onSelectNode = { selectedNodeId = it },
            onDismiss = { isExpandedSheetOpen = false }
        )
    }
}

@Composable
private fun DiagramInlineLayeredPreview(
    blockId: String,
    diagram: AgentDiagramData,
    layout: ComputedDiagramLayout,
    selectedNodeId: String,
    onSelectNode: (String) -> Unit,
    onOpenExpanded: () -> Unit
) {
    val connectedNodeIds = remember(selectedNodeId, diagram.edges) {
        val set = mutableSetOf<String>()
        diagram.edges.forEach { e ->
            if (e.from == selectedNodeId) set.add(e.to)
            if (e.to == selectedNodeId) set.add(e.from)
        }
        set
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(AgentColors.Background)
            .border(1.dp, AgentColors.Surface2, RoundedCornerShape(20.dp))
            .testTag("agent_diagram_inline_canvas_$blockId")
    ) {
        val density = LocalDensity.current
        val availWidthDp = maxWidth.value.coerceAtLeast(260f)
        val availHeightDp = maxHeight.value.coerceAtLeast(180f)
        val scaleFactor = min(
            availWidthDp / layout.canvasWidthDp.coerceAtLeast(1f),
            availHeightDp / layout.canvasHeightDp.coerceAtLeast(1f)
        ).coerceIn(0.32f, 1f)

        val offsetXDp = ((availWidthDp - layout.canvasWidthDp * scaleFactor) / 2f).coerceAtLeast(4f)
        val offsetYDp = ((availHeightDp - layout.canvasHeightDp * scaleFactor) / 2f).coerceAtLeast(4f)

        // Draw directed edges on Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dpToPx = density.density
            drawDiagramEdges(
                edges = diagram.edges,
                nodeById = layout.nodeById,
                selectedNodeId = selectedNodeId,
                isVertical = layout.isVertical,
                scale = scaleFactor * dpToPx,
                panOffsetPx = Offset(offsetXDp * dpToPx, offsetYDp * dpToPx)
            )
        }

        // Group / Stage Headers
        layout.groupHeaders.forEach { header ->
            val hx = (offsetXDp + header.xDp * scaleFactor).dp
            val hy = (offsetYDp + header.yDp * scaleFactor).dp
            val hw = (header.widthDp * scaleFactor).dp
            Box(
                modifier = Modifier
                    .offset(x = hx, y = hy)
                    .width(hw),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = header.label,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Positioned Clickable Nodes (all tagged with agent_diagram_node_${blockId}_${node.id})
        layout.nodes.forEach { pNode ->
            val n = pNode.node
            val isSelected = n.id == selectedNodeId
            val isNeighbor = n.id in connectedNodeIds
            val nx = (offsetXDp + pNode.xDp * scaleFactor).dp
            val ny = (offsetYDp + pNode.yDp * scaleFactor).dp
            val nw = (pNode.widthDp * scaleFactor).coerceAtLeast(46f).dp
            val nh = (pNode.heightDp * scaleFactor).coerceAtLeast(22f).dp

            val bgColor = when {
                isSelected -> AgentColors.Text
                isNeighbor -> AgentColors.Positive.copy(alpha = 0.16f)
                else -> AgentColors.Surface1
            }
            val borderColor = when {
                isSelected -> AgentColors.Text
                isNeighbor -> AgentColors.Positive
                else -> AgentColors.BorderStrong
            }
            val textColor = when {
                isSelected -> AgentColors.InvertedText
                isNeighbor -> AgentColors.Positive
                else -> AgentColors.Text
            }

            Box(
                modifier = Modifier
                    .offset(x = nx, y = ny)
                    .size(width = nw, height = nh)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    .testTag("agent_diagram_node_${blockId}_${n.id}")
                    .clickable { onSelectNode(n.id) }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = n.effectiveLabel,
                    fontFamily = AgentInterFontFamily,
                    fontSize = (11f * scaleFactor.coerceAtLeast(0.75f)).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Near-full-height (~92%) interactive diagram canvas sheet (`AgentExpandedDiagramSheet`).
 * Supports:
 * - Horizontal and vertical layouts (with interactive orientation toggle)
 * - Automatic layered graph layout when node coordinates are null
 * - Directed arrows, edge labels, semantic relationship types, and grouped sections
 * - Node selection with connected-node & connected-edge green highlighting (`#22E07A`)
 * - Bottom node detail panel showing title, description, and `From: ... · To: ...`
 * - Smooth drag panning, pinch zoom, `+`, `−`, `Fit` controls, and optional minimap overlay.
 */
@Composable
fun AgentExpandedDiagramSheet(
    blockId: String,
    diagram: AgentDiagramData,
    initialSelectedNodeId: String,
    onSelectNode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var selectedNodeId by remember(blockId, initialSelectedNodeId) {
        mutableStateOf(initialSelectedNodeId)
    }
    var isVerticalOverride by remember(blockId, diagram) {
        mutableStateOf(diagram.isVerticalLayout)
    }
    var showMinimap by remember(blockId) { mutableStateOf(true) }

    val activeDiagram = remember(diagram, isVerticalOverride) {
        diagram.copy(layout = if (isVerticalOverride) "vertical" else "horizontal")
    }
    val layout = remember(activeDiagram) { computeLayeredDiagramLayout(activeDiagram) }

    var zoomScale by remember(blockId) { mutableFloatStateOf(0.88f) }
    var panOffsetPx by remember(blockId) { mutableStateOf(Offset.Zero) }
    var viewportSizePx by remember(blockId) { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current

    val fitToViewport = {
        if (viewportSizePx.width > 0 && viewportSizePx.height > 0) {
            val canvasWpx = layout.canvasWidthDp * density.density
            val canvasHpx = layout.canvasHeightDp * density.density
            val fitScale = min(
                viewportSizePx.width / canvasWpx.coerceAtLeast(1f),
                viewportSizePx.height / canvasHpx.coerceAtLeast(1f)
            ).coerceIn(0.45f, 1.35f)
            zoomScale = fitScale
            panOffsetPx = Offset(
                ((viewportSizePx.width - canvasWpx * fitScale) / 2f).coerceAtLeast(12f),
                ((viewportSizePx.height - canvasHpx * fitScale) / 2f).coerceAtLeast(12f)
            )
        } else {
            zoomScale = 0.88f
            panOffsetPx = Offset.Zero
        }
    }

    LaunchedEffect(layout, viewportSizePx) {
        if (viewportSizePx.width > 0 && panOffsetPx == Offset.Zero) {
            fitToViewport()
        }
    }

    val selectedNode = diagram.nodes.firstOrNull { it.id == selectedNodeId } ?: diagram.nodes.first()
    val connectedNodeIds = remember(selectedNode.id, diagram.edges) {
        val set = mutableSetOf<String>()
        diagram.edges.forEach { e ->
            if (e.from == selectedNode.id) set.add(e.to)
            if (e.to == selectedNode.id) set.add(e.from)
        }
        set
    }
    val incomingLabels = remember(selectedNode.id, diagram.edges, diagram.nodes) {
        diagram.edges.filter { it.to == selectedNode.id }.map { e ->
            val fromLabel = diagram.nodes.firstOrNull { it.id == e.from }?.effectiveLabel ?: e.from
            val rel = e.label ?: e.effectiveType
            if (!rel.isNullOrBlank()) "$fromLabel ($rel)" else fromLabel
        }
    }
    val outgoingLabels = remember(selectedNode.id, diagram.edges, diagram.nodes) {
        diagram.edges.filter { it.from == selectedNode.id }.map { e ->
            val toLabel = diagram.nodes.firstOrNull { it.id == e.to }?.effectiveLabel ?: e.to
            val rel = e.label ?: e.effectiveType
            if (!rel.isNullOrBlank()) "$toLabel ($rel)" else toLabel
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(AgentColors.Surface1)
                    .testTag("agent_diagram_expanded_sheet_$blockId")
            ) {
                // Sheet Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = diagram.effectiveTitle,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = AgentColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${diagram.nodes.size} nodes · ${diagram.edges.size} connections · Drag to pan, pinch to zoom",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.Muted
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(AgentColors.Surface2)
                            .testTag("agent_diagram_sheet_close_$blockId")
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CLOSE,
                            modifier = Modifier.size(16.dp),
                            color = AgentColors.Text
                        )
                    }
                }

                // Interactive Pan & Pinch-Zoom Canvas Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Background)
                        .border(1.dp, AgentColors.Surface2, RoundedCornerShape(22.dp))
                        .clipToBounds()
                        .onSizeChanged { viewportSizePx = it }
                        .testTag("agent_diagram_interactive_viewport_$blockId")
                        .pointerInput(blockId) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (zoomScale * zoom).coerceIn(0.35f, 2.5f)
                                zoomScale = newScale
                                panOffsetPx += pan
                            }
                        }
                ) {
                    val dpToPx = density.density
                    val effectivePxPerDp = dpToPx * zoomScale

                    // Directed Edges & Edge Labels Canvas
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawDiagramEdges(
                            edges = diagram.edges,
                            nodeById = layout.nodeById,
                            selectedNodeId = selectedNode.id,
                            isVertical = layout.isVertical,
                            scale = effectivePxPerDp,
                            panOffsetPx = panOffsetPx
                        )
                    }

                    // Group / Swimlane Column Headers
                    layout.groupHeaders.forEach { header ->
                        val hxPx = (panOffsetPx.x + header.xDp * effectivePxPerDp).roundToInt()
                        val hyPx = (panOffsetPx.y + header.yDp * effectivePxPerDp).roundToInt()
                        val hwDp = (header.widthDp * zoomScale).dp
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(hxPx, hyPx) }
                                .width(hwDp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = header.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = (10f * zoomScale.coerceIn(0.75f, 1.3f)).sp,
                                fontWeight = FontWeight.Bold,
                                color = AgentColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Interactive Selectable Nodes
                    layout.nodes.forEach { pNode ->
                        val n = pNode.node
                        val isSelected = n.id == selectedNode.id
                        val isNeighbor = n.id in connectedNodeIds
                        val nxPx = (panOffsetPx.x + pNode.xDp * effectivePxPerDp).roundToInt()
                        val nyPx = (panOffsetPx.y + pNode.yDp * effectivePxPerDp).roundToInt()
                        val nwDp = (pNode.widthDp * zoomScale).coerceAtLeast(56f).dp
                        val nhDp = (pNode.heightDp * zoomScale).coerceAtLeast(28f).dp

                        val bgColor = when {
                            isSelected -> AgentColors.Text
                            isNeighbor -> Color(0xFF13291E)
                            else -> AgentColors.Surface1
                        }
                        val borderColor = when {
                            isSelected -> AgentColors.Text
                            isNeighbor -> AgentColors.Positive
                            else -> AgentColors.BorderStrong
                        }
                        val labelColor = when {
                            isSelected -> AgentColors.InvertedText
                            isNeighbor -> AgentColors.Positive
                            else -> AgentColors.Text
                        }

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(nxPx, nyPx) }
                                .size(width = nwDp, height = nhDp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .border(
                                    width = if (isSelected || isNeighbor) 1.5.dp else 1.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .testTag("agent_diagram_sheet_node_${blockId}_${n.id}")
                                .clickable {
                                    selectedNodeId = n.id
                                    onSelectNode(n.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = n.effectiveLabel,
                                fontFamily = AgentInterFontFamily,
                                fontSize = (12f * zoomScale.coerceIn(0.8f, 1.25f)).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // Edge Labels Pill Overlays
                    diagram.edges.forEach { edge ->
                        val lbl = edge.label?.takeIf { it.isNotBlank() }
                            ?: edge.effectiveType?.takeIf { it.isNotBlank() && it != "flow" }
                        if (!lbl.isNullOrBlank()) {
                            val fromNode = layout.nodeById[edge.from]
                            val toNode = layout.nodeById[edge.to]
                            if (fromNode != null && toNode != null) {
                                val midXDp = (fromNode.xDp + fromNode.widthDp / 2f + toNode.xDp + toNode.widthDp / 2f) / 2f
                                val midYDp = (fromNode.yDp + fromNode.heightDp / 2f + toNode.yDp + toNode.heightDp / 2f) / 2f
                                val lxPx = (panOffsetPx.x + (midXDp - 28f) * effectivePxPerDp).roundToInt()
                                val lyPx = (panOffsetPx.y + (midYDp - 10f) * effectivePxPerDp).roundToInt()
                                val isHighlightedEdge = edge.from == selectedNode.id || edge.to == selectedNode.id
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(lxPx, lyPx) }
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AgentColors.Surface2)
                                        .border(
                                            1.dp,
                                            if (isHighlightedEdge) AgentColors.Positive else AgentColors.BorderStrong,
                                            RoundedCornerShape(999.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = lbl,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 9.sp,
                                        color = if (isHighlightedEdge) AgentColors.Positive else AgentColors.Muted
                                    )
                                }
                            }
                        }
                    }

                    // Optional Minimap Overlay in Bottom-Right of Canvas
                    if (showMinimap && layout.nodes.size > 3) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .size(width = 96.dp, height = 62.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AgentColors.Surface1.copy(alpha = 0.88f))
                                .border(1.dp, AgentColors.BorderStrong, RoundedCornerShape(10.dp))
                                .padding(6.dp)
                                .testTag("agent_diagram_minimap_$blockId")
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val sx = size.width / layout.canvasWidthDp.coerceAtLeast(1f)
                                val sy = size.height / layout.canvasHeightDp.coerceAtLeast(1f)
                                layout.nodes.forEach { pn ->
                                    val isSel = pn.node.id == selectedNode.id
                                    val isNbr = pn.node.id in connectedNodeIds
                                    drawRoundRect(
                                        color = when {
                                            isSel -> Color.White
                                            isNbr -> AgentColors.Positive
                                            else -> Color(0xFF66666E)
                                        },
                                        topLeft = Offset(pn.xDp * sx, pn.yDp * sy),
                                        size = Size(
                                            (pn.widthDp * sx).coerceAtLeast(4f),
                                            (pn.heightDp * sy).coerceAtLeast(3f)
                                        ),
                                        cornerRadius = CornerRadius(2f, 2f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Node Detail Panel (matches Screenshot_20261122-182347)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("agent_diagram_detail_panel_$blockId"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = selectedNode.effectiveLabel,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = AgentColors.Text,
                            modifier = Modifier.testTag("agent_diagram_detail_title_$blockId")
                        )
                        selectedNode.effectiveGroup?.let { grp ->
                            AgentPillBadge(text = grp)
                        }
                    }

                    val detailSummary = buildList {
                        selectedNode.effectiveDescription?.let { add(it) }
                        if (incomingLabels.isNotEmpty()) add("From: ${incomingLabels.joinToString(", ")}")
                        if (outgoingLabels.isNotEmpty()) add("To: ${outgoingLabels.joinToString(", ")}")
                        if (isEmpty()) add("Tap any connected node to inspect its dependencies and data flow.")
                    }.joinToString(" · ")

                    Text(
                        text = detailSummary,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = AgentColors.Muted,
                        modifier = Modifier.testTag("agent_diagram_detail_body_$blockId")
                    )
                }

                // Bottom Zoom & Layout Controls Bar (−, +, Fit, Orientation, Minimap)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AgentColors.Surface2.copy(alpha = 0.55f))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DiagramControlPill(
                            label = "−",
                            testTag = "agent_diagram_zoom_out_$blockId",
                            onClick = { zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.35f) }
                        )
                        DiagramControlPill(
                            label = "+",
                            testTag = "agent_diagram_zoom_in_$blockId",
                            onClick = { zoomScale = (zoomScale + 0.15f).coerceAtMost(2.5f) }
                        )
                        DiagramControlPill(
                            label = "Fit",
                            testTag = "agent_diagram_zoom_fit_$blockId",
                            onClick = fitToViewport
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DiagramControlPill(
                            label = if (isVerticalOverride) "Vertical" else "Horizontal",
                            testTag = "agent_diagram_layout_toggle_$blockId",
                            onClick = {
                                isVerticalOverride = !isVerticalOverride
                                panOffsetPx = Offset.Zero
                            }
                        )
                        DiagramControlPill(
                            label = if (showMinimap) "Map On" else "Map Off",
                            testTag = "agent_diagram_minimap_toggle_$blockId",
                            onClick = { showMinimap = !showMinimap }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagramControlPill(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(AgentColors.Surface2)
            .border(1.dp, AgentColors.BorderStrong, RoundedCornerShape(999.dp))
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.Text
        )
    }
}

private fun DrawScope.drawDiagramEdges(
    edges: List<AgentDiagramEdge>,
    nodeById: Map<String, PositionedDiagramNode>,
    selectedNodeId: String,
    isVertical: Boolean,
    scale: Float,
    panOffsetPx: Offset
) {
    edges.forEach { edge ->
        val from = nodeById[edge.from] ?: return@forEach
        val to = nodeById[edge.to] ?: return@forEach
        val isHighlighted = edge.from == selectedNodeId || edge.to == selectedNodeId
        val edgeColor = if (isHighlighted) AgentColors.Positive else Color(0xFF34343A)
        val strokeWidth = if (isHighlighted) 2.2.dp.toPx() else 1.4.dp.toPx()
        val isDashed = edge.effectiveType?.lowercase() in setOf("optional", "fallback", "dashed", "reference")

        val startX: Float
        val startY: Float
        val endX: Float
        val endY: Float

        if (!isVertical) {
            startX = panOffsetPx.x + (from.xDp + from.widthDp) * scale
            startY = panOffsetPx.y + (from.yDp + from.heightDp / 2f) * scale
            endX = panOffsetPx.x + to.xDp * scale
            endY = panOffsetPx.y + (to.yDp + to.heightDp / 2f) * scale
        } else {
            startX = panOffsetPx.x + (from.xDp + from.widthDp / 2f) * scale
            startY = panOffsetPx.y + (from.yDp + from.heightDp) * scale
            endX = panOffsetPx.x + (to.xDp + to.widthDp / 2f) * scale
            endY = panOffsetPx.y + to.yDp * scale
        }

        val path = Path().apply {
            moveTo(startX, startY)
            if (!isVertical) {
                val dx = (endX - startX) * 0.48f
                cubicTo(
                    startX + dx,
                    startY,
                    endX - dx,
                    endY,
                    endX,
                    endY
                )
            } else {
                val dy = (endY - startY) * 0.48f
                cubicTo(
                    startX,
                    startY + dy,
                    endX,
                    endY - dy,
                    endX,
                    endY
                )
            }
        }

        drawPath(
            path = path,
            color = edgeColor,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                pathEffect = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) else null
            )
        )

        // Directed arrowhead at (endX, endY)
        val angle = if (!isVertical) {
            atan2((endY - startY) * 0.25f, (endX - startX).coerceAtLeast(1f))
        } else {
            atan2((endY - startY).coerceAtLeast(1f), (endX - startX) * 0.25f)
        }
        val arrowLen = 6.dp.toPx()
        val wingAngle = 0.5f
        val ax1 = endX - arrowLen * cos(angle - wingAngle)
        val ay1 = endY - arrowLen * sin(angle - wingAngle)
        val ax2 = endX - arrowLen * cos(angle + wingAngle)
        val ay2 = endY - arrowLen * sin(angle + wingAngle)

        val arrowPath = Path().apply {
            moveTo(endX, endY)
            lineTo(ax1, ay1)
            lineTo(ax2, ay2)
            close()
        }
        drawPath(path = arrowPath, color = edgeColor)
    }
}
