package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.model.AgentAccountProfile
import com.example.ui.components.DexTopFadeScrim
import com.example.ui.navigation.NavRoutes
import kotlinx.coroutines.delay

@Composable
fun MoreScreen(
    onNavigateTo: (String) -> Unit,
    agentSessionState: AgentAuthSessionState = AgentAuthSessionState.Unauthenticated,
    accountProfile: AgentAccountProfile? = null,
    onSignOutSession: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()

    val appVersion = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "25.0"
        } catch (_: Exception) {
            "25.0"
        }
    }

    var showSignInPromptSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val isAuthenticated = agentSessionState is AgentAuthSessionState.AuthenticatedUser

    val accountCardTitle = when (agentSessionState) {
        is AgentAuthSessionState.AuthenticatedUser -> "Profile"
        is AgentAuthSessionState.Expired -> "Profile"
        is AgentAuthSessionState.GuestSession -> "Profile"
        is AgentAuthSessionState.Unauthenticated -> "Profile"
    }

    val accountCardSubtitle = when (val session = agentSessionState) {
        is AgentAuthSessionState.AuthenticatedUser -> {
            accountProfile?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: session.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: accountProfile?.email?.trim()?.takeIf { it.isNotEmpty() }
                ?: session.email?.trim()?.takeIf { it.isNotEmpty() }
                ?: session.userId
        }
        is AgentAuthSessionState.Expired ->
            "Session expired · Tap to sign in"
        is AgentAuthSessionState.GuestSession ->
            "Guest session · Tap to sign in"
        is AgentAuthSessionState.Unauthenticated ->
            "Sign in to personalize DexCalc AI"
    }

    val resolvedAvatarUrl = if (isAuthenticated) {
        accountProfile?.effectiveAvatarUrl
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("more_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
                .verticalScroll(rememberScrollState())
                .padding(
                    top = statusTopPadding + 22.dp,
                    start = 20.dp,
                    end = 20.dp,
                    bottom = 44.dp
                )
        ) {
            // A. Header
            HtmlStaggeredBlock(delayMillis = 0) {
                HtmlPageHeading(
                    title = "More",
                    subtitle = "History, resources and support.",
                    palette = palette
                )
            }

            // B. Quick-access tiles (.tiles)
            HtmlStaggeredBlock(delayMillis = 80) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HtmlQuickTile(
                        icon = HtmlIconName.BOOKMARK,
                        title = "My Calculations",
                        palette = palette,
                        testTag = "more_tile_my_calculations",
                        onClick = { onNavigateTo(NavRoutes.MY_CALCULATIONS) },
                        modifier = Modifier.weight(1f)
                    )
                    HtmlQuickTile(
                        icon = HtmlIconName.HISTORY,
                        title = "History",
                        palette = palette,
                        testTag = "more_tile_history",
                        onClick = { onNavigateTo(NavRoutes.HISTORY) },
                        modifier = Modifier.weight(1f)
                    )
                    HtmlQuickTile(
                        icon = HtmlIconName.BOOK,
                        title = "Learn",
                        palette = palette,
                        testTag = "more_tile_learn",
                        onClick = { onNavigateTo(NavRoutes.LEARN) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // C. Account section (.card.acct -> .row.prow)
            HtmlStaggeredBlock(delayMillis = 160) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Account", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        val interactionSource = remember { MutableInteractionSource() }
                        val isPressed by interactionSource.collectIsPressedAsState()
                        val rowBg = if (isPressed) palette.s2 else Color.Transparent

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .background(rowBg)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = {
                                        if (isAuthenticated) {
                                            onNavigateTo(NavRoutes.ACCOUNT)
                                        } else {
                                            showSignInPromptSheet = true
                                        }
                                    }
                                )
                                .testTag("more_item_account")
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HtmlProfileAvatar(
                                avatarUrl = resolvedAvatarUrl,
                                palette = palette,
                                size = 44.dp,
                                iconSize = 20.dp,
                                contentDescription = "Account profile avatar",
                                testTag = "more_account_avatar"
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = accountCardTitle,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.16).sp,
                                        color = palette.tx
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = accountCardSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        fontFamily = MoreSettingsInterFont,
                                        fontSize = 13.sp,
                                        lineHeight = 18.2.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = palette.mu
                                    )
                                )
                            }

                            HtmlIcon(
                                name = HtmlIconName.CHEV,
                                tint = palette.chevron,
                                size = 18.dp
                            )
                        }
                    }
                }
            }

            // D. App section
            HtmlStaggeredBlock(delayMillis = 240) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "App", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        HtmlCardRow(
                            title = "Settings",
                            subtitle = "Currency, tax country, language and display",
                            icon = HtmlIconName.SLIDERS,
                            palette = palette,
                            showChevron = true,
                            testTag = "more_item_settings",
                            onClick = { onNavigateTo(NavRoutes.SETTINGS) }
                        )
                    }
                }
            }

            // E. Support section
            HtmlStaggeredBlock(delayMillis = 320) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Support", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        HtmlCardRow(
                            title = "Help Center",
                            subtitle = "Guides, FAQs and walkthroughs",
                            icon = HtmlIconName.HELP,
                            palette = palette,
                            showChevron = true,
                            showTopDivider = false,
                            testTag = "more_item_help_center",
                            onClick = { onNavigateTo(NavRoutes.HELP_CENTER) }
                        )
                        HtmlCardRow(
                            title = "Send Feedback",
                            subtitle = "Report an issue or share a thought",
                            icon = HtmlIconName.MSG,
                            palette = palette,
                            showChevron = true,
                            showTopDivider = true,
                            testTag = "more_item_feedback",
                            onClick = { onNavigateTo(NavRoutes.FEEDBACK) }
                        )
                        HtmlCardRow(
                            title = "Request a Calculator",
                            subtitle = "Suggest a new tool for DexCalc",
                            icon = HtmlIconName.PLUS,
                            palette = palette,
                            showChevron = true,
                            showTopDivider = true,
                            testTag = "more_item_calculator_request",
                            onClick = { onNavigateTo(NavRoutes.CALCULATOR_REQUEST) }
                        )
                    }
                }
            }

            // F. Footer (.foot)
            Text(
                text = "DexCalc $appVersion · Dex Labs",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 26.dp)
                    .testTag("more_footer_version"),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.footerText
                )
            )
        }

        // Top fading scrim so scrolled content fades smoothly beneath the status bar
        DexTopFadeScrim(
            backgroundColor = palette.bg,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Sign-in prompt sheet when unauthenticated or session expired
        HtmlFloatingBottomSheet(
            visible = showSignInPromptSheet,
            palette = palette,
            onDismiss = { showSignInPromptSheet = false }
        ) {
            val isExpired = agentSessionState is AgentAuthSessionState.Expired
            HtmlSheetHeader(
                title = if (isExpired) "Session expired" else "DexCalc Account",
                subtitle = if (isExpired) {
                    "Your DexCalc AI session has expired. Sign in again to restore AI access."
                } else {
                    "Sign in or create an account to personalize your profile and use DexCalc AI. Offline financial calculators remain available anytime."
                },
                palette = palette
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HtmlActionButton(
                    text = "Cancel",
                    variant = HtmlButtonVariant.SECONDARY,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    testTag = "more_account_cancel_btn",
                    onClick = { showSignInPromptSheet = false }
                )
                HtmlActionButton(
                    text = "Sign in",
                    variant = HtmlButtonVariant.PRIMARY,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    testTag = "more_account_sign_in_btn",
                    onClick = {
                        showSignInPromptSheet = false
                        onNavigateTo(NavRoutes.ONBOARDING)
                    }
                )
            }
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}
