package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.auth.AgentAuthSessionState
import com.example.ui.components.DexTopFadeScrim
import com.example.ui.navigation.NavRoutes
import kotlinx.coroutines.delay

@Composable
fun MoreScreen(
    onNavigateTo: (String) -> Unit,
    agentSessionState: AgentAuthSessionState = AgentAuthSessionState.Unauthenticated,
    onSignOutSession: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()

    val appVersion = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "24.0"
        } catch (_: Exception) {
            "24.0"
        }
    }

    var showAccountSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val accountTitle = when (agentSessionState) {
        is AgentAuthSessionState.AuthenticatedUser ->
            agentSessionState.email?.takeIf { it.isNotBlank() }
                ?: agentSessionState.displayName?.takeIf { it.isNotBlank() }
                ?: agentSessionState.userId
        is AgentAuthSessionState.Expired ->
            agentSessionState.previousUserId?.takeIf { it.isNotBlank() } ?: "DexCalc Account"
        is AgentAuthSessionState.GuestSession ->
            "DexCalc Guest"
        is AgentAuthSessionState.Unauthenticated ->
            "Sign in to DexCalc"
    }

    val accountSubtitle = when (agentSessionState) {
        is AgentAuthSessionState.AuthenticatedUser -> "DexCalc AI · Connected"
        is AgentAuthSessionState.Expired -> "DexCalc AI · Session expired"
        is AgentAuthSessionState.GuestSession -> "DexCalc AI · Guest session"
        is AgentAuthSessionState.Unauthenticated -> "Connect your account for DexCalc AI"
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

            // C. Account section (.card.acct)
            HtmlStaggeredBlock(delayMillis = 160) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HtmlSectionLabel(text = "Account", palette = palette)
                    HtmlGroupedCard(palette = palette) {
                        HtmlCardRow(
                            title = accountTitle,
                            subtitle = accountSubtitle,
                            icon = HtmlIconName.SPARK,
                            iconTint = palette.tx,
                            iconBackground = palette.s2,
                            palette = palette,
                            showChevron = true,
                            testTag = "more_item_account",
                            trailingContent = {
                                when (agentSessionState) {
                                    is AgentAuthSessionState.AuthenticatedUser -> {
                                        HtmlActiveIndicator(
                                            text = "Active",
                                            dotColor = palette.green
                                        )
                                    }
                                    is AgentAuthSessionState.Expired -> {
                                        HtmlActiveIndicator(
                                            text = "Expired",
                                            dotColor = palette.amber
                                        )
                                    }
                                    is AgentAuthSessionState.GuestSession -> {
                                        HtmlActiveIndicator(
                                            text = "Guest",
                                            dotColor = palette.mu
                                        )
                                    }
                                    is AgentAuthSessionState.Unauthenticated -> {
                                        Text(
                                            text = "Sign in",
                                            style = TextStyle(
                                                fontFamily = MoreSettingsInterFont,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Normal,
                                                color = palette.mu
                                            )
                                        )
                                    }
                                }
                            },
                            onClick = {
                                showAccountSheet = true
                            }
                        )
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

        // Native HTML-styled Account Management Bottom Sheet
        HtmlFloatingBottomSheet(
            visible = showAccountSheet,
            palette = palette,
            onDismiss = { showAccountSheet = false }
        ) {
            when (val session = agentSessionState) {
                is AgentAuthSessionState.AuthenticatedUser -> {
                    HtmlSheetHeader(
                        title = session.email?.takeIf { it.isNotBlank() } ?: "DexCalc Account",
                        subtitle = "DexCalc AI is connected and active on this device.",
                        palette = palette
                    )
                    HtmlSheetOptionRow(
                        title = "Open DexCalc AI",
                        subtitle = "Continue your AI conversations",
                        selected = true,
                        palette = palette,
                        testTag = "more_account_open_ai",
                        onClick = {
                            showAccountSheet = false
                            onNavigateTo(NavRoutes.AI_AGENT)
                        }
                    )
                    HtmlSheetOptionRow(
                        title = "Settings",
                        subtitle = "Appearance, calculation and privacy",
                        palette = palette,
                        testTag = "more_account_open_settings",
                        onClick = {
                            showAccountSheet = false
                            onNavigateTo(NavRoutes.SETTINGS)
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HtmlActionButton(
                            text = "Close",
                            variant = HtmlButtonVariant.SECONDARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "more_account_close_btn",
                            onClick = { showAccountSheet = false }
                        )
                        if (onSignOutSession != null) {
                            HtmlActionButton(
                                text = "Sign out",
                                variant = HtmlButtonVariant.DANGER,
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                testTag = "more_account_sign_out_btn",
                                onClick = {
                                    showAccountSheet = false
                                    onSignOutSession()
                                    toastMessage = "Signed out of DexCalc AI"
                                }
                            )
                        }
                    }
                }
                else -> {
                    val isExpired = session is AgentAuthSessionState.Expired
                    HtmlSheetHeader(
                        title = if (isExpired) "Session expired" else "DexCalc Account",
                        subtitle = if (isExpired) {
                            "Your DexCalc AI session has expired. Sign in again to restore AI access."
                        } else {
                            "Sign in or create an account to use DexCalc AI assistant. Offline financial calculators remain available anytime."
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
                            onClick = { showAccountSheet = false }
                        )
                        HtmlActionButton(
                            text = "Sign in",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "more_account_sign_in_btn",
                            onClick = {
                                showAccountSheet = false
                                onNavigateTo(NavRoutes.ONBOARDING)
                            }
                        )
                    }
                }
            }
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}
