package com.example.data.feedback

import android.os.Build
import com.example.BuildConfig
import com.example.util.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class FeedbackSubmission(
    val feedbackType: String,
    val message: String,
    val email: String? = null,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val device: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val language: String = LocaleHelper.getCurrentLanguageTag()
)

data class CalculatorRequestSubmission(
    val calculatorName: String,
    val description: String,
    val email: String? = null,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val device: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val language: String = LocaleHelper.getCurrentLanguageTag()
)

object FeedbackRepository {

    const val FEEDBACK_ENDPOINT =
        "https://script.google.com/macros/s/AKfycbz6jucxfpujJvZmYWHcYHr0gzpO7oPLbtqFFWaUi5eSbW1Y3RKJ0X5EuWINdzRHUAGKrg/exec"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Submits user feedback to Google Apps Script backend.
     * Only returns Result.success if response code is 200 and json contains "success": true.
     */
    suspend fun submitFeedback(submission: FeedbackSubmission): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                if (submission.message.trim().isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Message cannot be empty"))
                }

                val jsonPayload = JSONObject().apply {
                    put("type", "feedback")
                    put("feedbackType", submission.feedbackType)
                    put("message", submission.message.trim())
                    put("email", submission.email?.trim() ?: "")
                    put("appVersion", submission.appVersion)
                    put("androidVersion", submission.androidVersion)
                    put("device", submission.device)
                    put("language", submission.language)
                }

                executeSubmission(jsonPayload.toString())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Submits a calculator request to Google Apps Script backend.
     * Only returns Result.success if response code is 200 and json contains "success": true.
     */
    suspend fun submitCalculatorRequest(submission: CalculatorRequestSubmission): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                if (submission.calculatorName.trim().isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Calculator name cannot be empty"))
                }
                if (submission.description.trim().isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Description cannot be empty"))
                }

                val jsonPayload = JSONObject().apply {
                    put("type", "calculator_request")
                    put("calculatorName", submission.calculatorName.trim())
                    put("description", submission.description.trim())
                    put("email", submission.email?.trim() ?: "")
                    put("appVersion", submission.appVersion)
                    put("androidVersion", submission.androidVersion)
                    put("device", submission.device)
                    put("language", submission.language)
                }

                executeSubmission(jsonPayload.toString())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun executeSubmission(jsonString: String): Result<Boolean> {
        val requestBody = jsonString.toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(FEEDBACK_ENDPOINT)
            .post(requestBody)
            .build()

        return try {
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return Result.failure(IOException("Server error HTTP ${response.code}"))
            }

            val bodyString = response.body?.string() ?: ""
            val jsonResponse = JSONObject(bodyString)
            val success = jsonResponse.optBoolean("success", false)

            if (success) {
                Result.success(true)
            } else {
                val errorMsg = jsonResponse.optString("error", "Unknown server error")
                Result.failure(IOException("Submission rejected: $errorMsg"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
