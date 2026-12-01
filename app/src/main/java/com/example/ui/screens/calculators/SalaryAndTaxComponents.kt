package com.example.ui.screens.calculators

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlSpringEasing
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.MoreSettingsPalette

/**
 * 2-option segmented selector matching `.seg` in `DexCalc · Salary and Tax.html`:
 * `.seg { display: flex; background: var(--s2); border-radius: 26px; padding: 4px; height: 52px; margin-bottom: 16px }`
 * `.seg button { flex: 1; border-radius: 22px; font-size: 15px; font-weight: 600; color: var(--mu); text-align: center }`
 * `.seg button.on { background: var(--tx); color: var(--bg) }`
 */
@Composable
internal fun HtmlSegmentedSelector(
    options: List<Pair<String, String>>,
    selectedKey: String,
    palette: MoreSettingsPalette,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "seg_option"
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(palette.s2)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val isSelected = key == selectedKey
            val bg by animateColorAsState(
                targetValue = if (isSelected) palette.tx else Color.Transparent,
                animationSpec = tween(180),
                label = "segBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.bg else palette.mu,
                animationSpec = tween(180),
                label = "segText"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(bg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(key) }
                    )
                    .padding(horizontal = 8.dp)
                    .testTag("${testTagPrefix}_$key"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor
                    )
                )
            }
        }
    }
}

/**
 * Input field matching `.fld` + `.fl` + `.in` in `DexCalc · Salary and Tax.html`:
 * `.fl { font-size: 13px; font-weight: 500; color: var(--mu); margin: 0 4px 8px }`
 * `.in { height: 60px; border-radius: 30px; background: var(--s2); border: 1.5px solid transparent; display: flex; align-items: center; gap: 8px; padding: 0 20px }`
 * `.in.on { background: var(--s3); border-color: #3a3a3e }`
 * `.in i { font-style: normal; color: var(--mu); font-size: 17px; font-weight: 500 }`
 * `.in input { flex: 1; font-size: 18px; font-weight: 600; width: 100% }`
 * `.in input::placeholder { color: #55555a; font-weight: 500 }`
 */
@Composable
internal fun HtmlPillInputField(
    label: String,
    rawValue: String,
    numberFormat: String,
    isActive: Boolean,
    useNativeKeyboard: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    onActivateDexPad: () -> Unit,
    onNativeValueChange: (String) -> Unit,
    onNativeFocusChange: (Boolean) -> Unit,
    onNativeDone: () -> Unit,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    suffix: String? = null,
    placeholder: String = "0",
    focusRequester: FocusRequester? = null
) {
    val activeBorderColor = if (palette.isDark) Color(0xFF3A3A3E) else palette.mu.copy(alpha = 0.45f)
    val placeholderColor = if (palette.isDark) Color(0xFF55555A) else palette.inputPlaceholder

    val containerBg by animateColorAsState(
        targetValue = if (isActive) palette.s3 else palette.s2,
        animationSpec = tween(180),
        label = "pillInBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) activeBorderColor else Color.Transparent,
        animationSpec = tween(180),
        label = "pillInBorder"
    )

    val formattedDisplay = CurrencyFormatUtils.formatDisplayInput(rawValue, numberFormat)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.mu
            )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(containerBg)
                .border(1.5.dp, borderColor, RoundedCornerShape(30.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (!useNativeKeyboard) {
                        onActivateDexPad()
                    } else {
                        runCatching { focusRequester?.requestFocus() }
                    }
                }
                .padding(horizontal = 20.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!prefix.isNullOrEmpty()) {
                Text(
                    text = prefix,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }

            if (!useNativeKeyboard) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formattedDisplay.ifEmpty { placeholder },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("${testTag}_display"),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 18.sp,
                            fontWeight = if (formattedDisplay.isEmpty()) FontWeight.Medium else FontWeight.SemiBold,
                            color = if (formattedDisplay.isEmpty()) placeholderColor else palette.tx
                        )
                    )
                    if (isActive) {
                        FieldBlinkingCaret(color = palette.green)
                    }
                }
            } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (rawValue.isEmpty()) {
                        Text(
                            text = placeholder,
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = placeholderColor
                            )
                        )
                    }
                    val reqMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
                    BasicTextField(
                        value = rawValue,
                        onValueChange = { next ->
                            onNativeValueChange(CurrencyFormatUtils.sanitizeRawInput(next, numberFormat))
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tx
                        ),
                        cursorBrush = SolidColor(palette.green),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onNativeDone() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(reqMod)
                            .onFocusChanged { onNativeFocusChange(it.isFocused) }
                            .testTag("${testTag}_input")
                    )
                }
            }

            if (!suffix.isNullOrEmpty()) {
                Text(
                    text = suffix,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )
            }
        }
    }
}

