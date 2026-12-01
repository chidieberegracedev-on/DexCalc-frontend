package com.example.ui.onboarding

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.auth.SupabaseProfileRepository
import com.example.ui.theme.OnboardingInterFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// Exact Colour Tokens from dexcalc_onboarding.html (Zero Purple)
// -----------------------------------------------------------------------------
private object OnboardingTokens {
    val Bg = Color(0xFF0E0E0F)
    val Card = Color(0xFF1B1B1D)
    val Card2 = Color(0xFF262628)
    val Card3 = Color(0xFF2E2E31)
    val Text = Color(0xFFF5F5F5)
    val Sub = Color(0xFF8E8E93)
    val Muted = Color(0xFF636368)
    val Hint = Color(0xFF5D5D62)
    val Green = Color(0xFF22E07A)
    val Amber = Color(0xFFF5B94A)
    val Red = Color(0xFFFF6B6B)

    const val TERMS_URL = "https://dex-calc.vercel.app/app/terms"
    const val PRIVACY_URL = "https://dex-calc.vercel.app/app/privacy"
}

private enum class InputLeadingIconType {
    PERSON,
    MAIL,
    LOCK
}

private val OnboardingTransitionEasing = CubicBezierEasing(0.3f, 0.8f, 0.3f, 1f)

/**
 * Full-screen native Jetpack Compose implementation of `dexcalc_onboarding.html`.
 */
@Composable
fun DexCalcOnboardingScreen(
    uiState: OnboardingUiState,
    controller: OnboardingController,
    onFinishOnboarding: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    BackHandler(enabled = uiState.historyStack.isNotEmpty()) {
        focusManager.clearFocus()
        controller.navigateBack()
    }

    // Auto-advance the Welcome carousel every 3.8s while on Welcome screen
    LaunchedEffect(uiState.currentStep, uiState.welcomeSlideIndex) {
        if (uiState.currentStep == OnboardingScreenStep.WELCOME) {
            delay(3_800L)
            controller.advanceWelcomeSlide()
        }
    }

    val statusBarPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnboardingTokens.Bg)
            .padding(
                top = statusBarPadding,
                bottom = navBarPadding
            )
            .imePadding()
            .testTag("onboarding_root")
    ) {
        AnimatedContent(
            targetState = uiState.currentStep,
            transitionSpec = {
                val isForward = uiState.transitionDirection >= 0
                val enterSlide = slideInHorizontally(
                    animationSpec = tween(durationMillis = 380, easing = OnboardingTransitionEasing),
                    initialOffsetX = { fullWidth ->
                        if (isForward) (fullWidth * 0.6f).roundToInt() else -(fullWidth * 0.3f).roundToInt()
                    }
                ) + fadeIn(animationSpec = tween(durationMillis = 300, easing = OnboardingTransitionEasing))

                val exitSlide = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 380, easing = OnboardingTransitionEasing),
                    targetOffsetX = { fullWidth ->
                        if (isForward) -(fullWidth * 0.3f).roundToInt() else (fullWidth * 0.6f).roundToInt()
                    }
                ) + fadeOut(animationSpec = tween(durationMillis = 260, easing = OnboardingTransitionEasing))

                (enterSlide togetherWith exitSlide).using(SizeTransform(clip = false))
            },
            label = "onboarding_step_transition"
        ) { step ->
            when (step) {
                OnboardingScreenStep.WELCOME -> WelcomeStepScreen(
                    slideIndex = uiState.welcomeSlideIndex,
                    onSelectSlide = controller::setWelcomeSlide,
                    onSignInClick = { controller.navigateToStep(OnboardingScreenStep.SIGN_IN) },
                    onCreateAccountClick = { controller.navigateToStep(OnboardingScreenStep.SIGN_UP) },
                    onAlreadyHaveAccountClick = { controller.navigateToStep(OnboardingScreenStep.SIGN_IN) },
                    onOpenTerms = { openExternalLegalUrl(context, OnboardingTokens.TERMS_URL) },
                    onOpenPrivacy = { openExternalLegalUrl(context, OnboardingTokens.PRIVACY_URL) }
                )

                OnboardingScreenStep.SIGN_UP -> SignUpStepScreen(
                    uiState = uiState,
                    onBackClick = {
                        focusManager.clearFocus()
                        controller.navigateBack()
                    },
                    onNameChange = controller::updateSignUpName,
                    onEmailChange = controller::updateSignUpEmail,
                    onPasswordChange = controller::updateSignUpPassword,
                    onTogglePasswordVisibility = controller::toggleSignUpPasswordVisibility,
                    onSubmitSignUp = {
                        focusManager.clearFocus()
                        controller.submitSignUp()
                    },
                    onContinueWithGoogle = {
                        focusManager.clearFocus()
                        controller.startGoogleOAuth { url ->
                            openExternalLegalUrl(context, url)
                        }
                    },
                    onSignInClick = {
                        focusManager.clearFocus()
                        controller.navigateToStep(OnboardingScreenStep.SIGN_IN)
                    }
                )

                OnboardingScreenStep.OTP -> OtpStepScreen(
                    uiState = uiState,
                    onBackClick = {
                        focusManager.clearFocus()
                        controller.navigateBack()
                    },
                    onDigitChange = controller::updateOtpDigit,
                    onClearDigit = controller::clearOtpDigitAt,
                    onPasteCode = controller::applyPastedOtp,
                    onVerifyClick = {
                        focusManager.clearFocus()
                        controller.submitOtpVerification()
                    },
                    onResendClick = controller::resendOtpCode
                )

                OnboardingScreenStep.SIGN_IN -> SignInStepScreen(
                    uiState = uiState,
                    onBackClick = {
                        focusManager.clearFocus()
                        controller.navigateBack()
                    },
                    onEmailChange = controller::updateSignInEmail,
                    onPasswordChange = controller::updateSignInPassword,
                    onTogglePasswordVisibility = controller::toggleSignInPasswordVisibility,
                    onForgotPasswordClick = {
                        focusManager.clearFocus()
                        controller.openForgotPasswordFromSignIn()
                    },
                    onSubmitSignIn = {
                        focusManager.clearFocus()
                        controller.submitSignIn(onSignedInAndCompletedOnboarding = onFinishOnboarding)
                    },
                    onResendVerifyFromSignIn = {
                        focusManager.clearFocus()
                        controller.resendAndOpenVerifyFromSignIn()
                    },
                    onContinueWithGoogle = {
                        focusManager.clearFocus()
                        controller.startGoogleOAuth { url ->
                            openExternalLegalUrl(context, url)
                        }
                    },
                    onCreateAccountClick = {
                        focusManager.clearFocus()
                        controller.navigateToStep(OnboardingScreenStep.SIGN_UP)
                    }
                )

                OnboardingScreenStep.FORGOT_PASSWORD -> ForgotPasswordStepScreen(
                    uiState = uiState,
                    onBackClick = {
                        focusManager.clearFocus()
                        controller.navigateBack()
                    },
                    onEmailChange = controller::updateForgotEmail,
                    onSubmitForgot = {
                        focusManager.clearFocus()
                        controller.submitForgotPassword()
                    },
                    onSignInClick = {
                        focusManager.clearFocus()
                        controller.navigateToStep(OnboardingScreenStep.SIGN_IN)
                    }
                )

                OnboardingScreenStep.NEW_PASSWORD -> NewPasswordStepScreen(
                    uiState = uiState,
                    onBackClick = {
                        focusManager.clearFocus()
                        controller.navigateBack()
                    },
                    onNewPasswordChange = controller::updateNewPassword,
                    onToggleNewPasswordVisibility = controller::toggleNewPasswordVisibility,
                    onConfirmPasswordChange = controller::updateConfirmNewPassword,
                    onToggleConfirmPasswordVisibility = controller::toggleConfirmNewPasswordVisibility,
                    onSubmitNewPassword = {
                        focusManager.clearFocus()
                        controller.submitNewPassword()
                    }
                )

                OnboardingScreenStep.PASSWORD_UPDATED -> PasswordUpdatedStepScreen(
                    onBackToSignInClick = controller::returnToSignInAfterPasswordUpdated
                )

                OnboardingScreenStep.USE_CASE_SETUP -> UseCaseSetupStepScreen(
                    uiState = uiState,
                    onSkipClick = { controller.submitUseCaseSetup(skipCategories = true) },
                    onToggleCategory = controller::toggleCategorySelection,
                    onContinueClick = { controller.submitUseCaseSetup(skipCategories = false) }
                )

                OnboardingScreenStep.READY -> ReadyStepScreen(
                    headingText = uiState.readyHeadingText,
                    onOpenDexCalcClick = onFinishOnboarding
                )
            }
        }
    }
}

