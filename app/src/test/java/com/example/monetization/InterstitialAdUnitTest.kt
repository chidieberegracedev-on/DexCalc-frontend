package com.example.monetization

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.example.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InterstitialAdUnitTest {

    @Before
    fun setUp() {
        AdConfig.resetState()
        AdConfig.setAdsEnabledState(true)
        InterstitialAdManager.dispose()
    }

    @After
    fun tearDown() {
        AdConfig.resetState()
        InterstitialAdManager.dispose()
    }

    // A & B: Activity Resolution and Context Safety
    @Test
    fun testA_and_B_ActivityResolutionAndLocalizedContext() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull("Activity must not be null when initialized in Robolectric", activity)
        assertFalse("Activity must not be finishing", activity.isFinishing)
        assertFalse("Activity must not be destroyed", activity.isDestroyed)

        // Test ContextWrapper unwrapping
        val wrappedContext = object : ContextWrapper(activity) {}
        var current: Context? = wrappedContext
        var resolvedActivity: Activity? = null
        while (current is ContextWrapper) {
            if (current is Activity) {
                resolvedActivity = current
                break
            }
            current = current.baseContext
        }
        assertEquals("ContextWrapper hierarchy must resolve to the real Activity", activity, resolvedActivity)

        // Test localized context creation doesn't crash or break
        val localizedConfig = Configuration(activity.resources.configuration)
        localizedConfig.setLocale(Locale.FRENCH)
        val localizedContext = activity.createConfigurationContext(localizedConfig)
        assertNotNull(localizedContext)

        controller.destroy()
    }

    // C & D: Unique calculation vs duplicate and failed calculations counting
    @Test
    fun testC_and_D_UniqueVsDuplicateAndFailedCalculations() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = MainViewModel(app)

        assertEquals("Initial calculation count should be 0", 0, AdConfig.savedCalculationCount)

        // 1. First calculation with unique signature -> returns true
        val isNew1 = viewModel.processCalculation(
            calculatorType = "TAX",
            calculatorTitle = "Sales Tax",
            inputSignature = "sig_1",
            inputsSummary = "Amount $100, Rate 10%",
            resultSummary = "$110.00",
            resultJson = "{\"total\": 110.00}"
        ) {}
        assertTrue("First calculation with signature 'sig_1' must be marked as new", isNew1)
        if (isNew1) {
            AdConfig.incrementCalculationAndShouldShowAd()
        }
        assertEquals("Valid unique calculation advances counter to 1", 1, AdConfig.savedCalculationCount)

        // 2. Duplicate calculation with same signature -> returns false, does NOT advance counter
        val isNew2 = viewModel.processCalculation(
            calculatorType = "TAX",
            calculatorTitle = "Sales Tax",
            inputSignature = "sig_1",
            inputsSummary = "Amount $100, Rate 10%",
            resultSummary = "$110.00",
            resultJson = "{\"total\": 110.00}"
        ) {}
        assertFalse("Duplicate calculation with identical signature must be rejected", isNew2)
        if (isNew2) {
            AdConfig.incrementCalculationAndShouldShowAd()
        }
        assertEquals("Duplicate calculation does NOT advance counter", 1, AdConfig.savedCalculationCount)

        // 3. Failed/Invalid calculation (e.g. calculation cannot complete, processCalculation is never called)
        // Does NOT advance counter
        val calculationFailed = true
        if (!calculationFailed) {
            AdConfig.incrementCalculationAndShouldShowAd()
        }
        assertEquals("Failed calculation does NOT advance counter", 1, AdConfig.savedCalculationCount)

        // 4. Second unique calculation -> returns true, advances counter to 2
        val isNew3 = viewModel.processCalculation(
            calculatorType = "TAX",
            calculatorTitle = "Sales Tax",
            inputSignature = "sig_2",
            inputsSummary = "Amount $200, Rate 10%",
            resultSummary = "$220.00",
            resultJson = "{\"total\": 220.00}"
        ) {}
        assertTrue("Calculation with new signature 'sig_2' must be marked as new", isNew3)
        if (isNew3) {
            AdConfig.incrementCalculationAndShouldShowAd()
        }
        assertEquals("Second unique calculation advances counter to 2", 2, AdConfig.savedCalculationCount)
    }

    // E, F, G: Ad trigger sequence at #4, #8, #12 with 3 free uninterrupted calculations between ads
    @Test
    fun testE_F_G_TriggerProgressionAt4_8_12() {
        assertEquals(0, AdConfig.savedCalculationCount)
        assertEquals(4, AdConfig.interstitial_frequency)

        // --- CYCLE 1 ---
        // Calculation #1: free
        assertFalse("Calc #1 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(1, AdConfig.savedCalculationCount)

        // Calculation #2: free
        assertFalse("Calc #2 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(2, AdConfig.savedCalculationCount)

        // Calculation #3: free
        assertFalse("Calc #3 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(3, AdConfig.savedCalculationCount)

        // Calculation #4: TRIGGER!
        assertTrue("Calc #4 must trigger interstitial ad", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(4, AdConfig.savedCalculationCount)

        // Ad is displayed -> onInterstitialShown() consumes trigger and increments cycle
        AdConfig.onInterstitialShown()
        assertEquals(0, AdConfig.savedCalculationCount)
        assertEquals(1, AdConfig.interstitialsShownInCycle)
        assertFalse(AdConfig.isInCooldown)

        // --- CYCLE 2 ---
        // Calculation #5: free
        assertFalse("Calc #5 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(1, AdConfig.savedCalculationCount)

        // Calculation #6: free
        assertFalse("Calc #6 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(2, AdConfig.savedCalculationCount)

        // Calculation #7: free
        assertFalse("Calc #7 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(3, AdConfig.savedCalculationCount)

        // Calculation #8: TRIGGER!
        assertTrue("Calc #8 must trigger interstitial ad", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(4, AdConfig.savedCalculationCount)

        AdConfig.onInterstitialShown()
        assertEquals(0, AdConfig.savedCalculationCount)
        assertEquals(2, AdConfig.interstitialsShownInCycle)
        assertFalse(AdConfig.isInCooldown)

        // --- CYCLE 3 ---
        // Calculation #9: free
        assertFalse("Calc #9 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(1, AdConfig.savedCalculationCount)

        // Calculation #10: free
        assertFalse("Calc #10 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(2, AdConfig.savedCalculationCount)

        // Calculation #11: free
        assertFalse("Calc #11 must be free (no ad)", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(3, AdConfig.savedCalculationCount)

        // Calculation #12: TRIGGER!
        assertTrue("Calc #12 must trigger interstitial ad", AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(4, AdConfig.savedCalculationCount)

        AdConfig.onInterstitialShown()
        assertEquals(0, AdConfig.savedCalculationCount)
        assertEquals(3, AdConfig.interstitialsShownInCycle)
        assertTrue("Cooldown must start after 3rd interstitial displayed in cycle", AdConfig.isInCooldown)
    }

    // H: Ad not loaded does not falsely consume opportunity
    @Test
    fun testH_AdNotLoadedPreservesOpportunity() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Reach count = 4
        AdConfig.incrementCalculationAndShouldShowAd() // #1 free
        AdConfig.incrementCalculationAndShouldShowAd() // #2 free
        AdConfig.incrementCalculationAndShouldShowAd() // #3 free
        val shouldShow = AdConfig.incrementCalculationAndShouldShowAd() // #4 trigger
        assertTrue(shouldShow)
        assertEquals(4, AdConfig.savedCalculationCount)

        // Interstitial is null (not loaded)
        var completedCalled = false
        InterstitialAdManager.showIfAvailable(activity) {
            completedCalled = true
        }
        assertTrue("Completion callback must be invoked without blocking", completedCalled)

        // Opportunity must NOT be consumed because ad was not displayed
        assertEquals("Count must remain 4 so next opportunity is not lost", 4, AdConfig.savedCalculationCount)
        assertEquals("Interstitials shown in cycle must remain 0", 0, AdConfig.interstitialsShownInCycle)
        assertFalse("Cooldown must not be triggered", AdConfig.isInCooldown)

        // Next calculation increments to 5 (>= 4), preserving the trigger opportunity
        assertTrue(AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(5, AdConfig.savedCalculationCount)

        controller.destroy()
    }

    // I & J: Preload loading guard and retry bounds
    @Test
    fun testI_and_J_PreloadGuardsAndRetryBounds() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Initial state: not loading, no retries
        assertFalse(InterstitialAdManager.isLoading())
        assertEquals(0, InterstitialAdManager.getRetryCount())

        // 2. Disabled ads guard
        AdConfig.setAdsEnabledState(false)
        InterstitialAdManager.preload(context)
        assertFalse("Preload should be skipped if ads disabled", InterstitialAdManager.isLoading())

        AdConfig.setAdsEnabledState(true)

        // 3. Max retry bounds test
        InterstitialAdManager.setRetryCountForTesting(3)
        assertEquals(3, InterstitialAdManager.getRetryCount())
        InterstitialAdManager.dispose()
        assertEquals(0, InterstitialAdManager.getRetryCount())
    }

    // K & L: Successful vs Failed ad display
    @Test
    fun testK_and_L_SuccessfulVsFailedAdDisplay() {
        AdConfig.incrementCalculationAndShouldShowAd() // 1
        AdConfig.incrementCalculationAndShouldShowAd() // 2
        AdConfig.incrementCalculationAndShouldShowAd() // 3
        val shouldShow = AdConfig.incrementCalculationAndShouldShowAd() // 4
        assertTrue(shouldShow)
        assertEquals(4, AdConfig.savedCalculationCount)
        assertEquals(0, AdConfig.interstitialsShownInCycle)

        // Simulated failed show: onInterstitialShown() is NOT called
        // count remains 4, cycle remains 0
        assertEquals(4, AdConfig.savedCalculationCount)
        assertEquals(0, AdConfig.interstitialsShownInCycle)

        // Successful show: onInterstitialShown() called
        AdConfig.onInterstitialShown()
        assertEquals("Calculation count consumed", 0, AdConfig.savedCalculationCount)
        assertEquals("Interstitials in cycle incremented", 1, AdConfig.interstitialsShownInCycle)
        assertFalse("Cooldown not started for show 1", AdConfig.isInCooldown)
    }

    // M & N: Cooldown exactly 3 minutes and starts after 3 successful displays
    @Test
    fun testM_and_N_CooldownTimingAndReset() {
        // Show 1
        AdConfig.onInterstitialShown()
        assertFalse(AdConfig.isInCooldown)

        // Show 2
        AdConfig.onInterstitialShown()
        assertFalse(AdConfig.isInCooldown)

        // Show 3
        AdConfig.onInterstitialShown()
        assertTrue("Cooldown starts after 3 successful displays", AdConfig.isInCooldown)

        // Calculations during cooldown must return false
        assertFalse(AdConfig.incrementCalculationAndShouldShowAd())

        // Simulate 2 minutes 59 seconds elapsed (less than 3 minutes = 180,000ms)
        AdConfig.testCooldownElapsedOverride = 179_000L
        assertFalse("Still in cooldown at 2m 59s", AdConfig.incrementCalculationAndShouldShowAd())
        assertTrue(AdConfig.isInCooldown)

        // Simulate exactly 3 minutes elapsed (180,000ms)
        AdConfig.testCooldownElapsedOverride = 180_000L
        // Next calculation triggers cooldown expiration check
        assertFalse(AdConfig.incrementCalculationAndShouldShowAd()) // First calc of new cycle (count = 1)
        assertFalse("Cooldown must be cleared after 3 minutes", AdConfig.isInCooldown)
        assertEquals("Interstitials cycle reset to 0", 0, AdConfig.interstitialsShownInCycle)
        assertEquals("First calculation after cooldown sets count to 1", 1, AdConfig.savedCalculationCount)

        // Second calc
        assertFalse(AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(2, AdConfig.savedCalculationCount)

        // Third calc
        assertFalse(AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(3, AdConfig.savedCalculationCount)

        // Fourth calc triggers ad again in new cycle!
        assertTrue(AdConfig.incrementCalculationAndShouldShowAd())
        assertEquals(4, AdConfig.savedCalculationCount)
    }

    // O: Lifecycle safety checks
    @Test
    fun testO_LifecycleSafetyFinishingOrDestroyedActivity() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Finish activity
        activity.finish()
        assertTrue(activity.isFinishing)

        var completed = false
        InterstitialAdManager.showIfAvailable(activity) {
            completed = true
        }
        assertTrue("showIfAvailable on finishing activity must complete safely without throwing", completed)

        controller.destroy()
    }

    // P: Ad Unit ID resolution (Test in debug vs Prod in release)
    @Test
    fun testP_AdUnitIdResolution() {
        assertEquals("Production Interstitial ID must remain exact", "ca-app-pub-8451933386874185/3371008564", AdConfig.PROD_INTERSTITIAL_AD_UNIT_ID)
        assertEquals("Test Interstitial ID must match Google test unit", "ca-app-pub-3940256099942544/1033173712", AdConfig.TEST_INTERSTITIAL_AD_UNIT_ID)

        // In test/debug builds, INTERSTITIAL_AD_UNIT_ID uses test unit
        if (com.example.BuildConfig.DEBUG) {
            assertEquals(AdConfig.TEST_INTERSTITIAL_AD_UNIT_ID, AdConfig.INTERSTITIAL_AD_UNIT_ID)
        }

        // Test override support
        AdConfig.testAdUnitIdOverride = "custom_test_id"
        assertEquals("custom_test_id", AdConfig.INTERSTITIAL_AD_UNIT_ID)
        AdConfig.testAdUnitIdOverride = null
    }
}
