package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.model.AgentAccountProfile
import com.example.agent.model.AgentMemoryExportData
import com.example.agent.model.AgentMemoryItem
import com.example.agent.model.AgentMemorySettings
import com.example.agent.model.AgentMemorySummary
import com.example.agent.repository.readAndValidateAvatarUri
import com.example.telemetry.DexAnalytics
import com.example.ui.components.DexFadingTopBar
import com.example.ui.components.rememberDexFadingTopBarContentOffset
import com.example.ui.navigation.NavRoutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ACCOUNT_URL_PRIVACY_POLICY = "https://dex-calc.vercel.app/app/privacy"
private const val ACCOUNT_URL_TERMS_OF_SERVICE = "https://dex-calc.vercel.app/app/terms"

enum class AccountSubpage {
    PROFILE_MAIN,
    AI_SUMMARY,
    SAVED_MEMORIES,
    DATA_CONTROLS
}

private sealed interface AccountSheetType {
    data object EditDisplayName : AccountSheetType
    data object EditPreferredName : AccountSheetType
    data object AvatarOptions : AccountSheetType
    data object SignOutConfirm : AccountSheetType
    data object DeleteAccountConfirm : AccountSheetType
    data class ExternalLinkConfirm(
        val label: String,
        val url: String
    ) : AccountSheetType
}

/**
 * Nested Account and Personalization screen (`NavRoutes.ACCOUNT`) matching the visual hierarchy,
 * layout, spacing, profile presentation, cards, section groupings, and transitions of
 * `DexCalc · More and Settings (1).html` while connecting to the live `/api/v1/agent/memory` backend.
 */
