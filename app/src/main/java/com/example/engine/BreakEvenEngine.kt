package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

data class BreakEvenComputation(
    val fixedCosts: Double,
    val variableCostPerUnit: Double,
    val sellingPricePerUnit: Double,
    val contributionMarginPerUnit: Double,
    val isReachable: Boolean,
    val exactUnits: Double,
    val breakEvenUnits: Long,
    val breakEvenRevenue: Double,
    val contributionMarginRatioPercent: Double,
    val maxChartUnits: Long,
    val smartResult: SmartResult
)

object BreakEvenEngine {

    fun computeBreakEvenDetailed(
        fixedCosts: Double,
        variableCostPerUnit: Double,
        sellingPricePerUnit: Double,
        currencySymbol: String = "$"
    ): BreakEvenComputation {
        val cm = sellingPricePerUnit - variableCostPerUnit
        val isReachable = cm > 0.0 && sellingPricePerUnit > 0.0
        val exactUnits = if (isReachable) (fixedCosts.coerceAtLeast(0.0) / cm) else 0.0
        val breakEvenUnits = if (isReachable) ceil((exactUnits - 1e-9).coerceAtLeast(0.0)).toLong() else 0L
        val breakEvenRevenue = breakEvenUnits * sellingPricePerUnit
        val marginRatio = if (sellingPricePerUnit > 0.0) (cm / sellingPricePerUnit) * 100.0 else 0.0
        val maxChartUnits = if (isReachable) max(10L, ceil(breakEvenUnits * 1.8).toLong()) else 10L
        val smartResult = calculateBreakEven(
            fixedCosts = fixedCosts,
            variableCostPerUnit = variableCostPerUnit,
            sellingPricePerUnit = sellingPricePerUnit,
            currencySymbol = currencySymbol
        )
        return BreakEvenComputation(
            fixedCosts = fixedCosts,
            variableCostPerUnit = variableCostPerUnit,
            sellingPricePerUnit = sellingPricePerUnit,
            contributionMarginPerUnit = cm,
            isReachable = isReachable,
            exactUnits = exactUnits,
            breakEvenUnits = breakEvenUnits,
            breakEvenRevenue = breakEvenRevenue,
            contributionMarginRatioPercent = marginRatio,
            maxChartUnits = maxChartUnits,
            smartResult = smartResult
        )
    }

    fun calculateBreakEven(
        fixedCosts: Double,
        variableCostPerUnit: Double,
        sellingPricePerUnit: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        val contributionMarginPerUnit = sellingPricePerUnit - variableCostPerUnit

        if (sellingPricePerUnit <= 0) {
            return SmartResult(
                calculatorType = "BREAKEVEN",
                title = "Break-even Analysis",
                primaryResult = "0 units",
                primaryLabel = "Break-even Volume",
                supportingMetrics = emptyList(),
                interpretation = "Selling price must be greater than zero.",
                recommendation = "Enter a valid selling price per unit.",
                formula = "Break-even Units = Fixed Costs / (Selling Price - Variable Cost)",
                workedExample = "Enter fixed overhead and unit costs above."
            )
        }

        if (contributionMarginPerUnit <= 0) {
            return SmartResult(
                calculatorType = "BREAKEVEN",
                title = "Break-even Analysis",
                primaryResult = "Impossible",
                primaryLabel = "Break-even Volume",
                supportingMetrics = listOf(
                    SupportingMetric("Selling Price", "$currencySymbol${formatNum(sellingPricePerUnit)}"),
                    SupportingMetric("Variable Cost", "$currencySymbol${formatNum(variableCostPerUnit)}"),
                    SupportingMetric("Contribution Margin", "$currencySymbol${formatNum(contributionMarginPerUnit)}", "Loss")
                ),
                interpretation = "Selling price ($currencySymbol${formatNum(sellingPricePerUnit)}) is less than or equal to variable cost ($currencySymbol${formatNum(variableCostPerUnit)}). You lose money on every unit sold!",
                recommendation = "Increase selling price or reduce unit variable costs immediately.",
                formula = "Break-even Units = Fixed Costs / (Selling Price - Variable Cost)",
                workedExample = "Cannot reach break-even with negative or zero unit contribution margin."
            )
        }

        val exactUnits = fixedCosts / contributionMarginPerUnit
        val breakEvenUnits = ceil(exactUnits).toLong()
        val breakEvenRevenue = breakEvenUnits * sellingPricePerUnit
        val marginRatioPercent = (contributionMarginPerUnit / sellingPricePerUnit) * 100.0

        return SmartResult(
            calculatorType = "BREAKEVEN",
            title = "Break-even Analysis",
            primaryResult = "${formatNum(breakEvenUnits.toDouble(), 0)} units",
            primaryLabel = "Required Break-Even Sales Volume",
            supportingMetrics = listOf(
                SupportingMetric("Break-Even Revenue", "$currencySymbol${formatNum(breakEvenRevenue)}"),
                SupportingMetric("Fixed Overhead", "$currencySymbol${formatNum(fixedCosts)}"),
                SupportingMetric("Unit Contribution Margin", "$currencySymbol${formatNum(contributionMarginPerUnit)}"),
                SupportingMetric("Contribution Margin Ratio", "${formatNum(marginRatioPercent, 1)}%")
            ),
            interpretation = "To cover total fixed overhead of $currencySymbol${formatNum(fixedCosts)}, you must sell at least ${formatNum(breakEvenUnits.toDouble(), 0)} units at $currencySymbol${formatNum(sellingPricePerUnit)} per unit ($currencySymbol${formatNum(breakEvenRevenue)} total gross revenue).",
            recommendation = "Every unit sold beyond $breakEvenUnits units generates $currencySymbol${formatNum(contributionMarginPerUnit)} in pure net profit.",
            formula = "Break-even Units = Fixed Costs / (Selling Price - Variable Cost) | Break-even Revenue = Units × Selling Price",
            workedExample = """
                1. Fixed Costs: $currencySymbol${formatNum(fixedCosts)}
                2. Unit Selling Price: $currencySymbol${formatNum(sellingPricePerUnit)}
                3. Unit Variable Cost: $currencySymbol${formatNum(variableCostPerUnit)}
                4. Unit Contribution Margin: $currencySymbol${formatNum(sellingPricePerUnit)} - $currencySymbol${formatNum(variableCostPerUnit)} = $currencySymbol${formatNum(contributionMarginPerUnit)}
                5. Break-Even Units: $currencySymbol${formatNum(fixedCosts)} ÷ $currencySymbol${formatNum(contributionMarginPerUnit)} = ${formatNum(exactUnits, 2)} ≈ $breakEvenUnits units
                6. Break-Even Sales Target: $breakEvenUnits × $currencySymbol${formatNum(sellingPricePerUnit)} = $currencySymbol${formatNum(breakEvenRevenue)}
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
