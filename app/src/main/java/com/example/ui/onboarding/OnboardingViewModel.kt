package com.example.ui.onboarding

import android.net.Uri
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.auth.OnboardingCategoryOption
import com.example.agent.auth.SupabaseAuthException
import com.example.agent.auth.SupabaseProfileRepository
import com.example.agent.auth.SupabaseSignUpResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingScreenStep(val routeId: String) {
    WELCOME("welcome"),
    SIGN_UP("signup"),
    OTP("otp"),
    SIGN_IN("signin"),
    FORGOT_PASSWORD("forgot"),
    NEW_PASSWORD("newpass"),
    PASSWORD_UPDATED("done"),
    USE_CASE_SETUP("setup"),
    READY("ready")
}

enum class OtpVerificationMode {
    VERIFY_SIGNUP,
    RECOVERY
}

enum class StartupAuthRouteDecision {
    CHECKING,
    ONBOARDING_WELCOME,
    ONBOARDING_SETUP,
    HOME_AUTHENTICATED
}

data class PasswordRuleEvaluation(
    val hasMinLength: Boolean = false,
    val hasDigit: Boolean = false,
    val hasUppercase: Boolean = false
) {
    val score: Int
        get() = (if (hasMinLength) 1 else 0) + (if (hasDigit) 1 else 0) + (if (hasUppercase) 1 else 0)

    val allPassed: Boolean
        get() = score == 3

    companion object {
        fun evaluate(password: String): PasswordRuleEvaluation {
            return PasswordRuleEvaluation(
                hasMinLength = password.length >= 8,
                hasDigit = password.any { it.isDigit() },
                hasUppercase = password.any { it.isUpperCase() }
            )
        }
    }
}

data class OnboardingUiState(
    val currentStep: OnboardingScreenStep = OnboardingScreenStep.WELCOME,
    val historyStack: List<OnboardingScreenStep> = emptyList(),
    val transitionDirection: Int = 1, // +1 forward, -1 back

    // Welcome carousel
    val welcomeSlideIndex: Int = 0,

    // Sign Up form
    val signUpName: String = "",
    val signUpEmail: String = "",
    val signUpPassword: String = "",
    val signUpPasswordVisible: Boolean = false,
    val signUpNameError: String? = null,
    val signUpEmailError: String? = null,
    val signUpPasswordError: String? = null,
    val signUpGeneralError: String? = null,
    val signUpShakeTrigger: Int = 0,

    // Sign In form
    val signInEmail: String = "",
    val signInPassword: String = "",
    val signInPasswordVisible: Boolean = false,
    val signInEmailError: String? = null,
    val signInPasswordError: String? = null,
    val signInUnconfirmedEmailNotice: Boolean = false,
    val signInShakeTrigger: Int = 0,

    // Forgot Password form
    val forgotEmail: String = "",
    val forgotEmailError: String? = null,
    val forgotShakeTrigger: Int = 0,

    // OTP Verification / Recovery Code
    val otpMode: OtpVerificationMode = OtpVerificationMode.VERIFY_SIGNUP,
    val otpTargetEmail: String = "",
    val otpMaskedEmail: String = "j•••••@domain.com",
    val otpDigits: List<String> = List(6) { "" },
    val otpError: String? = null,
    val otpResendNotice: String? = null,
    val otpResendSecondsRemaining: Int = 30,
    val otpShakeTrigger: Int = 0,

    // New Password form
    val newPassword: String = "",
    val newPasswordVisible: Boolean = false,
    val confirmNewPassword: String = "",
    val confirmNewPasswordVisible: Boolean = false,
    val newPasswordError: String? = null,
    val confirmNewPasswordError: String? = null,
    val newPasswordShakeTrigger: Int = 0,

    // Use-case Setup
    val selectedCategories: Set<String> = setOf("salary_tax", "savings_goals"),
    val setupError: String? = null,

    // Ready screen
    val userDisplayName: String = "",

    // In-flight network states
    val isSubmitting: Boolean = false,
    val isGoogleOAuthInFlight: Boolean = false
) {
    val signUpPasswordEvaluation: PasswordRuleEvaluation
        get() = PasswordRuleEvaluation.evaluate(signUpPassword)

    val newPasswordEvaluation: PasswordRuleEvaluation
        get() = PasswordRuleEvaluation.evaluate(newPassword)

    val otpCode: String
        get() = otpDigits.joinToString("")

    val isOtpComplete: Boolean
        get() = otpDigits.size == 6 && otpDigits.all { it.length == 1 && it[0].isDigit() }

    val readyHeadingText: String
        get() {
            val clean = userDisplayName.trim()
            if (clean.isEmpty()) return "You’re all set"
            val firstName = clean.split(Regex("\\s+")).firstOrNull().orEmpty()
            return if (firstName.isNotEmpty()) "You’re all set, $firstName" else "You’re all set"
        }
}

