package com.example.agent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.auth.SupabaseProfileRepository
import com.example.agent.config.AgentConfig
import com.example.ui.onboarding.DexCalcOnboardingScreen
import com.example.ui.onboarding.OnboardingController
import com.example.ui.onboarding.OnboardingScreenStep
import com.example.ui.onboarding.OnboardingUiState
import com.example.ui.onboarding.OtpVerificationMode
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class OnboardingScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createController(): OnboardingController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val tokenProvider = ConfigurableAgentSessionTokenProvider(context = context, config = AgentConfig())
        val profileRepo = SupabaseProfileRepository(context = context, config = AgentConfig(), tokenProvider = tokenProvider)
        return OnboardingController(scope = scope, tokenProvider = tokenProvider, profileRepository = profileRepo)
    }

    @Test
    fun renderOnboardingScreensForVisualAudit() {
        val controller = createController()
        var currentState by mutableStateOf(
            OnboardingUiState(currentStep = OnboardingScreenStep.WELCOME, welcomeSlideIndex = 0)
        )

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            DexCalcOnboardingScreen(
                uiState = currentState,
                controller = controller,
                onFinishOnboarding = {}
            )
        }

        // Slide 0
        composeTestRule.mainClock.advanceTimeBy(700)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/onboarding_slide_0.png")

        // Slide 1
        currentState = OnboardingUiState(currentStep = OnboardingScreenStep.WELCOME, welcomeSlideIndex = 1)
        composeTestRule.mainClock.advanceTimeBy(700)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/onboarding_slide_1.png")

        // Slide 2
        currentState = OnboardingUiState(currentStep = OnboardingScreenStep.WELCOME, welcomeSlideIndex = 2)
        composeTestRule.mainClock.advanceTimeBy(700)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/onboarding_slide_2.png")

        // Sign Up
        currentState = OnboardingUiState(currentStep = OnboardingScreenStep.SIGN_UP)
        composeTestRule.mainClock.advanceTimeBy(700)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/onboarding_signup.png")

        // OTP Screen
        currentState = OnboardingUiState(
            currentStep = OnboardingScreenStep.OTP,
            otpMode = OtpVerificationMode.VERIFY_SIGNUP,
            otpMaskedEmail = "b•••••@jhj.com",
            otpResendSecondsRemaining = 0
        )
        composeTestRule.mainClock.advanceTimeBy(700)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "build/outputs/onboarding_otp.png")
    }
}
