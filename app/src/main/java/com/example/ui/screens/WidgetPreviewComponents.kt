package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.ScheduleType
import com.example.ui.navigation.NavRoutes
import com.example.widget.ChecklistGlanceReceiver
import com.example.widget.ChecklistWidgetData
import com.example.widget.ChecklistWidgetItem
import com.example.widget.GoalWidgetItem
import com.example.widget.GoalsGlanceReceiver
import com.example.widget.TodayGlanceReceiver
import com.example.widget.TodayWidgetDisplayItem
import com.example.widget.UpcomingGlanceReceiver
import com.example.widget.UpcomingWidgetDisplayItem
import java.util.Locale

enum class DexWidgetType(
    val id: String,
    val title: String,
    val headerTitle: String,
    val description: String,
    val isNew: Boolean,
    val receiverClass: Class<*>
) {
    UPCOMING(
        id = "upcoming",
        title = "Upcoming",
        headerTitle = "Upcoming",
        description = "Reminders, events and financial due dates",
        isNew = false,
        receiverClass = UpcomingGlanceReceiver::class.java
    ),
    TODAY(
        id = "today",
        title = "Today",
        headerTitle = "Today",
        description = "Your agenda for the day, hour by hour",
        isNew = false,
        receiverClass = TodayGlanceReceiver::class.java
    ),
    GOALS(
        id = "goals",
        title = "Plans and goals",
        headerTitle = "Goals",
        description = "Progress on active financial plans",
        isNew = false,
        receiverClass = GoalsGlanceReceiver::class.java
    ),
    CHECKLIST(
        id = "checklist",
        title = "Plan checklist",
        headerTitle = "Checklist",
        description = "Tick off steps from your active plan right on your home screen",
        isNew = true,
        receiverClass = ChecklistGlanceReceiver::class.java
    );

    companion object {
        fun fromId(id: String): DexWidgetType = entries.firstOrNull { it.id == id } ?: UPCOMING
    }
}

enum class DexWidgetSize(
    val key: String,
    val label: String
) {
    SMALL("s", "Small"),
    MEDIUM("m", "Medium"),
    LARGE("l", "Large");

    companion object {
        fun fromKey(key: String?): DexWidgetSize = when (key?.lowercase(Locale.US)) {
            "s", "small" -> SMALL
            "l", "large" -> LARGE
            else -> MEDIUM
        }
    }
}

@Immutable
data class DexWidgetComposePalette(
    val isDark: Boolean,
    val wbg: Color,
    val wtx: Color,
    val wmu: Color,
    val ws: Color,
    val wtrk: Color,
    val wg: Color
)

val DarkWidgetComposePalette = DexWidgetComposePalette(
    isDark = true,
    wbg = Color(0xFF1B1B1D),
    wtx = Color(0xFFF5F5F5),
    wmu = Color(0xFF8E8E93),
    ws = Color(0xFF262628),
    wtrk = Color(0xFF33333A),
    wg = Color(0xFF22E07A)
)

val LightWidgetComposePalette = DexWidgetComposePalette(
    isDark = false,
    wbg = Color(0xFFFFFFFF),
    wtx = Color(0xFF0E0E0F),
    wmu = Color(0xFF6B6B70),
    ws = Color(0xFFF1F1F3),
    wtrk = Color(0xFFE3E3E6),
    wg = Color(0xFF14A85A)
)

@Composable
fun rememberWidgetComposePalette(): DexWidgetComposePalette {
    val appPalette = rememberMoreSettingsPalette()
    return if (appPalette.isDark) DarkWidgetComposePalette else LightWidgetComposePalette
}

/**
 * Sample fallback data used ONLY inside the "Preview on home screen" gallery when the user selects
 * "Filled" and has not yet created any reminders, plans, or checklist items in their database.
 */
