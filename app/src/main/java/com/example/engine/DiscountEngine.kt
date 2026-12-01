package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

data class DiscountLevelRow(
    val ratePercent: Double,
    val youPay: Double,
    val youSave: Double,
    val isCurrentRate: Boolean
)

data class DiscountComputationDetails(
    val originalPrice: Double,
    val discountPercent: Double,
    val savingsAmount: Double,
    val finalPrice: Double,
    val payPercent: Double,
    val comparisonLevels: List<DiscountLevelRow>,
    val smartResult: SmartResult
)

object DiscountEngine {

    fun computeDiscountDetailed(
        originalPrice: Double,
        discountPercent: Double,
        currencySymbol: String = "$"
    ): DiscountComputationDetails {
        val safePrice = originalPrice.coerceAtLeast(0.0)
        val clampedRate = discountPercent.coerceIn(0.0, 100.0)
        val savings = safePrice * (clampedRate / 100.0)
        val finalPrice = (safePrice - savings).coerceAtLeast(0.0)
        val payPercent = (100.0 - clampedRate).coerceIn(0.0, 100.0)

        val rawLevels = listOf(10.0, 20.0, 25.0, 30.0, 40.0, 50.0, clampedRate)
            .filter { it > 0.0 && it <= 100.0 }
            .sorted()
        val distinctLevels = mutableListOf<Double>()
        for (lvl in rawLevels) {
            if (distinctLevels.none { abs(it - lvl) < 1e-4 }) {
                distinctLevels.add(lvl)
            }
        }
        val comparisonLevels = distinctLevels.map { lvl ->
            val saveAmt = safePrice * (lvl / 100.0)
            val payAmt = (safePrice - saveAmt).coerceAtLeast(0.0)
            DiscountLevelRow(
                ratePercent = lvl,
                youPay = payAmt,
                youSave = saveAmt,
                isCurrentRate = abs(lvl - clampedRate) < 1e-4
            )
        }

        val smart = calculateDiscount(
            originalPrice = safePrice,
            discountPercent = clampedRate,
            currencySymbol = currencySymbol
        )

        return DiscountComputationDetails(
            originalPrice = safePrice,
            discountPercent = clampedRate,
            savingsAmount = savings,
            finalPrice = finalPrice,
            payPercent = payPercent,
            comparisonLevels = comparisonLevels,
            smartResult = smart
        )
    }

    fun calculateDiscount(
        originalPrice: Double,
        discountPercent: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        if (originalPrice < 0 || discountPercent < 0) {
            return SmartResult(
                calculatorType = "DISCOUNT",
                title = "Discount Calculator",
                primaryResult = "${currencySymbol}0.00",
                primaryLabel = "Final Price",
                supportingMetrics = emptyList(),
                interpretation = "Please enter valid non-negative numbers for price and discount rate.",
                recommendation = "Check input values.",
                formula = "Final Price = Price × (1 - Discount%) | Savings = Price × Discount%",
                workedExample = "Enter original price and discount % above."
            )
        }

        val savings = originalPrice * (discountPercent / 100.0)
        val finalPrice = (originalPrice - savings).coerceAtLeast(0.0)

        return SmartResult(
            calculatorType = "DISCOUNT",
            title = "Discount & Savings",
            primaryResult = "$currencySymbol${formatNum(finalPrice)}",
            primaryLabel = "Final Discounted Price",
            supportingMetrics = listOf(
                SupportingMetric("Total Savings", "$currencySymbol${formatNum(savings)}", "Saved"),
                SupportingMetric("Original List Price", "$currencySymbol${formatNum(originalPrice)}"),
                SupportingMetric("Discount Applied", "${formatNum(discountPercent, 1)}%"),
                SupportingMetric("Pay Percentage", "${formatNum(100.0 - discountPercent, 1)}%")
            ),
            interpretation = "With a ${formatNum(discountPercent, 1)}% discount on $currencySymbol${formatNum(originalPrice)}, you save $currencySymbol${formatNum(savings)} and pay a final price of $currencySymbol${formatNum(finalPrice)}.",
            recommendation = if (discountPercent >= 50) {
                "High discount (50%+ off). Verify product condition, return terms, or clearance finality before purchase."
            } else {
                "Smart price reduction. Compare across competitors or bulk tiers to maximize purchase savings."
            },
            formula = "Savings = Price × (Discount% ÷ 100) | Final Price = Price - Savings",
            workedExample = """
                1. Original Price: $currencySymbol${formatNum(originalPrice)}
                2. Discount Rate: ${formatNum(discountPercent, 1)}%
                3. Savings Amount: $currencySymbol${formatNum(originalPrice)} × ${formatNum(discountPercent, 1)}% = $currencySymbol${formatNum(savings)}
                4. Final Checkout Price: $currencySymbol${formatNum(originalPrice)} - $currencySymbol${formatNum(savings)} = $currencySymbol${formatNum(finalPrice)}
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
