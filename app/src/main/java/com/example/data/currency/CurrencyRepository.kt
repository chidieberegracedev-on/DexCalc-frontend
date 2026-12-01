package com.example.data.currency

import android.content.Context
import android.util.Log
import com.example.data.currency.api.FrankfurterApiService
import com.example.data.currency.api.FrankfurterClient
import com.example.data.currency.api.FrankfurterHistoricalApiService
import com.example.data.currency.api.FrankfurterPairResponse
import com.example.engine.SmartResult
import com.example.engine.SupportingMetric
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CurrencyInfo(
    val code: String,          // ISO 4217 code (e.g. "USD", "NGN")
    val name: String,          // Currency Name (e.g. "United States Dollar")
    val symbol: String,        // Currency Symbol (e.g. "$", "₦")
    val flagEmoji: String,     // Flag or regional indicator emoji
    val decimalDigits: Int = 2, // Precision (e.g. 0 for JPY, 2 for USD, 3 for BHD)
    val region: String = "Global" // Region grouping e.g. "Americas", "Africa", "Europe", "Asia", "Middle East", "Oceania"
)

enum class FreshnessStatus {
    FRESH,          // Fresh from API (< 6 hours)
    STALE_CACHED,   // From local cache (>= 6 hours, or offline fallback)
    UNAVAILABLE     // No rate data in cache and no network
}

data class CurrencyRateState(
    val status: FreshnessStatus = FreshnessStatus.UNAVAILABLE,
    val rateDate: String = "",
    val fetchTimestamp: Long = 0L,
    val provider: String = "Frankfurter (Blended Reference Rates)",
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
)

data class HistoricalRatePoint(
    val date: String,
    val rate: Double
)

sealed interface HistoricalSeriesState {
    data object Loading : HistoricalSeriesState
    data class Available(
        val points: List<HistoricalRatePoint>,
        val changePercent: Double,
        val startDate: String,
        val endDate: String
    ) : HistoricalSeriesState
    data class Unavailable(val reason: String) : HistoricalSeriesState
}

data class CurrencyConversionComputation(
    val isAvailable: Boolean,
    val isSameCurrency: Boolean,
    val missingCurrencyCode: String?,
    val amount: Double,
    val convertedAmount: Double?,
    val rateMultiplier: Double?,
    val inverseRate: Double?,
    val fromInfo: CurrencyInfo,
    val toInfo: CurrencyInfo,
    val rateDate: String,
    val provider: String,
    val isFresh: Boolean,
    val rateFromUsd: Double?,
    val rateToUsd: Double?,
    val smartResult: SmartResult
)

object CurrencyRepository {

    private const val TAG = "CurrencyRepository"
    const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L // 6-hour freshness window

    private var appContext: Context? = null
    private var testApiService: FrankfurterApiService? = null
    private var testHistoricalApiService: FrankfurterHistoricalApiService? = null
    private var defaultApiServiceDelegate = lazy {
        FrankfurterClient.apiService
    }
    private val defaultApiService: FrankfurterApiService
        get() = defaultApiServiceDelegate.value
    internal fun isDefaultApiServiceInitialized(): Boolean = defaultApiServiceDelegate.isInitialized()
    private val apiService: FrankfurterApiService
        get() = testApiService ?: defaultApiService

    private var defaultHistoricalApiServiceDelegate = lazy {
        FrankfurterClient.historicalApiService
    }
    private val historicalApiService: FrankfurterHistoricalApiService
        get() = testHistoricalApiService ?: defaultHistoricalApiServiceDelegate.value

    private data class CachedHistoricalEntry(
        val state: HistoricalSeriesState.Available,
        val fetchedAtMillis: Long
    )
    private val historicalCache = java.util.concurrent.ConcurrentHashMap<String, CachedHistoricalEntry>()

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()

    @Volatile
    private var activeRates: Map<String, Double> = emptyMap()
    @Volatile
    private var activeRateDate: String = ""
    @Volatile
    private var activeFetchTimestamp: Long = 0L
    @Volatile
    private var activeProvider: String = "Frankfurter (Blended Reference Rates)"

    @Volatile
    private var stateEpoch: Long = 0L
    private var initJob: Job? = null

