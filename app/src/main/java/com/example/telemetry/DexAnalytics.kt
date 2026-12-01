package com.example.telemetry

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Production-ready privacy-conscious Firebase Analytics bridge for DexCalc.
 *
 * Privacy Invariants:
 * - NO calculation monetary amounts
 * - NO financial inputs (salaries, interest rates, mortgage balances, taxes)
 * - NO calculation outputs or history records
 * - NO user personal information (PII)
 * Only feature usage, screen views, and diagnostic telemetry are logged.
 */
object DexAnalytics {

    private const val TAG = "DexAnalytics"
    private var firebaseAnalytics: FirebaseAnalytics? = null
    private var isCollectionEnabled: Boolean = true

    fun init(context: Context) {
        try {
            firebaseAnalytics = FirebaseAnalytics.getInstance(context.applicationContext)
            Log.i(TAG, "FirebaseAnalytics initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize FirebaseAnalytics", e)
        }
    }

    /**
     * Toggles Firebase Analytics collection according to user privacy preference.
     * Persisted in DataStore and applied immediately to Firebase SDK.
     */
    fun setAnalyticsCollectionEnabled(enabled: Boolean) {
        isCollectionEnabled = enabled
        try {
            firebaseAnalytics?.setAnalyticsCollectionEnabled(enabled)
            Log.i(TAG, "Firebase Analytics collection set to: $enabled")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set Analytics collection state", e)
        }
    }

    fun isEnabled(): Boolean = isCollectionEnabled

