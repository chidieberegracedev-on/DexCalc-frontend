package com.example.agent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.agent.coordinator.AgentLibraryUiState
import com.example.agent.model.AgentAttachment
import com.example.agent.model.AgentLibraryUploadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ============================================================================
// Part B — 1. Plus Button -> Add to Chat Bottom Sheet
// ============================================================================

/**
 * Rounded bottom sheet opened from the composer `+` button:
 * - Drag handle, "Add to chat" title, close button
 * - Three equal tiles: Camera, Photos, Files
 * - Full-width row below: "From library" with subtitle "Photos and files you've uploaded before"
 * Adapts automatically to DexCalc dark and light themes via [AgentColors].
 */
@Composable
fun AgentAddToChatBottomSheet(
    onDismiss: () -> Unit,
    onCameraClick: () -> Unit,
    onPhotosClick: () -> Unit,
    onFilesClick: () -> Unit,
    onFromLibraryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDismiss)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("agent_add_to_chat_overlay")
    ) {
        // Scrim backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("agent_add_sheet_scrim")
        )

        // Rounded bottom sheet card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(AgentColors.Surface1)
                .border(
                    width = 1.dp,
                    color = AgentColors.ComposerBorder,
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                )
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 18.dp)
                .testTag("agent_attachment_menu"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Drag grab handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(AgentColors.Surface3)
                )
            }

            // Header row: "Add to chat" + close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Add to chat",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.Text
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = onDismiss
                        )
                        .testTag("agent_add_sheet_close")
                        .semantics { contentDescription = "Close add to chat sheet" },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(AgentColors.Surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CLOSE,
                            modifier = Modifier.size(18.dp),
                            color = AgentColors.Text
                        )
                    }
                }
            }

            // Three equal tiles: Camera | Photos | Files
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AddToChatTile(
                    glyphType = AgentGlyphType.CAMERA,
                    label = "Camera",
                    testTag = "agent_attach_camera",
                    onClick = onCameraClick,
                    modifier = Modifier.weight(1f)
                )
                AddToChatTile(
                    glyphType = AgentGlyphType.PHOTO,
                    label = "Photos",
                    testTag = "agent_attach_photos",
                    onClick = onPhotosClick,
                    modifier = Modifier.weight(1f)
                )
                AddToChatTile(
                    glyphType = AgentGlyphType.FOLDER,
                    label = "Files",
                    testTag = "agent_attach_files",
                    onClick = onFilesClick,
                    modifier = Modifier.weight(1f)
                )
            }

            // Full-width "From library" row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 68.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(AgentColors.Surface2)
                    .clickable(
                        role = Role.Button,
                        onClick = onFromLibraryClick
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("agent_attach_from_library")
                    .semantics { contentDescription = "From library. Photos and files you've uploaded before" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(AgentColors.Surface3),
                    contentAlignment = Alignment.Center
                ) {
                    AgentLibraryGridGlyph(
                        modifier = Modifier.size(20.dp),
                        color = AgentColors.Text,
                        strokeWidthDp = 1.75.dp
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "From library",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Text
                    )
                    Text(
                        text = "Photos and files you've uploaded before",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                AgentStrokeGlyph(
                    type = AgentGlyphType.CHEVRON_RIGHT,
                    modifier = Modifier.size(18.dp),
                    color = AgentColors.Muted,
                    strokeWidthDp = 1.75.dp
                )
            }
        }
    }
}

