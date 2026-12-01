package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import com.example.data.preferences.UserSettings
import com.example.telemetry.DexAnalytics
import com.example.telemetry.DexCrashlytics
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DexCalcApplication : Application() {

    companion object {
        private const val TAG = "DexCalcApp"
        lateinit var instance: DexCalcApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        try {
            // 1. Initialize Firebase if not already initialized by provider
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
                Log.i(TAG, "FirebaseApp initialized manually in Application onCreate")
            } else {
                Log.i(TAG, "FirebaseApp already initialized by Google Services Provider")
            }

            // 2. Initialize Telemetry Bridges
            DexAnalytics.init(this)
            DexCrashlytics.init(this)

            // 2b. Initialize Reminder Notification Channel (Stage A)
            com.example.reminder.NotificationHelper.createReminderNotificationChannel(this)

            // 3. Apply persisted user privacy and language preferences immediately
            val userSettings = UserSettings(this)
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val analyticsPref = userSettings.analyticsEnabledFlow.first()
                    val crashlyticsPref = userSettings.crashlyticsEnabledFlow.first()

                    DexAnalytics.setAnalyticsCollectionEnabled(analyticsPref)
                    DexCrashlytics.setCrashlyticsCollectionEnabled(crashlyticsPref)

                    Log.i(
                        TAG,
                        "Initial Privacy Telemetry State Applied -> Analytics: $analyticsPref, Crashlytics: $crashlyticsPref"
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying initial privacy telemetry state", e)
                }
            }

            CoroutineScope(Dispatchers.Main.immediate).launch {
                try {
                    val savedLang = userSettings.languageFlow.first()
                    com.example.util.LocaleHelper.applyLanguage(this@DexCalcApplication, savedLang)
                } catch (e: Exception) {
                    Log.e(TAG, "Error applying initial language preference", e)
                }
            }

            // 4. Initialize Currency Repository (loads offline cache & triggers background refresh if expired)
            com.example.data.currency.CurrencyRepository.init(this)

            // 5. Log App Launch Telemetry (Privacy Safe - No user data)
            DexAnalytics.logAppOpen()
            DexCrashlytics.log("DexCalc Application started - Version ${BuildConfig.VERSION_NAME}")

        } catch (e: Exception) {
            Log.e(TAG, "Failed during Firebase Application setup", e)
        }
    }
}
