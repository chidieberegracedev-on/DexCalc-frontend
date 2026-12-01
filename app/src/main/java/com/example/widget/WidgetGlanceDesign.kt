package com.example.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.reminder.NotificationHelper

enum class WidgetSizeBucket {
    SMALL,
    MEDIUM,
    LARGE
}

enum class WidgetEmptyIconType {
    CALENDAR,
    TODAY,
    GOAL,
    CHECKLIST
}

data class WidgetGlancePalette(
    val isDark: Boolean,
    val wbg: Color,
    val wtx: Color,
    val wmu: Color,
    val ws: Color,
    val wtrk: Color,
    val wg: Color,
    val wbgInt: Int,
    val wtxInt: Int,
    val wmuInt: Int,
    val wsInt: Int,
    val wtrkInt: Int,
    val wgInt: Int
)

object WidgetGlanceDesign {

    val DarkPalette = WidgetGlancePalette(
        isDark = true,
        wbg = Color(0xFF1B1B1D),
        wtx = Color(0xFFF5F5F5),
        wmu = Color(0xFF8E8E93),
        ws = Color(0xFF262628),
        wtrk = Color(0xFF33333A),
        wg = Color(0xFF22E07A),
        wbgInt = 0xFF1B1B1D.toInt(),
        wtxInt = 0xFFF5F5F5.toInt(),
        wmuInt = 0xFF8E8E93.toInt(),
        wsInt = 0xFF262628.toInt(),
        wtrkInt = 0xFF33333A.toInt(),
        wgInt = 0xFF22E07A.toInt()
    )

    val LightPalette = WidgetGlancePalette(
        isDark = false,
        wbg = Color(0xFFFFFFFF),
        wtx = Color(0xFF0E0E0F),
        wmu = Color(0xFF6B6B70),
        ws = Color(0xFFF1F1F3),
        wtrk = Color(0xFFE3E3E6),
        wg = Color(0xFF14A85A),
        wbgInt = 0xFFFFFFFF.toInt(),
        wtxInt = 0xFF0E0E0F.toInt(),
        wmuInt = 0xFF6B6B70.toInt(),
        wsInt = 0xFFF1F1F3.toInt(),
        wtrkInt = 0xFFE3E3E6.toInt(),
        wgInt = 0xFF14A85A.toInt()
    )

    fun palette(isDark: Boolean): WidgetGlancePalette = if (isDark) DarkPalette else LightPalette

    fun classifySize(size: DpSize): WidgetSizeBucket {
        val w = size.width
        val h = size.height
        if (w.value <= 0f && h.value <= 0f) return WidgetSizeBucket.MEDIUM
        return when {
            h >= 245.dp -> WidgetSizeBucket.LARGE
            w < 225.dp -> WidgetSizeBucket.SMALL
            else -> WidgetSizeBucket.MEDIUM
        }
    }