@Composable
private fun AddToChatTile(
    glyphType: AgentGlyphType,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(108.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(AgentColors.Surface2)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag(testTag)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(AgentColors.Surface3),
            contentAlignment = Alignment.Center
        ) {
            AgentStrokeGlyph(
                type = glyphType,
                modifier = Modifier.size(20.dp),
                color = AgentColors.Text,
                strokeWidthDp = 1.75.dp
            )
        }
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AgentLibraryGridGlyph(
    modifier: Modifier = Modifier.size(20.dp),
    color: Color = AgentColors.Text,
    strokeWidthDp: Dp = 1.75.dp
) {
    Canvas(modifier = modifier) {
        val sw = strokeWidthDp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        fun sx(v: Float) = w * (v / 24f)
        fun sy(v: Float) = h * (v / 24f)
        val r = CornerRadius(sx(2.4f), sy(2.4f))
        val boxSize = Size(sx(7.4f), sy(7.4f))
        drawRoundRect(color, Offset(sx(3.8f), sy(3.8f)), boxSize, r, style = stroke)
        drawRoundRect(color, Offset(sx(12.8f), sy(3.8f)), boxSize, r, style = stroke)
        drawRoundRect(color, Offset(sx(3.8f), sy(12.8f)), boxSize, r, style = stroke)
        drawRoundRect(color, Offset(sx(12.8f), sy(12.8f)), boxSize, r, style = stroke)
    }
}

// ============================================================================
// Part B — 2. Full-Screen Library Page (Slides in from right)
// ============================================================================

/**
 * Full-screen Library picker connected to `GET /api/v1/agent/status?resource=uploads`:
 * - Back button + "Library" heading
 * - Segmented filter: All / Photos / Files
 * - 2-column grid with photo `thumbUrl` (automatic 1x signed-URL refresh on failure) and document tiles
 * - Circular multi-select checkmark indicator + selection highlight
 * - Bottom search pill + high-contrast "Add N" button visible ONLY when >= 1 item is selected
 * - Cursor pagination (`hasMore` / `nextCursor`), loading, empty, and plain-language error + Retry states
 */
@Composable
fun AgentLibraryScreen(
    libraryState: AgentLibraryUiState,
    onBackClick: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onConfirmAddSelected: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackClick)

    var searchInput by remember { mutableStateOf(libraryState.searchQuery) }
    LaunchedEffect(libraryState.searchQuery) {
        if (libraryState.searchQuery != searchInput && libraryState.searchQuery.isEmpty()) {
            searchInput = ""
        }
    }

    // Debounced live search so typing smoothly queries the backend without spamming every keystroke
    LaunchedEffect(searchInput) {
        if (searchInput != libraryState.searchQuery) {
            delay(260L)
            onSearchQueryChange(searchInput.trim())
        }
    }

    val gridState = rememberLazyGridState()
    val shouldTriggerLoadMore by remember(
        libraryState.items.size,
        libraryState.hasMore,
        libraryState.isLoading,
        libraryState.isLoadingMore
    ) {
        derivedStateOf {
            if (!libraryState.hasMore || libraryState.isLoading || libraryState.isLoadingMore) {
                false
            } else {
                val total = gridState.layoutInfo.totalItemsCount
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                total > 0 && lastVisible >= total - 4
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            onLoadMore()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AgentColors.Background)
            .testTag("agent_library_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp)
        ) {
            // Top bar: Back button + Library title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(AgentColors.Surface1)
                        .clickable(role = Role.Button, onClick = onBackClick)
                        .testTag("agent_library_back_button")
                        .semantics { contentDescription = "Back from library" },
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.BACK,
                        modifier = Modifier.size(20.dp),
                        color = AgentColors.Text
                    )
                }
                Text(
                    text = "Library",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.Text
                )
            }

            // Segmented Filter: All | Photos | Files
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryFilterChip(
                    label = "All",
                    selected = libraryState.filterKind.equals("all", ignoreCase = true),
                    testTag = "agent_library_filter_all",
                    onClick = { onSelectFilter("all") }
                )
                LibraryFilterChip(
                    label = "Photos",
                    selected = libraryState.filterKind.equals("photo", ignoreCase = true),
                    testTag = "agent_library_filter_photo",
                    onClick = { onSelectFilter("photo") }
                )
                LibraryFilterChip(
                    label = "Files",
                    selected = libraryState.filterKind.equals("file", ignoreCase = true),
                    testTag = "agent_library_filter_file",
                    onClick = { onSelectFilter("file") }
                )
            }

            // Main content body: Loading | Error | Empty | 2-Column Grid
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    libraryState.isLoading && libraryState.items.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 96.dp)
                                .testTag("agent_library_loading"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                        ) {
                            CircularProgressIndicator(
                                color = AgentColors.Positive,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Loading library…",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.sp,
                                color = AgentColors.Muted
                            )
                        }
                    }

                    !libraryState.errorMessage.isNullOrBlank() && libraryState.items.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = 96.dp)
                                .testTag("agent_library_error"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
                        ) {
                            Text(
                                text = libraryState.errorMessage,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                color = AgentColors.Muted,
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 104.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(AgentColors.Text)
                                    .clickable(role = Role.Button, onClick = onRetry)
                                    .padding(horizontal = 22.dp, vertical = 12.dp)
                                    .testTag("agent_library_retry_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Retry",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.InvertedText
                                )
                            }
                        }
                    }

                    libraryState.items.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp)
                                .padding(bottom = 96.dp)
                                .testTag("agent_library_empty"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(AgentColors.Surface1),
                                contentAlignment = Alignment.Center
                            ) {
                                AgentLibraryGridGlyph(
                                    modifier = Modifier.size(24.dp),
                                    color = AgentColors.Muted
                                )
                            }
                            Text(
                                text = if (libraryState.searchQuery.isNotBlank()) {
                                    "No matching uploads"
                                } else {
                                    "Your library is empty"
                                },
                                fontFamily = AgentInterFontFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (libraryState.searchQuery.isNotBlank()) {
                                    "Try a different search or filter."
                                } else {
                                    "Photos and files you upload to chat will appear here so you can reuse them anytime."
                                },
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = AgentColors.Muted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = gridState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("agent_library_grid"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 92.dp)
                        ) {
                            items(
                                items = libraryState.items,
                                key = { it.effectiveUploadId.ifBlank { it.effectiveFileName } }
                            ) { item ->
                                val itemId = item.effectiveUploadId
                                val isSelected = itemId in libraryState.selectedUploadIds
                                AgentLibraryGridTile(
                                    item = item,
                                    isSelected = isSelected,
                                    onToggleSelect = { onToggleSelect(itemId) },
                                    onResolveFreshUpload = onResolveFreshUpload
                                )
                            }

                            if (libraryState.isLoadingMore) {
                                item(span = { GridItemSpan(2) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = AgentColors.Positive,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            } else if (libraryState.hasMore) {
                                item(span = { GridItemSpan(2) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 44.dp)
                                                .clip(RoundedCornerShape(22.dp))
                                                .background(AgentColors.Surface2)
                                                .clickable(role = Role.Button, onClick = onLoadMore)
                                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                                .testTag("agent_library_load_more"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Load more",
                                                fontFamily = AgentInterFontFamily,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = AgentColors.Text
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom floating search bar + "Add N" action pill (visible ONLY when >= 1 selected)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(AgentColors.Surface2)
                    .border(1.dp, AgentColors.ComposerBorder, RoundedCornerShape(26.dp))
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (searchInput.isEmpty()) {
                    Text(
                        text = "Search library",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        color = AgentColors.Muted
                    )
                }
                BasicTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        color = AgentColors.Text
                    ),
                    cursorBrush = SolidColor(AgentColors.Positive),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { onSearchQueryChange(searchInput.trim()) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("agent_library_search_input")
                )
            }

            val selectedCount = libraryState.selectedUploadIds.size
            if (selectedCount > 0) {
                Box(
                    modifier = Modifier
                        .height(52.dp)
                        .defaultMinSize(minWidth = 88.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(AgentColors.Text)
                        .clickable(role = Role.Button, onClick = onConfirmAddSelected)
                        .padding(horizontal = 20.dp)
                        .testTag("agent_library_add_button")
                        .semantics { contentDescription = "Add $selectedCount selected items" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Add $selectedCount",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.InvertedText
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) AgentColors.Text else AgentColors.Surface2)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) AgentColors.InvertedText else AgentColors.Text
        )
    }
}

@Composable
private fun AgentLibraryGridTile(
    item: AgentLibraryUploadItem,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val itemId = item.effectiveUploadId
    val displayName = item.effectiveFileName
    val displayMime = item.effectiveMimeType
    val displaySize = item.effectiveByteSize
    var resolvedThumbUrl by remember(itemId, item.effectiveThumbUrl, item.effectiveDownloadUrl) {
        mutableStateOf(item.effectiveThumbUrl ?: item.effectiveDownloadUrl)
    }
    var refreshedOnce by remember(itemId) { mutableStateOf(false) }

    val tileShape = RoundedCornerShape(26.dp)
    val borderMod = if (isSelected) {
        Modifier.border(3.dp, AgentColors.Text, tileShape)
    } else {
        Modifier.border(1.dp, AgentColors.ComposerBorder, tileShape)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(tileShape)
            .background(AgentColors.Surface1)
            .then(borderMod)
            .clickable(role = Role.Checkbox, onClick = onToggleSelect)
            .testTag("agent_library_item_$itemId")
            .semantics {
                contentDescription = "$displayName, ${if (isSelected) "selected" else "not selected"}"
            }
    ) {
        if (item.isPhoto && !resolvedThumbUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(resolvedThumbUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(AgentColors.Surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.PHOTO,
                            modifier = Modifier.size(24.dp),
                            color = AgentColors.Muted
                        )
                    }
                },
                error = {
                    LaunchedEffect(itemId, refreshedOnce) {
                        if (!refreshedOnce && itemId.isNotBlank() && onResolveFreshUpload != null) {
                            refreshedOnce = true
                            val fresh = onResolveFreshUpload(itemId)
                            val nextUrl = fresh?.effectiveThumbUrl ?: fresh?.effectiveDownloadUrl
                            if (!nextUrl.isNullOrBlank() && nextUrl != resolvedThumbUrl) {
                                resolvedThumbUrl = nextUrl
                            }
                        }
                    }
                    LibraryPhotoPlaceholder(filename = displayName)
                }
            )
            // Subtle bottom label scrim for readability
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.44f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = displayName,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (item.isPhoto) {
            LaunchedEffect(itemId) {
                if (!refreshedOnce && itemId.isNotBlank() && onResolveFreshUpload != null) {
                    refreshedOnce = true
                    scope.launch {
                        val fresh = onResolveFreshUpload(itemId)
                        val nextUrl = fresh?.effectiveThumbUrl ?: fresh?.effectiveDownloadUrl
                        if (!nextUrl.isNullOrBlank()) {
                            resolvedThumbUrl = nextUrl
                        }
                    }
                }
            }
            LibraryPhotoPlaceholder(filename = displayName)
        } else {
            // Document / File tile: clear icon + badge, filename, file type & size
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AgentColors.Surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.FILE,
                            modifier = Modifier.size(19.dp),
                            color = AgentColors.Text
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AgentColors.Surface2)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = formatPartBFileTypeBadge(displayName, displayMime),
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Muted
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = displayName,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(formatPartBFileTypeBadge(displayName, displayMime))
                            val sz = formatPartBFileSize(displaySize)
                            if (sz.isNotBlank()) {
                                append(" · ")
                                append(sz)
                            }
                        },
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Top-right circular multi-select checkmark indicator
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    if (isSelected) AgentColors.Text else Color.Black.copy(alpha = 0.36f)
                )
                .border(
                    width = 2.dp,
                    color = if (isSelected) AgentColors.Text else Color.White.copy(alpha = 0.72f),
                    shape = CircleShape
                )
                .testTag("agent_library_check_$itemId"),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.CHECK,
                    modifier = Modifier.size(15.dp),
                    color = AgentColors.InvertedText,
                    strokeWidthDp = 2.4.dp
                )
            }
        }
    }
}