// =============================================================================
// SCREEN A — WELCOME
// =============================================================================
@Composable
private fun WelcomeStepScreen(
    slideIndex: Int,
    onSelectSlide: (Int) -> Unit,
    onSignInClick: () -> Unit,
    onCreateAccountClick: () -> Unit,
    onAlreadyHaveAccountClick: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    var cumulativeDrag by remember { mutableStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_welcome_screen")
    ) {
        // .bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DexCalc",
                fontFamily = OnboardingInterFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.66).sp,
                color = OnboardingTokens.Text
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onSignInClick)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("welcome_top_signin_button")
            ) {
                Text(
                    text = "Sign in",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnboardingTokens.Sub
                )
            }
        }

        // .stage (flex:1, justify-content:center, gap:18px, left-aligned copy & dots)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(slideIndex) {
                    detectHorizontalDragGestures(
                        onDragStart = { cumulativeDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> cumulativeDrag += dragAmount },
                        onDragEnd = {
                            if (cumulativeDrag < -60f) {
                                onSelectSlide((slideIndex + 1) % 3)
                            } else if (cumulativeDrag > 60f) {
                                onSelectSlide((slideIndex + 2) % 3)
                            }
                        }
                    )
                },
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.Start
        ) {
            // .vis (height: 250dp, full width)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = slideIndex,
                    transitionSpec = {
                        fadeIn(tween(420, easing = OnboardingTransitionEasing)) togetherWith
                            fadeOut(tween(260, easing = OnboardingTransitionEasing))
                    },
                    label = "welcome_slide_art"
                ) { activeSlide ->
                    when (activeSlide) {
                        0 -> WelcomeSlide0Art()
                        1 -> WelcomeSlide1Art()
                        else -> WelcomeSlide2Art()
                    }
                }
            }

            // .copy (min-height: 116dp, left-aligned)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 116.dp),
                contentAlignment = Alignment.TopStart
            ) {
                AnimatedContent(
                    targetState = slideIndex,
                    transitionSpec = {
                        fadeIn(tween(320)) togetherWith fadeOut(tween(220))
                    },
                    label = "welcome_slide_caption"
                ) { activeSlide ->
                    val (heading, subtitle) = when (activeSlide) {
                        0 -> "Know your numbers" to "Salary, tax, loans and interest. Every result is saved so you never redo the maths."
                        1 -> "Plan what’s next" to "Set goals, track what’s due and get reminded before it matters."
                        else -> "Just ask DexCalc AI" to "Type what you need. It runs the calculators, builds the plan and explains the details."
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = heading,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 35.sp,
                            letterSpacing = (-0.96).sp,
                            color = OnboardingTokens.Text
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = subtitle,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 24.sp,
                            color = OnboardingTokens.Sub
                        )
                    }
                }
            }

            // .dots (flush left-aligned, gap 8dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0..2) {
                    val isSelected = i == slideIndex
                    val dotWidth by animateDpAsState(
                        targetValue = if (isSelected) 26.dp else 8.dp,
                        animationSpec = tween(durationMillis = 300, easing = OnboardingTransitionEasing),
                        label = "dot_width_$i"
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(dotWidth)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) OnboardingTokens.Text else OnboardingTokens.Card3)
                            .clickable { onSelectSlide(i) }
                            .testTag("welcome_dot_$i")
                    )
                }
            }
        }

        // .foot (padding-top: 18dp, gap: 12dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryPillButton(
                text = "Create account",
                onClick = onCreateAccountClick,
                modifier = Modifier.testTag("welcome_create_account_button")
            )
            SecondaryPillButton(
                text = "I already have an account",
                onClick = onAlreadyHaveAccountClick,
                modifier = Modifier.testTag("welcome_have_account_button")
            )
            TermsAndPrivacyFooter(
                onOpenTerms = onOpenTerms,
                onOpenPrivacy = onOpenPrivacy
            )
        }
    }
}

