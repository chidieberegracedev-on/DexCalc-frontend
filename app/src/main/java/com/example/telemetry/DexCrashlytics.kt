package com.example.telemetry

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Production-ready privacy-conscious Firebase Crashlytics bridge for DexCalc.
 *
 * Privacy Invariants:
 * - Diagnostic context ONLY (screen names, calculator types, app version, error types)
 * - STRICTLY NO user financial values, calculation inputs/outputs, or personal data.
 */
object DexCrashlytics {

    private const val TAG = "DexCrashlytics"
    private var crashlytics: FirebaseCrashlytics? = null
    private var isCrashlyticsEnabled: Boolean = true

    fun init(context: Context) {
        try {
            crashlytics = FirebaseCrashlytics.getInstance()
            // Set base diagnostic metadata (Non-sensitive)
            crashlytics?.setCustomKey("app_version", BuildConfig.VERSION_NAME)
            crashlytics?.setCustomKey("version_code", BuildConfig.VERSION_CODE)
            crashlytics?.setCustomKey("android_api", Build.VERSION.SDK_INT)
            crashlytics?.setCustomKey("device_manufacturer", Build.MANUFACTURER)
            crashlytics?.setCustomKey("device_model", Build.MODEL)
            Log.i(TAG, "FirebaseCrashlytics initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize FirebaseCrashlytics", e)
        }
    }

    /**
     * Toggles Firebase Crashlytics collection according to user privacy preference.
     * Persisted in DataStore and applied immediately to Firebase SDK.
     */
    fun setCrashlyticsCollectionEnabled(enabled: Boolean) {
        isCrashlyticsEnabled = enabled
        try {
            crashlytics?.setCrashlyticsCollectionEnabled(enabled)
            Log.i(TAG, "Firebase Crashlytics collection set to: $enabled")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set Crashlytics collection state", e)
        }
    }

    fun isEnabled(): Boolean = isCrashlyticsEnabled

    fun setCurrentScreen(screenName: String) {
        setCustomKey("current_screen", screenName)
        log("Navigated to screen: $screenName")
    }

    fun setActiveCalculator(calculatorType: String) {
        setCustomKey("active_calculator", calculatorType)
        log("Opened calculator: $calculatorType")
    }

    fun setAppLanguage(language: String) {
        setCustomKey("app_language", language)
    }

    fun setCustomKey(key: String, value: String) {
        if (!isCrashlyticsEnabled) return
        try {
            crashlytics?.setCustomKey(key, value)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting Crashlytics custom key $key", e)
        }
    }

    fun setCustomKey(key: String, value: Boolean) {
        if (!isCrashlyticsEnabled) return
        try {
            crashlytics?.setCustomKey(key, value)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting Crashlytics custom boolean key $key", e)
        }
    }

    fun setCustomKey(key: String, value: Int) {
        if (!isCrashlyticsEnabled) return
        try {
            crashlytics?.setCustomKey(key, value)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting Crashlytics custom int key $key", e)
        }
    }

    /**
     * Adds breadcrumb message to the Crashlytics session log.
     */
    fun log(message: String) {
        if (!isCrashlyticsEnabled) return
        try {
            crashlytics?.log(message)
            Log.d(TAG, "[Breadcrumb] $message")
        } catch (e: Exception) {
            Log.e(TAG, "Error writing Crashlytics log", e)
        }
    }

    /**
     * Records non-fatal exception with optional safe context information.
     */
    fun recordException(throwable: Throwable, contextInfo: String? = null) {
        if (!isCrashlyticsEnabled) return
        try {
            if (contextInfo != null) {
                crashlytics?.log("Exception Context: $contextInfo")
            }
            crashlytics?.recordException(throwable)
            Log.w(TAG, "[Handled Exception Recorded] $contextInfo", throwable)
        } catch (e: Exception) {
            Log.e(TAG, "Error recording Crashlytics exception", e)
        }
    }

    /**
     * Controlled verification utility for development/QA testing.
     * Throws an explicit test exception to verify Crashlytics reporting pipeline.
     */
    fun triggerControlledTestCrash() {
        log("Controlled QA test crash initiated")
        throw RuntimeException("DexCalc Crashlytics Verification: Test Crash")
    }
}