/**
 * Primary 60.dp Calculate button matching `.btn` in `DexCalc · Salary and Tax.html`:
 * `.btn { height: 60px; width: 100%; border-radius: 30px; font-size: 16px; font-weight: 600; background: var(--tx); color: var(--bg); margin-top: 6px }`
 */
@Composable
internal fun HtmlPrimaryCalculateButton(
    text: String,
    isLoading: Boolean,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(120),
        label = "calcBtnScale"
    )

    Box(
        modifier = modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .height(60.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(30.dp))
            .background(palette.tx)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isLoading,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.5.dp,
                color = palette.bg,
                trackColor = palette.bg.copy(alpha = 0.2f)
            )
        } else {
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.bg
                )
            )
        }
    }
}

/**
 * Dirty inputs amber hint matching `.hint`:
 * `.hint { font-size: 13px; color: var(--am); margin: 12px 6px 0 }`
 */
@Composable
internal fun HtmlDirtyHint(
    visible: Boolean,
    text: String = "Inputs changed. Tap Calculate to update the result.",
    palette: MoreSettingsPalette,
    testTag: String = "calc_dirty_hint"
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + expandVertically(),
        exit = fadeOut(tween(150)) + shrinkVertically()
    ) {
        Text(
            text = text,
            modifier = Modifier
                .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 8.dp)
                .testTag(testTag),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                color = palette.amber
            )
        )
    }
}

/**
 * Inverted light result card matching `.inv` in `DexCalc · Salary and Tax.html`:
 * `.inv { background: var(--tx); color: var(--bg); border-radius: 28px; padding: 20px; margin-top: 18px }`
 * `.inv.stale .big { opacity: .28 }`
 * `.inv .cl { font-size: 13px; font-weight: 500; color: #55555a }`
 * `.big { font-size: 38px; font-weight: 700; letter-spacing: -.03em; margin-top: 6px; white-space: nowrap }`
 * `.big small { font-size: 18px; font-weight: 600; color: #55555a; letter-spacing: 0 }`
 * `.inv .m { font-size: 14px; color: #55555a; margin-top: 6px }`
 * `.acts { display: flex; gap: 8px; margin-top: 16px; padding-top: 14px; border-top: 1px solid #e4e4e6 }`
 */