@Composable
private fun LibraryPhotoPlaceholder(filename: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AgentColors.Surface2)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AgentColors.Surface3),
            contentAlignment = Alignment.Center
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.PHOTO,
                modifier = Modifier.size(20.dp),
                color = AgentColors.Muted
            )
        }
        Text(
            text = filename,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================================================================
// Part B — 3. Full-Screen Zoomable Image Viewer Dialog
// ============================================================================

/**
 * Full-screen zoomable image preview dialog for tapping images in the composer or conversation history.
 * Supports pinch-to-zoom, pan, double-tap zoom toggle, local URIs/temp files, remote signed URLs,
 * and automatic 1x signed-URL refresh on load failure.
 */
@Composable
fun AgentZoomableImageViewerDialog(
    attachment: AgentAttachment,
    onDismiss: () -> Unit,
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scale by remember(attachment.id) { mutableFloatStateOf(1f) }
    var offset by remember(attachment.id) { mutableStateOf(Offset.Zero) }
    var remoteUrl by remember(attachment.id, attachment.effectivePreviewUrl) {
        mutableStateOf(attachment.effectivePreviewUrl)
    }
    var hasRetriedUrl by remember(attachment.id) { mutableStateOf(false) }
    var loadFailed by remember(attachment.id) { mutableStateOf(false) }
    var reloadNonce by remember(attachment.id) { mutableIntStateOf(0) }

    val localBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        key1 = attachment.localTempFilePath,
        key2 = attachment.uriString
    ) {
        value = withContext(Dispatchers.IO) {
            loadLocalBitmapForPreview(context, attachment, maxDimPx = 1600)?.asImageBitmap()
        }
    }

    // If neither local bitmap nor remote URL is present yet, try resolving fresh signed URL once
    LaunchedEffect(attachment.id, localBitmap, remoteUrl) {
        val uid = attachment.effectiveUploadId
        if (localBitmap == null && remoteUrl.isNullOrBlank() && !uid.isNullOrBlank() && !hasRetriedUrl && onResolveFreshUpload != null) {
            hasRetriedUrl = true
            val fresh = onResolveFreshUpload(uid)
            val nextUrl = fresh?.downloadUrl?.takeIf { it.isNotBlank() }
                ?: fresh?.thumbUrl?.takeIf { it.isNotBlank() }
            if (!nextUrl.isNullOrBlank()) {
                remoteUrl = nextUrl
                loadFailed = false
            } else {
                loadFailed = true
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .testTag("agent_image_viewer_dialog")
        ) {
            // Zoomable / pannable canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(attachment.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(attachment.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + pan.x).coerceIn(-600f * newScale, 600f * newScale),
                                    y = (offset.y + pan.y).coerceIn(-600f * newScale, 600f * newScale)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    localBitmap != null -> {
                        Image(
                            bitmap = localBitmap!!,
                            contentDescription = attachment.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                                .testTag("agent_image_viewer_content")
                        )
                    }

                    !remoteUrl.isNullOrBlank() && !loadFailed -> {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(remoteUrl)
                                .setParameter("reload", reloadNonce)
                                .crossfade(true)
                                .build(),
                            contentDescription = attachment.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                                .testTag("agent_image_viewer_content"),
                            loading = {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        color = AgentColors.Positive,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            },
                            error = {
                                LaunchedEffect(remoteUrl, hasRetriedUrl) {
                                    val uid = attachment.effectiveUploadId
                                    if (!hasRetriedUrl && !uid.isNullOrBlank() && onResolveFreshUpload != null) {
                                        hasRetriedUrl = true
                                        val fresh = onResolveFreshUpload(uid)
                                        val nextUrl = fresh?.downloadUrl?.takeIf { it.isNotBlank() }
                                            ?: fresh?.thumbUrl?.takeIf { it.isNotBlank() }
                                        if (!nextUrl.isNullOrBlank() && nextUrl != remoteUrl) {
                                            remoteUrl = nextUrl
                                            reloadNonce += 1
                                        } else {
                                            loadFailed = true
                                        }
                                    } else {
                                        loadFailed = true
                                    }
                                }
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        color = AgentColors.Positive,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .padding(32.dp)
                                .testTag("agent_image_viewer_unavailable"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Preview unavailable",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = "This image could not be loaded right now.",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center
                            )
                            val uid = attachment.effectiveUploadId
                            if (!uid.isNullOrBlank() && onResolveFreshUpload != null) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(Color.White)
                                        .clickable(role = Role.Button) {
                                            scope.launch {
                                                loadFailed = false
                                                val fresh = onResolveFreshUpload(uid)
                                                val nextUrl = fresh?.downloadUrl?.takeIf { it.isNotBlank() }
                                                    ?: fresh?.thumbUrl?.takeIf { it.isNotBlank() }
                                                if (!nextUrl.isNullOrBlank()) {
                                                    remoteUrl = nextUrl
                                                    reloadNonce += 1
                                                } else {
                                                    loadFailed = true
                                                }
                                            }
                                        }
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                        .testTag("agent_image_viewer_retry"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Retry",
                                        fontFamily = AgentInterFontFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.Black
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Top bar with filename + close button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = attachment.name,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .testTag("agent_image_viewer_close")
                        .semantics { contentDescription = "Close image preview" },
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CLOSE,
                        modifier = Modifier.size(18.dp),
                        color = Color.White
                    )
                }
            }
        }
    }
}

// ============================================================================
// Shared Part B File Formatting & Local Bitmap Decoding Helpers
// ============================================================================

internal fun formatPartBFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return ""
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%d KB", (bytes / 1024L).coerceAtLeast(1L))
        else -> "$bytes B"
    }
}

