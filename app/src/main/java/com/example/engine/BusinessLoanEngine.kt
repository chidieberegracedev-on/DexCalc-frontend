package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

data class BusinessLoanYearRow(
    val year: Int,
    val principalPaid: Double,
    val interestPaid: Double,
    val remainingBalance: Double
)

data class BusinessLoanComputation(
    val principal: Double,
    val annualRatePercent: Double,
    val monthlyRate: Double,
    val totalMonths: Int,
    val totalYearsRoundedUp: Int,
    val monthlyPayment: Double,
    val totalRepayment: Double,
    val totalInterest: Double,
    val interestRatioPercent: Double,
    val remainingBalanceSeries: List<Double>,
    val cumulativeInterestSeries: List<Double>,
    val yearlyRows: List<BusinessLoanYearRow>,
    val smartResult: SmartResult
)

object BusinessLoanEngine {

    fun calculateLoan(
        loanAmount: Double,
        annualInterestRatePercent: Double,
        loanTermYears: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        return computeLoanDetailed(
            loanAmount = loanAmount,
            annualInterestRatePercent = annualInterestRatePercent,
            loanTermYears = loanTermYears,
            currencySymbol = currencySymbol
        ).smartResult
    }

    fun computeLoanDetailed(
        loanAmount: Double,
        annualInterestRatePercent: Double,
        loanTermYears: Double,
        currencySymbol: String = "$"
    ): BusinessLoanComputation {
        if (loanAmount <= 0.0 || loanTermYears <= 0.0) {
            val emptySmart = SmartResult(
                calculatorType = "LOAN",
                title = "Business Loan Calculator",
                primaryResult = "${currencySymbol}0.00",
                primaryLabel = "Monthly Payment",
                supportingMetrics = emptyList(),
                interpretation = "Please enter valid positive numbers for Loan Amount and Loan Term.",
                recommendation = "Check input fields.",
                formula = "PMT = P × i ÷ (1 − (1 + i)^−n)",
                workedExample = "Enter loan parameters above to calculate payments."
            )
            return BusinessLoanComputation(
                principal = 0.0,
                annualRatePercent = annualInterestRatePercent.coerceAtLeast(0.0),
                monthlyRate = 0.0,
                totalMonths = 0,
                totalYearsRoundedUp = 0,
                monthlyPayment = 0.0,
                totalRepayment = 0.0,
                totalInterest = 0.0,
                interestRatioPercent = 0.0,
                remainingBalanceSeries = listOf(0.0),
                cumulativeInterestSeries = listOf(0.0),
                yearlyRows = emptyList(),
                smartResult = emptySmart
            )
        }

        val safeRatePercent = annualInterestRatePercent.coerceAtLeast(0.0)
        val totalMonths = (loanTermYears * 12.0).roundToInt().coerceIn(1, 600)
        val monthlyRate = safeRatePercent / 1200.0

        val monthlyPayment: Double = if (monthlyRate > 0.0) {
            loanAmount * monthlyRate / (1.0 - (1.0 + monthlyRate).pow(-totalMonths.toDouble()))
        } else {
            loanAmount / totalMonths.toDouble()
        }

        val totalRepayment = monthlyPayment * totalMonths
        val totalInterest = (totalRepayment - loanAmount).coerceAtLeast(0.0)
        val interestToPrincipalRatio = if (loanAmount > 0.0) (totalInterest / loanAmount) * 100.0 else 0.0
        val yearCount = ceil(totalMonths / 12.0).toInt().coerceAtLeast(1)

        var balance = loanAmount
        var cumulativeInterest = 0.0
        val balanceSeries = mutableListOf(loanAmount)
        val cumulativeInterestSeries = mutableListOf(0.0)
        val yearlyRows = mutableListOf<BusinessLoanYearRow>()

        var yearInterest = 0.0
        var yearPrincipal = 0.0

        for (month in 1..totalMonths) {
            val monthInterest = balance * monthlyRate
            val monthPrincipal = monthlyPayment - monthInterest
            balance -= monthPrincipal
            cumulativeInterest += monthInterest
            yearInterest += monthInterest
            yearPrincipal += monthPrincipal

            if (month % 12 == 0 || month == totalMonths) {
                val clampedBalance = max(0.0, balance)
                balanceSeries.add(clampedBalance)
                cumulativeInterestSeries.add(cumulativeInterest)
                yearlyRows.add(
                    BusinessLoanYearRow(
                        year = yearlyRows.size + 1,
                        principalPaid = yearPrincipal,
                        interestPaid = yearInterest,
                        remainingBalance = clampedBalance
                    )
                )
                yearInterest = 0.0
                yearPrincipal = 0.0
            }
        }

        val smartResult = SmartResult(
            calculatorType = "LOAN",
            title = "Business Loan Repayment",
            primaryResult = "$currencySymbol${formatNum(monthlyPayment)}/mo",
            primaryLabel = "Estimated Monthly Repayment",
            supportingMetrics = listOf(
                SupportingMetric("Total Repayment", "$currencySymbol${formatNum(totalRepayment)}"),
                SupportingMetric("Total Interest Paid", "$currencySymbol${formatNum(totalInterest)}", "Cost"),
                SupportingMetric("Principal Amount", "$currencySymbol${formatNum(loanAmount)}"),
                SupportingMetric("Interest Ratio", "${formatNum(interestToPrincipalRatio, 1)}%")
            ),
            interpretation = "For a $currencySymbol${formatNum(loanAmount)} business loan over ${formatTermDisplay(totalMonths)} at ${formatRateDisplay(safeRatePercent)}% APR, your monthly payment will be $currencySymbol${formatNum(monthlyPayment)}. Total interest paid over the loan term is $currencySymbol${formatNum(totalInterest)}.",
            recommendation = if (interestToPrincipalRatio > 50.0) {
                "Total interest exceeds 50% of your principal. Consider shortening the term or negotiating a lower APR to save on borrowing costs."
            } else {
                "Keep cash reserves that cover several months of repayments, so debt service never strains working capital. Lender fees are not included in this estimate."
            },
            formula = "PMT = P × i ÷ (1 − (1 + i)^−n)",
            workedExample = """
                1. Principal (P): $currencySymbol${formatNum(loanAmount)}
                2. Monthly Rate (i): ${formatNum(monthlyRate * 100, 4)}%
                3. Total Payments (n): $totalMonths months
                4. Monthly Payment (PMT): $currencySymbol${formatNum(monthlyPayment)}
                5. Total Cost: $currencySymbol${formatNum(totalRepayment)} ($currencySymbol${formatNum(totalInterest)} interest)
            """.trimIndent()
        )

        return BusinessLoanComputation(
            principal = loanAmount,
            annualRatePercent = safeRatePercent,
            monthlyRate = monthlyRate,
            totalMonths = totalMonths,
            totalYearsRoundedUp = yearCount,
            monthlyPayment = monthlyPayment,
            totalRepayment = totalRepayment,
            totalInterest = totalInterest,
            interestRatioPercent = interestToPrincipalRatio,
            remainingBalanceSeries = balanceSeries,
            cumulativeInterestSeries = cumulativeInterestSeries,
            yearlyRows = yearlyRows,
            smartResult = smartResult
        )
    }

    private fun formatTermDisplay(totalMonths: Int): String {
        return if (totalMonths % 12 != 0) {
            "$totalMonths months"
        } else {
            val yrs = totalMonths / 12
            "$yrs year${if (yrs == 1) "" else "s"}"
        }
    }

    private fun formatRateDisplay(rate: Double): String {
        return if (rate % 1.0 == 0.0) rate.toInt().toString() else rate.toString()
    }

    private fun formatNum(value: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(value)
    }
}
