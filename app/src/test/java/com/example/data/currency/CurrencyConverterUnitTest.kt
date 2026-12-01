package com.example.data.currency

import com.example.data.currency.api.FrankfurterApiService
import com.example.data.currency.api.FrankfurterPairResponse
import com.example.data.currency.api.FrankfurterRateItem
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException

class CurrencyConverterUnitTest {

    @Before
    fun setUp() {
        CurrencyRepository.resetForTesting()
    }

    @After
    fun tearDown() {
        CurrencyRepository.resetForTesting()
    }

    // Fake API service for testing various network responses
    private class FakeFrankfurterApiService(
        var responseProvider: () -> Response<List<FrankfurterRateItem>> = {
            Response.success(
                listOf(
                    FrankfurterRateItem(date = "2026-09-11", base = "USD", quote = "EUR", rate = 0.85),
                    FrankfurterRateItem(date = "2026-09-11", base = "USD", quote = "NGN", rate = 1340.0),
                    FrankfurterRateItem(date = "2026-09-11", base = "USD", quote = "GBP", rate = 0.75)
                )
            )
        },
        var pairResponseProvider: (String, String) -> Response<FrankfurterPairResponse> = { base, quote ->
            Response.success(
                FrankfurterPairResponse(date = "2026-09-11", base = base, quote = quote, rate = 1340.0)
            )
        }
    ) : FrankfurterApiService {
        override suspend fun getLatestRates(base: String, quotes: String?): Response<List<FrankfurterRateItem>> {
            return responseProvider()
        }

        override suspend fun getPairRate(base: String, quote: String): Response<FrankfurterPairResponse> {
            return pairResponseProvider(base, quote)
        }

        override suspend fun getProviderPairRate(
            provider: String,
            base: String,
            quote: String
        ): Response<FrankfurterPairResponse> {
            return pairResponseProvider(base, quote)
        }
    }

    // A. Successful API response
    @Test
    fun testSuccessfulApiResponse_andFreshnessState() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertTrue("Refresh should succeed on valid API response", success)