object WidgetSampleFallbackData {
    val sampleUpcoming = listOf(
        UpcomingWidgetDisplayItem(
            compoundId = "SAMPLE_UP_1",
            title = "Quarterly tax estimate",
            meta = "Today · 10:00 AM · Tax plan",
            day = "25",
            mon = "NOV",
            isToday = true,
            amountText = "$1,840",
            startAt = 0L
        ),
        UpcomingWidgetDisplayItem(
            compoundId = "SAMPLE_UP_2",
            title = "Business loan payment",
            meta = "Tomorrow · Business loan",
            day = "26",
            mon = "NOV",
            isToday = false,
            amountText = "$642",
            startAt = 0L
        ),
        UpcomingWidgetDisplayItem(
            compoundId = "SAMPLE_UP_3",
            title = "Emergency fund transfer",
            meta = "Fri · Auto-save",
            day = "28",
            mon = "NOV",
            isToday = false,
            amountText = "$400",
            startAt = 0L
        ),
        UpcomingWidgetDisplayItem(
            compoundId = "SAMPLE_UP_4",
            title = "Portfolio rebalance",
            meta = "Dec 2 · Compound plan",
            day = "2",
            mon = "DEC",
            isToday = false,
            amountText = "",
            startAt = 0L
        )
    )

    val sampleToday = listOf(
        TodayWidgetDisplayItem(
            compoundId = "SAMPLE_TD_1",
            title = "Quarterly tax estimate",
            meta = "Event · Tax plan",
            timeText = "10:00",
            amPmText = "AM",
            amountText = "$1,840",
            startAt = 0L
        ),
        TodayWidgetDisplayItem(
            compoundId = "SAMPLE_TD_2",
            title = "Review profit margin",
            meta = "Reminder · Q4 pricing",
            timeText = "2:00",
            amPmText = "PM",
            amountText = "",
            startAt = 0L
        ),
        TodayWidgetDisplayItem(
            compoundId = "SAMPLE_TD_3",
            title = "Move cash to high-yield",
            meta = "Due today · Emergency fund",
            timeText = "6:00",
            amPmText = "PM",
            amountText = "$500",
            startAt = 0L
        ),
        TodayWidgetDisplayItem(
            compoundId = "SAMPLE_TD_4",
            title = "Log November expenses",
            meta = "Reminder · Monthly close",
            timeText = "8:30",
            amPmText = "PM",
            amountText = "",
            startAt = 0L
        )
    )

    val sampleGoals = listOf(
        GoalWidgetItem(
            planId = -1L,
            title = "Emergency fund",
            typeDisplayName = "Savings Goal",
            completedActionable = 2,
            totalActionable = 5,
            progressPercent = 64,
            statusSubtitle = "2 of 5 milestones",
            savedAmountText = "$3,200",
            targetAmountText = "$5,000"
        ),
        GoalWidgetItem(
            planId = -2L,
            title = "Equipment loan payoff",
            typeDisplayName = "Debt Payoff",
            completedActionable = 3,
            totalActionable = 8,
            progressPercent = 35,
            statusSubtitle = "3 of 8 milestones",
            savedAmountText = "$4,200",
            targetAmountText = "$12,000"
        ),
        GoalWidgetItem(
            planId = -3L,
            title = "Tax reserve 2026",
            typeDisplayName = "Tax Plan",
            completedActionable = 3,
            totalActionable = 4,
            progressPercent = 82,
            statusSubtitle = "3 of 4 milestones",
            savedAmountText = "$6,560",
            targetAmountText = "$8,000"
        )
    )

    val sampleChecklist = ChecklistWidgetData(
        planId = -1L,
        planTitle = "Emergency fund",
        completedCount = 2,
        totalCount = 5,
        progressPercent = 40,
        items = listOf(
            ChecklistWidgetItem(id = -101L, planId = -1L, parentItemId = -1L, title = "Open high-yield account", amountText = "", completed = true),
            ChecklistWidgetItem(id = -102L, planId = -1L, parentItemId = -1L, title = "First $1,000 buffer", amountText = "$1,000", completed = true),
            ChecklistWidgetItem(id = -103L, planId = -1L, parentItemId = -1L, title = "Cover 1 month of expenses", amountText = "$2,200", completed = false),
            ChecklistWidgetItem(id = -104L, planId = -1L, parentItemId = -1L, title = "Automate Friday transfer", amountText = "$400", completed = false),
            ChecklistWidgetItem(id = -105L, planId = -1L, parentItemId = -1L, title = "Reach 3-month target", amountText = "$5,000", completed = false)
        )
    )
}