@Composable
private fun WelcomeSlide0Art() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Salary · Oct 4 / $4,828.33 / progress bar 80%
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Salary · Oct 4",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = OnboardingTokens.Sub
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$4,828.33",
                fontFamily = OnboardingInterFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.52).sp,
                color = OnboardingTokens.Text,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(OnboardingTokens.Card3)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.80f)
                        .fillMaxHeight()
                        .background(OnboardingTokens.Text)
                )
            }
        }

        // Card 2: Compound · 10 yrs @ 8.5% / $59,365.38
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Compound · 10 yrs @ 8.5%",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = OnboardingTokens.Sub
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$59,365.38",
                fontFamily = OnboardingInterFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.52).sp,
                color = OnboardingTokens.Green,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun WelcomeSlide1Art() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: 64dp ring (no inner text) + Emergency fund / 70% there
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Canvas(modifier = Modifier.size(64.dp)) {
                val strokePx = 8.dp.toPx()
                val radiusInset = strokePx * 0.75f
                val arcSize = Size(size.width - radiusInset * 2f, size.height - radiusInset * 2f)
                drawArc(
                    color = OnboardingTokens.Card3,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(radiusInset, radiusInset),
                    size = arcSize,
                    style = Stroke(width = strokePx)
                )
                drawArc(
                    color = OnboardingTokens.Green,
                    startAngle = -90f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(radiusInset, radiusInset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
            Column {
                Text(
                    text = "Emergency fund",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    color = OnboardingTokens.Sub
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "70% there",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.44).sp,
                    color = OnboardingTokens.Text
                )
            }
        }

        // Card 2: NOV / 24 tile + Quarterly tax payment / In 7 days · $1,240
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OnboardingTokens.Card2),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "NOV",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnboardingTokens.Sub
                )
                Text(
                    text = "24",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnboardingTokens.Text
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Quarterly tax payment",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.32).sp,
                    color = OnboardingTokens.Text
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "In 7 days · $1,240",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    color = OnboardingTokens.Sub
                )
            }
        }
    }
}

@Composable
private fun WelcomeSlide2Art() {
    val infiniteTransition = rememberInfiniteTransition(label = "slide2_shimmer")
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_sweep"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // .me bubble aligned right
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .clip(
                    RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                        bottomStart = 24.dp,
                        bottomEnd = 8.dp
                    )
                )
                .background(OnboardingTokens.Card2)
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Text(
                text = "What do I owe in tax this quarter?",
                fontFamily = OnboardingInterFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = OnboardingTokens.Text
            )
        }

        // .cd AI Sparkle icon + Shimmer "Reading your Salary result…"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AiSparkleIcon(
                tint = Color(0xFFD1D1D6),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Reading your Salary result…",
                style = TextStyle(
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF6B6B70),
                            Color(0xFFFFFFFF),
                            Color(0xFF6B6B70)
                        ),
                        start = Offset(shimmerOffset - 180f, 0f),
                        end = Offset(shimmerOffset + 180f, 0f)
                    )
                )
            )
        }

        // .cd Estimated tax / $1,240.00
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(OnboardingTokens.Card)
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = "Estimated tax",
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = OnboardingTokens.Sub
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$1,240.00",
                fontFamily = OnboardingInterFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.52).sp,
                color = OnboardingTokens.Text,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

// =============================================================================
// SCREEN B — SIGN UP
// =============================================================================
@Composable
private fun SignUpStepScreen(
    uiState: OnboardingUiState,
    onBackClick: () -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmitSignUp: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onSignInClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    val shakeOffset = rememberShakeOffset(uiState.signUpShakeTrigger)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_signup_screen")
    ) {
        OnboardingTopBar(onBackClick = onBackClick)

        // .head (padding-top: 28dp; margin-bottom: 26dp)
        Column(modifier = Modifier.padding(top = 28.dp, bottom = 26.dp)) {
            Text(
                text = "Let’s get you\nset up",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Free to start. Takes under a minute.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.roundToInt(), 0) },
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OnboardingPillTextField(
                value = uiState.signUpName,
                onValueChange = onNameChange,
                placeholder = "Your name",
                leadingIcon = InputLeadingIconType.PERSON,
                errorMessage = uiState.signUpNameError,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.testTag("signup_name_input")
            )

            OnboardingPillTextField(
                value = uiState.signUpEmail,
                onValueChange = onEmailChange,
                placeholder = "Email address",
                leadingIcon = InputLeadingIconType.MAIL,
                errorMessage = uiState.signUpEmailError,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.testTag("signup_email_input")
            )

            OnboardingPillTextField(
                value = uiState.signUpPassword,
                onValueChange = onPasswordChange,
                placeholder = "Create a password",
                leadingIcon = InputLeadingIconType.LOCK,
                errorMessage = uiState.signUpPasswordError,
                isPassword = true,
                passwordVisible = uiState.signUpPasswordVisible,
                onTogglePasswordVisibility = onTogglePasswordVisibility,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmitSignUp() }),
                modifier = Modifier.testTag("signup_password_input")
            )

            PasswordStrengthAndRulesSection(
                evaluation = uiState.signUpPasswordEvaluation
            )

            if (!uiState.signUpGeneralError.isNullOrBlank()) {
                Text(
                    text = uiState.signUpGeneralError,
                    fontFamily = OnboardingInterFamily,
                    fontSize = 13.sp,
                    color = OnboardingTokens.Red,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryPillButton(
                text = if (uiState.isSubmitting) "Creating account…" else "Create account",
                enabled = !uiState.isSubmitting,
                isLoading = uiState.isSubmitting,
                onClick = onSubmitSignUp,
                modifier = Modifier.testTag("signup_submit_button")
            )

            OrDividerRow()

            GoogleOutlinePillButton(
                onClick = onContinueWithGoogle,
                enabled = !uiState.isSubmitting && !uiState.isGoogleOAuthInFlight,
                modifier = Modifier.testTag("signup_google_button")
            )

            InlineSwitchFooterText(
                prompt = "Already have an account? ",
                actionText = "Sign in",
                onClick = onSignInClick,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag("signup_switch_to_signin")
            )
        }
    }
}

