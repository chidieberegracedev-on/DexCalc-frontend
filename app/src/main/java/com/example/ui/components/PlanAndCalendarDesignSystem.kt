package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.PlanType
import com.example.data.db.ScheduleType
import com.example.ui.screens.HtmlActionButton
import com.example.ui.screens.HtmlButtonVariant
import com.example.ui.screens.HtmlFloatingBottomSheet
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSheetHeader
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette
import java.text.SimpleDateFormat
import java.util.*

/**
 * Custom stroke-1.9 round-cap SVG icons strictly for Plan & Calendar screens,
 * matching `dex-design-language` without touching unrelated screens.
 */
enum class PlanCalIconName {
    EDIT,
    REPEAT,
    ARCHIVE,
    UNARCHIVE,
    TARGET,
    TREND,
    CHECKLIST,
    NOTE,
    TASK,
    PAYMENTS,
    WALLET,
    RECEIPT,
    SAVINGS,
    CARD_OFF,
    PIE_CHART,
    BRIEFCASE,
    CLOSE,
    MINUS,
    PLUS_RAW,
    CHEV_LEFT,
    CHEV_UP,
    CHEV_DOWN,
    ARROW_RIGHT,
    ARROW_LEFT,
    BELL_OFF,
    WARNING,
    FOLDER_CLEAR
}