    fun logAppOpen() {
        if (!isCollectionEnabled) return
        try {
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.APP_OPEN, Bundle())
            Log.d(TAG, "[Event] app_open")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging app_open event", e)
        }
    }

    fun logScreenView(screenName: String, screenClass: String = "DexCalcActivity") {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName)
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenClass)
            }
            firebaseAnalytics?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
            Log.d(TAG, "[Event] screen_view -> screen=$screenName")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging screen_view event", e)
        }
    }

    fun logCalculatorOpen(calculatorType: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("calculator_type", calculatorType)
            }
            firebaseAnalytics?.logEvent("calculator_open", bundle)
            Log.d(TAG, "[Event] calculator_open -> type=$calculatorType")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging calculator_open event", e)
        }
    }

    /**
     * Logs calculation execution.
     * STRICT PRIVACY: Only calculator type and duration are recorded.
     * NO financial values, amounts, or results are included.
     */
    fun logCalculationComplete(calculatorType: String, summary: String = "") {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("calculator_type", calculatorType)
                putBoolean("has_result", true)
            }
            firebaseAnalytics?.logEvent("calculation_complete", bundle)
            Log.d(TAG, "[Event] calculation_complete -> type=$calculatorType")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging calculation_complete event", e)
        }
    }

    fun logFavoriteAction(calculatorKey: String, isFavorite: Boolean) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("calculator_key", calculatorKey)
                putBoolean("is_favorite", isFavorite)
            }
            firebaseAnalytics?.logEvent("favorite_action", bundle)
            Log.d(TAG, "[Event] favorite_action -> key=$calculatorKey, fav=$isFavorite")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging favorite_action event", e)
        }
    }

    fun logLearnArticleOpen(articleId: String, title: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("article_id", articleId)
                putString("article_title", title)
            }
            firebaseAnalytics?.logEvent("learn_article_open", bundle)
            Log.d(TAG, "[Event] learn_article_open -> id=$articleId")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging learn_article_open event", e)
        }
    }

    fun logCurrencySwap(fromCurrency: String, toCurrency: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("from_currency", fromCurrency)
                putString("to_currency", toCurrency)
            }
            firebaseAnalytics?.logEvent("currency_swap", bundle)
            Log.d(TAG, "[Event] currency_swap -> $fromCurrency to $toCurrency")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging currency_swap event", e)
        }
    }

    fun logSettingChanged(settingKey: String, value: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("setting_key", settingKey)
                putString("setting_value", value)
            }
            firebaseAnalytics?.logEvent("setting_changed", bundle)
            Log.d(TAG, "[Event] setting_changed -> key=$settingKey")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging setting_changed event", e)
        }
    }

    fun logHistoryAction(action: String, count: Int = 1) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("history_action", action)
                putInt("item_count", count)
            }
            firebaseAnalytics?.logEvent("history_action", bundle)
            Log.d(TAG, "[Event] history_action -> action=$action, count=$count")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging history_action event", e)
        }
    }

    fun logFeedbackPageOpen() {
        if (!isCollectionEnabled) return
        try {
            firebaseAnalytics?.logEvent("feedback_page_open", Bundle())
            Log.d(TAG, "[Event] feedback_page_open")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging feedback_page_open event", e)
        }
    }

    fun logFeedbackSubmitted(feedbackCategory: String, appVersion: String, language: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("feedback_category", feedbackCategory)
                putString("app_version", appVersion)
                putString("language", language)
            }
            firebaseAnalytics?.logEvent("feedback_submitted", bundle)
            Log.d(TAG, "[Event] feedback_submitted -> category=$feedbackCategory")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging feedback_submitted event", e)
        }
    }

    fun logFeedbackSubmissionFailed(feedbackCategory: String, errorType: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("feedback_category", feedbackCategory)
                putString("error_type", errorType)
            }
            firebaseAnalytics?.logEvent("feedback_submission_failed", bundle)
            Log.d(TAG, "[Event] feedback_submission_failed -> category=$feedbackCategory, error=$errorType")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging feedback_submission_failed event", e)
        }
    }

    fun logCalculatorRequestPageOpen() {
        if (!isCollectionEnabled) return
        try {
            firebaseAnalytics?.logEvent("calculator_request_page_open", Bundle())
            Log.d(TAG, "[Event] calculator_request_page_open")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging calculator_request_page_open event", e)
        }
    }

    fun logCalculatorRequestSubmitted(appVersion: String, language: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("app_version", appVersion)
                putString("language", language)
            }
            firebaseAnalytics?.logEvent("calculator_request_submitted", bundle)
            Log.d(TAG, "[Event] calculator_request_submitted")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging calculator_request_submitted event", e)
        }
    }

    fun logCalculatorRequestFailed(errorType: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("error_type", errorType)
            }
            firebaseAnalytics?.logEvent("calculator_request_failed", bundle)
            Log.d(TAG, "[Event] calculator_request_failed -> error=$errorType")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging calculator_request_failed event", e)
        }
    }

    fun logHelpCenterOpen() {
        if (!isCollectionEnabled) return
        try {
            firebaseAnalytics?.logEvent("help_center_open", Bundle())
            Log.d(TAG, "[Event] help_center_open")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging help_center_open event", e)
        }
    }

    fun logHelpArticleOpen(articleId: String, category: String) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                putString("article_id", articleId)
                putString("category", category)
            }
            firebaseAnalytics?.logEvent("help_article_open", bundle)
            Log.d(TAG, "[Event] help_article_open -> id=$articleId, category=$category")
        } catch (e: Exception) {
            Log.e(TAG, "Error logging help_article_open event", e)
        }
    }

    fun logEvent(eventName: String, bundle: Bundle) {
        if (!isCollectionEnabled) return
        try {
            firebaseAnalytics?.logEvent(eventName, bundle)
            Log.d(TAG, "[Event] $eventName (bundle)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to log analytics event $eventName", e)
        }
    }

    fun logEvent(eventName: String, params: Map<String, String> = emptyMap()) {
        if (!isCollectionEnabled) return
        try {
            val bundle = Bundle().apply {
                params.forEach { (key, value) -> putString(key, value) }
            }
            firebaseAnalytics?.logEvent(eventName, bundle)
            Log.d(TAG, "[Event] $eventName -> $params")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to log analytics event $eventName", e)
        }
    }
}
