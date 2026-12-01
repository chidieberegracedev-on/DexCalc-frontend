package com.example

import com.example.telemetry.DexAnalytics
import com.example.telemetry.DexCrashlytics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class TelemetryUnitTest {

    @Test
    fun testAnalyticsPrivacyToggle() {
        DexAnalytics.setAnalyticsCollectionEnabled(false)
        assertFalse(DexAnalytics.isEnabled())

        // Calling logEvent when disabled should be a safe no-op
        DexAnalytics.logEvent("test_event", mapOf("calc_type" to "TAX"))
        DexAnalytics.logCalculationComplete("TAX", "Total Tax: $100")

        DexAnalytics.setAnalyticsCollectionEnabled(true)
        assertTrue(DexAnalytics.isEnabled())
    }

    @Test
    fun testCrashlyticsPrivacyToggle() {
        DexCrashlytics.setCrashlyticsCollectionEnabled(false)
        assertFalse(DexCrashlytics.isEnabled())

        // Calling Crashlytics diagnostics when disabled should be a safe no-op
        DexCrashlytics.log("Diagnostic breadcrumb")
        DexCrashlytics.setCurrentScreen("home")
        DexCrashlytics.setActiveCalculator("SALARY")
        DexCrashlytics.recordException(RuntimeException("Non-fatal test"))

        DexCrashlytics.setCrashlyticsCollectionEnabled(true)
        assertTrue(DexCrashlytics.isEnabled())
    }
}

