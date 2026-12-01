package com.example.ui.screens

import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.CalculatorRegistry
import com.example.data.db.CalculationHistory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class HistoryCategoryFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    FINANCE("Finance"),
    BUSINESS("Business"),
    EVERYDAY("Everyday")
}

/**
 * Classifies all 11 DexCalc calculators into the HTML History categories.
 */
fun historyCategoryForCalculator(calculatorType: String): HistoryCategoryFilter {
    return when (calculatorType.uppercase(Locale.US)) {
        "CURRENCY", "SALARY", "TAX", "COMPOUND", "LOAN", "MORTGAGE" -> HistoryCategoryFilter.FINANCE
        "MARGIN", "ROI", "BREAKEVEN" -> HistoryCategoryFilter.BUSINESS
        "DISCOUNT", "PERCENTAGE" -> HistoryCategoryFilter.EVERYDAY
        else -> HistoryCategoryFilter.FINANCE
    }
}

enum class HistoryActionIcon {
    SEARCH,
    CLEAR,
    MORE,
    REPEAT,
    STAR,
    COPY,
    SHARE,
    TRASH
}

data class ParsedHistoryDisplay(
    val heroValue: String,
    val caption: String
)

fun parseHistoryDisplay(item: CalculationHistory): ParsedHistoryDisplay {
    val summary = item.resultSummary.trim()
    val colonIdx = summary.indexOf(':')
    return if (colonIdx > 0 && colonIdx < summary.length - 1) {
        val beforeColon = summary.substring(0, colonIdx).trim()
        val afterColon = summary.substring(colonIdx + 1).trim()
        val hero = item.resultJson.trim().ifBlank { afterColon }.ifBlank { summary }
        val caption = when {
            beforeColon.isNotBlank() && !beforeColon.equals(hero, ignoreCase = true) -> beforeColon
            item.inputsJson.isNotBlank() -> item.inputsJson.trim()
            else -> ""
        }
        ParsedHistoryDisplay(heroValue = hero, caption = caption)
    } else {
        val hero = item.resultJson.trim().ifBlank { summary }
        val caption = when {
            summary.isNotBlank() && !summary.equals(hero, ignoreCase = true) -> summary
            item.inputsJson.isNotBlank() -> item.inputsJson.trim()
            else -> ""
        }
        ParsedHistoryDisplay(heroValue = hero, caption = caption)
    }
}

@Composable
fun HistoryActionVectorIcon(
    icon: HistoryActionIcon,
    tint: Color,
    size: Dp = 20.dp,
    filled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val paths = remember(icon) {
        val pathStrings = when (icon) {
            HistoryActionIcon.SEARCH -> listOf("M21 21L16.7 16.7")
            HistoryActionIcon.CLEAR -> listOf("M18 6L6 18", "M6 6L18 18")
            HistoryActionIcon.MORE -> emptyList()
            HistoryActionIcon.REPEAT -> listOf("M3 12A9 9 0 1 0 6 5.3L3 8", "M3 3V8H8")
            HistoryActionIcon.STAR -> listOf("M12 2L15.1 8.3L22 9.3L17 14.2L18.2 21L12 17.7L5.8 21L7 14.2L2 9.3L8.9 8.3Z")
            HistoryActionIcon.COPY -> listOf("M5 15V5A2 2 0 0 1 7 3H15")
            HistoryActionIcon.SHARE -> listOf(
                "M12 3V15",
                "M8 7L12 3L16 7",
                "M5 13V19A2 2 0 0 0 7 21H17A2 2 0 0 0 19 19V13"
            )
            HistoryActionIcon.TRASH -> listOf("M3 6H21", "M8 6V4H16V6", "M6 6L7 21H17L18 6")
        }
        pathStrings.map { PathParser().parsePathString(it).toPath() }
    }

    Canvas(modifier = modifier.size(size)) {
        val scaleX = this.size.width / 24f
        val scaleY = this.size.height / 24f
        val strokeWidth = if (icon == HistoryActionIcon.MORE) 3f * scaleX else 1.9f * scaleX
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (icon) {
            HistoryActionIcon.SEARCH -> {
                drawCircle(
                    color = tint,
                    radius = 7f * scaleX,
                    center = Offset(11f * scaleX, 11f * scaleY),
                    style = stroke
                )
            }
            HistoryActionIcon.MORE -> {
                val r = 1.45f * scaleX
                drawCircle(color = tint, radius = r, center = Offset(12f * scaleX, 5f * scaleY))
                drawCircle(color = tint, radius = r, center = Offset(12f * scaleX, 12f * scaleY))
                drawCircle(color = tint, radius = r, center = Offset(12f * scaleX, 19f * scaleY))
            }
            HistoryActionIcon.COPY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(9f * scaleX, 9f * scaleY),
                    size = Size(12f * scaleX, 12f * scaleY),
                    cornerRadius = CornerRadius(2f * scaleX, 2f * scaleY),
                    style = stroke
                )
            }
            else -> Unit
        }

        val matrix = Matrix().apply { setScale(scaleX, scaleY) }
        paths.forEach { parsedPath ->
            val androidPath = android.graphics.Path()
            parsedPath.asAndroidPath().transform(matrix, androidPath)
            val composePath = androidPath.asComposePath()
            if (filled && icon == HistoryActionIcon.STAR) {
                drawPath(path = composePath, color = tint)
            }
            drawPath(path = composePath, color = tint, style = stroke)
        }
    }
}