@Composable
fun PlanCalIcon(
    name: PlanCalIconName,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidthFactor: Float = 1.9f,
    contentDescription: String? = null
) {
    val semMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Canvas(modifier = semMod.size(size)) {
        val sx = this.size.width / 24f
        val sy = this.size.height / 24f
        val stroke = Stroke(
            width = strokeWidthFactor * sx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        when (name) {
            PlanCalIconName.EDIT -> {
                drawPlanSvgPath("M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z", tint, stroke, sx, sy)
            }
            PlanCalIconName.REPEAT -> {
                drawPlanSvgPath("m17 2 4 4-4 4", tint, stroke, sx, sy)
                drawPlanSvgPath("M3 11v-1a4 4 0 0 1 4-4h14", tint, stroke, sx, sy)
                drawPlanSvgPath("m7 22-4-4 4-4", tint, stroke, sx, sy)
                drawPlanSvgPath("M21 13v1a4 4 0 0 1-4 4H3", tint, stroke, sx, sy)
            }
            PlanCalIconName.ARCHIVE -> {
                drawPlanSvgRoundRect(2f, 3f, 20f, 5f, 1.5f, tint, stroke, sx, sy)
                drawPlanSvgPath("M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8M10 12h4", tint, stroke, sx, sy)
            }
            PlanCalIconName.UNARCHIVE -> {
                drawPlanSvgRoundRect(2f, 3f, 20f, 5f, 1.5f, tint, stroke, sx, sy)
                drawPlanSvgPath("M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8M12 17v-6M9 14l3-3 3 3", tint, stroke, sx, sy)
            }
            PlanCalIconName.TARGET -> {
                drawPlanSvgCircle(12f, 12f, 9f, tint, stroke, sx)
                drawPlanSvgCircle(12f, 12f, 5f, tint, stroke, sx)
                drawPlanSvgCircle(12f, 12f, 1.2f, tint, stroke, sx)
            }
            PlanCalIconName.TREND -> {
                drawPlanSvgPath("M22 7 13.5 15.5 8.5 10.5 2 17M16 7h6v6", tint, stroke, sx, sy)
            }
            PlanCalIconName.CHECKLIST -> {
                drawPlanSvgPath("m3 7 2 2 4-4M13 7h8M3 17l2 2 4-4M13 17h8", tint, stroke, sx, sy)
            }
            PlanCalIconName.NOTE -> {
                drawPlanSvgPath("M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9zM14 3v6h6M8 13h8M8 17h5", tint, stroke, sx, sy)
            }
            PlanCalIconName.TASK -> {
                drawPlanSvgCircle(12f, 12f, 9f, tint, stroke, sx)
                drawPlanSvgPath("m9 12 2 2 4-4", tint, stroke, sx, sy)
            }
            PlanCalIconName.PAYMENTS -> {
                drawPlanSvgRoundRect(2f, 6f, 20f, 12f, 2f, tint, stroke, sx, sy)
                drawPlanSvgCircle(12f, 12f, 2.5f, tint, stroke, sx)
                drawPlanSvgPath("M6 12h.01M18 12h.01", tint, stroke, sx, sy)
            }
            PlanCalIconName.WALLET -> {
                drawPlanSvgPath("M20 7H5a2 2 0 0 1 0-4h13v4zM3 5v14a2 2 0 0 0 2 2h15V7M16 14h.01", tint, stroke, sx, sy)
            }
            PlanCalIconName.RECEIPT -> {
                drawPlanSvgPath("M4 2v20l3-2 3 2 2-2 2 2 3-2 3 2V2l-3 2-3-2-2 2-2-2-3 2zM8 8h8M8 12h8M8 16h5", tint, stroke, sx, sy)
            }
            PlanCalIconName.SAVINGS -> {
                drawPlanSvgCircle(12f, 13f, 8f, tint, stroke, sx)
                drawPlanSvgPath("M12 9v8M14.5 11a2.2 2.2 0 0 0-2.5-1.5c-1.4 0-2.5.8-2.5 1.8s1 1.6 2.5 1.8c1.5.2 2.5.8 2.5 1.9s-1.1 1.8-2.5 1.8A2.3 2.3 0 0 1 9.5 15.3", tint, stroke, sx, sy)
            }
            PlanCalIconName.CARD_OFF -> {
                drawPlanSvgRoundRect(2f, 5f, 20f, 14f, 2f, tint, stroke, sx, sy)
                drawPlanSvgPath("M2 10h20M7 15h4", tint, stroke, sx, sy)
            }
            PlanCalIconName.PIE_CHART -> {
                drawPlanSvgPath("M21.2 15.9A9.5 9.5 0 1 1 8.1 2.8M22 12A10 10 0 0 0 12 2v10z", tint, stroke, sx, sy)
            }
            PlanCalIconName.BRIEFCASE -> {
                drawPlanSvgRoundRect(2f, 7f, 20f, 14f, 2f, tint, stroke, sx, sy)
                drawPlanSvgPath("M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16", tint, stroke, sx, sy)
            }
            PlanCalIconName.CLOSE -> {
                drawPlanSvgPath("M18 6 6 18M6 6l12 12", tint, stroke, sx, sy)
            }
            PlanCalIconName.MINUS -> {
                drawPlanSvgPath("M5 12h14", tint, stroke, sx, sy)
            }
            PlanCalIconName.PLUS_RAW -> {
                drawPlanSvgPath("M12 5v14M5 12h14", tint, stroke, sx, sy)
            }
            PlanCalIconName.CHEV_LEFT -> {
                drawPlanSvgPath("m15 18-6-6 6-6", tint, stroke, sx, sy)
            }
            PlanCalIconName.CHEV_UP -> {
                drawPlanSvgPath("m18 15-6-6-6 6", tint, stroke, sx, sy)
            }
            PlanCalIconName.CHEV_DOWN -> {
                drawPlanSvgPath("m6 9 6 6 6-6", tint, stroke, sx, sy)
            }
            PlanCalIconName.ARROW_RIGHT -> {
                drawPlanSvgPath("M5 12h14M13 6l6 6-6 6", tint, stroke, sx, sy)
            }
            PlanCalIconName.ARROW_LEFT -> {
                drawPlanSvgPath("m12 19-7-7 7-7M19 12H5", tint, stroke, sx, sy)
            }
            PlanCalIconName.BELL_OFF -> {
                drawPlanSvgPath("M8.7 3A6 6 0 0 1 18 8a21.3 21.3 0 0 0 .6 5M17 17H3s3-2 3-9a4.67 4.67 0 0 1 .3-1.7M10.3 21a1.94 1.94 0 0 0 3.4 0M2 2l20 20", tint, stroke, sx, sy)
            }
            PlanCalIconName.WARNING -> {
                drawPlanSvgPath("M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0zM12 9v4M12 17h.01", tint, stroke, sx, sy)
            }
            PlanCalIconName.FOLDER_CLEAR -> {
                drawPlanSvgRoundRect(3f, 4f, 18f, 18f, 2f, tint, stroke, sx, sy)
                drawPlanSvgPath("M16 2v4M8 2v4M3 10h18M9 16l2 2 4-4", tint, stroke, sx, sy)
            }
        }
    }
}

private fun DrawScope.drawPlanSvgPath(
    pathData: String,
    tint: Color,
    stroke: Stroke,
    scaleX: Float,
    scaleY: Float
) {
    val parsed = PathParser().parsePathString(pathData).toPath()
    val matrix = androidx.compose.ui.graphics.Matrix().apply {
        scale(scaleX, scaleY)
    }
    parsed.transform(matrix)
    drawPath(path = parsed, color = tint, style = stroke)
}

private fun DrawScope.drawPlanSvgCircle(
    cx: Float,
    cy: Float,
    r: Float,
    tint: Color,
    stroke: Stroke,
    scale: Float
) {
    drawCircle(
        color = tint,
        radius = r * scale,
        center = Offset(cx * scale, cy * scale),
        style = stroke
    )
}

private fun DrawScope.drawPlanSvgRoundRect(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    rx: Float,
    tint: Color,
    stroke: Stroke,
    scaleX: Float,
    scaleY: Float
) {
    drawRoundRect(
        color = tint,
        topLeft = Offset(x * scaleX, y * scaleY),
        size = Size(width * scaleX, height * scaleY),
        cornerRadius = CornerRadius(rx * scaleX, rx * scaleY),
        style = stroke
    )
}

fun planTypeIconName(type: PlanType): PlanCalIconName = when (type) {
    PlanType.FINANCIAL_PLAN -> PlanCalIconName.WALLET
    PlanType.TAX_PLAN -> PlanCalIconName.RECEIPT
    PlanType.SAVINGS_PLAN -> PlanCalIconName.SAVINGS
    PlanType.DEBT_PAYOFF -> PlanCalIconName.CARD_OFF
    PlanType.MONTHLY_BUDGET -> PlanCalIconName.PIE_CHART
    PlanType.BUSINESS_PLAN -> PlanCalIconName.BRIEFCASE
    PlanType.CUSTOM -> PlanCalIconName.TARGET
}

fun scheduleTypeIconName(type: ScheduleType): PlanCalIconName = when (type) {
    ScheduleType.TASK -> PlanCalIconName.TASK
    ScheduleType.REMINDER -> PlanCalIconName.TARGET
    ScheduleType.EVENT -> PlanCalIconName.FOLDER_CLEAR
    ScheduleType.FINANCIAL_DATE -> PlanCalIconName.PAYMENTS
}

/**
 * Standard `--s1`, 28.dp radius card with 18.dp padding, zero drop shadows and zero outlines.
 */
@Composable
fun DexSurfaceCard(
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    cornerRadius: Dp = 28.dp,
    backgroundColor: Color = palette.s1,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "cardScale"
    )
    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
    } else Modifier

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(cornerRadius))
            .background(backgroundColor)
            .then(clickMod)
            .padding(padding),
        content = content
    )
}