// =============================================================================
// SCREEN C — EMAIL VERIFICATION / RECOVERY OTP
// =============================================================================
@Composable
private fun OtpStepScreen(
    uiState: OnboardingUiState,
    onBackClick: () -> Unit,
    onDigitChange: (Int, String) -> Unit,
    onClearDigit: (Int) -> Unit,
    onPasteCode: (String) -> Unit,
    onVerifyClick: () -> Unit,
    onResendClick: () -> Unit
) {
    val focusRequesters = remember { List(6) { FocusRequester() } }
    val shakeOffset = rememberShakeOffset(uiState.otpShakeTrigger)

    LaunchedEffect(Unit) {
        val firstEmpty = uiState.otpDigits.indexOfFirst { it.isEmpty() }.let { if (it == -1) 0 else it }
        runCatching { focusRequesters[firstEmpty].requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_otp_screen")
    ) {
        OnboardingTopBar(onBackClick = onBackClick)

        // .head (left-aligned 96dp mail circle matching Screenshot_eefe3e9e.png)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(OnboardingTokens.Card),
                contentAlignment = Alignment.Center
            ) {
                MailEnvelopeIcon(
                    tint = OnboardingTokens.Text,
                    modifier = Modifier.size(38.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            val headingText = if (uiState.otpMode == OtpVerificationMode.RECOVERY) {
                "Enter the\nreset code"
            } else {
                "Check your inbox"
            }

            Text(
                text = headingText,
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )

            Spacer(modifier = Modifier.height(10.dp))

            val subtitleAnnotated = buildAnnotatedString {
                append("We sent a 6-digit code to ")
                withStyle(SpanStyle(color = OnboardingTokens.Text, fontWeight = FontWeight.SemiBold)) {
                    append(uiState.otpMaskedEmail)
                }
                append(". It expires in 10 minutes.")
            }
            Text(
                text = subtitleAnnotated,
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        // .otp 6 boxes
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.roundToInt(), 0) },
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            for (index in 0..5) {
                val digit = uiState.otpDigits.getOrElse(index) { "" }
                OtpDigitCell(
                    digit = digit,
                    focusRequester = focusRequesters[index],
                    onValueChange = { newVal ->
                        val digitsOnly = newVal.filter { it.isDigit() }
                        if (digitsOnly.length > 1) {
                            onPasteCode(digitsOnly)
                            val targetIdx = (digitsOnly.length - 1).coerceIn(0, 5)
                            runCatching { focusRequesters[targetIdx].requestFocus() }
                        } else {
                            onDigitChange(index, digitsOnly)
                            if (digitsOnly.isNotEmpty() && index < 5) {
                                runCatching { focusRequesters[index + 1].requestFocus() }
                            }
                        }
                    },
                    onBackspaceWhenEmpty = {
                        if (index > 0) {
                            onClearDigit(index - 1)
                            runCatching { focusRequesters[index - 1].requestFocus() }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("otp_cell_$index")
                )
            }
        }

        if (!uiState.otpError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = uiState.otpError,
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                color = OnboardingTokens.Red,
                modifier = Modifier
                    .padding(start = 18.dp)
                    .testTag("otp_error_text")
            )
        } else if (!uiState.otpResendNotice.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = uiState.otpResendNotice,
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                color = OnboardingTokens.Green,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val remaining = uiState.otpResendSecondsRemaining
            if (remaining > 0) {
                val formatted = "0:${remaining.toString().padStart(2, '0')}"
                Text(
                    text = buildAnnotatedString {
                        append("Resend code in ")
                        withStyle(SpanStyle(fontFeatureSettings = "tnum")) {
                            append(formatted)
                        }
                    },
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    color = OnboardingTokens.Sub,
                    modifier = Modifier.testTag("otp_resend_countdown")
                )
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onResendClick)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("otp_resend_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Didn’t get it? ",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        color = OnboardingTokens.Sub
                    )
                    Text(
                        text = "Resend code",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        color = OnboardingTokens.Text
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        val verifyLabel = if (uiState.otpMode == OtpVerificationMode.RECOVERY) {
            if (uiState.isSubmitting) "Verifying…" else "Verify code"
        } else {
            if (uiState.isSubmitting) "Verifying…" else "Verify email"
        }

        PrimaryPillButton(
            text = verifyLabel,
            enabled = uiState.isOtpComplete && !uiState.isSubmitting,
            isLoading = uiState.isSubmitting,
            onClick = onVerifyClick,
            modifier = Modifier
                .padding(top = 18.dp)
                .testTag("otp_verify_button")
        )
    }
}

@Composable
private fun OtpDigitCell(
    digit: String,
    focusRequester: FocusRequester,
    onValueChange: (String) -> Unit,
    onBackspaceWhenEmpty: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (isFocused) OnboardingTokens.Card2 else OnboardingTokens.Card)
            .border(
                width = 1.5.dp,
                color = if (isFocused) OnboardingTokens.Text else Color.Transparent,
                shape = RoundedCornerShape(20.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicTextField(
            value = digit,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = OnboardingInterFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = OnboardingTokens.Text,
                textAlign = TextAlign.Center,
                fontFeatureSettings = "tnum"
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Next
            ),
            cursorBrush = SolidColor(OnboardingTokens.Text),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && digit.isEmpty()) {
                        onBackspaceWhenEmpty()
                        true
                    } else {
                        false
                    }
                }
        )
    }
}

// =============================================================================
// SCREEN D — SIGN IN
// =============================================================================
@Composable
private fun SignInStepScreen(
    uiState: OnboardingUiState,
    onBackClick: () -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onForgotPasswordClick: () -> Unit,
    onSubmitSignIn: () -> Unit,
    onResendVerifyFromSignIn: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onCreateAccountClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    val shakeOffset = rememberShakeOffset(uiState.signInShakeTrigger)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_signin_screen")
    ) {
        OnboardingTopBar(onBackClick = onBackClick)

        Column(modifier = Modifier.padding(top = 28.dp, bottom = 26.dp)) {
            Text(
                text = "Welcome back",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Pick up right where you left off.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.roundToInt(), 0) },
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OnboardingPillTextField(
                value = uiState.signInEmail,
                onValueChange = onEmailChange,
                placeholder = "Email address",
                leadingIcon = InputLeadingIconType.MAIL,
                errorMessage = uiState.signInEmailError,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.testTag("signin_email_input")
            )

            OnboardingPillTextField(
                value = uiState.signInPassword,
                onValueChange = onPasswordChange,
                placeholder = "Password",
                leadingIcon = InputLeadingIconType.LOCK,
                errorMessage = uiState.signInPasswordError,
                isPassword = true,
                passwordVisible = uiState.signInPasswordVisible,
                onTogglePasswordVisibility = onTogglePasswordVisibility,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmitSignIn() }),
                modifier = Modifier.testTag("signin_password_input")
            )

            if (uiState.signInUnconfirmedEmailNotice) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(OnboardingTokens.Card)
                        .clickable(onClick = onResendVerifyFromSignIn)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("signin_verify_unconfirmed_button")
                ) {
                    Text(
                        text = "Send 6-digit verification code & verify email →",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OnboardingTokens.Green
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onForgotPasswordClick)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("signin_forgot_password_button")
                ) {
                    Text(
                        text = "Forgot password?",
                        fontFamily = OnboardingInterFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OnboardingTokens.Sub
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryPillButton(
                text = if (uiState.isSubmitting) "Signing in…" else "Sign in",
                enabled = !uiState.isSubmitting,
                isLoading = uiState.isSubmitting,
                onClick = onSubmitSignIn,
                modifier = Modifier.testTag("signin_submit_button")
            )

            OrDividerRow()

            GoogleOutlinePillButton(
                onClick = onContinueWithGoogle,
                enabled = !uiState.isSubmitting && !uiState.isGoogleOAuthInFlight,
                modifier = Modifier.testTag("signin_google_button")
            )

            InlineSwitchFooterText(
                prompt = "New here? ",
                actionText = "Create account",
                onClick = onCreateAccountClick,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag("signin_switch_to_signup")
            )
        }
    }
}

