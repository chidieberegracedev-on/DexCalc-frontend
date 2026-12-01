package com.example.data.tax

import com.example.engine.SmartResult
import com.example.engine.SupportingMetric
import java.text.NumberFormat
import java.util.Locale

object TaxEngine {

    // 1. Nigeria (Verified P.A.Y.E consolidated relief & pension statutory regime)
    val PRESET_NIGERIA = TaxProfile(
        country = "Nigeria",
        countryCode = "NG",
        currency = "NGN",
        currencySymbol = "₦",
        taxType = "Income Tax (P.A.Y.E)",
        defaultTaxBrackets = listOf(
            TaxBracket(max = 300000.0, rate = 7.0),
            TaxBracket(max = 600000.0, rate = 11.0),
            TaxBracket(max = 1100000.0, rate = 15.0),
            TaxBracket(max = 1600000.0, rate = 19.0),
            TaxBracket(max = 3200000.0, rate = 21.0),
            TaxBracket(max = null, rate = 24.0)
        ),
        deductions = DeductionConfig(
            pensionPercentage = 8.0,
            reliefAllowancePercentage = 20.0,
            flatReliefAllowance = 200000.0
        ),
        status = "supported",
        taxYear = 2024
    )

    // 2. United States (Federal Income Tax progressive brackets & standard deduction)
    val PRESET_UNITED_STATES = TaxProfile(
        country = "United States",
        countryCode = "US",
        currency = "USD",
        currencySymbol = "$",
        taxType = "Federal Income Tax",
        defaultTaxBrackets = listOf(
            TaxBracket(max = 11600.0, rate = 10.0),
            TaxBracket(max = 47150.0, rate = 12.0),
            TaxBracket(max = 100525.0, rate = 22.0),
            TaxBracket(max = 191950.0, rate = 24.0),
            TaxBracket(max = 243725.0, rate = 32.0),
            TaxBracket(max = 609350.0, rate = 35.0),
            TaxBracket(max = null, rate = 37.0)
        ),
        deductions = DeductionConfig(standardDeduction = 14600.0),
        filingStatuses = listOf(
            FilingStatusOption(
                id = "SINGLE",
                label = "Single",
                standardDeduction = 14600.0,
                brackets = listOf(
                    TaxBracket(max = 11600.0, rate = 10.0),
                    TaxBracket(max = 47150.0, rate = 12.0),
                    TaxBracket(max = 100525.0, rate = 22.0),
                    TaxBracket(max = 191950.0, rate = 24.0),
                    TaxBracket(max = 243725.0, rate = 32.0),
                    TaxBracket(max = 609350.0, rate = 35.0),
                    TaxBracket(max = null, rate = 37.0)
                )
            ),
            FilingStatusOption(
                id = "JOINT",
                label = "Married Filing Jointly",
                standardDeduction = 29200.0,
                brackets = listOf(
                    TaxBracket(max = 23200.0, rate = 10.0),
                    TaxBracket(max = 94300.0, rate = 12.0),
                    TaxBracket(max = 201050.0, rate = 22.0),
                    TaxBracket(max = 383900.0, rate = 24.0),
                    TaxBracket(max = 487450.0, rate = 32.0),
                    TaxBracket(max = 731200.0, rate = 35.0),
                    TaxBracket(max = null, rate = 37.0)
                )
            ),
            FilingStatusOption(
                id = "HEAD_OF_HOUSEHOLD",
                label = "Head of Household",
                standardDeduction = 21900.0,
                brackets = listOf(
                    TaxBracket(max = 16550.0, rate = 10.0),
                    TaxBracket(max = 63100.0, rate = 12.0),
                    TaxBracket(max = 100500.0, rate = 22.0),
                    TaxBracket(max = 191950.0, rate = 24.0),
                    TaxBracket(max = 243700.0, rate = 32.0),
                    TaxBracket(max = 609350.0, rate = 35.0),
                    TaxBracket(max = null, rate = 37.0)
                )
            )
        ),
        status = "supported",
        taxYear = 2024
    )

