package com.example.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow

data class MortgageAmortizationYear(
    val year: Int,
    val startingBalance: Double,
    val principalPaid: Double,
    val interestPaid: Double,
    val endingBalance: Double
)

data class MortgageCalculationDetails(
    val homePrice: Double,
    val downPayment: Double,
    val downPaymentPercent: Double,
    val isDownCapped: Boolean,
    val loanAmount: Double,
    val loanTermYears: Int,
    val totalScheduledMonths: Int,
    val actualPayoffMonths: Int,
    val annualInterestRate: Double,
    val monthlyRate: Double,
    val monthlyPrincipalInterest: Double,
    val monthlyPropertyTax: Double,
    val monthlyInsurance: Double,
    val monthlyPMI: Double,
    val pmiDropOffMonth: Int?,
    val totalPmiPaid: Double,
    val monthlyHOA: Double,
    val monthlyEscrowTotal: Double,
    val extraMonthlyPayment: Double,
    val totalMonthlyPITI: Double,
    val requiredMonthlyIncome28: Double,
    val requiredAnnualIncome28: Double,
    val totalInterestPaid: Double,
    val baseTermInterest: Double,
    val totalLoanCost: Double,
    val ltvPercent: Double,
    val interestSavedWithExtra: Double,
    val monthsSavedWithExtra: Int,
    val altTermYears: Int,
    val altTermMonthlyPITI: Double,
    val altTermTotalInterest: Double,
    val remainingBalanceSeries: List<Double>,
    val cumulativeInterestSeries: List<Double>,
    val schedule: List<MortgageAmortizationYear>,
    val smartResult: SmartResult
)

object MortgageEngine {

