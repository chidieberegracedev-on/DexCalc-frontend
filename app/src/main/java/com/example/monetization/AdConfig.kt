package com.example.monetization

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.telemetry.DexAnalytics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AdConfig {
    // Production AdMob Ad Unit IDs
    const val APP_ID = "ca-app-pub-8451933386874185~1384309363"
    const val BANNER_AD_UNIT_ID = "ca-app-pub-8451933386874185/4006463652"
    const val PROD_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-8451933386874185/3371008564"
    const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"
    const val NATIVE_AD_UNIT_ID = "ca-app-pub-8451933386874185/7754136970"

    // Optional override for testing
    var testAdUnitIdOverride: String? = null

    val INTERSTITIAL_AD_UNIT_ID: String
        get() = testAdUnitIdOverride ?: if (com.example.BuildConfig.DEBUG) {
            TEST_INTERSTITIAL_AD_UNIT_ID
        } else {
            PROD_INTERSTITIAL_AD_UNIT_ID
        }

    /**
     * Master Ad Toggle flag. When false, all ads (Banner, Native, Interstitial) are hidden.
     */
    var isAdsEnabled by mutableStateOf(true)

    /**
     * Remote Config / Feature Flags (Future-proofing)
     */
    var banner_enabled by mutableStateOf(true)
    var interstitial_enabled by mutableStateOf(true)
    var native_enabled by mutableStateOf(true)
    var interstitial_frequency by mutableStateOf(4)
    var interstitial_cooldown_minutes by mutableStateOf(3)

    private val _adsEnabledFlow = MutableStateFlow(true)
    val adsEnabledFlow: StateFlow<Boolean> = _adsEnabledFlow.asStateFlow()

    // State management for Interstitial Burst & Cooldown
    var savedCalculationCount = 0
        private set
    var interstitialsShownInCycle = 0
        private set
    var cooldownStartTime = 0L
        private set
    var isInCooldown = false
        private set

    var testCooldownElapsedOverride: Long? = null

    fun setAdsEnabledState(enabled: Boolean) {
        isAdsEnabled = enabled
        _adsEnabledFlow.value = enabled
        if (!enabled) {
            InterstitialAdManager.dispose()
        }
    }

    private fun checkCooldownState() {
        if (isInCooldown) {
            val cooldownMs = interstitial_cooldown_minutes * 60 * 1000L
            val elapsed = testCooldownElapsedOverride ?: (System.currentTimeMillis() - cooldownStartTime)
            if (elapsed >= cooldownMs) {
                isInCooldown = false
                interstitialsShownInCycle = 0
                cooldownStartTime = 0L
                savedCalculationCount = 0
                android.util.Log.d("DexCalcInterstitial", "COOLDOWN_EXPIRED: Resetting cycle")
            }
        }
    }

    /**
     * Called when a unique calculation is completed and saved.
     * Returns true if an interstitial is eligible to show according to burst & cooldown rules.
     * Note: The trigger is consumed in onInterstitialShown() when the ad is actually displayed,
     * so that unready ads or unavailable activities do not permanently consume the opportunity.
     */
    fun incrementCalculationAndShouldShowAd(): Boolean {
        if (!isAdsEnabled || !interstitial_enabled) return false

        checkCooldownState()

        if (isInCooldown) {
            DexAnalytics.logEvent("ad_cooldown_active")
            android.util.Log.d("DexCalcInterstitial", "COOLDOWN_ACTIVE")
            return false
        }

        savedCalculationCount++

        return if (savedCalculationCount >= interstitial_frequency) {
            android.util.Log.d("DexCalcInterstitial", "CALCULATION_TRIGGER count=$savedCalculationCount")
            true
        } else {
            false
        }
    }

    /**
     * Called when interstitial is actually displayed to user.
     * Consumes the calculation trigger, increments burst cycle count,
     * and starts cooldown after 3 interstitials.
     */
    fun onInterstitialShown() {
        savedCalculationCount = 0
        interstitialsShownInCycle++
        android.util.Log.d("DexCalcInterstitial", "SHOWED: interstitialsShownInCycle=$interstitialsShownInCycle")
        if (interstitialsShownInCycle >= 3) {
            isInCooldown = true
            cooldownStartTime = System.currentTimeMillis()
            android.util.Log.d("DexCalcInterstitial", "COOLDOWN_STARTED: 3-minute cooldown initiated")
        }
    }

    fun resetState() {
        savedCalculationCount = 0
        interstitialsShownInCycle = 0
        cooldownStartTime = 0L
        isInCooldown = false
        testCooldownElapsedOverride = null
        testAdUnitIdOverride = null
    }
}

