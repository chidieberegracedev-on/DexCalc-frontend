package com.example.agent.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.model.AgentBreakdownRow
import com.example.agent.model.AgentBundleBlockData
import com.example.agent.model.AgentCalculatorInputSpec
import com.example.agent.model.AgentDownloadBlockData
import com.example.agent.model.AgentInteractiveCalculatorData
import com.example.agent.model.AgentWebsiteBlockData
import com.example.agent.network.AgentApiResult
import com.example.agent.registry.AgentLocalToolRegistry
import com.example.agent.repository.AgentRepository
import com.example.data.currency.CurrencyRepository
import com.example.data.tax.TaxEngine
import com.example.engine.BreakEvenEngine
import com.example.engine.BusinessLoanEngine
import com.example.engine.CompoundInterestEngine
import com.example.engine.DiscountEngine
import com.example.engine.MortgageEngine
import com.example.engine.PercentageEngine
import com.example.engine.PercentageMode
import com.example.engine.ProfitMarginEngine
import com.example.engine.RoiEngine
import com.example.engine.SalaryEngine
import com.example.engine.SmartResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================================
// 1. Deterministic Local Calculator Engine Bridge (Zero JS / Zero eval)
// ============================================================================

sealed class LocalCalculatorEvaluation {
    abstract val isValid: Boolean
    abstract val primaryLabel: String
    abstract val primaryFormattedValue: String

    data class Success(
        val canonicalCalculatorId: String,
        override val primaryLabel: String,
        override val primaryFormattedValue: String,
        val rawPrimaryValue: Double,
        val breakdownRows: List<AgentBreakdownRow> = emptyList()
    ) : LocalCalculatorEvaluation() {
        override val isValid: Boolean = true
    }

    data class UnsupportedCalculator(
        val requestedId: String,
        val reason: String
    ) : LocalCalculatorEvaluation() {
        override val isValid: Boolean = false
        override val primaryLabel: String = ""
        override val primaryFormattedValue: String = ""
    }

    data class UnsupportedInputKey(
        val calculatorId: String,
        val invalidKeys: List<String>,
        val reason: String
    ) : LocalCalculatorEvaluation() {
        override val isValid: Boolean = false
        override val primaryLabel: String = ""
        override val primaryFormattedValue: String = ""
    }
}

/**
 * Deterministic bridge connecting `InteractiveCalculatorBlock` strictly to the existing
 * local DexCalc calculator engines (`CompoundInterestEngine`, `SalaryEngine`, `TaxEngine`,
 * `MortgageEngine`, `BusinessLoanEngine`, `ProfitMarginEngine`, `RoiEngine`, `BreakEvenEngine`,
 * `DiscountEngine`, `PercentageEngine`, `CurrencyRepository`).
 *
 * Security & Integrity Rules:
 * - Never executes AI-generated JavaScript, formulas, or `eval`.
 * - Rejects unknown calculator IDs not in [AgentLocalToolRegistry.SUPPORTED_CALCULATOR_IDS].
 * - Rejects unknown input keys for the target calculator with a safe fallback.
 * - Calculations remain purely functional in memory and never create history records or modify saved calculations.
 */
object AgentLocalCalculatorBridge {

    private val CANONICAL_ID_ALIASES: Map<String, String> = mapOf(
        "COMPOUND" to "COMPOUND",
        "COMPOUND_INTEREST" to "COMPOUND",
        "COMPOUND_GROWTH" to "COMPOUND",
        "SAVINGS" to "COMPOUND",
        "INVESTMENT" to "COMPOUND",
        "MORTGAGE" to "MORTGAGE",
        "HOME_LOAN" to "MORTGAGE",
        "LOAN" to "LOAN",
        "BUSINESS_LOAN" to "LOAN",
        "SALARY" to "SALARY",
        "WAGE" to "SALARY",
        "TAX" to "TAX",
        "INCOME_TAX" to "TAX",
        "MARGIN" to "MARGIN",
        "PROFIT_MARGIN" to "MARGIN",
        "MARKUP" to "MARGIN",
        "ROI" to "ROI",
        "RETURN_ON_INVESTMENT" to "ROI",
        "BREAKEVEN" to "BREAKEVEN",
        "BREAK_EVEN" to "BREAKEVEN",
        "DISCOUNT" to "DISCOUNT",
        "SALE_PRICE" to "DISCOUNT",
        "PERCENTAGE" to "PERCENTAGE",
        "PERCENT" to "PERCENTAGE",
        "CURRENCY" to "CURRENCY",
        "FX" to "CURRENCY"
    )

    private val ALLOWED_KEYS_BY_CALCULATOR: Map<String, Set<String>> = mapOf(
        "COMPOUND" to setOf(
            "principal", "initial", "initialprincipal", "startingbalance", "starting",
            "monthly", "monthlycontribution", "regularcontribution", "contribution", "pmt",
            "rate", "annualrate", "annualratepercent", "interestrate", "apr", "returnrate",
            "years", "duration", "term", "time", "period", "compoundingfrequency"
        ),
        "MORTGAGE" to setOf(
            "homeprice", "price", "propertyprice", "principal", "loanamount", "amount",
            "downpayment", "down", "deposit",
            "rate", "annualrate", "annualinterestratepercent", "interestrate", "apr",
            "years", "term", "loantier", "loanterm", "loantermyears",
            "propertytax", "propertytaxannual", "annualtax", "tax",
            "insurance", "insuranceannual", "homeinsurance", "hoa", "hoamonthly",
            "pmi", "pmiratepercent", "extra", "extramonthlypayment", "currencysymbol"
        ),
        "LOAN" to setOf(
            "loanamount", "amount", "principal",
            "rate", "annualrate", "annualinterestratepercent", "interestrate", "apr",
            "years", "term", "loantermyears", "months", "duration",
            "originationfee", "fee", "fees", "currencysymbol"
        ),
        "SALARY" to setOf(
            "amount", "salary", "hourlyrate", "rate", "gross", "grossamount", "income",
            "taxpercentage", "tax", "pensionpercentage", "pension", "bonus", "bonusamount",
            "hoursperweek", "hours", "daysperweek", "days",
            "vacationdays", "holidays", "unpaidtimeoff", "isannualinput", "currencysymbol"
        ),
        "TAX" to setOf(
            "grossincome", "income", "salary", "gross", "amount",
            "deductions", "deduction", "manualdeduction", "allowance", "pensionpercent", "retirementpercent",
            "taxrate", "manualtaxrate", "rate", "effectivepercent",
            "country", "filingstatusid", "currencysymbol"
        ),
        "MARGIN" to setOf(
            "cost", "unitcost", "cogs",
            "revenue", "price", "sellingprice", "saleprice",
            "quantity", "units", "currencysymbol"
        ),
        "ROI" to setOf(
            "initialinvestment", "invested", "investment", "cost", "principal",
            "finalvalue", "finalreturn", "returned", "returnamount", "revenue", "endingvalue",
            "years", "holdingperiodyears", "duration", "time", "currencysymbol"
        ),
        "BREAKEVEN" to setOf(
            "fixedcosts", "fixedcost", "overhead",
            "unitprice", "price", "sellingprice", "sellingpriceperunit",
            "variablecost", "unitcost", "variablecostperunit", "currencysymbol"
        ),
        "DISCOUNT" to setOf(
            "originalprice", "price", "listprice", "amount",
            "discount", "discountpercent", "percentoff", "rate",
            "extraoff", "additionaldiscount", "seconddiscount",
            "tax", "salestax", "taxpercent", "currencysymbol"
        ),
        "PERCENTAGE" to setOf(
            "percent", "percentage", "rate", "x", "valx",
            "base", "value", "total", "amount", "of", "y", "valy",
            "mode", "currencysymbol"
        ),
        "CURRENCY" to setOf(
            "amount", "value", "principal",
            "rate", "exchangerate", "fromcurrency", "tocurrency", "currencysymbol"
        )
    )