    // 3. United Kingdom (Income Tax bands, £12,570 personal allowance & taper threshold)
    val PRESET_UNITED_KINGDOM = TaxProfile(
        country = "United Kingdom",
        countryCode = "GB",
        currency = "GBP",
        currencySymbol = "£",
        taxType = "Income Tax",
        defaultTaxBrackets = listOf(
            TaxBracket(max = 12570.0, rate = 0.0),
            TaxBracket(max = 50270.0, rate = 20.0),
            TaxBracket(max = 125140.0, rate = 40.0),
            TaxBracket(max = null, rate = 45.0)
        ),
        deductions = DeductionConfig(),
        personalAllowance = 12570.0,
        allowancePhaseoutThreshold = 100000.0,
        status = "supported",
        taxYear = 2024
    )

    // 4. Canada (Federal Income Tax standard bands)
    val PRESET_CANADA = TaxProfile(
        country = "Canada",
        countryCode = "CA",
        currency = "CAD",
        currencySymbol = "C$",
        taxType = "Federal Tax",
        defaultTaxBrackets = listOf(
            TaxBracket(max = 55867.0, rate = 15.0),
            TaxBracket(max = 111733.0, rate = 20.5),
            TaxBracket(max = 173205.0, rate = 26.0),
            TaxBracket(max = 246752.0, rate = 29.0),
            TaxBracket(max = null, rate = 33.0)
        ),
        deductions = DeductionConfig(standardDeduction = 15705.0),
        status = "supported",
        taxYear = 2024
    )

    // 5. Australia (Individual Income Tax thresholds)
    val PRESET_AUSTRALIA = TaxProfile(
        country = "Australia",
        countryCode = "AU",
        currency = "AUD",
        currencySymbol = "A$",
        taxType = "Income Tax",
        defaultTaxBrackets = listOf(
            TaxBracket(max = 18200.0, rate = 0.0),
            TaxBracket(max = 45000.0, rate = 16.0),
            TaxBracket(max = 135000.0, rate = 30.0),
            TaxBracket(max = 190000.0, rate = 37.0),
            TaxBracket(max = null, rate = 45.0)
        ),
        deductions = DeductionConfig(),
        status = "supported",
        taxYear = 2024
    )

    // 6. Generic Mode (Universal flat / custom tax percentage calculator)
    val PRESET_GENERIC = TaxProfile(
        country = "Generic Mode",
        countryCode = "GEN",
        currency = "USD",
        currencySymbol = "$",
        taxType = "Flat / Custom Tax",
        defaultTaxBrackets = listOf(
            TaxBracket(max = null, rate = 15.0)
        ),
        deductions = DeductionConfig(),
        isGeneric = true,
        status = "supported",
        taxYear = 2024
    )

    // Supported presets list (Available for full calculation execution)
    val SUPPORTED_PRESETS: List<TaxProfile> = listOf(
        PRESET_NIGERIA,
        PRESET_UNITED_STATES,
        PRESET_UNITED_KINGDOM,
        PRESET_CANADA,
        PRESET_AUSTRALIA,
        PRESET_GENERIC
    )