    fun computeMortgageDetailed(
        homePrice: Double,
        downPayment: Double,
        loanTermYears: Int = 30,
        annualInterestRatePercent: Double = 6.5,
        propertyTaxAnnual: Double = 0.0,
        insuranceAnnual: Double = 0.0,
        hoaMonthly: Double = 0.0,
        pmiRatePercent: Double = 0.75,
        extraMonthlyPayment: Double = 0.0,
        currencySymbol: String = "$"
    ): MortgageCalculationDetails {
        val safePrice = homePrice.coerceAtLeast(0.0)
        val rawDown = downPayment.coerceAtLeast(0.0)
        val isDownCapped = rawDown > safePrice && safePrice > 0.0
        val effectiveDown = rawDown.coerceIn(0.0, safePrice)
        val loanAmount = (safePrice - effectiveDown).coerceAtLeast(0.0)
        val safeRate = annualInterestRatePercent.coerceAtLeast(0.0)
        val monthlyRate = safeRate / 1200.0
        val clampedYears = loanTermYears.coerceIn(1, 50)
        val scheduledMonths = (clampedYears * 12).coerceIn(1, 600)
        val extra = extraMonthlyPayment.coerceAtLeast(0.0)

        fun calcPi(loan: Double, months: Int): Double {
            if (loan <= 0.0) return 0.0
            return if (monthlyRate > 0.0) {
                loan * monthlyRate / (1.0 - (1.0 + monthlyRate).pow(-months.toDouble()))
            } else {
                loan / months.toDouble()
            }
        }

        val monthlyPI = calcPi(loanAmount, scheduledMonths)
        val monthlyTax = propertyTaxAnnual.coerceAtLeast(0.0) / 12.0
        val monthlyIns = insuranceAnnual.coerceAtLeast(0.0) / 12.0
        val monthlyHoa = hoaMonthly.coerceAtLeast(0.0)
        val pmiMonthly = if (safePrice > 0.0 && loanAmount > 0.8 * safePrice) {
            loanAmount * (pmiRatePercent.coerceAtLeast(0.0) / 1200.0)
        } else {
            0.0
        }

        var balance = loanAmount
        var month = 0
        var totalInterest = 0.0
        var totalPmiPaid = 0.0
        var pmiDropOffMonth: Int? = null
        var yearPrincipal = 0.0
        var yearInterest = 0.0
        var cumulativeInterest = 0.0
        var yearStartBalance = balance

        val balSeries = mutableListOf(loanAmount)
        val cumIntSeries = mutableListOf(0.0)
        val yearlyRows = mutableListOf<MortgageAmortizationYear>()

        while (balance > 0.005 && month < 720) {
            val interestForMonth = balance * monthlyRate
            val paymentApplied = min(balance + interestForMonth, monthlyPI + extra)
            val principalForMonth = (paymentApplied - interestForMonth).coerceAtLeast(0.0)

            if (pmiMonthly > 0.0) {
                if (balance > 0.8 * safePrice) {
                    totalPmiPaid += pmiMonthly
                } else if (pmiDropOffMonth == null) {
                    pmiDropOffMonth = month
                }
            }

            balance = (balance - principalForMonth).coerceAtLeast(0.0)
            totalInterest += interestForMonth
            cumulativeInterest += interestForMonth
            month++
            yearPrincipal += principalForMonth
            yearInterest += interestForMonth

            if (month % 12 == 0) {
                balSeries.add(balance)
                cumIntSeries.add(cumulativeInterest)
                yearlyRows.add(
                    MortgageAmortizationYear(
                        year = month / 12,
                        startingBalance = yearStartBalance,
                        principalPaid = yearPrincipal,
                        interestPaid = yearInterest,
                        endingBalance = balance
                    )
                )
                yearStartBalance = balance
                yearPrincipal = 0.0
                yearInterest = 0.0
            }
        }

        if (month % 12 != 0) {
            balSeries.add(balance)
            cumIntSeries.add(cumulativeInterest)
            yearlyRows.add(
                MortgageAmortizationYear(
                    year = (month + 11) / 12,
                    startingBalance = yearStartBalance,
                    principalPaid = yearPrincipal,
                    interestPaid = yearInterest,
                    endingBalance = balance
                )
            )
        }

        val monthlyEscrow = monthlyTax + monthlyIns + monthlyHoa
        val totalPiti = monthlyPI + monthlyEscrow + pmiMonthly
        val altYears = if (clampedYears == 15) 30 else 15
        val altMonths = altYears * 12
        val altPI = calcPi(loanAmount, altMonths)
        val altTotalInterest = (altPI * altMonths - loanAmount).coerceAtLeast(0.0)
        val altPiti = altPI + monthlyEscrow + pmiMonthly
        val baseInterest = (monthlyPI * scheduledMonths - loanAmount).coerceAtLeast(0.0)
        val interestSaved = (baseInterest - totalInterest).coerceAtLeast(0.0)
        val monthsSaved = (scheduledMonths - month).coerceAtLeast(0)
        val downPct = if (safePrice > 0.0) (effectiveDown / safePrice) * 100.0 else 0.0
        val ltvPct = if (safePrice > 0.0) (loanAmount / safePrice) * 100.0 else 0.0
        val lifetimeCost = safePrice + totalInterest + monthlyEscrow * month + totalPmiPaid

        val smart = calculateMortgage(
            homePrice = safePrice,
            downPayment = rawDown,
            loanTermYears = clampedYears,
            annualInterestRatePercent = safeRate,
            propertyTaxAnnual = propertyTaxAnnual.coerceAtLeast(0.0),
            insuranceAnnual = insuranceAnnual.coerceAtLeast(0.0),
            hoaMonthly = monthlyHoa,
            pmiRatePercent = pmiRatePercent.coerceAtLeast(0.0),
            extraMonthlyPayment = extra,
            currencySymbol = currencySymbol
        )

        return MortgageCalculationDetails(
            homePrice = safePrice,
            downPayment = effectiveDown,
            downPaymentPercent = downPct,
            isDownCapped = isDownCapped,
            loanAmount = loanAmount,
            loanTermYears = clampedYears,
            totalScheduledMonths = scheduledMonths,
            actualPayoffMonths = month,
            annualInterestRate = safeRate,
            monthlyRate = monthlyRate,
            monthlyPrincipalInterest = monthlyPI,
            monthlyPropertyTax = monthlyTax,
            monthlyInsurance = monthlyIns,
            monthlyPMI = pmiMonthly,
            pmiDropOffMonth = pmiDropOffMonth,
            totalPmiPaid = totalPmiPaid,
            monthlyHOA = monthlyHoa,
            monthlyEscrowTotal = monthlyEscrow,
            extraMonthlyPayment = extra,
            totalMonthlyPITI = totalPiti,
            requiredMonthlyIncome28 = totalPiti / 0.28,
            requiredAnnualIncome28 = (totalPiti / 0.28) * 12.0,
            totalInterestPaid = totalInterest,
            baseTermInterest = totalInterest + interestSaved,
            totalLoanCost = lifetimeCost,
            ltvPercent = ltvPct,
            interestSavedWithExtra = interestSaved,
            monthsSavedWithExtra = monthsSaved,
            altTermYears = altYears,
            altTermMonthlyPITI = altPiti,
            altTermTotalInterest = altTotalInterest,
            remainingBalanceSeries = balSeries,
            cumulativeInterestSeries = cumIntSeries,
            schedule = yearlyRows,
            smartResult = smart
        )
    }