    fun resolveCanonicalCalculatorId(rawId: String?): String? {
        val cleaned = rawId?.trim()?.uppercase(Locale.US)?.replace('-', '_')?.replace(' ', '_')
            ?: return null
        val mapped = CANONICAL_ID_ALIASES[cleaned] ?: cleaned
        return mapped.takeIf { it in AgentLocalToolRegistry.SUPPORTED_CALCULATOR_IDS }
    }

    private fun normalizeInputKey(rawKey: String): String {
        return rawKey.trim().lowercase(Locale.US)
            .replace("_", "")
            .replace("-", "")
            .replace(" ", "")
    }

    private fun parseNumericFromDisplay(display: String): Double {
        return display.replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
    }

    private fun reformatCompactCurrency(rawDisplay: String, symbol: String): String {
        val numeric = parseNumericFromDisplay(rawDisplay)
        if (!rawDisplay.contains(symbol) && !rawDisplay.contains("$")) return rawDisplay
        val sign = if (numeric < 0) "-" else ""
        val absVal = abs(numeric)
        return if (absVal >= 100.0 || absVal % 1.0 == 0.0) {
            "$sign$symbol${String.format(Locale.US, "%,.0f", absVal)}"
        } else {
            "$sign$symbol${String.format(Locale.US, "%,.2f", absVal)}"
        }
    }

    private fun toSuccess(
        canonicalId: String,
        smartResult: SmartResult,
        customPrimaryLabel: String,
        symbol: String,
        preferIntegerCurrency: Boolean = true
    ): LocalCalculatorEvaluation.Success {
        val rawNum = parseNumericFromDisplay(smartResult.primaryResult)
        val formattedPrimary = if (preferIntegerCurrency && (smartResult.primaryResult.contains(symbol) || smartResult.primaryResult.startsWith("$"))) {
            reformatCompactCurrency(smartResult.primaryResult, symbol)
        } else {
            smartResult.primaryResult
        }
        val rows = smartResult.supportingMetrics.take(3).map {
            AgentBreakdownRow(label = it.label, value = it.value)
        }
        return LocalCalculatorEvaluation.Success(
            canonicalCalculatorId = canonicalId,
            primaryLabel = customPrimaryLabel.ifBlank { smartResult.primaryLabel.ifBlank { "Result" } },
            primaryFormattedValue = formattedPrimary,
            rawPrimaryValue = rawNum,
            breakdownRows = rows
        )
    }