    // Planned country profiles for global 195-country roadmap
    private val PLANNED_COUNTRIES: List<Pair<String, Pair<String, String>>> = listOf(
        "Afghanistan" to ("AF" to "AFN"),
        "Albania" to ("AL" to "ALL"),
        "Algeria" to ("DZ" to "DZD"),
        "Andorra" to ("AD" to "EUR"),
        "Angola" to ("AO" to "AOA"),
        "Antigua and Barbuda" to ("AG" to "XCD"),
        "Argentina" to ("AR" to "ARS"),
        "Armenia" to ("AM" to "AMD"),
        "Austria" to ("AT" to "EUR"),
        "Azerbaijan" to ("AZ" to "AZN"),
        "Bahamas" to ("BS" to "BSD"),
        "Bahrain" to ("BH" to "BHD"),
        "Bangladesh" to ("BD" to "BDT"),
        "Barbados" to ("BB" to "BBD"),
        "Belarus" to ("BY" to "BYN"),
        "Belgium" to ("BE" to "EUR"),
        "Belize" to ("BZ" to "BZD"),
        "Benin" to ("BJ" to "XOF"),
        "Bhutan" to ("BT" to "BTN"),
        "Bolivia" to ("BO" to "BOB"),
        "Bosnia and Herzegovina" to ("BA" to "BAM"),
        "Botswana" to ("BW" to "BWP"),
        "Brazil" to ("BR" to "BRL"),
        "Brunei" to ("BN" to "BND"),
        "Bulgaria" to ("BG" to "BGN"),
        "Burkina Faso" to ("BF" to "XOF"),
        "Burundi" to ("BI" to "BIF"),
        "Cabo Verde" to ("CV" to "CVE"),
        "Cambodia" to ("KH" to "KHR"),
        "Cameroon" to ("CM" to "XAF"),
        "Central African Republic" to ("CF" to "XAF"),
        "Chad" to ("TD" to "XAF"),
        "Chile" to ("CL" to "CLP"),
        "China" to ("CN" to "CNY"),
        "Colombia" to ("CO" to "COP"),
        "Comoros" to ("KM" to "KMF"),
        "Congo (Congo-Brazzaville)" to ("CG" to "XAF"),
        "Costa Rica" to ("CR" to "CRC"),
        "Croatia" to ("HR" to "EUR"),
        "Cuba" to ("CU" to "CUP"),
        "Cyprus" to ("CY" to "EUR"),
        "Czechia (Czech Republic)" to ("CZ" to "CZK"),
        "Democratic Republic of the Congo" to ("CD" to "CDF"),
        "Denmark" to ("DK" to "DKK"),
        "Djibouti" to ("DJ" to "DJF"),
        "Dominica" to ("DM" to "XCD"),
        "Dominican Republic" to ("DO" to "DOP"),
        "Ecuador" to ("EC" to "USD"),
        "Egypt" to ("EG" to "EGP"),
        "El Salvador" to ("SV" to "USD"),
        "Equatorial Guinea" to ("GQ" to "XAF"),
        "Eritrea" to ("ER" to "ERN"),
        "Estonia" to ("EE" to "EUR"),
        "Eswatini" to ("SZ" to "SZL"),
        "Ethiopia" to ("ET" to "ETB"),
        "Fiji" to ("FJ" to "FJD"),
        "Finland" to ("FI" to "EUR"),
        "France" to ("FR" to "EUR"),
        "Gabon" to ("GA" to "XAF"),
        "Gambia" to ("GM" to "GMD"),
        "Georgia" to ("GE" to "GEL"),
        "Germany" to ("DE" to "EUR"),
        "Ghana" to ("GH" to "GHS"),
        "Greece" to ("GR" to "EUR"),
        "Grenada" to ("GD" to "XCD"),
        "Guatemala" to ("GT" to "GTQ"),
        "Guinea" to ("GN" to "GNF"),
        "Guinea-Bissau" to ("GW" to "XOF"),
        "Guyana" to ("GY" to "GYD"),
        "Haiti" to ("HT" to "HTG"),
        "Holy See (Vatican City)" to ("VA" to "EUR"),
        "Honduras" to ("HN" to "HNL"),
        "Hungary" to ("HU" to "HUF"),
        "Iceland" to ("IS" to "ISK"),
        "India" to ("IN" to "INR"),
        "Indonesia" to ("ID" to "IDR"),
        "Iran" to ("IR" to "IRR"),
        "Iraq" to ("IQ" to "IQD"),
        "Ireland" to ("IE" to "EUR"),
        "Israel" to ("IL" to "ILS"),
        "Italy" to ("IT" to "EUR"),
        "Ivory Coast (Côte d'Ivoire)" to ("CI" to "XOF"),
        "Jamaica" to ("JM" to "JMD"),
        "Japan" to ("JP" to "JPY"),
        "Jordan" to ("JO" to "JOD"),
        "Kazakhstan" to ("KZ" to "KZT"),
        "Kenya" to ("KE" to "KES"),
        "Kiribati" to ("KI" to "AUD"),
        "Kuwait" to ("KW" to "KWD"),
        "Kyrgyzstan" to ("KG" to "KGS"),
        "Laos" to ("LA" to "LAK"),
        "Latvia" to ("LV" to "EUR"),
        "Lebanon" to ("LB" to "LBP"),
        "Lesotho" to ("LS" to "LSL"),
        "Liberia" to ("LR" to "LRD"),
        "Libya" to ("LY" to "LYD"),
        "Liechtenstein" to ("LI" to "CHF"),
        "Lithuania" to ("LT" to "EUR"),
        "Luxembourg" to ("LU" to "EUR"),
        "Madagascar" to ("MG" to "MGA"),
        "Malawi" to ("MW" to "MWK"),
        "Malaysia" to ("MY" to "MYR"),
        "Maldives" to ("MV" to "MVR"),
        "Mali" to ("ML" to "XOF"),
        "Malta" to ("MT" to "EUR"),
        "Marshall Islands" to ("MH" to "USD"),
        "Mauritania" to ("MR" to "MRU"),
        "Mauritius" to ("MU" to "MUR"),
        "Mexico" to ("MX" to "MXN"),
        "Micronesia" to ("FM" to "USD"),
        "Moldova" to ("MD" to "MDL"),
        "Monaco" to ("MC" to "EUR"),
        "Mongolia" to ("MN" to "MNT"),
        "Montenegro" to ("ME" to "EUR"),
        "Morocco" to ("MA" to "MAD"),
        "Mozambique" to ("MZ" to "MZN"),
        "Myanmar (Burma)" to ("MM" to "MMK"),
        "Namibia" to ("NA" to "NAD"),
        "Nauru" to ("NR" to "AUD"),
        "Nepal" to ("NP" to "NPR"),
        "Netherlands" to ("NL" to "EUR"),
        "New Zealand" to ("NZ" to "NZD"),
        "Nicaragua" to ("NI" to "NIO"),
        "Niger" to ("NE" to "XOF"),
        "North Korea" to ("KP" to "KPW"),
        "North Macedonia" to ("MK" to "MKD"),
        "Norway" to ("NO" to "NOK"),
        "Oman" to ("OM" to "OMR"),
        "Pakistan" to ("PK" to "PKR"),
        "Palau" to ("PW" to "USD"),
        "Palestine" to ("PS" to "ILS"),
        "Panama" to ("PA" to "PAB"),
        "Papua New Guinea" to ("PG" to "PGK"),
        "Paraguay" to ("PY" to "PYG"),
        "Peru" to ("PE" to "PEN"),
        "Philippines" to ("PH" to "PHP"),
        "Poland" to ("PL" to "PLN"),
        "Portugal" to ("PT" to "EUR"),
        "Qatar" to ("QA" to "QAR"),
        "Romania" to ("RO" to "RON"),
        "Russia" to ("RU" to "RUB"),
        "Rwanda" to ("RW" to "RWF"),
        "Saint Kitts and Nevis" to ("KN" to "XCD"),
        "Saint Lucia" to ("LC" to "XCD"),
        "Saint Vincent and the Grenadines" to ("VC" to "XCD"),
        "Samoa" to ("WS" to "WST"),
        "San Marino" to ("SM" to "EUR"),
        "Sao Tome and Principe" to ("ST" to "STN"),
        "Saudi Arabia" to ("SA" to "SAR"),
        "Senegal" to ("SN" to "XOF"),
        "Serbia" to ("RS" to "RSD"),
        "Seychelles" to ("SC" to "SCR"),
        "Sierra Leone" to ("SL" to "SLL"),
        "Singapore" to ("SG" to "SGD"),
        "Slovakia" to ("SK" to "EUR"),
        "Slovenia" to ("SI" to "EUR"),
        "Solomon Islands" to ("SB" to "SBD"),
        "Somalia" to ("SO" to "SOS"),
        "South Africa" to ("ZA" to "ZAR"),
        "South Korea" to ("KR" to "KRW"),
        "South Sudan" to ("SS" to "SSP"),
        "Spain" to ("ES" to "EUR"),
        "Sri Lanka" to ("LK" to "LKR"),
        "Sudan" to ("SD" to "SDG"),
        "Suriname" to ("SR" to "SRD"),
        "Sweden" to ("SE" to "SEK"),
        "Switzerland" to ("CH" to "CHF"),
        "Syria" to ("SY" to "SYP"),
        "Tajikistan" to ("TJ" to "TJS"),
        "Tanzania" to ("TZ" to "TZS"),
        "Thailand" to ("TH" to "THB"),
        "Timor-Leste" to ("TL" to "USD"),
        "Togo" to ("TG" to "XOF"),
        "Tonga" to ("TO" to "TOP"),
        "Trinidad and Tobago" to ("TT" to "TTD"),
        "Tunisia" to ("TN" to "TND"),
        "Turkey (Türkiye)" to ("TR" to "TRY"),
        "Turkmenistan" to ("TM" to "TMT"),
        "Tuvalu" to ("TV" to "AUD"),
        "Uganda" to ("UG" to "UGX"),
        "Ukraine" to ("UA" to "UAH"),
        "United Arab Emirates" to ("AE" to "AED"),
        "Uruguay" to ("UY" to "UYU"),
        "Uzbekistan" to ("UZ" to "UZS"),
        "Vanuatu" to ("VU" to "VUV"),
        "Venezuela" to ("VE" to "VES"),
        "Vietnam" to ("VN" to "VND"),
        "Yemen" to ("YE" to "YER"),
        "Zambia" to ("ZM" to "ZMW"),
        "Zimbabwe" to ("ZW" to "ZWL")
    )

