package com.example

import com.example.data.help.HelpCenterRepository
import com.example.telemetry.DexAnalytics
import com.example.ui.navigation.NavRoutes
import com.example.util.LocaleHelper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class SupportUnitTest {

    @Test
    fun testHelpCenterCategoriesAndArticles() {
        val categories = HelpCenterRepository.categories
        assertEquals(5, categories.size)

        val allArticles = HelpCenterRepository.getAllArticles()
        assertTrue(allArticles.size >= 15)

        val taxArticle = HelpCenterRepository.findArticleById("tax_calculator")
        assertNotNull(taxArticle)
        assertEquals(NavRoutes.CALC_TAX, taxArticle?.relatedCalculatorRoute)

        val loanArticle = HelpCenterRepository.findArticleById("loan_calculator")
        assertNotNull(loanArticle)
        assertEquals(NavRoutes.CALC_LOAN, loanArticle?.relatedCalculatorRoute)

        val feedbackArticle = HelpCenterRepository.findArticleById("support_send_feedback")
        assertNotNull(feedbackArticle)
        assertEquals(NavRoutes.FEEDBACK, feedbackArticle?.directActionRoute)

        val requestArticle = HelpCenterRepository.findArticleById("support_request_calculator")
        assertNotNull(requestArticle)
        assertEquals(NavRoutes.CALCULATOR_REQUEST, requestArticle?.directActionRoute)
    }

    @Test
    fun testSupportAnalyticsEventsSafeExecution() {
        DexAnalytics.setAnalyticsCollectionEnabled(true)
        DexAnalytics.logFeedbackPageOpen()
        DexAnalytics.logFeedbackSubmitted("Bug", "1.0.0", "en-US")
        DexAnalytics.logFeedbackSubmissionFailed("Bug", "timeout")
        DexAnalytics.logCalculatorRequestPageOpen()
        DexAnalytics.logCalculatorRequestSubmitted("1.0.0", "en-US")
        DexAnalytics.logCalculatorRequestFailed("timeout")
        DexAnalytics.logHelpCenterOpen()
        DexAnalytics.logHelpArticleOpen("art_getting_started", "getting_started")

        // Disable and ensure no-ops without exception
        DexAnalytics.setAnalyticsCollectionEnabled(false)
        DexAnalytics.logFeedbackPageOpen()
        DexAnalytics.logFeedbackSubmitted("Suggestion", "1.0.0", "en-US")
        DexAnalytics.setAnalyticsCollectionEnabled(true)
    }

    @Test
    fun testLocaleHelperLanguageTag() {
        val tag = LocaleHelper.getCurrentLanguageTag()
        assertNotNull(tag)
        assertTrue(tag.isNotEmpty())
    }
}
