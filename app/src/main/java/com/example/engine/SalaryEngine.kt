package com.example.engine

import java.text.NumberFormat
import java.util.Locale

data class SalaryComputation(
    val monthlyGross: Double,
    val annualGross: Double,
    val taxPercentage: Double,
    val pensionPercentage: Double,
    val monthlyTax: Double,
    val annualTax: Double,
    val monthlyPension: Double,
    val annualPension: Double,
    val annualBonus: Double,
    val annualNetPay: Double,
    val monthlyNetPay: Double,
    val totalAnnualCompensation: Double,
    val currencySymbol: String,
    val smartResult: SmartResult
)

object SalaryEngine {

    fun computeSalary(
        grossAmount: Double,
        isAnnualInput: Boolean,
        taxPercentage: Double,
        pensionPercentage: Double,
        bonusAmount: Double,
        currencySymbol: String = "$"
    ): SalaryComputation {
        val annualGross = if (isAnnualInput) grossAmount else grossAmount * 12.0
        val monthlyGross = annualGross / 12.0

        val annualTax = annualGross * (taxPercentage / 100.0)
        val monthlyTax = annualTax / 12.0

        val annualPension = annualGross * (pensionPercentage / 100.0)
        val monthlyPension = annualPension / 12.0

        val annualNetWithoutBonus = annualGross - annualTax - annualPension
        val annualNetTotal = annualNetWithoutBonus + bonusAmount
        val monthlyNetTotal = annualNetTotal / 12.0
        val totalCompensation = annualGross + bonusAmount

        val smart = calculateSalary(
            grossAmount = grossAmount,
            isAnnualInput = isAnnualInput,
            taxPercentage = taxPercentage,
            pensionPercentage = pensionPercentage,
            bonusAmount = bonusAmount,
            currencySymbol = currencySymbol
        )

        return SalaryComputation(
            monthlyGross = monthlyGross,
            annualGross = annualGross,
            taxPercentage = taxPercentage,
            pensionPercentage = pensionPercentage,
            monthlyTax = monthlyTax,
            annualTax = annualTax,
            monthlyPension = monthlyPension,
            annualPension = annualPension,
            annualBonus = bonusAmount,
            annualNetPay = annualNetTotal,
            monthlyNetPay = monthlyNetTotal,
            totalAnnualCompensation = totalCompensation,
            currencySymbol = currencySymbol,
            smartResult = smart
        )
    }

    fun calculateSalary(
        grossAmount: Double,
        isAnnualInput: Boolean,
        taxPercentage: Double,
        pensionPercentage: Double,
        bonusAmount: Double,
        currencySymbol: String = "$"
    ): SmartResult {
        val annualGross = if (isAnnualInput) grossAmount else grossAmount * 12.0
        val monthlyGross = annualGross / 12.0

        val annualTax = annualGross * (taxPercentage / 100.0)
        val monthlyTax = annualTax / 12.0

        val annualPension = annualGross * (pensionPercentage / 100.0)
        val monthlyPension = annualPension / 12.0

        val annualNetWithoutBonus = annualGross - annualTax - annualPension
        val annualNetTotal = annualNetWithoutBonus + bonusAmount
        val monthlyNetTotal = annualNetTotal / 12.0

        val annualDeductions = annualTax + annualPension

        return SmartResult(
            calculatorType = "SALARY",
            title = "Salary Breakdown Calculator",
            primaryResult = "$currencySymbol${formatNum(monthlyNetTotal)} / mo",
            primaryLabel = "Estimated Net Monthly Take-Home",
            supportingMetrics = listOf(
                SupportingMetric("Annual Net Pay", "$currencySymbol${formatNum(annualNetTotal)}"),
                SupportingMetric("Monthly Gross", "$currencySymbol${formatNum(monthlyGross)}"),
                SupportingMetric("Monthly Tax ($taxPercentage%)", "$currencySymbol${formatNum(monthlyTax)}"),
                SupportingMetric("Monthly Pension ($pensionPercentage%)", "$currencySymbol${formatNum(monthlyPension)}"),
                SupportingMetric("Annual Bonus", "$currencySymbol${formatNum(bonusAmount)}")
            ),
            interpretation = "Your gross salary of $currencySymbol${formatNum(monthlyGross)}/month is subject to $currencySymbol${formatNum(monthlyTax)} tax ($taxPercentage%) and $currencySymbol${formatNum(monthlyPension)} pension ($pensionPercentage%). Including annual bonuses, your net take-home pay is estimated at $currencySymbol${formatNum(monthlyNetTotal)} per month.",
            recommendation = "Check if additional pre-tax benefits (like health savings or voluntary pension contributions) can be deducted to reduce your tax burden.",
            formula = "Monthly Net = (Annual Gross - Tax - Pension + Bonus) ÷ 12",
            workedExample = """
                1. Annual Gross Income: $currencySymbol${formatNum(annualGross)}
                2. Annual Tax Deduction ($taxPercentage%): $currencySymbol${formatNum(annualTax)}
                3. Annual Pension Deduction ($pensionPercentage%): $currencySymbol${formatNum(annualPension)}
                4. Total Annual Deductions: $currencySymbol${formatNum(annualDeductions)}
                5. Add Annual Bonus: $currencySymbol${formatNum(bonusAmount)}
                6. Annual Net Take-Home: $currencySymbol${formatNum(annualNetTotal)}
                7. Divided by 12 Months: $currencySymbol${formatNum(monthlyNetTotal)} / mo
            """.trimIndent()
        )
    }

    private fun formatNum(valNum: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.format(valNum)
    }
}