/**
 * Radial dark stage backdrop (`.stage` in `DexCalc · Widgets.html`).
 */
@Composable
fun WidgetPreviewStage(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2F3552),
                        Color(0xFF161722),
                        Color(0xFF09090C)
                    ),
                    center = Offset(120f, 0f),
                    radius = 900f
                )
            )
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Vector icon renderer for the 4 widget types (`cal`, `day`, `goal`, `list`), brand calculator mark,
 * plus icon, home icon, and checkmark matching the SVGs in `DexCalc · Widgets.html`.
 */
@Composable
fun WidgetSvgIcon(
    type: String,
    tint: Color,
    size: Dp = 20.dp,
    strokeWidthDp: Dp = 1.9.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sx = w / 24f
        val sy = h / 24f
        val stroke = Stroke(
            width = strokeWidthDp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        when (type) {
            "cal" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(3.5f * sx, 4.5f * sy),
                    size = Size(17f * sx, 16f * sy),
                    cornerRadius = CornerRadius(3f * sx, 3f * sy),
                    style = stroke
                )
                drawLine(tint, Offset(3.5f * sx, 9.5f * sy), Offset(20.5f * sx, 9.5f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(8f * sx, 3f * sy), Offset(8f * sx, 6f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(16f * sx, 3f * sy), Offset(16f * sx, 6f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            "day" -> {
                drawCircle(
                    color = tint,
                    radius = 8.5f * sx,
                    center = Offset(12f * sx, 12f * sy),
                    style = stroke
                )
                val p = Path().apply {
                    moveTo(8.5f * sx, 12.2f * sy)
                    lineTo(11f * sx, 14.7f * sy)
                    lineTo(15.8f * sx, 9.8f * sy)
                }
                drawPath(p, color = tint, style = stroke)
            }
            "goal" -> {
                drawCircle(color = tint, radius = 9f * sx, center = Offset(12f * sx, 12f * sy), style = stroke)
                drawCircle(color = tint, radius = 5f * sx, center = Offset(12f * sx, 12f * sy), style = stroke)
                drawCircle(color = tint, radius = 1.8f * sx, center = Offset(12f * sx, 12f * sy))
            }
            "list" -> {
                val p1 = Path().apply {
                    moveTo(4f * sx, 7f * sy)
                    lineTo(6.2f * sx, 9.2f * sy)
                    lineTo(9.8f * sx, 5.5f * sy)
                }
                drawPath(p1, color = tint, style = stroke)
                drawLine(tint, Offset(13f * sx, 7.5f * sy), Offset(20f * sx, 7.5f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)

                val p2 = Path().apply {
                    moveTo(4f * sx, 15.5f * sy)
                    lineTo(6.2f * sx, 17.7f * sy)
                    lineTo(9.8f * sx, 14f * sy)
                }
                drawPath(p2, color = tint, style = stroke)
                drawLine(tint, Offset(13f * sx, 16f * sy), Offset(20f * sx, 16f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            "home" -> {
                val p = Path().apply {
                    moveTo(4f * sx, 10.5f * sy)
                    lineTo(12f * sx, 4f * sy)
                    lineTo(20f * sx, 10.5f * sy)
                    lineTo(20f * sx, 19f * sy)
                    lineTo(4f * sx, 19f * sy)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            "plus" -> {
                drawLine(tint, Offset(12f * sx, 5f * sy), Offset(12f * sx, 19f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(tint, Offset(5f * sx, 12f * sy), Offset(19f * sx, 12f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            "check" -> {
                val p = Path().apply {
                    moveTo(5f * sx, 12.5f * sy)
                    lineTo(10f * sx, 17.5f * sy)
                    lineTo(19f * sx, 7.5f * sy)
                }
                drawPath(p, color = tint, style = stroke)
            }
            "calc_mark" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(5f * sx, 3f * sy),
                    size = Size(14f * sx, 18f * sy),
                    cornerRadius = CornerRadius(2f * sx, 2f * sy),
                    style = stroke
                )
                drawLine(tint, Offset(8f * sx, 7f * sy), Offset(16f * sx, 7f * sy), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val dotR = 1.15f * sx
                for (cx in floatArrayOf(8.8f, 12f, 15.2f)) {
                    for (cy in floatArrayOf(12f, 16f)) {
                        drawCircle(color = tint, radius = dotR, center = Offset(cx * sx, cy * sy))
                    }
                }
            }
        }
    }
}

fun DexWidgetType.svgIconKey(): String = when (this) {
    DexWidgetType.UPCOMING -> "cal"
    DexWidgetType.TODAY -> "day"
    DexWidgetType.GOALS -> "goal"
    DexWidgetType.CHECKLIST -> "list"
}

/**
 * Faithful Compose replica of the home-screen widget (`.w`, `.w.s`, `.w.m`, `.w.l`)
 * used in both the Widget Manager cards, the Add Widget sheet, and the Home Screen Preview experience.
 */
@Composable
fun DexWidgetPreviewCard(
    widgetType: DexWidgetType,
    widgetSize: DexWidgetSize,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    upcomingItems: List<UpcomingWidgetDisplayItem>,
    todayItems: List<TodayWidgetDisplayItem>,
    goalsItems: List<GoalWidgetItem>,
    checklistData: ChecklistWidgetData?,
    onToggleChecklistItem: (ChecklistWidgetItem) -> Unit,
    onNavigateToRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    fillGridWidth: Boolean = false
) {
    val targetHeight = when (widgetSize) {
        DexWidgetSize.SMALL -> 168.dp
        DexWidgetSize.MEDIUM -> 168.dp
        DexWidgetSize.LARGE -> 336.dp
    }

    val widthModifier = when {
        fillGridWidth -> Modifier.fillMaxWidth()
        widgetSize == DexWidgetSize.SMALL -> Modifier.width(168.dp)
        else -> Modifier.fillMaxWidth()
    }

    val plusDestinationRoute = when (widgetType) {
        DexWidgetType.UPCOMING -> NavRoutes.createScheduleRoute(type = ScheduleType.REMINDER)
        DexWidgetType.TODAY -> NavRoutes.createScheduleRoute(type = ScheduleType.TASK)
        DexWidgetType.GOALS -> NavRoutes.CREATE_PLAN
        DexWidgetType.CHECKLIST -> {
            if (checklistData != null && checklistData.planId > 0L) {
                NavRoutes.planDetailRoute(checklistData.planId)
            } else {
                NavRoutes.PLANS
            }
        }
    }

    Column(
        modifier = modifier
            .then(widthModifier)
            .height(targetHeight)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(RoundedCornerShape(26.dp))
            .background(palette.wbg)
            .border(
                width = 1.dp,
                color = if (palette.isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.06f),
                shape = RoundedCornerShape(26.dp)
            )
            .padding(14.dp)
            .testTag("widget_preview_${widgetType.id}_${widgetSize.key}"),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header (.wh)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.wtx),
                    contentAlignment = Alignment.Center
                ) {
                    WidgetSvgIcon(
                        type = "calc_mark",
                        tint = palette.wbg,
                        size = 12.dp,
                        strokeWidthDp = 2.dp
                    )
                }
                Text(
                    text = widgetType.headerTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = palette.wtx
                    )
                )
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.ws)
                    .clickable { onNavigateToRoute(plusDestinationRoute) }
                    .testTag("widget_header_plus_${widgetType.id}"),
                contentAlignment = Alignment.Center
            ) {
                WidgetSvgIcon(
                    type = "plus",
                    tint = palette.wtx,
                    size = 14.dp,
                    strokeWidthDp = 2.2.dp
                )
            }
        }

        // Body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (widgetType) {
                DexWidgetType.UPCOMING -> UpcomingPreviewBody(
                    size = widgetSize,
                    palette = palette,
                    hideAmounts = hideAmounts,
                    items = upcomingItems,
                    onCtaClick = { onNavigateToRoute(plusDestinationRoute) }
                )
                DexWidgetType.TODAY -> TodayPreviewBody(
                    size = widgetSize,
                    palette = palette,
                    hideAmounts = hideAmounts,
                    items = todayItems,
                    onCtaClick = { onNavigateToRoute(plusDestinationRoute) }
                )
                DexWidgetType.GOALS -> GoalsPreviewBody(
                    size = widgetSize,
                    palette = palette,
                    hideAmounts = hideAmounts,
                    items = goalsItems,
                    onCtaClick = { onNavigateToRoute(plusDestinationRoute) }
                )
                DexWidgetType.CHECKLIST -> ChecklistPreviewBody(
                    size = widgetSize,
                    palette = palette,
                    hideAmounts = hideAmounts,
                    data = checklistData,
                    onToggleItem = onToggleChecklistItem,
                    onCtaClick = { onNavigateToRoute(plusDestinationRoute) }
                )
            }
        }
    }
}

@Composable
private fun WidgetEmptyStateCompose(
    iconKey: String,
    title: String,
    subtitle: String,
    ctaLabel: String,
    size: DexWidgetSize,
    palette: DexWidgetComposePalette,
    onCtaClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.ws),
            contentAlignment = Alignment.Center
        ) {
            WidgetSvgIcon(
                type = iconKey,
                tint = palette.wmu,
                size = 18.dp,
                strokeWidthDp = 1.9.dp
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
                color = palette.wtx
            )
        )
        if (size != DexWidgetSize.SMALL) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 11.sp,
                    color = palette.wmu
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.ws)
                    .clickable(onClick = onCtaClick)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ctaLabel,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.wtx
                    )
                )
            }
        }
    }
}

