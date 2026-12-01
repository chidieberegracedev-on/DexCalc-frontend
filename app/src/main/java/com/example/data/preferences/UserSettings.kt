package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

class UserSettings(private val context: Context) {

    companion object {
        val KEY_DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
        val KEY_TAX_COUNTRY = stringPreferencesKey("tax_country")
        val KEY_LANGUAGE = stringPreferencesKey("app_language")
        val KEY_NUMBER_FORMAT = stringPreferencesKey("number_format")
        val KEY_FAVORITE_CALCULATORS = stringSetPreferencesKey("favorite_calculators")
        val KEY_LAST_CALCULATOR_TYPE = stringPreferencesKey("last_calculator_type")
        val KEY_LAST_CALCULATOR_INPUTS = stringPreferencesKey("last_calculator_inputs")

        val KEY_AUTO_SAVE_CALCULATIONS = booleanPreferencesKey("auto_save_calculations")
        val KEY_SHOW_WORKED_EXAMPLES = booleanPreferencesKey("show_worked_examples")
        val KEY_SHOW_RECOMMENDATIONS = booleanPreferencesKey("show_recommendations")
        val KEY_REMEMBER_LAST_INPUTS = booleanPreferencesKey("remember_last_inputs")
        val KEY_USE_DEX_NUMERIC_PAD = booleanPreferencesKey("use_dex_numeric_pad")
        val KEY_LIVE_RESULT_PREVIEW = booleanPreferencesKey("live_result_preview")

        val KEY_ANALYTICS_ENABLED = booleanPreferencesKey("analytics_enabled")
        val KEY_CRASHLYTICS_ENABLED = booleanPreferencesKey("crashlytics_enabled")
        val KEY_AUTO_REFRESH_RATES = booleanPreferencesKey("auto_refresh_rates")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_WIDGET_HIDE_AMOUNTS = booleanPreferencesKey("widget_hide_amounts")
        val KEY_WIDGET_SIZE_UPCOMING = stringPreferencesKey("widget_size_upcoming")
        val KEY_WIDGET_SIZE_TODAY = stringPreferencesKey("widget_size_today")
        val KEY_WIDGET_SIZE_GOALS = stringPreferencesKey("widget_size_goals")
        val KEY_WIDGET_SIZE_CHECKLIST = stringPreferencesKey("widget_size_checklist")
    }