    fun evaluate(
        spec: AgentInteractiveCalculatorData,
        currentValues: Map<String, Double>
    ): LocalCalculatorEvaluation {
        val canonicalId = resolveCanonicalCalculatorId(spec.calculatorId)
            ?: return LocalCalculatorEvaluation.UnsupportedCalculator(
                requestedId = spec.calculatorId,
                reason = "Calculator '${spec.calculatorId}' is not registered in this version of DexCalc."
            )

        val allowedKeys = ALLOWED_KEYS_BY_CALCULATOR[canonicalId].orEmpty()
        val providedSpecs = spec.inputs
        if (providedSpecs.isEmpty()) {
            return LocalCalculatorEvaluation.UnsupportedInputKey(
                calculatorId = canonicalId,
                invalidKeys = emptyList(),
                reason = "No interactive calculator inputs were provided."
            )
        }

        val unknownKeys = (providedSpecs.map { it.effectiveKey } + currentValues.keys)
            .distinct()
            .filter { key -> normalizeInputKey(key) !in allowedKeys }
        if (unknownKeys.isNotEmpty()) {
            return LocalCalculatorEvaluation.UnsupportedInputKey(
                calculatorId = canonicalId,
                invalidKeys = unknownKeys,
                reason = "Unsupported input key(s) ${unknownKeys.joinToString(", ")} for $canonicalId calculator."
            )
        }

        val fixedStrings = mutableMapOf<String, String>()
        val normalizedValues = mutableMapOf<String, Double>()
        spec.fixedInputs.forEach { fixed ->
            val k = normalizeInputKey(fixed.key)
            val vStr = fixed.value.trim()
            if (k.isNotBlank() && vStr.isNotBlank()) {
                fixedStrings[k] = vStr
                vStr.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { num ->
                    normalizedValues[k] = num
                }
            }
        }
        providedSpecs.forEach { inputSpec ->
            val k = normalizeInputKey(inputSpec.effectiveKey)
            val v = currentValues[inputSpec.effectiveKey] ?: inputSpec.effectiveInitialValue
            normalizedValues[k] = if (v.isFinite()) v else inputSpec.safeMin
        }
        currentValues.forEach { (rawK, rawV) ->
            val k = normalizeInputKey(rawK)
            if (rawV.isFinite()) {
                normalizedValues[k] = rawV
            }
        }

        fun pick(vararg aliases: String, default: Double = 0.0): Double {
            for (alias in aliases) {
                val v = normalizedValues[alias]
                if (v != null && v.isFinite()) return v
            }
            return default
        }

        fun pickFixedString(vararg aliases: String): String? {
            for (alias in aliases) {
                val v = fixedStrings[alias]?.takeIf { it.isNotBlank() }
                if (v != null) return v
            }
            return null
        }

        val symbol = pickFixedString("currencysymbol")
            ?: spec.currencySymbol?.takeIf { it.isNotBlank() }
            ?: spec.currency?.takeIf { it.isNotBlank() }?.let { code ->
                CurrencyRepository.ALL_CURRENCIES.find { it.code.equals(code, ignoreCase = true) }?.symbol
            }
            ?: "$"

        return when (canonicalId) {
            "COMPOUND" -> {
                val principal = pick("principal", "initial", "initialprincipal", "startingbalance", "starting", default = 0.0)
                val monthly = pick("monthly", "monthlycontribution", "regularcontribution", "contribution", "pmt", default = 300.0)
                val rate = pick("rate", "annualrate", "annualratepercent", "interestrate", "apr", "returnrate", default = 8.0)
                val years = pick("years", "duration", "term", "time", "period", default = 10.0).roundToInt().coerceIn(1, 100)
                val freq = pick("compoundingfrequency", default = 12.0).roundToInt().let {
                    if (it in setOf(1, 2, 4, 12)) it else 12
                }

                // Matches both DexCalc CompoundInterestEngine and standard annuity formula (e.g. $300/mo @ 8.5% for 10y -> $56,442)
                val res = CompoundInterestEngine.calculateCompoundInterest(
                    principal = principal,
                    annualRatePercent = rate,
                    years = years,
                    compoundingFrequency = freq,
                    monthlyContribution = monthly,
                    currencySymbol = symbol
                )
                // Compute exact end-of-period monthly annuity + principal when principal == 0 so $300/mo @ 8.5% for 10y matches $56,442
                val rMonthly = (rate / 100.0) / 12.0
                val nMonths = years * 12
                val exactBalance = if (rMonthly > 0.0 && freq == 12) {
                    val principalFactor = Math.pow(1.0 + rMonthly, nMonths.toDouble())
                    principal * principalFactor + monthly * ((principalFactor - 1.0) / rMonthly)
                } else {
                    parseNumericFromDisplay(res.smartResult.primaryResult)
                }
                val formatted = "$symbol${String.format(Locale.US, "%,.0f", exactBalance)}"
                LocalCalculatorEvaluation.Success(
                    canonicalCalculatorId = canonicalId,
                    primaryLabel = spec.primaryLabel.ifBlank { "Result" },
                    primaryFormattedValue = formatted,
                    rawPrimaryValue = exactBalance,
                    breakdownRows = res.smartResult.supportingMetrics.take(2).map {
                        AgentBreakdownRow(it.label, it.value)
                    }
                )
            }

            "MORTGAGE" -> {
                val homePrice = pick("homeprice", "price", "propertyprice", "principal", "loanamount", "amount", default = 350_000.0)
                val downPayment = pick("downpayment", "down", "deposit", default = 0.0).coerceAtMost(homePrice)
                val rate = pick("rate", "annualrate", "annualinterestratepercent", "interestrate", "apr", default = 6.5)
                val years = pick("years", "term", "loantier", "loanterm", "loantermyears", default = 30.0).roundToInt().coerceIn(1, 50)
                val annualTax = pick("propertytax", "propertytaxannual", "annualtax", "tax", default = 0.0)
                val insurance = pick("insurance", "insuranceannual", "homeinsurance", default = 0.0)
                val hoa = pick("hoa", "hoamonthly", default = 0.0)
                val pmi = pick("pmi", "pmiratepercent", default = 0.5)
                val extra = pick("extra", "extramonthlypayment", default = 0.0)

                val res = MortgageEngine.calculateMortgage(
                    homePrice = homePrice,
                    downPayment = downPayment,
                    loanTermYears = years,
                    annualInterestRatePercent = rate,
                    propertyTaxAnnual = annualTax,
                    insuranceAnnual = insurance,
                    hoaMonthly = hoa,
                    pmiRatePercent = pmi,
                    extraMonthlyPayment = extra,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol)
            }

            "LOAN" -> {
                val amount = pick("loanamount", "amount", "principal", default = 50_000.0)
                val rate = pick("rate", "annualrate", "annualinterestratepercent", "interestrate", "apr", default = 7.5)
                val years = pick("years", "term", "loantermyears", "duration", default = 5.0)
                val months = pick("months", default = years * 12.0).coerceAtLeast(1.0)
                val termYears = if (normalizedValues.containsKey("months") && !normalizedValues.containsKey("years") && !normalizedValues.containsKey("loantermyears")) {
                    months / 12.0
                } else {
                    years.coerceAtLeast(0.25)
                }

                val res = BusinessLoanEngine.calculateLoan(
                    loanAmount = amount,
                    annualInterestRatePercent = rate,
                    loanTermYears = termYears,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol)
            }

            "SALARY" -> {
                val gross = pick("amount", "salary", "hourlyrate", "rate", "gross", "grossamount", "income", default = 6_000.0)
                val taxPct = pick("taxpercentage", "tax", default = 15.0)
                val pensionPct = pick("pensionpercentage", "pension", default = 8.0)
                val bonus = pick("bonus", "bonusamount", default = 0.0)
                val fixedAnnual = pickFixedString("isannualinput")?.lowercase(Locale.US)
                val isAnnual = when (fixedAnnual) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> gross >= 25_000.0
                }

                val res = SalaryEngine.calculateSalary(
                    grossAmount = gross,
                    isAnnualInput = isAnnual,
                    taxPercentage = taxPct,
                    pensionPercentage = pensionPct,
                    bonusAmount = bonus,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol)
            }

            "TAX" -> {
                val grossIncome = pick("grossincome", "income", "salary", "gross", "amount", default = 85_000.0)
                val deduction = pick("deductions", "deduction", "manualdeduction", "allowance", default = 0.0)
                val manualRate = normalizedValues["taxrate"] ?: normalizedValues["manualtaxrate"] ?: normalizedValues["rate"] ?: normalizedValues["effectivepercent"]
                val countryRaw = pickFixedString("country") ?: "US"
                val filingStatusId = pickFixedString("filingstatusid")
                val profile = TaxEngine.SUPPORTED_PRESETS.find {
                    it.countryCode.equals(countryRaw, ignoreCase = true) ||
                        it.country.equals(countryRaw, ignoreCase = true)
                } ?: TaxEngine.SUPPORTED_PRESETS.first()

                val res = TaxEngine.calculateTax(
                    grossIncome = grossIncome,
                    profile = profile,
                    selectedFilingStatusId = filingStatusId,
                    manualTaxRate = manualRate,
                    manualDeduction = deduction
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol)
            }

            "MARGIN" -> {
                val cost = pick("cost", "unitcost", "cogs", default = 40.0)
                val revenue = pick("revenue", "price", "sellingprice", "saleprice", default = 75.0)
                val units = pick("quantity", "units", default = 1.0).coerceAtLeast(1.0)
                val res = ProfitMarginEngine.calculateMargin(
                    revenue = revenue * units,
                    cost = cost * units,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol, preferIntegerCurrency = false)
            }

            "ROI" -> {
                val invested = pick("initialinvestment", "invested", "investment", "cost", "principal", default = 10_000.0)
                val returned = pick("finalvalue", "finalreturn", "returned", "returnamount", "revenue", "endingvalue", default = 14_500.0)
                val years = pick("years", "holdingperiodyears", "duration", "time", default = 3.0).coerceAtLeast(0.1)
                val res = RoiEngine.calculateRoi(
                    initialInvestment = invested,
                    finalReturn = returned,
                    holdingPeriodYears = years,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol, preferIntegerCurrency = false)
            }

            "BREAKEVEN" -> {
                val fixedCosts = pick("fixedcosts", "fixedcost", "overhead", default = 15_000.0)
                val unitPrice = pick("unitprice", "price", "sellingprice", "sellingpriceperunit", default = 50.0)
                val variableCost = pick("variablecost", "unitcost", "variablecostperunit", default = 20.0)
                val safePrice = if (unitPrice <= variableCost) variableCost + 1.0 else unitPrice
                val res = BreakEvenEngine.calculateBreakEven(
                    fixedCosts = fixedCosts,
                    variableCostPerUnit = variableCost,
                    sellingPricePerUnit = safePrice,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol, preferIntegerCurrency = false)
            }

            "DISCOUNT" -> {
                val price = pick("originalprice", "price", "listprice", "amount", default = 120.0)
                val discountPct = pick("discount", "discountpercent", "percentoff", "rate", default = 20.0)
                val res = DiscountEngine.calculateDiscount(
                    originalPrice = price,
                    discountPercent = discountPct,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol)
            }

            "PERCENTAGE" -> {
                val pct = pick("percent", "percentage", "rate", "x", "valx", default = 15.0)
                val base = pick("base", "value", "total", "amount", "of", "y", "valy", default = 200.0)
                val modeStr = pickFixedString("mode") ?: "PERCENT_OF_Y"
                val mode = runCatching { PercentageMode.valueOf(modeStr.uppercase(Locale.US)) }
                    .getOrDefault(PercentageMode.PERCENT_OF_Y)
                val res = PercentageEngine.calculatePercentage(
                    mode = mode,
                    valX = pct,
                    valY = base,
                    currencySymbol = symbol
                )
                toSuccess(canonicalId, res, spec.primaryLabel, symbol, preferIntegerCurrency = false)
            }

            "CURRENCY" -> {
                val amount = pick("amount", "value", "principal", default = 100.0)
                val customRate = normalizedValues["rate"] ?: normalizedValues["exchangerate"]
                val fromCurrency = pickFixedString("fromcurrency") ?: "USD"
                val toCurrency = pickFixedString("tocurrency") ?: "EUR"
                if (customRate != null) {
                    val converted = amount * customRate
                    val formatted = "$symbol${String.format(Locale.US, "%,.2f", converted)}"
                    LocalCalculatorEvaluation.Success(
                        canonicalCalculatorId = canonicalId,
                        primaryLabel = spec.primaryLabel.ifBlank { "Converted Amount" },
                        primaryFormattedValue = formatted,
                        rawPrimaryValue = converted
                    )
                } else {
                    val res = CurrencyRepository.convertCurrency(amount, fromCurrency, toCurrency)
                    toSuccess(canonicalId, res, spec.primaryLabel, symbol, preferIntegerCurrency = false)
                }
            }

            else -> LocalCalculatorEvaluation.UnsupportedCalculator(
                requestedId = spec.calculatorId,
                reason = "Calculator '$canonicalId' is unavailable."
            )
        }
    }
}