@Composable
fun HistoryCalculatorVectorIcon(
    calculatorType: String,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val key = calculatorType.uppercase(Locale.US)
    val paths = remember(key) {
        val pathStrings = when (key) {
            "CURRENCY" -> listOf(
                "M8 3L4 7L8 11",
                "M4 7H20",
                "M16 21L20 17L16 13",
                "M20 17H4"
            )
            "PERCENTAGE" -> listOf("M19 5L5 19")
            "SALARY" -> listOf(
                "M20 7H5A2 2 0 0 1 5 3H18V7Z",
                "M3 5V19A2 2 0 0 0 5 21H20V7"
            )
            "TAX" -> listOf(
                "M5 3V21L8 19L10 21L12 19L14 21L16 19L19 21V3H5Z",
                "M8.5 8.5H15.5",
                "M8.5 12H15.5",
                "M8.5 15.5H12.5"
            )
            "COMPOUND" -> listOf(
                "M3 17L9 11L13 15L21 7",
                "M15 7H21V13"
            )
            "LOAN" -> listOf(
                "M3 21H21",
                "M5 21V10",
                "M9 21V10",
                "M15 21V10",
                "M19 21V10",
                "M3 10L12 4L21 10"
            )
            "MORTGAGE" -> listOf(
                "M3 10L12 3L21 10V20A2 2 0 0 1 19 22H5A2 2 0 0 1 3 20Z"
            )
            "MARGIN" -> listOf(
                "M21 12A9 9 0 1 1 12 3V12Z",
                "M15 3.5A9 9 0 0 1 20.5 9H15Z"
            )
            "ROI" -> listOf(
                "M4 20H20",
                "M6 20V14",
                "M11 20V10",
                "M16 20V5",
                "M13.5 7.5L16 5L18.5 7.5"
            )
            "BREAKEVEN" -> listOf(
                "M12 3V21",
                "M5 21H19",
                "M6 7L3 14A3 3 0 0 0 9 14Z",
                "M18 7L15 14A3 3 0 0 0 21 14Z",
                "M6 7H18"
            )
            "DISCOUNT" -> listOf(
                "M20.6 13.4L13.4 20.6A2 2 0 0 1 10.6 20.6L3 13V3H13L20.6 10.6A2 2 0 0 1 20.6 13.4Z"
            )
            else -> listOf("M5 4H19V20H5Z", "M8 8H16", "M8 13H11", "M13 13H16", "M8 17H11", "M13 17H16")
        }
        pathStrings.map { PathParser().parsePathString(it).toPath() }
    }

    Canvas(modifier = modifier.size(size)) {
        val scaleX = this.size.width / 24f
        val scaleY = this.size.height / 24f
        val stroke = Stroke(width = 1.9f * scaleX, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (key) {
            "PERCENTAGE" -> {
                drawCircle(color = tint, radius = 2.5f * scaleX, center = Offset(6.5f * scaleX, 6.5f * scaleY), style = stroke)
                drawCircle(color = tint, radius = 2.5f * scaleX, center = Offset(17.5f * scaleX, 17.5f * scaleY), style = stroke)
            }
            "SALARY" -> {
                drawCircle(color = tint, radius = 1.05f * scaleX, center = Offset(16f * scaleX, 14f * scaleY))
            }
            "DISCOUNT" -> {
                drawCircle(color = tint, radius = 1.1f * scaleX, center = Offset(7.5f * scaleX, 7.5f * scaleY))
            }
        }

        val matrix = Matrix().apply { setScale(scaleX, scaleY) }
        paths.forEach { parsedPath ->
            val androidPath = android.graphics.Path()
            parsedPath.asAndroidPath().transform(matrix, androidPath)
            drawPath(path = androidPath.asComposePath(), color = tint, style = stroke)
        }
    }
}

@Composable
fun BoxScope.HistoryOverflowMenuOverlay(
    item: CalculationHistory?,
    anchorBounds: Rect?,
    rootBounds: Rect?,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onToggleFavorite: (CalculationHistory) -> Unit,
    onCopyResult: (CalculationHistory) -> Unit,
    onShareResult: (CalculationHistory) -> Unit,
    onDeleteItem: (CalculationHistory) -> Unit
) {
    val visible = item != null
    if (visible) {
        BackHandler { onDismiss() }
    }

    val density = LocalDensity.current
    val menuWidthDp = 230.dp
    val approxMenuHeightPx = with(density) { 208.dp.toPx() }
    val menuWidthPx = with(density) { menuWidthDp.toPx() }
    val marginEdgePx = with(density) { 12.dp.toPx() }
    val gapPx = with(density) { 4.dp.toPx() }

    val (offsetPx, openUpward) = remember(anchorBounds, rootBounds, visible) {
        if (anchorBounds == null || rootBounds == null) {
            IntOffset(0, 0) to false
        } else {
            val relBottom = anchorBounds.bottom - rootBounds.top
            val relTop = anchorBounds.top - rootBounds.top
            val rootHeight = rootBounds.height
            val rootWidth = rootBounds.width
            val up = relBottom > rootHeight - with(density) { 260.dp.toPx() }
            val desiredTop = if (up) {
                (relTop - approxMenuHeightPx - gapPx).coerceAtLeast(marginEdgePx)
            } else {
                (relBottom + gapPx).coerceAtMost((rootHeight - approxMenuHeightPx - marginEdgePx).coerceAtLeast(marginEdgePx))
            }
            val relRight = anchorBounds.right - rootBounds.left + with(density) { 4.dp.toPx() }
            val desiredLeft = (relRight - menuWidthPx)
                .coerceIn(marginEdgePx, (rootWidth - menuWidthPx - marginEdgePx).coerceAtLeast(marginEdgePx))
            IntOffset(desiredLeft.roundToInt(), desiredTop.roundToInt()) to up
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
                .testTag("history_menu_scrim")
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = if (openUpward) TransformOrigin(1f, 1f) else TransformOrigin(1f, 0f),
            animationSpec = tween(180)
        ),
        exit = fadeOut(tween(140)) + scaleOut(
            targetScale = 0.94f,
            transformOrigin = if (openUpward) TransformOrigin(1f, 1f) else TransformOrigin(1f, 0f),
            animationSpec = tween(140)
        ),
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { offsetPx }
            .zIndex(21f)
    ) {
        val current = item
        if (current != null) {
            Column(
                modifier = Modifier
                    .width(menuWidthDp)
                    .shadow(
                        elevation = 24.dp,
                        shape = RoundedCornerShape(24.dp),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.55f)
                    )
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.sheetSurface)
                    .border(
                        width = 1.dp,
                        color = palette.sheetBorder,
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(6.dp)
                    .testTag("history_overflow_menu")
            ) {
                HistoryMenuRow(
                    icon = HistoryActionIcon.STAR,
                    label = if (current.isFavorite) "Remove favorite" else "Favorite",
                    tint = palette.tx,
                    palette = palette,
                    testTag = "history_menu_favorite",
                    onClick = { onToggleFavorite(current) }
                )
                HistoryMenuRow(
                    icon = HistoryActionIcon.COPY,
                    label = "Copy result",
                    tint = palette.tx,
                    palette = palette,
                    testTag = "history_menu_copy",
                    onClick = { onCopyResult(current) }
                )
                HistoryMenuRow(
                    icon = HistoryActionIcon.SHARE,
                    label = "Share result",
                    tint = palette.tx,
                    palette = palette,
                    testTag = "history_menu_share",
                    onClick = { onShareResult(current) }
                )
                HistoryMenuRow(
                    icon = HistoryActionIcon.TRASH,
                    label = "Delete",
                    tint = palette.red,
                    palette = palette,
                    testTag = "history_menu_delete",
                    onClick = { onDeleteItem(current) }
                )
            }
        }
    }
}

