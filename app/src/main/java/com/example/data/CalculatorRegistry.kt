package com.example.data

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.*

data class CalculatorInfo(
    val key: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    @StringRes val categoryRes: Int,
    val route: String,
    val icon: ImageVector,
    val tileColor: Color,
    @StringRes val tagRes: Int? = null
)

object CalculatorRegistry {
    val allCalculators: List<CalculatorInfo> = listOf(
        CalculatorInfo("CURRENCY", R.string.calc_currency_title, R.string.calc_currency_sub, R.string.cat_most_used, NavRoutes.CALC_CURRENCY, Icons.Default.CurrencyExchange, TileCurrency, R.string.tag_realtime),
        CalculatorInfo("SALARY", R.string.calc_salary_title, R.string.calc_salary_sub, R.string.cat_most_used, NavRoutes.CALC_SALARY, Icons.Default.Payments, TileSalary, R.string.tag_popular),
        CalculatorInfo("TAX", R.string.calc_tax_title, R.string.calc_tax_sub, R.string.cat_most_used, NavRoutes.CALC_TAX, Icons.Default.ReceiptLong, TileTax, R.string.tag_popular),
        CalculatorInfo("COMPOUND", R.string.calc_compound_title, R.string.calc_compound_sub, R.string.cat_most_used, NavRoutes.CALC_COMPOUND, Icons.Default.TrendingUp, TileCompound, R.string.tag_wealth),
        CalculatorInfo("MORTGAGE", R.string.calc_mortgage_title, R.string.calc_mortgage_sub, R.string.cat_personal, NavRoutes.CALC_MORTGAGE, Icons.Default.HomeWork, TileMortgage, R.string.tag_property),
        CalculatorInfo("LOAN", R.string.calc_business_loan_title, R.string.calc_business_loan_sub, R.string.cat_business, NavRoutes.CALC_LOAN, Icons.Default.AccountBalance, TileLoan, R.string.tag_business),
        CalculatorInfo("MARGIN", R.string.calc_profit_margin_title, R.string.calc_profit_margin_sub, R.string.cat_business, NavRoutes.CALC_MARGIN, Icons.Default.PieChart, TileMargin, R.string.tag_business),
        CalculatorInfo("ROI", R.string.calc_roi_title, R.string.calc_roi_sub, R.string.cat_business, NavRoutes.CALC_ROI, Icons.Default.ShowChart, TileRoi, R.string.tag_wealth),
        CalculatorInfo("BREAKEVEN", R.string.calc_break_even_title, R.string.calc_break_even_sub, R.string.cat_business, NavRoutes.CALC_BREAKEVEN, Icons.Default.BarChart, TileBreakEven, R.string.tag_business),
        CalculatorInfo("DISCOUNT", R.string.calc_discount_title, R.string.calc_discount_sub, R.string.cat_personal, NavRoutes.CALC_DISCOUNT, Icons.Default.LocalOffer, TileDiscount, R.string.tag_retail),
        CalculatorInfo("PERCENTAGE", R.string.calc_percentage_title, R.string.calc_percentage_sub, R.string.cat_personal, NavRoutes.CALC_PERCENTAGE, Icons.Default.Percent, TilePercentage, R.string.tag_essential)
    )

    private val mapByKey: Map<String, CalculatorInfo> = allCalculators.associateBy { it.key }

    fun getInfo(key: String): CalculatorInfo {
        return mapByKey[key] ?: allCalculators[0]
    }
}
