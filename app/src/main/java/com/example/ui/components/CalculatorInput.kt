package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.theme.*

fun String.cleanNumeric(): String = this.replace(",", "")
fun String.parseNumericDouble(): Double = this.cleanNumeric().toDoubleOrNull() ?: 0.0
fun String.parseNumericDoubleOrNull(): Double? = this.cleanNumeric().toDoubleOrNull()

@Composable
fun CalculatorInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "0.00",
    prefix: String? = null,
    suffix: String? = null,
    errorMessage: String? = null,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    allowDecimal: Boolean = true,
    allowMinus: Boolean = false,
    isFocused: Boolean = false,
    useDexPad: Boolean = true,
    onFocusField: (() -> Unit)? = null,
    onToggleInputMethod: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (isFocused && useDexPad) PrimaryAccent else TextSecondary,
                fontWeight = if (isFocused && useDexPad) FontWeight.Bold else FontWeight.Medium
            )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isFocused && useDexPad) CardSurfaceVariant.copy(alpha = 0.9f) else CardSurfaceVariant)
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = { newValue ->
                    if (!useDexPad) {
                        val formatted = formatFinancialInput(newValue, allowDecimal, allowMinus)
                        onValueChange(formatted)
                    } else {
                        onValueChange(newValue)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && onFocusField != null) {
                            onFocusField.invoke()
                        }
                    },
                readOnly = useDexPad && onFocusField != null,
                placeholder = {
                    Text(text = placeholder, color = TextMuted)
                },
                prefix = if (!prefix.isNullOrEmpty()) {
                    {
                        Text(
                            text = prefix ?: "",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = PrimaryAccent,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                } else null,
                suffix = if (!suffix.isNullOrEmpty()) {
                    {
                        Text(
                            text = suffix ?: "",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                } else null,
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (value.isNotEmpty()) {
                            IconButton(onClick = {
                                onValueChange("")
                                onFocusField?.invoke()
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.keypad_clear),
                                    tint = TextMuted
                                )
                            }
                        }
                        if (!useDexPad && onToggleInputMethod != null) {
                            IconButton(onClick = { onToggleInputMethod.invoke() }) {
                                Icon(
                                    imageVector = Icons.Default.Dialpad,
                                    contentDescription = stringResource(R.string.dex_pad_panel_title),
                                    tint = PrimaryAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                },
                isError = errorMessage != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = ImeAction.Next
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PrimaryAccent,
                    unfocusedBorderColor = if (isFocused && useDexPad) PrimaryAccent else BorderColor,
                    errorBorderColor = ErrorRed,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = PrimaryAccent,
                    focusedContainerColor = CardSurfaceVariant,
                    unfocusedContainerColor = CardSurfaceVariant
                ),
                shape = RoundedCornerShape(12.dp)
            )

            // Transparent overlay when using DexPad to guarantee tapping ALWAYS fires onFocusField and re-opens pad
            if (useDexPad && onFocusField != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(end = if (value.isNotEmpty()) 48.dp else 0.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onFocusField.invoke()
                        }
                )
            }
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = ErrorRed,
                    fontSize = 11.sp
                )
            )
        }
    }
}

private fun String?.isNull_or_empty(): Boolean = this == null || this.isEmpty()