@Composable
private fun HistoryMenuRow(
    icon: HistoryActionIcon,
    label: String,
    tint: Color,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val bg = if (isPressed) palette.s2 else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HistoryActionVectorIcon(
            icon = icon,
            tint = tint,
            size = 20.dp
        )
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = tint
            )
        )
    }
}

@Composable
fun BoxScope.HistoryResultDetailSheet(
    item: CalculationHistory?,
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onRepeat: (CalculationHistory) -> Unit,
    onToggleFavorite: (CalculationHistory) -> Unit,
    onCopy: (CalculationHistory) -> Unit,
    onShare: (CalculationHistory) -> Unit,
    onSaveToMyCalculations: ((CalculationHistory) -> Unit)? = null
) {
    val current = item
    val sdf = remember { SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault()) }

    HtmlFloatingBottomSheet(
        visible = current != null,
        palette = palette,
        onDismiss = onDismiss
    ) {
        if (current != null) {
            val calcInfo = remember(current.calculatorType) {
                CalculatorRegistry.getInfo(current.calculatorType)
            }
            val parsed = remember(current.resultSummary, current.resultJson, current.inputsJson) {
                parseHistoryDisplay(current)
            }
            val calcTitle = current.calculatorTitle.ifBlank {
                androidx.compose.ui.res.stringResource(calcInfo.titleRes)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .testTag("history_result_detail_sheet")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(palette.s2),
                        contentAlignment = Alignment.Center
                    ) {
                        HistoryCalculatorVectorIcon(
                            calculatorType = current.calculatorType,
                            tint = palette.tx,
                            size = 20.dp
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = calcTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = MoreSettingsInterFont,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.36).sp,
                                    color = palette.tx
                                )
                            )
                            if (current.isFavorite) {
                                HistoryActionVectorIcon(
                                    icon = HistoryActionIcon.STAR,
                                    tint = palette.amber,
                                    size = 14.dp,
                                    filled = true
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = sdf.format(Date(current.timestamp)),
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.mu
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.s2)
                        .padding(18.dp)
                ) {
                    Text(
                        text = parsed.caption.ifBlank { "Saved result" },
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = parsed.heroValue,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.52).sp,
                            color = palette.tx
                        ),
                        modifier = Modifier.testTag("history_detail_hero_value")
                    )

                    if (current.inputsJson.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = palette.s3, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Inputs",
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.mu
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = current.inputsJson,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.tx
                            ),
                            modifier = Modifier.testTag("history_detail_inputs")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailQuickPill(
                        icon = HistoryActionIcon.STAR,
                        label = if (current.isFavorite) "Favorited" else "Favorite",
                        tint = if (current.isFavorite) palette.amber else palette.tx,
                        filledStar = current.isFavorite,
                        palette = palette,
                        testTag = "history_detail_favorite_button",
                        modifier = Modifier.weight(1f),
                        onClick = { onToggleFavorite(current) }
                    )
                    DetailQuickPill(
                        icon = HistoryActionIcon.COPY,
                        label = "Copy",
                        tint = palette.tx,
                        filledStar = false,
                        palette = palette,
                        testTag = "history_detail_copy_button",
                        modifier = Modifier.weight(1f),
                        onClick = { onCopy(current) }
                    )
                    DetailQuickPill(
                        icon = HistoryActionIcon.SHARE,
                        label = "Share",
                        tint = palette.tx,
                        filledStar = false,
                        palette = palette,
                        testTag = "history_detail_share_button",
                        modifier = Modifier.weight(1f),
                        onClick = { onShare(current) }
                    )
                }

                if (onSaveToMyCalculations != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HtmlActionButton(
                        text = "Save to My Calculations",
                        variant = HtmlButtonVariant.SECONDARY,
                        palette = palette,
                        testTag = "history_detail_save_button",
                        onClick = { onSaveToMyCalculations(current) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                HtmlActionButton(
                    text = "Repeat in Calculator",
                    variant = HtmlButtonVariant.PRIMARY,
                    palette = palette,
                    testTag = "history_detail_repeat_button",
                    onClick = { onRepeat(current) }
                )
            }
        }
    }
}

@Composable
private fun DetailQuickPill(
    icon: HistoryActionIcon,
    label: String,
    tint: Color,
    filledStar: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(palette.s2)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HistoryActionVectorIcon(
            icon = icon,
            tint = tint,
            size = 16.dp,
            filled = filledStar
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
    }
}
