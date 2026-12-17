package com.example.agent.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.agent.model.AgentConversationThread
import com.example.agent.model.AgentProject
import kotlinx.coroutines.launch
import java.util.Calendar

// ---------------------------------------------------------------------------------------------
// Home copy: greeting and a changing line that follow the time of day. Plain Kotlin so it is unit-testable.
// ---------------------------------------------------------------------------------------------

internal enum class AgentDayPart { MORNING, AFTERNOON, EVENING, NIGHT }

internal data class AgentHomeCard(
    val id: String,
    val emoji: String,
    val title: String,
    val description: String,
    val action: String,
    val prompt: String,
    val testTag: String
)

internal object AgentHomeCopy {

    fun dayPartFor(hour: Int): AgentDayPart = when (hour) {
        in 5..11 -> AgentDayPart.MORNING
        in 12..16 -> AgentDayPart.AFTERNOON
        in 17..21 -> AgentDayPart.EVENING
        else -> AgentDayPart.NIGHT
    }

    private val openers = mapOf(
        AgentDayPart.MORNING to listOf("Morning", "Good morning"),
        AgentDayPart.AFTERNOON to listOf("Afternoon", "Good afternoon"),
        AgentDayPart.EVENING to listOf("Evening", "Good evening"),
        AgentDayPart.NIGHT to listOf("Still up", "Burning the midnight oil", "Late one")
    )

    // Friendly but professional. Written to read naturally after the greeting, never as a command.
    private val lines = mapOf(
        AgentDayPart.MORNING to listOf(
            "What’s first on your list?",
            "A fresh day. Where shall we start?",
            "Let’s make today’s numbers easy.",
            "What would you like to get done this morning?",
            "Coffee’s ready. What are we working on?",
            "Let’s get ahead of the day together.",
            "Tell me what’s on your mind and we’ll sort it."
        ),
        AgentDayPart.AFTERNOON to listOf(
            "What are we tackling next?",
            "Halfway through the day. What needs attention?",
            "Anything I can take off your plate?",
            "Let’s keep things moving. What’s up?",
            "What can we figure out together?",
            "Got a number, a plan or a question? Bring it over.",
            "Where would you like a second pair of eyes?"
        ),
        AgentDayPart.EVENING to listOf(
            "Wrapping up the day, or starting something new?",
            "What’s worth sorting out tonight?",
            "Let’s close the day out properly.",
            "Anything to review before tomorrow?",
            "Winding down. What’s still on your mind?",
            "Good time to plan ahead. What shall we look at?",
            "What would make tomorrow easier?"
        ),
        AgentDayPart.NIGHT to listOf(
            "Quiet hours are good for clear thinking.",
            "No rush. What’s on your mind?",
            "Let’s make tomorrow easier.",
            "Moonlit chats welcome. What are we cracking?",
            "The world’s quiet. Perfect time to think it through.",
            "Whatever it is, we’ll take it one step at a time.",
            "Can’t switch off? Let’s put it in order."
        )
    )

    private val lastLineIndex = mutableMapOf<AgentDayPart, Int>()

    /** [hour] is 0..23. Never repeats the previous line for the same part of the day. */
    fun greeting(hour: Int, name: String?, seed: Int): Pair<String, String> {
        val part = dayPartFor(hour)
        val first = name?.trim()?.takeIf { it.isNotEmpty() }
        val openerPool = openers.getValue(part)
        val opener = openerPool[Math.floorMod(seed, openerPool.size)]
        val title = when {
            part == AgentDayPart.NIGHT && first != null -> "$opener, $first?"
            part == AgentDayPart.NIGHT -> "$opener?"
            first != null -> "$opener, $first"
            else -> opener
        }
        val pool = lines.getValue(part)
        var index = Math.floorMod(seed / 3, pool.size)
        if (index == lastLineIndex[part] && pool.size > 1) index = (index + 1) % pool.size
        lastLineIndex[part] = index
        return title to pool[index]
    }

    /** First word of the best available name: preferred name, else the sign-up display name. */
    fun firstName(preferredName: String?, displayName: String?): String? =
        listOf(preferredName, displayName)
            .firstNotNullOfOrNull { it?.trim()?.substringBefore(' ')?.takeIf { word -> word.isNotEmpty() && '@' !in word } }

