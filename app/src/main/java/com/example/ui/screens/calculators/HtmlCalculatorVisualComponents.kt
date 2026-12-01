package com.example.ui.screens.calculators

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import kotlin.math.roundToInt

/**
 * Compact HTML-faithful expandable "How this was calculated" accordion matching `.acc` + `.accb`
 * across all eight migrated calculators:
 * `.acc { background: var(--s1); border-radius: 26px; padding: 18px; font-size: 15px; font-weight: 600; margin-top: 12px }`
 * `.accb { background: var(--s1); border-radius: 22px; margin-top: 6px; padding: 16px 18px; font-size: 14px; line-height: 1.6; color: var(--mu) }`
 * `.accb b { color: var(--tx); font-weight: 600; margin-bottom: 6px; font-size: 15px }`
 */
@Composable
internal fun HtmlCompactHowCalculatedAccordion(
    expanded: Boolean,
    formulaHeadline: String,
    explanationBody: String,
    palette: MoreSettingsPalette,
    toggleTestTag: String,
    bodyTestTag: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = 300, easing = HtmlSpringEasing),
        label = "calcCompactChev"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(palette.s1)
                .clickable(onClick = onToggle)
                .padding(18.dp)
                .testTag(toggleTestTag),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "How this was calculated",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tx
                )
            )
            HtmlIcon(
                name = HtmlIconName.CHEV,
                tint = palette.mu,
                size = 20.dp,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(220)) + expandVertically(),
            exit = fadeOut(tween(180)) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.s1)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag(bodyTestTag)
            ) {
                Text(
                    text = formulaHeadline,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = explanationBody,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        lineHeight = 22.4.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
            }
        }
    }
}

/**
 * Interactive dual-series time chart matching `.card.ch` in `DexCalc · Business loan.html`
 * and `DexCalc · Compound interest.html`.
 */
