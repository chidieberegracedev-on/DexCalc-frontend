package com.example.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

sealed class BottomNavItem(
    val route: String,
    @StringRes val titleResId: Int,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
) {
    object Home : BottomNavItem("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home)
    object Calculate : BottomNavItem("calculate", R.string.nav_calculate, Icons.Filled.Calculate, Icons.Outlined.Calculate)
    object Calculators : BottomNavItem("calculate", R.string.nav_calculate, Icons.Filled.Calculate, Icons.Outlined.Calculate)
    object Plans : BottomNavItem("plans", R.string.nav_plans, Icons.Filled.Assignment, Icons.Outlined.Assignment)
    object Calendar : BottomNavItem("calendar", R.string.nav_calendar, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth)
    object More : BottomNavItem("more", R.string.nav_more, Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz)
    object History : BottomNavItem("history", R.string.nav_history, Icons.Filled.History, Icons.Outlined.History)
    object Learn : BottomNavItem("learn", R.string.nav_learn, Icons.Filled.MenuBook, Icons.Outlined.MenuBook)
    object Settings : BottomNavItem("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

object NavRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CALCULATE = "calculate"
    const val CALCULATORS = "calculate"
    const val PLANS = "plans"
    const val CREATE_PLAN = "create_plan"
    const val CREATE_PLAN_WITH_CALC = "create_plan?calcId={calcId}"
    const val PLAN_DETAIL = "plan_detail/{planId}"
    const val CALENDAR = "calendar"
    const val CREATE_SCHEDULE = "create_schedule?type={type}&dateMillis={dateMillis}&hour={hour}&minute={minute}&planId={planId}&calcId={calcId}"
    const val SCHEDULE_DETAIL = "schedule_detail/{compoundId}"
    const val MORE = "more"
    const val HISTORY = "history"
    const val MY_CALCULATIONS = "my_calculations"
    const val SAVED_CALCULATION_DETAIL = "saved_calculation_detail/{calculationId}"
    const val LEARN = "learn"
    const val SETTINGS = "settings"
    const val ACCOUNT = "account"
    const val WIDGET_MANAGER = "widget_manager"

    // Phase 1 Calculators
    const val CALC_TAX = "calc_tax"
    const val CALC_CURRENCY = "calc_currency"
    const val CALC_SALARY = "calc_salary"
    const val CALC_COMPOUND = "calc_compound"

    // Phase 2 Calculators
    const val CALC_LOAN = "calc_loan"
    const val CALC_MORTGAGE = "calc_mortgage"
    const val CALC_MARGIN = "calc_margin"
    const val CALC_ROI = "calc_roi"
    const val CALC_BREAKEVEN = "calc_breakeven"
    const val CALC_DISCOUNT = "calc_discount"
    const val CALC_PERCENTAGE = "calc_percentage"

    // Support & Help System
    const val FEEDBACK = "feedback"
    const val CALCULATOR_REQUEST = "calculator_request"
    const val HELP_CENTER = "help_center"
    const val HELP_ARTICLE = "help_article/{articleId}"
    const val AI_AGENT = "ai_agent"
    const val MONEY_MANAGER = "money_manager"

    fun helpArticleRoute(articleId: String): String = "help_article/$articleId"
    fun savedCalculationDetailRoute(id: Long): String = "saved_calculation_detail/$id"
    fun createPlanRoute(calcId: Long? = null): String = if (calcId != null) "create_plan?calcId=$calcId" else "create_plan"
    fun planDetailRoute(id: Long): String = "plan_detail/$id"
    fun createScheduleRoute(
        type: com.example.data.db.ScheduleType? = null,
        dateMillis: Long? = null,
        hour: Int? = null,
        minute: Int? = null,
        planId: Long? = null,
        calcId: Long? = null
    ): String {
        val t = type?.name ?: ""
        val d = dateMillis ?: 0L
        val h = hour ?: -1
        val m = minute ?: -1
        val p = planId ?: 0L
        val c = calcId ?: 0L
        return "create_schedule?type=$t&dateMillis=$d&hour=$h&minute=$m&planId=$p&calcId=$c"
    }
    fun scheduleDetailRoute(compoundId: String): String = "schedule_detail/$compoundId"
}
