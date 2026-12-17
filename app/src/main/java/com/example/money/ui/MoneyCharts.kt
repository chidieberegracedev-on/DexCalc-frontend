package com.example.money.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.money.domain.MoneyAccountSummary
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyReportBucket
import com.example.ui.theme.OnboardingInterFamily
import java.math.BigDecimal
import kotlin.math.max
import kotlin.math.min

fun accountSegmentColors(palette: MoneyPalette): List<Color> = listOf(
    palette.positiveAccent,
    palette.primaryText,
    palette.secondaryText,
    palette.ringTrack,
    if (palette.isDark) Color(0xFF5A5A60) else Color(0xFF9C9CA3)
)

@Composable
fun MoneyAccountsDonutChart(
    accounts: List<MoneyAccountSummary>,
    totalBalance: BigDecimal,
    currencyCode: String,
    palette: MoneyPalette,
    modifier: Modifier = Modifier
) {
    val segmentColors = accountSegmentColors(palette)
    val shares = accounts.map { it.positiveShareFraction }
    val hasPositiveShare = shares.any { it > 0f }
    val formattedTotal = MoneyCurrencies.format(totalBalance, currencyCode, decimals = 0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Accounts balance donut chart. Total balance $formattedTotal"
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(190.dp)) {
            val strokePx = 26.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            if (!hasPositiveShare) {
                drawArc(
                    color = palette.ringTrack,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                )
            } else {
                var startAngle = -90f
                val gapDegrees = if (shares.count { it > 0f } > 1) 3f else 0f
                shares.forEachIndexed { idx, share ->
                    if (share > 0f) {
                        val sweep = (share * 360f - gapDegrees).coerceAtLeast(1f)
                        drawArc(
                            color = segmentColors[idx % segmentColors.size],
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                        )
                        startAngle += share * 360f
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Total balance",
                fontFamily = OnboardingInterFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            Text(
                text = formattedTotal,
                fontFamily = OnboardingInterFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = palette.primaryText
            )
        }
    }
}

@Composable
fun MoneyReportBarChart(
    buckets: List<MoneyReportBucket>,
    palette: MoneyPalette,
    modifier: Modifier = Modifier
) {
    if (buckets.isEmpty()) return
    val textMeasurer: TextMeasurer = rememberTextMeasurer()
    val maxVal = buckets.fold(BigDecimal.ONE) { acc, b ->
        maxOf(acc, b.income, b.spent)
    }.toFloat().coerceAtLeast(1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp)
            .semantics {
                contentDescription = "Income versus spent bar chart across ${buckets.size} periods"
            }
    ) {
        val horizontalPad = 12.dp.toPx()
        val chartWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
        val slotWidth = chartWidth / buckets.size
        val barWidth = min(14.dp.toPx(), max(4.dp.toPx(), slotWidth / 3.1f))
        val barGap = 2.dp.toPx()
        val baselineY = size.height - 26.dp.toPx()
        val maxBarHeight = (baselineY - 10.dp.toPx()).coerceAtLeast(1f)
        val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        val labelStyle = TextStyle(
            fontFamily = OnboardingInterFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText
        )

        buckets.forEachIndexed { index, bucket ->
            val centerX = horizontalPad + index * slotWidth + slotWidth / 2f
            val incomeHeight = (bucket.income.toFloat() / maxVal) * maxBarHeight
            val spentHeight = (bucket.spent.toFloat() / maxVal) * maxBarHeight

            if (incomeHeight > 0.5f) {
                drawRoundRect(
                    color = palette.positiveAccent,
                    topLeft = Offset(centerX - barWidth - barGap / 2f, baselineY - incomeHeight),
                    size = Size(barWidth, incomeHeight),
                    cornerRadius = cornerRadius
                )
            }
            if (spentHeight > 0.5f) {
                drawRoundRect(
                    color = palette.primaryText.copy(alpha = 0.85f),
                    topLeft = Offset(centerX + barGap / 2f, baselineY - spentHeight),
                    size = Size(barWidth, spentHeight),
                    cornerRadius = cornerRadius
                )
            }

            val measured = textMeasurer.measure(
                text = bucket.label,
                style = labelStyle
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = centerX - measured.size.width / 2f,
                    y = baselineY + 8.dp.toPx()
                )
            )
        }
    }
}