// =============================================================================
// SCREEN E — FORGOT PASSWORD
// =============================================================================
@Composable
private fun ForgotPasswordStepScreen(
    uiState: OnboardingUiState,
    onBackClick: () -> Unit,
    onEmailChange: (String) -> Unit,
    onSubmitForgot: () -> Unit,
    onSignInClick: () -> Unit
) {
    val shakeOffset = rememberShakeOffset(uiState.forgotShakeTrigger)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_forgot_screen")
    ) {
        OnboardingTopBar(onBackClick = onBackClick)

        Column(modifier = Modifier.padding(top = 28.dp, bottom = 26.dp)) {
            Text(
                text = "Forgot your\npassword?",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "No worries. Enter your email and we’ll send you a 6-digit code to reset it.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.roundToInt(), 0) }
        ) {
            OnboardingPillTextField(
                value = uiState.forgotEmail,
                onValueChange = onEmailChange,
                placeholder = "Email address",
                leadingIcon = InputLeadingIconType.MAIL,
                errorMessage = uiState.forgotEmailError,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmitForgot() }),
                modifier = Modifier.testTag("forgot_email_input")
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryPillButton(
                text = if (uiState.isSubmitting) "Sending code…" else "Send reset code",
                enabled = !uiState.isSubmitting,
                isLoading = uiState.isSubmitting,
                onClick = onSubmitForgot,
                modifier = Modifier.testTag("forgot_submit_button")
            )

            InlineSwitchFooterText(
                prompt = "Remembered it? ",
                actionText = "Sign in",
                onClick = onSignInClick,
                modifier = Modifier.testTag("forgot_switch_to_signin")
            )
        }
    }
}

// =============================================================================
// SCREEN F — NEW PASSWORD
// =============================================================================
@Composable
private fun NewPasswordStepScreen(
    uiState: OnboardingUiState,
    onBackClick: () -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onToggleNewPasswordVisibility: () -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onToggleConfirmPasswordVisibility: () -> Unit,
    onSubmitNewPassword: () -> Unit
) {
    val scrollState = rememberScrollState()
    val shakeOffset = rememberShakeOffset(uiState.newPasswordShakeTrigger)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_newpass_screen")
    ) {
        OnboardingTopBar(onBackClick = onBackClick)

        Column(modifier = Modifier.padding(top = 28.dp, bottom = 26.dp)) {
            Text(
                text = "Create a new\npassword",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Make it something you haven’t used before.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.roundToInt(), 0) },
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OnboardingPillTextField(
                value = uiState.newPassword,
                onValueChange = onNewPasswordChange,
                placeholder = "New password",
                leadingIcon = InputLeadingIconType.LOCK,
                errorMessage = uiState.newPasswordError,
                isPassword = true,
                passwordVisible = uiState.newPasswordVisible,
                onTogglePasswordVisibility = onToggleNewPasswordVisibility,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.testTag("newpass_password_input")
            )

            PasswordStrengthAndRulesSection(
                evaluation = uiState.newPasswordEvaluation
            )

            OnboardingPillTextField(
                value = uiState.confirmNewPassword,
                onValueChange = onConfirmPasswordChange,
                placeholder = "Confirm new password",
                leadingIcon = InputLeadingIconType.LOCK,
                errorMessage = uiState.confirmNewPasswordError,
                isPassword = true,
                passwordVisible = uiState.confirmNewPasswordVisible,
                onTogglePasswordVisibility = onToggleConfirmPasswordVisibility,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmitNewPassword() }),
                modifier = Modifier.testTag("newpass_confirm_input")
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        PrimaryPillButton(
            text = if (uiState.isSubmitting) "Updating password…" else "Update password",
            enabled = !uiState.isSubmitting,
            isLoading = uiState.isSubmitting,
            onClick = onSubmitNewPassword,
            modifier = Modifier
                .padding(top = 18.dp)
                .testTag("newpass_submit_button")
        )
    }
}