@Composable
private fun WidgetBottomCtaCompose(
    label: String,
    palette: DexWidgetComposePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.ws)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        WidgetSvgIcon(
            type = "plus",
            tint = palette.wtx,
            size = 14.dp,
            strokeWidthDp = 2.2.dp
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.wtx
            )
        )
    }
}

@Composable
private fun UpcomingPreviewBody(
    size: DexWidgetSize,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    items: List<UpcomingWidgetDisplayItem>,
    onCtaClick: () -> Unit
) {
    if (items.isEmpty()) {
        WidgetEmptyStateCompose(
            iconKey = "cal",
            title = "No reminders or due dates",
            subtitle = "Add your next tax, loan or review date",
            ctaLabel = "Add reminder",
            size = size,
            palette = palette,
            onCtaClick = onCtaClick
        )
        return
    }

    when (size) {
        DexWidgetSize.SMALL -> {
            val first = items.first()
            val shortMeta = first.meta.split(" · ").let { parts ->
                if (parts.size >= 2) "${parts[0]} · ${parts[1]}" else first.meta
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = "NEXT UP",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        color = palette.wmu
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = first.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = palette.wtx
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = shortMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        color = palette.wmu
                    )
                )
                if (items.size > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "+${items.size - 1} more",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.wmu
                        )
                    )
                }
            }
        }
        DexWidgetSize.MEDIUM -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.take(2).forEach { item ->
                    UpcomingRowCompose(item = item, palette = palette, hideAmounts = hideAmounts)
                }
            }
        }
        DexWidgetSize.LARGE -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.take(4).forEach { item ->
                        UpcomingRowCompose(item = item, palette = palette, hideAmounts = hideAmounts)
                    }
                }
                WidgetBottomCtaCompose(
                    label = "Add reminder",
                    palette = palette,
                    onClick = onCtaClick
                )
            }
        }
    }
}

