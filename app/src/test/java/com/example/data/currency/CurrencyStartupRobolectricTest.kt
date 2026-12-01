package com.example.data.currency

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.currency.api.FrankfurterClient
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CurrencyStartupRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CurrencyRepository.resetForTesting()
    }

    @After
    fun tearDown() {
        CurrencyRepository.resetForTesting()
    }

    @Test
    fun testInitReturnsImmediately_withoutBlockingCaller() {
        val startTime = System.currentTimeMillis()
        CurrencyRepository.init(context)
        val elapsed = System.currentTimeMillis() - startTime

        assertTrue("init() must return immediately without blocking (took ${elapsed}ms)", elapsed < 100)
    }

    @Test
    fun testStartupWithFreshCache_doesNotConstructRetrofitOrApiService() {
        val cacheFile = File(context.filesDir, "frankfurter_rates_cache_v2.json")
        val now = System.currentTimeMillis()
        val json = """
            {
                "baseCurrency": "USD",
                "rateDate": "2026-09-11",
                "fetchTimestamp": $now,
                "provider": "Frankfurter (Blended Reference Rates)",
                "rates": { "USD": 1.0, "EUR": 0.85, "NGN": 1350.0 }
            }
        """.trimIndent()
        cacheFile.writeText(json)

        assertFalse(
            "Default ApiService must not be initialized before init",
            CurrencyRepository.isDefaultApiServiceInitialized()
        )
        assertFalse(
            "FrankfurterClient.apiService must not be initialized before init",
            FrankfurterClient.isApiServiceInitialized()
        )

        CurrencyRepository.init(context)

        assertFalse(
            "Default ApiService must NOT be synchronously initialized during init()",
            CurrencyRepository.isDefaultApiServiceInitialized()
        )
        assertFalse(
            "FrankfurterClient.apiService must NOT be synchronously initialized during init()",
            FrankfurterClient.isApiServiceInitialized()
        )

        // Wait for background IO cache load to complete
        Thread.sleep(150)

        // Even after cache is loaded, Retrofit and ApiService must still NOT be initialized because cache is fresh
        assertFalse(
            "FrankfurterClient.apiService must NOT be initialized when fresh cache is present",
            FrankfurterClient.isApiServiceInitialized()
        )

        cacheFile.delete()
    }

    @Test
    fun testLoadPersistedCache_loadsValidCacheOffMainThread() {
        // Prepare a cached JSON file in filesDir
        val cacheFile = File(context.filesDir, "frankfurter_rates_cache_v2.json")
        val now = System.currentTimeMillis()
        val json = """
            {
                "baseCurrency": "USD",
                "rateDate": "2026-09-11",
                "fetchTimestamp": $now,
                "provider": "Frankfurter (Blended Reference Rates)",
                "rates": { "USD": 1.0, "EUR": 0.85, "NGN": 1350.0 }
            }
        """.trimIndent()
        cacheFile.writeText(json)

        CurrencyRepository.init(context)

        // Wait a short duration for the background IO coroutine to complete
        Thread.sleep(150)

        val state = CurrencyRepository.rateState.value
        assertEquals("Rate state should be FRESH after loading cache", FreshnessStatus.FRESH, state.status)
        assertEquals("Rate date should match cache file", "2026-09-11", state.rateDate)
        assertEquals(1350.0, CurrencyRepository.getRatesSnapshot()["NGN"] ?: 0.0, 0.001)

        // Clean up
        cacheFile.delete()
    }
}
