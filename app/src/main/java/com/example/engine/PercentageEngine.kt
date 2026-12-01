package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

enum class PercentageMode {
    PERCENT_OF_Y,      // "What is X% of Y?"
    X_IS_WHAT_PERCENT,  // "X is what % of Y?"
    PERCENT_CHANGE     // "Percentage Increase/Decrease from X to Y"
}

data class PercentageComputationDetails(
    val mode: PercentageMode,
    val valX: Double,
    val valY: Double,
    val resultValue: Double?,
    val absChange: Double,
    val basePlusPortion: Double,
    val baseMinusPortion: Double,
    val remainder: Double,
    val remainderPercent: Double?,
    val returnChangePercent: Double?,
    val isDefined: Boolean,
    val smartResult: SmartResult
)

object PercentageEngine {

    fun computePercentageDetailed(
        mode: PercentageMode,
        valX: Double,
        valY: Double,
        currencySymbol: String = "$"
    ): PercentageComputationDetails {
        val smart = calculatePercentage(
            mode = mode,
            valX = valX,
            valY = valY,
            currencySymbol = currencySymbol
        )
        return when (mode) {
            PercentageMode.PERCENT_OF_Y -> {
                val portion = (valX / 100.0) * valY
                PercentageComputationDetails(
                    mode = mode,
                    valX = valX,
                    valY = valY,
                    resultValue = portion,
                    absChange = portion,
                    basePlusPortion = valY + portion,
                    baseMinusPortion = valY - portion,
                    remainder = valY - portion,
                    remainderPercent = 100.0 - valX,
                    returnChangePercent = null,
                    isDefined = true,
                    smartResult = smart
                )
            }
            PercentageMode.X_IS_WHAT_PERCENT -> {
                val share = if (abs(valY) > 1e-12) (valX / valY) * 100.0 else null
                val rem = valY - valX
                val remPct = share?.let { 100.0 - it }
                val safeSmart = if (share == null) {
                    smart.copy(primaryResult = "Not defined")
                } else {
                    smart
                }
                PercentageComputationDetails(
                    mode = mode,
                    valX = valX,
                    valY = valY,
                    resultValue = share,
                    absChange = -rem,
                    basePlusPortion = valY + valX,
                    baseMinusPortion = rem,
                    remainder = rem,
                    remainderPercent = remPct,
                    returnChangePercent = null,
                    isDefined = share != null,
                    smartResult = safeSmart
                )
            }
            PercentageMode.PERCENT_CHANGE -> {
                val diff = valY - valX
                val change = if (abs(valX) > 1e-12) (diff / valX) * 100.0 else null
                val back = if (abs(valY) > 1e-12) ((valX - valY) / valY) * 100.0 else null
                val safeSmart = if (change == null) {
                    smart.copy(primaryResult = "Not defined")
                } else {
                    smart
                }
                PercentageComputationDetails(
                    mode = mode,
                    valX = valX,
                    valY = valY,
                    resultValue = change,
                    absChange = diff,
                    basePlusPortion = valY,
                    baseMinusPortion = valX,
                    remainder = diff,
                    remainderPercent = null,
                    returnChangePercent = back,
                    isDefined = change != null,
                    smartResult = safeSmart
                )
            }
        }
    }

    fun calculatePercentage(
        mode: PercentageMode,
        valX: Double,
        valY: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        return when (mode) {
            PercentageMode.PERCENT_OF_Y -> {
                val result = (valX / 100.0) * valY
                SmartResult(
                    calculatorType = "PERCENTAGE",
                    title = "Percentage Calculator",
                    primaryResult = formatNum(result),
                    primaryLabel = "${formatNum(valX, 1)}% of ${formatNum(valY)}",
                    supportingMetrics = listOf(
                        SupportingMetric("Percentage (X)", "${formatNum(valX, 1)}%"),
                        SupportingMetric("Base Value (Y)", formatNum(valY)),
                        SupportingMetric("Calculated Portion", formatNum(result))
                    ),
                    interpretation = "${formatNum(valX, 1)}% of ${formatNum(valY)} equals ${formatNum(result)}.",
                    recommendation = "Useful for calculating tax rates, tip amounts, commissions, or equity split slices.",
                    formula = "Result = (X ÷ 100) × Y",
                    workedExample = """
                        1. X = ${formatNum(valX, 1)}%
                        2. Y = ${formatNum(valY)}
                        3. Calculation: (${formatNum(valX, 1)} ÷ 100) × ${formatNum(valY)} = ${formatNum(result)}
                    """.trimIndent()
                )
            }
            PercentageMode.X_IS_WHAT_PERCENT -> {
                val percentResult = if (valY != 0.0) (valX / valY) * 100.0 else 0.0
                SmartResult(
                    calculatorType = "PERCENTAGE",
                    title = "Percentage Share",
                    primaryResult = "${formatNum(percentResult, 2)}%",
                    primaryLabel = "${formatNum(valX)} as % of ${formatNum(valY)}",
                    supportingMetrics = listOf(
                        SupportingMetric("Part Value (X)", formatNum(valX)),
                        SupportingMetric("Total Value (Y)", formatNum(valY)),
                        SupportingMetric("Share Ratio", "${formatNum(percentResult, 2)}%")
                    ),
                    interpretation = "${formatNum(valX)} represents ${formatNum(percentResult, 2)}% of total value ${formatNum(valY)}.",
                    recommendation = "Ideal for market share, portfolio allocation weight, or budget category breakdowns.",
                    formula = "Percentage % = (X ÷ Y) × 100",
                    workedExample = """
                        1. Part Value (X): ${formatNum(valX)}
                        2. Total Value (Y): ${formatNum(valY)}
                        3. Calculation: (${formatNum(valX)} ÷ ${formatNum(valY)}) × 100 = ${formatNum(percentResult, 2)}%
                    """.trimIndent()
                )
            }
            PercentageMode.PERCENT_CHANGE -> {
                val difference = valY - valX
                val changePercent = if (valX != 0.0) (difference / valX) * 100.0 else 0.0
                val isIncrease = difference >= 0

                SmartResult(
                    calculatorType = "PERCENTAGE",
                    title = "Percentage Change",
                    primaryResult = "${if (isIncrease) "+" else ""}${formatNum(changePercent, 2)}%",
                    primaryLabel = if (isIncrease) "Percentage Increase" else "Percentage Decrease",
                    supportingMetrics = listOf(
                        SupportingMetric("Original Value (X)", formatNum(valX)),
                        SupportingMetric("New Value (Y)", formatNum(valY)),
                        SupportingMetric("Absolute Difference", "${if (isIncrease) "+" else ""}${formatNum(difference)}", if (isIncrease) "Gain" else "Drop")
                    ),
                    interpretation = "Moving from ${formatNum(valX)} to ${formatNum(valY)} represents a ${if (isIncrease) "growth increase" else "reduction drop"} of ${formatNum(abs(changePercent), 2)}% (Difference: ${formatNum(difference)}).",
                    recommendation = "Track revenue growth, inflation changes, cost variances, or price adjustments over time.",
                    formula = "Change % = [(Y - X) ÷ X] × 100",
                    workedExample = """
                        1. Original (X): ${formatNum(valX)}
                        2. New (Y): ${formatNum(valY)}
                        3. Absolute Variance: ${formatNum(valY)} - ${formatNum(valX)} = ${formatNum(difference)}
                        4. Change %: (${formatNum(difference)} ÷ ${formatNum(valX)}) × 100 = ${formatNum(changePercent, 2)}%
                    """.trimIndent()
                )
            }
        }
    }

    private fun formatNum(value: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(value)
    }
}