// =============================================================================
// SCREEN G — PASSWORD UPDATED
// =============================================================================
@Composable
private fun PasswordUpdatedStepScreen(
    onBackToSignInClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_done_screen")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedSuccessCheckRing()

            Text(
                text = "Password updated",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text,
                textAlign = TextAlign.Center
            )

            Text(
                text = "You’re all set. Sign in with your new password to get back to your numbers.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 310.dp)
            )
        }

        PrimaryPillButton(
            text = "Back to sign in",
            onClick = onBackToSignInClick,
            modifier = Modifier
                .padding(top = 18.dp)
                .testTag("done_back_to_signin_button")
        )
    }
}

// =============================================================================
// SCREEN H — USE-CASE SETUP
// =============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UseCaseSetupStepScreen(
    uiState: OnboardingUiState,
    onSkipClick: () -> Unit,
    onToggleCategory: (String) -> Unit,
    onContinueClick: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_setup_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(44.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !uiState.isSubmitting, onClick = onSkipClick)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("setup_skip_button")
            ) {
                Text(
                    text = "Skip",
                    fontFamily = OnboardingInterFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnboardingTokens.Sub
                )
            }
        }

        Column(modifier = Modifier.padding(top = 28.dp, bottom = 26.dp)) {
            Text(
                text = "What will you use\nDexCalc for?",
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Pick any that fit. We’ll put them front and center.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub
            )
        }

        Text(
            text = "Choose all that apply",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = OnboardingTokens.Sub
        )

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SupabaseProfileRepository.CATEGORY_OPTIONS.forEach { option ->
                val isSelected = option.slug in uiState.selectedCategories
                UseCaseCategoryChip(
                    label = option.label,
                    selected = isSelected,
                    onClick = { onToggleCategory(option.slug) },
                    modifier = Modifier.testTag("setup_chip_${option.slug}")
                )
            }
        }

        if (!uiState.setupError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = uiState.setupError,
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                color = OnboardingTokens.Red
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        PrimaryPillButton(
            text = if (uiState.isSubmitting) "Saving setup…" else "Continue",
            enabled = uiState.selectedCategories.isNotEmpty() && !uiState.isSubmitting,
            isLoading = uiState.isSubmitting,
            onClick = onContinueClick,
            modifier = Modifier
                .padding(top = 18.dp)
                .testTag("setup_continue_button")
        )
    }
}

@Composable
private fun UseCaseCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) OnboardingTokens.Text else OnboardingTokens.Card
    val textColor = if (selected) OnboardingTokens.Bg else OnboardingTokens.Text

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (selected) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.21f, size.height * 0.52f)
                    lineTo(size.width * 0.40f, size.height * 0.71f)
                    lineTo(size.width * 0.79f, size.height * 0.29f)
                }
                drawPath(
                    path = path,
                    color = OnboardingTokens.Bg,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = textColor
        )
    }
}

// =============================================================================
// SCREEN I — READY
// =============================================================================
@Composable
private fun ReadyStepScreen(
    headingText: String,
    onOpenDexCalcClick: () -> Unit
) {
    val summaryItems = listOf(
        "Calculators for salary, tax and more",
        "Plans and reminders for what’s due",
        "DexCalc AI to run it all for you"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
            .padding(top = 14.dp, bottom = 18.dp)
            .testTag("onboarding_ready_screen")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedSuccessCheckRing()

            Text(
                text = headingText,
                fontFamily = OnboardingInterFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 35.sp,
                letterSpacing = (-0.96).sp,
                color = OnboardingTokens.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("ready_heading_text")
            )

            Text(
                text = "Your account is ready. Here’s what’s waiting inside.",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = OnboardingTokens.Sub,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 310.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(OnboardingTokens.Card)
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                summaryItems.forEachIndexed { index, text ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * 0.21f, size.height * 0.52f)
                                lineTo(size.width * 0.40f, size.height * 0.71f)
                                lineTo(size.width * 0.79f, size.height * 0.29f)
                            }
                            drawPath(
                                path = path,
                                color = OnboardingTokens.Green,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                        Text(
                            text = text,
                            fontFamily = OnboardingInterFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                            color = OnboardingTokens.Text
                        )
                    }
                    if (index < summaryItems.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = OnboardingTokens.Card2
                        )
                    }
                }
            }
        }

        PrimaryPillButton(
            text = "Open DexCalc",
            onClick = onOpenDexCalcClick,
            modifier = Modifier
                .padding(top = 18.dp)
                .testTag("ready_open_dexcalc_button")
        )
    }
}

// =============================================================================
// REUSABLE ONBOARDING UI PRIMITIVES (1:1 WITH dexcalc_onboarding.html)
// =============================================================================

@Composable
private fun OnboardingTopBar(
    onBackClick: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(OnboardingTokens.Card)
                .clickable(onClick = onBackClick)
                .testTag("onboarding_back_button"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.625f, size.height * 0.75f)
                    lineTo(size.width * 0.375f, size.height * 0.50f)
                    lineTo(size.width * 0.625f, size.height * 0.25f)
                }
                drawPath(
                    path = path,
                    color = OnboardingTokens.Text,
                    style = Stroke(
                        width = 1.9.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
        if (trailingContent != null) {
            trailingContent()
        } else {
            Spacer(modifier = Modifier.size(44.dp))
        }
    }
}