    fun buildDeepLinkIntent(context: Context, route: String): Intent {
        return Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_DEEP_LINK_ROUTE, route)
        }
    }

    /**
     * Renders the 20dp rounded `.mk` calculator badge in high-DPI bitmap form for Glance.
     */
    fun createBrandBadgeBitmap(palette: WidgetGlancePalette): Bitmap {
        val px = 60
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wtxInt
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), 18f, 18f, bgPaint)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wbgInt
            style = Paint.Style.STROKE
            strokeWidth = 5.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // Outer calculator frame
        canvas.drawRoundRect(RectF(14f, 10f, 46f, 50f), 6f, 6f, fgPaint)
        // Top display line
        canvas.drawLine(21f, 20f, 39f, 20f, fgPaint)
        // Keypad dots
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wbgInt
            style = Paint.Style.FILL
        }
        val xs = floatArrayOf(22f, 30f, 38f)
        val ys = floatArrayOf(31f, 40f)
        for (x in xs) {
            for (y in ys) {
                canvas.drawCircle(x, y, 2.8f, dotPaint)
            }
        }
        return bmp
    }

    /**
     * Renders the 28dp circular `.wp` + button for Glance widget headers.
     */
    fun createPlusButtonBitmap(palette: WidgetGlancePalette): Bitmap {
        val px = 84
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wsInt
            style = Paint.Style.FILL
        }
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, bgPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wtxInt
            style = Paint.Style.STROKE
            strokeWidth = 6.5f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(px / 2f, 25f, px / 2f, 59f, strokePaint)
        canvas.drawLine(25f, px / 2f, 59f, px / 2f, strokePaint)
        return bmp
    }

    /**
     * Renders the 64dp circular progress ring with centered percentage text for the Small Goals widget.
     */
    fun createCircularRingBitmap(percent: Int, palette: WidgetGlancePalette): Bitmap {
        val px = 192
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = 18f
        val inset = stroke / 2f + 6f
        val rect = RectF(inset, inset, px - inset, px - inset)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wtrkInt
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawOval(rect, trackPaint)

        val clamped = percent.coerceIn(0, 100)
        if (clamped > 0) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.wgInt
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            val sweep = 360f * (clamped / 100f)
            canvas.drawArc(rect, -90f, sweep, false, fillPaint)
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wtxInt
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val text = "$clamped%"
        val fm = textPaint.fontMetrics
        val baseline = (px / 2f) - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, px / 2f, baseline, textPaint)
        return bmp
    }

    /**
     * Renders a crisp 6dp pill progress bar with `--wtrk` track and `--wg` fill for Goals and Checklist widgets.
     */
    fun createProgressBarBitmap(percent: Int, palette: WidgetGlancePalette, widthPx: Int = 600, heightPx: Int = 18): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val radius = heightPx / 2f

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wtrkInt
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, trackPaint)

        val clamped = percent.coerceIn(0, 100)
        if (clamped > 0) {
            val fillW = (widthPx * (clamped / 100f)).coerceAtLeast(heightPx.toFloat())
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.wgInt
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(0f, 0f, fillW, heightPx.toFloat()), radius, radius, fillPaint)
        }
        return bmp
    }

    /**
     * Renders the 22dp circular checkbox (`.bx` unchecked or `.ck.d .bx` checked green with checkmark).
     */
    fun createCheckboxBitmap(checked: Boolean, palette: WidgetGlancePalette): Bitmap {
        val px = 66
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (checked) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.wgInt
                style = Paint.Style.FILL
            }
            canvas.drawCircle(px / 2f, px / 2f, px / 2f - 2f, fillPaint)

            val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF0A1F13.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 6.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val path = Path().apply {
                moveTo(20f, 34f)
                lineTo(29f, 43f)
                lineTo(46f, 24f)
            }
            canvas.drawPath(path, checkPaint)
        } else {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.wmuInt
                style = Paint.Style.STROKE
                strokeWidth = 5.5f
            }
            canvas.drawCircle(px / 2f, px / 2f, px / 2f - 4f, borderPaint)
        }
        return bmp
    }

    /**
     * Renders the 40dp circular empty-state icon badge (`.we-ic`).
     */
    fun createEmptyIconBitmap(type: WidgetEmptyIconType, palette: WidgetGlancePalette): Bitmap {
        val px = 120
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wsInt
            style = Paint.Style.FILL
        }
        canvas.drawCircle(px / 2f, px / 2f, px / 2f, bgPaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wmuInt
            style = Paint.Style.STROKE
            strokeWidth = 5.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        when (type) {
            WidgetEmptyIconType.CALENDAR -> {
                canvas.drawRoundRect(RectF(36f, 40f, 84f, 84f), 8f, 8f, iconPaint)
                canvas.drawLine(36f, 54f, 84f, 54f, iconPaint)
                canvas.drawLine(48f, 33f, 48f, 44f, iconPaint)
                canvas.drawLine(72f, 33f, 72f, 44f, iconPaint)
            }
            WidgetEmptyIconType.TODAY -> {
                canvas.drawCircle(60f, 60f, 24f, iconPaint)
                val check = Path().apply {
                    moveTo(49f, 60f)
                    lineTo(57f, 68f)
                    lineTo(72f, 52f)
                }
                canvas.drawPath(check, iconPaint)
            }
            WidgetEmptyIconType.GOAL -> {
                canvas.drawCircle(60f, 60f, 25f, iconPaint)
                canvas.drawCircle(60f, 60f, 14f, iconPaint)
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.wmuInt
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(60f, 60f, 5f, dotPaint)
            }
            WidgetEmptyIconType.CHECKLIST -> {
                val check = Path().apply {
                    moveTo(36f, 50f)
                    lineTo(43f, 57f)
                    lineTo(54f, 44f)
                }
                canvas.drawPath(check, iconPaint)
                canvas.drawLine(63f, 51f, 84f, 51f, iconPaint)
                canvas.drawLine(38f, 71f, 84f, 71f, iconPaint)
            }
        }
        return bmp
    }
}

