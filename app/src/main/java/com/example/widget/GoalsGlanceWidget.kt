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
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.ui.navigation.NavRoutes

class GoalsGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val plans = DexCalcWidgetUpdater.loadGoalsWidgetItems(context)
        val isDark = DexCalcWidgetUpdater.resolveWidgetIsDark(context)
        val hideAmounts = DexCalcWidgetUpdater.loadWidgetHideAmounts(context)
        val palette = WidgetGlanceDesign.palette(isDark)

        val openPlansIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, NavRoutes.PLANS)
        val createPlanIntent = WidgetGlanceDesign.buildDeepLinkIntent(context, NavRoutes.CREATE_PLAN)

        provideContent {
            val size = LocalSize.current
            val sizeBucket = WidgetGlanceDesign.classifySize(size)
            GoalsWidgetContent(
                context = context,
                plans = plans,
                sizeBucket = sizeBucket,
                palette = palette,
                hideAmounts = hideAmounts,
                openPlansIntent = openPlansIntent,
                createPlanIntent = createPlanIntent
            )
        }
    }

    @Composable
    private fun GoalsWidgetContent(
        context: Context,
        plans: List<GoalWidgetItem>,
        sizeBucket: WidgetSizeBucket,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean,
        openPlansIntent: Intent,
        createPlanIntent: Intent
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(26.dp)
                .background(ColorProvider(palette.wbg))
                .padding(14.dp)
        ) {
            GlanceWidgetHeader(
                title = "Goals",
                palette = palette,
                openHeaderIntent = openPlansIntent,
                plusActionIntent = createPlanIntent
            )

            if (plans.isEmpty()) {
                GlanceWidgetEmptyState(
                    iconType = WidgetEmptyIconType.GOAL,
                    title = "No active plans",
                    subtitle = "Track savings, debt or investments",
                    ctaLabel = "Start a plan",
                    sizeBucket = sizeBucket,
                    palette = palette,
                    ctaIntent = createPlanIntent,
                    modifier = GlanceModifier.defaultWeight()
                )
            } else {
                when (sizeBucket) {
                    WidgetSizeBucket.SMALL -> {
                        val first = plans.first()
                        val planIntent = WidgetGlanceDesign.buildDeepLinkIntent(
                            context,
                            NavRoutes.planDetailRoute(first.planId)
                        )
                        val ringBmp = WidgetGlanceDesign.createCircularRingBitmap(first.progressPercent, palette)
                        val subText = formatGoalSmallSubtitle(first, hideAmounts)

                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                                .clickable(actionStartActivity(planIntent))
                        ) {
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Image(
                                provider = ImageProvider(ringBmp),
                                contentDescription = "${first.progressPercent}%",
                                modifier = GlanceModifier.size(64.dp)
                            )
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            Text(
                                text = first.title,
                                style = TextStyle(
                                    color = ColorProvider(palette.wtx),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Text(
                                text = subText,
                                style = TextStyle(
                                    color = ColorProvider(palette.wmu),
                                    fontSize = 12.sp
                                ),
                                maxLines = 1
                            )
                        }
                    }
                    WidgetSizeBucket.MEDIUM -> {
                        val visible = plans.take(2)
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            visible.forEachIndexed { index, plan ->
                                GoalCardGlance(
                                    context = context,
                                    plan = plan,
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
                        val visible = plans.take(3)
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .defaultWeight()
                        ) {
                            visible.forEachIndexed { index, plan ->
                                GoalCardGlance(
                                    context = context,
                                    plan = plan,
                                    palette = palette,
                                    hideAmounts = hideAmounts
                                )
                                if (index < visible.lastIndex) {
                                    Spacer(modifier = GlanceModifier.height(6.dp))
                                }
                            }
                            Spacer(modifier = GlanceModifier.defaultWeight())
                            GlanceWidgetBottomCta(
                                label = "Start a plan",
                                palette = palette,
                                ctaIntent = createPlanIntent
                            )
                        }
                    }
                }
            }
        }
    }

    private fun formatGoalSmallSubtitle(plan: GoalWidgetItem, hideAmounts: Boolean): String {
        return if (plan.savedAmountText.isNotBlank() && plan.targetAmountText.isNotBlank()) {
            if (hideAmounts) "•••• of ••••" else "${plan.savedAmountText} of ${plan.targetAmountText}"
        } else {
            plan.statusSubtitle
        }
    }

    private fun formatGoalCardSubtitle(plan: GoalWidgetItem, hideAmounts: Boolean): String {
        val milestonesText = if (plan.totalActionable > 0) {
            "${plan.completedActionable} of ${plan.totalActionable} milestones"
        } else {
            plan.statusSubtitle
        }
        return if (plan.savedAmountText.isNotBlank() && plan.targetAmountText.isNotBlank()) {
            val amtPart = if (hideAmounts) "•••• of ••••" else "${plan.savedAmountText} of ${plan.targetAmountText}"
            "$amtPart · $milestonesText"
        } else {
            milestonesText
        }
    }

    @Composable
    private fun GoalCardGlance(
        context: Context,
        plan: GoalWidgetItem,
        palette: WidgetGlancePalette,
        hideAmounts: Boolean
    ) {
        val planIntent = WidgetGlanceDesign.buildDeepLinkIntent(
            context,
            NavRoutes.planDetailRoute(plan.planId)
        )
        val barBmp = WidgetGlanceDesign.createProgressBarBitmap(plan.progressPercent, palette)
        val subtitle = formatGoalCardSubtitle(plan, hideAmounts)

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(18.dp)
                .background(ColorProvider(palette.ws))
                .clickable(actionStartActivity(planIntent))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = plan.title,
                    style = TextStyle(
                        color = ColorProvider(palette.wtx),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = "${plan.progressPercent}%",
                    style = TextStyle(
                        color = ColorProvider(palette.wg),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.height(6.dp))
            Image(
                provider = ImageProvider(barBmp),
                contentDescription = "${plan.progressPercent}% progress",
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(6.dp)
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = ColorProvider(palette.wmu),
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }
    }
}

class GoalsGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GoalsGlanceWidget()
}