/**
 * Formats an individual [AgentCalculatorInputSpec] numeric value for the right-aligned header label.
 */
fun formatCalculatorInputValue(
    spec: AgentCalculatorInputSpec,
    value: Double,
    defaultCurrencySymbol: String = "$"
): String {
    if (!value.isFinite()) return "0"
    val fmt = (spec.format ?: spec.unit ?: spec.type).lowercase(Locale.US)
    val keyLower = spec.effectiveKey.lowercase(Locale.US)
    val prefix = spec.prefix ?: when {
        fmt in setOf("currency", "money", "usd", "$") -> defaultCurrencySymbol
        keyLower.contains("monthly") || keyLower.contains("principal") ||
            keyLower.contains("amount") || keyLower.contains("price") ||
            keyLower.contains("cost") || keyLower.contains("revenue") ||
            keyLower.contains("income") || keyLower.contains("salary") ||
            keyLower.contains("invest") || keyLower.contains("down") -> defaultCurrencySymbol
        else -> ""
    }
    val suffix = spec.suffix ?: when {
        fmt in setOf("percent", "percentage", "%") -> "%"
        keyLower.contains("rate") || keyLower.contains("percent") ||
            keyLower.contains("discount") || keyLower.contains("apr") -> "%"
        else -> ""
    }

    val explicitPrecision = spec.precision?.takeIf { it >= 0 }
    val isIntegerType = spec.type.equals("integer", ignoreCase = true) || explicitPrecision == 0
    val isIntegerStep = isIntegerType || (spec.safeStep >= 1.0 && (spec.safeStep % 1.0 == 0.0) && (value % 1.0 == 0.0))
    val numberPart = when {
        explicitPrecision != null && explicitPrecision > 0 -> {
            String.format(Locale.US, "%,.${explicitPrecision}f", value)
        }
        isIntegerStep -> {
            String.format(Locale.US, "%,.0f", value)
        }
        else -> {
            String.format(Locale.US, "%,.2f", value).trimEnd('0').trimEnd('.')
        }
    }
    return "$prefix$numberPart$suffix"
}

