package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

/**
 * Standard DexCalc Card adhering strictly to Card Rule:
 * - NO visible border
 * - NO outline
 * - NO decorative stroke
 * - NO gradient
 * Uses surface contrast + whitespace + typography hierarchy.
 */
@Composable
fun DexCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = LocalDexColors.current.surface,
    cornerRadius: Dp = DexRadii.large,
    padding: Dp = DexSpacing.standardPadding,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            onClick = onClick
        )
    } else Modifier

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(backgroundColor, shape)
            .then(clickableModifier)
            .padding(padding),
        content = content
    )
}

/**
 * DexSectionHeader: Standard section title with optional subtitle and action link.
 */
@Composable
fun DexSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = DexTypography.title.copy(color = LocalDexColors.current.primaryText),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = DexTypography.meta.copy(color = LocalDexColors.current.secondaryText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (actionText != null && onActionClick != null) {
            Text(
                text = actionText,
                style = DexTypography.label.copy(
                    color = LocalDexColors.current.primary,
                    fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * DexPrimaryButton: Solid primary brand button with accessible 48dp minimum touch target.
 */
@Composable
fun DexPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = LocalDexColors.current
    val bgColor = if (enabled) colors.primary else colors.disabled
    val contentColor = colors.primaryText

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(DexRadii.small))
            .background(bgColor)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = DexTypography.label.copy(
                    color = contentColor,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    }
}

/**
 * DexSecondaryAction: Subtle filled action button.
 */
@Composable
fun DexSecondaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val colors = LocalDexColors.current

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(DexRadii.small))
            .background(colors.raisedSurface)
            .clickable(
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = DexTypography.label.copy(
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

/**
 * DexLineInput: Line-based input style complying with Section 27:
 * Field label
 * Current value
 * ────────────────────
 * No large rounded outlined field.
 */
@Composable
fun DexLineInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    placeholder: String = ""
) {
    val colors = LocalDexColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = DexTypography.meta.copy(color = colors.secondaryText)
            )
        }
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = DexTypography.body.copy(
                color = colors.primaryText,
                fontWeight = FontWeight.Medium
            ),
            singleLine = true,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = DexTypography.body.copy(color = colors.mutedText)
                        )
                    }
                    innerTextField()
                }
            }
        )
        HorizontalDivider(
            color = if (value.isNotEmpty()) colors.primary else colors.divider,
            thickness = 1.dp
        )
    }
}

/**
 * DexSearchField: Clean borderless search input field.
 */
@Composable
fun DexSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search..."
) {
    val colors = LocalDexColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DexRadii.small))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = colors.mutedText,
                modifier = Modifier.size(18.dp)
            )

            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = DexTypography.body.copy(
                    color = colors.primaryText,
                    fontSize = 14.sp
                ),
                singleLine = true,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = DexTypography.body.copy(color = colors.mutedText, fontSize = 14.sp)
                        )
                    }
                    innerTextField()
                }
            )

            if (value.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear",
                    tint = colors.mutedText,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onValueChange("") }
                )
            }
        }
    }
}

/**
 * DexMetricCard: Displays financial calculation metrics cleanly.
 */