/**
 * State machine and business logic controller for the 9-screen DexCalc Onboarding,
 * Supabase Authentication, and `public.profiles` persistence flow.
 */
class OnboardingController(
    private val scope: CoroutineScope,
    private val tokenProvider: ConfigurableAgentSessionTokenProvider,
    private val profileRepository: SupabaseProfileRepository
) {
    companion object {
        private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

        fun isValidEmail(email: String): Boolean {
            return EMAIL_REGEX.matches(email.trim())
        }

        fun maskEmail(raw: String): String {
            val trimmed = raw.trim()
            val parts = trimmed.split("@")
            if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return trimmed
            val name = parts[0]
            val domain = parts[1]
            val visible = name.take(1)
            val dotsCount = maxOf(3, minOf(6, name.length - 1))
            return "$visible${"•".repeat(dotsCount)}@$domain"
        }
    }

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _startupDecision = MutableStateFlow(StartupAuthRouteDecision.CHECKING)
    val startupDecision: StateFlow<StartupAuthRouteDecision> = _startupDecision.asStateFlow()

    private var resendTimerJob: Job? = null

    init {
        evaluateStartupSessionAndProfile()
    }

    /**
     * Restores the persisted Supabase session and checks `public.profiles` to decide
     * whether the user starts at Onboarding (`welcome` or `setup`) or directly at `home`.
     */
    fun evaluateStartupSessionAndProfile() {
        val restored = tokenProvider.restorePersistedSession()
        val currentSession = restored as? AgentAuthSessionState.AuthenticatedUser

        if (currentSession == null) {
            _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_WELCOME
            return
        }

        val userId = currentSession.userId
        val cachedProfile = profileRepository.getCachedConfirmedProfile(userId)
        val initialDisplayName = cachedProfile?.display_name
            ?: currentSession.displayName
            ?: tokenProvider.getPendingSignupDisplayName(currentSession.email)
            ?: ""

        if (cachedProfile?.onboarding_completed == true) {
            _uiState.update { it.copy(userDisplayName = initialDisplayName) }
            _startupDecision.value = StartupAuthRouteDecision.HOME_AUTHENTICATED
        } else {
            val pendingCats = profileRepository.getPendingCategories(userId)
            _uiState.update {
                it.copy(
                    currentStep = OnboardingScreenStep.USE_CASE_SETUP,
                    historyStack = emptyList(),
                    userDisplayName = initialDisplayName,
                    selectedCategories = if (pendingCats.isNotEmpty()) pendingCats.toSet() else it.selectedCategories
                )
            }
            _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_SETUP
        }

        // Verify token validity & remote profile state asynchronously
        scope.launch {
            val validToken = tokenProvider.getValidBearerToken()
            if (validToken == null) {
                _uiState.update {
                    it.copy(
                        currentStep = OnboardingScreenStep.WELCOME,
                        historyStack = emptyList()
                    )
                }
                _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_WELCOME
                return@launch
            }

            val remoteProfileResult = profileRepository.fetchProfile(userId, validToken)
            remoteProfileResult.onSuccess { remoteProfile ->
                if (remoteProfile?.onboarding_completed == true) {
                    val resolvedName = remoteProfile.display_name ?: initialDisplayName
                    _uiState.update { it.copy(userDisplayName = resolvedName) }
                    _startupDecision.value = StartupAuthRouteDecision.HOME_AUTHENTICATED
                } else {
                    val pendingCats = profileRepository.getPendingCategories(userId)
                    val remoteCats = remoteProfile?.onboarding_categories.orEmpty()
                    val chosenCats = when {
                        pendingCats.isNotEmpty() -> pendingCats.toSet()
                        remoteCats.isNotEmpty() -> remoteCats.toSet()
                        else -> setOf("salary_tax", "savings_goals")
                    }
                    _uiState.update {
                        it.copy(
                            currentStep = OnboardingScreenStep.USE_CASE_SETUP,
                            historyStack = emptyList(),
                            userDisplayName = remoteProfile?.display_name ?: initialDisplayName,
                            selectedCategories = chosenCats
                        )
                    }
                    _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_SETUP
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Navigation & Step Control
    // -------------------------------------------------------------------------

    fun navigateToStep(target: OnboardingScreenStep, pushHistory: Boolean = true) {
        val current = _uiState.value.currentStep
        if (current == target) return
        _uiState.update { state ->
            state.copy(
                currentStep = target,
                historyStack = if (pushHistory) state.historyStack + current else state.historyStack,
                transitionDirection = 1,
                signUpGeneralError = null,
                setupError = null
            )
        }
    }

    fun navigateBack(): Boolean {
        val stack = _uiState.value.historyStack
        if (stack.isEmpty()) return false
        val previous = stack.last()
        _uiState.update { state ->
            state.copy(
                currentStep = previous,
                historyStack = stack.dropLast(1),
                transitionDirection = -1,
                isSubmitting = false
            )
        }
        return true
    }

    fun setWelcomeSlide(index: Int) {
        val safeIndex = ((index % 3) + 3) % 3
        _uiState.update { it.copy(welcomeSlideIndex = safeIndex) }
    }

    fun advanceWelcomeSlide() {
        _uiState.update { it.copy(welcomeSlideIndex = (it.welcomeSlideIndex + 1) % 3) }
    }

    // -------------------------------------------------------------------------
    // Screen B: Sign Up
    // -------------------------------------------------------------------------

    fun updateSignUpName(value: String) {
        _uiState.update {
            it.copy(
                signUpName = value,
                signUpNameError = null,
                signUpGeneralError = null
            )
        }
    }

    fun updateSignUpEmail(value: String) {
        _uiState.update {
            it.copy(
                signUpEmail = value,
                signUpEmailError = null,
                signUpGeneralError = null
            )
        }
    }

    fun updateSignUpPassword(value: String) {
        _uiState.update {
            it.copy(
                signUpPassword = value,
                signUpPasswordError = null,
                signUpGeneralError = null
            )
        }
    }

    fun toggleSignUpPasswordVisibility() {
        _uiState.update { it.copy(signUpPasswordVisible = !it.signUpPasswordVisible) }
    }

    fun submitSignUp() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val trimmedName = state.signUpName.trim()
        val trimmedEmail = state.signUpEmail.trim()
        val password = state.signUpPassword

        val nameOk = trimmedName.length >= 2
        val emailOk = isValidEmail(trimmedEmail)
        val passOk = PasswordRuleEvaluation.evaluate(password).allPassed

        if (!nameOk || !emailOk || !passOk) {
            _uiState.update {
                it.copy(
                    signUpNameError = if (!nameOk) "Tell us what to call you" else null,
                    signUpEmailError = if (!emailOk) "That email doesn’t look right" else null,
                    signUpPasswordError = if (!passOk) "Meet all three rules below" else null,
                    signUpShakeTrigger = it.signUpShakeTrigger + 1
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSubmitting = true,
                signUpNameError = null,
                signUpEmailError = null,
                signUpPasswordError = null,
                signUpGeneralError = null,
                userDisplayName = trimmedName.take(80)
            )
        }

        scope.launch {
            val result = tokenProvider.signUpWithOnboarding(
                email = trimmedEmail,
                password = password,
                displayName = trimmedName.take(80)
            )
            result.fold(
                onSuccess = { outcome ->
                    when (outcome) {
                        is SupabaseSignUpResult.ConfirmationRequired -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    userDisplayName = outcome.displayName ?: trimmedName.take(80),
                                    otpMode = OtpVerificationMode.VERIFY_SIGNUP,
                                    otpTargetEmail = outcome.email,
                                    otpMaskedEmail = maskEmail(outcome.email),
                                    otpDigits = List(6) { "" },
                                    otpError = null,
                                    otpResendNotice = null
                                )
                            }
                            startOtpResendTimer()
                            navigateToStep(OnboardingScreenStep.OTP)
                        }
                        is SupabaseSignUpResult.SessionEstablished -> {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    userDisplayName = outcome.session.displayName ?: trimmedName.take(80)
                                )
                            }
                            navigateToStep(OnboardingScreenStep.USE_CASE_SETUP)
                        }
                    }
                },
                onFailure = { error ->
                    val authErr = error as? SupabaseAuthException
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            signUpEmailError = if (authErr?.isUserAlreadyExists == true) authErr.userMessage else null,
                            signUpGeneralError = if (authErr?.isUserAlreadyExists == true) null else (error.message ?: "Could not create account. Try again."),
                            signUpShakeTrigger = it.signUpShakeTrigger + 1
                        )
                    }
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Screen D: Sign In
    // -------------------------------------------------------------------------

    fun updateSignInEmail(value: String) {
        _uiState.update {
            it.copy(
                signInEmail = value,
                signInEmailError = null,
                signInUnconfirmedEmailNotice = false
            )
        }
    }

    fun updateSignInPassword(value: String) {
        _uiState.update {
            it.copy(
                signInPassword = value,
                signInPasswordError = null
            )
        }
    }

    fun toggleSignInPasswordVisibility() {
        _uiState.update { it.copy(signInPasswordVisible = !it.signInPasswordVisible) }
    }

    fun openForgotPasswordFromSignIn() {
        val currentSignInEmail = _uiState.value.signInEmail.trim()
        _uiState.update {
            it.copy(
                forgotEmail = if (currentSignInEmail.contains("@")) currentSignInEmail else it.forgotEmail,
                forgotEmailError = null
            )
        }
        navigateToStep(OnboardingScreenStep.FORGOT_PASSWORD)
    }

    fun submitSignIn(onSignedInAndCompletedOnboarding: () -> Unit) {
        val state = _uiState.value
        if (state.isSubmitting) return

        val trimmedEmail = state.signInEmail.trim()
        val password = state.signInPassword

        val emailOk = isValidEmail(trimmedEmail)
        val passOk = password.isNotEmpty()

        if (!emailOk || !passOk) {
            _uiState.update {
                it.copy(
                    signInEmailError = if (!emailOk) "Enter a valid email" else null,
                    signInPasswordError = if (!passOk) "Enter your password" else null,
                    signInShakeTrigger = it.signInShakeTrigger + 1
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSubmitting = true,
                signInEmailError = null,
                signInPasswordError = null,
                signInUnconfirmedEmailNotice = false
            )
        }

        scope.launch {
            val result = tokenProvider.signInWithSupabaseEmailPassword(trimmedEmail, password)
            result.fold(
                onSuccess = { session ->
                    val profileResult = profileRepository.fetchProfile(session.userId, session.accessToken)
                    val profile = profileResult.getOrNull()
                        ?: profileRepository.getCachedConfirmedProfile(session.userId)
                    val resolvedName = profile?.display_name
                        ?: session.displayName
                        ?: trimmedEmail.substringBefore("@")

                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            userDisplayName = resolvedName
                        )
                    }

                    if (profile?.onboarding_completed == true) {
                        _startupDecision.value = StartupAuthRouteDecision.HOME_AUTHENTICATED
                        onSignedInAndCompletedOnboarding()
                    } else {
                        _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_SETUP
                        navigateToStep(OnboardingScreenStep.USE_CASE_SETUP)
                    }
                },
                onFailure = { error ->
                    val authErr = error as? SupabaseAuthException
                    if (authErr?.isEmailNotConfirmed == true) {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                signInPasswordError = authErr.userMessage,
                                signInUnconfirmedEmailNotice = true,
                                signInShakeTrigger = it.signInShakeTrigger + 1
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                signInPasswordError = error.message ?: "That password doesn’t match. Try again or reset it.",
                                signInUnconfirmedEmailNotice = false,
                                signInShakeTrigger = it.signInShakeTrigger + 1
                            )
                        }
                    }
                }
            )
        }
    }

    /**
     * Triggered when an unverified user on Sign In taps to verify their email via 6-digit OTP.
     */
    fun resendAndOpenVerifyFromSignIn() {
        val email = _uiState.value.signInEmail.trim()
        if (!isValidEmail(email) || _uiState.value.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        scope.launch {
            tokenProvider.resendEmailOtp(email, ConfigurableAgentSessionTokenProvider.OTP_TYPE_SIGNUP)
            _uiState.update {
                it.copy(
                    isSubmitting = false,
                    otpMode = OtpVerificationMode.VERIFY_SIGNUP,
                    otpTargetEmail = email,
                    otpMaskedEmail = maskEmail(email),
                    otpDigits = List(6) { "" },
                    otpError = null,
                    otpResendNotice = "We sent a fresh 6-digit code to your inbox."
                )
            }
            startOtpResendTimer()
            navigateToStep(OnboardingScreenStep.OTP)
        }
    }

    // -------------------------------------------------------------------------
    // Screen E: Forgot Password
    // -------------------------------------------------------------------------

    fun updateForgotEmail(value: String) {
        _uiState.update {
            it.copy(
                forgotEmail = value,
                forgotEmailError = null
            )
        }
    }

    fun submitForgotPassword() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val trimmedEmail = state.forgotEmail.trim()
        if (!isValidEmail(trimmedEmail)) {
            _uiState.update {
                it.copy(
                    forgotEmailError = "Enter the email you signed up with",
                    forgotShakeTrigger = it.forgotShakeTrigger + 1
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSubmitting = true,
                forgotEmailError = null
            )
        }

        scope.launch {
            val result = tokenProvider.sendPasswordRecoveryOtp(trimmedEmail)
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            otpMode = OtpVerificationMode.RECOVERY,
                            otpTargetEmail = trimmedEmail,
                            otpMaskedEmail = maskEmail(trimmedEmail),
                            otpDigits = List(6) { "" },
                            otpError = null,
                            otpResendNotice = null
                        )
                    }
                    startOtpResendTimer()
                    navigateToStep(OnboardingScreenStep.OTP)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            forgotEmailError = error.message ?: "Could not send reset code. Check the email and try again.",
                            forgotShakeTrigger = it.forgotShakeTrigger + 1
                        )
                    }
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Screen C: Email Verification & Recovery OTP
    // -------------------------------------------------------------------------

    fun updateOtpDigit(index: Int, rawInput: String) {
        if (index !in 0..5) return
        val digitsOnly = rawInput.filter { it.isDigit() }

        // Support pasting a multi-digit or full 6-digit code into any box
        if (digitsOnly.length > 1) {
            applyPastedOtp(digitsOnly)
            return
        }

        val singleDigit = digitsOnly.takeLast(1)
        val updated = _uiState.value.otpDigits.toMutableList()
        updated[index] = singleDigit
        _uiState.update {
            it.copy(
                otpDigits = updated,
                otpError = null,
                otpResendNotice = null
            )
        }

        // Auto-verify when all 6 digits are filled
        if (updated.all { it.length == 1 && it[0].isDigit() }) {
            submitOtpVerification()
        }
    }

    fun applyPastedOtp(rawPaste: String) {
        val clean = rawPaste.filter { it.isDigit() }.take(6)
        if (clean.isEmpty()) return
        val updated = List(6) { idx ->
            clean.getOrNull(idx)?.toString() ?: ""
        }
        _uiState.update {
            it.copy(
                otpDigits = updated,
                otpError = null,
                otpResendNotice = null
            )
        }
        if (clean.length == 6) {
            submitOtpVerification()
        }
    }

    fun clearOtpDigitAt(index: Int) {
        if (index !in 0..5) return
        val updated = _uiState.value.otpDigits.toMutableList()
        updated[index] = ""
        _uiState.update {
            it.copy(
                otpDigits = updated,
                otpError = null
            )
        }
    }

    fun submitOtpVerification() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val code = state.otpCode
        if (code.length != 6 || !code.all { it.isDigit() }) {
            _uiState.update {
                it.copy(
                    otpError = "That code didn’t work. Check it and try again.",
                    otpShakeTrigger = it.otpShakeTrigger + 1
                )
            }
            return
        }

        val email = state.otpTargetEmail.ifBlank {
            if (state.otpMode == OtpVerificationMode.RECOVERY) state.forgotEmail.trim() else state.signUpEmail.trim()
        }
        val otpType = if (state.otpMode == OtpVerificationMode.RECOVERY) {
            ConfigurableAgentSessionTokenProvider.OTP_TYPE_RECOVERY
        } else {
            ConfigurableAgentSessionTokenProvider.OTP_TYPE_SIGNUP
        }

        _uiState.update {
            it.copy(
                isSubmitting = true,
                otpError = null,
                otpResendNotice = null
            )
        }

        scope.launch {
            val result = tokenProvider.verifyEmailOtp(
                email = email,
                token = code,
                type = otpType
            )
            result.fold(
                onSuccess = { verifiedSession ->
                    resendTimerJob?.cancel()
                    if (state.otpMode == OtpVerificationMode.RECOVERY) {
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                newPassword = "",
                                confirmNewPassword = "",
                                newPasswordError = null,
                                confirmNewPasswordError = null
                            )
                        }
                        navigateToStep(OnboardingScreenStep.NEW_PASSWORD)
                    } else {
                        val resolvedName = verifiedSession.displayName
                            ?: state.userDisplayName.takeIf { it.isNotBlank() }
                            ?: email.substringBefore("@")
                        _uiState.update {
                            it.copy(
                                isSubmitting = false,
                                userDisplayName = resolvedName
                            )
                        }
                        _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_SETUP
                        navigateToStep(OnboardingScreenStep.USE_CASE_SETUP)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            otpError = error.message ?: "That code didn’t work. Check it and try again.",
                            otpShakeTrigger = it.otpShakeTrigger + 1
                        )
                    }
                }
            )
        }
    }

    fun resendOtpCode() {
        val state = _uiState.value
        if (state.otpResendSecondsRemaining > 0 || state.isSubmitting) return

        val email = state.otpTargetEmail.ifBlank {
            if (state.otpMode == OtpVerificationMode.RECOVERY) state.forgotEmail.trim() else state.signUpEmail.trim()
        }
        val otpType = if (state.otpMode == OtpVerificationMode.RECOVERY) {
            ConfigurableAgentSessionTokenProvider.OTP_TYPE_RECOVERY
        } else {
            ConfigurableAgentSessionTokenProvider.OTP_TYPE_SIGNUP
        }

        _uiState.update {
            it.copy(
                otpDigits = List(6) { "" },
                otpError = null,
                otpResendNotice = null
            )
        }
        startOtpResendTimer()

        scope.launch {
            val result = tokenProvider.resendEmailOtp(email = email, type = otpType)
            result.onSuccess {
                _uiState.update {
                    it.copy(otpResendNotice = "A fresh 6-digit code has been sent.")
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(otpError = error.message ?: "Could not resend code right now.")
                }
            }
        }
    }

    private fun startOtpResendTimer() {
        resendTimerJob?.cancel()
        _uiState.update { it.copy(otpResendSecondsRemaining = 30) }
        resendTimerJob = scope.launch {
            var remaining = 30
            while (remaining > 0) {
                delay(1_000L)
                remaining -= 1
                _uiState.update { it.copy(otpResendSecondsRemaining = remaining) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Screen F & G: New Password & Password Updated
    // -------------------------------------------------------------------------

    fun updateNewPassword(value: String) {
        _uiState.update {
            it.copy(
                newPassword = value,
                newPasswordError = null
            )
        }
    }

    fun toggleNewPasswordVisibility() {
        _uiState.update { it.copy(newPasswordVisible = !it.newPasswordVisible) }
    }

    fun updateConfirmNewPassword(value: String) {
        _uiState.update {
            it.copy(
                confirmNewPassword = value,
                confirmNewPasswordError = null
            )
        }
    }

    fun toggleConfirmNewPasswordVisibility() {
        _uiState.update { it.copy(confirmNewPasswordVisible = !it.confirmNewPasswordVisible) }
    }

    fun submitNewPassword() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val passOk = PasswordRuleEvaluation.evaluate(state.newPassword).allPassed
        val matchOk = state.confirmNewPassword.isNotEmpty() && state.confirmNewPassword == state.newPassword

        if (!passOk || !matchOk) {
            _uiState.update {
                it.copy(
                    newPasswordError = if (!passOk) "Meet all three rules below" else null,
                    confirmNewPasswordError = if (!matchOk) "Passwords don’t match yet" else null,
                    newPasswordShakeTrigger = it.newPasswordShakeTrigger + 1
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isSubmitting = true,
                newPasswordError = null,
                confirmNewPasswordError = null
            )
        }

        scope.launch {
            val result = tokenProvider.updatePasswordAfterRecovery(state.newPassword)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isSubmitting = false) }
                    navigateToStep(OnboardingScreenStep.PASSWORD_UPDATED)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            newPasswordError = error.message ?: "Could not update password. Try again.",
                            newPasswordShakeTrigger = it.newPasswordShakeTrigger + 1
                        )
                    }
                }
            )
        }
    }

    fun returnToSignInAfterPasswordUpdated() {
        val recoveryEmail = _uiState.value.otpTargetEmail.ifBlank { _uiState.value.forgotEmail.trim() }
        _uiState.update {
            it.copy(
                currentStep = OnboardingScreenStep.SIGN_IN,
                historyStack = listOf(OnboardingScreenStep.WELCOME),
                transitionDirection = 1,
                signInEmail = if (recoveryEmail.isNotBlank()) recoveryEmail else it.signInEmail,
                signInPassword = "",
                signInEmailError = null,
                signInPasswordError = null,
                signInUnconfirmedEmailNotice = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // Screen H & I: Use-Case Setup & Ready
    // -------------------------------------------------------------------------

    fun toggleCategorySelection(slug: String) {
        if (slug !in SupabaseProfileRepository.ALLOWED_CATEGORY_SLUGS) return
        _uiState.update { state ->
            val updated = state.selectedCategories.toMutableSet()
            if (slug in updated) {
                updated.remove(slug)
            } else {
                updated.add(slug)
            }
            state.copy(
                selectedCategories = updated,
                setupError = null
            )
        }
    }

    fun submitUseCaseSetup(skipCategories: Boolean = false) {
        val state = _uiState.value
        if (state.isSubmitting) return

        val categoriesToSave = if (skipCategories) {
            emptyList()
        } else {
            SupabaseProfileRepository.filterValidCategories(state.selectedCategories)
        }

        if (!skipCategories && categoriesToSave.isEmpty()) {
            return
        }

        val currentSession = tokenProvider.sessionState.value as? AgentAuthSessionState.AuthenticatedUser
        if (currentSession == null) {
            _uiState.update {
                it.copy(
                    setupError = "Please sign in first so we can save your setup."
                )
            }
            return
        }

        val displayNameToSave = state.userDisplayName.takeIf { it.isNotBlank() }
            ?: currentSession.displayName
            ?: tokenProvider.getPendingSignupDisplayName(currentSession.email)

        _uiState.update {
            it.copy(
                isSubmitting = true,
                setupError = null
            )
        }

        scope.launch {
            val result = profileRepository.upsertOnboardingProfile(
                userId = currentSession.userId,
                displayName = displayNameToSave,
                categories = categoriesToSave,
                onboardingCompleted = true,
                explicitAccessToken = currentSession.accessToken
            )
            result.fold(
                onSuccess = { savedProfile ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            userDisplayName = savedProfile.display_name ?: displayNameToSave.orEmpty(),
                            setupError = null
                        )
                    }
                    _startupDecision.value = StartupAuthRouteDecision.HOME_AUTHENTICATED
                    navigateToStep(OnboardingScreenStep.READY)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            setupError = error.message ?: "Could not save your setup right now. Tap Continue to retry."
                        )
                    }
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Google OAuth Flow
    // -------------------------------------------------------------------------

    fun startGoogleOAuth(onLaunchAuthorizeUrl: (String) -> Unit) {
        if (_uiState.value.isSubmitting || _uiState.value.isGoogleOAuthInFlight) return

        _uiState.update {
            it.copy(
                isGoogleOAuthInFlight = true,
                signUpGeneralError = null,
                signInPasswordError = null
            )
        }

        scope.launch {
            val settingsResult = tokenProvider.fetchAuthSettings()
            val settings = settingsResult.getOrNull()
            if (settings != null && !settings.isGoogleEnabled) {
                val msg = "Google sign-in is not yet enabled on the DexCalc Supabase server. Please use email and password."
                _uiState.update { state ->
                    state.copy(
                        isGoogleOAuthInFlight = false,
                        signUpGeneralError = if (state.currentStep == OnboardingScreenStep.SIGN_UP) msg else null,
                        signInPasswordError = if (state.currentStep == OnboardingScreenStep.SIGN_IN) msg else null
                    )
                }
                return@launch
            }

            val authorizeUrl = tokenProvider.buildGoogleOAuthAuthorizeUrl()
            _uiState.update { it.copy(isGoogleOAuthInFlight = false) }
            onLaunchAuthorizeUrl(authorizeUrl)
        }
    }

    fun handleGoogleOAuthDeepLink(
        uri: Uri,
        onSignedInAndCompletedOnboarding: () -> Unit
    ) {
        _uiState.update { it.copy(isSubmitting = true) }
        scope.launch {
            val result = tokenProvider.handleOAuthCallbackUri(uri)
            result.fold(
                onSuccess = { session ->
                    val profileResult = profileRepository.fetchProfile(session.userId, session.accessToken)
                    val profile = profileResult.getOrNull()
                        ?: profileRepository.getCachedConfirmedProfile(session.userId)
                    val resolvedName = profile?.display_name
                        ?: session.displayName
                        ?: session.email?.substringBefore("@")
                        ?: ""

                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            userDisplayName = resolvedName
                        )
                    }

                    if (profile?.onboarding_completed == true) {
                        _startupDecision.value = StartupAuthRouteDecision.HOME_AUTHENTICATED
                        onSignedInAndCompletedOnboarding()
                    } else {
                        _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_SETUP
                        navigateToStep(OnboardingScreenStep.USE_CASE_SETUP)
                    }
                },
                onFailure = { error ->
                    val msg = error.message ?: "Google sign-in could not be completed."
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            signUpGeneralError = if (state.currentStep == OnboardingScreenStep.SIGN_UP) msg else null,
                            signInPasswordError = if (state.currentStep == OnboardingScreenStep.SIGN_IN) msg else null
                        )
                    }
                }
            )
        }
    }

    fun resetToWelcomeOnSignOut() {
        resendTimerJob?.cancel()
        _uiState.value = OnboardingUiState(
            currentStep = OnboardingScreenStep.WELCOME,
            historyStack = emptyList()
        )
        _startupDecision.value = StartupAuthRouteDecision.ONBOARDING_WELCOME
    }
}