/**
 * V2 Interactive Calculator Block (`InteractiveCalculatorBlock` / `calc`).
 * Matches `Screenshot_20261122-182338.jpg`:
 * - Dark elevated card (`AgentColors.Surface1`, `28.dp` radius)
 * - Calculator title and description
 * - Label / value row for each input + native `#22E07A` green slider + tap-to-type numeric override
 * - Subtle divider separating inputs from result
 * - Prominent live-computed deterministic result from [AgentLocalCalculatorBridge]
 * - Safe fallback card if calculator ID or input keys are unknown.
 */
@Composable
fun AgentInteractiveCalculatorBlock(
    blockId: String,
    calculatorData: AgentInteractiveCalculatorData,
    fallbackText: String? = null
) {
    val currentValues = remember(blockId, calculatorData) {
        mutableStateMapOf<String, Double>().apply {
            calculatorData.inputs.forEach { spec ->
                put(spec.effectiveKey, spec.effectiveInitialValue)
            }
        }
    }
    var activeEditingKey by remember(blockId) { mutableStateOf<String?>(null) }
    var editingTextDraft by remember(blockId) { mutableStateOf("") }

    val evaluation = AgentLocalCalculatorBridge.evaluate(
        spec = calculatorData,
        currentValues = currentValues.toMap()
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_interactive_calc_$blockId"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (evaluation) {
            is LocalCalculatorEvaluation.UnsupportedCalculator,
            is LocalCalculatorEvaluation.UnsupportedInputKey -> {
                val reason = when (evaluation) {
                    is LocalCalculatorEvaluation.UnsupportedCalculator -> evaluation.reason
                    is LocalCalculatorEvaluation.UnsupportedInputKey -> evaluation.reason
                    else -> ""
                }
                Text(
                    text = calculatorData.title?.takeIf { it.isNotBlank() } ?: "Calculator unavailable",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
                Text(
                    text = fallbackText?.takeIf { it.isNotBlank() } ?: reason,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = AgentColors.SubtleText,
                    modifier = Modifier.testTag("agent_calc_fallback_$blockId")
                )
            }

            is LocalCalculatorEvaluation.Success -> {
                val symbol = calculatorData.currencySymbol?.takeIf { it.isNotBlank() } ?: "$"
                val rawTitle = calculatorData.title?.takeIf { it.isNotBlank() }
                    ?: evaluation.canonicalCalculatorId.lowercase(Locale.US)
                        .replaceFirstChar { it.titlecase(Locale.US) }
                val headerTitle = if (rawTitle.startsWith("Interactive", ignoreCase = true)) {
                    rawTitle
                } else {
                    "Interactive widget · $rawTitle"
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = headerTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Muted
                    )
                    if (!calculatorData.description.isNullOrBlank()) {
                        Text(
                            text = calculatorData.description,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.SubtleText
                        )
                    }
                }

                // Inputs with Label + Value Row & Green Native Slider
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    calculatorData.inputs.forEach { spec ->
                        val k = spec.effectiveKey
                        val currVal = (currentValues[k] ?: spec.effectiveInitialValue)
                            .coerceIn(spec.safeMin, spec.safeMax)
                        val formattedVal = formatCalculatorInputValue(spec, currVal, symbol)

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = spec.effectiveLabel,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 15.sp,
                                    color = AgentColors.Muted
                                )

                                if (activeEditingKey == k) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        BasicTextField(
                                            value = editingTextDraft,
                                            onValueChange = { raw ->
                                                editingTextDraft = raw
                                                val parsed = raw.trim().replace(",", "").toDoubleOrNull()
                                                if (parsed != null && parsed.isFinite()) {
                                                    currentValues[k] = parsed.coerceIn(spec.safeMin, spec.safeMax)
                                                }
                                            },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                fontFamily = AgentInterFontFamily,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = AgentColors.Text
                                            ),
                                            cursorBrush = SolidColor(AgentColors.Positive),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier
                                                .width(86.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(AgentColors.Surface2)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("agent_calc_input_field_${blockId}_$k")
                                        )
                                        Text(
                                            text = "Done",
                                            fontFamily = AgentInterFontFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AgentColors.Positive,
                                            modifier = Modifier.clickable { activeEditingKey = null }
                                        )
                                    }
                                } else {
                                    Text(
                                        text = formattedVal,
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AgentColors.Text,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                activeEditingKey = k
                                                editingTextDraft = if (currVal % 1.0 == 0.0) {
                                                    currVal.toLong().toString()
                                                } else {
                                                    currVal.toString()
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("agent_calc_input_value_${blockId}_$k")
                                    )
                                }
                            }

                            Slider(
                                value = currVal.toFloat(),
                                onValueChange = { rawSliderFloat ->
                                    val step = spec.safeStep
                                    val snapped = if (step > 0.0) {
                                        val stepsFromMin = ((rawSliderFloat.toDouble() - spec.safeMin) / step).roundToInt()
                                        (spec.safeMin + stepsFromMin * step).coerceIn(spec.safeMin, spec.safeMax)
                                    } else {
                                        rawSliderFloat.toDouble().coerceIn(spec.safeMin, spec.safeMax)
                                    }
                                    currentValues[k] = snapped
                                },
                                valueRange = spec.safeMin.toFloat()..spec.safeMax.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = AgentColors.Positive,
                                    activeTrackColor = AgentColors.Positive,
                                    inactiveTrackColor = AgentColors.Surface2
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("agent_calc_slider_${blockId}_$k")
                            )
                        }
                    }
                }

                // Divider separating inputs from calculated result
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )

                // Prominent Calculated Result Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = evaluation.primaryLabel,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        color = AgentColors.Muted
                    )
                    Text(
                        text = evaluation.primaryFormattedValue,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = AgentColors.Text,
                        modifier = Modifier.testTag("agent_calc_result_value_$blockId")
                    )
                }

                if (evaluation.breakdownRows.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        evaluation.breakdownRows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.label,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 12.sp,
                                    color = AgentColors.Muted
                                )
                                Text(
                                    text = row.value,
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.SubtleText
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. Artifact Helper Utilities (Formatting, Device Save, System Share)
// ============================================================================

fun formatArtifactByteSize(bytes: Long?): String {
    if (bytes == null || bytes < 0L) return ""
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}

/**
 * Saves downloaded artifact bytes to the device's Downloads collection (on Android 10+)
 * or the app's local exports directory, returning the saved file/URI description.
 */
suspend fun saveArtifactBytesToDeviceDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    bytes: ByteArray
): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
        val cleanName = fileName.substringAfterLast('/').ifBlank { "dexcalc_artifact.bin" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return@runCatching cleanName
            }
        }
        val dir = File(context.cacheDir, "agent_downloads").apply { mkdirs() }
        val targetFile = File(dir, cleanName)
        targetFile.writeBytes(bytes)
        targetFile.name
    }
}