/**
 * Shared Widget Header (`.wh`) used by all 4 Glance widgets across Small, Medium, and Large sizes.
 */
@Composable
fun GlanceWidgetHeader(
    title: String,
    palette: WidgetGlancePalette,
    openHeaderIntent: Intent,
    plusActionIntent: Intent
) {
    val badgeBmp = WidgetGlanceDesign.createBrandBadgeBitmap(palette)
    val plusBmp = WidgetGlanceDesign.createPlusButtonBitmap(palette)

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity(openHeaderIntent)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(badgeBmp),
                contentDescription = "DexCalc",
                modifier = GlanceModifier.size(20.dp)
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = title,
                style = TextStyle(
                    color = ColorProvider(palette.wtx),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Image(
            provider = ImageProvider(plusBmp),
            contentDescription = "Add",
            modifier = GlanceModifier
                .size(28.dp)
                .clickable(actionStartActivity(plusActionIntent))
        )
    }
}

/**
 * Shared Empty State (`.we`) used by all 4 Glance widgets across Small, Medium, and Large sizes.
 */
@Composable
fun GlanceWidgetEmptyState(
    iconType: WidgetEmptyIconType,
    title: String,
    subtitle: String,
    ctaLabel: String,
    sizeBucket: WidgetSizeBucket,
    palette: WidgetGlancePalette,
    ctaIntent: Intent,
    modifier: GlanceModifier = GlanceModifier
) {
    val emptyBmp = WidgetGlanceDesign.createEmptyIconBitmap(iconType, palette)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(actionStartActivity(ctaIntent))
            .padding(vertical = if (sizeBucket == WidgetSizeBucket.SMALL) 6.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(emptyBmp),
            contentDescription = title,
            modifier = GlanceModifier.size(40.dp)
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = title,
            style = TextStyle(
                color = ColorProvider(palette.wtx),
                fontSize = if (sizeBucket == WidgetSizeBucket.SMALL) 12.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            maxLines = 2
        )
        if (sizeBucket != WidgetSizeBucket.SMALL) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = ColorProvider(palette.wmu),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(8.dp))
            Box(
                modifier = GlanceModifier
                    .height(32.dp)
                    .cornerRadius(16.dp)
                    .background(ColorProvider(palette.ws))
                    .clickable(actionStartActivity(ctaIntent))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ctaLabel,
                    style = TextStyle(
                        color = ColorProvider(palette.wtx),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

/**
 * Shared Large-widget bottom CTA pill button (`.wcta`).
 */
@Composable
fun GlanceWidgetBottomCta(
    label: String,
    palette: WidgetGlancePalette,
    ctaIntent: Intent
) {
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(40.dp)
            .cornerRadius(20.dp)
            .background(ColorProvider(palette.ws))
            .clickable(actionStartActivity(ctaIntent)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "+ $label",
            style = TextStyle(
                color = ColorProvider(palette.wtx),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        )
    }
}
