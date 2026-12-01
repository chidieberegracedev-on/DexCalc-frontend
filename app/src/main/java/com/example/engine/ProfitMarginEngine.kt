package com.example.engine

import java.text.NumberFormat
import java.util.Locale

data class ProfitMarginComputation(
    val revenue: Double,
    val cost: Double,
    val grossProfit: Double,
    val marginPercent: Double,
    val markupPercent: Double?,
    val statusLabel: String,
    val smartResult: SmartResult
)

object ProfitMarginEngine {

    fun computeMarginDetailed(
        revenue: Double,
        cost: Double,
        currencySymbol: String = "$"
    ): ProfitMarginComputation {
        val grossProfit = revenue - cost
        val marginPercent = if (revenue > 0.0) (grossProfit / revenue) * 100.0 else 0.0
        val markupPercent = if (cost > 0.0) (grossProfit / cost) * 100.0 else null
        val statusLabel = when {
            grossProfit < 0.0 -> "Operating at a loss"
            marginPercent < 15.0 -> "Thin margin"
            marginPercent <= 40.0 -> "Healthy range"
            else -> "Strong margin"
        }
        val smartResult = calculateMargin(
            revenue = revenue,
            cost = cost,
            currencySymbol = currencySymbol
        )
        return ProfitMarginComputation(
            revenue = revenue,
            cost = cost,
            grossProfit = grossProfit,
            marginPercent = marginPercent,
            markupPercent = markupPercent,
            statusLabel = statusLabel,
            smartResult = smartResult
        )
    }

    fun calculateMargin(
        revenue: Double,
        cost: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        val profit = revenue - cost
        val marginPercent = if (revenue > 0) (profit / revenue) * 100.0 else 0.0
        val markupPercent = if (cost > 0) (profit / cost) * 100.0 else 0.0

        val isProfitable = profit >= 0

        return SmartResult(
            calculatorType = "MARGIN",
            title = "Profit Margin Analysis",
            primaryResult = "${formatNum(marginPercent, 1)}%",
            primaryLabel = "Gross Profit Margin",
            supportingMetrics = listOf(
                SupportingMetric("Net Profit Amount", "$currencySymbol${formatNum(profit)}", if (isProfitable) "Profit" else "Loss"),
                SupportingMetric("Markup Percentage", "${formatNum(markupPercent, 1)}%"),
                SupportingMetric("Total Revenue", "$currencySymbol${formatNum(revenue)}"),
                SupportingMetric("Cost of Goods (COGS)", "$currencySymbol${formatNum(cost)}")
            ),
            interpretation = if (isProfitable) {
                "For every ${currencySymbol}100 in revenue, your business retains $currencySymbol${formatNum(marginPercent, 1)} in gross profit ($currencySymbol${formatNum(profit)} total profit on $currencySymbol${formatNum(cost)} cost)."
            } else {
                "Your cost ($currencySymbol${formatNum(cost)}) exceeds revenue ($currencySymbol${formatNum(revenue)}), resulting in a net loss of $currencySymbol${formatNum(-profit)} (Negative Margin: ${formatNum(marginPercent, 1)}%)."
            },
            recommendation = when {
                marginPercent < 0 -> "URGENT: Review pricing or supplier costs immediately to avoid operating deficits."
                marginPercent < 15 -> "Thin margin (<15%). Ensure high sales volume and strict control over operating expenses."
                marginPercent in 15.0..40.0 -> "Healthy healthy profit margin (15%–40%), typical for retail and product businesses."
                else -> "Strong high-yield margin (>40%), typical for software, premium services, or high-value products."
            },
            formula = "Margin % = (Revenue - Cost) / Revenue × 100 | Markup % = (Revenue - Cost) / Cost × 100",
            workedExample = """
                1. Total Revenue: $currencySymbol${formatNum(revenue)}
                2. Cost of Goods (COGS): $currencySymbol${formatNum(cost)}
                3. Gross Profit: $currencySymbol${formatNum(revenue)} - $currencySymbol${formatNum(cost)} = $currencySymbol${formatNum(profit)}
                4. Margin %: ($currencySymbol${formatNum(profit)} ÷ $currencySymbol${formatNum(revenue)}) × 100 = ${formatNum(marginPercent, 2)}%
                5. Markup %: ($currencySymbol${formatNum(profit)} ÷ $currencySymbol${formatNum(cost)}) × 100 = ${formatNum(markupPercent, 2)}%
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