@Composable
internal fun HtmlInvertedResultCard(
    label: String,
    primaryValue: String,
    primarySuffix: String? = null,
    secondaryMeta: String,
    isStale: Boolean,
    palette: MoreSettingsPalette,
    testTagPrefix: String,
    onCopyClick: () -> Unit,
    onShareClick: () -> Unit,
    onSaveClick: (() -> Unit)? = null,
    statusChip: String? = null,
    showActions: Boolean = true,
    modifier: Modifier = Modifier
) {
    val valueAlpha by animateFloatAsState(
        targetValue = if (isStale) 0.28f else 1f,
        animationSpec = tween(250),
        label = "invBigAlpha"
    )
    val fullLen = primaryValue.length + (primarySuffix?.length ?: 0)
    val bigFontSize = when {
        fullLen > 18 -> 24.sp
        fullLen > 15 -> 28.sp
        fullLen > 12 -> 32.sp
        else -> 38.sp
    }

    Column(
        modifier = modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.proCardBg)
            .padding(20.dp)
            .testTag("${testTagPrefix}_result_card")
    ) {
        if (!statusChip.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.proCardSubtext
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                val chipBg = if (palette.isDark) Color(0xFFE4E4E6) else Color(0xFF2A2A2D)
                val chipText = if (palette.isDark) Color(0xFF2A2A2D) else Color(0xFFE4E4E6)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(chipBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .semantics(mergeDescendants = true) {}
                        .testTag("${testTagPrefix}_status_chip")
                ) {
                    Text(
                        text = statusChip,
                        maxLines = 1,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = chipText
                        )
                    )
                }
            }
        } else {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.proCardSubtext
                )
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = bigFontSize,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.14).sp,
                        color = palette.proCardText
                    )
                ) {
                    append(primaryValue)
                }
                if (!primarySuffix.isNullOrEmpty()) {
                    withStyle(
                        SpanStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.sp,
                            color = palette.proCardSubtext
                        )
                    ) {
                        append(primarySuffix)
                    }
                }
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = valueAlpha }
                .testTag("${testTagPrefix}_result_value")
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = secondaryMeta,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("${testTagPrefix}_result_meta"),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                color = palette.proCardSubtext
            )
        )

        if (showActions) {
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.invDivider)
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResultActionPill(
                    icon = HtmlIconName.COPY,
                    label = "Copy",
                    palette = palette,
                    testTag = "${testTagPrefix}_copy_button",
                    onClick = onCopyClick
                )
                ResultActionPill(
                    icon = HtmlIconName.SHARE,
                    label = "Share",
                    palette = palette,
                    testTag = "${testTagPrefix}_share_button",
                    onClick = onShareClick
                )
                if (onSaveClick != null) {
                    ResultActionPill(
                        icon = HtmlIconName.BOOKMARK,
                        label = "Save",
                        palette = palette,
                        testTag = "${testTagPrefix}_save_button",
                        onClick = onSaveClick
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultActionPill(
    icon: HtmlIconName,
    label: String,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    filled: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "resActScale"
    )

    Row(
        modifier = Modifier
            .height(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(palette.invActionBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        HtmlIcon(
            name = icon,
            tint = palette.proCardText,
            size = 17.dp,
            filled = filled
        )
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.proCardText
            )
        )
    }
}

/**
 * Grouped key-value Breakdown card matching `.card.kvc` + `.kv`:
 * `.kvc { padding: 6px 18px }`
 * `.kv { display: flex; justify-content: space-between; gap: 14px; padding: 14px 0; font-size: 15px }`
 * `.kv + .kv { border-top: 1px solid var(--s2) }`
 */
@Composable
internal fun HtmlKeyValueBreakdownCard(
    rows: List<Pair<String, String>>,
    palette: MoreSettingsPalette,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.s2)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.mu
                    )
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = value,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.tx
                    )
                )
            }
        }
    }
}

/**
 * "What this means" card matching `.card.tx` (`padding: 18px; border-radius: 28px`, `p { font-size: 15px; line-height: 1.55 }`).
 */
@Composable
internal fun HtmlInterpretationCard(
    text: String,
    palette: MoreSettingsPalette,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.s1)
            .padding(18.dp)
            .testTag(testTag)
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 15.sp,
                lineHeight = 23.25.sp,
                fontWeight = FontWeight.Normal,
                color = palette.tx
            )
        )
    }
}

/**
 * Informational recommendation/tip row matching `.note`:
 * `.note { display: flex; gap: 12px; font-size: 14px; line-height: 1.5; color: var(--mu); margin-top: 12px; padding: 0 6px }`
 */
@Composable
internal fun HtmlInfoNoteRow(
    text: String,
    palette: MoreSettingsPalette,
    testTag: String = "calc_info_note",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 12.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        HtmlIcon(
            name = HtmlIconName.INFO,
            tint = palette.mu,
            size = 20.dp,
            modifier = Modifier.padding(top = 2.dp)
        )
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Normal,
                color = palette.mu
            )
        )
    }
}

/**
 * Multi-field floating Dex Numeric Pad matching `.kp` in `DexCalc · Salary and Tax.html`.
 * Displays `"Next"` on the primary tall button when additional required fields remain, or `"Calculate"` on the final field.
 */
