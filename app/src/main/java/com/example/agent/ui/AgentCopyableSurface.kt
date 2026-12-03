package com.example.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

// ============================================================================
// Shared surface for `code` and `copy_card`: a quiet rounded block with a label on the left,
// a copy icon and an expand icon on the right, and sideways scrolling content with a soft fade.
// The label is whatever the AI sets (Bash, JSON, Email, Schema, Markdown...).
// ============================================================================

@Composable
internal fun AgentCopyableSurface(
    rootTag: String,
    headerTag: String,
    copyTag: String,
    label: String,
    copyText: String,
    clipboardLabel: String,
    modifier: Modifier = Modifier,
    content: @Composable (expanded: Boolean) -> Unit
) {
    val context = LocalContext.current
    var copied by remember(copyText) { mutableStateOf(false) }
    var expanded by remember(copyText) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    val doCopy = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(clipboardLabel, copyText))
            copied = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(AgentColors.Surface1)
            .testTag(rootTag)
    ) {
        SurfaceHeader(
            label = label,
            copied = copied,
            headerTag = headerTag,
            copyTag = copyTag,
            expandTag = "${rootTag}_expand",
            onCopy = doCopy,
            onExpand = { expanded = true }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
        ) {
            content(false)
        }
    }

    if (expanded) {
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AgentColors.Surface1)
                    .statusBarsPadding()
                    .testTag("${rootTag}_expanded")
            ) {
                SurfaceHeader(
                    label = label,
                    copied = copied,
                    headerTag = "${headerTag}_expanded",
                    copyTag = "${copyTag}_expanded",
                    expandTag = "${rootTag}_close",
                    onCopy = doCopy,
                    onExpand = { expanded = false },
                    closeInsteadOfExpand = true
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, bottom = 32.dp)
                ) {
                    content(true)
                }
            }
        }
    }
}

@Composable
private fun SurfaceHeader(
    label: String,
    copied: Boolean,
    headerTag: String,
    copyTag: String,
    expandTag: String,
    onCopy: () -> Unit,
    onExpand: () -> Unit,
    closeInsteadOfExpand: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
                .testTag(headerTag)
        )
        IconTap(
            tag = copyTag,
            description = "Copy $label",
            onClick = onCopy
        ) {
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = if (copied) AgentColors.Positive else AgentColors.Text,
                modifier = Modifier.size(18.dp)
            )
        }
        IconTap(
            tag = expandTag,
            description = if (closeInsteadOfExpand) "Close" else "Expand $label",
            onClick = onExpand
        ) {
            Icon(
                imageVector = if (closeInsteadOfExpand) Icons.Rounded.Close else Icons.Rounded.OpenInFull,
                contentDescription = null,
                tint = AgentColors.Text,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun IconTap(
    tag: String,
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Single line sideways scroller with a soft fade on the side that has more content. */
@Composable
internal fun AgentSidewaysScroll(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scroll = rememberScrollState()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalEdgeFade(scroll)
            .horizontalScroll(scroll)
    ) { content() }
}
