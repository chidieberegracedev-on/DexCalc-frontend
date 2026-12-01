package com.example.data.currency.api

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class FrankfurterRateItem(
    @Json(name = "date") val date: String? = null,
    @Json(name = "base") val base: String? = null,
    @Json(name = "quote") val quote: String? = null,
    @Json(name = "rate") val rate: Double? = null
)

data class FrankfurterPairResponse(
    @Json(name = "date") val date: String? = null,
    @Json(name = "base") val base: String? = null,
    @Json(name = "quote") val quote: String? = null,
    @Json(name = "rate") val rate: Double? = null,
    @Json(name = "status") val status: Int? = null,
    @Json(name = "message") val message: String? = null
)

interface FrankfurterApiService {

    @GET("v2/rates")
    suspend fun getLatestRates(
        @Query("base") base: String = "USD",
        @Query("quotes") quotes: String? = null
    ): Response<List<FrankfurterRateItem>>

    @GET("v2/rate/{base}/{quote}")
    suspend fun getPairRate(
        @Path("base") base: String,
        @Path("quote") quote: String
    ): Response<FrankfurterPairResponse>

    @GET("v2/providers/{provider}/rate/{base}/{quote}")
    suspend fun getProviderPairRate(
        @Path("provider") provider: String,
        @Path("base") base: String,
        @Path("quote") quote: String
    ): Response<FrankfurterPairResponse>
}

interface FrankfurterHistoricalApiService {

    @GET("v2/rates")
    suspend fun getHistoricalRates(
        @Query("from") startDate: String,
        @Query("to") endDate: String,
        @Query("base") base: String,
        @Query("quotes") quotes: String
    ): Response<List<FrankfurterRateItem>>
}

object FrankfurterClient {
    private const val BASE_URL = "https://api.frankfurter.dev/"

    private var moshiDelegate = lazy {
        Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
    }
    val moshi: Moshi
        get() = moshiDelegate.value
    fun isMoshiInitialized(): Boolean = moshiDelegate.isInitialized()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private var apiServiceDelegate = lazy {
        createService(BASE_URL, okHttpClient)
    }
    val apiService: FrankfurterApiService
        get() = apiServiceDelegate.value
    fun isApiServiceInitialized(): Boolean = apiServiceDelegate.isInitialized()

    private var historicalApiServiceDelegate = lazy {
        createHistoricalService(BASE_URL, okHttpClient)
    }
    val historicalApiService: FrankfurterHistoricalApiService
        get() = historicalApiServiceDelegate.value

    fun resetForTesting() {
        moshiDelegate = lazy {
            Moshi.Builder()
                .add(KotlinJsonAdapterFactory())
                .build()
        }
        apiServiceDelegate = lazy {
            createService(BASE_URL, okHttpClient)
        }
        historicalApiServiceDelegate = lazy {
            createHistoricalService(BASE_URL, okHttpClient)
        }
    }

    fun createService(baseUrl: String, client: OkHttpClient = okHttpClient): FrankfurterApiService {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(FrankfurterApiService::class.java)
    }

    fun createHistoricalService(
        baseUrl: String,
        client: OkHttpClient = okHttpClient
    ): FrankfurterHistoricalApiService {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(FrankfurterHistoricalApiService::class.java)
    }
}