    fun calculateMortgage(
        homePrice: Double,
        downPayment: Double,
        loanTermYears: Int = 30,
        annualInterestRatePercent: Double = 6.5,
        propertyTaxAnnual: Double = 0.0,
        insuranceAnnual: Double = 0.0,
        hoaMonthly: Double = 0.0,
        pmiRatePercent: Double = 0.75,
        extraMonthlyPayment: Double = 0.0,
        currencySymbol: String = "$"
    ): SmartResult {
        if (homePrice <= 0 || loanTermYears <= 0) {
            return SmartResult(
                calculatorType = "MORTGAGE",
                title = "Mortgage & PITI Calculator",
                primaryResult = "${currencySymbol}0.00/mo",
                primaryLabel = "Monthly Payment (PITI)",
                supportingMetrics = emptyList(),
                interpretation = "Please enter valid positive values for Home Price and Loan Term.",
                recommendation = "Check input fields to compute your mortgage breakdown.",
                formula = "M = P [ r(1+r)^n ] / [ (1+r)^n – 1 ] + Taxes + Insurance + PMI + HOA",
                workedExample = "Enter your purchase price and down payment above to calculate monthly PITI."
            )
        }

        val effectiveDownPayment = downPayment.coerceIn(0.0, homePrice)
        val loanAmount = (homePrice - effectiveDownPayment).coerceAtLeast(0.0)
        val downPaymentPct = if (homePrice > 0) (effectiveDownPayment / homePrice) * 100.0 else 0.0
        val ltv = 100.0 - downPaymentPct

        val totalMonths = loanTermYears * 12
        val monthlyRate = annualInterestRatePercent / 100.0 / 12.0

        val monthlyPI: Double = if (loanAmount <= 0.0) {
            0.0
        } else if (monthlyRate > 0) {
            val factor = (1 + monthlyRate).pow(totalMonths.toDouble())
            loanAmount * (monthlyRate * factor) / (factor - 1)
        } else {
            loanAmount / totalMonths
        }

        val monthlyTax = propertyTaxAnnual / 12.0
        val monthlyInsurance = insuranceAnnual / 12.0
        val monthlyPMI = if (downPaymentPct < 20.0 && loanAmount > 0.0) {
            (loanAmount * (pmiRatePercent / 100.0)) / 12.0
        } else {
            0.0
        }

        val baseMonthlyPITI = monthlyPI + monthlyTax + monthlyInsurance + monthlyPMI + hoaMonthly
        val totalMonthlyPayment = baseMonthlyPITI + extraMonthlyPayment

        // Calculate schedule & potential payoff acceleration
        var balance = loanAmount
        var totalInterestNormal = 0.0
        var totalInterestWithExtra = 0.0
        var monthsWithExtra = 0
        val yearlySchedule = mutableListOf<MortgageAmortizationYear>()

        var currentYearPrincipal = 0.0
        var currentYearInterest = 0.0
        var yearStartBalance = balance

        for (m in 1..totalMonths) {
            if (balance <= 0.0) break

            val interestForMonth = balance * monthlyRate
            totalInterestNormal += interestForMonth

            val actualPrincipalPaid = (monthlyPI + extraMonthlyPayment - interestForMonth).coerceAtMost(balance)
            balance = (balance - actualPrincipalPaid).coerceAtLeast(0.0)
            totalInterestWithExtra += interestForMonth
            monthsWithExtra++

            currentYearPrincipal += actualPrincipalPaid
            currentYearInterest += interestForMonth

            if (m % 12 == 0 || balance <= 0.0 || m == totalMonths) {
                val yearNumber = (m + 11) / 12
                yearlySchedule.add(
                    MortgageAmortizationYear(
                        year = yearNumber,
                        startingBalance = yearStartBalance,
                        principalPaid = currentYearPrincipal,
                        interestPaid = currentYearInterest,
                        endingBalance = balance
                    )
                )
                yearStartBalance = balance
                currentYearPrincipal = 0.0
                currentYearInterest = 0.0
            }
        }

        val totalInterestPaid = if (extraMonthlyPayment > 0) totalInterestWithExtra else (monthlyPI * totalMonths - loanAmount).coerceAtLeast(0.0)
        val totalLoanCost = effectiveDownPayment + loanAmount + totalInterestPaid + (monthlyTax + monthlyInsurance + hoaMonthly) * (if (extraMonthlyPayment > 0) monthsWithExtra else totalMonths)
        val interestSaved = if (extraMonthlyPayment > 0) (totalInterestNormal - totalInterestWithExtra).coerceAtLeast(0.0) else 0.0

        val metrics = listOf(
            SupportingMetric("Principal & Interest", "$currencySymbol${formatNum(monthlyPI)}/mo"),
            SupportingMetric("Property Tax", "$currencySymbol${formatNum(monthlyTax)}/mo"),
            SupportingMetric("Homeowners Insurance", "$currencySymbol${formatNum(monthlyInsurance)}/mo"),
            SupportingMetric("PMI (Private Mortgage Ins.)", if (monthlyPMI > 0) "$currencySymbol${formatNum(monthlyPMI)}/mo" else "$0.00 (LTV ≤ 80%)", if (monthlyPMI > 0) "Cost" else "Good"),
            SupportingMetric("HOA / Condo Fee", "$currencySymbol${formatNum(hoaMonthly)}/mo"),
            SupportingMetric("Loan Amount (Principal)", "$currencySymbol${formatNum(loanAmount)}"),
            SupportingMetric("Down Payment", "$currencySymbol${formatNum(effectiveDownPayment)} (${formatNum(downPaymentPct, 1)}%)"),
            SupportingMetric("Loan-to-Value (LTV)", "${formatNum(ltv, 1)}%"),
            SupportingMetric("Total Interest Paid", "$currencySymbol${formatNum(totalInterestPaid)}", if (totalInterestPaid > loanAmount) "High" else null),
            SupportingMetric("Total Lifetime Cost", "$currencySymbol${formatNum(totalLoanCost)}")
        )

        val interpretation = buildString {
            append("For a $currencySymbol${formatNum(homePrice)} property with a $currencySymbol${formatNum(effectiveDownPayment)} (${formatNum(downPaymentPct, 1)}%) down payment, your total monthly PITI payment is $currencySymbol${formatNum(totalMonthlyPayment)}.")
            append(" Over $loanTermYears years at $annualInterestRatePercent% fixed APR, you will pay $currencySymbol${formatNum(totalInterestPaid)} in total borrowing interest.")
            if (monthlyPMI > 0) {
                append(" Private Mortgage Insurance (PMI) is active at $currencySymbol${formatNum(monthlyPMI)}/mo until your home equity reaches 20% (80% LTV).")
            }
            if (extraMonthlyPayment > 0 && interestSaved > 0) {
                val yearsSaved = (totalMonths - monthsWithExtra) / 12
                val remMonths = (totalMonths - monthsWithExtra) % 12
                append(" An extra $currencySymbol${formatNum(extraMonthlyPayment)}/mo shortens your loan by $yearsSaved yrs $remMonths mos and saves $currencySymbol${formatNum(interestSaved)} in interest!")
            }
        }

        val recommendation = buildString {
            if (downPaymentPct < 20.0) {
                append("• PMI Removal Strategy: Reach 20% equity ($currencySymbol${formatNum(homePrice * 0.20)}) to eliminate PMI and save $currencySymbol${formatNum(monthlyPMI * 12)}/year.\n")
            }
            append("• The 28% Rule: Ensure your total monthly housing cost ($currencySymbol${formatNum(totalMonthlyPayment)}) stays below 28% of your gross monthly income (recommended min. monthly income: $currencySymbol${formatNum(totalMonthlyPayment / 0.28)}).\n")
            if (loanTermYears == 30) {
                val p15 = calculate15YearPayment(loanAmount, annualInterestRatePercent)
                append("• 15-Year Comparison: A 15-year term would cost ~$currencySymbol${formatNum(p15 + monthlyTax + monthlyInsurance + hoaMonthly)}/mo but saves substantial cumulative interest.")
            } else {
                append("• Accelerated Equity: Your ${loanTermYears}-year term builds home equity substantially faster with lower lifetime interest.")
            }
        }

        val workedExample = """
            1. Home Purchase Price: $currencySymbol${formatNum(homePrice)}
            2. Down Payment (${formatNum(downPaymentPct, 1)}%): $currencySymbol${formatNum(effectiveDownPayment)}
            3. Loan Principal (P): $currencySymbol${formatNum(loanAmount)}
            4. Monthly Principal & Interest: $currencySymbol${formatNum(monthlyPI)}
            5. Monthly Taxes & Insurance: $currencySymbol${formatNum(monthlyTax + monthlyInsurance)}
            6. Monthly PMI & HOA: $currencySymbol${formatNum(monthlyPMI + hoaMonthly)}
            ------------------------------------------------
            Total Monthly Payment (PITI): $currencySymbol${formatNum(totalMonthlyPayment)}
            Total Interest over $loanTermYears Years: $currencySymbol${formatNum(totalInterestPaid)}
        """.trimIndent()

        return SmartResult(
            calculatorType = "MORTGAGE",
            title = "Mortgage & PITI Breakdown",
            primaryResult = "$currencySymbol${formatNum(totalMonthlyPayment)}/mo",
            primaryLabel = "Total Monthly Housing Cost (PITI)",
            supportingMetrics = metrics,
            interpretation = interpretation,
            recommendation = recommendation,
            formula = "M = P × [ r(1+r)^n ] / [ (1+r)^n – 1 ] + Property Tax + Insurance + PMI + HOA",
            workedExample = workedExample
        )
    }

