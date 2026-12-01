package com.example.data.currency

import android.content.Context
import android.util.Log
import com.example.data.currency.api.FrankfurterClient
import java.io.File

data class CachedRatesData(
    val baseCurrency: String = "USD",
    val rateDate: String = "",
    val fetchTimestamp: Long = 0L,
    val provider: String = "Frankfurter (Blended Reference Rates)",
    val rates: Map<String, Double> = emptyMap()
)

object CurrencyCacheManager {
    private const val TAG = "CurrencyCacheManager"
    private const val CACHE_FILE_NAME = "frankfurter_rates_cache_v2.json"
    private val adapterDelegate = lazy { FrankfurterClient.moshi.adapter(CachedRatesData::class.java) }
    private val adapter by adapterDelegate
    fun isAdapterInitialized(): Boolean = adapterDelegate.isInitialized()

    @Volatile
    private var inMemoryCache: CachedRatesData? = null

    private fun logWarning(msg: String) {
        try {
            Log.w(TAG, msg)
        } catch (_: Throwable) {
            // JVM test fallback
        }
    }

    fun loadCache(context: Context?): CachedRatesData? {
        val memory = inMemoryCache
        if (memory != null && memory.rates.isNotEmpty()) {
            return memory
        }
        if (context == null) return inMemoryCache

        return try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (file.exists()) {
                val json = file.readText()
                val data = adapter.fromJson(json)
                if (data != null && data.rates.isNotEmpty()) {
                    inMemoryCache = data
                    data
                } else null
            } else null
        } catch (e: Exception) {
            logWarning("Failed to load currency cache: ${e.message}")
            null
        }
    }

    fun saveCache(context: Context?, data: CachedRatesData) {
        inMemoryCache = data
        if (context == null) return

        try {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            val json = adapter.toJson(data)
            file.writeText(json)
        } catch (e: Exception) {
            logWarning("Failed to persist currency cache: ${e.message}")
        }
    }

    fun clearCache(context: Context?) {
        inMemoryCache = null
        if (context != null) {
            try {
                val file = File(context.filesDir, CACHE_FILE_NAME)
                if (file.exists()) {
                    file.delete()
                }
            } catch (e: Exception) {
                logWarning("Failed to delete cache file: ${e.message}")
            }
        }
    }

    fun setInMemoryCacheForTesting(data: CachedRatesData?) {
        inMemoryCache = data
    }
}