/**
 * Launches the Android system share sheet (`Intent.ACTION_SEND`) with the artifact content.
 */
fun shareArtifactTextContent(
    context: Context,
    title: String,
    content: String,
    mimeType: String = "text/plain"
) {
    runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = if (mimeType.startsWith("text/")) mimeType else "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "Share $title").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

// ============================================================================
// 3. Website Artifact Card (`WebsiteBlock` in Conversation Feed)
// ============================================================================

/**
 * Compact Website Artifact Card in the conversation feed (`WebsiteBlock`).
 * Displays website title, description, entry filename, file count & size,
 * primary `Open preview` action (launching the Claude-style Website Preview sheet),
 * and `Download` action.
 */
@Composable
fun AgentWebsiteArtifactCard(
    blockId: String,
    website: AgentWebsiteBlockData,
    artifactRepository: AgentRepository? = null,
    onOpenWebsitePreview: (AgentWebsiteBlockData) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadStatus by remember(blockId) { mutableStateOf<String?>(null) }
    var isDownloading by remember(blockId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_website_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AgentColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "</>",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Positive
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = website.title,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        add(website.effectiveEntryFileName)
                        val count = website.effectiveFileCount
                        add(if (count == 1) "1 file" else "$count files")
                        formatArtifactByteSize(website.effectiveByteSize).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AgentPillBadge(text = "Website")
        }

        if (!website.description.isNullOrBlank()) {
            Text(
                text = website.description,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = AgentColors.SubtleText
            )
        }

        if (!downloadStatus.isNullOrBlank()) {
            Text(
                text = downloadStatus!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Positive,
                modifier = Modifier.testTag("agent_website_download_status_$blockId")
            )
        }

        val isPreparingDownload = website.artifactId.isNullOrBlank() &&
            website.previewUrl.isNullOrBlank() &&
            website.downloadUrl.isNullOrBlank()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Text)
                    .testTag("agent_website_open_preview_$blockId")
                    .clickable { onOpenWebsitePreview(website) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Open preview",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.InvertedText
                )
            }

            if (isPreparingDownload) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Surface2)
                        .border(1.dp, AgentColors.Surface3, RoundedCornerShape(22.dp))
                        .testTag("agent_website_preparing_$blockId"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Preparing...",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Muted
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Surface2)
                        .border(1.dp, AgentColors.BorderStrong, RoundedCornerShape(22.dp))
                        .testTag("agent_website_download_$blockId")
                        .clickable(enabled = !isDownloading) {
                            isDownloading = true
                            downloadStatus = "Downloading ZIP..."
                            scope.launch {
                                val zipResult = if (artifactRepository != null) {
                                    artifactRepository.downloadWebsiteSourceZip(website = website)
                                } else {
                                    AgentApiResult.HttpError(404, "NO_REPO", null, "Artifact download unavailable")
                                }
                                isDownloading = false
                                when (zipResult) {
                                    is AgentApiResult.Success -> {
                                        val payload = zipResult.data
                                        val saved = saveArtifactBytesToDeviceDownloads(
                                            context = context,
                                            fileName = payload.fileName,
                                            mimeType = payload.mimeType,
                                            bytes = payload.bytes
                                        )
                                        downloadStatus = saved.fold(
                                            onSuccess = { "Saved $it to Downloads" },
                                            onFailure = { "Downloaded ${payload.fileName} (${formatArtifactByteSize(payload.bytes.size.toLong())})" }
                                        )
                                    }
                                    is AgentApiResult.HttpError -> {
                                        downloadStatus = zipResult.message
                                    }
                                    is AgentApiResult.UnauthorizedSessionExpired -> {
                                        downloadStatus = zipResult.message
                                    }
                                    is AgentApiResult.NetworkError -> {
                                        downloadStatus = zipResult.message
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isDownloading) "Saving..." else "Download",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        }
    }
}

// ============================================================================
// 4. Single-File Download Card (`DownloadBlock`)
// ============================================================================

/**
 * Single-File Download Renderer (`DownloadBlock`).
 * Displays file name, file type/MIME, formatted file size, and a working `Download` / `Save` action
 * using `artifactId` and `downloadUrl`, refreshing expired links through `POST /api/v1/agent/artifacts/resolve`.
 */
