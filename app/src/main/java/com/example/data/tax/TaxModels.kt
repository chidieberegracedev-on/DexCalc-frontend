package com.example.data.tax

data class TaxBracket(
    val max: Double?, // null means infinity / highest tier
    val rate: Double  // percentage e.g. 15.0 for 15%
)

data class DeductionConfig(
    val standardDeduction: Double = 0.0,
    val pensionPercentage: Double = 0.0,
    val reliefAllowancePercentage: Double = 0.0,
    val flatReliefAllowance: Double = 0.0
)

data class FilingStatusOption(
    val id: String,
    val label: String,
    val standardDeduction: Double,
    val brackets: List<TaxBracket>
)

data class TaxProfile(
    val country: String,                     // Display name (e.g. "Nigeria", "United States")
    val countryCode: String = "GEN",         // ISO 3166-1 alpha-2 code (e.g. "NG", "US", "GB", "CA", "AU", "GEN")
    val currency: String,                    // ISO 4217 code (e.g. "NGN", "USD")
    val currencySymbol: String,              // Currency Symbol (e.g. "₦", "$")
    val taxType: String,                     // Tax system label (e.g. "Income Tax (P.A.Y.E)")
    val defaultTaxBrackets: List<TaxBracket> = emptyList(),
    val deductions: DeductionConfig = DeductionConfig(),
    val filingStatuses: List<FilingStatusOption> = emptyList(),
    val personalAllowance: Double = 0.0,
    val allowancePhaseoutThreshold: Double = 0.0,
    val isGeneric: Boolean = false,
    val status: String = "supported",        // "supported" | "planned" | "unavailable"
    val taxYear: Int = 2024                  // Actual year corresponding to the tax data used
) {
    val isSupported: Boolean get() = status == "supported"
}
