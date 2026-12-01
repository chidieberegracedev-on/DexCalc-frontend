package com.example.engine

import com.example.ui.components.YearlyGrowthPoint
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.pow

data class CompoundInterestResult(
    val smartResult: SmartResult,
    val yearlyGrowthPoints: List<YearlyGrowthPoint>
)

data class CompoundInterestComputation(
    val principal: Double,
    val annualRatePercent: Double,
    val years: Int,
    val compoundingFrequency: Int,
    val monthlyContribution: Double,
    val effectiveMonthlyRate: Double,
    val effectiveAnnualYieldPercent: Double,
    val futureValue: Double,
    val totalContributions: Double,
    val totalRecurringContributions: Double,
    val totalInterestEarned: Double,
    val growthMultiplier: Double,
    val balanceSeries: List<Double>,
    val contributionSeries: List<Double>,
    val yearlyGrowthPoints: List<YearlyGrowthPoint>,
    val smartResult: SmartResult
)

object CompoundInterestEngine {

    fun calculateCompoundInterest(
        principal: Double,
        annualRatePercent: Double,
        years: Int,
        compoundingFrequency: Int, // 1 = Annually, 2 = Semi-Annually, 4 = Quarterly, 12 = Monthly, 365 = Daily
        monthlyContribution: Double,
        currencySymbol: String = "$"
    ): CompoundInterestResult {
        val comp = computeCompoundDetailed(
            principal = principal,
            annualRatePercent = annualRatePercent,
            years = years,
            compoundingFrequency = compoundingFrequency,
            monthlyContribution = monthlyContribution,
            currencySymbol = currencySymbol
        )
        return CompoundInterestResult(comp.smartResult, comp.yearlyGrowthPoints)
    }

    /**
     * Computes compound interest using the mathematically exact equivalent effective monthly rate
     * `im = (1 + r / n)^(n / 12) - 1` so all frequencies (1, 2, 4, 12, and 365/yr) compound accurately
     * with start-of-month contributions `(balance + monthlyContribution) * (1 + im)`.
     */
    fun computeCompoundDetailed(
        principal: Double,
        annualRatePercent: Double,
        years: Int,
        compoundingFrequency: Int,
        monthlyContribution: Double,
        currencySymbol: String = "$"
    ): CompoundInterestComputation {
        val safePrincipal = principal.coerceAtLeast(0.0)
        val safeRatePercent = annualRatePercent.coerceAtLeast(0.0)
        val safeYears = years.coerceIn(1, 50)
        val safeFreq = compoundingFrequency.coerceAtLeast(1)
        val safeContrib = monthlyContribution.coerceAtLeast(0.0)

        val r = safeRatePercent / 100.0
        val n = safeFreq.toDouble()
        val effectiveMonthlyRate = if (r > 0.0) {
            (1.0 + r / n).pow(n / 12.0) - 1.0
        } else {
            0.0
        }
        val effectiveAnnualYieldPercent = if (r > 0.0) {
            ((1.0 + r / n).pow(n) - 1.0) * 100.0
        } else {
            0.0
        }

        val totalMonths = safeYears * 12
        var currentBalance = safePrincipal
        var totalPrincipalContributed = safePrincipal

        val balanceSeries = mutableListOf(safePrincipal)
        val contributionSeries = mutableListOf(safePrincipal)
        val yearlyPoints = mutableListOf(YearlyGrowthPoint(0, safePrincipal, safePrincipal))

        for (month in 1..totalMonths) {
            currentBalance = (currentBalance + safeContrib) * (1.0 + effectiveMonthlyRate)
            totalPrincipalContributed += safeContrib

            if (month % 12 == 0) {
                val currentYear = month / 12
                balanceSeries.add(currentBalance)
                contributionSeries.add(totalPrincipalContributed)
                yearlyPoints.add(YearlyGrowthPoint(currentYear, totalPrincipalContributed, currentBalance))
            }
        }

        val totalInterestEarned = (currentBalance - totalPrincipalContributed).coerceAtLeast(0.0)
        val growthMultiplier = if (totalPrincipalContributed > 0.0) {
            currentBalance / totalPrincipalContributed
        } else {
            0.0
        }
        val totalRecurring = safeContrib * 12.0 * safeYears

        val smartResult = SmartResult(
            calculatorType = "COMPOUND",
            title = "Compound Interest Growth",
            primaryResult = "$currencySymbol${formatNum(currentBalance)}",
            primaryLabel = "Estimated Future Portfolio Balance",
            supportingMetrics = listOf(
                SupportingMetric("Total Contributions", "$currencySymbol${formatNum(totalPrincipalContributed)}"),
                SupportingMetric("Total Interest Earned", "$currencySymbol${formatNum(totalInterestEarned)}", "Gain"),
                SupportingMetric("Initial Deposit", "$currencySymbol${formatNum(safePrincipal)}"),
                SupportingMetric("Growth Multiplier", "${formatNum(growthMultiplier, 2)}x")
            ),
            interpretation = "Over $safeYears years at ${formatRateDisplay(safeRatePercent)}% with $currencySymbol${formatNum(safeContrib)} a month, your investment grows to $currencySymbol${formatNum(currentBalance)}. Of that, $currencySymbol${formatNum(totalInterestEarned)} is compound interest.",
            recommendation = "Reinvesting interest and contributing consistently speeds up compounding, especially in later years. Returns are not guaranteed, and this is an estimate.",
            formula = "Balance = (Balance + PMT) × (1 + r/n)^(n/12)",
            workedExample = """
                1. Initial Deposit (P): $currencySymbol${formatNum(safePrincipal)}
                2. Monthly Contribution (PMT): $currencySymbol${formatNum(safeContrib)}/mo
                3. Total Contributions Over $safeYears Yrs: $currencySymbol${formatNum(totalPrincipalContributed)}
                4. Interest Accrued: $currencySymbol${formatNum(totalInterestEarned)}
                5. Total Portfolio Value: $currencySymbol${formatNum(currentBalance)}
            """.trimIndent()
        )

        return CompoundInterestComputation(
            principal = safePrincipal,
            annualRatePercent = safeRatePercent,
            years = safeYears,
            compoundingFrequency = safeFreq,
            monthlyContribution = safeContrib,
            effectiveMonthlyRate = effectiveMonthlyRate,
            effectiveAnnualYieldPercent = effectiveAnnualYieldPercent,
            futureValue = currentBalance,
            totalContributions = totalPrincipalContributed,
            totalRecurringContributions = totalRecurring,
            totalInterestEarned = totalInterestEarned,
            growthMultiplier = growthMultiplier,
            balanceSeries = balanceSeries,
            contributionSeries = contributionSeries,
            yearlyGrowthPoints = yearlyPoints,
            smartResult = smartResult
        )
    }

    private fun formatRateDisplay(rate: Double): String {
        return if (rate % 1.0 == 0.0) rate.toInt().toString() else rate.toString()
    }

    private fun formatNum(valNum: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(valNum)
    }
}