/**
 * 60.dp (or compact) pill CTA button per `dex-design-language` Section 2 & 3.
 */
@Composable
fun DexPrimaryPillButton(
    text: String,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 60.dp,
    variant: HtmlButtonVariant = HtmlButtonVariant.PRIMARY,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "pillBtnScale"
    )

    val (bgColor, fgColor) = when (variant) {
        HtmlButtonVariant.PRIMARY -> palette.tx to palette.bg
        HtmlButtonVariant.SECONDARY -> palette.s2 to palette.tx
        HtmlButtonVariant.DARK -> palette.proBtnBg to palette.proBtnText
        HtmlButtonVariant.DANGER -> palette.red to palette.bg
    }

    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.35f)
            .clip(RoundedCornerShape(height / 2))
            .background(bgColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .then(tagMod)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            leadingIcon(fgColor)
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor
            )
        )
    }
}

/**
 * Pill search input: `--s1`, focus -> `--s2` + `1.5.dp` `--s3` border.
 */
@Composable
fun DexPillSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bgColor = if (isFocused) palette.s2 else palette.s1
    val borderColor = if (isFocused) palette.s3 else Color.Transparent
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(bgColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(27.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HtmlIcon(
            name = HtmlIconName.SEARCH,
            tint = palette.mu,
            size = 18.dp
        )

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        color = palette.mu
                    )
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                interactionSource = interactionSource,
                cursorBrush = SolidColor(palette.tx),
                textStyle = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.tx
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(tagMod)
            )
        }

        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.s3)
                    .clickable { onValueChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center
            ) {
                PlanCalIcon(
                    name = PlanCalIconName.CLOSE,
                    tint = palette.tx,
                    size = 14.dp
                )
            }
        }
    }
}