@Composable
private fun UpcomingRowCompose(
    item: UpcomingWidgetDisplayItem,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean
) {
    val badgeBg = if (item.isToday) palette.wtx else palette.wtrk
    val badgeTx = if (item.isToday) palette.wbg else palette.wtx

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ws)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(badgeBg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = item.day,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 14.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = badgeTx
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.mon,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 8.sp,
                    lineHeight = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = badgeTx.copy(alpha = 0.78f)
                )
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    color = palette.wtx
                )
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = item.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 11.sp,
                    color = palette.wmu
                )
            )
        }

        if (item.amountText.isNotBlank()) {
            Text(
                text = if (hideAmounts) "••••" else item.amountText,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = palette.wtx
                )
            )
        }
    }
}

@Composable
private fun TodayPreviewBody(
    size: DexWidgetSize,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    items: List<TodayWidgetDisplayItem>,
    onCtaClick: () -> Unit
) {
    if (items.isEmpty()) {
        WidgetEmptyStateCompose(
            iconKey = "day",
            title = "You’re clear today",
            subtitle = "No tasks or reminders scheduled",
            ctaLabel = "Add task",
            size = size,
            palette = palette,
            onCtaClick = onCtaClick
        )
        return
    }

    when (size) {
        DexWidgetSize.SMALL -> {
            val first = items.first()
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = "${items.size}",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 40.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.6).sp,
                        color = palette.wtx
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (items.size == 1) "thing today" else "things today",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = palette.wtx
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Next · ${first.timeText} ${first.amPmText}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        color = palette.wmu
                    )
                )
            }
        }
        DexWidgetSize.MEDIUM -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.take(2).forEach { item ->
                    TodayRowCompose(item = item, palette = palette, hideAmounts = hideAmounts)
                }
            }
        }
        DexWidgetSize.LARGE -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.take(4).forEach { item ->
                        TodayRowCompose(item = item, palette = palette, hideAmounts = hideAmounts)
                    }
                }
                WidgetBottomCtaCompose(
                    label = "Add task",
                    palette = palette,
                    onClick = onCtaClick
                )
            }
        }
    }
}