@Composable
internal fun BoxScope.HtmlMultiFieldDexNumericPad(
    visible: Boolean,
    fieldTitle: String,
    primaryActionLabel: String,
    decimalLabel: String,
    palette: MoreSettingsPalette,
    testTagPrefix: String,
    onDigit: (String) -> Unit,
    onDecimal: () -> Unit,
    onDelete: () -> Unit,
    onPaste: () -> Unit,
    onPrimaryAction: () -> Unit,
    onCollapse: () -> Unit,
    onSwitchToStandardKeyboard: () -> Unit
) {
    if (visible) {
        BackHandler { onCollapse() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> (fullHeight * 1.25f).toInt() },
            animationSpec = tween(durationMillis = 360, easing = HtmlSpringEasing)
        ) + fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> (fullHeight * 1.25f).toInt() },
            animationSpec = tween(durationMillis = 280, easing = HtmlSpringEasing)
        ) + fadeOut(animationSpec = tween(180)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(12f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(RoundedCornerShape(32.dp))
                .background(palette.sheetSurface)
                .border(
                    width = 1.dp,
                    color = palette.sheetBorder,
                    shape = RoundedCornerShape(32.dp)
                )
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { /* consume taps inside pad */ })
                }
                .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp)
                .testTag("${testTagPrefix}_dex_keypad")
        ) {
            // Header row (.kh)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCollapse)
                        .semantics { contentDescription = "Hide keypad" }
                        .testTag("${testTagPrefix}_keypad_collapse"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.CHEV_DOWN,
                        tint = palette.mu,
                        size = 20.dp
                    )
                }

                Text(
                    text = fieldTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .testTag("${testTagPrefix}_keypad_title"),
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.mu
                    )
                )

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSwitchToStandardKeyboard)
                        .semantics { contentDescription = "Standard keyboard" }
                        .testTag("${testTagPrefix}_keypad_switch_keyboard"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.KEYBOARD,
                        tint = palette.mu,
                        size = 20.dp
                    )
                }
            }

            // 4-column key grid (.kg)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PadKey("1", palette, "${testTagPrefix}_key_1", { onDigit("1") }, Modifier.weight(1f))
                    PadKey("2", palette, "${testTagPrefix}_key_2", { onDigit("2") }, Modifier.weight(1f))
                    PadKey("3", palette, "${testTagPrefix}_key_3", { onDigit("3") }, Modifier.weight(1f))
                    PadDelKey(palette, "${testTagPrefix}_key_del", onDelete, Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PadKey("4", palette, "${testTagPrefix}_key_4", { onDigit("4") }, Modifier.weight(1f))
                    PadKey("5", palette, "${testTagPrefix}_key_5", { onDigit("5") }, Modifier.weight(1f))
                    PadKey("6", palette, "${testTagPrefix}_key_6", { onDigit("6") }, Modifier.weight(1f))
                    PadKey("Paste", palette, "${testTagPrefix}_key_paste", onPaste, Modifier.weight(1f), isMeta = true)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(3f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PadKey("7", palette, "${testTagPrefix}_key_7", { onDigit("7") }, Modifier.weight(1f))
                            PadKey("8", palette, "${testTagPrefix}_key_8", { onDigit("8") }, Modifier.weight(1f))
                            PadKey("9", palette, "${testTagPrefix}_key_9", { onDigit("9") }, Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PadKey(decimalLabel, palette, "${testTagPrefix}_key_decimal", onDecimal, Modifier.weight(1f))
                            PadKey("0", palette, "${testTagPrefix}_key_0", { onDigit("0") }, Modifier.weight(2f))
                        }
                    }

                    val goInteraction = remember { MutableInteractionSource() }
                    val isGoPressed by goInteraction.collectIsPressedAsState()
                    val goScale by animateFloatAsState(
                        targetValue = if (isGoPressed) 0.96f else 1f,
                        animationSpec = tween(110),
                        label = "padGoScale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(116.dp)
                            .graphicsLayer {
                                scaleX = goScale
                                scaleY = goScale
                            }
                            .clip(RoundedCornerShape(27.dp))
                            .background(palette.tx)
                            .clickable(
                                interactionSource = goInteraction,
                                indication = null,
                                onClick = onPrimaryAction
                            )
                            .testTag("${testTagPrefix}_key_go"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = primaryActionLabel,
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = MoreSettingsInterFont,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.bg
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PadKey(
    label: String,
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isMeta: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "padKeyScale"
    )
    Box(
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(27.dp))
            .background(if (isMeta) palette.s3 else palette.s2)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = if (isMeta) 14.sp else 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tx
            )
        )
    }
}

@Composable
private fun PadDelKey(
    palette: MoreSettingsPalette,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(110),
        label = "padDelScale"
    )
    Box(
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(27.dp))
            .background(palette.s3)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { contentDescription = "Delete" }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        HtmlIcon(
            name = HtmlIconName.DEL,
            tint = palette.tx,
            size = 20.dp
        )
    }
}

@Composable
private fun FieldBlinkingCaret(color: Color) {
    val transition = rememberInfiniteTransition(label = "fieldCaret")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "fieldCaretAlpha"
    )
    Box(
        modifier = Modifier
            .padding(start = 2.dp)
            .width(2.dp)
            .height(22.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(1.dp))
            .background(color)
    )
}