    private val PLANNED_PRESETS: List<TaxProfile> = PLANNED_COUNTRIES.map { (countryName, meta) ->
        TaxProfile(
            country = countryName,
            countryCode = meta.first,
            currency = meta.second,
            currencySymbol = "$",
            taxType = "Income Tax (Planned)",
            defaultTaxBrackets = emptyList(),
            deductions = DeductionConfig(),
            status = "planned",
            taxYear = 2026
        )
    }

    /**
     * All 195 sovereign countries and observer states + Generic Mode.
     * Supported profiles can execute calculations; planned profiles are displayed with roadmap indicators.
     */
    val ALL_PRESETS: List<TaxProfile> = SUPPORTED_PRESETS + PLANNED_PRESETS

    // Fast lookup map
    private val profileMap: Map<String, TaxProfile> = ALL_PRESETS.associateBy { it.country }
    private val profileByCodeMap: Map<String, TaxProfile> = ALL_PRESETS.associateBy { it.countryCode }

    fun getProfile(countryNameOrCode: String): TaxProfile {
        if (countryNameOrCode.equals("Generic", ignoreCase = true) ||
            countryNameOrCode.equals("Generic Mode", ignoreCase = true)
        ) {
            return PRESET_GENERIC
        }
        return profileMap[countryNameOrCode] 
            ?: profileByCodeMap[countryNameOrCode] 
            ?: PRESET_NIGERIA
    }