@Composable
private fun TodayRowCompose(
    item: TodayWidgetDisplayItem,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ws)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.width(38.dp)) {
            Text(
                text = item.timeText,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = palette.wtx
                )
            )
            Text(
                text = item.amPmText,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.wmu
                )
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    color = palette.wtx
                )
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = item.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 11.sp,
                    color = palette.wmu
                )
            )
        }

        if (item.amountText.isNotBlank()) {
            Text(
                text = if (hideAmounts) "••••" else item.amountText,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = palette.wtx
                )
            )
        }
    }
}

@Composable
private fun GoalsPreviewBody(
    size: DexWidgetSize,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    items: List<GoalWidgetItem>,
    onCtaClick: () -> Unit
) {
    if (items.isEmpty()) {
        WidgetEmptyStateCompose(
            iconKey = "goal",
            title = "No active plans",
            subtitle = "Track savings, debt or investments",
            ctaLabel = "Start a plan",
            size = size,
            palette = palette,
            onCtaClick = onCtaClick
        )
        return
    }

    when (size) {
        DexWidgetSize.SMALL -> {
            val first = items.first()
            val subtitle = if (first.savedAmountText.isNotBlank() && first.targetAmountText.isNotBlank()) {
                if (hideAmounts) "•••• of ••••" else "${first.savedAmountText} of ${first.targetAmountText}"
            } else {
                first.statusSubtitle
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 64dp circular progress ring (.ring)
                Box(
                    modifier = Modifier.size(64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 6.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
                        drawArc(
                            color = palette.wtrk,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        val clamped = first.progressPercent.coerceIn(0, 100)
                        if (clamped > 0) {
                            drawArc(
                                color = palette.wg,
                                startAngle = -90f,
                                sweepAngle = 360f * (clamped / 100f),
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Text(
                        text = "${first.progressPercent}%",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            color = palette.wtx
                        )
                    )
                }

                Column {
                    Text(
                        text = first.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.15).sp,
                            color = palette.wtx
                        )
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            color = palette.wmu
                        )
                    )
                }
            }
        }
        DexWidgetSize.MEDIUM -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.take(2).forEach { goal ->
                    GoalCardCompose(goal = goal, palette = palette, hideAmounts = hideAmounts)
                }
            }
        }
        DexWidgetSize.LARGE -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.take(3).forEach { goal ->
                        GoalCardCompose(goal = goal, palette = palette, hideAmounts = hideAmounts)
                    }
                }
                WidgetBottomCtaCompose(
                    label = "Start a plan",
                    palette = palette,
                    onClick = onCtaClick
                )
            }
        }
    }
}