@Composable
fun AccountProfileScreen(
    agentSessionState: AgentAuthSessionState,
    accountProfile: AgentAccountProfile?,
    isLoadingProfile: Boolean = false,
    isUploadingAvatar: Boolean = false,
    memorySettings: AgentMemorySettings? = null,
    isLoadingMemorySettings: Boolean = false,
    memorySettingsError: String? = null,
    memorySummary: AgentMemorySummary? = null,
    isLoadingMemorySummary: Boolean = false,
    memorySummaryError: String? = null,
    savedMemories: List<AgentMemoryItem> = emptyList(),
    isLoadingSavedMemories: Boolean = false,
    savedMemoriesError: String? = null,
    initialSubpage: AccountSubpage = AccountSubpage.PROFILE_MAIN,
    onRefreshProfile: () -> Unit = {},
    onUpdateDisplayName: (String, (Result<AgentAccountProfile>) -> Unit) -> Unit = { _, _ -> },
    onUpdatePreferredName: (String, (Result<AgentAccountProfile>) -> Unit) -> Unit = { _, _ -> },
    onUploadAvatar: (ByteArray, String, (Result<AgentAccountProfile>) -> Unit) -> Unit = { _, _, _ -> },
    onRemoveCustomAvatar: ((Result<AgentAccountProfile>) -> Unit) -> Unit = {},
    onLoadMemorySettings: () -> Unit = {},
    onSetMemoryEnabled: (Boolean, Boolean?, (Result<AgentMemorySettings>) -> Unit) -> Unit = { _, _, _ -> },
    onSetMemoryIncognito: (Boolean, (Result<AgentMemorySettings>) -> Unit) -> Unit = { _, _ -> },
    onLoadMemorySummary: (Boolean) -> Unit = {},
    onLoadSavedMemories: (String?) -> Unit = {},
    onSaveMemoryItem: (String, String?, (Result<AgentMemoryItem>) -> Unit) -> Unit = { _, _, _ -> },
    onUpdateMemoryItem: (String, String, String?, (Result<AgentMemoryItem>) -> Unit) -> Unit = { _, _, _, _ -> },
    onDeleteMemoryItem: (String, (Result<Boolean>) -> Unit) -> Unit = { _, _ -> },
    onDeleteAllMemories: ((Result<Boolean>) -> Unit) -> Unit = {},
    onExportMemories: ((Result<AgentMemoryExportData>) -> Unit) -> Unit = {},
    onSignOutConfirmed: () -> Unit = {},
    onDeleteAccountConfirmed: (String, (Result<Boolean>) -> Unit) -> Unit = { _, _ -> },
    onNavigateTo: (String) -> Unit = {},
    onBackClick: () -> Unit = {}
) {
    var currentSubpage by remember(initialSubpage) { mutableStateOf(initialSubpage) }

    LaunchedEffect(Unit) {
        onRefreshProfile()
    }

    when (currentSubpage) {
        AccountSubpage.AI_SUMMARY -> {
            AccountAiSummarySubscreen(
                summary = memorySummary,
                isLoading = isLoadingMemorySummary,
                errorMessage = memorySummaryError,
                palette = rememberMoreSettingsPalette(),
                onRefreshSummary = onLoadMemorySummary,
                onOpenSavedMemories = { currentSubpage = AccountSubpage.SAVED_MEMORIES },
                onOpenDataControls = { currentSubpage = AccountSubpage.DATA_CONTROLS },
                onBackClick = {
                    if (initialSubpage == AccountSubpage.AI_SUMMARY) {
                        onBackClick()
                    } else {
                        currentSubpage = AccountSubpage.PROFILE_MAIN
                    }
                }
            )
            return
        }

        AccountSubpage.SAVED_MEMORIES -> {
            AccountSavedMemoriesSubscreen(
                memories = savedMemories,
                isLoading = isLoadingSavedMemories,
                errorMessage = savedMemoriesError,
                palette = rememberMoreSettingsPalette(),
                onLoadMemories = onLoadSavedMemories,
                onSaveMemory = onSaveMemoryItem,
                onUpdateMemory = onUpdateMemoryItem,
                onDeleteMemory = onDeleteMemoryItem,
                onBackClick = {
                    if (initialSubpage == AccountSubpage.SAVED_MEMORIES) {
                        onBackClick()
                    } else {
                        currentSubpage = AccountSubpage.PROFILE_MAIN
                    }
                }
            )
            return
        }

        AccountSubpage.DATA_CONTROLS -> {
            AccountDataControlsSubscreen(
                memorySettings = memorySettings,
                isLoadingSettings = isLoadingMemorySettings,
                settingsErrorMessage = memorySettingsError,
                palette = rememberMoreSettingsPalette(),
                onLoadSettings = onLoadMemorySettings,
                onSetMemoryEnabled = onSetMemoryEnabled,
                onSetMemoryIncognito = onSetMemoryIncognito,
                onExportMemories = onExportMemories,
                onDeleteAllMemories = onDeleteAllMemories,
                onOpenSavedMemories = { currentSubpage = AccountSubpage.SAVED_MEMORIES },
                onOpenAiSummary = { currentSubpage = AccountSubpage.AI_SUMMARY },
                onBackClick = {
                    if (initialSubpage == AccountSubpage.DATA_CONTROLS) {
                        onBackClick()
                    } else {
                        currentSubpage = AccountSubpage.PROFILE_MAIN
                    }
                }
            )
            return
        }

        AccountSubpage.PROFILE_MAIN -> Unit
    }

    BackHandler { onBackClick() }

    val context = LocalContext.current
    val palette = rememberMoreSettingsPalette()
    val coroutineScope = rememberCoroutineScope()

    val authenticatedSession = agentSessionState as? AgentAuthSessionState.AuthenticatedUser

    val effectiveEmail = remember(accountProfile, authenticatedSession) {
        accountProfile?.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: authenticatedSession?.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }

    val effectiveDisplayName = remember(accountProfile, authenticatedSession) {
        if (accountProfile != null) {
            accountProfile.displayName.trim()
        } else {
            authenticatedSession?.displayName?.trim().orEmpty()
        }
    }

    val effectivePreferredName = remember(accountProfile) {
        accountProfile?.preferredName?.trim().orEmpty()
    }

    // The name given at sign-up is the default; the user only types something here to override it.
    val suggestedPreferredName = remember(effectiveDisplayName) {
        effectiveDisplayName.trim().substringBefore(' ').takeIf { it.isNotBlank() && !it.contains('@') }.orEmpty()
    }
    val shownPreferredName = effectivePreferredName.ifBlank { suggestedPreferredName }

    val effectiveSignInMethodLabel = remember(accountProfile) {
        accountProfile?.signInMethodDisplayLabel ?: "Email and password"
    }

    val effectiveAvatarUrl = remember(accountProfile) {
        accountProfile?.effectiveAvatarUrl
    }

    val hasCustomAvatar = remember(accountProfile) {
        accountProfile?.hasCustomAvatar == true
    }

    val isGoogleAccount = remember(accountProfile) {
        accountProfile?.isGoogleAccount == true
    }

    var activeSheet by remember { mutableStateOf<AccountSheetType?>(null) }
    var draftDisplayName by remember { mutableStateOf("") }
    var draftPreferredName by remember { mutableStateOf("") }
    var draftConfirmDeleteEmail by remember { mutableStateOf("") }
    var isSavingSheetAction by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    // Zero-permission Android system Photo Picker for custom profile picture upload
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val validated = readAndValidateAvatarUri(context, uri)
                validated.onSuccess { payload ->
                    toastMessage = "Uploading profile photo…"
                    onUploadAvatar(payload.bytes, payload.contentType) { result ->
                        result.onSuccess {
                            toastMessage = "Profile photo updated"
                        }.onFailure { err ->
                            toastMessage = err.message ?: "Couldn’t upload profile photo"
                        }
                    }
                }.onFailure { err ->
                    toastMessage = err.message ?: "Please choose a valid JPEG, PNG, or WebP photo under 5 MB"
                }
            }
        }
    }

    val contentTopOffset = rememberDexFadingTopBarContentOffset(hasTopBarControls = true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("account_profile_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 430.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = contentTopOffset,
                        start = 20.dp,
                        end = 20.dp,
                        bottom = 52.dp
                    )
            ) {
                // A. Profile Header (.ph)
                HtmlStaggeredBlock(delayMillis = 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Avatar wrapper (.avw) with double ring border and camera badge (.cam)
                        Box(
                            modifier = Modifier
                                .size(114.dp)
                                .clip(CircleShape)
                                .background(palette.s3)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(palette.bg)
                                .padding(3.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        activeSheet = AccountSheetType.AvatarOptions
                                    }
                                )
                                .testTag("account_avatar_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            HtmlProfileAvatar(
                                avatarUrl = effectiveAvatarUrl,
                                palette = palette,
                                size = 104.dp,
                                iconSize = 46.dp,
                                contentDescription = "Change profile photo",
                                testTag = "account_profile_avatar"
                            )

                            if (isUploadingAvatar) {
                                Box(
                                    modifier = Modifier
                                        .size(104.dp)
                                        .clip(CircleShape)
                                        .background(palette.bg.copy(alpha = 0.65f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = palette.tx,
                                        strokeWidth = 2.5.dp
                                    )
                                }
                            }

                            // Camera badge (.cam: 36x36, right -4px, bottom -4px, bg s3, 3dp bg border)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 2.dp, y = 2.dp)
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.s3)
                                    .border(3.dp, palette.bg, CircleShape)
                                    .testTag("account_avatar_camera_badge"),
                                contentAlignment = Alignment.Center
                            ) {
                                HtmlIcon(
                                    name = HtmlIconName.CAM,
                                    tint = palette.tx,
                                    size = 16.dp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        // Display name (.pn or .pn.dim)
                        val hasName = effectiveDisplayName.isNotBlank()
                        Text(
                            text = if (hasName) effectiveDisplayName else "Add your name",
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        draftDisplayName = effectiveDisplayName
                                        activeSheet = AccountSheetType.EditDisplayName
                                    }
                                )
                                .testTag("account_header_display_name"),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.52).sp,
                                color = if (hasName) palette.tx else palette.mu
                            )
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // Email (.pe)
                        Text(
                            text = effectiveEmail.ifBlank { "Signed in to DexCalc" },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("account_header_email"),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                    }
                }

                // B. Account Section
                HtmlSectionLabel(text = "Account", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Email",
                        icon = HtmlIconName.MAIL,
                        trailingValue = effectiveEmail.ifBlank { "—" },
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "account_row_email"
                    )
                    HtmlCardRow(
                        title = "Name",
                        icon = HtmlIconName.USER,
                        trailingValue = effectiveDisplayName.ifBlank { "Add name" },
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_name",
                        onClick = {
                            draftDisplayName = effectiveDisplayName
                            activeSheet = AccountSheetType.EditDisplayName
                        }
                    )
                    HtmlCardRow(
                        title = "Sign-in method",
                        icon = HtmlIconName.LOCK,
                        trailingValue = effectiveSignInMethodLabel,
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_signin_method"
                    )
                }

                // C. Plan Section (.pro + Free plan card)
                HtmlSectionLabel(text = "Plan", palette = palette)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(palette.proCardBg)
                        .padding(20.dp)
                        .testTag("account_pro_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "DexCalc Pro",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                                color = palette.proCardText
                            )
                        )
                        HtmlPillBadge(
                            text = "Early access",
                            backgroundColor = palette.proPillBg,
                            textColor = palette.proPillText
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Go ad-free, export reports and compare scenarios.",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            color = palette.proCardSubtext
                        )
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    HtmlActionButton(
                        text = "Upgrade to Pro · Early Access",
                        variant = HtmlButtonVariant.DARK,
                        palette = palette,
                        testTag = "account_pro_upgrade_button",
                        onClick = {
                            DexAnalytics.logEvent("pro_early_access_clicked")
                            toastMessage = "Pro is coming soon. We’ll let you know."
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Current plan",
                        icon = HtmlIconName.BOX,
                        trailingValue = "Free",
                        trailingValueColor = palette.tx,
                        showChevron = false,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "account_row_current_plan"
                    )
                    HtmlCardRow(
                        title = "Manage subscription",
                        icon = HtmlIconName.SLIDERS,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_manage_subscription",
                        onClick = {
                            toastMessage = "Opens subscription settings"
                        }
                    )
                    HtmlCardRow(
                        title = "Restore purchases",
                        icon = HtmlIconName.UNDO,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_restore_purchases",
                        onClick = {
                            toastMessage = "Checking your purchases"
                        }
                    )
                }

                // D. DexCalc AI Section
                HtmlSectionLabel(text = "DexCalc AI", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "DexCalc AI",
                        subtitle = if (authenticatedSession != null) "Connected on this device" else "Sign in required",
                        icon = HtmlIconName.SPARK,
                        showChevron = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "account_row_dexcalc_ai",
                        onClick = {
                            onNavigateTo(NavRoutes.AI_AGENT)
                        }
                    )
                    HtmlCardRow(
                        title = "What should DexCalc call you?",
                        subtitle = if (effectivePreferredName.isBlank() && suggestedPreferredName.isNotBlank()) {
                            "From your sign-up · tap to change"
                        } else {
                            "Preferred name used by DexCalc AI"
                        },
                        icon = HtmlIconName.USER,
                        trailingValue = shownPreferredName.ifBlank { "Add name" },
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_preferred_name",
                        onClick = {
                            draftPreferredName = shownPreferredName
                            activeSheet = AccountSheetType.EditPreferredName
                        }
                    )
                    HtmlCardRow(
                        title = "What DexCalc knows about you",
                        subtitle = "AI summary of your saved context",
                        icon = HtmlIconName.BULB,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_ai_summary",
                        onClick = {
                            currentSubpage = AccountSubpage.AI_SUMMARY
                        }
                    )
                    HtmlCardRow(
                        title = "Saved memories",
                        subtitle = "View, search, add, edit or delete memories",
                        icon = HtmlIconName.BOOKMARK,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_saved_memories",
                        onClick = {
                            currentSubpage = AccountSubpage.SAVED_MEMORIES
                        }
                    )
                    HtmlCardRow(
                        title = "Data controls",
                        subtitle = "Memory status, consent, export and deletion",
                        icon = HtmlIconName.DB,
                        showChevron = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_data_controls",
                        onClick = {
                            currentSubpage = AccountSubpage.DATA_CONTROLS
                        }
                    )
                }

                // E. App Section
                HtmlSectionLabel(text = "App", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Settings",
                        subtitle = "Appearance, calculation and privacy",
                        icon = HtmlIconName.SLIDERS,
                        showChevron = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "account_row_settings",
                        onClick = {
                            onNavigateTo(NavRoutes.SETTINGS)
                        }
                    )
                }

                // F. Support and legal Section
                HtmlSectionLabel(text = "Support and legal", palette = palette)
                HtmlGroupedCard(palette = palette) {
                    HtmlCardRow(
                        title = "Frequently asked questions",
                        icon = HtmlIconName.HELP,
                        showExternalIcon = true,
                        showTopDivider = false,
                        palette = palette,
                        testTag = "account_row_faq",
                        onClick = {
                            onNavigateTo(NavRoutes.HELP_CENTER)
                        }
                    )
                    HtmlCardRow(
                        title = "Give feedback",
                        icon = HtmlIconName.MSG,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_feedback",
                        onClick = {
                            onNavigateTo(NavRoutes.FEEDBACK)
                        }
                    )
                    HtmlCardRow(
                        title = "Terms of Service",
                        icon = HtmlIconName.FILE,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_terms",
                        onClick = {
                            activeSheet = AccountSheetType.ExternalLinkConfirm(
                                label = "Terms of Service",
                                url = ACCOUNT_URL_TERMS_OF_SERVICE
                            )
                        }
                    )
                    HtmlCardRow(
                        title = "Privacy Policy",
                        icon = HtmlIconName.SHIELD,
                        showExternalIcon = true,
                        showTopDivider = true,
                        palette = palette,
                        testTag = "account_row_privacy",
                        onClick = {
                            activeSheet = AccountSheetType.ExternalLinkConfirm(
                                label = "Privacy Policy",
                                url = ACCOUNT_URL_PRIVACY_POLICY
                            )
                        }
                    )
                }

                // G. Account Actions: Sign out (.btn) & Delete account (.del)
                Spacer(modifier = Modifier.height(26.dp))

                val signOutInteraction = remember { MutableInteractionSource() }
                val signOutPressed by signOutInteraction.collectIsPressedAsState()
                val signOutScale by animateFloatAsState(
                    targetValue = if (signOutPressed) 0.96f else 1f,
                    animationSpec = tween(durationMillis = 120),
                    label = "signOutBtnScale"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .graphicsLayer {
                            scaleX = signOutScale
                            scaleY = signOutScale
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.s3)
                        .clickable(
                            interactionSource = signOutInteraction,
                            indication = null,
                            onClick = {
                                activeSheet = AccountSheetType.SignOutConfirm
                            }
                        )
                        .testTag("account_sign_out_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.OUT,
                        tint = palette.tx,
                        size = 20.dp
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text(
                        text = "Sign out",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tx
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                draftConfirmDeleteEmail = ""
                                activeSheet = AccountSheetType.DeleteAccountConfirm
                            }
                        )
                        .padding(top = 20.dp, bottom = 8.dp)
                        .testTag("account_delete_account_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Delete account",
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.red
                        )
                    )
                }
            }

            // Fading Top Bar (.top)
            DexFadingTopBar(
                backgroundColor = palette.bg,
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    HtmlCircleIconButton(
                        icon = HtmlIconName.BACK,
                        palette = palette,
                        contentDescription = "Back",
                        testTag = "account_back_button",
                        onClick = onBackClick
                    )
                }
            )
        }

        // Bottom Sheet Overlays (.scrim + .sheet)
        val sheetSnapshot = activeSheet
        HtmlFloatingBottomSheet(
            visible = sheetSnapshot != null,
            palette = palette,
            onDismiss = { if (!isSavingSheetAction) activeSheet = null }
        ) {
            when (val current = sheetSnapshot) {
                is AccountSheetType.EditDisplayName -> {
                    HtmlSheetHeader(
                        title = "Name",
                        subtitle = "This is how your name appears in DexCalc.",
                        palette = palette
                    )
                    AccountSheetTextInput(
                        value = draftDisplayName,
                        onValueChange = { draftDisplayName = it.take(80) },
                        placeholder = "Your name",
                        palette = palette,
                        testTag = "edit_display_name_input"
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
                            testTag = "cancel_display_name_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isSavingSheetAction) "Saving…" else "Save",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "save_display_name_button",
                            onClick = {
                                val trimmed = draftDisplayName.trim()
                                if (trimmed.isEmpty()) {
                                    toastMessage = "Enter a name"
                                } else if (!isSavingSheetAction) {
                                    isSavingSheetAction = true
                                    onUpdateDisplayName(trimmed) { res ->
                                        isSavingSheetAction = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "Name updated"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t update name"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is AccountSheetType.EditPreferredName -> {
                    HtmlSheetHeader(
                        title = "What should DexCalc call you?",
                        subtitle = "DexCalc AI will use this preferred name when addressing you in conversations.",
                        palette = palette
                    )
                    AccountSheetTextInput(
                        value = draftPreferredName,
                        onValueChange = { draftPreferredName = it.take(80) },
                        placeholder = effectiveDisplayName.ifBlank { "Preferred name or nickname" },
                        palette = palette,
                        testTag = "edit_preferred_name_input"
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
                            testTag = "cancel_preferred_name_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isSavingSheetAction) "Saving…" else "Save",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "save_preferred_name_button",
                            onClick = {
                                if (!isSavingSheetAction) {
                                    val trimmed = draftPreferredName.trim()
                                    isSavingSheetAction = true
                                    onUpdatePreferredName(trimmed) { res ->
                                        isSavingSheetAction = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = if (trimmed.isEmpty()) {
                                                "Preferred name cleared"
                                            } else {
                                                "Preferred name updated"
                                            }
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t update preferred name"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is AccountSheetType.AvatarOptions -> {
                    val subtitleText = when {
                        hasCustomAvatar -> "Upload a new photo or remove your current custom profile photo."
                        isGoogleAccount -> "Your photo comes from your Google account. You can also upload a custom photo for DexCalc."
                        else -> "Add a photo so your profile is easy to spot (JPEG, PNG or WebP up to 5 MB)."
                    }
                    HtmlSheetHeader(
                        title = "Profile photo",
                        subtitle = subtitleText,
                        palette = palette
                    )
                    HtmlSheetOptionRow(
                        title = if (hasCustomAvatar) "Replace photo from library" else "Choose from library",
                        subtitle = "JPEG, PNG or WebP · Max 5 MB",
                        palette = palette,
                        testTag = "avatar_sheet_choose_photo",
                        onClick = {
                            activeSheet = null
                            runCatching {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }.onFailure {
                                toastMessage = "Photo picker unavailable on this device"
                            }
                        }
                    )
                    if (hasCustomAvatar) {
                        HtmlSheetOptionRow(
                            title = "Remove current photo",
                            subtitle = if (isGoogleAccount) "Revert to your Google account photo" else "Revert to default profile icon",
                            palette = palette,
                            testTag = "avatar_sheet_remove_photo",
                            onClick = {
                                if (!isSavingSheetAction) {
                                    isSavingSheetAction = true
                                    onRemoveCustomAvatar { res ->
                                        isSavingSheetAction = false
                                        res.onSuccess {
                                            activeSheet = null
                                            toastMessage = "Profile photo removed"
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t remove profile photo"
                                        }
                                    }
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    HtmlActionButton(
                        text = "Done",
                        variant = HtmlButtonVariant.SECONDARY,
                        palette = palette,
                        testTag = "avatar_sheet_done_button",
                        onClick = { activeSheet = null }
                    )
                }

                is AccountSheetType.SignOutConfirm -> {
                    HtmlSheetHeader(
                        title = "Sign out?",
                        subtitle = "You’ll need to sign in again to use DexCalc AI. Your calculations on this device stay as they are.",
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
                            testTag = "cancel_sign_out_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = "Sign out",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "confirm_sign_out_button",
                            onClick = {
                                activeSheet = null
                                onSignOutConfirmed()
                            }
                        )
                    }
                }

                is AccountSheetType.DeleteAccountConfirm -> {
                    HtmlSheetHeader(
                        title = "Delete account?",
                        subtitle = "Your DexCalc account and its AI workspace will be permanently deleted. This can’t be undone. Type your account email (${effectiveEmail.ifBlank { "email" }}) below to confirm.",
                        palette = palette
                    )
                    AccountSheetTextInput(
                        value = draftConfirmDeleteEmail,
                        onValueChange = { draftConfirmDeleteEmail = it.take(120) },
                        placeholder = effectiveEmail.ifBlank { "Enter your account email" },
                        palette = palette,
                        testTag = "delete_account_email_input"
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
                            testTag = "cancel_delete_account_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = if (isSavingSheetAction) "Deleting…" else "Delete account",
                            variant = HtmlButtonVariant.DANGER,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "confirm_delete_account_button",
                            onClick = {
                                val entered = draftConfirmDeleteEmail.trim()
                                val matchesAccountEmail = effectiveEmail.isBlank() ||
                                    entered.equals(effectiveEmail, ignoreCase = true)
                                if (entered.isEmpty() || !matchesAccountEmail) {
                                    toastMessage = "Enter your exact account email to confirm"
                                } else if (!isSavingSheetAction) {
                                    isSavingSheetAction = true
                                    onDeleteAccountConfirmed(entered) { res ->
                                        isSavingSheetAction = false
                                        res.onSuccess {
                                            activeSheet = null
                                        }.onFailure { err ->
                                            toastMessage = err.message ?: "Couldn’t delete account"
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                is AccountSheetType.ExternalLinkConfirm -> {
                    HtmlSheetHeader(
                        title = "Leaving DexCalc",
                        subtitle = "${current.label} opens in your browser. You’ll leave the app, and your calculations stay as they are.",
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
                            testTag = "account_external_cancel_button",
                            onClick = { activeSheet = null }
                        )
                        HtmlActionButton(
                            text = "Continue",
                            variant = HtmlButtonVariant.PRIMARY,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            testTag = "account_external_continue_button",
                            onClick = {
                                val targetUrl = current.url
                                activeSheet = null
                                openAccountExternalUrl(context, targetUrl) { err ->
                                    toastMessage = err
                                }
                            }
                        )
                    }
                }

                null -> Unit
            }
        }

        HtmlTopToastOverlay(
            message = toastMessage,
            palette = palette
        )
    }
}

private fun openAccountExternalUrl(
    context: Context,
    url: String,
    onError: (String) -> Unit
) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        onError("No browser found to open link")
    }
}