@Composable
internal fun HtmlInteractiveSeriesChartCard(
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    selectedPointLabel: String,
    selectedPointPrimaryValue: String,
    selectedPointMeta: AnnotatedString,
    primarySeries: List<Double>,
    secondarySeries: List<Double>,
    primaryColor: Color,
    secondaryColor: Color,
    fillTopAlpha: Float,
    maxScaleValue: Double,
    axisStartLabel: String,
    axisMidLabel: String,
    axisEndLabel: String,
    primaryLegendLabel: String,
    secondaryLegendLabel: String,
    animationKey: Any,
    palette: MoreSettingsPalette,
    testTagPrefix: String,
    minScaleValue: Double = 0.0,
    showLegend: Boolean = true,
    captionText: String? = null
) {
    val pointCount = primarySeries.size
    val safeIndex = selectedIndex.coerceIn(0, (pointCount - 1).coerceAtLeast(0))
    val drawProgress = remember(animationKey) { Animatable(0f) }

    LaunchedEffect(animationKey) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1000, easing = HtmlSpringEasing)
        )
    }

    val crosshairColor = if (palette.isDark) Color(0xFF4A4A4F) else palette.mu.copy(alpha = 0.45f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)
            .testTag("${testTagPrefix}_chart_card")
    ) {
        // .rt
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = selectedPointLabel,
                modifier = Modifier.testTag("${testTagPrefix}_chart_selected_label"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = selectedPointPrimaryValue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("${testTagPrefix}_chart_selected_value"),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.44).sp,
                    color = palette.tx
                )
            )
        }

        // .rs
        Text(
            text = selectedPointMeta,
            modifier = Modifier
                .padding(top = 4.dp)
                .testTag("${testTagPrefix}_chart_selected_meta"),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = palette.mu
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // .cw interactive canvas (150.dp height)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .pointerInput(pointCount) {
                    if (pointCount <= 1) return@pointerInput
                    fun pickAtX(xPx: Float) {
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = (xPx / widthPx).coerceIn(0f, 1f)
                        val idx = (fraction * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
                        onSelectIndex(idx)
                    }
                    detectTapGestures { offset -> pickAtX(offset.x) }
                }
                .pointerInput(pointCount) {
                    if (pointCount <= 1) return@pointerInput
                    fun pickAtX(xPx: Float) {
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = (xPx / widthPx).coerceIn(0f, 1f)
                        val idx = (fraction * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
                        onSelectIndex(idx)
                    }
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        pickAtX(change.position.x)
                    }
                }
                .testTag("${testTagPrefix}_chart_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                val n = (pointCount - 1).coerceAtLeast(1)
                val lo = minScaleValue
                val span = (maxScaleValue - lo).takeIf { it > 0.0 } ?: 1.0
                val topPad = 8.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                fun xFor(i: Int): Float = (i.toFloat() / n.toFloat()) * size.width
                fun yFor(v: Double): Float {
                    val norm = ((v - lo) / span).toFloat().coerceIn(-0.05f, 1.1f)
                    return size.height - bottomPad - norm * usableHeight
                }

                // Secondary dashed path (Cumulative Interest / Contributions)
                if (secondarySeries.size >= 2) {
                    val secPath = Path()
                    secondarySeries.forEachIndexed { idx, value ->
                        val px = xFor(idx)
                        val py = yFor(value)
                        if (idx == 0) secPath.moveTo(px, py) else secPath.lineTo(px, py)
                    }
                    drawPath(
                        path = secPath,
                        color = secondaryColor,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                        )
                    )
                }

                // Primary line + gradient fill clipped to animated progress
                if (primarySeries.size >= 2) {
                    val linePath = Path()
                    val areaPath = Path()
                    primarySeries.forEachIndexed { idx, value ->
                        val px = xFor(idx)
                        val py = yFor(value)
                        if (idx == 0) {
                            linePath.moveTo(px, py)
                            areaPath.moveTo(px, py)
                        } else {
                            linePath.lineTo(px, py)
                            areaPath.lineTo(px, py)
                        }
                    }
                    areaPath.lineTo(size.width, size.height)
                    areaPath.lineTo(0f, size.height)
                    areaPath.close()

                    clipRect(right = size.width * drawProgress.value.coerceIn(0.02f, 1f)) {
                        drawPath(
                            path = areaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = fillTopAlpha),
                                    Color.Transparent
                                ),
                                startY = topPad,
                                endY = size.height
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = primaryColor,
                            style = Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                // Vertical crosshair (.vl) + Marker dot (.dt)
                if (pointCount >= 1) {
                    val selX = if (pointCount == 1) 0f else xFor(safeIndex)
                    val selY = yFor(primarySeries[safeIndex])

                    drawLine(
                        color = crosshairColor,
                        start = Offset(selX, 0f),
                        end = Offset(selX, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                    // Outer border ring matching `border: 3px solid var(--s1)`
                    drawCircle(
                        color = palette.s1,
                        radius = 7.5.dp.toPx(),
                        center = Offset(selX, selY)
                    )
                    drawCircle(
                        color = primaryColor,
                        radius = 4.8.dp.toPx(),
                        center = Offset(selX, selY)
                    )
                }
            }
        }

        // X-axis labels (.ax)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf(axisStartLabel, axisMidLabel, axisEndLabel).forEach { label ->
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

        // Legend (.lg) or caption (.cap)
        if (showLegend) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendDotLabel(primaryLegendLabel, primaryColor, palette)
                ChartLegendDotLabel(secondaryLegendLabel, secondaryColor, palette)
            }
        }
        if (!captionText.isNullOrBlank()) {
            Text(
                text = captionText,
                modifier = Modifier.padding(top = 10.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    color = palette.mu
                )
            )
        }
    }
}

@Composable
private fun ChartLegendDotLabel(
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

internal data class YearTableDisplayRow(
    val year: Int,
    val col2: String,
    val col3: String,
    val col4: String
)

/**
 * Year-by-year schedule table matching `.card.tb` + `.tr` + `.more` in
 * `DexCalc · Business loan.html` and `DexCalc · Compound interest.html`.
 */
@Composable
internal fun HtmlYearByYearTableCard(
    headerCol2: String,
    headerCol3: String,
    headerCol4: String,
    rows: List<YearTableDisplayRow>,
    showAll: Boolean,
    col3AccentColor: Color? = null,
    onToggleShowAll: () -> Unit,
    palette: MoreSettingsPalette,
    testTagPrefix: String
) {
    val visibleRows = if (showAll) rows else rows.take(5)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .testTag("${testTagPrefix}_table_card")
    ) {
        // Header row (.tr.h)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Yr",
                modifier = Modifier.width(34.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = headerCol2,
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
                text = headerCol3,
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
                text = headerCol4,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1.1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
        }

        visibleRows.forEach { row ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp)
                    .testTag("${testTagPrefix}_table_row_${row.year}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.year.toString(),
                    modifier = Modifier.width(34.dp),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = palette.mu
                    )
                )
                Text(
                    text = row.col2,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = palette.tx
                    )
                )
                Text(
                    text = row.col3,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        color = col3AccentColor ?: palette.tx
                    )
                )
                Text(
                    text = row.col4,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1.1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }

        if (rows.size > 5) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.s2)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleShowAll)
                    .padding(top = 14.dp, bottom = 10.dp)
                    .testTag("${testTagPrefix}_table_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showAll) "Show fewer years" else "Show all ${rows.size} years",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }
    }
}
