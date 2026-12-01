package com.example.monetization

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.telemetry.DexAnalytics
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

object InterstitialAdManager {
    private const val TAG = "DexCalcInterstitial"
    private const val MAX_RETRIES = 3
    private val RETRY_DELAYS_MS = longArrayOf(5_000L, 15_000L, 30_000L)

    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false
    private var retryCount = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingRetryRunnable: Runnable? = null

    fun preload(context: Context) {
        if (!AdConfig.isAdsEnabled || !AdConfig.interstitial_enabled) {
            Log.d(TAG, "PRELOAD_SKIPPED: Ads or interstitials disabled in AdConfig")
            return
        }
        if (isLoading) {
            Log.d(TAG, "PRELOAD_SKIPPED: Already loading")
            return
        }
        if (interstitialAd != null) {
            Log.d(TAG, "PRELOAD_SKIPPED: Ad already loaded and ready")
            return
        }

        // Cancel any pending retry runnable since we are launching a load now
        pendingRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRetryRunnable = null

        isLoading = true
        Log.d(TAG, "PRELOAD_STARTED: unitId=${AdConfig.INTERSTITIAL_AD_UNIT_ID}, retryAttempt=$retryCount")

        val adRequest = AdRequest.Builder().build()
        val appContext = context.applicationContext
        try {
            InterstitialAd.load(
                appContext,
                AdConfig.INTERSTITIAL_AD_UNIT_ID,
                adRequest,
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        isLoading = false
                        retryCount = 0
                        interstitialAd = ad
                        Log.d(TAG, "PRELOAD_SUCCESS: Interstitial ready to show")
                        DexAnalytics.logEvent("ad_interstitial_loaded")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoading = false
                        interstitialAd = null
                        Log.w(TAG, "PRELOAD_FAILED: code=${error.code}, message=${error.message}")
                        DexAnalytics.logEvent(
                            "ad_interstitial_failed",
                            mapOf("error_code" to error.code.toString(), "message" to error.message)
                        )
                        scheduleRetry(appContext)
                    }
                }
            )
        } catch (e: Exception) {
            isLoading = false
            Log.e(TAG, "PRELOAD_EXCEPTION: ${e.message}", e)
            scheduleRetry(appContext)
        }
    }

    private fun scheduleRetry(context: Context) {
        if (retryCount < MAX_RETRIES) {
            val delayMs = RETRY_DELAYS_MS.getOrElse(retryCount) { 30_000L }
            retryCount++
            Log.d(TAG, "RETRY_SCHEDULED: attempt=$retryCount, delay=${delayMs}ms")
            val runnable = Runnable {
                pendingRetryRunnable = null
                preload(context)
            }
            pendingRetryRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
        } else {
            Log.w(TAG, "MAX_RETRIES_REACHED: Will retry on next calculation opportunity or user trigger")
            retryCount = 0
        }
    }

    fun showIfAvailable(activity: Activity, onComplete: () -> Unit) {
        if (!AdConfig.isAdsEnabled || !AdConfig.interstitial_enabled) {
            onComplete()
            return
        }

        if (activity.isFinishing || activity.isDestroyed) {
            Log.w(TAG, "ACTIVITY_UNAVAILABLE: Activity is finishing or destroyed")
            onComplete()
            return
        }
        Log.d(TAG, "ACTIVITY_VALID: activity=${activity.localClassName}")

        val ad = interstitialAd
        if (ad != null) {
            Log.d(TAG, "SHOW_ATTEMPT")
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    interstitialAd = null
                    AdConfig.onInterstitialShown()
                    Log.d(TAG, "SHOWED")
                    DexAnalytics.logEvent("ad_interstitial_shown")
                }

                override fun onAdDismissedFullScreenContent() {
                    interstitialAd = null
                    Log.d(TAG, "DISMISSED")
                    DexAnalytics.logEvent("ad_interstitial_dismissed")
                    preload(activity.applicationContext)
                    onComplete()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    interstitialAd = null
                    Log.w(TAG, "SHOW_FAILED: code=${adError.code}, message=${adError.message}")
                    DexAnalytics.logEvent(
                        "ad_interstitial_failed",
                        mapOf("error_code" to adError.code.toString(), "message" to adError.message)
                    )
                    preload(activity.applicationContext)
                    onComplete()
                }
            }
            ad.show(activity)
        } else {
            // Interstitial not loaded: do not block user, preload next immediately
            Log.d(TAG, "AD_NOT_READY: Interstitial not loaded, triggering preload")
            DexAnalytics.logEvent("ad_interstitial_skipped")
            preload(activity.applicationContext)
            onComplete()
        }
    }

    fun dispose() {
        pendingRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRetryRunnable = null
        interstitialAd = null
        isLoading = false
        retryCount = 0
    }

    // Testing and diagnostic hooks
    fun isAdLoaded(): Boolean = interstitialAd != null
    fun isLoading(): Boolean = isLoading
    fun getRetryCount(): Int = retryCount
    fun setInterstitialAdForTesting(ad: InterstitialAd?) { interstitialAd = ad }
    fun setRetryCountForTesting(count: Int) { retryCount = count }
}