@Composable
private fun OnboardingPillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: InputLeadingIconType,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisibility: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val hasError = !errorMessage.isNullOrBlank()

    val bgColor = if (isFocused) OnboardingTokens.Card2 else OnboardingTokens.Card
    val borderColor = when {
        hasError -> OnboardingTokens.Red
        isFocused -> OnboardingTokens.Card3
        else -> Color.Transparent
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(bgColor)
                .border(
                    width = 1.5.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(30.dp)
                )
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (leadingIcon) {
                InputLeadingIconType.PERSON -> PersonOutlineIcon(
                    tint = OnboardingTokens.Sub,
                    modifier = Modifier.size(20.dp)
                )
                InputLeadingIconType.MAIL -> MailEnvelopeIcon(
                    tint = OnboardingTokens.Sub,
                    modifier = Modifier.size(20.dp)
                )
                InputLeadingIconType.LOCK -> LockOutlineIcon(
                    tint = OnboardingTokens.Sub,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontFamily = OnboardingInterFamily,
                        fontSize = 16.sp,
                        color = OnboardingTokens.Sub
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    interactionSource = interactionSource,
                    textStyle = TextStyle(
                        fontFamily = OnboardingInterFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        color = OnboardingTokens.Text
                    ),
                    visualTransformation = if (isPassword && !passwordVisible) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    cursorBrush = SolidColor(OnboardingTokens.Text),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isPassword && onTogglePasswordVisibility != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePasswordVisibility),
                    contentAlignment = Alignment.Center
                ) {
                    EyeVisibilityIcon(
                        visible = passwordVisible,
                        tint = OnboardingTokens.Sub,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (hasError) {
            Text(
                text = errorMessage.orEmpty(),
                fontFamily = OnboardingInterFamily,
                fontSize = 13.sp,
                color = OnboardingTokens.Red,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp)
            )
        }
    }
}

@Composable
private fun PasswordStrengthAndRulesSection(
    evaluation: PasswordRuleEvaluation
) {
    val activeColor = when (evaluation.score) {
        1 -> OnboardingTokens.Red
        2 -> OnboardingTokens.Amber
        3 -> OnboardingTokens.Green
        else -> OnboardingTokens.Card2
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (seg in 1..3) {
                val segColor = if (evaluation.score >= seg) activeColor else OnboardingTokens.Card2
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(segColor)
                )
            }
        }

        PasswordRuleRow(
            label = "At least 8 characters",
            passed = evaluation.hasMinLength
        )
        PasswordRuleRow(
            label = "One number",
            passed = evaluation.hasDigit
        )
        PasswordRuleRow(
            label = "One uppercase letter",
            passed = evaluation.hasUppercase
        )
    }
}

@Composable
private fun PasswordRuleRow(
    label: String,
    passed: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (passed) OnboardingTokens.Green else Color.Transparent)
                .border(
                    width = 2.dp,
                    color = if (passed) OnboardingTokens.Green else OnboardingTokens.Card3,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (passed) {
                Canvas(modifier = Modifier.size(11.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.21f, size.height * 0.52f)
                        lineTo(size.width * 0.40f, size.height * 0.71f)
                        lineTo(size.width * 0.79f, size.height * 0.29f)
                    }
                    drawPath(
                        path = path,
                        color = OnboardingTokens.Bg,
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
        Text(
            text = label,
            fontFamily = OnboardingInterFamily,
            fontSize = 14.sp,
            color = if (passed) OnboardingTokens.Text else OnboardingTokens.Sub
        )
    }
}

@Composable
private fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(RoundedCornerShape(30.dp))
            .background(OnboardingTokens.Text)
            .then(if (enabled && !isLoading) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = OnboardingTokens.Bg,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = text,
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = OnboardingTokens.Bg
            )
        }
    }
}

@Composable
private fun SecondaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(RoundedCornerShape(30.dp))
            .background(OnboardingTokens.Card2)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = OnboardingInterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = OnboardingTokens.Text
        )
    }
}

@Composable
private fun GoogleOutlinePillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(30.dp))
            .border(
                width = 1.5.dp,
                color = OnboardingTokens.Card3,
                shape = RoundedCornerShape(30.dp)
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GoogleBrandIcon(modifier = Modifier.size(22.dp))
            Text(
                text = "Continue with Google",
                fontFamily = OnboardingInterFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = OnboardingTokens.Text
            )
        }
    }
}

@Composable
private fun OrDividerRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = OnboardingTokens.Card2
        )
        Text(
            text = "or",
            fontFamily = OnboardingInterFamily,
            fontSize = 13.sp,
            color = OnboardingTokens.Sub
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = OnboardingTokens.Card2
        )
    }
}

@Composable
private fun InlineSwitchFooterText(
    prompt: String,
    actionText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = prompt,
            fontFamily = OnboardingInterFamily,
            fontSize = 15.sp,
            color = OnboardingTokens.Sub
        )
        Text(
            text = actionText,
            fontFamily = OnboardingInterFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
            color = OnboardingTokens.Text
        )
    }
}

@Composable
private fun TermsAndPrivacyFooter(
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = OnboardingTokens.Hint)) {
            append("By continuing you agree to our ")
        }
        pushStringAnnotation(tag = "LEGAL", annotation = "terms")
        withStyle(
            SpanStyle(
                color = OnboardingTokens.Hint,
                fontWeight = FontWeight.Medium
            )
        ) {
            append("Terms")
        }
        pop()
        withStyle(SpanStyle(color = OnboardingTokens.Hint)) {
            append(" and ")
        }
        pushStringAnnotation(tag = "LEGAL", annotation = "privacy")
        withStyle(
            SpanStyle(
                color = OnboardingTokens.Hint,
                fontWeight = FontWeight.Medium
            )
        ) {
            append("Privacy Policy")
        }
        pop()
    }

    ClickableText(
        text = annotated,
        style = TextStyle(
            fontFamily = OnboardingInterFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center
        ),
        modifier = modifier.fillMaxWidth(),
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "LEGAL", start = offset, end = offset)
                .firstOrNull()?.let { span ->
                    if (span.item == "terms") onOpenTerms() else onOpenPrivacy()
                }
        }
    )
}