    fun calculateTax(
        grossIncome: Double,
        profile: TaxProfile,
        selectedFilingStatusId: String? = null,
        manualTaxRate: Double? = null,
        manualDeduction: Double? = null
    ): SmartResult {
        // Enforce hard protection: Planned countries cannot produce unverified calculations
        if (!profile.isSupported) {
            throw IllegalStateException("Calculations for ${profile.country} are coming soon and not yet verified.")
        }

        val sym = profile.currencySymbol

        if (profile.isGeneric || manualTaxRate != null) {
            val rate = manualTaxRate ?: profile.defaultTaxBrackets.firstOrNull()?.rate ?: 15.0
            val deduction = manualDeduction ?: 0.0
            val taxableIncome = (grossIncome - deduction).coerceAtLeast(0.0)
            val taxAmount = taxableIncome * (rate / 100.0)
            val netIncome = grossIncome - taxAmount
            val effectiveRate = if (grossIncome > 0) (taxAmount / grossIncome) * 100.0 else 0.0

            return SmartResult(
                calculatorType = "TAX",
                title = "Tax Calculator (${profile.country})",
                primaryResult = "$sym${formatNum(taxAmount)}",
                primaryLabel = "Estimated Tax Liability",
                supportingMetrics = listOf(
                    SupportingMetric("Gross Income", "$sym${formatNum(grossIncome)}"),
                    SupportingMetric("Net Income", "$sym${formatNum(netIncome)}"),
                    SupportingMetric("Effective Rate", "${formatNum(effectiveRate)}%")
                ),
                interpretation = "At a $rate% tax rate on taxable income of $sym${formatNum(taxableIncome)}, your estimated tax payload is $sym${formatNum(taxAmount)}, leaving you with a net income of $sym${formatNum(netIncome)}.",
                recommendation = "Review eligible deductions and expenses to legally optimize your taxable base below higher income threshold bounds.",
                formula = "Tax = (Gross Income - Deductions) × Rate%",
                workedExample = """
                    1. Gross Income: $sym${formatNum(grossIncome)}
                    2. Deductions Applied: $sym${formatNum(deduction)}
                    3. Taxable Base: $sym${formatNum(taxableIncome)}
                    4. Tax Calculation: $sym${formatNum(taxableIncome)} × $rate% = $sym${formatNum(taxAmount)}
                    5. Net After Tax: $sym${formatNum(netIncome)}
                """.trimIndent(),
                disclaimer = "This is an estimate. Consult your local tax authority or a tax professional for exact figures."
            )
        }

        // Tiered / Bracket country calculation
        var brackets = profile.defaultTaxBrackets
        var standardDeduction = profile.deductions.standardDeduction

        if (profile.filingStatuses.isNotEmpty() && selectedFilingStatusId != null) {
            val status = profile.filingStatuses.find { it.id == selectedFilingStatusId }
            if (status != null) {
                brackets = status.brackets
                standardDeduction = status.standardDeduction
            }
        }

        // Deductions calculation
        val pensionDeduction = grossIncome * (profile.deductions.pensionPercentage / 100.0)
        var reliefAllowance = 0.0
        if (profile.deductions.reliefAllowancePercentage > 0) {
            val maxCraft = profile.deductions.flatReliefAllowance.coerceAtLeast(grossIncome * 0.01)
            reliefAllowance = maxCraft + (grossIncome * (profile.deductions.reliefAllowancePercentage / 100.0))
        }

        // UK Personal Allowance Phaseout logic
        var effectivePersonalAllowance = profile.personalAllowance
        if (profile.allowancePhaseoutThreshold > 0 && grossIncome > profile.allowancePhaseoutThreshold) {
            val excess = grossIncome - profile.allowancePhaseoutThreshold
            val reduction = excess / 2.0
            effectivePersonalAllowance = (profile.personalAllowance - reduction).coerceAtLeast(0.0)
        }

        val totalDeductions = pensionDeduction + reliefAllowance + standardDeduction + effectivePersonalAllowance + (manualDeduction ?: 0.0)
        val taxableIncome = (grossIncome - totalDeductions).coerceAtLeast(0.0)

        // Calculate bracket progressive tax
        var remainingTaxable = taxableIncome
        var totalTax = 0.0
        var prevLimit = 0.0

        val bracketBreakdown = mutableListOf<String>()

        for (bracket in brackets) {
            if (remainingTaxable <= 0) break

            val currentLimit = bracket.max
            val bandSpan = if (currentLimit != null) (currentLimit - prevLimit) else Double.MAX_VALUE
            val taxableInBand = remainingTaxable.coerceAtMost(bandSpan)

            val taxInBand = taxableInBand * (bracket.rate / 100.0)
            totalTax += taxInBand

            bracketBreakdown.add("• Band $sym${formatNum(prevLimit)} - ${if (currentLimit != null) "$sym${formatNum(currentLimit)}" else "Above"}: $sym${formatNum(taxableInBand)} @ ${bracket.rate}% = $sym${formatNum(taxInBand)}")

            remainingTaxable -= taxableInBand
            if (currentLimit != null) prevLimit = currentLimit
        }

        val netTakeHome = grossIncome - totalTax - pensionDeduction
        val effectiveRate = if (grossIncome > 0) (totalTax / grossIncome) * 100.0 else 0.0

        return SmartResult(
            calculatorType = "TAX",
            title = "Tax Calculator (${profile.country})",
            primaryResult = "$sym${formatNum(totalTax)}",
            primaryLabel = "Estimated Total Tax",
            supportingMetrics = listOf(
                SupportingMetric("Gross Income", "$sym${formatNum(grossIncome)}"),
                SupportingMetric("Total Deductions", "$sym${formatNum(totalDeductions)}"),
                SupportingMetric("Taxable Base", "$sym${formatNum(taxableIncome)}"),
                SupportingMetric("Net Take-Home", "$sym${formatNum(netTakeHome)}"),
                SupportingMetric("Effective Rate", "${formatNum(effectiveRate)}%")
            ),
            interpretation = "Out of $sym${formatNum(grossIncome)} gross annual income, $sym${formatNum(totalDeductions)} qualifies as tax-exempt allowances and deductions. Progressive brackets compute an effective tax rate of ${formatNum(effectiveRate)}% ($sym${formatNum(totalTax)}), leaving an estimated net take-home of $sym${formatNum(netTakeHome)}.",
            recommendation = "Maximize statutory contributions (such as retirement / pension plans) to lower your taxable band ceiling.",
            formula = "Tax = ∑ (Taxable Band Portion × Band Rate %)",
            workedExample = """
                1. Gross Income: $sym${formatNum(grossIncome)}
                2. Deductions & Allowances: $sym${formatNum(totalDeductions)}
                3. Taxable Base: $sym${formatNum(taxableIncome)}
                4. Progressive Bracket Calculations:
                ${bracketBreakdown.joinToString("\n")}
                5. Total Tax: $sym${formatNum(totalTax)}
                6. Net Take-Home: $sym${formatNum(netTakeHome)}
            """.trimIndent(),
            disclaimer = "This is an estimate. Consult your local tax authority or a tax professional for exact figures."
        )
    }