/**
 * Pill / rounded input matching Dex Design Language Section 3 ("Inputs").
 */
@Composable
fun DexLabeledInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 56.dp,
    containerColor: Color = palette.s2,
    focusedColor: Color = palette.s2,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    errorText: String? = null,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val hasError = !errorText.isNullOrBlank()

    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(errorText) {
        if (hasError) {
            val sequence = listOf(-8f, 8f, -6f, 6f, -3f, 0f)
            sequence.forEach { target ->
                shakeOffset.animateTo(target, animationSpec = tween(55))
            }
        }
    }

    val shape = if (singleLine) RoundedCornerShape(minHeight / 2) else RoundedCornerShape(22.dp)
    val borderColor = when {
        hasError -> palette.red
        isFocused -> palette.s3
        else -> Color.Transparent
    }
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shakeOffset.value },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                modifier = Modifier.padding(start = 6.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(shape)
                .background(if (isFocused) focusedColor else containerColor)
                .border(1.5.dp, borderColor, shape)
                .padding(horizontal = 18.dp, vertical = if (singleLine) 0.dp else 16.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (leadingIcon != null) {
                Box(modifier = Modifier.padding(top = if (singleLine) 0.dp else 2.dp)) {
                    leadingIcon(palette.mu)
                }
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.inputPlaceholder
                        )
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    interactionSource = interactionSource,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    cursorBrush = SolidColor(palette.tx),
                    textStyle = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.tx
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(tagMod)
                )
            }
        }

        if (hasError) {
            Text(
                text = errorText!!,
                modifier = Modifier.padding(start = 18.dp),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.red
                )
            )
        }
    }
}

/**
 * Selectable pill chip: inverts to `--tx` bg / `--bg` text with `--g` checkmark when active.
 */
@Composable
fun DexFilterChipPill(
    label: String,
    selected: Boolean,
    palette: MoreSettingsPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    unselectedColor: Color = palette.s1,
    showCheckWhenSelected: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "chipScale"
    )
    val bgColor = if (selected) palette.tx else unselectedColor
    val fgColor = if (selected) palette.bg else palette.mu
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(height / 2))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .then(tagMod)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (selected && showCheckWhenSelected) {
            HtmlIcon(
                name = HtmlIconName.CHECK,
                tint = palette.green,
                size = 15.dp
            )
        } else if (leadingIcon != null) {
            leadingIcon(fgColor)
        }

        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fgColor
            )
        )
    }
}

/**
 * 44.dp square rounded-14.dp Date Tile per `dex-design-language`.
 */
@Composable
fun DexDateTile(
    timestampMillis: Long,
    palette: MoreSettingsPalette,
    inverted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val monthText = remember(timestampMillis) {
        SimpleDateFormat("MMM", Locale.getDefault()).format(Date(timestampMillis)).uppercase(Locale.getDefault())
    }
    val dayText = remember(timestampMillis) {
        SimpleDateFormat("d", Locale.getDefault()).format(Date(timestampMillis))
    }

    val bg = if (inverted) palette.tx else palette.s2
    val monthColor = if (inverted) palette.proCardSubtext else palette.mu
    val dayColor = if (inverted) palette.bg else palette.tx

    Column(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = monthText,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                color = monthColor
            )
        )
        Text(
            text = dayText,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 16.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                color = dayColor
            )
        )
    }
}

/**
 * 6.dp Progress bar with `--s2`/`--s3` track and `--g` fill.
 */
@Composable
fun DexProgressBar(
    fraction: Float,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    trackColor: Color = palette.s2,
    fillColor: Color = palette.green
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 500, easing = HtmlSpringEasing),
        label = "progressFill"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor)
    ) {
        if (animatedFraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .clip(RoundedCornerShape(3.dp))
                    .background(fillColor)
            )
        }
    }
}

/**
 * 8.dp stroke circular progress ring starting at 12 o'clock per `dex-design-language` Section 3.
 */
