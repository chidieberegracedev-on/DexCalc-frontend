package com.example.agent

import android.content.ClipDescription
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.test.core.app.ApplicationProvider
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.model.AgentAttachment
import com.example.agent.repository.AgentRepository
import com.example.agent.ui.DexCalcAgentScreen
import com.example.ui.theme.DexCalcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AgentGboardAndIconRefinementTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    class FakeGboardContentProvider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? {
            if (uri.lastPathSegment == "missing.png") return null
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val cursor = MatrixCursor(cols)
            val file = cachedFileForUri(uri)
            val row = arrayOfNulls<Any>(cols.size)
            cols.forEachIndexed { idx, col ->
                row[idx] = when (col) {
                    OpenableColumns.DISPLAY_NAME -> uri.lastPathSegment ?: "screenshot"
                    OpenableColumns.SIZE -> file?.length() ?: 0L
                    else -> null
                }
            }
            cursor.addRow(row)
            return cursor
        }

        override fun getType(uri: Uri): String? = when (uri.lastPathSegment) {
            "screenshot_no_ext" -> "image/png"
            "gboard_photo.jpg" -> "image/jpeg"
            "gboard_sticker.webp" -> "image/webp"
            "gboard_clip.mp4" -> "video/mp4"
            "vector.svg" -> "image/svg+xml"
            "missing.png" -> "image/png"
            else -> null
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            if (uri.lastPathSegment == "missing.png") return null
            val file = cachedFileForUri(uri) ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

        private fun cachedFileForUri(uri: Uri): File? {
            val ctx = context ?: return null
            val name = uri.lastPathSegment ?: return null
            val f = File(File(ctx.cacheDir, "fake_gboard_provider"), name)
            return f.takeIf { it.exists() }
        }
    }

    private fun registerProviderAndWriteImage(
        fileName: String,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG
    ): Uri {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authority = "com.example.agent.gboardtest.provider"
        Robolectric.buildContentProvider(FakeGboardContentProvider::class.java).create(authority)

        val dir = File(context.cacheDir, "fake_gboard_provider").apply { mkdirs() }
        val file = File(dir, fileName)
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val bos = ByteArrayOutputStream()
        bmp.compress(format, 95, bos)
        FileOutputStream(file).use { it.write(bos.toByteArray()) }

        return Uri.parse("content://$authority/$fileName")
    }

    private fun findFocusedInputConnection(root: View): Pair<EditorInfo, InputConnection>? {
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val editorInfo = EditorInfo()
            val ic = current.onCreateInputConnection(editorInfo)
            val mimes = EditorInfoCompat.getContentMimeTypes(editorInfo)
            if (ic != null && mimes.isNotEmpty()) {
                return editorInfo to ic
            }
            if (current is ViewGroup) {
                for (i in 0 until current.childCount) {
                    queue.add(current.getChildAt(i))
                }
            }
        }
        return null
    }

    @Test
    fun test01_uploadPanelSuggestionsAndHistoryButtonPreserveNavigationAndInteractions() {
        var openedLibraryCount = 0

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {},
                    onLoadLibrary = { _, _, _ -> openedLibraryCount++ }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Home screen starts collapsed with greeting + card stack; tapping expands suggestion cards
        composeTestRule.onNodeWithTag("agent_home_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_home_cards_stack").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_suggestion_project_savings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_suggestion_project_savings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_prompt_input").assertTextContains("Project my savings", substring = true)

        // Upload bottom sheet displays all four standardized tiles and preserves actions
        composeTestRule.onNodeWithTag("agent_attach_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_attachment_menu").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_camera").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_photos").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_files").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_attach_from_library").assertIsDisplayed()
        composeTestRule.onNodeWithText("Camera").assertIsDisplayed()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Files").assertIsDisplayed()
        composeTestRule.onNodeWithText("From library").assertIsDisplayed()

        composeTestRule.onNodeWithTag("agent_attach_from_library").performClick()
        composeTestRule.waitForIdle()
        assertTrue(openedLibraryCount >= 1)
        composeTestRule.onNodeWithTag("agent_library_back_button").performClick()
        composeTestRule.waitForIdle()

        // Top-bar conversation/history button keeps accessibility semantics and opens history/chats view
        composeTestRule.onNodeWithContentDescription("Chat history").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_history_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("agent_history_page").assertIsDisplayed()
    }

    @Test
    fun test02_gboardCommitContentInsertsScreenshotPreviewsAndSendsWithPrompt() {
        val imageUri = registerProviderAndWriteImage("screenshot_no_ext", Bitmap.CompressFormat.PNG)
        var sentPrompt: String? = null
        var sentAttachments: List<AgentAttachment> = emptyList()

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { prompt, attachments ->
                        sentPrompt = prompt
                        sentAttachments = attachments
                    },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Focus prompt input so Compose creates an InputConnection supporting rich content
        composeTestRule.onNodeWithTag("agent_prompt_input").performClick()
        composeTestRule.waitForIdle()

        val rootView = composeTestRule.activity.window.decorView
        val connectionPair = composeTestRule.runOnIdle {
            findFocusedInputConnection(rootView)
        }
        assertNotNull("Expected focused Compose InputConnection with rich content MIME types", connectionPair)
        val (editorInfo, inputConnection) = connectionPair!!
        val declaredMimes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        assertTrue(
            "Expected image/png to be accepted by EditorInfo.contentMimeTypes, got ${declaredMimes.toList()}",
            declaredMimes.any { ClipDescription.compareMimeTypes("image/png", it) }
        )
        assertTrue(
            "Expected image/jpeg to be accepted by EditorInfo.contentMimeTypes, got ${declaredMimes.toList()}",
            declaredMimes.any { ClipDescription.compareMimeTypes("image/jpeg", it) }
        )
        assertTrue(
            "Expected image/webp to be accepted by EditorInfo.contentMimeTypes, got ${declaredMimes.toList()}",
            declaredMimes.any { ClipDescription.compareMimeTypes("image/webp", it) }
        )
        assertTrue(
            "Expected image/gif to be accepted by EditorInfo.contentMimeTypes, got ${declaredMimes.toList()}",
            declaredMimes.any { ClipDescription.compareMimeTypes("image/gif", it) }
        )

        // Simulate Google Gboard inserting a screenshot via InputConnectionCompat.commitContent
        val infoCompat = InputContentInfoCompat(
            imageUri,
            ClipDescription("Gboard Screenshot", arrayOf("image/png")),
            null
        )
        val committed = composeTestRule.runOnIdle {
            InputConnectionCompat.commitContent(
                inputConnection,
                editorInfo,
                infoCompat,
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null
            )
        }
        assertTrue("Expected commitContent to accept Gboard PNG image", committed)
        composeTestRule.waitForIdle()

        // Preview strip and Send button appear immediately for the inserted Gboard image
        composeTestRule.onNodeWithTag("agent_composer_attachment_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_send_button").assertIsDisplayed()

        // Existing text input continues working normally alongside the committed image
        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("Check this receipt")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_send_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("Check this receipt", sentPrompt)
        assertEquals(1, sentAttachments.size)
        val inserted = sentAttachments.first()
        assertTrue(inserted.isImage)
        assertEquals("image/png", inserted.mimeType)
        assertTrue(inserted.name.endsWith(".png"))
        assertNotNull(inserted.localTempFilePath)
        assertTrue(File(inserted.localTempFilePath!!).let { it.exists() && it.length() > 0L })
    }

    @Test
    fun test03_unsupportedMimeAndUnreadableUriAreHandledGracefullyWithoutBrokenAttachments() {
        val videoUri = Uri.parse("content://com.example.agent.gboardtest.provider/gboard_clip.mp4")
        val missingImageUri = Uri.parse("content://com.example.agent.gboardtest.provider/missing.png")
        Robolectric.buildContentProvider(FakeGboardContentProvider::class.java)
            .create("com.example.agent.gboardtest.provider")

        composeTestRule.setContent {
            DexCalcTheme(darkTheme = true) {
                DexCalcAgentScreen(
                    state = AgentCoordinatorState(),
                    sessionState = AgentAuthSessionState.Unauthenticated,
                    backendHealth = null,
                    currentRoute = "ai_agent",
                    onBackClick = {},
                    onSendPrompt = { _, _ -> },
                    onRetry = {},
                    onCancelRun = {},
                    onStartNewConversation = {},
                    onApproveRequest = { _, _ -> },
                    onExecuteToolRequest = {},
                    onNavigateTo = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("agent_prompt_input").performTextInput("My draft text")
        composeTestRule.waitForIdle()

        val rootView = composeTestRule.activity.window.decorView
        val (editorInfo, inputConnection) = composeTestRule.runOnIdle {
            findFocusedInputConnection(rootView)!!
        }

        // 1. Unsupported video/mp4 committed from keyboard should show feedback and insert no attachment
        composeTestRule.runOnIdle {
            InputConnectionCompat.commitContent(
                inputConnection,
                editorInfo,
                InputContentInfoCompat(
                    videoUri,
                    ClipDescription("Video Clip", arrayOf("video/mp4")),
                    null
                ),
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("agent_composer_attachment_strip").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_clipboard_toast").assertIsDisplayed()
        composeTestRule.onNodeWithTag("agent_prompt_input").assertTextContains("My draft text")

        // 2. Unreadable/missing image URI should fail gracefully without inserting an empty attachment
        composeTestRule.runOnIdle {
            InputConnectionCompat.commitContent(
                inputConnection,
                editorInfo,
                InputContentInfoCompat(
                    missingImageUri,
                    ClipDescription("Broken Image", arrayOf("image/png")),
                    null
                ),
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("agent_composer_attachment_strip").assertCountEquals(0)
        composeTestRule.onNodeWithTag("agent_prompt_input").assertTextContains("My draft text")
        assertFalse(AgentRepository.MAX_ATTACHMENTS_PER_SEND <= 0)
    }
}