@Composable
fun DexMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    secondaryText: String? = null,
    isPositive: Boolean? = null
) {
    val colors = LocalDexColors.current
    DexCard(
        modifier = modifier,
        backgroundColor = colors.surface,
        cornerRadius = DexRadii.small,
        padding = 14.dp
    ) {
        Text(
            text = label,
            style = DexTypography.meta.copy(color = colors.secondaryText),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = DexTypography.h2.copy(color = colors.primaryText),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!secondaryText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            val textColor = when (isPositive) {
                true -> colors.positive
                false -> Color(0xFFEF4444)
                null -> colors.mutedText
            }
            Text(
                text = secondaryText,
                style = DexTypography.meta.copy(color = textColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * DexProgressCard: Clean progress indicator card.
 */
@Composable
fun DexProgressCard(
    title: String,
    subtitle: String,
    progress: Float,
    progressLabel: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val colors = LocalDexColors.current
    DexCard(
        modifier = modifier,
        backgroundColor = colors.surface,
        cornerRadius = DexRadii.large,
        padding = DexSpacing.standardPadding,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = DexTypography.title.copy(color = colors.primaryText)
                )
                Text(
                    text = subtitle,
                    style = DexTypography.meta.copy(color = colors.secondaryText)
                )
            }
            Text(
                text = progressLabel,
                style = DexTypography.label.copy(
                    color = colors.primary,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = colors.primary,
            trackColor = colors.raisedSurface
        )
    }
}

/**
 * DexEmptyState: Standard calm empty state.
 */
@Composable
fun DexEmptyState(
    title: String,
    description: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val colors = LocalDexColors.current
    DexCard(
        modifier = modifier,
        backgroundColor = colors.surface,
        cornerRadius = DexRadii.large,
        padding = 24.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.raisedSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.secondaryText,
                    modifier = Modifier.size(24.dp)
                )
            }

            Text(
                text = title,
                style = DexTypography.title.copy(color = colors.primaryText)
            )

            Text(
                text = description,
                style = DexTypography.body.copy(color = colors.secondaryText),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            if (actionText != null && onActionClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                DexSecondaryAction(
                    text = actionText,
                    onClick = onActionClick
                )
            }
        }
    }
}

/**
 * DexTopBar: Minimal calm top bar.
 */
@Composable
fun DexTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBackClick: (() -> Unit)? = null
) {
    val colors = LocalDexColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = DexSpacing.standardPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onBackClick != null) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = DexTypography.h2.copy(color = colors.primaryText)
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = DexTypography.meta.copy(color = colors.secondaryText)
                )
            }
        }
    }
}

/**
 * DexDropdownField: Line-based dropdown field matching design system input rules.
 */
@Composable
fun DexDropdownField(
    label: String,
    selectedValue: String,
    options: List<String>,
    onOptionSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val colors = LocalDexColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = DexTypography.meta.copy(color = colors.secondaryText)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { expanded = true }
                .padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = selectedValue,
                    style = DexTypography.body.copy(
                        color = colors.primaryText,
                        fontWeight = FontWeight.Medium
                    ),
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = colors.secondaryText,
                    modifier = Modifier.size(24.dp)
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(colors.surface)
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option,
                                style = DexTypography.body.copy(
                                    color = if (option == selectedValue) colors.primary else colors.primaryText,
                                    fontWeight = if (option == selectedValue) FontWeight.Bold else FontWeight.Normal
                                )
                            )
                        },
                        onClick = {
                            onOptionSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
        HorizontalDivider(
            color = colors.divider,
            thickness = 1.dp
        )
    }
}

enum class DexStatusType {
    INFO, SUCCESS, WARNING, ERROR
}

/**
 * DexStatusMessage: Standard status and feedback message container.
 */
@Composable
fun DexStatusMessage(
    message: String,
    modifier: Modifier = Modifier,
    type: DexStatusType = DexStatusType.INFO,
    icon: ImageVector? = null
) {
    val colors = LocalDexColors.current
    val (bgColor, contentColor, defaultIcon) = when (type) {
        DexStatusType.SUCCESS -> Triple(
            colors.raisedSurface,
            colors.positive,
            Icons.Default.CheckCircle
        )
        DexStatusType.WARNING -> Triple(
            colors.raisedSurface,
            Color(0xFFFFB300),
            Icons.Default.Warning
        )
        DexStatusType.ERROR -> Triple(
            colors.raisedSurface,
            Color(0xFFEF4444),
            Icons.Default.Error
        )
        DexStatusType.INFO -> Triple(
            colors.raisedSurface,
            colors.primary,
            Icons.Default.Info
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DexRadii.small))
            .background(bgColor)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon ?: defaultIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = DexTypography.body.copy(
                    color = colors.primaryText,
                    fontSize = 13.sp
                )
            )
        }
    }
}

/**
 * DexBottomNavigation: Navigation bar component conforming to the design system.
 */
@Composable
fun DexBottomNavigation(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    com.example.ui.navigation.BottomNavBar(
        currentRoute = currentRoute,
        onNavigate = onNavigate
    )
}