@Composable
private fun AnimatedSuccessCheckRing() {
    val ringSweep = remember { Animatable(0f) }
    val innerScale = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        ringSweep.animateTo(
            targetValue = 360f,
            animationSpec = tween(durationMillis = 900, easing = OnboardingTransitionEasing)
        )
    }
    LaunchedEffect(Unit) {
        delay(500L)
        innerScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    Box(
        modifier = Modifier
            .padding(bottom = 10.dp)
            .size(112.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = OnboardingTokens.Card,
                radius = size.minDimension / 2f
            )
            val strokePx = 4.dp.toPx()
            val inset = 6.dp.toPx()
            drawArc(
                color = OnboardingTokens.Green,
                startAngle = -90f,
                sweepAngle = ringSweep.value,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Box(
            modifier = Modifier
                .size(56.dp)
                .scale(innerScale.value)
                .clip(CircleShape)
                .background(OnboardingTokens.Green),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.21f, size.height * 0.52f)
                    lineTo(size.width * 0.40f, size.height * 0.71f)
                    lineTo(size.width * 0.79f, size.height * 0.29f)
                }
                drawPath(
                    path = path,
                    color = OnboardingTokens.Bg,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@Composable
private fun rememberShakeOffset(trigger: Int): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            anim.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 350
                    (-18f) at 87
                    18f at 262
                    0f at 350
                }
            )
        }
    }
    return anim.value
}

// =============================================================================
// CUSTOM VECTOR CANVAS ICONS MATCHING SVG PATHS IN dexcalc_onboarding.html
// =============================================================================

/** Exact 4-point AI sparkle SVG (`<symbol id="sp">`): M12 2c.6 5.2 4.8 9.4 10 10-5.2.6-9.4 4.8-10 10-.6-5.2-4.8-9.4-10-10 5.2-.6 9.4-4.8 10-10z */
@Composable
private fun AiSparkleIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sx = w / 24f
        val sy = h / 24f
        val path = Path().apply {
            moveTo(12f * sx, 2f * sy)
            cubicTo(12.6f * sx, 7.2f * sy, 16.8f * sx, 11.4f * sy, 22f * sx, 12f * sy)
            cubicTo(16.8f * sx, 12.6f * sy, 12.6f * sx, 16.8f * sy, 12f * sx, 22f * sy)
            cubicTo(11.4f * sx, 16.8f * sy, 7.2f * sx, 12.6f * sy, 2f * sx, 12f * sy)
            cubicTo(7.2f * sx, 11.4f * sy, 11.4f * sx, 7.2f * sy, 12f * sx, 2f * sy)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

/** Exact Person SVG (`<symbol id="us">`) */
@Composable
private fun PersonOutlineIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = Stroke(
            width = 1.9.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        drawCircle(
            color = tint,
            radius = 4f * sx,
            center = Offset(12f * sx, 8f * sy),
            style = stroke
        )
        val bodyPath = Path().apply {
            moveTo(4.5f * sx, 20f * sy)
            cubicTo(4.5f * sx, 15.8f * sy, 7.8f * sx, 13.5f * sy, 12f * sx, 13.5f * sy)
            cubicTo(16.2f * sx, 13.5f * sy, 19.5f * sx, 15.8f * sy, 19.5f * sx, 20f * sy)
        }
        drawPath(bodyPath, color = tint, style = stroke)
    }
}

/** Exact Lock SVG (`<symbol id="lk">`) */
@Composable
private fun LockOutlineIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = Stroke(
            width = 1.9.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(5f * sx, 10.5f * sy),
            size = Size(14f * sx, 10f * sy),
            cornerRadius = CornerRadius(3f * sx, 3f * sy),
            style = stroke
        )
        val shackle = Path().apply {
            moveTo(8f * sx, 10.5f * sy)
            lineTo(8f * sx, 8f * sy)
            cubicTo(8f * sx, 5.8f * sy, 9.8f * sx, 4f * sy, 12f * sx, 4f * sy)
            cubicTo(14.2f * sx, 4f * sy, 16f * sx, 5.8f * sy, 16f * sx, 8f * sy)
            lineTo(16f * sx, 10.5f * sy)
        }
        drawPath(shackle, color = tint, style = stroke)
    }
}

/** Exact Mail Envelope SVG (`<symbol id="ml">`) */
@Composable
private fun MailEnvelopeIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = Stroke(
            width = 1.9.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(3f * sx, 5f * sy),
            size = Size(18f * sx, 14f * sy),
            cornerRadius = CornerRadius(3.5f * sx, 3.5f * sy),
            style = stroke
        )
        val flapPath = Path().apply {
            moveTo(4f * sx, 8f * sy)
            lineTo(12f * sx, 14f * sy)
            lineTo(20f * sx, 8f * sy)
        }
        drawPath(flapPath, color = tint, style = stroke)
    }
}

@Composable
private fun EyeVisibilityIcon(
    visible: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(
            width = 1.9.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val w = size.width
        val h = size.height
        val eyePath = Path().apply {
            moveTo(w * 0.104f, h * 0.50f)
            cubicTo(w * 0.22f, h * 0.25f, w * 0.40f, h * 0.229f, w * 0.50f, h * 0.229f)
            cubicTo(w * 0.60f, h * 0.229f, w * 0.78f, h * 0.25f, w * 0.896f, h * 0.50f)
            cubicTo(w * 0.78f, h * 0.75f, w * 0.60f, h * 0.771f, w * 0.50f, h * 0.771f)
            cubicTo(w * 0.40f, h * 0.771f, w * 0.22f, h * 0.75f, w * 0.104f, h * 0.50f)
            close()
        }
        drawPath(eyePath, color = tint, style = stroke)
        drawCircle(
            color = tint,
            radius = w * 0.125f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = stroke
        )
        if (visible) {
            drawLine(
                color = tint,
                start = Offset(w * 0.16f, h * 0.84f),
                end = Offset(w * 0.84f, h * 0.16f),
                strokeWidth = 1.9.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun GoogleBrandIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.19f
        val inset = strokeWidth / 2f
        val arcSize = Size(w - strokeWidth, h - strokeWidth)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 145f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -12f,
            sweepAngle = 58f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(w * 0.50f, h * 0.50f),
            end = Offset(w * 0.92f, h * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

private fun openExternalLegalUrl(context: Context, url: String) {
    try {
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        customTabsIntent.launchUrl(context, Uri.parse(url))
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(context, "Open in browser: $url", Toast.LENGTH_SHORT).show()
        }
    }
}
