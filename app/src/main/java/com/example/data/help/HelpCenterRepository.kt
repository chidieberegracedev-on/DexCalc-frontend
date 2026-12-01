package com.example.data.help

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.navigation.NavRoutes

data class HelpArticleSection(
    @StringRes val headingRes: Int? = null,
    @StringRes val bodyRes: Int,
    val bulletPointsRes: List<Int> = emptyList(),
    @StringRes val tipRes: Int? = null
)

data class HelpArticle(
    val id: String,
    val categoryId: String,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val icon: ImageVector,
    val sections: List<HelpArticleSection>,
    val relatedCalculatorRoute: String? = null,
    val directActionRoute: String? = null
)

data class HelpCategory(
    val id: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val articles: List<HelpArticle>
)

object HelpCenterRepository {

    val categories: List<HelpCategory> = listOf(
        HelpCategory(
            id = "getting_started",
            titleRes = R.string.help_cat_getting_started,
            icon = Icons.Outlined.RocketLaunch,
            articles = listOf(
                HelpArticle(
                    id = "getting_started_dexcalc",
                    categoryId = "getting_started",
                    titleRes = R.string.help_art_getting_started_title,
                    summaryRes = R.string.help_art_getting_started_sub,
                    icon = Icons.Outlined.Lightbulb,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_overview,
                            bodyRes = R.string.help_body_getting_started_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_gs_1,
                                R.string.help_bullet_gs_2,
                                R.string.help_bullet_gs_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_best_practices,
                            bodyRes = R.string.help_body_getting_started_2,
                            tipRes = R.string.help_tip_keypad
                        )
                    )
                ),
                HelpArticle(
                    id = "understanding_results",
                    categoryId = "getting_started",
                    titleRes = R.string.help_art_results_title,
                    summaryRes = R.string.help_art_results_sub,
                    icon = Icons.Outlined.Analytics,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_breakdown,
                            bodyRes = R.string.help_body_results_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_res_1,
                                R.string.help_bullet_res_2,
                                R.string.help_bullet_res_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_accuracy,
                            bodyRes = R.string.help_body_results_2,
                            tipRes = R.string.help_tip_rounding
                        )
                    )
                ),
                HelpArticle(
                    id = "managing_history",
                    categoryId = "getting_started",
                    titleRes = R.string.help_art_history_title,
                    summaryRes = R.string.help_art_history_sub,
                    icon = Icons.Outlined.History,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_history_tools,
                            bodyRes = R.string.help_body_history_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_hist_1,
                                R.string.help_bullet_hist_2,
                                R.string.help_bullet_hist_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_privacy,
                            bodyRes = R.string.help_body_history_2,
                            tipRes = R.string.help_tip_export
                        )
                    )
                )
            )
        ),
        HelpCategory(
            id = "calculators",
            titleRes = R.string.help_cat_calculators,
            icon = Icons.Outlined.Calculate,
            articles = listOf(
                HelpArticle(
                    id = "tax_calculator",
                    categoryId = "calculators",
                    titleRes = R.string.calc_tax_title,
                    summaryRes = R.string.help_art_tax_sub,
                    icon = Icons.Outlined.ReceiptLong,
                    relatedCalculatorRoute = NavRoutes.CALC_TAX,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_tax_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_tax_1,
                                R.string.help_bullet_tax_2,
                                R.string.help_bullet_tax_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_formula_tips,
                            bodyRes = R.string.help_body_tax_2,
                            tipRes = R.string.help_tip_tax_bracket
                        )
                    )
                ),
                HelpArticle(
                    id = "loan_calculator",
                    categoryId = "calculators",
                    titleRes = R.string.calc_loan_title,
                    summaryRes = R.string.help_art_loan_sub,
                    icon = Icons.Outlined.AccountBalance,
                    relatedCalculatorRoute = NavRoutes.CALC_LOAN,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_loan_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_loan_1,
                                R.string.help_bullet_loan_2,
                                R.string.help_bullet_loan_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_amortization,
                            bodyRes = R.string.help_body_loan_2,
                            tipRes = R.string.help_tip_loan_rate
                        )
                    )
                ),
                HelpArticle(
                    id = "mortgage_calculator",
                    categoryId = "calculators",
                    titleRes = R.string.calc_mortgage_title,
                    summaryRes = R.string.help_art_mortgage_sub,
                    icon = Icons.Outlined.Home,
                    relatedCalculatorRoute = NavRoutes.CALC_MORTGAGE,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_mortgage_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_mort_1,
                                R.string.help_bullet_mort_2,
                                R.string.help_bullet_mort_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_costs,
                            bodyRes = R.string.help_body_mortgage_2,
                            tipRes = R.string.help_tip_mortgage
                        )
                    )
                ),
                HelpArticle(
                    id = "compound_interest",
                    categoryId = "calculators",
                    titleRes = R.string.calc_compound_title,
                    summaryRes = R.string.help_art_compound_sub,
                    icon = Icons.Outlined.TrendingUp,
                    relatedCalculatorRoute = NavRoutes.CALC_COMPOUND,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_compound_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_comp_1,
                                R.string.help_bullet_comp_2,
                                R.string.help_bullet_comp_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_exponential,
                            bodyRes = R.string.help_body_compound_2,
                            tipRes = R.string.help_tip_compound
                        )
                    )
                ),
                HelpArticle(
                    id = "investment_roi",
                    categoryId = "calculators",
                    titleRes = R.string.calc_roi_title,
                    summaryRes = R.string.help_art_roi_sub,
                    icon = Icons.Outlined.Savings,
                    relatedCalculatorRoute = NavRoutes.CALC_ROI,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_roi_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_roi_1,
                                R.string.help_bullet_roi_2,
                                R.string.help_bullet_roi_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_annualized,
                            bodyRes = R.string.help_body_roi_2,
                            tipRes = R.string.help_tip_roi
                        )
                    )
                ),
                HelpArticle(
                    id = "profit_margin",
                    categoryId = "calculators",
                    titleRes = R.string.calc_margin_title,
                    summaryRes = R.string.help_art_margin_sub,
                    icon = Icons.Outlined.ShowChart,
                    relatedCalculatorRoute = NavRoutes.CALC_MARGIN,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_margin_vs_markup,
                            bodyRes = R.string.help_body_margin_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_marg_1,
                                R.string.help_bullet_marg_2
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_pricing_strategy,
                            bodyRes = R.string.help_body_margin_2,
                            tipRes = R.string.help_tip_margin
                        )
                    )
                ),
                HelpArticle(
                    id = "salary_calculator",
                    categoryId = "calculators",
                    titleRes = R.string.calc_salary_title,
                    summaryRes = R.string.help_art_salary_sub,
                    icon = Icons.Outlined.WorkOutline,
                    relatedCalculatorRoute = NavRoutes.CALC_SALARY,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_salary_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_sal_1,
                                R.string.help_bullet_sal_2,
                                R.string.help_bullet_sal_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_pay_periods,
                            bodyRes = R.string.help_body_salary_2,
                            tipRes = R.string.help_tip_salary
                        )
                    )
                ),
                HelpArticle(
                    id = "currency_converter",
                    categoryId = "calculators",
                    titleRes = R.string.calc_currency_title,
                    summaryRes = R.string.help_art_currency_sub,
                    icon = Icons.Outlined.CurrencyExchange,
                    relatedCalculatorRoute = NavRoutes.CALC_CURRENCY,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_how_it_works,
                            bodyRes = R.string.help_body_currency_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_cur_1,
                                R.string.help_bullet_cur_2,
                                R.string.help_bullet_cur_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_offline_support,
                            bodyRes = R.string.help_body_currency_2,
                            tipRes = R.string.help_tip_currency
                        )
                    )
                )
            )
        ),
        HelpCategory(
            id = "account_privacy",
            titleRes = R.string.help_cat_privacy,
            icon = Icons.Outlined.Shield,
            articles = listOf(
                HelpArticle(
                    id = "data_privacy",
                    categoryId = "account_privacy",
                    titleRes = R.string.help_art_privacy_title,
                    summaryRes = R.string.help_art_privacy_sub,
                    icon = Icons.Outlined.Lock,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_on_device,
                            bodyRes = R.string.help_body_privacy_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_priv_1,
                                R.string.help_bullet_priv_2,
                                R.string.help_bullet_priv_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_no_account,
                            bodyRes = R.string.help_body_privacy_2,
                            tipRes = R.string.help_tip_privacy
                        )
                    )
                ),
                HelpArticle(
                    id = "analytics_reporting",
                    categoryId = "account_privacy",
                    titleRes = R.string.help_art_analytics_title,
                    summaryRes = R.string.help_art_analytics_sub,
                    icon = Icons.Outlined.Assessment,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_telemetry_overview,
                            bodyRes = R.string.help_body_analytics_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_ana_1,
                                R.string.help_bullet_ana_2,
                                R.string.help_bullet_ana_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_opt_out,
                            bodyRes = R.string.help_body_analytics_2,
                            tipRes = R.string.help_tip_analytics
                        )
                    )
                ),
                HelpArticle(
                    id = "managing_saved_data",
                    categoryId = "account_privacy",
                    titleRes = R.string.help_art_saved_data_title,
                    summaryRes = R.string.help_art_saved_data_sub,
                    icon = Icons.Outlined.Storage,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_data_storage,
                            bodyRes = R.string.help_body_saved_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_save_1,
                                R.string.help_bullet_save_2
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_clearing_data,
                            bodyRes = R.string.help_body_saved_2,
                            tipRes = R.string.help_tip_clear
                        )
                    )
                )
            )
        ),
        HelpCategory(
            id = "dexcalc_pro",
            titleRes = R.string.help_cat_pro,
            icon = Icons.Outlined.Star,
            articles = listOf(
                HelpArticle(
                    id = "what_is_dexcalc_pro",
                    categoryId = "dexcalc_pro",
                    titleRes = R.string.help_art_pro_title,
                    summaryRes = R.string.help_art_pro_sub,
                    icon = Icons.Outlined.WorkspacePremium,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_pro_vision,
                            bodyRes = R.string.help_body_pro_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_pro_1,
                                R.string.help_bullet_pro_2,
                                R.string.help_bullet_pro_3
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_early_access,
                            bodyRes = R.string.help_body_pro_2,
                            tipRes = R.string.help_tip_waitlist
                        )
                    )
                ),
                HelpArticle(
                    id = "pro_features",
                    categoryId = "dexcalc_pro",
                    titleRes = R.string.help_art_pro_features_title,
                    summaryRes = R.string.help_art_pro_features_sub,
                    icon = Icons.Outlined.Bolt,
                    sections = listOf(
                        HelpArticleSection(
                            headingRes = R.string.help_sec_features_included,
                            bodyRes = R.string.help_body_features_1,
                            bulletPointsRes = listOf(
                                R.string.help_bullet_feat_1,
                                R.string.help_bullet_feat_2,
                                R.string.help_bullet_feat_3,
                                R.string.help_bullet_feat_4
                            )
                        ),
                        HelpArticleSection(
                            headingRes = R.string.help_sec_pricing,
                            bodyRes = R.string.help_body_features_2,
                            tipRes = R.string.help_tip_pricing
                        )
                    )
                )
            )
        ),
        HelpCategory(
            id = "support",
            titleRes = R.string.help_cat_support,
            icon = Icons.Outlined.SupportAgent,
            articles = listOf(
                HelpArticle(
                    id = "support_send_feedback",
                    categoryId = "support",
                    titleRes = R.string.feedback_header_title,
                    summaryRes = R.string.help_art_feedback_sub,
                    icon = Icons.Outlined.ChatBubbleOutline,
                    directActionRoute = NavRoutes.FEEDBACK,
                    sections = emptyList()
                ),
                HelpArticle(
                    id = "support_request_calculator",
                    categoryId = "support",
                    titleRes = R.string.request_header_title,
                    summaryRes = R.string.help_art_request_sub,
                    icon = Icons.Outlined.PostAdd,
                    directActionRoute = NavRoutes.CALCULATOR_REQUEST,
                    sections = emptyList()
                )
            )
        )
    )

    fun findArticleById(id: String): HelpArticle? {
        return categories.flatMap { it.articles }.find { it.id == id }
    }

    fun getAllArticles(): List<HelpArticle> {
        return categories.flatMap { it.articles }
    }
}