    private val _rateState = MutableStateFlow(CurrencyRateState())
    val rateState: StateFlow<CurrencyRateState> = _rateState.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        initJob?.cancel()
        val epoch = stateEpoch
        initJob = repositoryScope.launch {
            loadPersistedCache()
            if (stateEpoch == epoch && !isCacheFresh()) {
                refreshRates(force = false)
            }
        }
    }

    private fun logWarning(tag: String, msg: String, throwable: Throwable? = null) {
        try {
            if (throwable != null) Log.w(tag, msg, throwable) else Log.w(tag, msg)
        } catch (_: Throwable) {
            // Safe fallback during pure JVM unit testing when android.util.Log is unmocked
        }
    }

    internal fun loadPersistedCache() {
        val cached = CurrencyCacheManager.loadCache(appContext)
        if (cached != null && cached.rates.isNotEmpty()) {
            activeRates = cached.rates
            activeRateDate = cached.rateDate
            activeFetchTimestamp = cached.fetchTimestamp
            activeProvider = cached.provider

            val isFresh = (System.currentTimeMillis() - cached.fetchTimestamp) < CACHE_TTL_MS
            _rateState.value = CurrencyRateState(
                status = if (isFresh) FreshnessStatus.FRESH else FreshnessStatus.STALE_CACHED,
                rateDate = cached.rateDate,
                fetchTimestamp = cached.fetchTimestamp,
                provider = cached.provider,
                isRefreshing = false
            )
        } else {
            activeRates = emptyMap()
            activeRateDate = ""
            activeFetchTimestamp = 0L
            _rateState.value = CurrencyRateState(
                status = FreshnessStatus.UNAVAILABLE,
                rateDate = "",
                fetchTimestamp = 0L,
                provider = activeProvider,
                isRefreshing = false
            )
        }
    }

    fun isCacheFresh(): Boolean {
        if (activeRates.isEmpty() || activeFetchTimestamp <= 0L) return false
        return (System.currentTimeMillis() - activeFetchTimestamp) < CACHE_TTL_MS
    }

    suspend fun refreshRates(force: Boolean = false): Boolean {
        if (!force && isCacheFresh()) {
            return true // Fresh (< 6h), skip redundant network call
        }
        if (!refreshMutex.tryLock()) {
            return false // Already refreshing, avoid concurrent duplicate calls
        }
        val startEpoch = stateEpoch
        try {
            _rateState.update { it.copy(isRefreshing = true, errorMessage = null) }
            val response = apiService.getLatestRates(base = "USD")
            if (startEpoch != stateEpoch) {
                return false
            }
            if (response.isSuccessful) {
                val body = response.body()
                if (!body.isNullOrEmpty()) {
                    val newRates = mutableMapOf<String, Double>()
                    newRates["USD"] = 1.0
                    var officialDate = ""
                    for (item in body) {
                        val quote = item.quote
                        val rate = item.rate
                        if (!quote.isNullOrBlank() && rate != null && rate > 0.0) {
                            newRates[quote] = rate
                        }
                        if (officialDate.isEmpty() && !item.date.isNullOrBlank()) {
                            officialDate = item.date
                        }
                    }
                    if (newRates.isNotEmpty()) {
                        if (startEpoch != stateEpoch) {
                            return false
                        }
                        val fetchTime = System.currentTimeMillis()
                        val providerName = "Frankfurter (Blended Reference Rates)"
                        activeRates = newRates
                        activeRateDate = officialDate
                        activeFetchTimestamp = fetchTime
                        activeProvider = providerName

                        val cacheData = CachedRatesData(
                            baseCurrency = "USD",
                            rateDate = officialDate,
                            fetchTimestamp = fetchTime,
                            provider = providerName,
                            rates = newRates
                        )
                        CurrencyCacheManager.saveCache(appContext, cacheData)

                        _rateState.value = CurrencyRateState(
                            status = FreshnessStatus.FRESH,
                            rateDate = officialDate,
                            fetchTimestamp = fetchTime,
                            provider = providerName,
                            isRefreshing = false,
                            errorMessage = null
                        )
                        return true
                    }
                }
            }

            // Network / HTTP failure: Fallback to stale cache if available, else mark UNAVAILABLE
            val currentCache = CurrencyCacheManager.loadCache(appContext)
            if (currentCache != null && currentCache.rates.isNotEmpty()) {
                activeRates = currentCache.rates
                activeRateDate = currentCache.rateDate
                activeFetchTimestamp = currentCache.fetchTimestamp
                activeProvider = currentCache.provider
                _rateState.value = CurrencyRateState(
                    status = FreshnessStatus.STALE_CACHED,
                    rateDate = currentCache.rateDate,
                    fetchTimestamp = currentCache.fetchTimestamp,
                    provider = currentCache.provider,
                    isRefreshing = false,
                    errorMessage = "HTTP ${response.code()}. Using cached offline rates."
                )
            } else {
                activeRates = emptyMap()
                _rateState.value = CurrencyRateState(
                    status = FreshnessStatus.UNAVAILABLE,
                    rateDate = "",
                    fetchTimestamp = 0L,
                    provider = activeProvider,
                    isRefreshing = false,
                    errorMessage = "HTTP ${response.code()}: Rates unavailable."
                )
            }
            return false
        } catch (e: Exception) {
            logWarning(TAG, "Rate refresh error: ${e.message}", e)
            val currentCache = CurrencyCacheManager.loadCache(appContext)
            if (currentCache != null && currentCache.rates.isNotEmpty()) {
                activeRates = currentCache.rates
                activeRateDate = currentCache.rateDate
                activeFetchTimestamp = currentCache.fetchTimestamp
                activeProvider = currentCache.provider
                _rateState.value = CurrencyRateState(
                    status = FreshnessStatus.STALE_CACHED,
                    rateDate = currentCache.rateDate,
                    fetchTimestamp = currentCache.fetchTimestamp,
                    provider = currentCache.provider,
                    isRefreshing = false,
                    errorMessage = "Connection offline. Using cached rates."
                )
            } else {
                activeRates = emptyMap()
                _rateState.value = CurrencyRateState(
                    status = FreshnessStatus.UNAVAILABLE,
                    rateDate = "",
                    fetchTimestamp = 0L,
                    provider = activeProvider,
                    isRefreshing = false,
                    errorMessage = "Network error: ${e.message ?: "Unable to reach server"}"
                )
            }
            return false
        } finally {
            _rateState.update { it.copy(isRefreshing = false) }
            refreshMutex.unlock()
        }
    }

    suspend fun fetchPairRate(base: String, quote: String): Result<FrankfurterPairResponse> {
        return try {
            val response = apiService.getPairRate(base, quote)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Pair request failed with code: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCbnPairRate(base: String, quote: String): Result<FrankfurterPairResponse> {
        return try {
            val response = apiService.getProviderPairRate("cbn", base.lowercase(Locale.US), quote.lowercase(Locale.US))
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("CBN pair request failed with code: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getRatesSnapshot(): Map<String, Double> = activeRates

    fun getRateDate(): String = activeRateDate

    fun getFetchTimestamp(): Long = activeFetchTimestamp

    fun getProvider(): String = activeProvider

    // Testing hooks
    fun setApiServiceForTesting(service: FrankfurterApiService) {
        testApiService = service
    }

    fun setHistoricalApiServiceForTesting(service: FrankfurterHistoricalApiService?) {
        testHistoricalApiService = service
        historicalCache.clear()
    }

    suspend fun fetchHistoricalSeries(
        fromCurrencyCode: String,
        toCurrencyCode: String,
        days: Int = 30
    ): HistoricalSeriesState {
        val from = fromCurrencyCode.uppercase(Locale.US)
        val to = toCurrencyCode.uppercase(Locale.US)
        if (from == to) {
            return HistoricalSeriesState.Unavailable("Same currency — fixed 1:1 ratio.")
        }

        val cacheKey = "$from->$to:$days"
        val now = System.currentTimeMillis()
        historicalCache[cacheKey]?.let { cached ->
            if ((now - cached.fetchedAtMillis) < CACHE_TTL_MS) {
                return cached.state
            }
        }

        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val endDate = sdf.format(Date(now))
            val startDate = sdf.format(Date(now - days.toLong() * 24L * 60L * 60L * 1000L))

            var points: List<HistoricalRatePoint> = emptyList()

            // 1. Try direct pair history from Frankfurter v2
            val directResp = runCatching {
                historicalApiService.getHistoricalRates(
                    startDate = startDate,
                    endDate = endDate,
                    base = from,
                    quotes = to
                )
            }.getOrNull()

            if (directResp != null && directResp.isSuccessful) {
                points = directResp.body().orEmpty()
                    .filter { !it.date.isNullOrBlank() && it.rate != null && it.rate > 0.0 && it.quote.equals(to, ignoreCase = true) }
                    .map { HistoricalRatePoint(it.date!!, it.rate!!) }
                    .sortedBy { it.date }
            }

            // 2. Fallback to USD cross-rate history if direct pair returned < 2 points
            if (points.size < 2) {
                val quotesNeeded = listOf(from, to).filter { it != "USD" }.distinct().joinToString(",")
                if (quotesNeeded.isNotEmpty()) {
                    val crossResp = runCatching {
                        historicalApiService.getHistoricalRates(
                            startDate = startDate,
                            endDate = endDate,
                            base = "USD",
                            quotes = quotesNeeded
                        )
                    }.getOrNull()

                    if (crossResp != null && crossResp.isSuccessful) {
                        val byDate = crossResp.body().orEmpty()
                            .filter { !it.date.isNullOrBlank() && !it.quote.isNullOrBlank() && it.rate != null && it.rate > 0.0 }
                            .groupBy { it.date!! }

                        points = byDate.entries.mapNotNull { (date, items) ->
                            val rFrom = if (from == "USD") 1.0 else items.find { it.quote.equals(from, ignoreCase = true) }?.rate
                            val rTo = if (to == "USD") 1.0 else items.find { it.quote.equals(to, ignoreCase = true) }?.rate
                            if (rFrom != null && rFrom > 0.0 && rTo != null && rTo > 0.0) {
                                HistoricalRatePoint(date, rTo / rFrom)
                            } else null
                        }.sortedBy { it.date }
                    }
                }
            }

            if (points.size >= 2 && points.first().rate > 0.0) {
                val first = points.first()
                val last = points.last()
                val changePct = ((last.rate - first.rate) / first.rate) * 100.0
                val result = HistoricalSeriesState.Available(
                    points = points,
                    changePercent = changePct,
                    startDate = first.date,
                    endDate = last.date
                )
                historicalCache[cacheKey] = CachedHistoricalEntry(result, now)
                result
            } else {
                HistoricalSeriesState.Unavailable("30-day historical trend is unavailable for $from to $to.")
            }
        } catch (e: Exception) {
            logWarning(TAG, "Historical rates fetch error for $from->$to: ${e.message}", e)
            HistoricalSeriesState.Unavailable("30-day historical trend is currently unavailable.")
        }
    }

    fun setCacheForTesting(data: CachedRatesData?) {
        stateEpoch++
        if (data != null && data.rates.isNotEmpty()) {
            activeRates = data.rates
            activeRateDate = data.rateDate
            activeFetchTimestamp = data.fetchTimestamp
            activeProvider = data.provider
            CurrencyCacheManager.setInMemoryCacheForTesting(data)
            val isFresh = (System.currentTimeMillis() - data.fetchTimestamp) < CACHE_TTL_MS
            _rateState.value = CurrencyRateState(
                status = if (isFresh) FreshnessStatus.FRESH else FreshnessStatus.STALE_CACHED,
                rateDate = data.rateDate,
                fetchTimestamp = data.fetchTimestamp,
                provider = data.provider
            )
        } else {
            activeRates = emptyMap()
            activeRateDate = ""
            activeFetchTimestamp = 0L
            CurrencyCacheManager.setInMemoryCacheForTesting(null)
            _rateState.value = CurrencyRateState(
                status = FreshnessStatus.UNAVAILABLE,
                rateDate = "",
                fetchTimestamp = 0L,
                provider = activeProvider
            )
        }
    }

    fun resetForTesting() {
        stateEpoch++
        initJob?.cancel()
        initJob = null
        testApiService = null
        testHistoricalApiService = null
        historicalCache.clear()
        defaultApiServiceDelegate = lazy {
            FrankfurterClient.apiService
        }
        defaultHistoricalApiServiceDelegate = lazy {
            FrankfurterClient.historicalApiService
        }
        setCacheForTesting(null)
        FrankfurterClient.resetForTesting()
    }

    /**
     * Comprehensive ISO 4217 Currency Catalog (~154 active global currencies)
     * Maintained with stable ISO 4217 code as the single source of truth identifier.
     */
    val ALL_CURRENCIES: List<CurrencyInfo> = listOf(
        // Primary / Top Currencies
        CurrencyInfo("USD", "United States Dollar", "$", "🇺🇸", 2, "Americas"),
        CurrencyInfo("EUR", "Euro", "€", "🇪🇺", 2, "Europe"),
        CurrencyInfo("GBP", "British Pound", "£", "🇬🇧", 2, "Europe"),
        CurrencyInfo("JPY", "Japanese Yen", "¥", "🇯🇵", 0, "Asia"),
        CurrencyInfo("CNY", "Chinese Yuan", "¥", "🇨🇳", 2, "Asia"),
        CurrencyInfo("NGN", "Nigerian Naira", "₦", "🇳🇬", 2, "Africa"),
        CurrencyInfo("CAD", "Canadian Dollar", "C$", "🇨🇦", 2, "Americas"),
        CurrencyInfo("AUD", "Australian Dollar", "A$", "🇦🇺", 2, "Oceania"),
        CurrencyInfo("INR", "Indian Rupee", "₹", "🇮🇳", 2, "Asia"),
        CurrencyInfo("ZAR", "South African Rand", "R", "🇿🇦", 2, "Africa"),
        CurrencyInfo("CHF", "Swiss Franc", "CHF", "🇨🇭", 2, "Europe"),
        CurrencyInfo("AED", "United Arab Emirates Dirham", "د.إ", "🇦🇪", 2, "Middle East"),
        CurrencyInfo("SAR", "Saudi Riyal", "﷼", "🇸🇦", 2, "Middle East"),
        CurrencyInfo("SGD", "Singapore Dollar", "S$", "🇸🇬", 2, "Asia"),
        CurrencyInfo("HKD", "Hong Kong Dollar", "HK$", "🇭🇰", 2, "Asia"),
        CurrencyInfo("KRW", "South Korean Won", "₩", "🇰🇷", 0, "Asia"),
        CurrencyInfo("BRL", "Brazilian Real", "R$", "🇧🇷", 2, "Americas"),
        CurrencyInfo("MXN", "Mexican Peso", "Mex$", "🇲🇽", 2, "Americas"),
        CurrencyInfo("NZD", "New Zealand Dollar", "NZ$", "🇳🇿", 2, "Oceania"),
        CurrencyInfo("SEK", "Swedish Krona", "kr", "🇸🇪", 2, "Europe"),
        CurrencyInfo("NOK", "Norwegian Krone", "kr", "🇳🇴", 2, "Europe"),
        CurrencyInfo("DKK", "Danish Krone", "kr", "🇩🇰", 2, "Europe"),
        CurrencyInfo("PLN", "Polish Zloty", "zł", "🇵🇱", 2, "Europe"),
        CurrencyInfo("TRY", "Turkish Lira", "₺", "🇹🇷", 2, "Middle East"),
        CurrencyInfo("IDR", "Indonesian Rupiah", "Rp", "🇮🇩", 2, "Asia"),
        CurrencyInfo("MYR", "Malaysian Ringgit", "RM", "🇲🇾", 2, "Asia"),
        CurrencyInfo("THB", "Thai Baht", "฿", "🇹🇭", 2, "Asia"),
        CurrencyInfo("PHP", "Philippine Peso", "₱", "🇵🇭", 2, "Asia"),
        CurrencyInfo("VND", "Vietnamese Dong", "₫", "🇻🇳", 0, "Asia"),
        CurrencyInfo("EGP", "Egyptian Pound", "E£", "🇪🇬", 2, "Africa"),
        CurrencyInfo("KES", "Kenyan Shilling", "KSh", "🇰🇪", 2, "Africa"),
        CurrencyInfo("GHS", "Ghanaian Cedi", "GH₵", "🇬🇭", 2, "Africa"),

        // Full Alphabetical ISO 4217 global catalog
        CurrencyInfo("AFN", "Afghan Afghani", "؋", "🇦🇫", 2, "Asia"),
        CurrencyInfo("ALL", "Albanian Lek", "L", "🇦🇱", 2, "Europe"),
        CurrencyInfo("AMD", "Armenian Dram", "֏", "🇦🇲", 2, "Asia"),
        CurrencyInfo("ANG", "Netherlands Antillean Guilder", "ƒ", "🇨🇼", 2, "Americas"),
        CurrencyInfo("AOA", "Angolan Kwanza", "Kz", "🇦🇴", 2, "Africa"),
        CurrencyInfo("ARS", "Argentine Peso", "$", "🇦🇷", 2, "Americas"),
        CurrencyInfo("AWG", "Aruban Florin", "ƒ", "🇦🇼", 2, "Americas"),
        CurrencyInfo("AZN", "Azerbaijani Manat", "₼", "🇦🇿", 2, "Asia"),
        CurrencyInfo("BAM", "Bosnia and Herzegovina Convertible Mark", "KM", "🇧🇦", 2, "Europe"),
        CurrencyInfo("BBD", "Barbadian Dollar", "Bds$", "🇧🇧", 2, "Americas"),
        CurrencyInfo("BDT", "Bangladeshi Taka", "৳", "🇧🇩", 2, "Asia"),
        CurrencyInfo("BGN", "Bulgarian Lev", "лв", "🇧🇬", 2, "Europe"),
        CurrencyInfo("BHD", "Bahraini Dinar", ".د.ب", "🇧🇭", 3, "Middle East"),
        CurrencyInfo("BIF", "Burundian Franc", "FBu", "🇧🇮", 0, "Africa"),
        CurrencyInfo("BMD", "Bermudian Dollar", "$", "🇧🇲", 2, "Americas"),
        CurrencyInfo("BND", "Brunei Dollar", "B$", "🇧🇳", 2, "Asia"),
        CurrencyInfo("BOB", "Bolivian Boliviano", "Bs.", "🇧🇴", 2, "Americas"),
        CurrencyInfo("BSD", "Bahamian Dollar", "B$", "🇧🇸", 2, "Americas"),
        CurrencyInfo("BTN", "Bhutanese Ngultrum", "Nu.", "🇧🇹", 2, "Asia"),
        CurrencyInfo("BWP", "Botswana Pula", "P", "🇧🇼", 2, "Africa"),
        CurrencyInfo("BYN", "Belarusian Ruble", "Br", "🇧🇾", 2, "Europe"),
        CurrencyInfo("BZD", "Belize Dollar", "BZ$", "🇧🇿", 2, "Americas"),
        CurrencyInfo("CDF", "Congolese Franc", "FC", "🇨🇩", 2, "Africa"),
        CurrencyInfo("CLP", "Chilean Peso", "$", "🇨🇱", 0, "Americas"),
        CurrencyInfo("COP", "Colombian Peso", "$", "🇨🇴", 2, "Americas"),
        CurrencyInfo("CRC", "Costa Rican Colon", "₡", "🇨🇷", 2, "Americas"),
        CurrencyInfo("CUP", "Cuban Peso", "$", "🇨🇺", 2, "Americas"),
        CurrencyInfo("CVE", "Cape Verdean Escudo", "Esc", "🇨🇻", 2, "Africa"),
        CurrencyInfo("CZK", "Czech Koruna", "Kč", "🇨🇿", 2, "Europe"),
        CurrencyInfo("DJF", "Djiboutian Franc", "Fdj", "🇩🇯", 0, "Africa"),
        CurrencyInfo("DOP", "Dominican Peso", "RD$", "🇩🇴", 2, "Americas"),
        CurrencyInfo("DZD", "Algerian Dinar", "د.ج", "🇩🇿", 2, "Africa"),
        CurrencyInfo("ERN", "Eritrean Nakfa", "Nfk", "🇪🇷", 2, "Africa"),
        CurrencyInfo("ETB", "Ethiopian Birr", "Br", "🇪🇹", 2, "Africa"),
        CurrencyInfo("FJD", "Fijian Dollar", "FJ$", "🇫🇯", 2, "Oceania"),
        CurrencyInfo("FKP", "Falkland Islands Pound", "£", "🇫🇰", 2, "Americas"),
        CurrencyInfo("GEL", "Georgian Lari", "₾", "🇬🇪", 2, "Asia"),
        CurrencyInfo("GIP", "Gibraltar Pound", "£", "🇬🇮", 2, "Europe"),
        CurrencyInfo("GMD", "Gambian Dalasi", "D", "🇬🇲", 2, "Africa"),
        CurrencyInfo("GNF", "Guinean Franc", "FG", "🇬🇳", 0, "Africa"),
        CurrencyInfo("GTQ", "Guatemalan Quetzal", "Q", "🇬🇹", 2, "Americas"),
        CurrencyInfo("GYD", "Guyanaese Dollar", "GY$", "🇬🇾", 2, "Americas"),
        CurrencyInfo("HNL", "Honduran Lempira", "L", "🇭🇳", 2, "Americas"),
        CurrencyInfo("HTG", "Haitian Gourde", "G", "🇭🇹", 2, "Americas"),
        CurrencyInfo("HUF", "Hungarian Forint", "Ft", "🇭🇺", 2, "Europe"),
        CurrencyInfo("ILS", "Israeli New Shekel", "₪", "🇮🇱", 2, "Middle East"),
        CurrencyInfo("IQD", "Iraqi Dinar", "ع.د", "🇮🇶", 3, "Middle East"),
        CurrencyInfo("IRR", "Iranian Rial", "﷼", "🇮🇷", 2, "Middle East"),
        CurrencyInfo("ISK", "Icelandic Krona", "kr", "🇮🇸", 0, "Europe"),
        CurrencyInfo("JMD", "Jamaican Dollar", "J$", "🇯🇲", 2, "Americas"),
        CurrencyInfo("JOD", "Jordanian Dinar", "د.ا", "🇯🇴", 3, "Middle East"),
        CurrencyInfo("KGS", "Kyrgyzstani Som", "с", "🇰🇬", 2, "Asia"),
        CurrencyInfo("KHR", "Cambodian Riel", "៛", "🇰🇭", 2, "Asia"),
        CurrencyInfo("KMF", "Comorian Franc", "CF", "🇰🇲", 0, "Africa"),
        CurrencyInfo("KWD", "Kuwaiti Dinar", "د.ك", "🇰🇼", 3, "Middle East"),
        CurrencyInfo("KYD", "Cayman Islands Dollar", "$", "🇰🇾", 2, "Americas"),
        CurrencyInfo("KZT", "Kazakhstani Tenge", "₸", "🇰🇿", 2, "Asia"),
        CurrencyInfo("LAK", "Lao Kip", "₭", "🇱🇦", 2, "Asia"),
        CurrencyInfo("LBP", "Lebanese Pound", "ل.ل", "🇱🇧", 2, "Middle East"),
        CurrencyInfo("LKR", "Sri Lankan Rupee", "Rs", "🇱🇰", 2, "Asia"),
        CurrencyInfo("LRD", "Liberian Dollar", "L$", "🇱🇷", 2, "Africa"),
        CurrencyInfo("LSL", "Lesotho Loti", "M", "🇱🇸", 2, "Africa"),
        CurrencyInfo("LYD", "Libyan Dinar", "ل.د", "🇱🇾", 3, "Africa"),
        CurrencyInfo("MAD", "Moroccan Dirham", "د.م.", "🇲🇦", 2, "Africa"),
        CurrencyInfo("MDL", "Moldovan Leu", "L", "🇲🇩", 2, "Europe"),
        CurrencyInfo("MGA", "Malagasy Ariary", "Ar", "🇲🇬", 2, "Africa"),
        CurrencyInfo("MKD", "Macedonian Denar", "ден", "🇲🇰", 2, "Europe"),
        CurrencyInfo("MMK", "Myanmar Kyat", "K", "🇲🇲", 2, "Asia"),
        CurrencyInfo("MNT", "Mongolian Tugrik", "₮", "🇲🇳", 2, "Asia"),
        CurrencyInfo("MOP", "Macanese Pataca", "MOP$", "🇲🇴", 2, "Asia"),
        CurrencyInfo("MRU", "Mauritanian Ouguiya", "UM", "🇲🇷", 2, "Africa"),
        CurrencyInfo("MUR", "Mauritian Rupee", "₨", "🇲🇺", 2, "Africa"),
        CurrencyInfo("MVR", "Maldivian Rufiyaa", "Rf", "🇲🇻", 2, "Asia"),
        CurrencyInfo("MWK", "Malawian Kwacha", "MK", "🇲🇼", 2, "Africa"),
        CurrencyInfo("MZN", "Mozambican Metical", "MT", "🇲🇿", 2, "Africa"),
        CurrencyInfo("NAD", "Namibian Dollar", "N$", "🇳🇦", 2, "Africa"),
        CurrencyInfo("NIO", "Nicaraguan Cordoba", "C$", "🇳🇮", 2, "Americas"),
        CurrencyInfo("NPR", "Nepalese Rupee", "रु", "🇳🇵", 2, "Asia"),
        CurrencyInfo("OMR", "Omani Rial", "ر.ع.", "🇴🇲", 3, "Middle East"),
        CurrencyInfo("PAB", "Panamanian Balboa", "B/.", "🇵🇦", 2, "Americas"),
        CurrencyInfo("PEN", "Peruvian Sol", "S/.", "🇵🇪", 2, "Americas"),
        CurrencyInfo("PGK", "Papua New Guinean Kina", "K", "🇵🇬", 2, "Oceania"),
        CurrencyInfo("PKR", "Pakistani Rupee", "₨", "🇵🇰", 2, "Asia"),
        CurrencyInfo("PYG", "Paraguayan Guarani", "₲", "🇵🇾", 0, "Americas"),
        CurrencyInfo("QAR", "Qatari Riyal", "ر.ق", "🇶🇦", 2, "Middle East"),
        CurrencyInfo("RON", "Romanian Leu", "lei", "🇷🇴", 2, "Europe"),
        CurrencyInfo("RSD", "Serbian Dinar", "дин.", "🇷🇸", 2, "Europe"),
        CurrencyInfo("RUB", "Russian Ruble", "₽", "🇷🇺", 2, "Europe"),
        CurrencyInfo("RWF", "Rwandan Franc", "FRw", "🇷🇼", 0, "Africa"),
        CurrencyInfo("SBD", "Solomon Islands Dollar", "SI$", "🇸🇧", 2, "Oceania"),
        CurrencyInfo("SCR", "Seychellois Rupee", "SR", "🇸🇨", 2, "Africa"),
        CurrencyInfo("SDG", "Sudanese Pound", "SDG", "🇸🇩", 2, "Africa"),
        CurrencyInfo("SHP", "Saint Helena Pound", "£", "🇸🇭", 2, "Africa"),
        CurrencyInfo("SLL", "Sierra Leonean Leone", "Le", "🇸🇱", 2, "Africa"),
        CurrencyInfo("SOS", "Somali Shilling", "Sh", "🇸🇴", 2, "Africa"),
        CurrencyInfo("SRD", "Surinamese Dollar", "Sr$", "🇸🇷", 2, "Americas"),
        CurrencyInfo("SSP", "South Sudanese Pound", "SS£", "🇸🇸", 2, "Africa"),
        CurrencyInfo("STN", "Sao Tome and Principe Dobra", "Db", "🇸🇹", 2, "Africa"),
        CurrencyInfo("SVC", "Salvadoran Colon", "₡", "🇸🇻", 2, "Americas"),
        CurrencyInfo("SYP", "Syrian Pound", "£S", "🇸🇾", 2, "Middle East"),
        CurrencyInfo("SZL", "Swazi Lilangeni", "L", "🇸🇿", 2, "Africa"),
        CurrencyInfo("TJS", "Tajikistani Somoni", "SM", "🇹🇯", 2, "Asia"),
        CurrencyInfo("TMT", "Turkmenistani Manat", "T", "🇹🇲", 2, "Asia"),
        CurrencyInfo("TND", "Tunisian Dinar", "د.ت", "🇹🇳", 3, "Africa"),
        CurrencyInfo("TOP", "Tongan Paʻanga", "T$", "🇹🇴", 2, "Oceania"),
        CurrencyInfo("TTD", "Trinidad and Tobago Dollar", "TT$", "🇹🇹", 2, "Americas"),
        CurrencyInfo("TWD", "New Taiwan Dollar", "NT$", "🇹🇼", 2, "Asia"),
        CurrencyInfo("TZS", "Tanzanian Shilling", "TSh", "🇹🇿", 2, "Africa"),
        CurrencyInfo("UAH", "Ukrainian Hryvnia", "₴", "🇺🇦", 2, "Europe"),
        CurrencyInfo("UGX", "Ugandan Shilling", "USh", "🇺🇬", 0, "Africa"),
        CurrencyInfo("UYU", "Uruguayan Peso", "\$U", "🇺🇾", 2, "Americas"),
        CurrencyInfo("UZS", "Uzbekistani Som", "so'm", "🇺🇿", 2, "Asia"),
        CurrencyInfo("VES", "Venezuelan Bolivar", "Bs.", "🇻🇪", 2, "Americas"),
        CurrencyInfo("VUV", "Vanuatu Vatu", "VT", "🇻🇺", 0, "Oceania"),
        CurrencyInfo("WST", "Samoan Tala", "WS$", "🇼🇸", 2, "Oceania"),
        CurrencyInfo("XAF", "Central African CFA Franc", "FCFA", "🇨🇲", 0, "Africa"),
        CurrencyInfo("XCD", "East Caribbean Dollar", "EC$", "🇦🇬", 2, "Americas"),
        CurrencyInfo("XOF", "West African CFA Franc", "CFA", "🇸🇳", 0, "Africa"),
        CurrencyInfo("XPF", "CFP Franc", "₣", "🇵🇫", 0, "Oceania"),
        CurrencyInfo("YER", "Yemeni Rial", "﷼", "🇾🇪", 2, "Middle East"),
        CurrencyInfo("ZMW", "Zambian Kwacha", "ZK", "🇿🇲", 2, "Africa"),
        CurrencyInfo("ZWL", "Zimbabwean Dollar", "Z$", "🇿🇼", 2, "Africa")
    )

    // Backward-compatible alias referencing the full catalog
    val SUPPORTED_CURRENCIES: List<CurrencyInfo> = ALL_CURRENCIES

    // Map for O(1) code lookups
    private val currencyMap: Map<String, CurrencyInfo> = ALL_CURRENCIES.associateBy { it.code }

    fun getCurrencyByCode(code: String): CurrencyInfo {
        return currencyMap[code] ?: ALL_CURRENCIES.first()
    }

    fun getSymbol(currencyCode: String): String {
        return currencyMap[currencyCode]?.symbol ?: "$"
    }

    fun getLastUpdatedTimeFormatted(): String {
        if (activeFetchTimestamp <= 0L) return "Unavailable"
        val sdf = SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
        return sdf.format(Date(activeFetchTimestamp))
    }

    fun convertCurrency(
        amount: Double,
        fromCurrencyCode: String,
        toCurrencyCode: String
    ): SmartResult {
        val fromInfo = getCurrencyByCode(fromCurrencyCode)
        val toInfo = getCurrencyByCode(toCurrencyCode)

        // Handle identical currencies
        if (fromCurrencyCode.equals(toCurrencyCode, ignoreCase = true)) {
            val formattedAmount = formatNum(amount, fromInfo.decimalDigits)
            return SmartResult(
                calculatorType = "CURRENCY",
                title = "Currency Converter (${fromInfo.code} → ${toInfo.code})",
                primaryResult = "${toInfo.symbol}$formattedAmount ${toInfo.code}",
                primaryLabel = "Converted Value",
                supportingMetrics = listOf(
                    SupportingMetric("Source Amount", "${fromInfo.symbol}$formattedAmount ${fromInfo.code}"),
                    SupportingMetric("Exchange Rate", "1 ${fromInfo.code} = 1.0000 ${toInfo.code}"),
                    SupportingMetric("Inverse Rate", "1 ${toInfo.code} = 1.0000 ${fromInfo.code}"),
                    SupportingMetric("Rate Date", activeRateDate.ifEmpty { "Same Currency" }),
                    SupportingMetric("Provider", activeProvider)
                ),
                interpretation = "${fromInfo.flagEmoji} ${fromInfo.symbol}$formattedAmount ${fromInfo.code} is identical to ${toInfo.flagEmoji} ${toInfo.symbol}$formattedAmount ${toInfo.code}.",
                recommendation = "Identical currency conversion has a 1:1 fixed ratio with zero conversion spread.",
                formula = "Target Amount = Source Amount × 1.0",
                workedExample = "1. Conversion: $formattedAmount ${fromInfo.code} × 1.0 = $formattedAmount ${toInfo.code}"
            )
        }

        // Check rate availability (NO hardcoded fallback table allowed)
        val rateFromUSD = activeRates[fromCurrencyCode]
        val rateToUSD = activeRates[toCurrencyCode]

        if (activeRates.isEmpty() || rateFromUSD == null || rateToUSD == null) {
            val missingCode = when {
                rateFromUSD == null && activeRates.isNotEmpty() -> fromCurrencyCode
                rateToUSD == null && activeRates.isNotEmpty() -> toCurrencyCode
                else -> null
            }
            val isUnsupported = missingCode != null

            val primaryMsg = if (isUnsupported) "Rate Unavailable ($missingCode)" else "Rates Unavailable"
            val detailMsg = if (isUnsupported) {
                "Exchange rate for $missingCode is not directly returned by Frankfurter reference rates. Please choose another currency."
            } else {
                "Exchange rates are currently unavailable. Connect to the internet to fetch latest rates from Frankfurter."
            }

            val formattedAmount = formatNum(amount, fromInfo.decimalDigits)
            return SmartResult(
                calculatorType = "CURRENCY",
                title = "Currency Converter (${fromInfo.code} → ${toInfo.code})",
                primaryResult = primaryMsg,
                primaryLabel = "Exchange Rate",
                supportingMetrics = listOf(
                    SupportingMetric("Source Amount", "${fromInfo.symbol}$formattedAmount ${fromInfo.code}"),
                    SupportingMetric("Status", if (isUnsupported) "Unsupported Currency: $missingCode" else "Offline • No Cache"),
                    SupportingMetric("Provider", "Frankfurter v2 API")
                ),
                interpretation = detailMsg,
                recommendation = if (isUnsupported) {
                    "Select a supported currency pair or verify official central bank rates manually."
                } else {
                    "An internet connection is required to fetch official reference exchange rates for the first time."
                },
                formula = "Target Amount = Source Amount × (Target USD Rate / Source USD Rate)",
                workedExample = "Exchange rate data is currently unavailable. No calculations performed."
            )
        }

        // Precise monetary arithmetic with BigDecimal to avoid floating-point drift
        val mc = MathContext(12, RoundingMode.HALF_UP)
        val bdFrom = BigDecimal(rateFromUSD.toString())
        val bdTo = BigDecimal(rateToUSD.toString())
        val bdAmount = BigDecimal(amount.toString())

        val rateMultiplierBd = bdTo.divide(bdFrom, mc)
        val inverseRateBd = bdFrom.divide(bdTo, mc)
        val convertedAmountBd = bdAmount.multiply(rateMultiplierBd).setScale(toInfo.decimalDigits, RoundingMode.HALF_UP)

        val rateMultiplier = rateMultiplierBd.toDouble()
        val inverseRate = inverseRateBd.toDouble()
        val convertedAmount = convertedAmountBd.toDouble()

        val formattedAmount = formatNum(amount, fromInfo.decimalDigits)
        val formattedConverted = formatNum(convertedAmount, toInfo.decimalDigits)
        val formattedRate = formatNum(rateMultiplier, 4)
        val formattedInverse = formatNum(inverseRate, 4)

        val isFresh = isCacheFresh()
        val freshnessLabel = if (isFresh) "Frankfurter Reference Rates (Live)" else "Cached Offline Rate"
        val rateDateDisplay = activeRateDate.ifEmpty { "Latest" }

        return SmartResult(
            calculatorType = "CURRENCY",
            title = "Currency Converter (${fromInfo.code} → ${toInfo.code})",
            primaryResult = "${toInfo.symbol}$formattedConverted ${toInfo.code}",
            primaryLabel = "Converted Value",
            supportingMetrics = listOf(
                SupportingMetric("Source Amount", "${fromInfo.symbol}$formattedAmount ${fromInfo.code}"),
                SupportingMetric("Exchange Rate", "1 ${fromInfo.code} = $formattedRate ${toInfo.code}"),
                SupportingMetric("Inverse Rate", "1 ${toInfo.code} = $formattedInverse ${fromInfo.code}"),
                SupportingMetric("Rate Date", rateDateDisplay),
                SupportingMetric("Data Source", freshnessLabel)
            ),
            interpretation = "${fromInfo.flagEmoji} ${fromInfo.symbol}$formattedAmount ${fromInfo.code} converts to ${toInfo.flagEmoji} ${toInfo.symbol}$formattedConverted ${toInfo.code} at an exchange rate of 1 ${fromInfo.code} = $formattedRate ${toInfo.code}.",
            recommendation = if (isFresh) {
                "Frankfurter reference rate (Rate date: $rateDateDisplay). Always confirm real-time settlement rates with your financial institution before executing large foreign transactions."
            } else {
                "Using cached rate (Rate date: $rateDateDisplay • Fetched: ${getLastUpdatedTimeFormatted()}). Always confirm real-time settlement rates with your financial institution before executing large foreign transactions."
            },
            formula = "Target Amount = Source Amount × (Target USD Rate / Source USD Rate)",
            workedExample = """
                1. Source Amount: ${fromInfo.symbol}$formattedAmount ${fromInfo.code}
                2. Base USD Rate (${fromInfo.code}): $rateFromUSD
                3. Base USD Rate (${toInfo.code}): $rateToUSD
                4. Exchange Multiplier: $rateToUSD / $rateFromUSD = $formattedRate
                5. Result: $formattedAmount × $formattedRate = $formattedConverted ${toInfo.code}
            """.trimIndent()
        )
    }

    fun computeConversion(
        amount: Double,
        fromCurrencyCode: String,
        toCurrencyCode: String
    ): CurrencyConversionComputation {
        val fromInfo = getCurrencyByCode(fromCurrencyCode)
        val toInfo = getCurrencyByCode(toCurrencyCode)
        val smart = convertCurrency(amount, fromCurrencyCode, toCurrencyCode)

        if (fromCurrencyCode.equals(toCurrencyCode, ignoreCase = true)) {
            return CurrencyConversionComputation(
                isAvailable = true,
                isSameCurrency = true,
                missingCurrencyCode = null,
                amount = amount,
                convertedAmount = amount,
                rateMultiplier = 1.0,
                inverseRate = 1.0,
                fromInfo = fromInfo,
                toInfo = toInfo,
                rateDate = activeRateDate,
                provider = activeProvider,
                isFresh = isCacheFresh(),
                rateFromUsd = activeRates[fromCurrencyCode],
                rateToUsd = activeRates[toCurrencyCode],
                smartResult = smart
            )
        }

        val rateFromUSD = activeRates[fromCurrencyCode]
        val rateToUSD = activeRates[toCurrencyCode]

        if (activeRates.isEmpty() || rateFromUSD == null || rateToUSD == null) {
            val missingCode = when {
                rateFromUSD == null && activeRates.isNotEmpty() -> fromCurrencyCode
                rateToUSD == null && activeRates.isNotEmpty() -> toCurrencyCode
                else -> null
            }
            return CurrencyConversionComputation(
                isAvailable = false,
                isSameCurrency = false,
                missingCurrencyCode = missingCode,
                amount = amount,
                convertedAmount = null,
                rateMultiplier = null,
                inverseRate = null,
                fromInfo = fromInfo,
                toInfo = toInfo,
                rateDate = activeRateDate,
                provider = activeProvider,
                isFresh = isCacheFresh(),
                rateFromUsd = rateFromUSD,
                rateToUsd = rateToUSD,
                smartResult = smart
            )
        }

        val mc = MathContext(12, RoundingMode.HALF_UP)
        val bdFrom = BigDecimal(rateFromUSD.toString())
        val bdTo = BigDecimal(rateToUSD.toString())
        val bdAmount = BigDecimal(amount.toString())

        val rateMultiplierBd = bdTo.divide(bdFrom, mc)
        val inverseRateBd = bdFrom.divide(bdTo, mc)
        val convertedAmountBd = bdAmount.multiply(rateMultiplierBd)
            .setScale(toInfo.decimalDigits, RoundingMode.HALF_UP)

        return CurrencyConversionComputation(
            isAvailable = true,
            isSameCurrency = false,
            missingCurrencyCode = null,
            amount = amount,
            convertedAmount = convertedAmountBd.toDouble(),
            rateMultiplier = rateMultiplierBd.toDouble(),
            inverseRate = inverseRateBd.toDouble(),
            fromInfo = fromInfo,
            toInfo = toInfo,
            rateDate = activeRateDate,
            provider = activeProvider,
            isFresh = isCacheFresh(),
            rateFromUsd = rateFromUSD,
            rateToUsd = rateToUSD,
            smartResult = smart
        )
    }

    private fun formatNum(valNum: Double, decimals: Int = 2): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US)
        formatter.minimumFractionDigits = decimals
        formatter.maximumFractionDigits = decimals
        return formatter.format(valNum)
    }
}
