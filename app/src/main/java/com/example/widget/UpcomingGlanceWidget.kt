package com.example.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.data.db.ScheduleType
import com.example.ui.navigation.NavRoutes

class UpcomingGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val items = DexCalcWidgetUpdater.loadUpcomingDisplayItems(context)
        val isDark = DexCalcWidgetUpdater.resolveWidgetIsDark(context)
        val hideAmounts = DexCalcWidgetUpdater.loadWidgetHideAmounts(context)
        val palette = WidgetGlanceDesign.palette(isDark)

        val openCalendarIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, NavRoutes.CALENDAR)
        val addReminderIntent = WidgetGlanceDesign.buildDeepLinkIntent(
            context,
            NavRoutes.createScheduleRoute(type = ScheduleType.REMINDER)
        )

        provideContent {
            val size = LocalSize.current
            val sizeBucket = WidgetGlanceDesign.classifySize(size)
            UpcomingWidgetContent(
                context = context,
                items = items,
                sizeBucket = sizeBucket,
                palette = palette,
                hideAmounts = hideAmounts,
                openCalendarIntent = openCalendarIntent,
                addReminderIntent = addReminderIntent
            )
        }
    }

    @Composable
    private fun UpcomingWidgetContent(
        context: Context,
        items: List<UpcomingWidgetDisplayItem>,
        sizeBucket: WidgetSizeBucket,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean,
        openCalendarIntent: Intent,
        addReminderIntent: Intent
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(26.dp)
                .background(ColorProvider(palette.wbg))
                .padding(14.dp)
        ) {
            GlanceWidgetHeader(
                title = "Upcoming",
                palette = palette,
                openHeaderIntent = openCalendarIntent,
                plusActionIntent = addReminderIntent
            )

            if (items.isEmpty()) {
                GlanceWidgetEmptyState(
                    iconType = WidgetEmptyIconType.CALENDAR,
                    title = "No reminders or due dates",
                    subtitle = "Add your next tax, loan or review date",
                    ctaLabel = "Add reminder",
                    sizeBucket = sizeBucket,
                    palette = palette,
                    ctaIntent = addReminderIntent,
                    modifier = GlanceModifier.defaultWeight()
                )
            } else {
                when (sizeBucket) {
                    WidgetSizeBucket.SMALL -> {
                        val first = items.first()
                        val itemIntent = WidgetGlanceDesign.buildDeepLinkIntent(
                            context,
                            NavRoutes.scheduleDetailRoute(first.compoundId)
                        )
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                                .clickable(actionStartActivity(itemIntent))
                        ) {
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            Text(
                                text = "NEXT UP",
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Text(
                                text = first.title,
                                style = TextStyle(
                                    color = ColorProvider(palette.wtx),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 2
                            )
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Text(
                                text = first.meta.substringBefore(" · ", first.meta).let { day ->
                                    val parts = first.meta.split(" · ")
                                    if (parts.size >= 2) "${parts[0]} · ${parts[1]}" else first.meta
                                },
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 12.sp
                                ),
                                maxLines = 1
                            )
                            if (items.size > 1) {
                                Spacer(modifier = GlanceModifier.height(6.dp))
                                Text(
                                    text = "+${items.size - 1} more",
                                    style = TextStyle(
                                        color = ColorProvider(palette.wmu),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    WidgetSizeBucket.MEDIUM -> {
                        val visible = items.take(2)
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            visible.forEachIndexed { index, item ->
                                UpcomingRowGlance(
                                    context = context,
                                    item = item,
                                    palette = palette,
                                    hideAmounts = hideAmounts
                                )
                                if (index < visible.lastIndex) {
                                    Spacer(modifier = GlanceModifier.height(6.dp))
                                }
                            }
                        }
                    }
                    WidgetSizeBucket.LARGE -> {
                        val visible = items.take(4)
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            visible.forEachIndexed { index, item ->
                                UpcomingRowGlance(
                                    context = context,
                                    item = item,
                                    palette = palette,
                                    hideAmounts = hideAmounts
                                )
                                if (index < visible.lastIndex) {
                                    Spacer(modifier = GlanceModifier.height(6.dp))
                                }
                            }
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            GlanceWidgetBottomCta(
                                label = "Add reminder",
                                palette = palette,
                                ctaIntent = addReminderIntent
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun UpcomingRowGlance(
        context: Context,
        item: UpcomingWidgetDisplayItem,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean
    ) {
        val itemIntent = WidgetGlanceDesign.buildDeepLinkIntent(
            context,
            NavRoutes.scheduleDetailRoute(item.compoundId)
        )
        val badgeBg = if (item.isToday) palette.wtx else palette.wtrk
        val badgeTx = if (item.isToday) palette.wbg else palette.wtx

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(50.dp)
                .cornerRadius(18.dp)
                .background(ColorProvider(palette.ws))
                .clickable(actionStartActivity(itemIntent))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .size(36.dp)
                    .cornerRadius(12.dp)
                    .background(ColorProvider(badgeBg)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.day,
                    style = TextStyle(
                        color = ColorProvider(badgeTx),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = item.mon,
                    style = TextStyle(
                        color = ColorProvider(badgeTx),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.width(10.dp))

            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = item.title,
                    style = TextStyle(
                        color = ColorProvider(palette.wtx),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = item.meta,
                    style = TextStyle(
                        color = ColorProvider(palette.wmu),
                        fontSize = 11.sp
                    ),
                    maxLines = 1
                )
            }

            if (item.amountText.isNotBlank()) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = if (hideAmounts) "••••" else item.amountText,
                    style = TextStyle(
                        color = ColorProvider(palette.wtx),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

class UpcomingGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpcomingGlanceWidget()
}