@Composable
private fun GoalCardCompose(
    goal: GoalWidgetItem,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean
) {
    val milestonesText = if (goal.totalActionable > 0) {
        "${goal.completedActionable} of ${goal.totalActionable} milestones"
    } else {
        goal.statusSubtitle
    }
    val subText = if (goal.savedAmountText.isNotBlank() && goal.targetAmountText.isNotBlank()) {
        val amtPart = if (hideAmounts) "•••• of ••••" else "${goal.savedAmountText} of ${goal.targetAmountText}"
        "$amtPart · $milestonesText"
    } else {
        milestonesText
    }

    val animatedFraction by animateFloatAsState(
        targetValue = (goal.progressPercent.coerceIn(0, 100) / 100f),
        animationSpec = tween(250),
        label = "goal_bar"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ws)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = goal.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    color = palette.wtx
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${goal.progressPercent}%",
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.wg
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(palette.wtrk)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.wg)
            )
        }

        Text(
            text = subText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 11.sp,
                color = palette.wmu
            )
        )
    }
}

@Composable
private fun ChecklistPreviewBody(
    size: DexWidgetSize,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    data: ChecklistWidgetData?,
    onToggleItem: (ChecklistWidgetItem) -> Unit,
    onCtaClick: () -> Unit
) {
    if (data == null || data.items.isEmpty()) {
        WidgetEmptyStateCompose(
            iconKey = "list",
            title = "No checklist yet",
            subtitle = "Add steps to a financial plan",
            ctaLabel = "Add items",
            size = size,
            palette = palette,
            onCtaClick = onCtaClick
        )
        return
    }

    val animatedFraction by animateFloatAsState(
        targetValue = (data.progressPercent.coerceIn(0, 100) / 100f),
        animationSpec = tween(250),
        label = "checklist_bar"
    )

    when (size) {
        DexWidgetSize.SMALL -> {
            val nextItem = data.items.firstOrNull { !it.completed }
            val nextLabel = if (nextItem != null) "Next · ${nextItem.title}" else "All done"

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = data.planTitle.uppercase(Locale.US),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                        color = palette.wmu
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${data.completedCount} of ${data.totalCount}",
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 32.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.3).sp,
                        color = palette.wtx
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.wtrk)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFraction)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.wg)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = nextLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = MoreSettingsInterFont,
                        fontSize = 12.sp,
                        color = palette.wmu
                    )
                )
            }
        }
        DexWidgetSize.MEDIUM -> {
            val visible = data.items
                .sortedBy { if (it.completed) 1 else 0 }
                .take(2)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = data.planTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.wmu
                        )
                    )
                    Text(
                        text = "${data.completedCount} of ${data.totalCount} done",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.wmu
                        )
                    )
                }

                visible.forEach { item ->
                    ChecklistRowCompose(
                        item = item,
                        palette = palette,
                        hideAmounts = hideAmounts,
                        onClick = { onToggleItem(item) }
                    )
                }
            }
        }
        DexWidgetSize.LARGE -> {
            val visible = data.items.take(5)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = data.planTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.wmu
                        )
                    )
                    Text(
                        text = "${data.completedCount} of ${data.totalCount} done",
                        style = TextStyle(
                            fontFamily = MoreSettingsInterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.wmu
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.wtrk)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFraction)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.wg)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                visible.forEach { item ->
                    ChecklistRowCompose(
                        item = item,
                        palette = palette,
                        hideAmounts = hideAmounts,
                        onClick = { onToggleItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistRowCompose(
    item: ChecklistWidgetItem,
    palette: DexWidgetComposePalette,
    hideAmounts: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ws)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag("widget_checklist_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .then(
                    if (item.completed) {
                        Modifier.background(palette.wg)
                    } else {
                        Modifier.border(2.dp, palette.wmu, CircleShape)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (item.completed) {
                WidgetSvgIcon(
                    type = "check",
                    tint = Color(0xFF0A1F13),
                    size = 13.dp,
                    strokeWidthDp = 2.6.dp
                )
            }
        }

        Text(
            text = item.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = TextStyle(
                fontFamily = MoreSettingsInterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.15).sp,
                color = if (item.completed) palette.wmu else palette.wtx,
                textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None
            )
        )

        if (item.amountText.isNotBlank()) {
            Text(
                text = if (hideAmounts) "••••" else item.amountText,
                style = TextStyle(
                    fontFamily = MoreSettingsInterFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.wmu
                )
            )
        }
    }
}
