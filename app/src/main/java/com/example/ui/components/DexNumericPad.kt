package com.example.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import androidx.compose.ui.res.stringResource
import com.example.R
import java.text.NumberFormat
import java.util.Locale

/**
 * Field configuration type helper for financial inputs.
 */
enum class DexFieldType(val allowDecimal: Boolean, val allowMinus: Boolean) {
    INCOME_OR_SALARY(allowDecimal = true, allowMinus = false),
    EXPENSE_OR_LOAN(allowDecimal = true, allowMinus = false),
    RATE_OR_PERCENT(allowDecimal = true, allowMinus = false),
    INVESTMENT_AMOUNT(allowDecimal = true, allowMinus = false),
    PROFIT_LOSS_ADJUSTMENT(allowDecimal = true, allowMinus = true),
    QUANTITY_OR_TERM(allowDecimal = false, allowMinus = false)
}

/**
 * Live formatting for financial numbers with thousand separators.
 * Preserves cursor position, trailing decimals, and minus signs.
 */
fun formatFinancialInput(
    rawInput: String,
    allowDecimal: Boolean,
    allowMinus: Boolean
): String {
    if (rawInput.isBlank()) return ""

    var text = rawInput.trim()

    // Handle negative sign
    val isNegative = allowMinus && text.startsWith("-")
    if (isNegative) {
        text = text.substring(1)
    } else {
        text = text.replace("-", "")
    }

    // Strip existing commas
    val cleanText = text.replace(",", "")
    if (cleanText.isEmpty()) return if (isNegative) "-" else ""

    // Handle decimal point
    val hasDecimalPoint = allowDecimal && cleanText.contains(".")
    val parts = if (hasDecimalPoint) cleanText.split(".", limit = 2) else listOf(cleanText)

    val intPartRaw = parts[0].filter { it.isDigit() }
    val decPartRaw = if (parts.size > 1) parts[1].filter { it.isDigit() } else null

    // Format integer part with thousand separators
    val formattedInt = if (intPartRaw.isNotEmpty()) {
        try {
            val num = intPartRaw.toLong()
            NumberFormat.getNumberInstance(Locale.US).format(num)
        } catch (e: Exception) {
            intPartRaw
        }
    } else {
        if (hasDecimalPoint) "0" else ""
    }

    val result = StringBuilder()
    if (isNegative && (formattedInt.isNotEmpty() || hasDecimalPoint)) {
        result.append("-")
    }
    result.append(formattedInt)

    if (hasDecimalPoint) {
        result.append(".")
        if (decPartRaw != null) {
            result.append(decPartRaw)
        }
    }

    return result.toString()
}

/**
 * Helper to clean pasted numeric strings safely.
 */
fun filterValidNumericInput(
    text: String,
    allowDecimal: Boolean,
    allowMinus: Boolean
): String {
    if (text.isBlank()) return ""

    var clean = text.trim().replace(",", "")
    val isNegative = allowMinus && (clean.startsWith("-") || clean.startsWith("("))
    clean = clean.filter { it.isDigit() || (allowDecimal && it == '.') }

    if (allowDecimal && clean.count { it == '.' } > 1) {
        val parts = clean.split(".")
        clean = parts[0] + "." + parts.drop(1).joinToString("")
    }

    val formatted = formatFinancialInput(clean, allowDecimal, allowMinus)
    return if (isNegative && formatted.isNotEmpty() && !formatted.startsWith("-")) "-$formatted" else formatted
}

/**
 * Dex Numeric Pad Bottom Sheet Component.
 */