internal fun formatPartBFileTypeBadge(fileName: String, mimeType: String?): String {
    val ext = fileName.substringAfterLast('.', "").trim().uppercase(Locale.US)
    if (ext.isNotEmpty() && ext.length <= 5 && ext != fileName.uppercase(Locale.US)) {
        return ext
    }
    return when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US)) {
        "application/pdf" -> "PDF"
        "text/plain" -> "TXT"
        "text/markdown" -> "MD"
        "text/csv" -> "CSV"
        "application/rtf", "text/rtf" -> "RTF"
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "DOCX"
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "XLSX"
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "PPTX"
        "image/png" -> "PNG"
        "image/webp" -> "WEBP"
        "image/jpeg" -> "JPG"
        else -> "FILE"
    }
}

internal fun loadLocalBitmapForPreview(
    context: android.content.Context,
    attachment: AgentAttachment,
    maxDimPx: Int = 512
): android.graphics.Bitmap? {
    return runCatching {
        val tempFile = attachment.localTempFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val bytes = when {
            tempFile != null -> tempFile.readBytes()
            !attachment.uriString.isNullOrBlank() && attachment.uriString.startsWith("file://") -> {
                val f = File(android.net.Uri.parse(attachment.uriString).path ?: return null)
                if (f.exists() && f.length() > 0L) f.readBytes() else return null
            }
            !attachment.uriString.isNullOrBlank() && attachment.uriString.startsWith("content://") -> {
                context.contentResolver.openInputStream(android.net.Uri.parse(attachment.uriString))?.use { it.readBytes() }
            }
            else -> null
        } ?: return null

        AgentAttachmentMediaHelper.decodeBitmapWithExifOrientation(bytes, maxDimPx)
    }.getOrNull()
}
