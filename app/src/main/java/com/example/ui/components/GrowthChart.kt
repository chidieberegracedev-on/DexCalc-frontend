package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

data class YearlyGrowthPoint(
    val year: Int,
    val principal: Double,
    val totalBalance: Double
)

@Composable
fun GrowthChart(
    growthPoints: List<YearlyGrowthPoint>,
    currencySymbol: String = "$",
    modifier: Modifier = Modifier
) {
    if (growthPoints.isEmpty()) return

    val maxBalance = growthPoints.maxOf { it.totalBalance }.coerceAtLeast(1.0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardSurfaceVariant)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Investment Balance Growth",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendItem(label = "Contributions", color = SecondaryBlue)
                LegendItem(label = "Interest", color = PrimaryAccent)
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            val width = size.width
            val height = size.height
            val pointsCount = growthPoints.size

            if (pointsCount < 2) return@Canvas

            val stepX = width / (pointsCount - 1)

            // Balance line path
            val balancePath = Path()
            val principalPath = Path()

            val fillPath = Path()
            fillPath.moveTo(0f, height)

            growthPoints.forEachIndexed { index, point ->
                val x = index * stepX
                val yBalance = height - ((point.totalBalance / maxBalance) * height * 0.85f).toFloat()
                val yPrincipal = height - ((point.principal / maxBalance) * height * 0.85f).toFloat()

                if (index == 0) {
                    balancePath.moveTo(x, yBalance)
                    principalPath.moveTo(x, yPrincipal)
                    fillPath.lineTo(x, yBalance)
                } else {
                    balancePath.lineTo(x, yBalance)
                    principalPath.lineTo(x, yPrincipal)
                    fillPath.lineTo(x, yBalance)
                }
            }

            fillPath.lineTo(width, height)
            fillPath.close()

            // Draw Area Fill under total balance
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        PrimaryAccent.copy(alpha = 0.35f),
                        PrimaryAccent.copy(alpha = 0.02f)
                    )
                )
            )

            // Draw Principal line (Contributions)
            drawPath(
                path = principalPath,
                color = SecondaryBlue,
                style = Stroke(width = 3.dp.toPx())
            )

            // Draw Total Balance line (Growth)
            drawPath(
                path = balancePath,
                color = PrimaryAccent,
                style = Stroke(width = 4.dp.toPx())
            )
        }

        // Timeline labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val startYear = growthPoints.first().year
            val endYear = growthPoints.last().year
            val midYear = growthPoints[growthPoints.size / 2].year

            Text(text = "Yr $startYear", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted))
            Text(text = "Yr $midYear", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted))
            Text(text = "Yr $endYear", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted))
        }
    }
}

@Composable
private fun LegendItem(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 11.sp)
        )
    }
}
