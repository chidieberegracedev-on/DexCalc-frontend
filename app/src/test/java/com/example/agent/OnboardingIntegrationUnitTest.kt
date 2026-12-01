package com.example.agent

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.auth.SupabaseProfileRepository
import com.example.agent.auth.SupabaseSignUpResult
import com.example.agent.config.AgentConfig
import com.example.ui.onboarding.OnboardingController
import com.example.ui.onboarding.OnboardingScreenStep
import com.example.ui.onboarding.OtpVerificationMode
import com.example.ui.onboarding.PasswordRuleEvaluation
import com.example.ui.onboarding.StartupAuthRouteDecision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingIntegrationUnitTest {

    private lateinit var context: Context
    private val testConfig = AgentConfig()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ConfigurableAgentSessionTokenProvider.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(SupabaseProfileRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun testA_PasswordRulesAndStrengthScoreMatchHtmlReference() {
        val emptyEval = PasswordRuleEvaluation.evaluate("")
        assertEquals(0, emptyEval.score)
        assertFalse(emptyEval.allPassed)

        val shortLower = PasswordRuleEvaluation.evaluate("abcdefg")
        assertEquals(0, shortLower.score)

        val eightLower = PasswordRuleEvaluation.evaluate("abcdefgh")
        assertTrue(eightLower.hasMinLength)
        assertFalse(eightLower.hasDigit)
        assertFalse(eightLower.hasUppercase)
        assertEquals(1, eightLower.score)

        val eightWithDigit = PasswordRuleEvaluation.evaluate("abcdefg1")
        assertTrue(eightWithDigit.hasMinLength)
        assertTrue(eightWithDigit.hasDigit)
        assertFalse(eightWithDigit.hasUppercase)
        assertEquals(2, eightWithDigit.score)

        val fullValid = PasswordRuleEvaluation.evaluate("Abcdefg1")
        assertTrue(fullValid.hasMinLength)
        assertTrue(fullValid.hasDigit)
        assertTrue(fullValid.hasUppercase)
        assertEquals(3, fullValid.score)
        assertTrue(fullValid.allPassed)
    }

    @Test
    fun testB_OtpTypeConstantsAndEmailMaskingMatchSpec() {
        assertEquals("signup", ConfigurableAgentSessionTokenProvider.OTP_TYPE_SIGNUP)
        assertEquals("recovery", ConfigurableAgentSessionTokenProvider.OTP_TYPE_RECOVERY)
        assertEquals("dexcalc://auth/callback", ConfigurableAgentSessionTokenProvider.OAUTH_CALLBACK_URI)

        assertEquals("j••••••@domain.com", OnboardingController.maskEmail("jane.doe@domain.com"))
        assertEquals("a•••@test.io", OnboardingController.maskEmail("ab@test.io"))
    }

    @Test
    fun testC_CategoryAllowListAndReadyHeadingFormatting() {
        val expectedSlugs = setOf(
            "salary_tax",
            "savings_goals",
            "loans_repayments",
            "invoices",
            "business_costs",
            "investments",
            "document_understanding"
        )
        assertEquals(expectedSlugs, SupabaseProfileRepository.ALLOWED_CATEGORY_SLUGS)

        val filtered = SupabaseProfileRepository.filterValidCategories(
            listOf("salary_tax", "invalid_category", "investments", "salary_tax")
        )
        assertEquals(listOf("salary_tax", "investments"), filtered)

        val longName = "   " + "A".repeat(120) + "   "
        val sanitizedName = SupabaseProfileRepository.sanitizeDisplayName(longName)
        assertNotNull(sanitizedName)
        assertEquals(80, sanitizedName!!.length)
    }

    @Test
    fun testD_NineScreenNavigationAndValidationRules() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = testConfig)
        val profileRepo = SupabaseProfileRepository(context = context, config = testConfig, tokenProvider = tokenProvider)
        val controller = OnboardingController(scope = scope, tokenProvider = tokenProvider, profileRepository = profileRepo)

        // Fresh install starts at WELCOME
        assertEquals(OnboardingScreenStep.WELCOME, controller.uiState.value.currentStep)
        assertEquals(StartupAuthRouteDecision.ONBOARDING_WELCOME, controller.startupDecision.value)

        // Carousel slides
        controller.advanceWelcomeSlide()
        assertEquals(1, controller.uiState.value.welcomeSlideIndex)
        controller.advanceWelcomeSlide()
        assertEquals(2, controller.uiState.value.welcomeSlideIndex)
        controller.advanceWelcomeSlide()
        assertEquals(0, controller.uiState.value.welcomeSlideIndex)

        // Navigate Welcome -> Sign Up
        controller.navigateToStep(OnboardingScreenStep.SIGN_UP)
        assertEquals(OnboardingScreenStep.SIGN_UP, controller.uiState.value.currentStep)

        // Validate empty Sign Up triggers exact HTML error copy
        controller.submitSignUp()
        assertEquals("Tell us what to call you", controller.uiState.value.signUpNameError)
        assertEquals("That email doesn’t look right", controller.uiState.value.signUpEmailError)
        assertEquals("Meet all three rules below", controller.uiState.value.signUpPasswordError)

        // Navigate Sign Up -> Sign In -> Forgot Password
        controller.navigateToStep(OnboardingScreenStep.SIGN_IN)
        assertEquals(OnboardingScreenStep.SIGN_IN, controller.uiState.value.currentStep)

        controller.submitSignIn {}
        assertEquals("Enter a valid email", controller.uiState.value.signInEmailError)
        assertEquals("Enter your password", controller.uiState.value.signInPasswordError)

        controller.updateSignInEmail("alex@dexcalc.app")
        controller.openForgotPasswordFromSignIn()
        assertEquals(OnboardingScreenStep.FORGOT_PASSWORD, controller.uiState.value.currentStep)
        assertEquals("alex@dexcalc.app", controller.uiState.value.forgotEmail)

        // Back navigation pops Forgot -> Sign In -> Sign Up -> Welcome
        assertTrue(controller.navigateBack())
        assertEquals(OnboardingScreenStep.SIGN_IN, controller.uiState.value.currentStep)
        assertTrue(controller.navigateBack())
        assertEquals(OnboardingScreenStep.SIGN_UP, controller.uiState.value.currentStep)
        assertTrue(controller.navigateBack())
        assertEquals(OnboardingScreenStep.WELCOME, controller.uiState.value.currentStep)
        assertFalse(controller.navigateBack())
    }

    @Test
    fun testE_NewPasswordValidationAndReadyPersonalization() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = testConfig)
        val profileRepo = SupabaseProfileRepository(context = context, config = testConfig, tokenProvider = tokenProvider)
        val controller = OnboardingController(scope = scope, tokenProvider = tokenProvider, profileRepository = profileRepo)

        controller.navigateToStep(OnboardingScreenStep.NEW_PASSWORD)
        controller.updateNewPassword("weak")
        controller.updateConfirmNewPassword("different")
        controller.submitNewPassword()
        assertEquals("Meet all three rules below", controller.uiState.value.newPasswordError)
        assertEquals("Passwords don’t match yet", controller.uiState.value.confirmNewPasswordError)

        // Ready personalization
        controller.updateSignUpName("Chidiebere Grace")
        val stateWithFullName = controller.uiState.value.copy(userDisplayName = "Chidiebere Grace")
        assertEquals("You’re all set, Chidiebere", stateWithFullName.readyHeadingText)

        val stateWithoutName = controller.uiState.value.copy(userDisplayName = "")
        assertEquals("You’re all set", stateWithoutName.readyHeadingText)
    }

    @Test
    fun testF_ReturningUserRoutingRespectsOnboardingCompletedFlag() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = testConfig)
        val profileRepo = SupabaseProfileRepository(context = context, config = testConfig, tokenProvider = tokenProvider)

        val sampleJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyLTEyMyIsInJvbGUiOiJhdXRoZW50aWNhdGVkIn0.signature"
        tokenProvider.updateSession(
            AgentAuthSessionState.AuthenticatedUser(
                userId = "user-123",
                email = "user123@dexcalc.app",
                accessToken = sampleJwt,
                refreshToken = "refresh-123",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L,
                displayName = "Alex"
            )
        )

        // When profile is NOT yet marked completed, startup routes to ONBOARDING_SETUP (Use-case Setup)
        val controllerIncomplete = OnboardingController(scope = scope, tokenProvider = tokenProvider, profileRepository = profileRepo)
        assertEquals(StartupAuthRouteDecision.ONBOARDING_SETUP, controllerIncomplete.startupDecision.value)
        assertEquals(OnboardingScreenStep.USE_CASE_SETUP, controllerIncomplete.uiState.value.currentStep)
    }

    @Test
    fun testG_LiveSupabaseSettingsAndProfilesRlsVerification() = runBlocking {
        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = testConfig)

        // 1. Live GET /auth/v1/settings against https://acazxzptrsqavutyhwlc.supabase.co
        val settingsResult = tokenProvider.fetchAuthSettings()
        assertTrue("Expected live /auth/v1/settings to succeed: ${settingsResult.exceptionOrNull()}", settingsResult.isSuccess)
        val settings = settingsResult.getOrThrow()
        println("LIVE_SUPABASE_AUTH_SETTINGS: external=${settings.external}, mailer_autoconfirm=${settings.mailer_autoconfirm}, disable_signup=${settings.disable_signup}")

        // 2. Verify anonymous unauthenticated read on /rest/v1/profiles returns empty array (RLS blocks reading other rows)
        val client = OkHttpClient()
        val baseSupabaseUrl = testConfig.supabaseUrl.trim().trimEnd('/')
        val anonKey = testConfig.supabaseAnonPublicKey.trim()

        val anonReadReq = Request.Builder()
            .url("$baseSupabaseUrl/rest/v1/profiles?select=*")
            .addHeader("apikey", anonKey)
            .addHeader("Authorization", "Bearer $anonKey")
            .get()
            .build()

        client.newCall(anonReadReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            println("LIVE_PROFILES_ANON_READ: HTTP ${resp.code} body=$body")
            assertTrue("Expected HTTP 200 empty array or 401/403 from RLS", resp.code == 200 || resp.code == 401 || resp.code == 403)
            if (resp.code == 200) {
                assertEquals("[]", body.trim())
            }
        }

        // 3. Verify anonymous unauthenticated insert into /rest/v1/profiles is rejected by RLS
        val spoofPayload = """{"id":"00000000-0000-0000-0000-000000000001","display_name":"Anon","onboarding_categories":["salary_tax"],"onboarding_completed":true}"""
        val anonWriteReq = Request.Builder()
            .url("$baseSupabaseUrl/rest/v1/profiles")
            .addHeader("apikey", anonKey)
            .addHeader("Authorization", "Bearer $anonKey")
            .addHeader("Content-Type", "application/json")
            .post(spoofPayload.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(anonWriteReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            println("LIVE_PROFILES_ANON_WRITE_RLS: HTTP ${resp.code} body=$body")
            assertFalse("Anonymous write to public.profiles must be rejected by RLS", resp.isSuccessful)
        }
    }
}