    private fun calculate15YearPayment(principal: Double, annualRate: Double): Double {
        if (principal <= 0.0) return 0.0
        val r = annualRate / 100.0 / 12.0
        val n = 15 * 12.0
        if (r <= 0) return principal / n
        val factor = (1 + r).pow(n)
        return principal * (r * factor) / (factor - 1)
    }

    fun getAmortizationSchedule(
        homePrice: Double,
        downPayment: Double,
        loanTermYears: Int,
        annualInterestRatePercent: Double,
        extraMonthlyPayment: Double = 0.0
    ): List<MortgageAmortizationYear> {
        val effectiveDownPayment = downPayment.coerceIn(0.0, homePrice)
        var balance = (homePrice - effectiveDownPayment).coerceAtLeast(0.0)
        val totalMonths = loanTermYears * 12
        val monthlyRate = annualInterestRatePercent / 100.0 / 12.0

        val monthlyPI = if (balance <= 0.0) {
            0.0
        } else if (monthlyRate > 0) {
            val factor = (1 + monthlyRate).pow(totalMonths.toDouble())
            balance * (monthlyRate * factor) / (factor - 1)
        } else {
            balance / totalMonths
        }

        val yearlySchedule = mutableListOf<MortgageAmortizationYear>()
        var currentYearPrincipal = 0.0
        var currentYearInterest = 0.0
        var yearStartBalance = balance

        for (m in 1..totalMonths) {
            if (balance <= 0.0) break

            val interestForMonth = balance * monthlyRate
            val actualPrincipalPaid = (monthlyPI + extraMonthlyPayment - interestForMonth).coerceAtMost(balance)
            balance = (balance - actualPrincipalPaid).coerceAtLeast(0.0)

            currentYearPrincipal += actualPrincipalPaid
            currentYearInterest += interestForMonth

            if (m % 12 == 0 || balance <= 0.0 || m == totalMonths) {
                val yearNumber = (m + 11) / 12
                yearlySchedule.add(
                    MortgageAmortizationYear(
                        year = yearNumber,
                        startingBalance = yearStartBalance,
                        principalPaid = currentYearPrincipal,
                        interestPaid = currentYearInterest,
                        endingBalance = balance
                    )
                )
                yearStartBalance = balance
                currentYearPrincipal = 0.0
                currentYearInterest = 0.0
            }
        }
        return yearlySchedule
    }

    private fun formatNum(value: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(value)
    }
}