    val themeModeFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_THEME_MODE] ?: "SYSTEM"
    }

    val widgetHideAmountsFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_WIDGET_HIDE_AMOUNTS] ?: false
    }

    val widgetSizesFlow: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        mapOf(
            "upcoming" to (prefs[KEY_WIDGET_SIZE_UPCOMING] ?: "m"),
            "today" to (prefs[KEY_WIDGET_SIZE_TODAY] ?: "m"),
            "goals" to (prefs[KEY_WIDGET_SIZE_GOALS] ?: "m"),
            "checklist" to (prefs[KEY_WIDGET_SIZE_CHECKLIST] ?: "m")
        )
    }

    val defaultCurrencyFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_DEFAULT_CURRENCY] ?: "USD"
    }

    val selectedTaxCountryFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_TAX_COUNTRY] ?: getDefaultTaxCountry(context)
    }

    val languageFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_LANGUAGE] ?: com.example.util.LocaleHelper.getCurrentLanguageTag()
    }

    val numberFormatFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_NUMBER_FORMAT] ?: "1,234.56"
    }

    val favoriteCalculatorsFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_FAVORITE_CALCULATORS] ?: setOf("CURRENCY", "SALARY", "TAX", "COMPOUND")
    }

    val lastCalculatorStateFlow: Flow<Pair<String?, String?>> = context.dataStore.data.map { prefs ->
        Pair(prefs[KEY_LAST_CALCULATOR_TYPE], prefs[KEY_LAST_CALCULATOR_INPUTS])
    }

    val autoSaveCalculationsFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_SAVE_CALCULATIONS] ?: true
    }

    val showWorkedExamplesFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SHOW_WORKED_EXAMPLES] ?: true
    }

    val showRecommendationsFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SHOW_RECOMMENDATIONS] ?: true
    }

    val rememberLastInputsFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_REMEMBER_LAST_INPUTS] ?: true
    }

    val useDexNumericPadFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_USE_DEX_NUMERIC_PAD] ?: true
    }

    val liveResultPreviewFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_LIVE_RESULT_PREVIEW] ?: false
    }

    val analyticsEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_ANALYTICS_ENABLED] ?: true
    }

    val crashlyticsEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_CRASHLYTICS_ENABLED] ?: true
    }

    val autoRefreshRatesFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_REFRESH_RATES] ?: true
    }

    suspend fun setDefaultCurrency(currencyCode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_CURRENCY] = currencyCode
        }
    }

    suspend fun setTaxCountry(country: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TAX_COUNTRY] = country
        }
    }

    suspend fun setLanguage(languageTag: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LANGUAGE] = languageTag
        }
    }

    suspend fun setNumberFormat(format: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_NUMBER_FORMAT] = format
        }
    }

    suspend fun setAutoSaveCalculations(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_SAVE_CALCULATIONS] = enabled
        }
    }

    suspend fun setShowWorkedExamples(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHOW_WORKED_EXAMPLES] = enabled
        }
    }

    suspend fun setShowRecommendations(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHOW_RECOMMENDATIONS] = enabled
        }
    }

    suspend fun setRememberLastInputs(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_REMEMBER_LAST_INPUTS] = enabled
        }
    }

    suspend fun setAnalyticsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ANALYTICS_ENABLED] = enabled
        }
    }

    suspend fun setCrashlyticsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CRASHLYTICS_ENABLED] = enabled
        }
    }

    suspend fun setAutoRefreshRates(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_REFRESH_RATES] = enabled
        }
    }

    suspend fun setUseDexNumericPad(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_USE_DEX_NUMERIC_PAD] = enabled
        }
    }

    suspend fun setLiveResultPreview(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LIVE_RESULT_PREVIEW] = enabled
        }
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode
        }
    }

    suspend fun setWidgetHideAmounts(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WIDGET_HIDE_AMOUNTS] = enabled
        }
    }

    suspend fun setWidgetSize(widgetId: String, sizeKey: String) {
        val normalized = when (sizeKey.lowercase()) {
            "s", "small" -> "s"
            "l", "large" -> "l"
            else -> "m"
        }
        context.dataStore.edit { prefs ->
            when (widgetId) {
                "upcoming" -> prefs[KEY_WIDGET_SIZE_UPCOMING] = normalized
                "today" -> prefs[KEY_WIDGET_SIZE_TODAY] = normalized
                "goals" -> prefs[KEY_WIDGET_SIZE_GOALS] = normalized
                "checklist" -> prefs[KEY_WIDGET_SIZE_CHECKLIST] = normalized
            }
        }
    }

    suspend fun toggleFavoriteCalculator(calcType: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_FAVORITE_CALCULATORS] ?: setOf("CURRENCY", "SALARY", "TAX", "COMPOUND")
            val updated = if (current.contains(calcType)) {
                current - calcType
            } else {
                current + calcType
            }
            prefs[KEY_FAVORITE_CALCULATORS] = updated
        }
    }

    suspend fun saveLastCalculatorState(calcType: String, inputsJson: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_CALCULATOR_TYPE] = calcType
            prefs[KEY_LAST_CALCULATOR_INPUTS] = inputsJson
        }
    }

    private fun getDefaultTaxCountry(ctx: Context): String {
        return try {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            val simCountry = tm?.simCountryIso?.uppercase()
            if (!simCountry.isNullOrBlank()) {
                val profile = com.example.data.tax.TaxEngine.getProfile(simCountry)
                if (profile.countryCode == simCountry) return profile.country
            }
            val networkCountry = tm?.networkCountryIso?.uppercase()
            if (!networkCountry.isNullOrBlank()) {
                val profile = com.example.data.tax.TaxEngine.getProfile(networkCountry)
                if (profile.countryCode == networkCountry) return profile.country
            }
            val localeCountry = java.util.Locale.getDefault().country
            if (localeCountry.isNotBlank()) {
                val profile = com.example.data.tax.TaxEngine.getProfile(localeCountry)
                if (profile.countryCode == localeCountry) return profile.country
            }
            "Nigeria"
        } catch (_: Exception) {
            "Nigeria"
        }
    }
}
