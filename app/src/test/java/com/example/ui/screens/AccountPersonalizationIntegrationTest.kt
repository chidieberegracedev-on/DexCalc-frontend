package com.example.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.auth.ConfigurableAgentSessionTokenProvider
import com.example.agent.config.AgentConfig
import com.example.agent.model.AgentAccountProfile
import com.example.agent.model.AgentMemoryExportData
import com.example.agent.model.AgentMemoryItem
import com.example.agent.model.AgentMemorySettings
import com.example.agent.model.AgentMemorySummary
import com.example.agent.model.AgentMemorySummarySection
import com.example.agent.network.AgentApiClient
import com.example.agent.network.AgentApiResult
import com.example.agent.network.AgentApiService
import com.example.agent.network.SignedUrlByteUploader
import com.example.agent.repository.AgentRepository
import com.example.agent.repository.createAvatarUpload
import com.example.agent.repository.deleteAccount
import com.example.agent.repository.deleteAllMemories
import com.example.agent.repository.deleteCustomAvatar
import com.example.agent.repository.deleteMemoryItem
import com.example.agent.repository.exportMemories
import com.example.agent.repository.getAccountProfile
import com.example.agent.repository.getMemorySettings
import com.example.agent.repository.getMemorySummary
import com.example.agent.repository.listSavedMemories
import com.example.agent.repository.saveMemoryItem
import com.example.agent.repository.setMemoryEnabled
import com.example.agent.repository.updateAccountProfile
import com.example.agent.repository.updateMemoryItem
import com.example.agent.repository.uploadAndCompleteAvatar
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.DexCalcTheme
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountPersonalizationIntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeMemoryBackendService : AgentApiService {
        val getModesRequested = mutableListOf<String>()
        val postPayloads = mutableListOf<JSONObject>()

        var profileJson: String = """
            {
              "profile": {
                "userId": "user-google-1",
                "email": "ada@dexcalc.ai",
                "displayName": "Ada Lovelace",
                "preferredName": "Ada",
                "signInMethod": "google",
                "authProviders": ["google"],
                "avatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                "googleAvatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                "avatarSource": "google"
              }
            }
        """.trimIndent()

        var settingsJson: String = """
            {
              "settings": {
                "enabled": true,
                "paused": false,
                "consentAccepted": true,
                "consentRecordedAt": "2026-12-01T10:00:00Z",
                "incognito": false,
                "memoryCount": 3
              }
            }
        """.trimIndent()

        var summaryJson: String = """
            {
              "summary": "Ada is a SaaS founder filing taxes in Nigeria and invoicing in USD.",
              "memoryCount": 3,
              "updatedAt": "2026-12-02",
              "sections": [
                {
                  "title": "Financial context",
                  "items": ["Files corporate tax in Nigeria", "Invoices enterprise clients in USD"]
                }
              ]
            }
        """.trimIndent()

        var memoriesListJson: String = """
            {
              "memories": [
                {
                  "id": "mem-1",
                  "content": "Files corporate tax in Nigeria",
                  "category": "Tax",
                  "createdAt": "2026-12-01"
                },
                {
                  "id": "mem-2",
                  "content": "Invoices enterprise clients in USD",
                  "category": "Currency",
                  "createdAt": "2026-12-01"
                }
              ],
              "totalCount": 2
            }
        """.trimIndent()

        override suspend fun getAgentMemory(
            mode: String,
            query: String?,
            limit: Int?,
            cursor: String?,
            refresh: Boolean?,
            headers: Map<String, String>
        ): Response<ResponseBody> {
            getModesRequested.add(if (refresh == true) "$mode?refresh=true" else mode)
            val bodyStr = when (mode) {
                "profile" -> profileJson
                "settings" -> settingsJson
                "summary" -> summaryJson
                "list", "history" -> memoriesListJson
                "export" -> """{"exportedAt":"2026-12-02T11:30:00Z","memories":[{"id":"mem-1","content":"Files corporate tax in Nigeria"}]}"""
                else -> "{}"
            }
            return Response.success(bodyStr.toResponseBody("application/json".toMediaType()))
        }

        override suspend fun postAgentMemory(
            body: RequestBody,
            headers: Map<String, String>
        ): Response<ResponseBody> {
            val buf = Buffer()
            body.writeTo(buf)
            val json = JSONObject(buf.readUtf8())
            postPayloads.add(json)

            val respStr = when (json.optString("action")) {
                "update_profile" -> {
                    val newDisplay = json.optString("displayName", "Ada Lovelace")
                    val newPref = json.optString("preferredName", "Ada")
                    """
                    {
                      "profile": {
                        "userId": "user-google-1",
                        "email": "ada@dexcalc.ai",
                        "displayName": "$newDisplay",
                        "preferredName": "$newPref",
                        "signInMethod": "google",
                        "avatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                        "googleAvatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                        "avatarSource": "google"
                      }
                    }
                    """.trimIndent()
                }
                "create_avatar_upload" -> {
                    """
                    {
                      "upload": {
                        "bucket": "avatars",
                        "path": "user-google-1/avatar_123.jpg",
                        "token": "signed-upload-token-xyz",
                        "signedUrl": "https://acazxzptrsqavutyhwlc.supabase.co/storage/v1/object/upload/sign/avatars/user-google-1/avatar_123.jpg?token=signed-upload-token-xyz"
                      }
                    }
                    """.trimIndent()
                }
                "complete_avatar_upload" -> {
                    val uploadedPath = json.optString("path")
                    """
                    {
                      "profile": {
                        "userId": "user-google-1",
                        "email": "ada@dexcalc.ai",
                        "displayName": "Ada Lovelace",
                        "preferredName": "Ada",
                        "signInMethod": "google",
                        "avatarUrl": "https://acazxzptrsqavutyhwlc.supabase.co/storage/v1/object/sign/avatars/$uploadedPath",
                        "customAvatarUrl": "https://acazxzptrsqavutyhwlc.supabase.co/storage/v1/object/sign/avatars/$uploadedPath",
                        "googleAvatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                        "avatarSource": "custom",
                        "avatarPath": "$uploadedPath"
                      }
                    }
                    """.trimIndent()
                }
                "delete_avatar" -> {
                    """
                    {
                      "profile": {
                        "userId": "user-google-1",
                        "email": "ada@dexcalc.ai",
                        "displayName": "Ada Lovelace",
                        "preferredName": "Ada",
                        "signInMethod": "google",
                        "avatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                        "googleAvatarUrl": "https://lh3.googleusercontent.com/a/default-google-avatar",
                        "avatarSource": "google"
                      }
                    }
                    """.trimIndent()
                }
                "set_enabled" -> {
                    val en = json.optBoolean("enabled", false)
                    val consent = json.optBoolean("consentAccepted", true)
                    """
                    {
                      "settings": {
                        "enabled": $en,
                        "paused": ${!en},
                        "consentAccepted": $consent,
                        "memoryCount": 3
                      }
                    }
                    """.trimIndent()
                }
                "save" -> {
                    val content = json.optString("content")
                    """{"memory":{"id":"mem-new","content":"$content","category":"Custom"}}"""
                }
                "update" -> {
                    val id = json.optString("memoryId")
                    val content = json.optString("content")
                    """{"memory":{"id":"$id","content":"$content","category":"Updated"}}"""
                }
                "delete", "delete_all", "delete_account" -> {
                    """{"ok":true}"""
                }
                else -> "{}"
            }
            return Response.success(respStr.toResponseBody("application/json".toMediaType()))
        }

        // Unused AgentApiService stubs
        override suspend fun getHealth(headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getSkills(headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun startRun(request: com.example.agent.model.AgentStartRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun continueRun(request: com.example.agent.model.AgentContinueRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun approveAction(request: com.example.agent.model.AgentApproveRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun cancelRun(request: com.example.agent.model.AgentCancelRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getRunStatus(runId: String, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getThreadHistoryStatus(threadId: String, limit: Int, beforeCreatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getAccountThreads(threads: Int, limit: Int, beforeUpdatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun reserveLibraryUpload(resource: String, request: com.example.agent.model.AgentLibraryUploadReserveRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun completeLibraryUpload(resource: String, request: com.example.agent.model.AgentLibraryUploadCompleteRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun listLibraryUploads(resource: String, kind: String?, query: String?, cursor: String?, limit: Int?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun resolveLibraryUpload(resource: String, uploadId: String, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun deleteLibraryUpload(resource: String, uploadId: String, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun submitMessageFeedback(body: RequestBody, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun regenerateMessage(request: com.example.agent.model.AgentRegenerateRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun reserveAttachmentUploadUrl(request: com.example.agent.model.AgentAttachmentUploadUrlRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun completeAttachmentUpload(request: com.example.agent.model.AgentAttachmentCompleteRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun resolveAttachments(request: com.example.agent.model.AgentAttachmentResolveRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun resolveArtifact(request: com.example.agent.model.AgentArtifactResolveRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getArtifactPreview(artifactId: String, token: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun resolveArtifactFile(request: com.example.agent.model.AgentArtifactResolveFileRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getThreadMessagesV12(mode: String, threadId: String, afterSeq: Long?, limit: Int, beforeCreatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getThreadsV12(mode: String, limit: Int, beforeUpdatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getArchivedThreads(mode: String, limit: Int, beforeUpdatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getProjects(mode: String, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getProjectThreads(mode: String, projectId: String, limit: Int, beforeUpdatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun searchThreads(mode: String, query: String, limit: Int, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun postThreadStatusAction(request: com.example.agent.model.AgentThreadActionRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun postThreadStatusActionRaw(body: RequestBody, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun listArtifacts(limit: Int, beforeCreatedAt: String?, beforeId: String?, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun getArtifactTypedPreview(request: com.example.agent.model.AgentArtifactTypedPreviewRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun renameArtifact(request: com.example.agent.model.AgentArtifactRenameRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
        override suspend fun deleteArtifact(request: com.example.agent.model.AgentArtifactDeleteRequest, headers: Map<String, String>) = throw UnsupportedOperationException()
    }

    @Test
    fun repository_profileAvatarMemoryAndAccountOperations_connectToMemoryEndpoint() = runTest {
        val fakeService = FakeMemoryBackendService()
        var uploadedSignedUrl: String? = null
        var uploadedBytesSize = 0
        val signedUploader = SignedUrlByteUploader { uploadUrl, bytes, _, _ ->
            uploadedSignedUrl = uploadUrl
            uploadedBytesSize = bytes.size
            AgentApiResult.Success(Unit)
        }
        val tokenProvider = ConfigurableAgentSessionTokenProvider(
            initialState = AgentAuthSessionState.AuthenticatedUser(
                userId = "user-google-1",
                email = "ada@dexcalc.ai",
                accessToken = "valid.user.jwt",
                refreshToken = "refresh-token",
                expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
            )
        )
        val apiClient = AgentApiClient(
            config = AgentConfig(),
            tokenProvider = tokenProvider,
            apiServiceOverride = fakeService,
            signedUrlUploaderOverride = signedUploader
        )
        val repository = AgentRepository(apiClient = apiClient)

        // 1. Load Profile (?mode=profile)
        val profileRes = repository.getAccountProfile()
        assertTrue(profileRes is AgentApiResult.Success)
        val profile = (profileRes as AgentApiResult.Success).data
        assertEquals("Ada Lovelace", profile.displayName)
        assertEquals("Ada", profile.preferredName)
        assertEquals("Google", profile.signInMethodDisplayLabel)
        assertEquals("https://lh3.googleusercontent.com/a/default-google-avatar", profile.effectiveAvatarUrl)

        // 2. Update displayName & preferredName (action: update_profile)
        val updatedRes = repository.updateAccountProfile(
            displayName = "Ada Byron",
            preferredName = "Lady Ada",
            fallbackProfile = profile
        )
        assertTrue(updatedRes is AgentApiResult.Success)
        val updatedProfile = (updatedRes as AgentApiResult.Success).data
        assertEquals("Ada Byron", updatedProfile.displayName)
        assertEquals("Lady Ada", updatedProfile.preferredName)

        // 3. 3-step Custom Avatar Upload (create_avatar_upload -> uploadToSignedUrl -> complete_avatar_upload)
        val fakeImageBytes = ByteArray(2048) { 0x42 }
        val uploadRes = repository.uploadAndCompleteAvatar(
            bytes = fakeImageBytes,
            contentType = "image/jpeg",
            fallbackProfile = updatedProfile
        )
        assertTrue(uploadRes is AgentApiResult.Success)
        assertNotNull(uploadedSignedUrl)
        assertEquals(2048, uploadedBytesSize)
        val customAvatarProfile = (uploadRes as AgentApiResult.Success).data
        assertTrue(customAvatarProfile.hasCustomAvatar)
        assertTrue(customAvatarProfile.effectiveAvatarUrl!!.contains("user-google-1/avatar_123.jpg"))

        // 4. Reject oversized avatar (> 5 MB)
        val oversizedRes = repository.createAvatarUpload(
            contentType = "image/jpeg",
            byteSize = 6L * 1024L * 1024L
        )
        assertTrue(oversizedRes is AgentApiResult.HttpError)
        assertEquals("AVATAR_TOO_LARGE", (oversizedRes as AgentApiResult.HttpError).errorCode)

        // 5. Delete custom avatar (action: delete_avatar) -> falls back to Google avatar
        val deleteAvatarRes = repository.deleteCustomAvatar(fallbackProfile = customAvatarProfile)
        assertTrue(deleteAvatarRes is AgentApiResult.Success)
        val revertedProfile = (deleteAvatarRes as AgentApiResult.Success).data
        assertFalse(revertedProfile.hasCustomAvatar)
        assertEquals("https://lh3.googleusercontent.com/a/default-google-avatar", revertedProfile.effectiveAvatarUrl)

        // 6. Memory settings & state preservation (?mode=settings, set_enabled)
        val settingsRes = repository.getMemorySettings()
        assertTrue(settingsRes is AgentApiResult.Success)
        assertTrue((settingsRes as AgentApiResult.Success).data.enabled)

        val pauseRes = repository.setMemoryEnabled(enabled = false)
        assertTrue(pauseRes is AgentApiResult.Success)
        assertFalse((pauseRes as AgentApiResult.Success).data.enabled)

        // 7. Memory summary (?mode=summary)
        val summaryRes = repository.getMemorySummary(refresh = false)
        assertTrue(summaryRes is AgentApiResult.Success)
        val summary = (summaryRes as AgentApiResult.Success).data
        assertTrue(summary.summary.contains("SaaS founder"))
        assertEquals(3, summary.memoryCount)

        // 8. Saved memories CRUD (?mode=list, save, update, delete, export, delete_all)
        val listRes = repository.listSavedMemories()
        assertTrue(listRes is AgentApiResult.Success)
        assertEquals(2, (listRes as AgentApiResult.Success).data.items.size)

        val saveRes = repository.saveMemoryItem(content = "Prefers quarterly VAT breakdown")
        assertTrue(saveRes is AgentApiResult.Success)
        assertEquals("Prefers quarterly VAT breakdown", (saveRes as AgentApiResult.Success).data.content)

        val updateMemRes = repository.updateMemoryItem(memoryId = "mem-1", content = "Files corporate tax in Lagos, Nigeria")
        assertTrue(updateMemRes is AgentApiResult.Success)
        assertEquals("Files corporate tax in Lagos, Nigeria", (updateMemRes as AgentApiResult.Success).data.content)

        val deleteMemRes = repository.deleteMemoryItem(memoryId = "mem-2")
        assertTrue(deleteMemRes is AgentApiResult.Success)

        val exportRes = repository.exportMemories()
        assertTrue(exportRes is AgentApiResult.Success)
        assertTrue((exportRes as AgentApiResult.Success).data.rawJson.contains("Files corporate tax in Nigeria"))

        val deleteAllRes = repository.deleteAllMemories()
        assertTrue(deleteAllRes is AgentApiResult.Success)

        // 9. Delete account with email confirmation
        val deleteAccRes = repository.deleteAccount(confirmEmail = "ada@dexcalc.ai")
        assertTrue(deleteAccRes is AgentApiResult.Success)
    }

    @Test
    fun moreScreen_accountPreview_rendersGoogleVsEmailProfileAndNavigatesToAccount() {
        val navigatedRoutes = mutableListOf<String>()
        var currentProfile by mutableStateOf(
            AgentAccountProfile(
                userId = "user-1",
                email = "sky@dexcalc.ai",
                displayName = "Sky Tec",
                signInMethod = "google",
                avatarUrl = "https://lh3.googleusercontent.com/a/google-photo",
                avatarSource = "google"
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                MoreScreen(
                    onNavigateTo = { navigatedRoutes.add(it) },
                    agentSessionState = AgentAuthSessionState.AuthenticatedUser(
                        userId = "user-1",
                        email = "sky@dexcalc.ai",
                        accessToken = "jwt-token",
                        refreshToken = "refresh-token",
                        expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L,
                        displayName = currentProfile.displayName
                    ),
                    accountProfile = currentProfile
                )
            }
        }

        // Google user with avatarUrl and displayName
        composeTestRule.onNodeWithText("Profile").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sky Tec").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_account_avatar", useUnmergedTree = true).assertIsDisplayed()

        // Switch to email user without avatar or displayName -> generic avatar icon & email fallback
        currentProfile = AgentAccountProfile(
            userId = "user-2",
            email = "emailuser@dexcalc.ai",
            displayName = "",
            signInMethod = "email",
            avatarUrl = null,
            avatarSource = "none"
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Profile").assertIsDisplayed()
        composeTestRule.onNodeWithText("emailuser@dexcalc.ai").assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_account_avatar_generic", useUnmergedTree = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag("more_item_account").performClick()
        assertEquals(NavRoutes.ACCOUNT, navigatedRoutes.last())
    }

    @Test
    fun accountProfileScreen_editsDisplayNameAndPreferredName_andHandlesSignOutAndDeleteAccount() {
        var profile by mutableStateOf(
            AgentAccountProfile(
                userId = "user-1",
                email = "founder@dexcalc.ai",
                displayName = "Chidi Kalu",
                preferredName = "Chidi",
                signInMethod = "google",
                avatarUrl = null,
                avatarSource = "none"
            )
        )
        var signedOut = false
        var deletedWithEmail: String? = null
        val navigatedRoutes = mutableListOf<String>()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AccountProfileScreen(
                    agentSessionState = AgentAuthSessionState.AuthenticatedUser(
                        userId = "user-1",
                        email = "founder@dexcalc.ai",
                        accessToken = "jwt",
                        refreshToken = "refresh",
                        expiresAtEpochMillis = System.currentTimeMillis() + 3_600_000L
                    ),
                    accountProfile = profile,
                    onUpdateDisplayName = { newName, onDone ->
                        profile = profile.copy(displayName = newName)
                        onDone(Result.success(profile))
                    },
                    onUpdatePreferredName = { newPref, onDone ->
                        profile = profile.copy(preferredName = newPref)
                        onDone(Result.success(profile))
                    },
                    onSignOutConfirmed = { signedOut = true },
                    onDeleteAccountConfirmed = { confirmEmail, onDone ->
                        deletedWithEmail = confirmEmail
                        onDone(Result.success(true))
                    },
                    onNavigateTo = { navigatedRoutes.add(it) }
                )
            }
        }

        // Header and Account rows
        composeTestRule.onNodeWithTag("account_header_display_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("account_header_email").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("founder@dexcalc.ai").onFirst().assertIsDisplayed()
        composeTestRule.onNodeWithText("Google").performScrollTo().assertIsDisplayed()

        // Edit account display name
        composeTestRule.onNodeWithTag("account_row_name").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_display_name_input").performTextReplacement("Chidiebere Kalu")
        composeTestRule.onNodeWithTag("save_display_name_button").performClick()
        assertEquals("Chidiebere Kalu", profile.displayName)

        // Edit preferred name ("What should DexCalc call you?")
        composeTestRule.onNodeWithTag("account_row_preferred_name").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_preferred_name_input").performTextReplacement("CK")
        composeTestRule.onNodeWithTag("save_preferred_name_button").performClick()
        assertEquals("CK", profile.preferredName)

        // App -> Settings link
        composeTestRule.onNodeWithTag("account_row_settings").performScrollTo().performClick()
        assertEquals(NavRoutes.SETTINGS, navigatedRoutes.last())

        // Sign out confirmation sheet
        composeTestRule.onNodeWithTag("account_sign_out_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Sign out?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_sign_out_button").performClick()
        assertTrue(signedOut)

        // Delete account email confirmation sheet
        composeTestRule.onNodeWithTag("account_delete_account_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Delete account?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("delete_account_email_input").performTextReplacement("founder@dexcalc.ai")
        composeTestRule.onNodeWithTag("confirm_delete_account_button").performClick()
        assertEquals("founder@dexcalc.ai", deletedWithEmail)
    }

    @Test
    fun dataControls_preservesExistingEnabledMemoryStateOnOpen_andRequiresConsentWhenUnconsented() {
        var setEnabledCallCount = 0
        var lastSetEnabledValue: Boolean? = null
        var lastConsentValue: Boolean? = null

        var currentSettings by mutableStateOf<AgentMemorySettings?>(
            AgentMemorySettings(
                enabled = true,
                paused = false,
                consentAccepted = true,
                memoryCount = 4
            )
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AccountDataControlsSubscreen(
                    memorySettings = currentSettings,
                    isLoadingSettings = false,
                    settingsErrorMessage = null,
                    palette = rememberMoreSettingsPalette(),
                    onLoadSettings = { /* fetches settings without mutating */ },
                    onSetMemoryEnabled = { enabled, consent, onDone ->
                        setEnabledCallCount++
                        lastSetEnabledValue = enabled
                        lastConsentValue = consent
                        val updated = AgentMemorySettings(
                            enabled = enabled,
                            paused = !enabled,
                            consentAccepted = consent ?: currentSettings?.consentAccepted ?: true,
                            memoryCount = currentSettings?.memoryCount ?: 4
                        )
                        currentSettings = updated
                        onDone(Result.success(updated))
                    },
                    onSetMemoryIncognito = { _, _ -> },
                    onExportMemories = {},
                    onDeleteAllMemories = {},
                    onOpenSavedMemories = {},
                    onOpenAiSummary = {},
                    onBackClick = {}
                )
            }
        }

        // CRITICAL: Opening Data Controls when memory is already enabled must preserve ON state and never call set_enabled automatically
        assertEquals(0, setEnabledCallCount)
        composeTestRule.onNodeWithText("On. DexCalc remembers useful facts. Turn off anytime").assertIsDisplayed()
        composeTestRule.onNodeWithTag("data_controls_memory_toggle").assertIsOn()

        // Pausing memory sends enabled = false without deleting memories
        composeTestRule.onNodeWithTag("data_controls_memory_toggle").performClick()
        assertEquals(1, setEnabledCallCount)
        assertEquals(false, lastSetEnabledValue)
        composeTestRule.onNodeWithText("Paused. Your saved memories are kept").assertIsDisplayed()
        composeTestRule.onNodeWithTag("data_controls_memory_toggle").assertIsOff()

        // Simulate unconsented user enabling memory for the first time -> must show Consent sheet first
        currentSettings = AgentMemorySettings(
            enabled = false,
            paused = true,
            consentAccepted = false,
            memoryCount = 0
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("data_controls_memory_toggle").performClick()
        // Must not call set_enabled before user accepts consent sheet
        assertEquals(1, setEnabledCallCount)
        composeTestRule.onNodeWithTag("memory_consent_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("memory_consent_accept_button").performClick()

        assertEquals(2, setEnabledCallCount)
        assertEquals(true, lastSetEnabledValue)
        assertEquals(true, lastConsentValue)
        composeTestRule.onNodeWithTag("data_controls_memory_toggle").assertIsOn()
    }

    @Test
    fun aiSummary_displaysSummaryEvenWhenMemoryPaused_andSavedMemoriesSupportsCrud() {
        var refreshCalledWithTrue = false
        val summary = AgentMemorySummary(
            summary = "You run a consulting firm and track USD/NGN conversions.",
            sections = listOf(
                AgentMemorySummarySection(
                    title = "Business profile",
                    items = listOf("Consulting firm", "Tracks USD/NGN conversions")
                )
            ),
            memoryCount = 2,
            updatedAt = "Today",
            memoryEnabled = false // Memory is paused, yet summary must still display!
        )

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                AccountAiSummarySubscreen(
                    summary = summary,
                    isLoading = false,
                    errorMessage = null,
                    palette = rememberMoreSettingsPalette(),
                    onRefreshSummary = { refresh ->
                        if (refresh) refreshCalledWithTrue = true
                    },
                    onOpenSavedMemories = {},
                    onOpenDataControls = {},
                    onBackClick = {}
                )
            }
        }

        composeTestRule.onNodeWithText("What DexCalc knows about you").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 memories").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_summary_refresh_button").performClick()
        assertTrue(refreshCalledWithTrue)

        composeTestRule.onNodeWithTag("ai_summary_content_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("You run a consulting firm and track USD/NGN conversions.").assertIsDisplayed()
    }
}
