package com.example.monetization

import android.app.Activity
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.telemetry.DexAnalytics
import com.google.android.gms.ads.*
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Adaptive Banner Ad component shown fixed above the bottom navigation bar.
 * Reads ad unit ID from AdConfig.BANNER_AD_UNIT_ID.
 * Respects AdConfig.isAdsEnabled and AdConfig.banner_enabled.
 */
@Composable
fun AdBannerView(
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xFF151923)
) {
    if (!AdConfig.isAdsEnabled || !AdConfig.banner_enabled) return

    val context = LocalContext.current
    var isAdLoaded by remember { mutableStateOf(false) }
    var adFailedToLoad by remember { mutableStateOf(false) }

    if (adFailedToLoad) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                val adView = AdView(ctx).apply {
                    val displayMetrics = ctx.resources.displayMetrics
                    val adWidthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        (ctx as? Activity)?.windowManager?.currentWindowMetrics?.bounds?.width()
                            ?: displayMetrics.widthPixels
                    } else {
                        displayMetrics.widthPixels
                    }
                    val density = displayMetrics.density
                    val adWidth = (adWidthPx / density).toInt() - 16
                    val safeWidth = if (adWidth > 0) adWidth else 320

                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, safeWidth))
                    adUnitId = AdConfig.BANNER_AD_UNIT_ID
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            isAdLoaded = true
                            adFailedToLoad = false
                            DexAnalytics.logEvent("ad_banner_loaded")
                        }

                        override fun onAdImpression() {
                            DexAnalytics.logEvent("ad_banner_impression")
                        }

                        override fun onAdClicked() {
                            DexAnalytics.logEvent("ad_banner_clicked")
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isAdLoaded = false
                            adFailedToLoad = true
                            DexAnalytics.logEvent(
                                "ad_banner_failed",
                                mapOf("error_code" to error.code.toString())
                            )
                        }
                    }
                    loadAd(AdRequest.Builder().build())
                }
                adView
            },
            update = { adView ->
                if (!AdConfig.isAdsEnabled || !AdConfig.banner_enabled) {
                    adView.visibility = android.view.View.GONE
                } else {
                    adView.visibility = android.view.View.VISIBLE
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Reusable Native Ad Card placed after the first calculator category section.
 * Reads ad unit ID from AdConfig.NATIVE_AD_UNIT_ID.
 * If a native ad fails to load or is not ready, displays NOTHING.
 */
@Composable
fun AdNativeCard(
    modifier: Modifier = Modifier,
    onProUpgradeClick: () -> Unit = {},
    compactStyle: Boolean = false,
    isDark: Boolean = true
) {
    if (!AdConfig.isAdsEnabled || !AdConfig.native_enabled) return

    val context = LocalContext.current
    var loadedNativeAd by remember { mutableStateOf<NativeAd?>(null) }
    var adFailedToLoad by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val adLoader = AdLoader.Builder(context, AdConfig.NATIVE_AD_UNIT_ID)
            .forNativeAd { nativeAd ->
                loadedNativeAd = nativeAd
                adFailedToLoad = false
                DexAnalytics.logEvent("ad_native_loaded")
            }
            .withAdListener(object : AdListener() {
                override fun onAdImpression() {
                    DexAnalytics.logEvent("ad_native_impression")
                }

                override fun onAdClicked() {
                    DexAnalytics.logEvent("ad_native_clicked")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    adFailedToLoad = true
                    DexAnalytics.logEvent(
                        "ad_native_failed",
                        mapOf("error_code" to error.code.toString())
                    )
                }
            })
            .withNativeAdOptions(NativeAdOptions.Builder().build())
            .build()

        adLoader.loadAd(AdRequest.Builder().build())

        onDispose {
            loadedNativeAd?.destroy()
        }
    }

    val nativeAd = loadedNativeAd
    if (nativeAd == null || adFailedToLoad) {
        // Display NOTHING if native ad fails to load or hasn't loaded
        return
    }

    val cardRadius = if (compactStyle) 28.dp else 24.dp
    val cardBg = when {
        compactStyle && isDark -> Color(0xFF0E0E0F)
        compactStyle && !isDark -> Color(0xFFFFFFFF)
        else -> Color(0xFF151923)
    }
    val cardBorder = when {
        compactStyle && isDark -> Color(0xFF262628)
        compactStyle && !isDark -> Color(0xFFDCDCE0)
        else -> Color(0xFF232938)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(cardRadius))
            .padding(horizontal = if (compactStyle) 18.dp else 16.dp, vertical = 14.dp)
            .semantics { contentDescription = "Sponsored advertisement" }
    ) {
        AndroidView(
            factory = { ctx ->
                val nativeAdView = NativeAdView(ctx)
                val container = FrameLayout(ctx)
                container.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )

                val badgeColor = if (compactStyle) {
                    android.graphics.Color.parseColor("#8E8E93")
                } else {
                    android.graphics.Color.parseColor("#F59E0B")
                }
                val headlineColor = if (compactStyle && !isDark) {
                    android.graphics.Color.parseColor("#111113")
                } else {
                    android.graphics.Color.parseColor("#F5F5F5")
                }
                val bodyColor = if (compactStyle && !isDark) {
                    android.graphics.Color.parseColor("#6E6E73")
                } else {
                    android.graphics.Color.parseColor("#8E8E93")
                }

                val badgeView = TextView(ctx).apply {
                    text = "SPONSORED"
                    textSize = 10f
                    letterSpacing = 0.06f
                    setTextColor(badgeColor)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }

                val headlineView = TextView(ctx).apply {
                    text = nativeAd.headline
                    textSize = 15f
                    setTextColor(headlineColor)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }

                val bodyView = TextView(ctx).apply {
                    text = nativeAd.body ?: ""
                    textSize = 12f
                    setTextColor(bodyColor)
                }

                val flexLayout = android.widget.LinearLayout(ctx).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    addView(badgeView)
                    addView(headlineView)
                    if (!nativeAd.body.isNullOrEmpty()) {
                        addView(bodyView)
                    }
                }

                container.addView(flexLayout)
                nativeAdView.headlineView = headlineView
                if (!nativeAd.body.isNullOrEmpty()) {
                    nativeAdView.bodyView = bodyView
                }
                nativeAdView.setNativeAd(nativeAd)
                nativeAdView.addView(container)
                nativeAdView
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Alias for backward compatibility
 */
@Composable
fun AdNativeView(
    modifier: Modifier = Modifier,
    onProUpgradeClick: () -> Unit = {},
    compactStyle: Boolean = false,
    isDark: Boolean = true
) {
    AdNativeCard(
        modifier = modifier,
        onProUpgradeClick = onProUpgradeClick,
        compactStyle = compactStyle,
        isDark = isDark
    )
}