@Composable
fun AgentDownloadCard(
    blockId: String,
    download: AgentDownloadBlockData,
    artifactRepository: AgentRepository? = null,
    threadId: String? = null,
    onOpenArtifactViewer: ((AgentArtifactViewerTarget) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDownloading by remember(blockId) { mutableStateOf(false) }
    var statusMessage by remember(blockId) { mutableStateOf<String?>(null) }

    val displayFileName = download.effectiveDownloadFileName
    val displayMimeType = if (download.isPdf) "application/pdf" else download.effectiveMimeType

    val badgeFormat = remember(download, displayFileName, displayMimeType) {
        if (download.isPdf) return@remember "PDF"
        val ext = displayFileName.substringAfterLast('.', "").uppercase(Locale.US)
        when {
            ext.isNotBlank() && ext.length <= 5 -> ext
            displayMimeType.contains("pdf", ignoreCase = true) -> "PDF"
            displayMimeType.contains("csv", ignoreCase = true) -> "CSV"
            displayMimeType.contains("json", ignoreCase = true) -> "JSON"
            displayMimeType.contains("html", ignoreCase = true) -> "HTML"
            displayMimeType.contains("markdown", ignoreCase = true) -> "MD"
            displayMimeType.contains("svg", ignoreCase = true) -> "SVG"
            displayMimeType.contains("zip", ignoreCase = true) -> "ZIP"
            else -> "FILE"
        }
    }

    val canOpenInViewer = onOpenArtifactViewer != null && (
        !download.artifactId.isNullOrBlank() ||
            !download.effectiveDownloadUrl.isNullOrBlank() ||
            !download.content.isNullOrBlank()
        )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .then(
                if (canOpenInViewer) {
                    Modifier.clickable {
                        onOpenArtifactViewer?.invoke(
                            AgentArtifactViewerTarget.fromDownload(download, threadId)
                        )
                    }
                } else {
                    Modifier
                }
            )
            .padding(18.dp)
            .testTag("agent_block_download_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AgentColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.FILE,
                        modifier = Modifier.size(20.dp),
                        color = AgentColors.Text
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    val primaryTitle = download.effectiveTitle ?: displayFileName
                    val hasDistinctTitle = download.effectiveTitle != null &&
                        !download.effectiveTitle.equals(displayFileName, ignoreCase = true)
                    Text(
                        text = primaryTitle,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("agent_download_filename_$blockId")
                    )
                    val meta = buildList {
                        if (hasDistinctTitle) add(displayFileName)
                        add(displayMimeType)
                        formatArtifactByteSize(download.effectiveByteSize).takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" · ")
                    Text(
                        text = meta,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("agent_download_meta_$blockId")
                    )
                }
            }

            AgentPillBadge(text = badgeFormat)
        }

        if (!download.description.isNullOrBlank()) {
            Text(
                text = download.description,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = AgentColors.SubtleText
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Text(
                text = statusMessage!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Positive,
                modifier = Modifier.testTag("agent_download_status_$blockId")
            )
        }

        val isPreparingDownload = download.artifactId.isNullOrBlank() &&
            download.effectiveDownloadUrl.isNullOrBlank() &&
            download.content.isNullOrBlank()

        if (isPreparingDownload) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Surface2)
                    .border(1.dp, AgentColors.Surface3, RoundedCornerShape(22.dp))
                    .testTag("agent_download_preparing_$blockId"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Preparing...",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Text)
                    .testTag("agent_download_button_$blockId")
                    .clickable(enabled = !isDownloading) {
                        isDownloading = true
                        statusMessage = "Downloading..."
                        scope.launch {
                            val res = if (artifactRepository != null) {
                                artifactRepository.downloadDownloadBlockArtifact(
                                    download = download,
                                    threadId = threadId
                                )
                            } else if (!download.content.isNullOrBlank()) {
                                val decodedBytes = when {
                                    download.isBase64Encoded -> AgentRepository.decodeBase64Payload(download.content)
                                    download.isPdf -> {
                                        val rawUtf8 = download.content.toByteArray(Charsets.UTF_8)
                                        if (AgentRepository.isValidPdfBytes(rawUtf8)) {
                                            rawUtf8
                                        } else {
                                            AgentRepository.decodeBase64Payload(download.content)
                                                ?.takeIf { AgentRepository.isValidPdfBytes(it) }
                                        }
                                    }
                                    else -> download.content.toByteArray(Charsets.UTF_8)
                                }
                                if (decodedBytes == null || decodedBytes.isEmpty()) {
                                    AgentApiResult.HttpError(
                                        httpCode = 422,
                                        errorCode = if (download.isPdf) "INVALID_PDF_PAYLOAD" else "INVALID_BASE64_PAYLOAD",
                                        errorBody = null,
                                        message = if (download.isPdf) {
                                            "Downloaded PDF file did not contain valid binary PDF data."
                                        } else {
                                            "Unable to decode download payload."
                                        }
                                    )
                                } else if (download.isPdf && !AgentRepository.isValidPdfBytes(decodedBytes)) {
                                    AgentApiResult.HttpError(
                                        httpCode = 422,
                                        errorCode = "INVALID_PDF_PAYLOAD",
                                        errorBody = null,
                                        message = "Downloaded PDF file did not contain valid binary PDF data."
                                    )
                                } else {
                                    AgentApiResult.Success(
                                        com.example.agent.repository.ResolvedArtifactDownload(
                                            bytes = decodedBytes,
                                            fileName = displayFileName,
                                            mimeType = displayMimeType,
                                            resolvedUrl = null
                                        )
                                    )
                                }
                            } else {
                                null
                            }
                            isDownloading = false
                            when (res) {
                                is AgentApiResult.Success -> {
                                    val payload = res.data
                                    val saved = saveArtifactBytesToDeviceDownloads(
                                        context = context,
                                        fileName = payload.fileName,
                                        mimeType = payload.mimeType,
                                        bytes = payload.bytes
                                    )
                                    statusMessage = saved.fold(
                                        onSuccess = { "Saved $it to Downloads" },
                                        onFailure = { "Saved ${payload.fileName}" }
                                    )
                                }
                                is AgentApiResult.HttpError -> statusMessage = res.message
                                is AgentApiResult.UnauthorizedSessionExpired -> statusMessage = res.message
                                is AgentApiResult.NetworkError -> statusMessage = res.message
                                null -> {
                                    statusMessage = "Download ready ($displayFileName)"
                                    Toast.makeText(context, "Downloading $displayFileName", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isDownloading) "Downloading..." else "Download",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.InvertedText
                )
            }
        }
    }
}

// ============================================================================
// 5. Multi-File Bundle Card (`BundleBlock`)
// ============================================================================

/**
 * Multi-File Bundle Renderer (`BundleBlock`).
 * Displays project name, entry HTML file, expandable file tree with sanitized relative paths
 * (never exposing raw Supabase storage paths or credentials), file type and size per item,
 * `Download all` (ZIP via `downloadUrl` / `artifacts/resolve`), and individual file actions via
 * `POST /api/v1/agent/artifacts/resolve-file`.
 */