    data class TaxBandBreakdown(
        val ratePercent: Double,
        val taxableAmount: Double,
        val taxAmount: Double,
        val lowerLimit: Double,
        val upperLimit: Double?
    )

    data class TaxDeductionLine(
        val label: String,
        val amount: Double
    )

    data class TaxComputation(
        val profile: TaxProfile,
        val filingStatusLabel: String?,
        val grossIncome: Double,
        val deductionLines: List<TaxDeductionLine>,
        val pensionDeduction: Double,
        val reliefAllowance: Double,
        val standardDeduction: Double,
        val effectivePersonalAllowance: Double,
        val additionalDeductions: Double,
        val totalDeductions: Double,
        val taxableBase: Double,
        val totalTax: Double,
        val netTakeHome: Double,
        val effectiveRatePercent: Double,
        val bands: List<TaxBandBreakdown>,
        val ruleExplanation: String,
        val smartResult: SmartResult
    )

    fun computeTaxDetailed(
        grossIncome: Double,
        profile: TaxProfile,
        selectedFilingStatusId: String? = null,
        manualTaxRate: Double? = null,
        manualDeduction: Double? = null
    ): TaxComputation {
        val smart = calculateTax(
            grossIncome = grossIncome,
            profile = profile,
            selectedFilingStatusId = selectedFilingStatusId,
            manualTaxRate = manualTaxRate,
            manualDeduction = manualDeduction
        )

        val extraDeduction = (manualDeduction ?: 0.0).coerceAtLeast(0.0)

        if (profile.isGeneric || manualTaxRate != null) {
            val rate = manualTaxRate ?: profile.defaultTaxBrackets.firstOrNull()?.rate ?: 15.0
            val taxableIncome = (grossIncome - extraDeduction).coerceAtLeast(0.0)
            val taxAmount = taxableIncome * (rate / 100.0)
            val netIncome = grossIncome - taxAmount
            val effectiveRate = if (grossIncome > 0) (taxAmount / grossIncome) * 100.0 else 0.0

            val lines = buildList {
                if (extraDeduction > 0.0) {
                    add(TaxDeductionLine("Additional deductions", extraDeduction))
                }
            }
            val bands = if (taxableIncome > 0.0) {
                listOf(
                    TaxBandBreakdown(
                        ratePercent = rate,
                        taxableAmount = taxableIncome,
                        taxAmount = taxAmount,
                        lowerLimit = 0.0,
                        upperLimit = null
                    )
                )
            } else {
                emptyList()
            }

            return TaxComputation(
                profile = profile,
                filingStatusLabel = null,
                grossIncome = grossIncome,
                deductionLines = lines,
                pensionDeduction = 0.0,
                reliefAllowance = 0.0,
                standardDeduction = 0.0,
                effectivePersonalAllowance = 0.0,
                additionalDeductions = extraDeduction,
                totalDeductions = extraDeduction,
                taxableBase = taxableIncome,
                totalTax = taxAmount,
                netTakeHome = netIncome,
                effectiveRatePercent = effectiveRate,
                bands = bands,
                ruleExplanation = "Custom flat rate of ${formatRatePercent(rate)}% applied to taxable income after optional deductions.",
                smartResult = smart
            )
        }

        var brackets = profile.defaultTaxBrackets
        var standardDeduction = profile.deductions.standardDeduction
        var filingLabel: String? = null

        if (profile.filingStatuses.isNotEmpty() && selectedFilingStatusId != null) {
            val status = profile.filingStatuses.find { it.id == selectedFilingStatusId }
            if (status != null) {
                brackets = status.brackets
                standardDeduction = status.standardDeduction
                filingLabel = status.label
            }
        }

        val pensionDeduction = grossIncome * (profile.deductions.pensionPercentage / 100.0)
        var reliefAllowance = 0.0
        if (profile.deductions.reliefAllowancePercentage > 0) {
            val maxCraft = profile.deductions.flatReliefAllowance.coerceAtLeast(grossIncome * 0.01)
            reliefAllowance = maxCraft + (grossIncome * (profile.deductions.reliefAllowancePercentage / 100.0))
        }

        var effectivePersonalAllowance = profile.personalAllowance
        if (profile.allowancePhaseoutThreshold > 0 && grossIncome > profile.allowancePhaseoutThreshold) {
            val excess = grossIncome - profile.allowancePhaseoutThreshold
            val reduction = excess / 2.0
            effectivePersonalAllowance = (profile.personalAllowance - reduction).coerceAtLeast(0.0)
        }

        val totalDeductions = pensionDeduction + reliefAllowance + standardDeduction + effectivePersonalAllowance + extraDeduction
        val taxableIncome = (grossIncome - totalDeductions).coerceAtLeast(0.0)

        var remainingTaxable = taxableIncome
        var totalTax = 0.0
        var prevLimit = 0.0
        val bands = mutableListOf<TaxBandBreakdown>()

        for (bracket in brackets) {
            if (remainingTaxable <= 0.0) break
            val currentLimit = bracket.max
            val bandSpan = if (currentLimit != null) (currentLimit - prevLimit) else Double.MAX_VALUE
            val taxableInBand = remainingTaxable.coerceAtMost(bandSpan)
            val taxInBand = taxableInBand * (bracket.rate / 100.0)
            totalTax += taxInBand

            bands.add(
                TaxBandBreakdown(
                    ratePercent = bracket.rate,
                    taxableAmount = taxableInBand,
                    taxAmount = taxInBand,
                    lowerLimit = prevLimit,
                    upperLimit = currentLimit
                )
            )

            remainingTaxable -= taxableInBand
            if (currentLimit != null) prevLimit = currentLimit
        }

        val netTakeHome = grossIncome - totalTax - pensionDeduction
        val effectiveRate = if (grossIncome > 0.0) (totalTax / grossIncome) * 100.0 else 0.0

        val deductionLines = buildList {
            if (reliefAllowance > 0.0) {
                add(TaxDeductionLine("Consolidated relief", reliefAllowance))
            }
            if (standardDeduction > 0.0) {
                val sdLabel = if (filingLabel != null) "Standard deduction ($filingLabel)" else "Standard deduction"
                add(TaxDeductionLine(sdLabel, standardDeduction))
            }
            if (profile.personalAllowance > 0.0) {
                add(TaxDeductionLine("Personal allowance", effectivePersonalAllowance))
            }
            if (pensionDeduction > 0.0) {
                add(TaxDeductionLine("Pension (${formatRatePercent(profile.deductions.pensionPercentage)}%)", pensionDeduction))
            }
            if (extraDeduction > 0.0) {
                add(TaxDeductionLine("Additional deductions", extraDeduction))
            }
        }

        val minRate = brackets.firstOrNull()?.rate ?: 0.0
        val maxRate = brackets.lastOrNull()?.rate ?: 0.0
        val ruleExplanation = buildString {
            when (profile.countryCode) {
                "NG" -> append("Relief is ${profile.currencySymbol}200,000 (or 1% of gross) plus 20% of gross. Pension is 8% of gross. ")
                "US" -> append("Applies the ${filingLabel ?: "Single"} standard deduction (${profile.currencySymbol}${formatNum(standardDeduction)}). ")
                "GB" -> append("Includes personal allowance (${profile.currencySymbol}${formatNum(effectivePersonalAllowance)}, tapered above ${profile.currencySymbol}100,000). ")
                "CA" -> append("Applies the federal basic personal amount (${profile.currencySymbol}${formatNum(standardDeduction)}). ")
                "AU" -> append("Includes the ${profile.currencySymbol}18,200 tax-free threshold. ")
            }
            append("The taxable base is then taxed band by band, from ${formatRatePercent(minRate)}% up to ${formatRatePercent(maxRate)}%.")
        }

        return TaxComputation(
            profile = profile,
            filingStatusLabel = filingLabel,
            grossIncome = grossIncome,
            deductionLines = deductionLines,
            pensionDeduction = pensionDeduction,
            reliefAllowance = reliefAllowance,
            standardDeduction = standardDeduction,
            effectivePersonalAllowance = effectivePersonalAllowance,
            additionalDeductions = extraDeduction,
            totalDeductions = totalDeductions,
            taxableBase = taxableIncome,
            totalTax = totalTax,
            netTakeHome = netTakeHome,
            effectiveRatePercent = effectiveRate,
            bands = bands,
            ruleExplanation = ruleExplanation,
            smartResult = smart
        )
    }

    private fun formatRatePercent(rate: Double): String {
        return if (rate % 1.0 == 0.0) rate.toInt().toString() else rate.toString()
    }

    private fun formatNum(valNum: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.format(valNum)
    }
}