@Composable
fun DexNumericPadPanel(
    isVisible: Boolean,
    fieldLabel: String,
    currentValue: String,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    isLastField: Boolean,
    onValueChange: (String) -> Unit,
    onCalculate: () -> Unit,
    onDoneOrNext: () -> Unit,
    onDismiss: () -> Unit,
    onClose: (() -> Unit)? = null,
    onToggleInputMethod: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    if (isVisible) {
        BackHandler(enabled = true) {
            onClose?.invoke() ?: onDismiss()
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(CardSurface)
                .border(1.dp, BorderColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(BorderColor)
                )

                // Top Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(PrimaryAccent)
                        )
                        Text(
                            text = if (fieldLabel.isNotBlank()) stringResource(R.string.keypad_editing, fieldLabel) else stringResource(R.string.keypad_title),
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // In-pad Keyboard Switcher (Dex Pad <-> System Soft Keyboard)
                        if (onToggleInputMethod != null) {
                            IconButton(
                                onClick = onToggleInputMethod,
                                modifier = Modifier
                                    .size(32.dp)
                                    .semantics { contentDescription = "Switch to system keyboard" }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Keyboard,
                                    contentDescription = "Switch to system keyboard",
                                    tint = PrimaryAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Dismiss Control (Chevron Down - collapses pad, keeps field active)
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(32.dp)
                                .semantics { contentDescription = "Dismiss numeric pad" }
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Dismiss numeric pad",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Close Button (Dismiss pad and clear focus)
                        if (onClose != null) {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier
                                    .size(32.dp)
                                    .semantics { contentDescription = "Close numeric pad" }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderColor.copy(alpha = 0.6f), thickness = 0.8.dp)

                // Keypad 4x4 Grid Layout
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: 1, 2, 3, Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyButton(text = "1", onClick = { handleDigitInput("1", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "2", onClick = { handleDigitInput("2", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "3", onClick = { handleDigitInput("3", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        
                        // Delete Button
                        KeyButton(
                            icon = Icons.AutoMirrored.Filled.Backspace,
                            iconTint = WarningAmber,
                            contentDescription = "Delete character",
                            onClick = { handleDelete(currentValue, allowDecimal, allowMinus, onValueChange) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 2: 4, 5, 6, Paste
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyButton(text = "4", onClick = { handleDigitInput("4", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "5", onClick = { handleDigitInput("5", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "6", onClick = { handleDigitInput("6", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        
                        // Paste Button
                        KeyButton(
                            text = stringResource(R.string.keypad_paste),
                            icon = Icons.Default.ContentPaste,
                            iconTint = SecondaryBlue,
                            contentDescription = "Paste numeric text from clipboard",
                            onClick = { handlePasteClick(context, allowDecimal, allowMinus, onValueChange) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 3: 7, 8, 9, Minus (-)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyButton(text = "7", onClick = { handleDigitInput("7", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "8", onClick = { handleDigitInput("8", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        KeyButton(text = "9", onClick = { handleDigitInput("9", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))
                        
                        // Minus Button
                        KeyButton(
                            text = "−",
                            enabled = allowMinus,
                            contentDescription = if (allowMinus) "Minus sign" else "Minus sign disabled for this field",
                            onClick = { handleMinusToggle(currentValue, allowDecimal, allowMinus, onValueChange) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 4: Decimal (.), 0, Action (Done / Calculate)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Decimal Button
                        KeyButton(
                            text = "•",
                            enabled = allowDecimal,
                            contentDescription = if (allowDecimal) "Decimal point" else "Decimal point disabled for integer fields",
                            onClick = { handleDecimalInput(currentValue, allowDecimal, allowMinus, onValueChange) },
                            modifier = Modifier.weight(1f)
                        )

                        // 0 Button
                        KeyButton(text = "0", onClick = { handleDigitInput("0", currentValue, allowDecimal, allowMinus, onValueChange) }, modifier = Modifier.weight(1f))

                        // Action Button (Spans 2 columns)
                        Box(
                            modifier = Modifier
                                .weight(2f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = if (isLastField) listOf(PrimaryAccent, PrimaryVioletDark)
                                        else listOf(CardSurfaceVariant, Color(0xFF283044))
                                    )
                                )
                                .border(
                                    1.dp,
                                    if (isLastField) PrimaryAccent.copy(alpha = 0.8f) else BorderColor,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (isLastField) {
                                        onCalculate()
                                    } else {
                                        onDoneOrNext()
                                    }
                                }
                                .semantics {
                                    contentDescription = if (isLastField) "Calculate results" else "Done entering input"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLastField) Icons.Default.Calculate else Icons.Default.Done,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isLastField) stringResource(R.string.calculate_results) else stringResource(R.string.keypad_done),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyButton(
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconTint: Color = TextPrimary,
    enabled: Boolean = true,
    contentDescription: String? = null,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val opacity = if (enabled) 1f else 0.25f

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurfaceVariant.copy(alpha = opacity))
            .border(1.dp, BorderColor.copy(alpha = opacity), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics {
                this.contentDescription = contentDescription ?: text ?: "Key button"
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = opacity),
                    modifier = Modifier.size(20.dp)
                )
            }
            if (text != null) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        color = TextPrimary.copy(alpha = opacity),
                        fontWeight = FontWeight.Bold,
                        fontSize = if (text.length > 3) 13.sp else 20.sp
                    )
                )
            }
        }
    }
}

// Handlers for key presses
private fun handleDigitInput(
    digit: String,
    currentValue: String,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    onValueChange: (String) -> Unit
) {
    val cleanCurrent = currentValue.replace(",", "")
    val newRaw = cleanCurrent + digit
    val formatted = formatFinancialInput(newRaw, allowDecimal, allowMinus)
    onValueChange(formatted)
}

private fun handleDecimalInput(
    currentValue: String,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    onValueChange: (String) -> Unit
) {
    if (!allowDecimal) return
    val cleanCurrent = currentValue.replace(",", "")
    if (!cleanCurrent.contains(".")) {
        val newRaw = if (cleanCurrent.isEmpty() || cleanCurrent == "-") "${cleanCurrent}0." else "$cleanCurrent."
        onValueChange(newRaw)
    }
}

private fun handleMinusToggle(
    currentValue: String,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    onValueChange: (String) -> Unit
) {
    if (!allowMinus) return
    val cleanCurrent = currentValue.replace(",", "")
    val newRaw = if (cleanCurrent.startsWith("-")) {
        cleanCurrent.substring(1)
    } else {
        "-$cleanCurrent"
    }
    val formatted = formatFinancialInput(newRaw, allowDecimal, allowMinus)
    onValueChange(formatted)
}

private fun handleDelete(
    currentValue: String,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    onValueChange: (String) -> Unit
) {
    if (currentValue.isEmpty()) return
    val cleanCurrent = currentValue.replace(",", "")
    if (cleanCurrent.isNotEmpty()) {
        val dropped = cleanCurrent.dropLast(1)
        val formatted = formatFinancialInput(dropped, allowDecimal, allowMinus)
        onValueChange(formatted)
    }
}

private fun handlePasteClick(
    context: Context,
    allowDecimal: Boolean,
    allowMinus: Boolean,
    onValueChange: (String) -> Unit
) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val pastedText = clip.getItemAt(0).text?.toString() ?: ""
            if (pastedText.isNotBlank()) {
                val filtered = filterValidNumericInput(pastedText, allowDecimal, allowMinus)
                if (filtered.isNotBlank()) {
                    onValueChange(filtered)
                }
            }
        }
    } catch (e: Exception) {
        // Clipboard read failsafe
    }
}