    val cards: List<AgentHomeCard> = listOf(
        AgentHomeCard(
            "savings", "📈", "See what your money can become",
            "Estimate how regular saving or investing grows over time.",
            "Project my savings",
            "Project my savings if I invest $600 a month at 8% for 10 years, with $12,000 starting.",
            "agent_suggestion_project_savings"
        ),
        AgentHomeCard(
            "goal", "🎯", "Turn a goal into a plan",
            "Set a target and a deadline, and get a monthly checklist.",
            "Set up a savings goal",
            "Create a savings plan for $15,000 in 12 months with a checklist and monthly progress reminders.",
            "agent_suggestion_savings_goal"
        ),
        AgentHomeCard(
            "document", "🧾", "Make sense of a document",
            "Pull the key figures, tax and due dates from an invoice or statement.",
            "Break down a document",
            "Break down a financial document or invoice into key figures, tax, and due dates.",
            "agent_suggestion_break_down_doc"
        ),
        AgentHomeCard(
            "lookup", "🔎", "Find out what’s current",
            "Check rates, prices or news and get the sources behind the answer.",
            "Look something up",
            "Look up the latest exchange rate for the naira against the dollar and tell me where you found it.",
            "agent_suggestion_look_up"
        ),
        AgentHomeCard(
            "compare", "⚖️", "Compare two options",
            "Put two loans, plans or products side by side before you decide.",
            "Compare options",
            "Help me compare two options side by side. I’ll tell you what they are and what matters most to me.",
            "agent_suggestion_compare"
        ),
        AgentHomeCard(
            "picture", "🎨", "Picture an idea",
            "Turn a concept or a process into a clear illustration.",
            "Illustrate something",
            "Draw an illustration that explains how compound interest grows over time.",
            "agent_suggestion_illustrate"
        )
    )
}

private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

// ---------------------------------------------------------------------------------------------
// Home screen
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AgentHomeEmptyState(
    userName: String?,
    onPickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    // A new line each time the home screen appears.
    val greeting = remember(userName) { AgentHomeCopy.greeting(currentHour(), userName, kotlin.random.Random.nextInt(Int.MAX_VALUE)) }
    BackHandler(enabled = expanded) { expanded = false }

    Column(
        modifier = modifier.fillMaxWidth().testTag("agent_home_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (expanded) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(AgentColors.Surface1)
                        .semantics { contentDescription = "Close suggestions" }
                        .testTag("agent_home_cards_close")
                        .clickable { expanded = false },
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(type = AgentGlyphType.CLOSE, modifier = Modifier.size(18.dp), color = AgentColors.Text, strokeWidthDp = 2.dp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        GreetingHeader(title = greeting.first, subtitle = greeting.second, compact = expanded)
        Spacer(modifier = Modifier.height(if (expanded) 20.dp else 28.dp))

        if (!expanded) {
            AgentHomeCardStack(onClick = { expanded = true })
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(160)) + expandVertically(tween(220)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                AgentHomeCopy.cards.forEach { card ->
                    AgentHomeActionCard(card = card, onPick = {
                        expanded = false
                        onPickPrompt(card.prompt)
                    })
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun GreetingHeader(title: String, subtitle: String, compact: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = if (compact) 22.sp else 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            color = AgentColors.Text,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("agent_home_greeting")
        )
        Text(
            text = subtitle,
            fontSize = if (compact) 16.sp else 18.sp,
            lineHeight = 24.sp,
            color = AgentColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp).testTag("agent_home_subtitle")
        )
    }
}

@Composable
private fun EmojiTile(emoji: String) {
    Box(
        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(AgentColors.Surface2),
        contentAlignment = Alignment.Center
    ) { Text(text = emoji, fontSize = 26.sp) }
}

/** Collapsed home: one card with a second one peeking behind it. Tapping opens the full set. */
@Composable
private fun AgentHomeCardStack(onClick: () -> Unit) {
    val card = AgentHomeCopy.cards.first()
    Box(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
            .semantics { contentDescription = "Show suggestions" }
            .testTag("agent_home_cards_stack")
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 12.dp)
                .fillMaxWidth(0.9f).height(72.dp)
                .clip(RoundedCornerShape(28.dp)).background(AgentColors.Surface1)
                .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp))
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(28.dp)).background(AgentColors.Surface1)
                .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            EmojiTile(card.emoji)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(card.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(card.description, fontSize = 14.sp, color = AgentColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AgentHomeActionCard(card: AgentHomeCard, onPick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)).background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            EmojiTile(card.emoji)
            Text(card.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Text, modifier = Modifier.weight(1f))
        }
        Text(card.description, fontSize = 15.sp, lineHeight = 22.sp, color = AgentColors.Muted)
        // White pill primary action (Dex design language).
        Box(
            modifier = Modifier.fillMaxWidth().height(50.dp)
                .clip(RoundedCornerShape(50)).background(AgentColors.Text)
                .testTag(card.testTag)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center
        ) {
            Text(card.action, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Background)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shimmer skeleton shown while a chat is being (re)loaded
// ---------------------------------------------------------------------------------------------

@Composable
internal fun AgentChatSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "chat_skeleton")
    val shift by transition.animateFloat(
        initialValue = -400f, targetValue = 1200f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "chat_skeleton_shift"
    )
    val brush = Brush.linearGradient(
        colors = listOf(AgentColors.Surface1, AgentColors.Surface3, AgentColors.Surface1),
        start = Offset(shift, 0f),
        end = Offset(shift + 400f, 200f)
    )
    Column(
        modifier = modifier.fillMaxWidth()
            .semantics { contentDescription = "Loading conversation" }
            .testTag("agent_chat_skeleton"),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SkeletonBubble(brush, widthFraction = 0.62f, height = 52.dp, alignEnd = true)
        SkeletonCard(brush, lines = listOf(1f, 0.92f, 0.7f))
        SkeletonBubble(brush, widthFraction = 0.45f, height = 52.dp, alignEnd = true)
        SkeletonCard(brush, lines = listOf(1f, 0.85f, 0.95f, 0.5f))
    }
}

