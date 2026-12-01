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
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.data.db.ScheduleType
import com.example.ui.navigation.NavRoutes

class TodayGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val items = DexCalcWidgetUpdater.loadTodayDisplayItems(context)
        val isDark = DexCalcWidgetUpdater.resolveWidgetIsDark(context)
        val hideAmounts = DexCalcWidgetUpdater.loadWidgetHideAmounts(context)
        val palette = WidgetGlanceDesign.palette(isDark)

        val openCalendarIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, NavRoutes.CALENDAR)
        val addTaskIntent = WidgetGlanceDesign.buildDeepLinkIntent(
            context,
            NavRoutes.createScheduleRoute(type = ScheduleType.TASK)
        )

        provideContent {
            val size = LocalSize.current
            val sizeBucket = WidgetGlanceDesign.classifySize(size)
            TodayWidgetContent(
                context = context,
                items = items,
                sizeBucket = sizeBucket,
                palette = palette,
                hideAmounts = hideAmounts,
                openCalendarIntent = openCalendarIntent,
                addTaskIntent = addTaskIntent
            )
        }
    }

    @Composable
    private fun TodayWidgetContent(
        context: Context,
        items: List<TodayWidgetDisplayItem>,
        sizeBucket: WidgetSizeBucket,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean,
        openCalendarIntent: Intent,
        addTaskIntent: Intent
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(26.dp)
                .background(ColorProvider(palette.wbg))
                .padding(14.dp)
        ) {
            GlanceWidgetHeader(
                title = "Today",
                palette = palette,
                openHeaderIntent = openCalendarIntent,
                plusActionIntent = addTaskIntent
            )

            if (items.isEmpty()) {
                GlanceWidgetEmptyState(
                    iconType = WidgetEmptyIconType.TODAY,
                    title = "You’re clear today",
                    subtitle = "No tasks or reminders scheduled",
                    ctaLabel = "Add task",
                    sizeBucket = sizeBucket,
                    palette = palette,
                    ctaIntent = addTaskIntent,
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
                                text = "${items.size}",
                                style = TextStyle(
                                    color = ColorProvider(palette.wtx),
                                    fontSize = 40.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = if (items.size == 1) "thing today" else "things today",
                                style = TextStyle(
                                    color = ColorProvider(palette.wtx),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Text(
                                text = "Next · ${first.timeText} ${first.amPmText}",
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 12.sp
                                ),
                                maxLines = 1
                            )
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
                                TodayRowGlance(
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
                                TodayRowGlance(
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
                                label = "Add task",
                                palette = palette,
                                ctaIntent = addTaskIntent
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun TodayRowGlance(
        context: Context,
        item: TodayWidgetDisplayItem,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean
    ) {
        val itemIntent = WidgetGlanceDesign.buildDeepLinkIntent(
            context,
            NavRoutes.scheduleDetailRoute(item.compoundId)
        )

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
                modifier = GlanceModifier.width(42.dp)
            ) {
                Text(
                    text = item.timeText,
                    style = TextStyle(
                        color = ColorProvider(palette.wtx),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = item.amPmText,
                    style = TextStyle(
                        color = ColorProvider(palette.wmu),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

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

class TodayGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayGlanceWidget()
}
