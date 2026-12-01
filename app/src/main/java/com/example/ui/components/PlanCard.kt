package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.PlanStatus
import com.example.data.db.PlanType
import com.example.data.repository.PlanWithProgress
import com.example.ui.screens.HtmlActiveIndicator
import com.example.ui.screens.HtmlIcon
import com.example.ui.screens.HtmlIconName
import com.example.ui.screens.HtmlPillBadge
import com.example.ui.screens.MoreSettingsInterFont
import com.example.ui.screens.rememberMoreSettingsPalette
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PlanCard(
    planWithProgress: PlanWithProgress,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchiveToggle: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: (() -> Unit)? = null
) {
    val palette = rememberMoreSettingsPalette()
    val plan = planWithProgress.plan
    val isArchived = plan.status == PlanStatus.ARCHIVED.name
    val planType = PlanType.fromString(plan.type)
    var showFallbackMenu by remember { mutableStateOf(false) }

    DexSurfaceCard(
        palette = palette,
        padding = 18.dp,
        cornerRadius = 28.dp,
        onClick = onClick,
        modifier = modifier.testTag("plan_card_${plan.id}")
    ) {
        // Top metadata row: Category pill + status indicator + overflow button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.s2)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PlanCalIcon(
                        name = planTypeIconName(planType),
                        tint = palette.tx,
                        size = 14.dp
                    )
                    Text(
                        text = planType.displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tx
                        )
                    )
                }

                if (isArchived) {
                    HtmlPillBadge(
                        text = "Archived",
                        backgroundColor = palette.s2,
                        textColor = palette.mu
                    )
                } else if (planWithProgress.hasActionable && planWithProgress.progressFraction >= 1f) {
                    HtmlActiveIndicator(
                        text = "Complete",
                        dotColor = palette.green
                    )
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.s2)
                        .clickable {
                            if (onMoreClick != null) {
                                onMoreClick()
                            } else {
                                showFallbackMenu = true
                            }
                        }
                        .semantics { contentDescription = "Plan options" }
                        .testTag("plan_card_more_${plan.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    HtmlIcon(
                        name = HtmlIconName.MORE,
                        tint = palette.mu,
                        size = 18.dp
                    )
                }

                if (onMoreClick == null) {
                    DropdownMenu(
                        expanded = showFallbackMenu,
                        onDismissRequest = { showFallbackMenu = false },
                        modifier = Modifier.background(palette.s1)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename", color = palette.tx) },
                            onClick = {
                                showFallbackMenu = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isArchived) "Restore" else "Archive", color = palette.tx) },
                            onClick = {
                                showFallbackMenu = false
                                onArchiveToggle()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = palette.red) },
                            onClick = {
                                showFallbackMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Plan Title
        Text(
            text = plan.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = palette.tx
            )
        )

        // Optional Description
        if (plan.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = plan.description,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = palette.mu
                )
            )
        }

        // Actionable Progress Bar
        if (planWithProgress.hasActionable) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = planWithProgress.progressSummary,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.mu
                        )
                    )
                    Text(
                        text = "${(planWithProgress.progressFraction * 100).toInt()}%",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.green
                        )
                    )
                }

                DexProgressBar(
                    fraction = planWithProgress.progressFraction,
                    palette = palette,
                    trackColor = palette.s2,
                    fillColor = palette.green
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Subtle 1.dp --s2 hairline divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.s2)
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Footer row: Item summary + Updated timestamp + Chevron
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val parts = buildList {
                if (planWithProgress.calculationCount > 0) {
                    add("${planWithProgress.calculationCount} calc${if (planWithProgress.calculationCount == 1) "" else "s"}")
                }
                if (planWithProgress.metricCount > 0) {
                    add("${planWithProgress.metricCount} metric${if (planWithProgress.metricCount == 1) "" else "s"}")
                }
                if (planWithProgress.noteCount > 0) {
                    add("${planWithProgress.noteCount} note${if (planWithProgress.noteCount == 1) "" else "s"}")
                }
                add(formatPlanUpdatedDate(plan.updatedAt))
            }

            Text(
                text = parts.joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    color = palette.mu
                )
            )

            Spacer(modifier = Modifier.width(8.dp))

            HtmlIcon(
                name = HtmlIconName.CHEV,
                tint = palette.chevron,
                size = 18.dp
            )
        }
    }
}

fun getPlanTypeIcon(type: PlanType): ImageVector {
    return when (type) {
        PlanType.FINANCIAL_PLAN -> Icons.Default.AccountBalanceWallet
        PlanType.TAX_PLAN -> Icons.Default.ReceiptLong
        PlanType.SAVINGS_PLAN -> Icons.Default.Savings
        PlanType.DEBT_PAYOFF -> Icons.Default.CreditCardOff
        PlanType.MONTHLY_BUDGET -> Icons.Default.PieChart
        PlanType.BUSINESS_PLAN -> Icons.Default.BusinessCenter
        PlanType.CUSTOM -> Icons.Default.Assignment
    }
}

private fun formatPlanUpdatedDate(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> "Updated just now"
        diff < 3600_000 -> "Updated ${diff / 60_000}m ago"
        diff < 86400_000 -> "Updated today"
        diff < 172800_000 -> "Updated yesterday"
        else -> {
            val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            "Updated ${sdf.format(Date(timestamp))}"
        }
    }
}