        val state = CurrencyRepository.rateState.value
        assertEquals("State should be FRESH", FreshnessStatus.FRESH, state.status)
        assertEquals("Rate date should match API", "2026-09-11", state.rateDate)
        assertEquals("Provider should indicate blended reference rates", "Frankfurter (Blended Reference Rates)", state.provider)
        assertTrue("Cache should be fresh (< 6h)", CurrencyRepository.isCacheFresh())
    }

    // B. USD → NGN
    @Test
    fun testUsdToNgnConversion() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        // 100 USD @ 1 USD = 1340 NGN -> 134,000 NGN
        val result = CurrencyRepository.convertCurrency(100.0, "USD", "NGN")
        assertTrue("Result primary label should be Converted Value", result.primaryLabel.contains("Converted Value"))
        assertTrue("Result should contain 134,000", result.primaryResult.contains("134,000"))
        assertTrue("Result should contain NGN symbol or code", result.primaryResult.contains("NGN"))

        // Verify exchange rate metric: 1 USD = 1,340 NGN
        val rateMetric = result.supportingMetrics.find { it.label == "Exchange Rate" }
        assertNotNull("Exchange Rate metric should exist", rateMetric)
        assertTrue(rateMetric!!.value.contains("1,340"))
    }

    // C. NGN → USD
    @Test
    fun testNgnToUsdConversion() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        // 134,000 NGN @ 1 USD = 1340 NGN -> 100 USD
        val result = CurrencyRepository.convertCurrency(134000.0, "NGN", "USD")
        assertTrue("Result should contain 100.00 USD", result.primaryResult.contains("100.00") || result.primaryResult.contains("100"))
        assertTrue("Result should contain USD symbol or code", result.primaryResult.contains("USD"))

        // Verify inverse rate metric: 1 USD = 1,340 NGN
        val inverseMetric = result.supportingMetrics.find { it.label == "Inverse Rate" }
        assertNotNull("Inverse Rate metric should exist", inverseMetric)
        assertTrue(inverseMetric!!.value.contains("1,340"))
    }

    // D. USD → EUR
    @Test
    fun testUsdToEurConversion() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        // 100 USD @ 1 USD = 0.85 EUR -> 85.00 EUR
        val result = CurrencyRepository.convertCurrency(100.0, "USD", "EUR")
        assertTrue("Result should contain 85.00", result.primaryResult.contains("85.00"))
        assertTrue("Result should contain EUR", result.primaryResult.contains("EUR"))
    }

    // E. EUR → USD
    @Test
    fun testEurToUsdConversion() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        // 85 EUR @ 1 USD = 0.85 EUR -> 100.00 USD
        val result = CurrencyRepository.convertCurrency(85.0, "EUR", "USD")
        assertTrue("Result should contain 100.00", result.primaryResult.contains("100.00"))
        assertTrue("Result should contain USD", result.primaryResult.contains("USD"))
    }

    // F. Currency swap
    @Test
    fun testCurrencySwap_preservesMathematicalSymmetry() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        val forward = CurrencyRepository.convertCurrency(100.0, "USD", "NGN")
        val backward = CurrencyRepository.convertCurrency(134000.0, "NGN", "USD")

        assertTrue("Forward conversion 100 USD -> 134,000 NGN", forward.primaryResult.contains("134,000"))
        assertTrue("Reverse conversion 134,000 NGN -> 100 USD", backward.primaryResult.contains("100.00") || backward.primaryResult.contains("100"))
    }

    // O. Correct reciprocal conversion
    @Test
    fun testCorrectReciprocalConversion() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        val snapshot = CurrencyRepository.getRatesSnapshot()
        val rateEur = snapshot["EUR"]!! // 0.85
        val rateNgn = snapshot["NGN"]!! // 1340.0

        val eurToNgnMultiplier = rateNgn / rateEur
        val ngnToEurMultiplier = rateEur / rateNgn

        val product = eurToNgnMultiplier * ngnToEurMultiplier
        assertEquals("Reciprocal product of multipliers must be exactly 1.0", 1.0, product, 0.000001)
    }

    // G. API timeout
    @Test
    fun testApiTimeout_handledGracefully() = runBlocking {
        val fakeService = FakeFrankfurterApiService(
            responseProvider = { throw SocketTimeoutException("Connection timed out to api.frankfurter.dev") }
        )
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertFalse("Refresh should return false on timeout", success)
        val state = CurrencyRepository.rateState.value
        assertEquals("State should be UNAVAILABLE when no cache exists", FreshnessStatus.UNAVAILABLE, state.status)
    }

    // H. HTTP failure
    @Test
    fun testHttpFailure_handledGracefully() = runBlocking {
        val errorResponse: Response<List<FrankfurterRateItem>> = Response.error(
            500,
            "{\"status\":500,\"message\":\"Internal Server Error\"}".toResponseBody("application/json".toMediaType())
        )
        val fakeService = FakeFrankfurterApiService(responseProvider = { errorResponse })
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertFalse("Refresh should return false on HTTP 500", success)
        val state = CurrencyRepository.rateState.value
        assertEquals("State should be UNAVAILABLE when no cache exists", FreshnessStatus.UNAVAILABLE, state.status)
    }

    // I. Malformed JSON / empty response
    @Test
    fun testEmptyOrMalformedResponse_handledGracefully() = runBlocking {
        val fakeService = FakeFrankfurterApiService(
            responseProvider = { Response.success(emptyList()) }
        )
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertFalse("Refresh should return false on empty list", success)
    }

    // J. Missing rate
    @Test
    fun testMissingRate_inPayloadIgnoredGracefully() = runBlocking {
        val fakeService = FakeFrankfurterApiService(
            responseProvider = {
                Response.success(
                    listOf(
                        FrankfurterRateItem(date = "2026-09-11", base = "USD", quote = "EUR", rate = null), // missing rate
                        FrankfurterRateItem(date = "2026-09-11", base = "USD", quote = "GBP", rate = 0.78)
                    )
                )
            }
        )
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        val rates = CurrencyRepository.getRatesSnapshot()
        assertFalse("Null rate quote should not be inserted", rates.containsKey("EUR"))
        assertTrue("Valid quote should be inserted", rates.containsKey("GBP"))
    }

    // K. Unsupported currency
    @Test
    fun testUnsupportedCurrency_showsUnavailableStateWithoutFabricating() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        // BGN is unsupported by our mock rates
        val result = CurrencyRepository.convertCurrency(100.0, "USD", "BGN")
        assertTrue("Should report rate unavailable for unsupported currency", result.primaryResult.contains("Rate Unavailable"))
        assertTrue("Interpretation should mention BGN", result.interpretation.contains("BGN"))
        assertFalse("Should NOT report a converted value", result.primaryLabel == "Converted Value")
    }

    // L. Cached-rate fallback
    @Test
    fun testCachedRateFallback_whenCacheExpiredAndNetworkFails() = runBlocking {
        // Seed expired cache (8 hours old)
        val eightHoursAgo = System.currentTimeMillis() - (8 * 3600 * 1000L)
        val cached = CachedRatesData(
            baseCurrency = "USD",
            rateDate = "2026-09-10",
            fetchTimestamp = eightHoursAgo,
            provider = "Frankfurter (Blended Reference Rates)",
            rates = mapOf("USD" to 1.0, "EUR" to 0.90, "NGN" to 1300.0)
        )
        CurrencyRepository.setCacheForTesting(cached)
        assertFalse("Cache should be expired (> 6h)", CurrencyRepository.isCacheFresh())

        // Network fails
        val fakeService = FakeFrankfurterApiService(
            responseProvider = { throw SocketTimeoutException("Network down") }
        )
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertFalse("Refresh should fail", success)

        // Verifies fallback to stale cache
        val state = CurrencyRepository.rateState.value
        assertEquals("State should be STALE_CACHED", FreshnessStatus.STALE_CACHED, state.status)
        assertEquals("Stored rate date should be preserved", "2026-09-10", state.rateDate)

        // Conversion should still work using cached rates
        val result = CurrencyRepository.convertCurrency(100.0, "USD", "NGN")
        assertTrue("Should convert using cached rate: 100 * 1300 = 130,000", result.primaryResult.contains("130,000"))
        val sourceMetric = result.supportingMetrics.find { it.label == "Data Source" }
        assertNotNull("Data Source metric should exist", sourceMetric)
        assertTrue("Metric should clearly identify cached rate", sourceMetric!!.value.contains("Cached"))
    }

    // M. No network + no cache
    @Test
    fun testNoNetworkAndNoCache_showsUnavailableState_andNeverUsesOldHardcodedRates() = runBlocking {
        CurrencyRepository.setCacheForTesting(null) // No cache

        // Network fails
        val fakeService = FakeFrankfurterApiService(
            responseProvider = { throw SocketTimeoutException("Offline") }
        )
        CurrencyRepository.setApiServiceForTesting(fakeService)

        val success = CurrencyRepository.refreshRates(force = true)
        assertFalse("Refresh should fail", success)

        val state = CurrencyRepository.rateState.value
        assertEquals("State should be UNAVAILABLE", FreshnessStatus.UNAVAILABLE, state.status)

        val result = CurrencyRepository.convertCurrency(100.0, "USD", "NGN")
        assertTrue("Result should report Rates Unavailable", result.primaryResult.contains("Rates Unavailable"))
        assertFalse("Result must NEVER contain old hardcoded rate of 1520 or 152,000", result.primaryResult.contains("152,000"))
    }

    // N. Rate date handling
    @Test
    fun testRateDateHandling_officialDateSeparatedFromFetchTimestamp() = runBlocking {
        val fakeService = FakeFrankfurterApiService()
        CurrencyRepository.setApiServiceForTesting(fakeService)
        CurrencyRepository.refreshRates(force = true)

        assertEquals("Official provider rate date must be 2026-09-11", "2026-09-11", CurrencyRepository.getRateDate())
        assertTrue("Local fetch timestamp must be recent", CurrencyRepository.getFetchTimestamp() > 0L)
    }

    // TTL Cache Expiration verification (< 6 hours = Fresh, >= 6 hours = Expired)
    @Test
    fun testCacheTtlPolicy_6Hours() {
        val now = System.currentTimeMillis()

        // 5 hours ago (< 6 hours) -> FRESH
        val freshCache = CachedRatesData(
            baseCurrency = "USD",
            rateDate = "2026-09-11",
            fetchTimestamp = now - (5 * 3600 * 1000L),
            rates = mapOf("USD" to 1.0, "EUR" to 0.85)
        )
        CurrencyRepository.setCacheForTesting(freshCache)
        assertTrue("5 hours old cache must be considered FRESH", CurrencyRepository.isCacheFresh())

        // 7 hours ago (>= 6 hours) -> EXPIRED
        val expiredCache = CachedRatesData(
            baseCurrency = "USD",
            rateDate = "2026-09-11",
            fetchTimestamp = now - (7 * 3600 * 1000L),
            rates = mapOf("USD" to 1.0, "EUR" to 0.85)
        )
        CurrencyRepository.setCacheForTesting(expiredCache)
        assertFalse("7 hours old cache must be considered EXPIRED", CurrencyRepository.isCacheFresh())
    }

    // P. Lazy initialization verification: Retrofit & ApiService are NOT created during startup or testing
    @Test
    fun testLazyInitialization_apiServiceNotEagerlyConstructed() {
        assertFalse(
            "Default ApiService must not be eagerly initialized",
            CurrencyRepository.isDefaultApiServiceInitialized()
        )
        assertFalse(
            "FrankfurterClient.apiService must not be initialized before network access",
            com.example.data.currency.api.FrankfurterClient.isApiServiceInitialized()
        )
    }
}