@Composable
private fun SkeletonBubble(brush: Brush, widthFraction: Float, height: androidx.compose.ui.unit.Dp, alignEnd: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start) {
        Box(modifier = Modifier.fillMaxWidth(widthFraction).height(height).clip(RoundedCornerShape(22.dp)).background(brush))
    }
}

@Composable
private fun SkeletonCard(brush: Brush, lines: List<Float>) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AgentColors.Surface1).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        lines.forEach { fraction ->
            Box(modifier = Modifier.fillMaxWidth(fraction).height(14.dp).clip(RoundedCornerShape(7.dp)).background(brush))
        }
    }
}

/** Shown when a chat could not be loaded (for example offline) instead of silently showing an empty screen. */
@Composable
internal fun AgentChatLoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp)).padding(22.dp)
            .testTag("agent_chat_load_failed"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Couldn’t load this conversation", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Text)
        Text("Check your connection and try again. Nothing has been lost.", fontSize = 15.sp, lineHeight = 22.sp, color = AgentColors.Muted)
        Box(
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50))
                .background(AgentColors.Text).testTag("agent_chat_load_retry").clickable(onClick = onRetry),
            contentAlignment = Alignment.Center
        ) { Text("Try again", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AgentColors.Background) }
    }
}

// ---------------------------------------------------------------------------------------------
// "More options" menu for the open chat
// ---------------------------------------------------------------------------------------------

internal data class AgentChatMenuActions(
    val onBuildShareText: (suspend (threadId: String) -> String?)?,
    val onPin: ((String, (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit) -> Unit)?,
    val onUnpin: ((String, (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit) -> Unit)?,
    val onRename: ((String, String) -> Unit)?,
    val onArchive: ((List<String>, (Result<Int>) -> Unit) -> Unit)?,
    val onUnarchive: ((List<String>, (Result<Int>) -> Unit) -> Unit)?,
    val onMoveToProject: ((List<String>, String?, (Result<Unit>) -> Unit) -> Unit)?,
    val onCreateProject: ((String, List<String>, (Result<AgentProject>) -> Unit) -> Unit)?,
    val onDelete: ((String) -> Unit)?,
    /** Called after the chat is archived or deleted, to leave it. */
    val onLeaveChat: () -> Unit
)

@Composable
private fun MenuRow(icon: ImageVector, label: String, tag: String, danger: Boolean = false, trailing: String? = null, onClick: () -> Unit) {
    val tint = if (danger) Color(0xFFFF6B6B) else AgentColors.Text
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
            .testTag(tag).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = tint, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, fontSize = 13.sp, color = AgentColors.Muted)
    }
}

