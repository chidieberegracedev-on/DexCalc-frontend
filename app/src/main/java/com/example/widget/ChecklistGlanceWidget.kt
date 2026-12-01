package com.example.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.ui.navigation.NavRoutes
import java.util.Locale

class ToggleChecklistActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val checklistId = parameters[KEY_CHECKLIST_ID] ?: return
        val planId = parameters[KEY_PLAN_ID] ?: return
        val newCompleted = parameters[KEY_NEW_COMPLETED] ?: return

        DexCalcWidgetUpdater.toggleChecklistItemFromWidget(
            context = context,
            checklistItemId = checklistId,
            planId = planId,
            completed = newCompleted
        )
    }

    companion object {
        val KEY_CHECKLIST_ID = ActionParameters.Key<Long>("checklist_item_id")
        val KEY_PLAN_ID = ActionParameters.Key<Long>("checklist_plan_id")
        val KEY_NEW_COMPLETED = ActionParameters.Key<Boolean>("checklist_new_completed")
    }
}

class ChecklistGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = DexCalcWidgetUpdater.loadChecklistWidgetData(context)
        val isDark = DexCalcWidgetUpdater.resolveWidgetIsDark(context)
        val hideAmounts = DexCalcWidgetUpdater.loadWidgetHideAmounts(context)
        val palette = WidgetGlanceDesign.palette(isDark)

        val openDestinationRoute = if (data != null) {
            NavRoutes.planDetailRoute(data.planId)
        } else {
            NavRoutes.PLANS
        }
        val plusDestinationRoute = if (data != null) {
            NavRoutes.planDetailRoute(data.planId)
        } else {
            NavRoutes.CREATE_PLAN
        }

        val openPlanIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, openDestinationRoute)
        val addItemsIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, plusDestinationRoute)

        provideContent {
            val size = LocalSize.current
            val sizeBucket = WidgetGlanceDesign.classifySize(size)
            ChecklistWidgetContent(
                data = data,
                sizeBucket = sizeBucket,
                palette = palette,
                hideAmounts = hideAmounts,
                openPlanIntent = openPlanIntent,
                addItemsIntent = addItemsIntent
            )
        }
    }

    @Composable
    private fun ChecklistWidgetContent(
        data: ChecklistWidgetData?,
        sizeBucket: WidgetSizeBucket,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean,
        openPlanIntent: Intent,
        addItemsIntent: Intent
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(26.dp)
                .background(ColorProvider(palette.wbg))
                .padding(14.dp)
        ) {
            GlanceWidgetHeader(
                title = "Checklist",
                palette = palette,
                openHeaderIntent = openPlanIntent,
                plusActionIntent = addItemsIntent
            )

            if (data == null || data.items.isEmpty()) {
                GlanceWidgetEmptyState(
                    iconType = WidgetEmptyIconType.CHECKLIST,
                    title = "No checklist yet",
                    subtitle = "Add steps to a financial plan",
                    ctaLabel = "Add items",
                    sizeBucket = sizeBucket,
                    palette = palette,
                    ctaIntent = addItemsIntent,
                    modifier = GlanceModifier.defaultWeight()
                )
            } else {
                when (sizeBucket) {
                    WidgetSizeBucket.SMALL -> {
                        val barBmp = WidgetGlanceDesign.createProgressBarBitmap(data.progressPercent, palette)
                        val nextItem = data.items.firstOrNull { !it.completed }
                        val nextLabel = if (nextItem != null) {
                            "Next · ${nextItem.title}"
                        } else {
                            "All done"
                        }

                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                                .clickable(actionStartActivity(openPlanIntent))
                        ) {
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            Text(
                                text = data.planTitle.uppercase(Locale.US),
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Text(
                                text = "${data.completedCount} of ${data.totalCount}",
                                style = TextStyle(
                                    color = ColorProvider(palette.wtx),
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(8.dp))
                            Image(
                                provider = ImageProvider(barBmp),
                                contentDescription = "${data.progressPercent}% done",
                                contentScale = ContentScale.FillBounds,
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                            Spacer(modifier = GlanceModifier.height(8.dp))
                            Text(
                                text = nextLabel,
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 12.sp
                                ),
                                maxLines = 1
                            )
                        }
                    }
                    WidgetSizeBucket.MEDIUM -> {
                        // In Medium, sort uncompleted items first, showing up to 2 rows
                        val visible = data.items
                            .sortedBy { if (it.completed) 1 else 0 }
                            .take(2)

                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = data.planTitle,
                                    style = TextStyle(
                                        color = ColorProvider(palette.wmu),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Text(
                                    text = "${data.completedCount} of ${data.totalCount} done",
                                    style = TextStyle(
                                        color = ColorProvider(palette.wmu),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }

                            visible.forEachIndexed { index, item ->
                                ChecklistRowGlance(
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
                        val barBmp = WidgetGlanceDesign.createProgressBarBitmap(data.progressPercent, palette)
                        val visible = data.items.take(5)

                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = data.planTitle,
                                    style = TextStyle(
                                        color = ColorProvider(palette.wmu),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Text(
                                    text = "${data.completedCount} of ${data.totalCount} done",
                                    style = TextStyle(
                                        color = ColorProvider(palette.wmu),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }

                            Image(
                                provider = ImageProvider(barBmp),
                                contentDescription = "${data.progressPercent}% done",
                                contentScale = ContentScale.FillBounds,
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )

                            Spacer(modifier = GlanceModifier.height(8.dp))

                            visible.forEachIndexed { index, item ->
                                ChecklistRowGlance(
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
                }
            }
        }
    }

    @Composable
    private fun ChecklistRowGlance(
        item: ChecklistWidgetItem,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean
    ) {
        val checkboxBmp = WidgetGlanceDesign.createCheckboxBitmap(item.completed, palette)
        val toggleAction = actionRunCallback<ToggleChecklistActionCallback>(
            actionParametersOf(
                ToggleChecklistActionCallback.KEY_CHECKLIST_ID to item.id,
                ToggleChecklistActionCallback.KEY_PLAN_ID to item.planId,
                ToggleChecklistActionCallback.KEY_NEW_COMPLETED to !item.completed
            )
        )
        val textColor = if (item.completed) palette.wmu else palette.wtx
        val textDeco = if (item.completed) TextDecoration.LineThrough else TextDecoration.None

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(44.dp)
                .cornerRadius(18.dp)
                .background(ColorProvider(palette.ws))
                .clickable(toggleAction)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(checkboxBmp),
                contentDescription = if (item.completed) "Completed" else "Not completed",
                modifier = GlanceModifier.size(22.dp)
            )
            Spacer(modifier = GlanceModifier.width(10.dp))
            Text(
                text = item.title,
                style = TextStyle(
                    color = ColorProvider(textColor),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textDecoration = textDeco
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            if (item.amountText.isNotBlank()) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = if (hideAmounts) "••••" else item.amountText,
                    style = TextStyle(
                        color = ColorProvider(palette.wmu),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

class ChecklistGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ChecklistGlanceWidget()
}