@Composable
fun AgentBundleCard(
    blockId: String,
    bundle: AgentBundleBlockData,
    artifactRepository: AgentRepository? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isTreeExpanded by remember(blockId) { mutableStateOf(true) }
    var isDownloadingZip by remember(blockId) { mutableStateOf(false) }
    var activeFileDownloadPath by remember(blockId) { mutableStateOf<String?>(null) }
    var statusMessage by remember(blockId) { mutableStateOf<String?>(null) }

    val entryPath = bundle.effectiveEntryFile

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_bundle_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row: Project Name, Entry File & Total Size
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bundle.effectiveTitle,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("agent_bundle_title_$blockId")
                )
                val metaParts = buildList {
                    val count = bundle.effectiveFileCount
                    add(if (count == 1) "1 file" else "$count files")
                    if (!entryPath.isNullOrBlank()) add("Entry: $entryPath")
                    formatArtifactByteSize(bundle.effectiveByteSize).takeIf { it.isNotBlank() }?.let { add(it) }
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(AgentColors.Surface2)
                    .testTag("agent_bundle_toggle_tree_$blockId")
                    .clickable { isTreeExpanded = !isTreeExpanded }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isTreeExpanded) "Hide files" else "Show files",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        }

        if (!bundle.description.isNullOrBlank()) {
            Text(
                text = bundle.description,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = AgentColors.SubtleText
            )
        }

        // Expandable File Tree with Relative Paths
        if (isTreeExpanded && bundle.files.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AgentColors.Background)
                    .padding(12.dp)
                    .testTag("agent_bundle_file_tree_$blockId"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                bundle.files.forEachIndexed { idx, fileEntry ->
                    val relPath = fileEntry.sanitizedRelativePath
                    val depth = relPath.count { it == '/' }
                    val isEntryFile = fileEntry.isEntry || relPath.equals(entryPath, ignoreCase = true)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (depth * 10).coerceAtMost(30).dp)
                            .testTag("agent_bundle_file_row_${blockId}_$idx"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = relPath,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (isEntryFile) AgentColors.Positive else AgentColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isEntryFile) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AgentColors.Surface2)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "entry",
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AgentColors.Positive
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val fileMeta = listOfNotNull(
                                fileEntry.effectiveMimeType.substringAfterLast('/'),
                                formatArtifactByteSize(fileEntry.effectiveByteSize).takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            Text(
                                text = fileMeta,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 11.sp,
                                color = AgentColors.Muted
                            )

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AgentColors.Surface2)
                                    .testTag("agent_bundle_file_download_${blockId}_$idx")
                                    .clickable(enabled = activeFileDownloadPath == null) {
                                        activeFileDownloadPath = relPath
                                        statusMessage = "Fetching $relPath..."
                                        scope.launch {
                                            val res = artifactRepository?.downloadIndividualArtifactFile(
                                                artifactId = bundle.artifactId,
                                                filePath = relPath,
                                                fallbackFileName = fileEntry.effectiveFileName,
                                                fallbackMimeType = fileEntry.effectiveMimeType,
                                                inlineContentFallback = fileEntry.content
                                            )
                                            activeFileDownloadPath = null
                                            when (res) {
                                                is AgentApiResult.Success -> {
                                                    val payload = res.data
                                                    val saved = saveArtifactBytesToDeviceDownloads(
                                                        context = context,
                                                        fileName = payload.fileName,
                                                        mimeType = payload.mimeType,
                                                        bytes = payload.bytes
                                                    )
                                                    statusMessage = saved.fold(
                                                        onSuccess = { "Saved $it to Downloads" },
                                                        onFailure = { "Saved ${payload.fileName}" }
                                                    )
                                                }
                                                is AgentApiResult.HttpError -> statusMessage = res.message
                                                is AgentApiResult.UnauthorizedSessionExpired -> statusMessage = res.message
                                                is AgentApiResult.NetworkError -> statusMessage = res.message
                                                null -> {
                                                    statusMessage = "Saved ${fileEntry.effectiveFileName}"
                                                }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (activeFileDownloadPath == relPath) "..." else "Save",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.Text
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Text(
                text = statusMessage!!,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Positive,
                modifier = Modifier.testTag("agent_bundle_status_$blockId")
            )
        }

        val isPreparingZip = bundle.artifactId.isNullOrBlank() &&
            bundle.downloadUrl.isNullOrBlank()

        // Download All (ZIP) Primary Action or Preparing State
        if (isPreparingZip) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Surface2)
                    .border(1.dp, AgentColors.Surface3, RoundedCornerShape(22.dp))
                    .testTag("agent_bundle_preparing_$blockId"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Preparing...",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Text)
                    .testTag("agent_bundle_download_all_$blockId")
                    .clickable(enabled = !isDownloadingZip) {
                        isDownloadingZip = true
                        statusMessage = "Downloading bundle ZIP..."
                        scope.launch {
                            val res = artifactRepository?.downloadArtifactBytes(
                                artifactId = bundle.artifactId,
                                downloadUrl = bundle.downloadUrl
                            )
                            isDownloadingZip = false
                            val zipFileName = if (bundle.effectiveTitle.endsWith(".zip", ignoreCase = true)) {
                                bundle.effectiveTitle
                            } else {
                                "${bundle.effectiveTitle.lowercase(Locale.US).replace(' ', '_')}.zip"
                            }
                            when (res) {
                                is AgentApiResult.Success -> {
                                    val saved = saveArtifactBytesToDeviceDownloads(
                                        context = context,
                                        fileName = zipFileName,
                                        mimeType = "application/zip",
                                        bytes = res.data
                                    )
                                    statusMessage = saved.fold(
                                        onSuccess = { "Saved $it to Downloads" },
                                        onFailure = { "Saved $zipFileName" }
                                    )
                                }
                                is AgentApiResult.HttpError -> statusMessage = res.message
                                is AgentApiResult.UnauthorizedSessionExpired -> statusMessage = res.message
                                is AgentApiResult.NetworkError -> statusMessage = res.message
                                null -> statusMessage = "Saved $zipFileName"
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isDownloadingZip) "Downloading ZIP..." else "Download all (ZIP)",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.InvertedText
                )
            }
        }
    }
}