@Composable
fun DexProgressRing(
    fraction: Float,
    palette: MoreSettingsPalette,
    size: Dp = 64.dp,
    strokeWidth: Dp = 7.dp,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 650, easing = HtmlSpringEasing),
        label = "ringProgress"
    )
    val percent = (clamped * 100).toInt()

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = palette.s3,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animated > 0f) {
                drawArc(
                    color = palette.green,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = "$percent%",
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.28).sp,
                color = palette.tx
            )
        )
    }
}

/**
 * Metric tiles grid: `1.3fr : 1fr : 1fr`. Hero tile is inverted (`--tx` bg, `--bg` text).
 */
@Composable
fun DexThreeMetricTilesRow(
    heroLabel: String,
    heroValue: String,
    secondLabel: String,
    secondValue: String,
    thirdLabel: String,
    thirdValue: String,
    palette: MoreSettingsPalette,
    modifier: Modifier = Modifier,
    secondAccent: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1.3fr Hero Tile (Inverted)
        Column(
            modifier = Modifier
                .weight(1.3f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.proCardBg)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = heroLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.proCardSubtext
                )
            )
            Text(
                text = heroValue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.44).sp,
                    color = palette.proCardText
                )
            )
        }

        // 1fr Second Tile
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.s1)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = secondLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = secondValue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = if (secondAccent) palette.green else palette.tx
                )
            )
        }

        // 1fr Third Tile
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.s1)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = thirdLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.mu
                )
            )
            Text(
                text = thirdValue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = palette.tx
                )
            )
        }
    }
}

/**
 * 48.dp touch target circular completion toggle with `--g` disc when checked.
 */
@Composable
fun DexCircleCheckToggle(
    checked: Boolean,
    palette: MoreSettingsPalette,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = if (checked) "Completed" else "Mark complete"
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onToggle)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Checkbox
            },
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.green),
                contentAlignment = Alignment.Center
            ) {
                HtmlIcon(
                    name = HtmlIconName.CHECK,
                    tint = palette.bg,
                    size = 13.dp,
                    strokeWidthFactor = 2.4f
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(1.8.dp, palette.s3, CircleShape)
            )
        }
    }
}

/**
 * Amber warning banner matching `dex-design-language` Section 2:
 * bg `#1F1A10`, border `1px solid #4A3A1C`, text `#D9CDB4`.
 */
@Composable
fun DexWarningCard(
    text: String,
    palette: MoreSettingsPalette,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bgColor = if (palette.isDark) Color(0xFF1F1A10) else Color(0xFFFFF8EB)
    val borderColor = if (palette.isDark) Color(0xFF4A3A1C) else Color(0xFFF0D7A7)
    val textColor = if (palette.isDark) Color(0xFFD9CDB4) else Color(0xFF5F4413)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PlanCalIcon(
            name = PlanCalIconName.WARNING,
            tint = palette.amber,
            size = 18.dp
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                lineHeight = 18.5.sp,
                color = textColor
            )
        )
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.amber.copy(alpha = 0.18f))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.amber
                    )
                )
            }
        }
    }
}

/**
 * Floating-glass destructive confirmation sheet matching `MoreScreen` / `SettingsScreen`.
 */
@Composable
fun BoxScope.DexDeleteConfirmSheet(
    visible: Boolean,
    title: String,
    subtitle: String,
    confirmLabel: String = "Delete",
    palette: MoreSettingsPalette,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    HtmlFloatingBottomSheet(
        visible = visible,
        palette = palette,
        onDismiss = onDismiss
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.dangerIconBg),
                contentAlignment = Alignment.Center
            ) {
                HtmlIcon(
                    name = HtmlIconName.TRASH,
                    tint = palette.red,
                    size = 20.dp
                )
            }
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = palette.tx
                )
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = subtitle,
            modifier = Modifier.padding(horizontal = 8.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 22.5.sp,
                color = palette.mu
            )
        )
        Spacer(modifier = Modifier.height(18.dp))
        HtmlActionButton(
            text = confirmLabel,
            variant = HtmlButtonVariant.DANGER,
            palette = palette,
            onClick = onConfirm,
            testTag = "confirm_delete_button"
        )
        Spacer(modifier = Modifier.height(10.dp))
        HtmlActionButton(
            text = "Cancel",
            variant = HtmlButtonVariant.SECONDARY,
            palette = palette,
            onClick = onDismiss,
            testTag = "cancel_delete_button"
        )
    }
}
