package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class RoiComputation(
    val initialInvestment: Double,
    val finalReturn: Double,
    val holdingPeriodYears: Double,
    val netGain: Double,
    val roiPercent: Double,
    val cagrPercent: Double?,
    val growthMultiple: Double,
    val statusLabel: String,
    val showChart: Boolean,
    val growthSeries: List<Double>,
    val smartResult: SmartResult
)

object RoiEngine {

    fun computeRoiDetailed(
        initialInvestment: Double,
        finalReturn: Double,
        holdingPeriodYears: Double? = null,
        currencySymbol: String = "$"
    ): RoiComputation {
        val years = (holdingPeriodYears ?: 0.0).coerceAtLeast(0.0)
        val gain = finalReturn - initialInvestment
        val roiPercent = if (initialInvestment > 0.0) (gain / initialInvestment) * 100.0 else 0.0
        val cagrPercent = if (years > 0.0 && initialInvestment > 0.0) {
            if (finalReturn > 0.0) ((finalReturn / initialInvestment).pow(1.0 / years) - 1.0) * 100.0
            else -100.0
        } else null
        val growthMultiple = if (initialInvestment > 0.0) finalReturn / initialInvestment else 0.0
        val statusLabel = when {
            abs(gain) < 1e-9 -> "Break-even"
            gain > 0.0 -> "Gain"
            else -> "Loss"
        }
        val showChart = cagrPercent != null && finalReturn > 0.0 && initialInvestment > 0.0
        val growthSeries = if (showChart) {
            val steps = min(60, max(8, (years * 4.0).roundToInt()))
            val ratio = finalReturn / initialInvestment
            (0..steps).map { k ->
                initialInvestment * ratio.pow(k.toDouble() / steps.toDouble())
            }
        } else {
            emptyList()
        }
        val smartResult = calculateRoi(
            initialInvestment = initialInvestment,
            finalReturn = finalReturn,
            holdingPeriodYears = if (years > 0.0) years else null,
            currencySymbol = currencySymbol
        )
        return RoiComputation(
            initialInvestment = initialInvestment,
            finalReturn = finalReturn,
            holdingPeriodYears = years,
            netGain = gain,
            roiPercent = roiPercent,
            cagrPercent = cagrPercent,
            growthMultiple = growthMultiple,
            statusLabel = statusLabel,
            showChart = showChart,
            growthSeries = growthSeries,
            smartResult = smartResult
        )
    }

    fun calculateRoi(
        initialInvestment: Double,
        finalReturn: Double,
        holdingPeriodYears: Double? = null,
        currencySymbol: String = "$"
    ): SmartResult {
        if (initialInvestment <= 0) {
            return SmartResult(
                calculatorType = "ROI",
                title = "ROI Calculator",
                primaryResult = "0.0%",
                primaryLabel = "Return on Investment",
                supportingMetrics = emptyList(),
                interpretation = "Initial investment must be greater than zero.",
                recommendation = "Enter a valid initial investment amount.",
                formula = "ROI % = (Return - Investment) / Investment × 100",
                workedExample = "Enter initial investment and return values above."
            )
        }

        val netGain = finalReturn - initialInvestment
        val roiPercent = (netGain / initialInvestment) * 100.0

        val years = holdingPeriodYears ?: 0.0
        val annualizedRoiPercent = if (years > 0 && finalReturn > 0) {
            ((finalReturn / initialInvestment).pow(1.0 / years) - 1.0) * 100.0
        } else null

        val isGain = netGain >= 0

        val metrics = mutableListOf(
            SupportingMetric("Net Gain / Loss", "$currencySymbol${formatNum(netGain)}", if (isGain) "Gain" else "Loss"),
            SupportingMetric("Initial Outlay", "$currencySymbol${formatNum(initialInvestment)}"),
            SupportingMetric("Total Return Value", "$currencySymbol${formatNum(finalReturn)}")
        )

        annualizedRoiPercent?.let {
            metrics.add(SupportingMetric("Annualized Compound ROI", "${formatNum(it, 1)}%/yr"))
        }

        return SmartResult(
            calculatorType = "ROI",
            title = "Return on Investment (ROI)",
            primaryResult = "${if (roiPercent >= 0) "+" else ""}${formatNum(roiPercent, 1)}%",
            primaryLabel = "Total Return on Investment",
            supportingMetrics = metrics,
            interpretation = if (isGain) {
                "Your investment generated a net return of $currencySymbol${formatNum(netGain)} on an initial capital of $currencySymbol${formatNum(initialInvestment)} (+${formatNum(roiPercent, 1)}% total gain)." +
                        if (annualizedRoiPercent != null) " Compound annual growth rate (CAGR) is ${formatNum(annualizedRoiPercent, 1)}% per year over ${formatNum(years, 1)} years." else ""
            } else {
                "Your investment resulted in a capital loss of $currencySymbol${formatNum(-netGain)} on an initial $currencySymbol${formatNum(initialInvestment)} (${formatNum(roiPercent, 1)}% loss)."
            },
            recommendation = when {
                roiPercent < 0 -> "Loss detected. Re-evaluate asset allocation or risk management parameters."
                roiPercent in 0.0..10.0 -> "Moderate return. Check if this outperforms benchmark risk-free treasury yields or market indexes."
                else -> "Strong positive ROI! Compare risk-adjusted performance against alternative investment opportunities."
            },
            formula = "ROI % = (Return - Investment) / Investment × 100" + if (annualizedRoiPercent != null) " | CAGR % = [(Return/Investment)^(1/t) - 1] × 100" else "",
            workedExample = """
                1. Initial Outlay: $currencySymbol${formatNum(initialInvestment)}
                2. Final Return: $currencySymbol${formatNum(finalReturn)}
                3. Net Profit: $currencySymbol${formatNum(finalReturn)} - $currencySymbol${formatNum(initialInvestment)} = $currencySymbol${formatNum(netGain)}
                4. ROI %: ($currencySymbol${formatNum(netGain)} ÷ $currencySymbol${formatNum(initialInvestment)}) × 100 = ${formatNum(roiPercent, 2)}%
                ${if (annualizedRoiPercent != null) "5. Annualized ROI over ${formatNum(years, 1)} Yrs: ${formatNum(annualizedRoiPercent, 2)}%/yr" else ""}
            """.trimIndent()
        )
    }

    private fun formatNum(value: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(value)
    }
}
