package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CalculatorInfo
import com.example.data.CalculatorRegistry
import com.example.data.calendar.CalendarItem
import com.example.data.calendar.CalendarItemSource
import com.example.data.currency.CurrencyRepository
import com.example.data.db.CalculationHistory
import com.example.data.db.SavedCalculation
import com.example.data.db.ScheduleType
import com.example.data.repository.PlanWithProgress
import com.example.ui.components.QuickReminderOffsetSheet
import com.example.ui.components.formatReminderOffsetShort
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.HomeRedesignPalette
import com.example.ui.theme.LocalDexColors
import com.example.ui.theme.homeRedesignPalette
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun HomeScreen(
    recentHistory: List<CalculationHistory>,
    savedCalculations: List<SavedCalculation> = emptyList(),
    activePlans: List<PlanWithProgress> = emptyList(),
    upcomingItems: List<CalendarItem> = emptyList(),
    lastCalcState: Pair<String?, String?> = Pair(null, null),
    favoriteKeys: Set<String> = emptySet(),
    calculatorUsageCounts: Map<String, Int> = emptyMap(),
    totalHistoryCount: Int = recentHistory.size,
    defaultCurrencyCode: String = "USD",
    onNavigateTo: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    onOpenCalendarAgenda: () -> Unit = { onNavigateTo(NavRoutes.CALENDAR) },
    onToggleScheduleComplete: (CalendarItem, Boolean) -> Unit = { _, _ -> },
    onUpdateScheduleReminder: (Long, Int?) -> Unit = { _, _ -> },
    onToggleHistoryFavorite: (Long, Boolean) -> Unit = { _, _ -> },
    onDeleteHistoryItem: (Long) -> Unit = {},
    onOpenAiAssistant: (() -> Unit)? = null,
    hasMoneyActionableBadge: Boolean = false,
    onOpenMoneyManager: (Offset) -> Unit = { onNavigateTo(NavRoutes.MONEY_MANAGER) }
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val palette = homeRedesignPalette(LocalDexColors.current.isDark)

    var reminderTargetItem by remember { mutableStateOf<CalendarItem?>(null) }
    var walletCenterInRoot by remember { mutableStateOf(Offset.Zero) }

    val orderedShortcuts = remember(favoriteKeys, calculatorUsageCounts) {
        CalculatorRegistry.allCalculators
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<CalculatorInfo>> { favoriteKeys.contains(it.value.key) }
                    .thenByDescending { calculatorUsageCounts[it.value.key] ?: 0 }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    val hasActiveReminderBadge = remember(upcomingItems) {
        upcomingItems.any { it.reminderOffsetMinutes != null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(scrollState)
                .padding(top = 12.dp, bottom = 32.dp)
        ) {
            // 1. HEADER: DexCalc + Notification Bell (+ AI Sparkle when agent is enabled)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    color = palette.primaryText,
                    modifier = Modifier.testTag("home_header_title")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .onGloballyPositioned { coords ->
                                walletCenterInRoot = coords.boundsInRoot().center
                            }
                            .testTag("home_wallet_button")
                            .clickable(
                                role = Role.Button,
                                onClick = { onOpenMoneyManager(walletCenterInRoot) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(palette.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalanceWallet,
                                contentDescription = stringResource(R.string.wallet_button_desc),
                                tint = palette.primaryText,
                                modifier = Modifier.size(21.dp)
                            )
                            if (hasMoneyActionableBadge) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.positiveAccent)
                                        .testTag("home_wallet_badge_dot")
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("home_notifications_button")
                            .clickable(
                                role = Role.Button,
                                onClick = onOpenNotifications
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(palette.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Notifications,
                                contentDescription = stringResource(R.string.notifications_bell_desc),
                                tint = palette.primaryText,
                                modifier = Modifier.size(21.dp)
                            )
                            if (hasActiveReminderBadge) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.positiveAccent)
                                )
                            }
                        }
                    }

                    if (onOpenAiAssistant != null) {
                        com.example.agent.ui.DexCalcSparkleButton(
                            onClick = onOpenAiAssistant,
                            palette = palette,
                            testTagName = "home_ai_assistant_button"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. SEARCH BAR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(palette.surface)
                    .testTag("home_search_bar")
                    .clickable(
                        role = Role.Button,
                        onClick = onOpenSearch
                    )
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.search),
                    tint = palette.secondaryText,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.search_home_placeholder),
                    fontSize = 15.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. PRIMARY ACTIONS: Calculate & New Plan
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(palette.primaryAction)
                        .testTag("home_calculate_button")
                        .clickable(role = Role.Button) { onNavigateTo(NavRoutes.CALCULATE) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Calculate,
                            contentDescription = null,
                            tint = palette.onPrimaryAction,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.calculate),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.onPrimaryAction,
                            maxLines = 1
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(palette.secondarySurface)
                        .testTag("home_new_plan_button")
                        .clickable(role = Role.Button) { onNavigateTo(NavRoutes.CREATE_PLAN) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = palette.primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_new_plan),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. HORIZONTAL CALCULATOR SHORTCUTS
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_shortcuts_row"),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(orderedShortcuts, key = { it.key }) { calc ->
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.surface)
                            .testTag("home_shortcut_${calc.key.lowercase(Locale.ROOT)}")
                            .clickable(role = Role.Button) { onNavigateTo(calc.route) }
                            .padding(start = 14.dp, end = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = calculatorOutlineIcon(calc.key),
                            contentDescription = null,
                            tint = palette.primaryText,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = stringResource(calculatorShortChipRes(calc.key)),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.primaryText,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 5. UPCOMING SECTION
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.home_upcoming),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText
                    )
                    if (upcomingItems.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.see_all),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.secondaryText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("home_upcoming_see_all")
                                .clickable(role = Role.Button) { onOpenCalendarAgenda() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (upcomingItems.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(palette.surface)
                            .testTag("home_upcoming_empty")
                            .clickable { onNavigateTo(NavRoutes.CALENDAR) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(palette.secondarySurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.upcoming_empty_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primaryText
                            )
                            Text(
                                text = stringResource(R.string.upcoming_empty_subtitle),
                                fontSize = 13.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                } else {
                    PopulatedUpcomingCard(
                        upcomingItems = upcomingItems.take(3),
                        defaultCurrencyCode = defaultCurrencyCode,
                        palette = palette,
                        onOpenDetail = { item -> onNavigateTo(NavRoutes.scheduleDetailRoute(item.id)) },
                        onMarkCompleted = { item -> onToggleScheduleComplete(item, true) },
                        onRemindMeClick = { item -> reminderTargetItem = item }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 6. GOALS & PROGRESS FEATURED HORIZONTAL CARD
            GoalsAndProgressCard(
                activePlans = activePlans,
                palette = palette,
                onAddGoal = { onNavigateTo(NavRoutes.CREATE_PLAN) },
                onOpenPlan = { planId -> onNavigateTo(NavRoutes.planDetailRoute(planId)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            // 7. RECENT WORK SECTION
            RecentWorkSection(
                context = context,
                recentHistory = recentHistory,
                totalHistoryCount = maxOf(totalHistoryCount, recentHistory.size),
                palette = palette,
                onNavigateTo = onNavigateTo,
                onToggleFavorite = onToggleHistoryFavorite,
                onDeleteHistoryItem = onDeleteHistoryItem,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }

        val target = reminderTargetItem
        if (target != null) {
            QuickReminderOffsetSheet(
                scheduleTitle = target.title,
                currentOffsetMinutes = target.reminderOffsetMinutes,
                onSelectOffset = { offset ->
                    onUpdateScheduleReminder(target.rawId, offset)
                },
                onDismiss = { reminderTargetItem = null }
            )
        }
    }
}

@Composable
private fun PopulatedUpcomingCard(
    upcomingItems: List<CalendarItem>,
    defaultCurrencyCode: String,
    palette: HomeRedesignPalette,
    onOpenDetail: (CalendarItem) -> Unit,
    onMarkCompleted: (CalendarItem) -> Unit,
    onRemindMeClick: (CalendarItem) -> Unit
) {
    val featured = upcomingItems.first()
    val secondaryRows = upcomingItems.drop(1)
    val dueDateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val monthFormat = remember { SimpleDateFormat("MMM", Locale.getDefault()) }
    val dayNumFormat = remember { SimpleDateFormat("d", Locale.getDefault()) }

    val featuredCountdown = formatCountdownLabel(featured.startAt)
    val featuredDateLabel = stringResource(
        R.string.upcoming_due_prefix,
        dueDateFormat.format(Date(featured.startAt))
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surface)
            .testTag("home_upcoming_populated")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenDetail(featured) }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.upcoming_next_up),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText
                )
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.secondarySurface)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = featuredCountdown,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = featured.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = featuredDateLabel,
                        fontSize = 12.sp,
                        color = palette.secondaryText
                    )
                }

                if (featured.amount != null && featured.amount > 0) {
                    Text(
                        text = formatCurrencyAmount(
                            amount = featured.amount,
                            currencyCode = featured.currencyCode ?: defaultCurrencyCode
                        ),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = palette.primaryText,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val completeLabel = if (featured.type == ScheduleType.FINANCIAL_DATE) {
                    stringResource(R.string.upcoming_mark_paid)
                } else {
                    stringResource(R.string.upcoming_mark_complete)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.primaryAction)
                        .testTag("home_upcoming_complete_button")
                        .clickable(role = Role.Button) { onMarkCompleted(featured) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = completeLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onPrimaryAction,
                        maxLines = 1
                    )
                }

                if (featured.source == CalendarItemSource.SCHEDULE_ENTRY) {
                    val reminderShort = formatReminderOffsetShort(featured.reminderOffsetMinutes)
                    val remindLabel = if (reminderShort != null) {
                        stringResource(R.string.upcoming_reminder_short, reminderShort)
                    } else {
                        stringResource(R.string.upcoming_remind_me)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.tertiarySurface)
                            .testTag("home_upcoming_remind_button")
                            .clickable(role = Role.Button) { onRemindMeClick(featured) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = remindLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }

        secondaryRows.forEach { item ->
            HorizontalDivider(color = palette.rowDivider, thickness = 1.dp)

            val itemDate = Date(item.startAt)
            val monthText = monthFormat.format(itemDate).uppercase(Locale.getDefault())
            val dayText = dayNumFormat.format(itemDate)
            val relativeCountdown = formatCountdownLabel(item.startAt)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenDetail(item) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.secondarySurface),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = monthText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.secondaryText,
                        lineHeight = 11.sp
                    )
                    Text(
                        text = dayText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText,
                        lineHeight = 18.sp
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = relativeCountdown,
                        fontSize = 12.sp,
                        color = palette.secondaryText
                    )
                }

                if (item.amount != null && item.amount > 0) {
                    Text(
                        text = formatCurrencyAmount(
                            amount = item.amount,
                            currencyCode = item.currencyCode ?: defaultCurrencyCode
                        ),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalsAndProgressCard(
    activePlans: List<PlanWithProgress>,
    palette: HomeRedesignPalette,
    onAddGoal: () -> Unit,
    onOpenPlan: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val topPlan = activePlans.firstOrNull()
    val hasPlan = topPlan != null

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surface)
            .testTag("home_goals_card")
            .clickable {
                if (hasPlan) onOpenPlan(topPlan!!.plan.id) else onAddGoal()
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.secondarySurface),
            contentAlignment = Alignment.Center
        ) {
            val sweepDegrees = if (hasPlan) {
                (topPlan!!.progressFraction.coerceIn(0f, 1f) * 360f)
            } else {
                135f
            }

            Canvas(modifier = Modifier.size(72.dp)) {
                val strokeWidth = 6.dp.toPx()
                val inset = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(inset, inset)

                drawArc(
                    color = palette.ringTrack,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                if (sweepDegrees > 0f) {
                    drawArc(
                        color = palette.positiveAccent,
                        startAngle = -90f,
                        sweepAngle = sweepDegrees,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                drawCircle(
                    color = palette.primaryText,
                    radius = 6.dp.toPx(),
                    center = center
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (hasPlan && topPlan!!.totalActionable > 0) {
                    "${stringResource(R.string.home_goals_progress)} · ${topPlan.progressSummary}"
                } else {
                    stringResource(R.string.home_goals_progress)
                },
                fontSize = 13.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (hasPlan) topPlan!!.plan.title else stringResource(R.string.goals_empty_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Box(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.tertiarySurface)
                    .testTag("home_goals_cta_button")
                    .clickable(role = Role.Button) {
                        if (hasPlan) onOpenPlan(topPlan!!.plan.id) else onAddGoal()
                    }
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hasPlan) {
                        stringResource(R.string.goals_view_goal)
                    } else {
                        stringResource(R.string.goals_add_goal)
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RecentWorkSection(
    context: Context,
    recentHistory: List<CalculationHistory>,
    totalHistoryCount: Int,
    palette: HomeRedesignPalette,
    onNavigateTo: (String) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_recent_work),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText
            )
            if (recentHistory.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.see_all),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondaryText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .testTag("home_recent_see_all")
                        .clickable(role = Role.Button) { onNavigateTo(NavRoutes.HISTORY) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (recentHistory.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.surface)
                    .testTag("home_recent_empty")
                    .clickable { onNavigateTo(NavRoutes.CALCULATE) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.secondarySurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Calculate,
                        contentDescription = null,
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.no_recent_history),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = stringResource(R.string.recent_empty_subtitle),
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
            }
        } else {
            val previewTiles = remember(recentHistory) { recentHistory.take(3) }
            val showSeeAllTile = totalHistoryCount > 3
            val totalSlots = previewTiles.size + if (showSeeAllTile) 1 else 0

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_recent_grid"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RecentCalculationCard(
                        context = context,
                        item = previewTiles[0],
                        palette = palette,
                        onOpen = { onNavigateTo(calculatorRouteForType(previewTiles[0].calculatorType)) },
                        onToggleFavorite = { onToggleFavorite(previewTiles[0].id, previewTiles[0].isFavorite) },
                        onDelete = { onDeleteHistoryItem(previewTiles[0].id) },
                        modifier = Modifier.weight(1f)
                    )

                    if (previewTiles.size >= 2) {
                        RecentCalculationCard(
                            context = context,
                            item = previewTiles[1],
                            palette = palette,
                            onOpen = { onNavigateTo(calculatorRouteForType(previewTiles[1].calculatorType)) },
                            onToggleFavorite = { onToggleFavorite(previewTiles[1].id, previewTiles[1].isFavorite) },
                            onDelete = { onDeleteHistoryItem(previewTiles[1].id) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                if (totalSlots > 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RecentCalculationCard(
                            context = context,
                            item = previewTiles[2],
                            palette = palette,
                            onOpen = { onNavigateTo(calculatorRouteForType(previewTiles[2].calculatorType)) },
                            onToggleFavorite = { onToggleFavorite(previewTiles[2].id, previewTiles[2].isFavorite) },
                            onDelete = { onDeleteHistoryItem(previewTiles[2].id) },
                            modifier = Modifier.weight(1f)
                        )

                        if (showSeeAllTile) {
                            SeeAllDashedTile(
                                totalCount = totalHistoryCount,
                                palette = palette,
                                onClick = { onNavigateTo(NavRoutes.HISTORY) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentCalculationCard(
    context: Context,
    item: CalculationHistory,
    palette: HomeRedesignPalette,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }
    val shortName = stringResource(calculatorShortChipRes(item.calculatorType))
    val dateLabel = dateFormat.format(Date(item.timestamp))
    val resultValue = item.resultJson.ifBlank { item.resultSummary }
    val secondaryInputs = item.inputsJson.ifBlank {
        stringResource(CalculatorRegistry.getInfo(item.calculatorType).subtitleRes)
    }
    val useGrowthCurve = item.calculatorType in setOf("COMPOUND", "ROI", "MARGIN", "BREAKEVEN")
    val copiedToast = stringResource(R.string.copied)

    Box(
        modifier = modifier
            .height(172.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surface)
            .testTag("home_recent_tile_${item.id}")
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.secondarySurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = calculatorOutlineIcon(item.calculatorType),
                        contentDescription = shortName,
                        tint = palette.primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("home_recent_menu_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreHoriz,
                            contentDescription = stringResource(R.string.recent_more_actions),
                            tint = palette.secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(palette.secondarySurface)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.recent_open_calculator),
                                    color = palette.primaryText
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.copy_result),
                                    color = palette.primaryText
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("DexCalc Result", resultValue))
                                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (item.isFavorite) {
                                        stringResource(R.string.unfavorite)
                                    } else {
                                        stringResource(R.string.favorite)
                                    },
                                    color = palette.primaryText
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleFavorite()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp)
                    .height(22.dp)
            ) {
                if (useGrowthCurve) {
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        moveTo(0f, h * 0.88f)
                        cubicTo(
                            w * 0.32f, h * 0.80f,
                            w * 0.65f, h * 0.35f,
                            w, h * 0.14f
                        )
                    }
                    drawPath(
                        path = path,
                        color = palette.positiveAccent,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                } else {
                    val barH = 5.dp.toPx()
                    val y = (size.height - barH) / 2f
                    drawRoundRect(
                        color = palette.divider,
                        topLeft = Offset(0f, y),
                        size = Size(size.width, barH),
                        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                    )
                    drawRoundRect(
                        color = palette.primaryText,
                        topLeft = Offset(0f, y),
                        size = Size(size.width * 0.68f, barH),
                        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$shortName · $dateLabel",
                    fontSize = 13.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = resultValue,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = secondaryInputs,
                    fontSize = 12.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SeeAllDashedTile(
    totalCount: Int,
    palette: HomeRedesignPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(172.dp)
            .clip(RoundedCornerShape(28.dp))
            .testTag("home_recent_see_all_tile")
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 1.5.dp.toPx()
            val radiusPx = 28.dp.toPx()
            drawRoundRect(
                color = palette.divider,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(
                    width = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                )
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.secondarySurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = palette.primaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = stringResource(R.string.see_all_count, totalCount),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
        }
    }
}

@Composable
private fun formatCountdownLabel(targetMillis: Long): String {
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val startOfTarget = Calendar.getInstance().apply {
        timeInMillis = targetMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val daysDiff = ((startOfTarget - startOfToday) / 86_400_000L).toInt()
    return when {
        daysDiff <= 0 -> stringResource(R.string.upcoming_today)
        daysDiff == 1 -> stringResource(R.string.upcoming_tomorrow)
        else -> stringResource(R.string.upcoming_in_days, daysDiff)
    }
}

private fun formatCurrencyAmount(amount: Double, currencyCode: String): String {
    val symbol = CurrencyRepository.getCurrencyByCode(currencyCode).symbol
    return "$symbol${String.format(Locale.getDefault(), "%,.2f", amount)}"
}

private fun calculatorRouteForType(type: String): String {
    return when (type) {
        "CURRENCY" -> NavRoutes.CALC_CURRENCY
        "SALARY" -> NavRoutes.CALC_SALARY
        "COMPOUND" -> NavRoutes.CALC_COMPOUND
        "LOAN" -> NavRoutes.CALC_LOAN
        "MORTGAGE" -> NavRoutes.CALC_MORTGAGE
        "MARGIN" -> NavRoutes.CALC_MARGIN
        "ROI" -> NavRoutes.CALC_ROI
        "BREAKEVEN" -> NavRoutes.CALC_BREAKEVEN
        "DISCOUNT" -> NavRoutes.CALC_DISCOUNT
        "PERCENTAGE" -> NavRoutes.CALC_PERCENTAGE
        else -> NavRoutes.CALC_TAX
    }
}

internal fun calculatorOutlineIcon(key: String): ImageVector {
    return when (key) {
        "TAX" -> Icons.Outlined.ReceiptLong
        "CURRENCY" -> Icons.Default.SwapHoriz
        "SALARY" -> Icons.Outlined.AccountBalanceWallet
        "COMPOUND" -> Icons.Default.TrendingUp
        "MORTGAGE" -> Icons.Outlined.HomeWork
        "LOAN" -> Icons.Outlined.AccountBalance
        "MARGIN" -> Icons.Outlined.Percent
        "ROI" -> Icons.Outlined.ShowChart
        "BREAKEVEN" -> Icons.Default.CompareArrows
        "DISCOUNT" -> Icons.Outlined.LocalOffer
        "PERCENTAGE" -> Icons.Default.Percent
        else -> Icons.Outlined.Calculate
    }
}

internal fun calculatorShortChipRes(key: String): Int {
    return when (key) {
        "SALARY" -> R.string.chip_salary
        "COMPOUND" -> R.string.chip_compound
        "TAX" -> R.string.chip_tax
        "CURRENCY" -> R.string.chip_currency
        "LOAN" -> R.string.chip_loan
        "MORTGAGE" -> R.string.chip_mortgage
        "MARGIN" -> R.string.chip_margin
        "ROI" -> R.string.chip_roi
        "BREAKEVEN" -> R.string.chip_breakeven
        "DISCOUNT" -> R.string.chip_discount
        "PERCENTAGE" -> R.string.chip_percentage
        else -> R.string.calculate
    }
}