@Composable
internal fun AgentChatMoreMenu(
    threadId: String,
    thread: AgentConversationThread?,
    projects: List<AgentProject>,
    actions: AgentChatMenuActions,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var screen by remember { mutableStateOf("main") } // main | projects
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showNewProject by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf("") }
    val pinned = thread?.isPinned == true
    val archived = thread?.isArchived == true

    if (!showRename && !showDelete && !showNewProject) {
        Popup(
            alignment = Alignment.TopEnd,
            offset = IntOffset(with(density) { (-16).dp.roundToPx() }, with(density) { 72.dp.roundToPx() }),
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)
        ) {
            Column(
                modifier = Modifier.width(290.dp).heightIn(max = 520.dp)
                    .clip(RoundedCornerShape(28.dp)).background(AgentColors.Surface1)
                    .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp))
                    .verticalScroll(rememberScrollState()).padding(8.dp)
                    .testTag("agent_chat_more_menu"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (screen == "main") {
                    if (actions.onBuildShareText != null) {
                        MenuRow(Icons.Outlined.Share, "Share", "agent_menu_share") {
                            onDismiss()
                            scope.launch {
                                val text = actions.onBuildShareText.invoke(threadId)
                                if (!text.isNullOrBlank()) {
                                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                                    runCatching { context.startActivity(Intent.createChooser(send, "Share conversation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            }
                        }
                    }
                    if (!archived && (actions.onPin != null || actions.onUnpin != null)) {
                        MenuRow(Icons.Outlined.PushPin, if (pinned) "Unpin" else "Pin", "agent_menu_pin") {
                            onDismiss()
                            if (pinned) actions.onUnpin?.invoke(threadId) {} else actions.onPin?.invoke(threadId) {}
                        }
                    }
                    if (actions.onRename != null) {
                        MenuRow(Icons.Outlined.Edit, "Rename", "agent_menu_rename") {
                            textInput = thread?.title.orEmpty(); showRename = true
                        }
                    }
                    if (actions.onMoveToProject != null) {
                        MenuRow(Icons.Outlined.Folder, "Add to project", "agent_menu_project",
                            trailing = projects.firstOrNull { it.id == thread?.projectId }?.name) { screen = "projects" }
                    }
                    if (archived && actions.onUnarchive != null) {
                        MenuRow(Icons.Outlined.Unarchive, "Unarchive", "agent_menu_unarchive") {
                            onDismiss(); actions.onUnarchive.invoke(listOf(threadId)) {}
                        }
                    } else if (actions.onArchive != null) {
                        MenuRow(Icons.Outlined.Archive, "Archive", "agent_menu_archive") {
                            onDismiss(); actions.onArchive.invoke(listOf(threadId)) { r -> if (r.isSuccess) actions.onLeaveChat() }
                        }
                    }
                    if (actions.onDelete != null) {
                        MenuRow(Icons.Outlined.Delete, "Delete", "agent_menu_delete", danger = true) { showDelete = true }
                    }
                } else {
                    MenuRow(Icons.Outlined.Folder, "Back", "agent_menu_projects_back") { screen = "main" }
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).height(1.dp).background(AgentColors.Surface3))
                    projects.forEach { project ->
                        MenuRow(Icons.Outlined.Folder, project.name, "agent_menu_project_${project.id}",
                            trailing = if (project.id == thread?.projectId) "Current" else null) {
                            onDismiss(); actions.onMoveToProject?.invoke(listOf(threadId), project.id) {}
                        }
                    }
                    if (thread?.projectId != null) {
                        MenuRow(Icons.Outlined.Unarchive, "Remove from project", "agent_menu_project_none") {
                            onDismiss(); actions.onMoveToProject?.invoke(listOf(threadId), null) {}
                        }
                    }
                    if (actions.onCreateProject != null) {
                        MenuRow(Icons.Outlined.CreateNewFolder, "New project", "agent_menu_project_new") { textInput = ""; showNewProject = true }
                    }
                }
            }
        }
    }

    if (showRename) {
        NameDialog(
            title = "Rename chat", label = "Chat name", confirm = "Save", value = textInput, onValueChange = { textInput = it },
            onDismiss = { showRename = false; onDismiss() },
            onConfirm = {
                val name = textInput.trim()
                if (name.isNotEmpty()) actions.onRename?.invoke(threadId, name)
                showRename = false; onDismiss()
            }
        )
    }
    if (showNewProject) {
        NameDialog(
            title = "New project", label = "Project name", confirm = "Create", value = textInput, onValueChange = { textInput = it },
            onDismiss = { showNewProject = false; onDismiss() },
            onConfirm = {
                val name = textInput.trim()
                if (name.isNotEmpty()) actions.onCreateProject?.invoke(name, listOf(threadId)) {}
                showNewProject = false; onDismiss()
            }
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false; onDismiss() },
            containerColor = AgentColors.Surface1,
            title = { Text("Delete this chat?", color = AgentColors.Text) },
            text = { Text("This permanently removes the conversation and its messages. This can’t be undone.", color = AgentColors.Muted) },
            confirmButton = {
                TextButton(
                    onClick = { showDelete = false; onDismiss(); actions.onDelete?.invoke(threadId); actions.onLeaveChat() },
                    modifier = Modifier.testTag("agent_menu_delete_confirm")
                ) { Text("Delete", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false; onDismiss() }) { Text("Cancel", color = AgentColors.Text) } }
        )
    }
}

@Composable
private fun NameDialog(
    title: String, label: String, confirm: String, value: String,
    onValueChange: (String) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AgentColors.Surface1,
        title = { Text(title, color = AgentColors.Text) },
        text = {
            OutlinedTextField(
                value = value, onValueChange = { onValueChange(it.take(80)) }, singleLine = true,
                label = { Text(label) }, modifier = Modifier.fillMaxWidth().testTag("agent_menu_name_input")
            )
        },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("agent_menu_name_confirm")) { Text(confirm, color = AgentColors.Text) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = AgentColors.Muted) } }
    )
}
