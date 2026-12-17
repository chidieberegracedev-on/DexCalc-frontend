package com.example.agent.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.agent.auth.AgentAuthSessionState
import com.example.agent.coordinator.AgentCoordinatorState
import com.example.agent.model.*
import com.example.agent.repository.AgentDocumentReferenceFetchResult
import com.example.agent.repository.AgentRepository
import com.example.data.CalculatorRegistry
import com.example.ui.navigation.NavRoutes
import com.example.ui.theme.HomeRedesignPalette
import com.example.ui.theme.LocalDexColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ============================================================================
// Theme Tokens for DexCalc AI Agent Screen (Dark & Light Themes — Section 10)
// ============================================================================

data class AgentThemePalette(
    val isDark: Boolean,
    val background: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val text: Color,
    val bodyText: Color,
    val subtleText: Color,
    val muted: Color,
    val invertedText: Color,
    val positive: Color,
    val warning: Color,
    val warningBg: Color,
    val warningBorder: Color,
    val warningBody: Color,
    val error: Color,
    val errorBg: Color,
    val errorBorder: Color,
    val errorBody: Color,
    val composerBg: Color,
    val composerBorder: Color
)

val DarkAgentPalette = AgentThemePalette(
    isDark = true,
    background = Color(0xFF0E0E0F),
    surface1 = Color(0xFF1B1B1D),
    surface2 = Color(0xFF262628),
    surface3 = Color(0xFF2E2E31),
    text = Color(0xFFF5F5F5),
    bodyText = Color(0xFFEBEBEF),
    subtleText = Color(0xFFD6D6D8),
    muted = Color(0xFF8E8E93),
    invertedText = Color(0xFF0E0E0F),
    positive = Color(0xFF22E07A),
    warning = Color(0xFFF5B94A),
    warningBg = Color(0xFF1F1A10),
    warningBorder = Color(0xFF4A3A1C),
    warningBody = Color(0xFFD9CDB4),
    error = Color(0xFFFF6B6B),
    errorBg = Color(0xFF201213),
    errorBorder = Color(0xFF4A2527),
    errorBody = Color(0xFFE0B4B6),
    composerBg = Color(0xE0202023),
    composerBorder = Color(0x14FFFFFF)
)

val LightAgentPalette = AgentThemePalette(
    isDark = false,
    background = Color(0xFFF7F8FA),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEEF1F5),
    surface3 = Color(0xFFE2E6EC),
    text = Color(0xFF101318),
    bodyText = Color(0xFF1F242D),
    subtleText = Color(0xFF374151),
    muted = Color(0xFF647084),
    invertedText = Color(0xFFFFFFFF),
    positive = Color(0xFF10A367),
    warning = Color(0xFFD97706),
    warningBg = Color(0xFFFFFBEB),
    warningBorder = Color(0xFFFDE68A),
    warningBody = Color(0xFF92400E),
    error = Color(0xFFDC2626),
    errorBg = Color(0xFFFEF2F2),
    errorBorder = Color(0xFFFECACA),
    errorBody = Color(0xFF991B1B),
    composerBg = Color(0xF5FFFFFF),
    composerBorder = Color(0x1A101318)
)

val LocalAgentPalette = staticCompositionLocalOf { DarkAgentPalette }

/**
 * Dynamic theme token accessor for the DexCalc AI Screen.
 * Automatically resolves Dark vs Light tokens from [LocalAgentPalette] / [LocalDexColors].
 */
object AgentColors {
    @Volatile
    internal var activePalette: AgentThemePalette = DarkAgentPalette

    val IsDark: Boolean get() = activePalette.isDark
    val Background: Color get() = activePalette.background
    val Surface1: Color get() = activePalette.surface1
    val Surface2: Color get() = activePalette.surface2
    val Surface3: Color get() = activePalette.surface3
    val Text: Color get() = activePalette.text
    val BodyText: Color get() = activePalette.bodyText
    val SubtleText: Color get() = activePalette.subtleText
    val Muted: Color get() = activePalette.muted
    val InvertedText: Color get() = activePalette.invertedText
    val Positive: Color get() = activePalette.positive
    val Warning: Color get() = activePalette.warning
    val WarningBg: Color get() = activePalette.warningBg
    val WarningBorder: Color get() = activePalette.warningBorder
    val WarningBody: Color get() = activePalette.warningBody
    val Error: Color get() = activePalette.error
    val ErrorBg: Color get() = activePalette.errorBg
    val ErrorBorder: Color get() = activePalette.errorBorder
    val ErrorBody: Color get() = activePalette.errorBody
    val ComposerBg: Color get() = activePalette.composerBg
    val ComposerBorder: Color get() = activePalette.composerBorder
    val BorderStrong: Color get() = activePalette.surface3
}

// ============================================================================
// Custom Vector / Canvas Icons Matching the Approved HTML SVG Symbols
// ============================================================================

@Composable
internal fun AgentSparkleGlyph(
    modifier: Modifier = Modifier,
    color: Color = AgentColors.Text
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * (2.5f / 24f))
            cubicTo(
                w * (13.6f / 24f), h * (8.2f / 24f),
                w * (15.8f / 24f), h * (10.4f / 24f),
                w * (21.5f / 24f), h * 0.5f
            )
            cubicTo(
                w * (15.8f / 24f), h * (13.6f / 24f),
                w * (13.6f / 24f), h * (15.8f / 24f),
                w * 0.5f, h * (21.5f / 24f)
            )
            cubicTo(
                w * (10.4f / 24f), h * (15.8f / 24f),
                w * (8.2f / 24f), h * (13.6f / 24f),
                w * (2.5f / 24f), h * 0.5f
            )
            cubicTo(
                w * (8.2f / 24f), h * (10.4f / 24f),
                w * (10.4f / 24f), h * (8.2f / 24f),
                w * 0.5f, h * (2.5f / 24f)
            )
            close()
        }
        drawPath(path = path, color = color)
    }
}

internal enum class AgentGlyphType {
    BACK, CHEVRON_RIGHT, HISTORY, NEW_CHAT, PLUS, MIC, SEND_UP, ARROW_DOWN, STOP_SQUARE, CHECK,
    TREND, TARGET, DOCUMENT, COPY, REFRESH, SHIELD, ALERT, PHOTO, CAMERA, FILE, FOLDER, CLOSE
}

@Composable
internal fun AgentStrokeGlyph(
    type: AgentGlyphType,
    modifier: Modifier = Modifier.size(18.dp),
    color: Color = AgentColors.Text,
    strokeWidthDp: Dp = 2.dp
) {
    Canvas(modifier = modifier) {
        val sw = strokeWidthDp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        fun sx(v: Float) = w * (v / 24f)
        fun sy(v: Float) = h * (v / 24f)
        fun drawSvg(pathData: String) {
            val parsed = PathParser().parsePathString(pathData).toPath()
            val matrix = Matrix().apply {
                scale(w / 24f, h / 24f)
            }
            parsed.transform(matrix)
            drawPath(parsed, color = color, style = stroke)
        }

        when (type) {
            AgentGlyphType.BACK -> {
                val p = Path().apply {
                    moveTo(sx(15f), sy(6f))
                    lineTo(sx(9f), sy(12f))
                    lineTo(sx(15f), sy(18f))
                }
                drawPath(p, color, style = stroke)
            }
            AgentGlyphType.CHEVRON_RIGHT -> {
                val p = Path().apply {
                    moveTo(sx(9f), sy(6f))
                    lineTo(sx(15f), sy(12f))
                    lineTo(sx(9f), sy(18f))
                }
                drawPath(p, color, style = stroke)
            }
            AgentGlyphType.HISTORY -> {
                // Overlapping rounded speech bubbles matching conversation-list icon style
                val frontBubble = Path().apply {
                    moveTo(sx(7.6f), sy(3.4f))
                    lineTo(sx(11.4f), sy(3.4f))
                    cubicTo(sx(14.5f), sy(3.4f), sx(16.2f), sy(5.3f), sx(16.2f), sy(8.4f))
                    lineTo(sx(16.2f), sy(10.0f))
                    cubicTo(sx(16.2f), sy(13.1f), sx(14.5f), sy(15.0f), sx(11.4f), sy(15.0f))
                    lineTo(sx(6.6f), sy(15.0f))
                    quadraticTo(sx(5.3f), sy(16.6f), sx(3.5f), sy(17.5f))
                    cubicTo(sx(3.1f), sy(17.7f), sx(2.9f), sy(17.4f), sx(3.1f), sy(17.0f))
                    quadraticTo(sx(3.7f), sy(15.4f), sx(3.3f), sy(13.4f))
                    cubicTo(sx(2.8f), sy(12.2f), sx(2.6f), sy(10.8f), sx(2.6f), sy(8.8f))
                    cubicTo(sx(2.6f), sy(5.4f), sx(4.4f), sy(3.4f), sx(7.6f), sy(3.4f))
                    close()
                }
                drawPath(frontBubble, color, style = stroke)
                val backBubble = Path().apply {
                    moveTo(sx(16.0f), sy(8.2f))
                    cubicTo(sx(19.2f), sy(8.2f), sx(21.4f), sy(10.1f), sx(21.4f), sy(13.4f))
                    cubicTo(sx(21.4f), sy(15.2f), sx(20.9f), sy(16.5f), sx(20.2f), sy(17.3f))
                    quadraticTo(sx(20.0f), sy(19.0f), sx(20.8f), sy(20.3f))
                    cubicTo(sx(21.0f), sy(20.7f), sx(20.7f), sy(21.0f), sx(20.3f), sy(20.8f))
                    quadraticTo(sx(18.6f), sy(20.0f), sx(17.1f), sy(19.1f))
                    lineTo(sx(13.8f), sy(19.1f))
                    cubicTo(sx(11.1f), sy(19.1f), sx(9.5f), sy(17.6f), sx(9.3f), sy(15.0f))
                }
                drawPath(backBubble, color, style = stroke)
            }
            AgentGlyphType.NEW_CHAT -> {
                drawSvg("M11 4H6a3 3 0 0 0-3 3v11a3 3 0 0 0 3 3h11a3 3 0 0 0 3-3v-5")
                drawSvg("M17.6 2.6a2.4 2.4 0 0 1 3.8 3.8L12.2 15.6 7.5 16.5l.9-4.7 9.2-9.2Z")
                drawSvg("M15.8 4.4l3.8 3.8")
            }
            AgentGlyphType.PLUS -> {
                drawLine(color, Offset(sx(12f), sy(5f)), Offset(sx(12f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(sx(5f), sy(12f)), Offset(sx(19f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Round)
            }
            AgentGlyphType.MIC -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(sx(9f), sy(4f)),
                    size = Size(sx(6f), sy(11f)),
                    cornerRadius = CornerRadius(sx(3f), sy(3f)),
                    style = stroke
                )
                val stand = Path().apply {
                    moveTo(sx(6f), sy(11f))
                    cubicTo(sx(6f), sy(14.3f), sx(8.7f), sy(17f), sx(12f), sy(17f))
                    cubicTo(sx(15.3f), sy(17f), sx(18f), sy(14.3f), sx(18f), sy(11f))
                }
                drawPath(stand, color, style = stroke)
                drawLine(color, Offset(sx(12f), sy(17f)), Offset(sx(12f), sy(20f)), strokeWidth = sw, cap = StrokeCap.Round)
            }
            AgentGlyphType.SEND_UP -> {
                drawLine(color, Offset(sx(12f), sy(19f)), Offset(sx(12f), sy(5f)), strokeWidth = sw, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(sx(6f), sy(11f))
                    lineTo(sx(12f), sy(5f))
                    lineTo(sx(18f), sy(11f))
                }
                drawPath(head, color, style = stroke)
            }
            AgentGlyphType.ARROW_DOWN -> {
                drawLine(color, Offset(sx(12f), sy(5f)), Offset(sx(12f), sy(18.5f)), strokeWidth = sw, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(sx(6.5f), sy(13f))
                    lineTo(sx(12f), sy(18.5f))
                    lineTo(sx(17.5f), sy(13f))
                }
                drawPath(head, color, style = stroke)
            }
            AgentGlyphType.STOP_SQUARE -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(sx(6.5f), sy(6.5f)),
                    size = Size(sx(11f), sy(11f)),
                    cornerRadius = CornerRadius(sx(2.4f), sy(2.4f))
                )
            }
            AgentGlyphType.CHECK -> {
                val p = Path().apply {
                    moveTo(sx(5f), sy(12.5f))
                    lineTo(sx(10f), sy(17f))
                    lineTo(sx(19f), sy(7.5f))
                }
                drawPath(p, color, style = stroke)
            }
            AgentGlyphType.TREND -> {
                val p = Path().apply {
                    moveTo(sx(3.8f), sy(16.5f))
                    lineTo(sx(8.7f), sy(11.6f))
                    quadraticTo(sx(9.6f), sy(10.7f), sx(10.5f), sy(11.6f))
                    lineTo(sx(12.6f), sy(13.7f))
                    quadraticTo(sx(13.5f), sy(14.6f), sx(14.4f), sy(13.6f))
                    lineTo(sx(19.8f), sy(7.4f))
                }
                drawPath(p, color, style = stroke)
                val head = Path().apply {
                    moveTo(sx(15.4f), sy(7.4f))
                    lineTo(sx(19.4f), sy(7.4f))
                    quadraticTo(sx(20.0f), sy(7.4f), sx(20.0f), sy(8.0f))
                    lineTo(sx(20.0f), sy(12.0f))
                }
                drawPath(head, color, style = stroke)
            }
            AgentGlyphType.TARGET -> {
                drawCircle(color, radius = sx(8.4f), center = Offset(sx(12f), sy(12f)), style = stroke)
                drawCircle(color, radius = sx(4.9f), center = Offset(sx(12f), sy(12f)), style = stroke)
                drawCircle(color, radius = sx(1.6f), center = Offset(sx(12f), sy(12f)), style = stroke)
            }
            AgentGlyphType.DOCUMENT, AgentGlyphType.FILE -> {
                val doc = Path().apply {
                    moveTo(sx(7.6f), sy(3.6f))
                    lineTo(sx(13.4f), sy(3.6f))
                    quadraticTo(sx(14.1f), sy(3.6f), sx(14.6f), sy(4.1f))
                    lineTo(sx(18.0f), sy(7.5f))
                    quadraticTo(sx(18.5f), sy(8.0f), sx(18.5f), sy(8.7f))
                    lineTo(sx(18.5f), sy(18.4f))
                    cubicTo(sx(18.5f), sy(19.6f), sx(17.6f), sy(20.4f), sx(16.4f), sy(20.4f))
                    lineTo(sx(7.6f), sy(20.4f))
                    cubicTo(sx(6.4f), sy(20.4f), sx(5.5f), sy(19.6f), sx(5.5f), sy(18.4f))
                    lineTo(sx(5.5f), sy(5.6f))
                    cubicTo(sx(5.5f), sy(4.4f), sx(6.4f), sy(3.6f), sx(7.6f), sy(3.6f))
                    close()
                }
                drawPath(doc, color, style = stroke)
                val fold = Path().apply {
                    moveTo(sx(13.8f), sy(3.8f))
                    lineTo(sx(13.8f), sy(7.2f))
                    quadraticTo(sx(13.8f), sy(8.2f), sx(14.8f), sy(8.2f))
                    lineTo(sx(18.3f), sy(8.2f))
                }
                drawPath(fold, color, style = stroke)
                if (type == AgentGlyphType.DOCUMENT) {
                    drawLine(color, Offset(sx(8.8f), sy(12.6f)), Offset(sx(15.2f), sy(12.6f)), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(color, Offset(sx(8.8f), sy(16.0f)), Offset(sx(13.2f), sy(16.0f)), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
            AgentGlyphType.FOLDER -> {
                val folder = Path().apply {
                    moveTo(sx(5.6f), sy(4.8f))
                    lineTo(sx(9.1f), sy(4.8f))
                    quadraticTo(sx(10.0f), sy(4.8f), sx(10.6f), sy(5.5f))
                    lineTo(sx(11.6f), sy(6.7f))
                    quadraticTo(sx(12.1f), sy(7.3f), sx(13.0f), sy(7.3f))
                    lineTo(sx(18.4f), sy(7.3f))
                    cubicTo(sx(19.7f), sy(7.3f), sx(20.6f), sy(8.2f), sx(20.6f), sy(9.5f))
                    lineTo(sx(20.6f), sy(17.0f))
                    cubicTo(sx(20.6f), sy(18.3f), sx(19.7f), sy(19.2f), sx(18.4f), sy(19.2f))
                    lineTo(sx(5.6f), sy(19.2f))
                    cubicTo(sx(4.3f), sy(19.2f), sx(3.4f), sy(18.3f), sx(3.4f), sy(17.0f))
                    lineTo(sx(3.4f), sy(7.0f))
                    cubicTo(sx(3.4f), sy(5.7f), sx(4.3f), sy(4.8f), sx(5.6f), sy(4.8f))
                    close()
                }
                drawPath(folder, color, style = stroke)
            }
            AgentGlyphType.COPY -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(sx(9f), sy(9f)),
                    size = Size(sx(10f), sy(10f)),
                    cornerRadius = CornerRadius(sx(2.5f), sy(2.5f)),
                    style = stroke
                )
                val back = Path().apply {
                    moveTo(sx(6f), sy(15f))
                    lineTo(sx(5f), sy(15f))
                    cubicTo(sx(4.4f), sy(15f), sx(4f), sy(14.6f), sx(4f), sy(14f))
                    lineTo(sx(4f), sy(6f))
                    cubicTo(sx(4f), sy(5.4f), sx(4.4f), sy(5f), sx(5f), sy(5f))
                    lineTo(sx(13f), sy(5f))
                    cubicTo(sx(13.6f), sy(5f), sx(14f), sy(5.4f), sx(14f), sy(6f))
                    lineTo(sx(14f), sy(7f))
                }
                drawPath(back, color, style = stroke)
            }
            AgentGlyphType.REFRESH -> {
                val arc = Path().apply {
                    moveTo(sx(20f), sy(11f))
                    cubicTo(sx(19.5f), sy(6.5f), sx(15.6f), sy(3.3f), sx(11.1f), sy(3.8f))
                    cubicTo(sx(6.6f), sy(4.3f), sx(3.4f), sy(8.2f), sx(3.9f), sy(12.7f))
                    cubicTo(sx(4.4f), sy(17.2f), sx(8.3f), sy(20.4f), sx(12.8f), sy(19.9f))
                    cubicTo(sx(15.9f), sy(19.6f), sx(18.6f), sy(17.7f), sx(19.7f), sy(14.8f))
                }
                drawPath(arc, color, style = stroke)
                val head = Path().apply {
                    moveTo(sx(20f), sy(6f))
                    lineTo(sx(20f), sy(11f))
                    lineTo(sx(15f), sy(11f))
                }
                drawPath(head, color, style = stroke)
            }
            AgentGlyphType.SHIELD -> {
                val shield = Path().apply {
                    moveTo(sx(12f), sy(3.5f))
                    lineTo(sx(19f), sy(6.5f))
                    lineTo(sx(19f), sy(12f))
                    cubicTo(sx(19f), sy(16.5f), sx(16f), sy(19.6f), sx(12f), sy(21f))
                    cubicTo(sx(8f), sy(19.6f), sx(5f), sy(16.5f), sx(5f), sy(12f))
                    lineTo(sx(5f), sy(6.5f))
                    close()
                }
                drawPath(shield, color, style = stroke)
                val chk = Path().apply {
                    moveTo(sx(9.5f), sy(12.2f))
                    lineTo(sx(11.3f), sy(14f))
                    lineTo(sx(15f), sy(10.3f))
                }
                drawPath(chk, color, style = stroke)
            }
            AgentGlyphType.ALERT -> {
                val tri = Path().apply {
                    moveTo(sx(12f), sy(4f))
                    lineTo(sx(20.5f), sy(19f))
                    lineTo(sx(3.5f), sy(19f))
                    close()
                }
                drawPath(tri, color, style = stroke)
                drawLine(color, Offset(sx(12f), sy(10f)), Offset(sx(12f), sy(14f)), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(color, radius = sw * 0.6f, center = Offset(sx(12f), sy(16.8f)))
            }
            AgentGlyphType.PHOTO -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(sx(3.8f), sy(4.2f)),
                    size = Size(sx(16.4f), sy(15.6f)),
                    cornerRadius = CornerRadius(sx(3.4f), sy(3.4f)),
                    style = stroke
                )
                drawCircle(
                    color = color,
                    radius = sx(1.65f),
                    center = Offset(sx(8.7f), sy(9.2f)),
                    style = stroke
                )
                val horizon = Path().apply {
                    moveTo(sx(4.1f), sy(16.4f))
                    cubicTo(sx(7.2f), sy(12.8f), sx(9.2f), sy(12.8f), sx(11.4f), sy(14.9f))
                    cubicTo(sx(13.2f), sy(16.5f), sx(14.5f), sy(11.3f), sx(16.4f), sy(11.7f))
                    cubicTo(sx(17.7f), sy(12.0f), sx(18.8f), sy(13.6f), sx(19.9f), sy(15.5f))
                }
                drawPath(horizon, color, style = stroke)
            }
            AgentGlyphType.CAMERA -> {
                val body = Path().apply {
                    moveTo(sx(8.2f), sy(7.4f))
                    lineTo(sx(9.1f), sy(5.6f))
                    cubicTo(sx(9.4f), sy(5.0f), sx(10.0f), sy(4.7f), sx(10.7f), sy(4.7f))
                    lineTo(sx(13.3f), sy(4.7f))
                    cubicTo(sx(14.0f), sy(4.7f), sx(14.6f), sy(5.0f), sx(14.9f), sy(5.6f))
                    lineTo(sx(15.8f), sy(7.4f))
                    lineTo(sx(18.4f), sy(7.4f))
                    cubicTo(sx(19.7f), sy(7.4f), sx(20.6f), sy(8.3f), sx(20.6f), sy(9.6f))
                    lineTo(sx(20.6f), sy(16.7f))
                    cubicTo(sx(20.6f), sy(18.0f), sx(19.7f), sy(18.9f), sx(18.4f), sy(18.9f))
                    lineTo(sx(5.6f), sy(18.9f))
                    cubicTo(sx(4.3f), sy(18.9f), sx(3.4f), sy(18.0f), sx(3.4f), sy(16.7f))
                    lineTo(sx(3.4f), sy(9.6f))
                    cubicTo(sx(3.4f), sy(8.3f), sx(4.3f), sy(7.4f), sx(5.6f), sy(7.4f))
                    close()
                }
                drawPath(body, color, style = stroke)
                drawCircle(color, radius = sx(3.2f), center = Offset(sx(12f), sy(13.0f)), style = stroke)
            }
            AgentGlyphType.CLOSE -> {
                drawLine(color, Offset(sx(7f), sy(7f)), Offset(sx(17f), sy(17f)), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(sx(17f), sy(7f)), Offset(sx(7f), sy(17f)), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
    }
}

/**
 * Compact 44dp circular header icon button with a custom 4-point sparkle matching `Home.png` and `Calculators`.
 */
@Composable
fun DexCalcSparkleButton(
    onClick: () -> Unit,
    palette: HomeRedesignPalette,
    testTagName: String = "ai_assistant_button"
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .testTag(testTagName)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(palette.surface),
            contentAlignment = Alignment.Center
        ) {
            AgentSparkleGlyph(
                modifier = Modifier.size(18.dp),
                color = palette.primaryText
            )
        }
    }
}

/**
 * Parses inline `**bold**` markdown spans into an [AnnotatedString] without external dependencies.
 */
private fun parseBoldMarkdown(
    text: String,
    boldColor: Color = AgentColors.Text
): AnnotatedString {
    return buildAnnotatedString {
        var idx = 0
        while (idx < text.length) {
            val openIdx = text.indexOf("**", idx)
            if (openIdx == -1) {
                append(text.substring(idx))
                break
            }
            if (openIdx > idx) {
                append(text.substring(idx, openIdx))
            }
            val closeIdx = text.indexOf("**", openIdx + 2)
            if (closeIdx == -1) {
                append(text.substring(openIdx))
                break
            }
            val boldContent = text.substring(openIdx + 2, closeIdx)
            withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.SemiBold)) {
                append(boldContent)
            }
            idx = closeIdx + 2
        }
    }
}

// ============================================================================
// Structured Response Renderer (v1.0 — DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md)
// ============================================================================

/**
 * Determines whether [AgentStructuredResponse.summaryText] should be rendered visibly above blocks.
 *
 * Rules:
 * 1. Blank `summaryText` is never rendered.
 * 2. When `blocks` has no visible resolved items, `summaryText` renders as fallback copy.
 * 3. When an introductory text block (`heading`, `paragraph`, `citation`, or fallback text) is already present,
 *    suppress `summaryText` to avoid duplicate introductory paragraphs.
 * 4. When blocks are card/chart/artifact-only, render `summaryText` UNLESS it duplicates visible text
 *    already shown inside the blocks (e.g., card title, description, error message, or summary).
 */
internal fun shouldRenderVisibleSummaryText(response: AgentStructuredResponse): Boolean {
    val rawSummary = response.summaryText.trim()
    if (rawSummary.isEmpty()) return false
    if (response.blocks.isEmpty()) return true

    val resolvedBlocks = response.blocks
        .map { AgentBlockRendererRegistry.resolve(it) }
        .filter { it !is ResolvedAgentUiBlock.Ignored }
    if (resolvedBlocks.isEmpty()) return true

    val hasIntroductoryTextBlock = resolvedBlocks.take(2).any { resolved ->
        resolved is ResolvedAgentUiBlock.Heading ||
            resolved is ResolvedAgentUiBlock.Paragraph ||
            resolved is ResolvedAgentUiBlock.Citation ||
            resolved is ResolvedAgentUiBlock.UnknownWithFallback
    }
    if (hasIntroductoryTextBlock) return false

    val normalizedSummary = normalizeTextForDeduplication(rawSummary)
    if (normalizedSummary.isEmpty()) return false

    val existingVisibleTexts = resolvedBlocks.take(4).flatMap { resolved ->
        when (resolved) {
            is ResolvedAgentUiBlock.Calculation -> listOfNotNull(
                resolved.block.title,
                resolved.data.calculatorTitle,
                resolved.data.inputsSummary,
                resolved.data.primaryLabel
            )
            is ResolvedAgentUiBlock.SvgIllustration -> listOfNotNull(resolved.block.title, resolved.data.altText)
            is ResolvedAgentUiBlock.HtmlCard -> listOfNotNull(resolved.block.title, resolved.data.altText)
            is ResolvedAgentUiBlock.MediaList -> listOfNotNull(resolved.block.title)
            is ResolvedAgentUiBlock.Website -> listOfNotNull(
                resolved.data.title,
                resolved.data.description
            )
            is ResolvedAgentUiBlock.Download -> listOfNotNull(
                resolved.data.effectiveTitle,
                resolved.data.description
            )
            is ResolvedAgentUiBlock.Bundle -> listOfNotNull(
                resolved.data.effectiveTitle,
                resolved.data.description
            )
            is ResolvedAgentUiBlock.Chart -> listOfNotNull(
                resolved.block.title,
                resolved.spec.headline,
                resolved.spec.takeaway
            )
            is ResolvedAgentUiBlock.DocumentSummary -> listOfNotNull(
                resolved.data.fileName,
                resolved.data.summary
            )
            is ResolvedAgentUiBlock.PlanPreview -> listOfNotNull(
                resolved.data.title,
                resolved.data.description
            )
            is ResolvedAgentUiBlock.PartialResult -> listOfNotNull(
                resolved.block.title,
                resolved.data.message,
                resolved.data.reason
            )
            is ResolvedAgentUiBlock.ErrorCard -> listOfNotNull(
                resolved.block.title,
                resolved.data.message
            )
            is ResolvedAgentUiBlock.DocumentReference -> listOfNotNull(
                resolved.block.title,
                resolved.data.effectiveTitle,
                resolved.data.excerpt
            )
            is ResolvedAgentUiBlock.CopyCard -> listOfNotNull(
                resolved.block.title,
                resolved.data.text
            )
            is ResolvedAgentUiBlock.Code -> listOfNotNull(
                resolved.block.title,
                resolved.data.fileName,
                resolved.data.label
            )
            is ResolvedAgentUiBlock.ListBlock -> listOfNotNull(resolved.block.title) +
                resolved.block.listItems.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }
            else -> listOfNotNull(resolved.block.title, resolved.block.text)
        }
    }.map { normalizeTextForDeduplication(it) }.filter { it.isNotEmpty() }

    val isDuplicateOfBlockText = existingVisibleTexts.any { blockText ->
        blockText == normalizedSummary ||
            (normalizedSummary.length >= 16 && blockText.contains(normalizedSummary)) ||
            (blockText.length >= 24 && normalizedSummary.contains(blockText))
    }
    return !isDuplicateOfBlockText
}

private fun normalizeTextForDeduplication(text: String): String {
    return text
        .replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .replace("#", "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase(Locale.US)
}

/**
 * Renders an [AgentStructuredResponse] and all canonical native Compose [AgentUiBlock] types,
 * top-level [pendingApprovals], and [AgentContinuationSuggestions].
 */
@Composable
fun AgentStructuredResponseView(
    response: AgentStructuredResponse,
    pendingApprovals: List<AgentApprovalRequest> = emptyList(),
    submittingApprovalId: String? = null,
    onNavigateTo: (String) -> Unit,
    onExecuteToolRequest: (AgentToolRequest) -> Unit,
    onApproveRequest: (approvalId: String, approved: Boolean) -> Unit,
    onSelectContinuationChip: (String) -> Unit,
    onRetry: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onExecuteToolRequestWithResult: ((AgentToolRequest, (AgentToolResult) -> Unit) -> Unit)? = null,
    artifactRepository: AgentRepository? = null,
    onOpenWebsitePreview: ((AgentWebsiteBlockData) -> Unit)? = null,
    onOpenDocumentReference: ((AgentDocumentReferenceData) -> Unit)? = null,
    onFetchDocumentReferenceOverride: (suspend (AgentDocumentReferenceData) -> AgentDocumentReferenceFetchResult)? = null,
    threadId: String? = null,
    onOpenArtifactViewer: ((AgentArtifactViewerTarget) -> Unit)? = null,
    animateParagraphReveal: Boolean = false,
    onRevealTick: (() -> Unit)? = null,
    animationsDisabledOverride: Boolean? = null,
    revealKeyPrefix: String = "",
    modifier: Modifier = Modifier
) {
    val renderVisibleSummary = shouldRenderVisibleSummaryText(response)
    val hasExplicitPartialBlock = response.blocks.any {
        it.type.equals("partial_result", ignoreCase = true) ||
            it.type.equals("warning", ignoreCase = true)
    }
    val responseCitations = remember(response.blocks) {
        response.blocks.flatMap { block ->
            block.effectiveCitation?.sources.orEmpty()
        }
    }
    var localWebsitePreview by remember { mutableStateOf<AgentWebsiteBlockData?>(null) }
    var localDocumentReferencePreview by remember { mutableStateOf<AgentDocumentReferenceData?>(null) }
    val handleOpenWebsitePreview: (AgentWebsiteBlockData) -> Unit = { websiteData ->
        if (onOpenWebsitePreview != null) {
            onOpenWebsitePreview(websiteData)
        } else {
            localWebsitePreview = websiteData
        }
    }
    val handleOpenDocumentReference: (AgentDocumentReferenceData) -> Unit = { docRef ->
        if (onOpenDocumentReference != null) {
            onOpenDocumentReference(docRef)
        } else {
            localDocumentReferencePreview = docRef
        }
    }

    val currentAskDexHandler = LocalAgentAskDexWithSelection.current
    val fallbackResponseText = remember(response, renderVisibleSummary) {
        val parts = LinkedHashSet<String>()
        if (renderVisibleSummary && response.summaryText.isNotBlank()) {
            parts.add(response.summaryText.trim())
        }
        response.blocks.forEach { blk ->
            val txt = blk.effectiveParagraphText.takeIf { it.isNotBlank() }
                ?: blk.effectiveHeadingText.takeIf { it.isNotBlank() }
            if (!txt.isNullOrBlank()) {
                parts.add(txt.trim())
            }
        }
        if (parts.isEmpty() && response.summaryText.isNotBlank()) {
            parts.add(response.summaryText.trim())
        }
        parts.joinToString("\n\n")
    }

    CompositionLocalProvider(LocalAgentCitationSources provides responseCitations) {
        AgentSelectableResponseContainer(
            messageId = revealKeyPrefix.ifBlank { "structured_response" },
            fallbackFullText = fallbackResponseText,
            onAskDexAgent = currentAskDexHandler ?: { selectedExcerpt ->
                val cleaned = selectedExcerpt.trim()
                if (cleaned.isNotBlank()) {
                    onSelectContinuationChip("> \"$cleaned\"\n\n")
                }
            }
        ) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .then(
                        if (!renderVisibleSummary && response.summaryText.isNotBlank()) {
                            Modifier.semantics {
                                contentDescription = response.summaryText
                            }
                        } else {
                            Modifier
                        }
                    )
                    .testTag("agent_structured_response"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Render summaryText visibly when blocks is empty OR when blocks lack an introductory text block and don't duplicate it
                if (renderVisibleSummary) {
                    AgentParagraphBlock(
                        text = response.summaryText,
                        tone = "normal",
                        blockId = "summary_fallback",
                        animateReveal = animateParagraphReveal,
                        onRevealTick = onRevealTick,
                        animationsDisabledOverride = animationsDisabledOverride,
                        revealKeyPrefix = revealKeyPrefix
                    )
                }

                // Top-level isPartial banner only if no explicit partial_result block is in blocks
                if (response.isPartial && !hasExplicitPartialBlock) {
                    AgentPartialResultCard(
                        title = "Partial result",
                        partial = AgentPartialResultData(
                            message = response.effectivePartialReason
                                ?: "Partial result shown — some steps could not be completed.",
                            reason = null,
                            missingInformation = emptyList(),
                            canRetry = true,
                            retryLabel = "Retry"
                        ),
                        onRetry = onRetry
                    )
                }

                // Ordered UI Blocks (Stage 1, Stage 2, V2 Expansion, and Part C native renderers)
                response.blocks.forEach { block ->
                    AgentUiBlockView(
                        block = block,
                        submittingApprovalId = submittingApprovalId,
                        onNavigateTo = onNavigateTo,
                        onExecuteToolRequest = onExecuteToolRequest,
                        onApproveRequest = onApproveRequest,
                        onPopulatePrompt = onSelectContinuationChip,
                        onRetry = onRetry,
                        onOpenSettings = onOpenSettings,
                        onExecuteToolRequestWithResult = onExecuteToolRequestWithResult,
                        artifactRepository = artifactRepository,
                        threadId = threadId,
                        onOpenWebsitePreview = handleOpenWebsitePreview,
                        onOpenDocumentReference = handleOpenDocumentReference,
                        onOpenArtifactViewer = onOpenArtifactViewer,
                        animateParagraphReveal = animateParagraphReveal,
                        onRevealTick = onRevealTick,
                        animationsDisabledOverride = animationsDisabledOverride,
                        revealKeyPrefix = revealKeyPrefix
                    )
                }

                // Top-level Pending Approval Cards (rendered exclusively from pendingApprovals[])
                pendingApprovals.forEach { approval ->
                    AgentApprovalCard(
                        approval = approval,
                        isSubmitting = submittingApprovalId == approval.approvalId,
                        onApprove = { onApproveRequest(approval.approvalId, true) },
                        onDecline = { onApproveRequest(approval.approvalId, false) }
                    )
                }

                // Continuation Suggestions (tapping populates composer draft without auto-submitting)
                val suggestions = response.effectiveContinuationSuggestions
                if (suggestions.isNotEmpty()) {
                    AgentContinuationSuggestions(
                        suggestions = suggestions,
                        onSelectSuggestion = onSelectContinuationChip
                    )
                }
            }
        }
    }

    val activePreview = localWebsitePreview
    if (activePreview != null) {
        AgentWebsitePreviewSheet(
            website = activePreview,
            artifactRepository = artifactRepository,
            onDismiss = { localWebsitePreview = null }
        )
    }

    val activeDocRef = localDocumentReferencePreview
    if (activeDocRef != null) {
        AgentDocumentReferenceSheet(
            reference = activeDocRef,
            artifactRepository = artifactRepository,
            customFetcher = onFetchDocumentReferenceOverride,
            onDismiss = { localDocumentReferencePreview = null }
        )
    }
}

@Composable
fun AgentUiBlockView(
    block: AgentUiBlock,
    submittingApprovalId: String? = null,
    onNavigateTo: (String) -> Unit,
    onExecuteToolRequest: (AgentToolRequest) -> Unit,
    onApproveRequest: (approvalId: String, approved: Boolean) -> Unit,
    onPopulatePrompt: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onExecuteToolRequestWithResult: ((AgentToolRequest, (AgentToolResult) -> Unit) -> Unit)? = null,
    artifactRepository: AgentRepository? = null,
    threadId: String? = null,
    onOpenWebsitePreview: (AgentWebsiteBlockData) -> Unit = {},
    onOpenDocumentReference: (AgentDocumentReferenceData) -> Unit = {},
    onOpenArtifactViewer: ((AgentArtifactViewerTarget) -> Unit)? = null,
    animateParagraphReveal: Boolean = false,
    onRevealTick: (() -> Unit)? = null,
    animationsDisabledOverride: Boolean? = null,
    revealKeyPrefix: String = ""
) {
    val context = LocalContext.current
    val onBlockAction: (AgentBlockAction) -> Unit = { action ->
        dispatchFiniteBlockAction(
            action = action,
            context = context,
            onNavigateTo = onNavigateTo,
            onExecuteToolRequest = onExecuteToolRequest,
            onPopulatePrompt = onPopulatePrompt
        )
    }

    when (val resolved = AgentBlockRendererRegistry.resolve(block)) {
        // Stage 1: 1. heading -> AgentHeadingBlock
        is ResolvedAgentUiBlock.Heading -> {
            AgentHeadingBlock(
                text = block.effectiveHeadingText,
                level = block.level ?: "2",
                subtitle = block.subtitle,
                body = block.body,
                blockId = block.id
            )
        }

        // Stage 1: 2. paragraph / text / markdown -> AgentParagraphBlock
        is ResolvedAgentUiBlock.Paragraph -> {
            if (!block.title.isNullOrBlank() && (!block.body.isNullOrBlank() || !block.markdown.isNullOrBlank())) {
                AgentHeadingBlock(
                    text = block.title,
                    level = "2",
                    subtitle = null,
                    body = null,
                    blockId = "${block.id}_title"
                )
            }
            AgentParagraphBlock(
                text = block.effectiveParagraphText,
                tone = block.tone ?: "normal",
                blockId = block.id,
                animateReveal = animateParagraphReveal,
                onRevealTick = onRevealTick,
                animationsDisabledOverride = animationsDisabledOverride,
                revealKeyPrefix = revealKeyPrefix
            )
        }

        // Stage 1: 3. list -> AgentListBlock
        is ResolvedAgentUiBlock.ListBlock -> {
            AgentListBlock(
                blockId = block.id,
                title = block.effectiveTitle,
                badgeText = block.badgeText,
                ordered = block.effectiveOrdered,
                items = block.listItems
            )
        }

        // Stage 1: 4. table -> AgentTableBlock
        is ResolvedAgentUiBlock.Table -> {
            AgentTableBlock(
                blockId = block.id,
                title = block.effectiveTitle,
                badgeText = block.badgeText,
                headers = block.effectiveTableHeaders,
                rows = block.effectiveTableRows,
                caption = block.caption
            )
        }

        // Stage 1: 5. code -> AgentCodeBlock
        is ResolvedAgentUiBlock.Code -> {
            AgentCodeBlock(
                blockId = block.id,
                codeData = resolved.data
            )
        }

        // Stage 1: 6. citation -> AgentCitationBlock
        is ResolvedAgentUiBlock.Citation -> {
            AgentCitationBlock(
                blockId = block.id,
                citation = resolved.data
            )
        }

        // Stage 1: 7. metrics -> AgentMetricsBlock
        is ResolvedAgentUiBlock.Metrics -> {
            if (block.metrics.isNotEmpty()) {
                AgentMetricsBlock(
                    blockId = block.id,
                    title = block.effectiveTitle,
                    metrics = block.metrics
                )
            }
        }

        // Stage 1: 8. chart -> AgentChartBlock (line, bar, scatter, area, donut)
        is ResolvedAgentUiBlock.Chart -> {
            AgentChartBlock(
                blockId = block.id,
                title = block.effectiveTitle,
                description = block.description ?: block.subtitle,
                badgeText = block.badgeText,
                chart = resolved.spec
            )
        }

        // Stage 1: 9. diagram -> AgentDiagramBlock
        is ResolvedAgentUiBlock.Diagram -> {
            AgentDiagramBlock(
                blockId = block.id,
                diagram = resolved.data
            )
        }

        // Stage 2: 1. options -> AgentOptionsCard
        is ResolvedAgentUiBlock.Options -> {
            AgentOptionsCard(
                blockId = block.id,
                options = resolved.data,
                onSelectOptionPrompt = onPopulatePrompt
            )
        }

        // Stage 2: 2. draft -> AgentDraftCard
        is ResolvedAgentUiBlock.Draft -> {
            AgentDraftCard(
                blockId = block.id,
                title = block.effectiveTitle,
                draft = resolved.data
            )
        }

        // Stage 2: 3. checklist -> AgentChecklistBlock
        is ResolvedAgentUiBlock.Checklist -> {
            AgentChecklistBlock(
                blockId = block.id,
                title = block.effectiveTitle,
                badgeText = block.badgeText,
                checklist = resolved.data,
                onExecuteToolRequest = onExecuteToolRequest,
                onExecuteToolRequestWithResult = onExecuteToolRequestWithResult
            )
        }

        // Stage 2: 4. recipe -> AgentRecipeCard
        is ResolvedAgentUiBlock.Recipe -> {
            AgentRecipeCard(
                blockId = block.id,
                recipe = resolved.data
            )
        }

        // Stage 2: 5. map -> AgentMapCard
        is ResolvedAgentUiBlock.MapCard -> {
            AgentMapCard(
                blockId = block.id,
                title = block.effectiveTitle,
                mapData = resolved.data
            )
        }

        // Stage 2: 6. images -> AgentImageGalleryCard
        is ResolvedAgentUiBlock.ImageGallery -> {
            AgentImageGalleryCard(
                blockId = block.id,
                gallery = resolved.data
            )
        }

        // Stage 2: 7. sports -> AgentSportsCard
        is ResolvedAgentUiBlock.Sports -> {
            AgentSportsCard(
                blockId = block.id,
                title = block.effectiveTitle,
                sports = resolved.data
            )
        }

        // Stage 2: 8. election -> AgentElectionCard
        is ResolvedAgentUiBlock.Election -> {
            AgentElectionCard(
                blockId = block.id,
                title = block.effectiveTitle,
                election = resolved.data
            )
        }

        // Stage 2: 9. connector -> AgentConnectorCard
        is ResolvedAgentUiBlock.Connector -> {
            AgentConnectorCard(
                blockId = block.id,
                title = block.effectiveTitle,
                connector = resolved.data,
                onNavigateTo = onNavigateTo
            )
        }

        // V2: 1. interactive_calculator / calc -> AgentInteractiveCalculatorBlock
        is ResolvedAgentUiBlock.InteractiveCalculator -> {
            AgentInteractiveCalculatorBlock(
                blockId = block.id,
                calculatorData = resolved.data,
                fallbackText = block.effectiveFallbackText
            )
        }

        is ResolvedAgentUiBlock.SvgIllustration -> {
            AgentSvgIllustrationBlock(blockId = block.id, title = block.effectiveTitle, data = resolved.data)
        }

        is ResolvedAgentUiBlock.HtmlCard -> {
            AgentHtmlCardBlock(blockId = block.id, title = block.effectiveTitle, data = resolved.data)
        }

        is ResolvedAgentUiBlock.MediaList -> {
            AgentMediaListBlock(blockId = block.id, title = block.effectiveTitle, data = resolved.data)
        }

        // V2: 2. website -> AgentWebsiteArtifactCard
        is ResolvedAgentUiBlock.Website -> {
            AgentWebsiteArtifactCard(
                blockId = block.id,
                website = resolved.data,
                artifactRepository = artifactRepository,
                onOpenWebsitePreview = onOpenWebsitePreview
            )
        }

        // V2: 3. download -> AgentDownloadCard
        is ResolvedAgentUiBlock.Download -> {
            AgentDownloadCard(
                blockId = block.id,
                download = resolved.data,
                artifactRepository = artifactRepository,
                threadId = threadId,
                onOpenArtifactViewer = onOpenArtifactViewer
            )
        }

        // V2: 4. bundle -> AgentBundleCard
        is ResolvedAgentUiBlock.Bundle -> {
            AgentBundleCard(
                blockId = block.id,
                bundle = resolved.data,
                artifactRepository = artifactRepository
            )
        }

        // v1.0 Calculation Card -> AgentCalculationCard
        is ResolvedAgentUiBlock.Calculation -> {
            AgentCalculationCard(
                blockId = block.id,
                title = block.effectiveTitle,
                calculation = resolved.data,
                actions = block.actions,
                onBlockAction = onBlockAction,
                onNavigateTo = onNavigateTo,
                onExecuteToolRequest = onExecuteToolRequest
            )
        }

        // v1.0 Plan Preview Card -> AgentPlanPreviewCard
        is ResolvedAgentUiBlock.PlanPreview -> {
            AgentPlanPreviewCard(
                blockId = block.id,
                title = block.effectiveTitle,
                badgeText = block.badgeText,
                plan = resolved.data,
                actions = block.actions,
                onBlockAction = onBlockAction,
                onNavigateTo = onNavigateTo
            )
        }

        // v1.0 Schedule Preview Card -> AgentSchedulePreviewCard
        is ResolvedAgentUiBlock.SchedulePreview -> {
            AgentSchedulePreviewCard(
                blockId = block.id,
                title = block.effectiveTitle,
                badgeText = block.badgeText,
                schedules = resolved.schedules,
                actions = block.actions,
                onBlockAction = onBlockAction,
                onNavigateTo = onNavigateTo
            )
        }

        // v1.0 Document Summary Card -> AgentDocumentSummaryCard
        is ResolvedAgentUiBlock.DocumentSummary -> {
            AgentDocumentSummaryCard(
                blockId = block.id,
                title = block.effectiveTitle,
                document = resolved.data
            )
        }

        // Part C: document_reference -> AgentDocumentReferenceCard (resolves signed URL on tap only)
        is ResolvedAgentUiBlock.DocumentReference -> {
            AgentDocumentReferenceCard(
                blockId = block.id,
                reference = resolved.data,
                onOpenReference = onOpenDocumentReference
            )
        }

        // v1.0 Copy Card -> AgentCopyCard
        is ResolvedAgentUiBlock.CopyCard -> {
            AgentCopyCard(
                blockId = block.id,
                title = block.effectiveTitle,
                copy = resolved.data
            )
        }

        // v1.0 Partial Result Card -> AgentPartialResultCard
        is ResolvedAgentUiBlock.PartialResult -> {
            AgentPartialResultCard(
                blockId = block.id,
                title = block.effectiveTitle ?: "Partial result",
                partial = resolved.data,
                onRetry = onRetry
            )
        }

        // v1.0 Error Card -> AgentErrorCard
        is ResolvedAgentUiBlock.ErrorCard -> {
            AgentErrorCard(
                blockId = block.id,
                title = block.effectiveTitle ?: "Couldn't complete step",
                error = resolved.data,
                onRetry = onRetry,
                onOpenSettings = onOpenSettings
            )
        }

        // Legacy action_buttons block support
        is ResolvedAgentUiBlock.ActionButtons -> {
            if (block.actions.isNotEmpty()) {
                AgentBlockActionsRow(
                    actions = block.actions,
                    onBlockAction = onBlockAction
                )
            }
        }

        // Unknown block type with fallbackText: show muted plain text without crashing
        is ResolvedAgentUiBlock.UnknownWithFallback -> {
            AgentUnknownBlockFallbackView(
                blockId = block.id,
                fallbackText = resolved.fallbackText
            )
        }

        // Unknown block without fallbackText or disallowed inline approval block: skip safely
        is ResolvedAgentUiBlock.Ignored -> Unit
    }
}

/**
 * Finite action dispatcher enforcing the 6 allowlisted v1.0 action types:
 * - `open_plan`
 * - `open_schedule`
 * - `open_calculator`
 * - `open_saved_calculation`
 * - `copy_text`
 * - `continue_prompt`
 * Never executes arbitrary routes or model-provided tool IDs when an explicit `actionType` is unknown.
 */
internal fun dispatchFiniteBlockAction(
    action: AgentBlockAction,
    context: Context,
    onNavigateTo: (String) -> Unit,
    onExecuteToolRequest: (AgentToolRequest) -> Unit,
    onPopulatePrompt: (String) -> Unit
) {
    val cleanType = action.actionType.trim().lowercase()
    when (cleanType) {
        "open_plan" -> {
            val planIdLong = action.targetId?.trim()?.toLongOrNull()
            if (planIdLong != null && planIdLong > 0L) {
                onNavigateTo(NavRoutes.planDetailRoute(planIdLong))
            }
        }
        "open_schedule" -> {
            val schedId = action.targetId?.trim()?.takeIf { it.isNotBlank() }
            if (schedId != null) {
                onNavigateTo(NavRoutes.scheduleDetailRoute(schedId))
            }
        }
        "open_calculator" -> {
            val calcId = action.calculatorId?.trim()?.takeIf { it.isNotBlank() }
                ?: action.targetId?.trim()?.takeIf { it.isNotBlank() }
            if (calcId != null) {
                val info = CalculatorRegistry.allCalculators.find { it.key.equals(calcId, ignoreCase = true) }
                if (info != null) {
                    onNavigateTo(info.route)
                } else {
                    onExecuteToolRequest(
                        AgentToolRequest(
                            requestId = "open_calc_${action.id}",
                            toolId = "app.open_calculator",
                            arguments = mapOf("calculatorId" to calcId)
                        )
                    )
                }
            }
        }
        "open_saved_calculation" -> {
            val savedIdLong = action.targetId?.trim()?.toLongOrNull()
            if (savedIdLong != null && savedIdLong > 0L) {
                onNavigateTo(NavRoutes.savedCalculationDetailRoute(savedIdLong))
            }
        }
        "copy_text" -> {
            val textToCopy = action.copyText?.takeIf { it.isNotBlank() }
            if (textToCopy != null) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(action.label, textToCopy))
            }
        }
        "continue_prompt" -> {
            val promptToDraft = action.prompt?.takeIf { it.isNotBlank() }
            if (promptToDraft != null) {
                onPopulatePrompt(promptToDraft)
            }
        }
        "" -> {
            // Backward compatibility for legacy internal test actions without actionType
            if (action.route != null) {
                onNavigateTo(action.route)
            } else if (action.toolRequest != null) {
                onExecuteToolRequest(action.toolRequest)
            }
        }
        else -> {
            // Ignore unknown action types safely per Section 5 of DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md
        }
    }
}

// ============================================================================
// Core & v1.0 Native Compose Block Renderers (Bundled Inter Typography)
// ============================================================================

/**
 * 1. `heading` -> [AgentHeadingBlock] (`level`: `"1" | "2" | "3"`).
 */
@Composable
fun AgentHeadingBlock(
    text: String,
    level: String = "2",
    subtitle: String? = null,
    body: String? = null,
    blockId: String = "heading"
) {
    val (fontSize, lineHeight) = when (level.trim()) {
        "1" -> 22.sp to 28.sp
        "3" -> 17.sp to 22.sp
        else -> 20.sp to 25.sp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_heading_$blockId"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (text.isNotBlank()) {
            Text(
                text = parseRichMarkdown(text),
                fontFamily = AgentInterFontFamily,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                lineHeight = lineHeight,
                color = AgentColors.Text
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = parseRichMarkdown(subtitle),
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = AgentColors.Muted
            )
        }
        if (!body.isNullOrBlank()) {
            Text(
                text = parseRichMarkdown(body),
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = AgentColors.BodyText
            )
        }
    }
}

/**
 * 2. `paragraph` / `text` / `markdown` -> [AgentParagraphBlock]
 * Delegates to [AgentRichMarkdownProse] for Gemini-inspired rich Markdown prose:
 * - Unboxed Inter 17sp / 27sp prose, H1–H3 headings, unboxed bullet (`•` / nested `○`) and
 *   numbered (`1.` / `1)`) lists, inline code pills, bold/italic, and validated HTTPS links.
 * - Preserves progressive reveal for newly completed replies and instant render for history.
 */
@Composable
fun AgentParagraphBlock(
    text: String,
    tone: String = "normal",
    blockId: String = "paragraph",
    animateReveal: Boolean = false,
    onRevealTick: (() -> Unit)? = null,
    animationsDisabledOverride: Boolean? = null,
    revealKeyPrefix: String = ""
) {
    AgentRichMarkdownProse(
        text = text,
        tone = tone,
        blockId = blockId,
        animateReveal = animateReveal,
        onRevealTick = onRevealTick,
        animationsDisabledOverride = animationsDisabledOverride,
        revealKeyPrefix = revealKeyPrefix
    )
}

/**
 * 3. `list` -> [AgentListBlock] (`ordered`, `items: List<AgentListItem>` with `id`, `text`, `detail`).
 * Structured card list:
 * - Unordered (`ordered == false`): preserves the signature subtle circular dot (`•`) marker.
 * - Ordered (`ordered == true`): renders crisp `1.`, `2.`, `3.`, ... numbered indicators aligned cleanly
 *   alongside the item headline & supporting detail, with rich inline Markdown on both lines.
 */
@Composable
fun AgentListBlock(
    blockId: String,
    title: String?,
    badgeText: String? = null,
    ordered: Boolean,
    items: List<AgentListItem>
) {
    if (items.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_list_$blockId")
    ) {
        if (!title.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Muted
                )
                if (!badgeText.isNullOrBlank()) {
                    AgentPillBadge(text = badgeText)
                }
            }
        }
        items.forEachIndexed { idx, item ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = if (ordered) Alignment.Top else Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (ordered) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = 28.dp)
                            .padding(top = 1.dp)
                            .testTag("agent_list_marker_ordered_${blockId}_$idx"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 22.sp,
                            color = AgentColors.Text
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(AgentColors.Surface2)
                            .testTag("agent_list_marker_bullet_${blockId}_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "•",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = parseRichInlineMarkdown(item.text, boldColor = AgentColors.Text),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = if (ordered) FontWeight.Medium else FontWeight.Normal,
                        lineHeight = 23.sp,
                        color = AgentColors.Text
                    )
                    if (!item.detail.isNullOrBlank()) {
                        Text(
                            text = parseRichInlineMarkdown(item.detail, boldColor = AgentColors.SubtleText),
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = AgentColors.Muted
                        )
                    }
                }
            }
        }
    }
}

// `table` -> AgentTableBlock now lives in AgentTableUi.kt (plain grid lines, edge fade, wrapped cells).

/**
 * 5. `metrics` -> [AgentMetricsBlock] (`metrics: List<AgentMetricItem>` with `unit`, `comparison`, `trend`, `description`).
 * Matches Agent Lab `.tiles` / `.tile.inv`: first tile is the inverted hero tile (`#F5F5F5` bg, `#0E0E0F` text, `#55555A` label),
 * and `positive: true` / `trend == "up"` renders in `#22E07A` green.
 */
@Composable
fun AgentMetricsBlock(
    blockId: String,
    title: String?,
    metrics: List<AgentMetricItem>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_block_metrics_$blockId"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )
        }
        val rows = metrics.chunked(3)
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEachIndexed { index, metric ->
                    val globalIndex = rowIdx * 3 + index
                    val isPrimaryInverted = globalIndex == 0
                    val weight = if (globalIndex == 0 && rowItems.size >= 3) 1.3f else 1f
                    val bgColor = if (isPrimaryInverted) AgentColors.Text else AgentColors.Surface1
                    val labelColor = if (isPrimaryInverted) {
                        Color(0xFF55555A)
                    } else {
                        AgentColors.Muted
                    }
                    val trend = metric.effectiveTrend
                    val isPositiveMetric = metric.positive == true || trend == "up" || metric.value.trim().startsWith("+")
                    val isNegativeMetric = metric.positive == false || trend == "down"
                    val valueColor = when {
                        isPrimaryInverted -> AgentColors.InvertedText
                        isPositiveMetric -> AgentColors.Positive
                        isNegativeMetric -> AgentColors.Warning
                        else -> AgentColors.Text
                    }
                    val displayValue = if (!metric.unit.isNullOrBlank() && !metric.value.endsWith(metric.unit)) {
                        "${metric.value} ${metric.unit}"
                    } else {
                        metric.value
                    }

                    Column(
                        modifier = Modifier
                            .weight(weight)
                            .clip(RoundedCornerShape(22.dp))
                            .background(bgColor)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = metric.label,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = labelColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayValue,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = valueColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val comp = metric.effectiveComparison
                        if (!comp.isNullOrBlank()) {
                            val prefix = when (trend) {
                                "up" -> if (comp.startsWith("↑") || comp.startsWith("+")) "" else "↑ "
                                "down" -> if (comp.startsWith("↓") || comp.startsWith("-")) "" else "↓ "
                                else -> ""
                            }
                            Text(
                                text = "$prefix$comp",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPrimaryInverted) {
                                    AgentColors.InvertedText.copy(alpha = 0.78f)
                                } else if (isNegativeMetric) {
                                    AgentColors.Warning
                                } else {
                                    AgentColors.Positive
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!metric.description.isNullOrBlank()) {
                            Text(
                                text = metric.description,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = labelColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 6. `chart` -> [AgentChartBlock] (`chartType`: `"line" | "bar" | "scatter" | "area" | "donut"`).
 * Preserves numeric chart values as `Double` in the model layer and formats display labels only in the UI.
 */
@Composable
fun AgentChartBlock(
    blockId: String,
    title: String?,
    description: String?,
    badgeText: String? = null,
    chart: AgentChartSpec
) {
    AgentV2ChartBlock(
        blockId = blockId,
        title = title,
        description = description,
        badgeText = badgeText,
        chart = chart
    )
}

/**
 * 7. `calculation_card` -> [AgentCalculationCard] (`calculation: AgentCalculationCardData`, `actions`).
 */
@Composable
fun AgentCalculationCard(
    blockId: String,
    title: String?,
    calculation: AgentCalculationCardData,
    actions: List<AgentBlockAction>,
    onBlockAction: (AgentBlockAction) -> Unit,
    onNavigateTo: (String) -> Unit,
    onExecuteToolRequest: (AgentToolRequest) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_calculation_$blockId")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title ?: "Calculation",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )
            AgentPillBadge(text = calculation.calculatorTitle.ifBlank { calculation.calculatorId })
        }

        if (calculation.inputsSummary.isNotBlank()) {
            Text(
                text = calculation.inputsSummary,
                fontFamily = AgentInterFontFamily,
                fontSize = 12.sp,
                color = AgentColors.Muted,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        // Primary result hero
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = calculation.primaryLabel.ifBlank { "Result" },
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                color = AgentColors.Muted
            )
            Text(
                text = calculation.effectivePrimaryValue,
                fontFamily = AgentInterFontFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = AgentColors.Text
            )
        }

        val breakdownRows = calculation.effectiveBreakdown
        val supporting = calculation.supportingMetrics
        if (supporting.isNotEmpty() || breakdownRows.isNotEmpty()) {
            supporting.forEach { metric ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = metric.label,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted
                    )
                    Text(
                        text = metric.value,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (metric.effectiveTrend == "up" || metric.positive == true) AgentColors.Positive else AgentColors.Text
                    )
                }
            }
            breakdownRows.forEach { row ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.label,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted
                    )
                    Text(
                        text = row.value,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (actions.isNotEmpty()) {
            AgentBlockActionsRow(
                actions = actions,
                onBlockAction = onBlockAction
            )
        } else {
            // Default calculation card actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Surface3)
                        .clickable {
                            onExecuteToolRequest(
                                AgentToolRequest(
                                    requestId = "open_calc_${calculation.calculatorId}",
                                    toolId = "app.open_calculator",
                                    arguments = mapOf("calculatorId" to calculation.calculatorId)
                                )
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Open calculator",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                }

                val savedIdLong = calculation.savedCalculationId?.toLongOrNull()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(AgentColors.Text)
                        .clickable {
                            if (savedIdLong != null && savedIdLong > 0L) {
                                onNavigateTo(NavRoutes.createPlanRoute(savedIdLong))
                            } else {
                                onNavigateTo(NavRoutes.CREATE_PLAN)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save to Plans",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.InvertedText
                    )
                }
            }
        }
    }
}

/**
 * 8. `plan_preview` -> [AgentPlanPreviewCard] (`plan: AgentPlanPreviewData`, `actions`).
 */
@Composable
fun AgentPlanPreviewCard(
    blockId: String,
    title: String?,
    badgeText: String? = null,
    plan: AgentPlanPreviewData,
    actions: List<AgentBlockAction>,
    onBlockAction: (AgentBlockAction) -> Unit,
    onNavigateTo: (String) -> Unit
) {
    val planIdLong = plan.planId.toLongOrNull()
    val progressPctInt = plan.progressPercent.toInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .clickable {
                if (planIdLong != null && planIdLong > 0L) {
                    onNavigateTo(NavRoutes.planDetailRoute(planIdLong))
                }
            }
            .padding(18.dp)
            .testTag("agent_block_plan_$blockId")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title ?: "Plan preview",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )
            AgentPillBadge(text = badgeText ?: plan.effectiveStatusLabel)
        }

        Text(
            text = plan.title,
            fontFamily = AgentInterFontFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = AgentColors.Text
        )

        if (!plan.description.isNullOrBlank()) {
            Text(
                text = plan.description,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                color = AgentColors.SubtleText,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = plan.effectiveTargetLabel
                    ?: "${plan.planType} • ${plan.completedCount}/${plan.totalCount} steps",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                color = AgentColors.Muted
            )
            Text(
                text = "$progressPctInt%",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Positive
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(AgentColors.Surface3)
        ) {
            val fraction = (plan.progressPercent.toFloat() / 100f).coerceIn(0.06f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(AgentColors.Positive)
            )
        }

        if (plan.highlights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                plan.highlights.forEachIndexed { idx, stepText ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(AgentColors.Surface2),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontFamily = AgentInterFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text
                            )
                        }
                        Text(
                            text = stepText,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            color = AgentColors.Text,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (actions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            AgentBlockActionsRow(
                actions = actions,
                onBlockAction = onBlockAction
            )
        }
    }
}

/**
 * 9. `schedule_preview` -> [AgentSchedulePreviewCard] (`schedule: AgentSchedulePreviewData`, `actions`).
 */
@Composable
fun AgentSchedulePreviewCard(
    blockId: String,
    title: String?,
    badgeText: String? = null,
    schedules: List<AgentSchedulePreviewData>,
    actions: List<AgentBlockAction>,
    onBlockAction: (AgentBlockAction) -> Unit,
    onNavigateTo: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_schedule_$blockId")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title ?: "Schedule preview",
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )
            val statusPill = badgeText ?: schedules.firstOrNull()?.status?.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
            }
            if (!statusPill.isNullOrBlank()) {
                AgentPillBadge(text = statusPill)
            }
        }

        schedules.forEachIndexed { idx, sched ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
            }
            val (monthStr, dayStr) = remember(sched.startAtMillis, sched.formattedDateTime) {
                extractMonthAndDay(sched.startAtMillis, sched.formattedDateTime)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (sched.scheduleId.isNotBlank()) {
                            onNavigateTo(NavRoutes.scheduleDetailRoute(sched.scheduleId))
                        }
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AgentColors.Surface2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = monthStr,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = AgentColors.Muted
                    )
                    Text(
                        text = dayStr,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = AgentColors.Text
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = sched.title,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                    val metaParts = buildList {
                        add(sched.formattedDateTime.ifBlank { sched.scheduleType })
                        sched.recurrenceSummary?.takeIf { it.isNotBlank() }?.let { add(it) }
                        sched.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.Muted
                    )
                }

                if (!sched.amountFormatted.isNullOrBlank()) {
                    Text(
                        text = sched.amountFormatted,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Positive
                    )
                } else {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.TARGET,
                        modifier = Modifier.size(18.dp),
                        color = AgentColors.Muted
                    )
                }
            }
        }

        if (actions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            AgentBlockActionsRow(
                actions = actions,
                onBlockAction = onBlockAction
            )
        }
    }
}

/**
 * 10. `checklist` -> [AgentChecklistBlock] (`checklist: AgentChecklistData`).
 *
 * Persistence rule (`DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md` Section 4.10 & Stage 2 Checklist Card):
 * - When `canToggle` is true, tapping an item invokes `plan.toggle_checklist_item` via [AgentToolExecutor].
 * - Updates UI state ONLY after local persistence succeeds (`result.isSuccess == true`).
 * - Styled with Agent Lab 28dp card radius, 26dp circular check badge, and Inter font.
 */
@Composable
fun AgentChecklistBlock(
    blockId: String,
    title: String?,
    badgeText: String? = null,
    checklist: AgentChecklistData,
    onExecuteToolRequest: (AgentToolRequest) -> Unit,
    onExecuteToolRequestWithResult: ((AgentToolRequest, (AgentToolResult) -> Unit) -> Unit)? = null
) {
    val confirmedCheckedMap = remember(blockId, checklist.items) {
        mutableStateMapOf<String, Boolean>().apply {
            checklist.items.forEach { put(it.id, it.checked) }
        }
    }
    var pendingItemId by remember(blockId) { mutableStateOf<String?>(null) }

    val completedCount = checklist.items.count { confirmedCheckedMap[it.id] ?: it.checked }
    val totalCount = checklist.items.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_checklist_$blockId")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = checklist.title.ifBlank { title ?: "Checklist" },
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AgentColors.Muted
            )
            AgentPillBadge(text = badgeText ?: "$completedCount/$totalCount")
        }

        checklist.items.forEachIndexed { idx, item ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(AgentColors.Surface2)
                )
            }
            val isChecked = confirmedCheckedMap[item.id] ?: item.checked
            val isToggling = pendingItemId == item.id
            val numericItemId = item.id.filter { it.isDigit() }.toLongOrNull() ?: 1L
            val numericPlanId = checklist.planId?.filter { it.isDigit() }?.toLongOrNull() ?: 1L

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .testTag("agent_checklist_item_${item.id}")
                    .then(
                        if (item.canToggle && !isToggling) {
                            Modifier.clickable {
                                val targetChecked = !isChecked
                                val toolReq = AgentToolRequest(
                                    requestId = "toggle_chk_${item.id}_$targetChecked",
                                    toolId = "plan.toggle_checklist_item",
                                    arguments = mapOf(
                                        "checklistItemId" to numericItemId,
                                        "planId" to numericPlanId,
                                        "checked" to targetChecked
                                    )
                                )
                                if (onExecuteToolRequestWithResult != null) {
                                    pendingItemId = item.id
                                    onExecuteToolRequestWithResult(toolReq) { result ->
                                        pendingItemId = null
                                        if (result.isSuccess) {
                                            confirmedCheckedMap[item.id] = targetChecked
                                        }
                                    }
                                } else {
                                    onExecuteToolRequest(toolReq)
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isChecked) AgentColors.Positive else AgentColors.Surface2)
                        .testTag("agent_checklist_badge_${item.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isChecked) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CHECK,
                            modifier = Modifier.size(14.dp),
                            color = AgentColors.InvertedText,
                            strokeWidthDp = 2.4.dp
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.text,
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        color = if (isChecked) AgentColors.Muted else AgentColors.Text
                    )
                    if (!item.detail.isNullOrBlank()) {
                        Text(
                            text = item.detail,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.Muted
                        )
                    }
                }
            }
        }
    }
}

/**
 * 11. `document_summary` -> [AgentDocumentSummaryCard] (`document: AgentDocumentSummaryData`).
 */
@Composable
fun AgentDocumentSummaryCard(
    blockId: String,
    title: String?,
    document: AgentDocumentSummaryData
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .padding(18.dp)
            .testTag("agent_block_document_summary_$blockId"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AgentColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.DOCUMENT,
                        modifier = Modifier.size(18.dp),
                        color = AgentColors.Text
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title ?: document.fileName.ifBlank { "Document summary" },
                        fontFamily = AgentInterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        if (document.fileName.isNotBlank() && title != null) add(document.fileName)
                        document.pageCount?.let { add("$it ${if (it == 1) "page" else "pages"}") }
                    }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 12.sp,
                            color = AgentColors.Muted
                        )
                    }
                }
            }
            AgentPillBadge(
                text = if (document.mimeType.contains("pdf", ignoreCase = true)) "PDF" else "DOC"
            )
        }

        if (document.summary.isNotBlank()) {
            Text(
                text = parseRichMarkdown(document.summary),
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AgentColors.BodyText
            )
        }

        if (document.keyFigures.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AgentColors.Surface2)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                document.keyFigures.forEach { fig ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = fig.label,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            color = AgentColors.Muted
                        )
                        Text(
                            text = fig.value,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text
                        )
                    }
                }
            }
        }

        if (document.dates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                document.dates.forEach { dt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = dt.label,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            color = AgentColors.Muted
                        )
                        Text(
                            text = dt.date,
                            fontFamily = AgentInterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AgentColors.Text
                        )
                    }
                }
            }
        }

        if (document.warnings.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AgentColors.WarningBg)
                    .border(1.dp, AgentColors.WarningBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                document.warnings.forEach { warn ->
                    Text(
                        text = "• $warn",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = AgentColors.WarningBody
                    )
                }
            }
        }

        if (document.sourceReferences.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(document.sourceReferences) { ref ->
                    val refLabel = if (ref.page != null) "${ref.label} · p.${ref.page}" else ref.label
                    AgentPillBadge(text = refLabel)
                }
            }
        }
    }
}

/**
 * 12. `copy_card` -> [AgentCopyCard] (`copy: AgentCopyCardData`).
 * Delegates to [AgentPartCCopyCard] for readable Inter prose on a warm-neutral/bronze surface
 * with an uppercase category label and exact `copy.text` clipboard copy.
 */
@Composable
fun AgentCopyCard(
    blockId: String,
    title: String?,
    copy: AgentCopyCardData
) {
    AgentPartCCopyCard(
        blockId = blockId,
        title = title,
        copy = copy
    )
}

/**
 * 13. `partial_result` -> [AgentPartialResultCard] (`partial: AgentPartialResultData`).
 */
@Composable
fun AgentPartialResultCard(
    blockId: String = "partial",
    title: String = "Partial result",
    partial: AgentPartialResultData,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.WarningBg)
            .border(1.dp, AgentColors.WarningBorder, RoundedCornerShape(28.dp))
            .padding(18.dp)
            .testTag("agent_partial_warning_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.ALERT,
                modifier = Modifier.size(18.dp),
                color = AgentColors.Warning
            )
            Text(
                text = title,
                fontFamily = AgentInterFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Warning
            )
        }
        Text(
            text = partial.message,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = AgentColors.WarningBody
        )
        val reasonLabel = partial.effectiveReasonLabel
        if (!reasonLabel.isNullOrBlank()) {
            Text(
                text = reasonLabel,
                fontFamily = AgentInterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 18.sp,
                color = AgentColors.WarningBody.copy(alpha = 0.85f)
            )
        }
        if (partial.missingInformation.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                partial.missingInformation.forEach { missing ->
                    Text(
                        text = "• $missing",
                        fontFamily = AgentInterFontFamily,
                        fontSize = 13.sp,
                        color = AgentColors.WarningBody
                    )
                }
            }
        }
        if (partial.canRetry) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(AgentColors.Surface3)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = partial.retryLabel?.takeIf { it.isNotBlank() } ?: "Retry",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
            }
        }
    }
}

@Composable
fun AgentPartialWarningCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    AgentPartialResultCard(
        title = title,
        partial = AgentPartialResultData(message = body),
        modifier = modifier
    )
}

/**
 * 14. `error_card` -> [AgentErrorCard] (`error: AgentErrorCardData`).
 */
@Composable
fun AgentErrorCard(
    blockId: String = "error",
    title: String = "Couldn't complete step",
    error: AgentErrorCardData,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAuthErr = error.code.contains("AUTH", ignoreCase = true) ||
        error.code.contains("SESSION", ignoreCase = true)
    AgentErrorStateCard(
        title = title,
        message = error.message,
        isAuthRequired = isAuthErr,
        recoverable = error.recoverable,
        retryLabel = error.retryLabel ?: "Retry",
        onRetry = onRetry,
        onOpenSettings = onOpenSettings,
        modifier = modifier.testTag("agent_block_error_$blockId")
    )
}

@Composable
private fun AgentBlockActionsRow(
    actions: List<AgentBlockAction>,
    onBlockAction: (AgentBlockAction) -> Unit
) {
    val validActions = actions.filter {
        it.actionType.isBlank() || it.actionType.lowercase() in AgentBlockAction.FINITE_ALLOWED_ACTION_TYPES
    }
    if (validActions.isEmpty()) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        validActions.take(3).forEachIndexed { idx, action ->
            val isPrimaryButton = action.isPrimary || (idx == validActions.lastIndex && validActions.size > 1)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isPrimaryButton) AgentColors.Text else AgentColors.Surface3)
                    .testTag("agent_block_action_${action.id}")
                    .clickable { onBlockAction(action) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = action.label,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPrimaryButton) AgentColors.InvertedText else AgentColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }
    }
}

/**
 * Continuation suggestions row (`AgentContinuationSuggestions`).
 * Tapping populates the composer with editable text without auto-submitting.
 */
@Composable
fun AgentContinuationSuggestions(
    suggestions: List<AgentContinuationSuggestion>,
    onSelectSuggestion: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_continuation_suggestions"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 2.dp)
    ) {
        items(suggestions.take(5), key = { it.id }) { chip ->
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(AgentColors.Surface1)
                    .border(1.dp, AgentColors.Surface3, RoundedCornerShape(22.dp))
                    .testTag("agent_continuation_chip_${chip.id}")
                    .clickable { onSelectSuggestion(chip.prompt) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (chip.iconType?.trim()?.lowercase()) {
                    "sparkle" -> AgentSparkleGlyph(
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "calendar", "target", "plan" -> AgentStrokeGlyph(
                        type = AgentGlyphType.TARGET,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "document" -> AgentStrokeGlyph(
                        type = AgentGlyphType.DOCUMENT,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "trend", "chart", "calculator" -> AgentStrokeGlyph(
                        type = AgentGlyphType.TREND,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "check" -> AgentStrokeGlyph(
                        type = AgentGlyphType.CHECK,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "copy" -> Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = AgentColors.Text,
                        modifier = Modifier.size(16.dp)
                    )
                    "file" -> AgentStrokeGlyph(
                        type = AgentGlyphType.FILE,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                    "refresh" -> Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = AgentColors.Text,
                        modifier = Modifier.size(16.dp)
                    )
                    "alert" -> AgentStrokeGlyph(
                        type = AgentGlyphType.ALERT,
                        modifier = Modifier.size(16.dp),
                        color = AgentColors.Text
                    )
                }
                Text(
                    text = chip.label,
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = AgentColors.Text
                )
            }
        }
    }
}

@Composable
internal fun AgentPillBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(AgentColors.Surface2)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = AgentInterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Text
        )
    }
}

/**
 * Top-level Approval Card (`pendingApprovals[]`).
 */
@Composable
fun AgentApprovalCard(
    approval: AgentApprovalRequest,
    isSubmitting: Boolean = false,
    onApprove: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.Surface1)
            .border(1.dp, AgentColors.Surface3, RoundedCornerShape(28.dp))
            .padding(18.dp)
            .testTag("agent_approval_card_${approval.approvalId}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.SHIELD,
                    modifier = Modifier.size(18.dp),
                    color = AgentColors.Text
                )
            }
            Column {
                Text(
                    text = approval.title.ifBlank { "Approval needed" },
                    fontFamily = AgentInterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text
                )
                Text(
                    text = "The agent will change your data",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 12.sp,
                    color = AgentColors.Muted
                )
            }
        }

        val summaryText = approval.impactSummary.ifBlank { approval.description }
        Text(
            text = parseRichMarkdown(summaryText),
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = AgentColors.SubtleText
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AgentColors.Surface3.copy(alpha = if (isSubmitting) 0.5f else 1f))
                    .testTag("agent_approval_decline_${approval.approvalId}")
                    .clickable(enabled = !isSubmitting, onClick = onDecline),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Decline",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.Text.copy(alpha = if (isSubmitting) 0.5f else 1f)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AgentColors.Text.copy(alpha = if (isSubmitting) 0.6f else 1f))
                    .testTag("agent_approval_confirm_${approval.approvalId}")
                    .clickable(enabled = !isSubmitting, onClick = onApprove),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSubmitting) "Applying…" else "Approve",
                    fontFamily = AgentInterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgentColors.InvertedText
                )
            }
        }
    }
}

/**
 * Error State Card with Retry / Open Settings actions.
 */
@Composable
fun AgentErrorStateCard(
    title: String,
    message: String,
    isAuthRequired: Boolean = false,
    recoverable: Boolean = true,
    retryLabel: String = "Retry",
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(AgentColors.ErrorBg)
            .border(1.dp, AgentColors.ErrorBorder, RoundedCornerShape(28.dp))
            .padding(18.dp)
            .testTag("agent_error_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            AgentStrokeGlyph(
                type = AgentGlyphType.ALERT,
                modifier = Modifier.size(18.dp),
                color = AgentColors.Error
            )
            Text(
                text = title,
                fontFamily = AgentInterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AgentColors.Error
            )
        }

        Text(
            text = message,
            fontFamily = AgentInterFontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = AgentColors.ErrorBody
        )

        if (recoverable || isAuthRequired) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (recoverable) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(AgentColors.Surface3)
                            .testTag("agent_retry_button")
                            .clickable(onClick = onRetry),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = AgentColors.Text,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = retryLabel,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text
                            )
                        }
                    }
                }

                if (isAuthRequired) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(AgentColors.Text)
                            .testTag("agent_open_settings_button")
                            .clickable(onClick = onOpenSettings),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Open Settings",
                            fontFamily = AgentInterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.InvertedText
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// Multimodal Attachment Preview Cards (Image Bitmap + PDF First-Page Miniature)
// ============================================================================

private data class DecodedAttachmentPreview(
    val bitmap: ImageBitmap? = null,
    val pageCount: Int? = null
)

@Composable
private fun rememberAttachmentPreview(attachment: AgentAttachment): DecodedAttachmentPreview {
    val context = LocalContext.current
    var preview by remember(attachment.id, attachment.uriString) {
        mutableStateOf(DecodedAttachmentPreview(pageCount = attachment.pageCount))
    }

    LaunchedEffect(attachment.id, attachment.uriString) {
        val uriStr = attachment.uriString?.trim()?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    attachment.isImage -> loadThumbnailBitmap(context, uriStr)?.let {
                        DecodedAttachmentPreview(bitmap = it.asImageBitmap(), pageCount = null)
                    }
                    attachment.isPdf -> renderPdfFirstPageBitmap(context, uriStr)
                    else -> null
                }
            }.getOrNull()
        }
        if (loaded != null) {
            preview = loaded
        }
    }
    return preview
}

private fun loadThumbnailBitmap(context: Context, uriString: String): Bitmap? {
    val uri = Uri.parse(uriString)
    val bytes = when (uri.scheme?.lowercase()) {
        "file" -> uri.path?.let { File(it).takeIf(File::exists)?.readBytes() }
        "content" -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        else -> File(uriString).takeIf(File::exists)?.readBytes()
    } ?: return null

    if (bytes.isEmpty()) return null
    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
    var sampleSize = 1
    while (boundsOpts.outWidth / sampleSize > 256 || boundsOpts.outHeight / sampleSize > 256) {
        sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
}

private fun renderPdfFirstPageBitmap(context: Context, uriString: String): DecodedAttachmentPreview? {
    val uri = Uri.parse(uriString)
    val pfd: ParcelFileDescriptor = when (uri.scheme?.lowercase()) {
        "file" -> {
            val file = uri.path?.let(::File)?.takeIf(File::exists) ?: return null
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        "content" -> context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        else -> {
            val file = File(uriString).takeIf(File::exists) ?: return null
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }
    return pfd.use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            val count = renderer.pageCount
            if (count <= 0) return@use DecodedAttachmentPreview(bitmap = null, pageCount = 0)
            renderer.openPage(0).use { page ->
                val targetW = 140
                val targetH = ((page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)) * targetW)
                    .toInt()
                    .coerceIn(100, 200)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                DecodedAttachmentPreview(bitmap = bmp.asImageBitmap(), pageCount = count)
            }
        }
    }
}

/**
 * Rich visual attachment preview card used inside the floating composer and submitted user message bubbles.
 * - Image attachments: displays thumbnail preview + filename.
 * - PDF attachments: displays first-page miniature preview (via [PdfRenderer] or stylized PDF page thumbnail) + filename + page badge.
 * - General files: displays file badge + filename + size.
 */
@Composable
internal fun AgentAttachmentPreviewCard(
    attachment: AgentAttachment,
    isRemovable: Boolean,
    onRemove: (() -> Unit)? = null,
    onRetryUpload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val preview = rememberAttachmentPreview(attachment)
    val uploadStatus = attachment.parsedUploadStatus

    Column(
        modifier = modifier
            .width(124.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AgentColors.Surface2)
            .border(
                width = 1.dp,
                color = if (uploadStatus == AgentAttachmentUploadStatus.FAILED) {
                    AgentColors.Error
                } else {
                    AgentColors.Surface3
                },
                shape = RoundedCornerShape(16.dp)
            )
            .padding(8.dp)
            .testTag("agent_attachment_card_${attachment.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AgentColors.Surface1)
        ) {
            when {
                preview.bitmap != null -> {
                    Image(
                        bitmap = preview.bitmap,
                        contentDescription = attachment.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("agent_attachment_bitmap_preview_${attachment.id}")
                    )
                }
                attachment.isPdf -> {
                    // Miniature stylized PDF first-page sheet preview when file stream isn't openable in JVM unit tests
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFFDFDFD))
                            .padding(8.dp)
                            .testTag("agent_attachment_pdf_miniature_${attachment.id}"),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFDC2626))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "PDF",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            val pages = preview.pageCount ?: attachment.pageCount
                            if (pages != null && pages > 0) {
                                Text(
                                    text = "${pages}p",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF4B5563)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(3.dp)
                                    .background(Color(0xFFD1D5DB), RoundedCornerShape(2.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(3.dp)
                                    .background(Color(0xFFE5E7EB), RoundedCornerShape(2.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(3.dp)
                                    .background(Color(0xFFE5E7EB), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
                attachment.isImage -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(AgentColors.Surface2, AgentColors.Surface3)
                                )
                            )
                            .testTag("agent_attachment_image_preview_${attachment.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        AgentStrokeGlyph(
                            type = if (attachment.kind == "camera") AgentGlyphType.CAMERA else AgentGlyphType.PHOTO,
                            modifier = Modifier.size(22.dp),
                            color = AgentColors.Text
                        )
                    }
                }
                else -> {
                    val badge = attachment.fileTypeBadge
                    val badgeBg = when {
                        attachment.isWordDocument -> Color(0xFF2563EB)
                        attachment.isSpreadsheet -> Color(0xFF15803D)
                        attachment.isPresentation -> Color(0xFFEA580C)
                        badge == "MD" || badge == "RTF" || badge == "TXT" -> Color(0xFF4B5563)
                        else -> AgentColors.Surface3
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(AgentColors.Surface1)
                            .padding(8.dp)
                            .testTag("agent_attachment_doc_preview_${attachment.id}"),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(badgeBg)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            AgentStrokeGlyph(
                                type = AgentGlyphType.FILE,
                                modifier = Modifier.size(18.dp),
                                color = AgentColors.Muted
                            )
                        }
                    }
                }
            }

            if (isRemovable && onRemove != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .testTag("agent_attachment_remove_${attachment.id}")
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStrokeGlyph(
                        type = AgentGlyphType.CLOSE,
                        modifier = Modifier.size(11.dp),
                        color = Color.White
                    )
                }
            }
        }

        Text(
            text = attachment.name,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        when (uploadStatus) {
            AgentAttachmentUploadStatus.SELECTED,
            AgentAttachmentUploadStatus.PENDING,
            AgentAttachmentUploadStatus.PREPARING,
            AgentAttachmentUploadStatus.UPLOAD_URL_READY,
            AgentAttachmentUploadStatus.UPLOADING,
            AgentAttachmentUploadStatus.COMPLETING -> {
                LinearProgressIndicator(
                    progress = { attachment.uploadProgress.coerceIn(0.08f, 0.95f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = AgentColors.Positive,
                    trackColor = AgentColors.Surface3
                )
            }
            AgentAttachmentUploadStatus.FAILED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = attachment.conciseFailureLabel,
                        fontSize = 10.sp,
                        color = AgentColors.Error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (onRetryUpload != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Retry",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AgentColors.Text,
                            modifier = Modifier
                                .testTag("agent_attachment_retry_${attachment.id}")
                                .clickable(onClick = onRetryUpload)
                        )
                    }
                }
            }
            AgentAttachmentUploadStatus.READY -> {
                if (attachment.isExtractionInProgress) {
                    Text(
                        text = "Processing…",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = AgentColors.Positive,
                        maxLines = 1,
                        modifier = Modifier.testTag("agent_attachment_processing_${attachment.id}")
                    )
                } else {
                    val metaLabel = when {
                        attachment.isPdf -> "PDF document"
                        attachment.isImage -> "Image"
                        attachment.fileTypeDisplayLabel != "Document" -> attachment.fileTypeDisplayLabel
                        else -> formatAttachmentBytes(attachment.sizeBytes)
                    }
                    Text(
                        text = metaLabel,
                        fontSize = 10.sp,
                        color = AgentColors.Muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun formatAttachmentBytes(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return "Document"
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%d KB", bytes / 1024L)
        else -> "$bytes B"
    }
}

/**
 * User Message Bubble (Right-aligned, max width ~85% of available chat width, naturally sized for
 * short messages, and collapsible past 15 rendered lines with a smooth bottom fade into the card
 * and a stable per-message "Show more" / "Show less" toggle without ever mutating persisted [message.content]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentUserMessageBubble(
    message: AgentMessage,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onPreviewImage: (AgentAttachment) -> Unit = {},
    onPreviewDocument: (AgentAttachment) -> Unit = {},
    onResolveFreshUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    isContextMenuOpen: Boolean = false,
    onOpenContextMenu: (() -> Unit)? = null,
    onDismissContextMenu: (() -> Unit)? = null,
    onCopyMessage: ((String) -> Unit)? = null,
    onEditMessage: ((String) -> Unit)? = null,
    onSelectMessage: (() -> Unit)? = null,
    onToggleSelection: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val maxCollapsedLines = 15
    var exceedsCollapsedLimit by remember(message.id, message.content) {
        mutableStateOf(message.content.count { it == '\n' } >= maxCollapsedLines)
    }
    var localContextMenuOpen by remember(message.id) { mutableStateOf(false) }
    val showMenu = !isSelectionMode && (isContextMenuOpen || localContextMenuOpen)

    val openMenu: () -> Unit = {
        localContextMenuOpen = true
        onOpenContextMenu?.invoke()
    }
    val dismissMenu: () -> Unit = {
        localContextMenuOpen = false
        onDismissContextMenu?.invoke()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val bubbleMaxWidth = (maxWidth * 0.85f).coerceAtLeast(180.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) AgentColors.Positive else AgentColors.Surface2)
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) AgentColors.Positive else AgentColors.Surface3,
                            shape = CircleShape
                        )
                        .clickable { onToggleSelection?.invoke() }
                        .testTag("agent_message_select_checkbox_${message.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        AgentStrokeGlyph(
                            type = AgentGlyphType.CHECK,
                            modifier = Modifier.size(13.dp),
                            color = AgentColors.InvertedText,
                            strokeWidthDp = 2.2.dp
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f, fill = false),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (message.attachments.isNotEmpty()) {
                    AgentThreadAttachmentsGroup(
                        messageId = message.id,
                        attachments = message.attachments,
                        onPreviewImage = onPreviewImage,
                        onPreviewDocument = onPreviewDocument,
                        onResolveFreshUpload = onResolveFreshUpload
                    )
                }
                if (message.content.isNotBlank()) {
                    val bubbleBg = AgentColors.Surface2
                    val bubbleShape = RoundedCornerShape(
                        topStart = 22.dp,
                        topEnd = 22.dp,
                        bottomEnd = 8.dp,
                        bottomStart = 22.dp
                    )
                    Column(
                        modifier = Modifier
                            .widthIn(max = bubbleMaxWidth)
                            .clip(bubbleShape)
                            .background(bubbleBg)
                            .then(
                                if (isSelectionMode && isSelected) {
                                    Modifier.border(1.5.dp, AgentColors.Positive, bubbleShape)
                                } else if (showMenu) {
                                    Modifier.border(1.dp, AgentColors.Surface3, bubbleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .combinedClickable(
                                onClick = {
                                    when {
                                        isSelectionMode -> onToggleSelection?.invoke()
                                        showMenu -> dismissMenu()
                                    }
                                },
                                onLongClick = {
                                    if (isSelectionMode) {
                                        onToggleSelection?.invoke()
                                    } else {
                                        openMenu()
                                    }
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("agent_user_bubble_${message.id}"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val isTruncatedNow = !isExpanded && exceedsCollapsedLimit
                        Box(contentAlignment = Alignment.BottomCenter) {
                            Text(
                                text = message.content,
                                fontFamily = AgentInterFontFamily,
                                fontSize = 15.5.sp,
                                lineHeight = 22.sp,
                                color = AgentColors.Text,
                                maxLines = if (isExpanded) Int.MAX_VALUE else maxCollapsedLines,
                                overflow = TextOverflow.Clip,
                                onTextLayout = { layoutResult ->
                                    if (!isExpanded && layoutResult.hasVisualOverflow) {
                                        exceedsCollapsedLimit = true
                                    } else if (layoutResult.lineCount > maxCollapsedLines) {
                                        exceedsCollapsedLimit = true
                                    }
                                },
                                modifier = Modifier.testTag("agent_user_bubble_text_${message.id}")
                            )
                            if (isTruncatedNow) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                colorStops = arrayOf(
                                                    0.0f to bubbleBg.copy(alpha = 0f),
                                                    0.45f to bubbleBg.copy(alpha = 0.68f),
                                                    0.82f to bubbleBg.copy(alpha = 0.94f),
                                                    1.0f to bubbleBg
                                                )
                                            )
                                        )
                                        .testTag("agent_user_bubble_fade_${message.id}")
                                )
                            }
                        }
                        if (exceedsCollapsedLimit) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .defaultMinSize(minHeight = 32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleExpand() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("agent_user_bubble_expand_toggle_${message.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isExpanded) "Show less" else "Show more",
                                    fontFamily = AgentInterFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AgentColors.Muted
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showMenu,
                        enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.92f),
                        exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.92f)
                    ) {
                        AgentUserMessageContextMenu(
                            messageId = message.id,
                            onCopy = {
                                copyPlainTextToDeviceClipboard(context, "User message", message.content)
                                onCopyMessage?.invoke(message.content)
                            },
                            onEdit = {
                                onEditMessage?.invoke(message.content)
                            },
                            onSelectMessage = {
                                onSelectMessage?.invoke()
                            },
                            onDismiss = dismissMenu
                        )
                    }
                }
            }
        }
    }
}

/**
 * UI-layer deduplication safeguard ensuring the exact same user or assistant message never
 * renders twice even if a local synthetic placeholder momentarily coexists with its persisted
 * server counterpart during rapid polling / history reconciliation.
 */
internal fun deduplicateVisibleChatMessages(messages: List<AgentMessage>): List<AgentMessage> {
    val visible = messages.filter { it.isVisibleInChat }
    if (visible.size <= 1) return visible

    val seenIds = LinkedHashSet<String>()
    val seenServerIds = LinkedHashSet<String>()
    val promotedClientIds = visible
        .filter { !it.id.startsWith("msg_user_") && !it.id.startsWith("msg_assistant_") }
        .mapNotNull { it.clientMessageId?.trim()?.takeIf { cid -> cid.isNotBlank() } }
        .toSet()

    val firstPass = mutableListOf<AgentMessage>()
    for (msg in visible) {
        if (!seenIds.add(msg.id)) continue
        val serverId = msg.effectiveServerMessageId?.trim()?.takeIf { it.isNotBlank() }
        if (serverId != null && !seenServerIds.add(serverId)) continue
        val isSynthetic = msg.id.startsWith("msg_user_") || msg.id.startsWith("msg_assistant_")
        val cid = msg.clientMessageId?.trim()?.takeIf { it.isNotBlank() }
        if (isSynthetic && cid != null && cid in promotedClientIds) continue
        firstPass.add(msg)
    }

    // Collapse adjacent synthetic-vs-persisted duplicates with identical role + normalized content
    val result = mutableListOf<AgentMessage>()
    for (msg in firstPass) {
        val prev = result.lastOrNull()
        if (prev != null && prev.role == msg.role) {
            val prevSynthetic = prev.id.startsWith("msg_user_") || prev.id.startsWith("msg_assistant_")
            val currSynthetic = msg.id.startsWith("msg_user_") || msg.id.startsWith("msg_assistant_")
            val sameRun = !prev.runId.isNullOrBlank() && prev.runId == msg.runId
            val sameText = normalizeTextForDeduplication(prev.content).let { p ->
                val c = normalizeTextForDeduplication(msg.content)
                p.isNotEmpty() && p == c
            }
            val sameAttachments = prev.attachments.size == msg.attachments.size &&
                prev.attachments.map { att -> att.libraryUploadId ?: att.threadScopedAttachmentId ?: att.name } ==
                msg.attachments.map { att -> att.libraryUploadId ?: att.threadScopedAttachmentId ?: att.name }
            val withinWindow = kotlin.math.abs(msg.createdAt - prev.createdAt) <= 120_000L
            if ((prevSynthetic != currSynthetic) && (sameRun || (sameText && sameAttachments && withinWindow))) {
                // Keep the richer / persisted server version
                if (prevSynthetic && !currSynthetic) {
                    result[result.lastIndex] = msg.copy(
                        structuredResponse = msg.structuredResponse ?: prev.structuredResponse,
                        completedSteps = msg.completedSteps.ifEmpty { prev.completedSteps },
                        elapsedSeconds = msg.elapsedSeconds ?: prev.elapsedSeconds,
                        attachments = msg.attachments.ifEmpty { prev.attachments }
                    )
                }
                continue
            }
        }
        result.add(msg)
    }
    return result
}

/**
 * Full-Screen History Page sliding in from the right.
 */
@Composable
private fun AgentHistoryPage(
    threads: List<AgentConversationThread>,
    hasMoreThreads: Boolean = false,
    isLoadingMoreThreads: Boolean = false,
    onLoadMoreThreads: (() -> Unit)? = null,
    onBackClick: () -> Unit,
    onSelectThread: (String) -> Unit
) {
    BackHandler(onBack = onBackClick)

    val (todayThreads, earlierThreads) = remember(threads) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfTodayMillis = cal.timeInMillis
        threads.partition { it.updatedAt >= startOfTodayMillis }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AgentColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .testTag("agent_history_page")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AgentColors.Surface1)
                    .testTag("agent_history_back_button")
                    .clickable(onClick = onBackClick),
                contentAlignment = Alignment.Center
            ) {
                AgentStrokeGlyph(
                    type = AgentGlyphType.BACK,
                    modifier = Modifier.size(20.dp),
                    color = AgentColors.Text
                )
            }
            Text(
                text = "History",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = AgentColors.Text
            )
        }

        if (threads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No conversations yet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AgentColors.Text
                    )
                    Text(
                        text = "Your DexCalc AI threads will appear here.",
                        fontSize = 14.sp,
                        color = AgentColors.Muted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (todayThreads.isNotEmpty()) {
                    item(key = "header_today") {
                        Text(
                            text = "Today",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AgentColors.Muted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(todayThreads, key = { "today_${it.conversationId}" }) { thread ->
                        AgentHistoryRowCard(
                            thread = thread,
                            onClick = { onSelectThread(thread.conversationId) }
                        )
                    }
                }

                if (earlierThreads.isNotEmpty()) {
                    item(key = "header_earlier") {
                        Text(
                            text = "Earlier",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AgentColors.Muted,
                            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
                        )
                    }
                    items(earlierThreads, key = { "earlier_${it.conversationId}" }) { thread ->
                        AgentHistoryRowCard(
                            thread = thread,
                            onClick = { onSelectThread(thread.conversationId) }
                        )
                    }
                }

                if (hasMoreThreads && onLoadMoreThreads != null) {
                    item(key = "load_more_account_threads") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AgentColors.Surface1)
                                    .clickable(enabled = !isLoadingMoreThreads) {
                                        onLoadMoreThreads()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                                    .testTag("agent_history_load_more_button")
                            ) {
                                Text(
                                    text = if (isLoadingMoreThreads) "Loading older conversations..." else "Load more conversations",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AgentColors.Text
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentHistoryRowCard(
    thread: AgentConversationThread,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(AgentColors.Surface1)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = thread.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = AgentColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = thread.subtitle,
            fontSize = 13.sp,
            color = AgentColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Full-screen Jetpack Compose screen hosting the DexCalc AI Agent experience.
 * Implements `DEXCALC_AI_AGENT_SCREEN_IMPLEMENTATION_SPEC.md`, `DEXCALC_AGENT_RESPONSE_BLOCKS_V1.md`,
 * and `DEXCALC_ANDROID_BACKEND_CONTRACT_V1.md`.
 */
@Composable
fun DexCalcAgentScreen(
    state: AgentCoordinatorState,
    sessionState: AgentAuthSessionState,
    backendHealth: AgentHealthResponse?,
    currentRoute: String?,
    onBackClick: () -> Unit,
    onSendPrompt: (String, List<AgentAttachment>) -> Unit,
    onRetry: () -> Unit,
    onCancelRun: () -> Unit,
    onStartNewConversation: () -> Unit,
    onSelectConversationThread: (String) -> Unit = {},
    onApproveRequest: (approvalId: String, approved: Boolean) -> Unit,
    onExecuteToolRequest: (AgentToolRequest) -> Unit,
    onNavigateTo: (String) -> Unit,
    onSignInWithSupabase: (email: String, password: String, onDone: (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit) -> Unit = { _, _, _ -> },
    onSignUpWithSupabase: (email: String, password: String, onDone: (Result<AgentAuthSessionState.AuthenticatedUser>) -> Unit) -> Unit = { _, _, _ -> },
    onSignOutSession: () -> Unit = {},
    onSetSessionToken: (accessToken: String) -> Unit = {},
    onExecuteToolRequestWithResult: ((AgentToolRequest, (AgentToolResult) -> Unit) -> Unit)? = null,
    onUpdateDraftPrompt: ((String) -> Unit)? = null,
    onAddDraftAttachment: ((AgentAttachment) -> Unit)? = null,
    onRemoveDraftAttachment: ((String) -> Unit)? = null,
    onRetryDraftAttachmentUpload: ((AgentAttachment) -> Unit)? = null,
    onLoadOlderMessages: (() -> Unit)? = null,
    onRefreshAccountThreads: (() -> Unit)? = null,
    onLoadMoreAccountThreads: (() -> Unit)? = null,
    userName: String? = null,
    forceDarkTheme: Boolean? = null,
    speechDriverOverride: InlineSpeechSessionDriver? = null,
    hasRecordAudioPermissionOverride: Boolean? = null,
    artifactRepository: AgentRepository? = null,
    onLoadLibrary: ((kind: String, query: String, reset: Boolean) -> Unit)? = null,
    onLoadMoreLibrary: (() -> Unit)? = null,
    onToggleLibrarySelection: ((String) -> Unit)? = null,
    onClearLibrarySelection: (() -> Unit)? = null,
    onAddSelectedLibraryItemsToDraft: (() -> List<AgentAttachment>)? = null,
    onResolveFreshLibraryUpload: (suspend (String) -> AgentLibraryUploadItem?)? = null,
    onDownloadAttachmentForPreview: (suspend (AgentAttachment) -> com.example.agent.network.AgentApiResult<com.example.agent.repository.ResolvedArtifactDownload>)? = null,
    onSubmitMessageFeedback: ((AgentMessage, String?, (Result<String?>) -> Unit) -> Unit)? = null,
    onRegenerateMessage: ((AgentMessage) -> Unit)? = null,
    ttsDriverOverride: AgentReadAloudDriver? = null,
    animationsDisabledOverride: Boolean? = null,
    onFetchDocumentReferenceOverride: (suspend (AgentDocumentReferenceData) -> AgentDocumentReferenceFetchResult)? = null,
    onSearchThreads: (suspend (String) -> List<AgentConversationThread>)? = null,
    onSearchArchivedThreads: (suspend (String) -> List<AgentConversationThread>)? = null,
    onOpenArchivedView: (() -> Unit)? = null,
    onLoadMoreArchivedThreads: (() -> Unit)? = null,
    onOpenProjectsView: (() -> Unit)? = null,
    onOpenProjectDetailView: ((projectId: String) -> Unit)? = null,
    onLoadMoreProjectThreads: ((projectId: String) -> Unit)? = null,
    onRenameThread: ((threadId: String, newTitle: String) -> Unit)? = null,
    onPinThread: ((threadId: String, onResult: (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit) -> Unit)? = null,
    onUnpinThread: ((threadId: String, onResult: (Result<com.example.agent.model.AgentThreadMutationResult?>) -> Unit) -> Unit)? = null,
    onArchiveThreads: ((threadIds: List<String>, onResult: (Result<Int>) -> Unit) -> Unit)? = null,
    onUnarchiveThreads: ((threadIds: List<String>, onResult: (Result<Int>) -> Unit) -> Unit)? = null,
    onMoveThreadsToProject: ((threadIds: List<String>, projectId: String?, onResult: (Result<Unit>) -> Unit) -> Unit)? = null,
    onCreateProject: ((name: String, threadIds: List<String>, onResult: (Result<com.example.agent.model.AgentProject>) -> Unit) -> Unit)? = null,
    onBuildShareText: (suspend (threadId: String) -> String?)? = null,
    onDeleteThread: ((threadId: String) -> Unit)? = null,
    onDeleteThreads: ((threadIds: Set<String>) -> Unit)? = null,
    onDeleteThreadsWithResult: ((threadIds: Set<String>, onResult: (Result<Set<String>>) -> Unit) -> Unit)? = null,
    onRenameArtifact: ((artifactId: String, newTitle: String) -> Unit)? = null,
    onDeleteArtifact: ((artifactId: String) -> Unit)? = null,
    onAskAiToChangeArtifact: ((AgentDocumentReferenceData) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val uiScope = rememberCoroutineScope()
    val dexColors = LocalDexColors.current
    val isDarkTheme = forceDarkTheme ?: dexColors.isDark
    val palette = if (isDarkTheme) DarkAgentPalette else LightAgentPalette
    AgentColors.activePalette = palette

    // Configure status bar & navigation bar icon contrast on entry, and restore previous config on exit
    DisposableEffect(view, isDarkTheme) {
        val window = context.findActivity()?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        val prevLightStatus = controller?.isAppearanceLightStatusBars
        val prevLightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = !isDarkTheme
        controller?.isAppearanceLightNavigationBars = !isDarkTheme
        onDispose {
            if (prevLightStatus != null) {
                controller.isAppearanceLightStatusBars = prevLightStatus
            }
            if (prevLightNav != null) {
                controller.isAppearanceLightNavigationBars = prevLightNav
            }
        }
    }

    var promptFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = state.draftPromptText,
                selection = TextRange(state.draftPromptText.length)
            )
        )
    }
    // A saved draft is restored after the screen first appears (app reopened, phone restarted, chat re-entered).
    // Typing already pushes every edit into the state, so a difference here means the text was restored from disk.
    LaunchedEffect(state.draftPromptText) {
        val restored = state.draftPromptText
        if (restored.isNotEmpty() && restored != promptFieldValue.text) {
            promptFieldValue = TextFieldValue(text = restored, selection = TextRange(restored.length))
        }
    }
    var localAttachments by remember { mutableStateOf(state.draftAttachments) }
    val selectedAttachments = if (onAddDraftAttachment != null || state.draftAttachments.isNotEmpty()) {
        state.draftAttachments
    } else {
        localAttachments
    }

    val composerFocusRequester = remember { FocusRequester() }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showLibraryPage by remember { mutableStateOf(false) }
    var showHistoryPage by remember { mutableStateOf(false) }
    var showDiscardActiveRunDialog by remember { mutableStateOf(false) }
    var activeWebsitePreview by remember { mutableStateOf<AgentWebsiteBlockData?>(null) }
    var activeDocumentReferencePreview by remember { mutableStateOf<AgentDocumentReferenceData?>(null) }
    var activeArtifactViewerTarget by remember { mutableStateOf<AgentArtifactViewerTarget?>(null) }
    var activeImagePreview by remember { mutableStateOf<AgentAttachment?>(null) }
    var pendingCameraCaptureFile by remember { mutableStateOf<File?>(null) }
    var localFeedbackOverrides by remember(state.conversationId) { mutableStateOf<Map<String, String?>>(emptyMap()) }
    val expandedUserMessageIds = remember(state.conversationId) { mutableStateMapOf<String, Boolean>() }
    var activeUserMenuMessageId by remember(state.conversationId) { mutableStateOf<String?>(null) }
    var isMessageSelectionMode by remember(state.conversationId) { mutableStateOf(false) }
    var selectedMessageIds by remember(state.conversationId) { mutableStateOf<Set<String>>(emptySet()) }
    var askDexContextExcerpt by remember(state.conversationId) { mutableStateOf<String?>(null) }
    var clipboardFeedbackToastText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(clipboardFeedbackToastText) {
        if (clipboardFeedbackToastText != null) {
            kotlinx.coroutines.delay(1800L)
            clipboardFeedbackToastText = null
        }
    }

    val showClipboardFeedback: (String) -> Unit = { feedbackText ->
        clipboardFeedbackToastText = feedbackText
        runCatching {
            Toast.makeText(context, feedbackText, Toast.LENGTH_SHORT).show()
        }
    }

    val ttsController = rememberAgentTtsController(driverOverride = ttsDriverOverride)

    val isRunActive = !state.status.isTerminal && state.status != AgentRunStatus.IDLE

    LaunchedEffect(isRunActive) {
        if (isRunActive) {
            ttsController.stop()
        }
    }

    // Inline Speech Recognition Engine (in-app Android SpeechRecognizer — never external Google popup)
    val speechDriver = remember(speechDriverOverride, context) {
        speechDriverOverride ?: AndroidSpeechRecognizerDriver(context)
    }
    val voiceController = remember(speechDriver) {
        InlineVoiceSessionController(driver = speechDriver)
    }
    val voiceState = voiceController.uiState

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.destroy()
        }
    }

    // Preserve any captured transcript into the editable text field if recognition ends with an error
    LaunchedEffect(voiceState.mode, voiceState.errorMessage) {
        if (!voiceState.isListening &&
            !voiceState.errorMessage.isNullOrBlank() &&
            voiceState.preSessionText != promptFieldValue.text
        ) {
            promptFieldValue = TextFieldValue(
                text = voiceState.preSessionText,
                selection = TextRange(voiceState.preSessionText.length)
            )
            onUpdateDraftPrompt?.invoke(voiceState.preSessionText)
        }
    }

    var isSubmissionLocked by remember { mutableStateOf(false) }

    LaunchedEffect(isSubmissionLocked, isRunActive) {
        if (isSubmissionLocked) {
            kotlinx.coroutines.delay(250L)
            isSubmissionLocked = false
            voiceController.markSendSettled(hasRemainingDraft = promptFieldValue.text.isNotBlank())
        }
    }

    // Helper to populate composer draft text without auto-submitting (used by preset prompts, Edit message, & Ask Dex Agent)
    val populateComposerDraft: (String) -> Unit = { suggestedPrompt ->
        if (voiceController.uiState.isListening) {
            voiceController.cancelRecording()
        }
        isSubmissionLocked = false
        promptFieldValue = TextFieldValue(
            text = suggestedPrompt,
            selection = TextRange(suggestedPrompt.length)
        )
        voiceController.onManualDraftEdited(suggestedPrompt)
        onUpdateDraftPrompt?.invoke(suggestedPrompt)
        runCatching { composerFocusRequester.requestFocus() }
    }

    val handleAskDexWithSelection: (String) -> Unit = { selectedText ->
        val cleaned = selectedText.trim()
        if (cleaned.isNotBlank()) {
            askDexContextExcerpt = cleaned
            val quotedPrefix = "> \"$cleaned\"\n\n"
            val existing = promptFieldValue.text.trim()
            val nextDraft = if (existing.isBlank() || existing.startsWith("> \"")) {
                quotedPrefix
            } else {
                "$quotedPrefix$existing"
            }
            populateComposerDraft(nextDraft)
        }
    }

    val addAttachmentToDraft: (AgentAttachment) -> Unit = { att ->
        if (onAddDraftAttachment != null) {
            onAddDraftAttachment(att)
        } else {
            if (localAttachments.size < 8 && localAttachments.none { it.id == att.id }) {
                localAttachments = localAttachments + att
            }
        }
    }

    val removeAttachmentFromDraft: (String) -> Unit = { attId ->
        if (onRemoveDraftAttachment != null) {
            onRemoveDraftAttachment(attId)
        } else {
            localAttachments = localAttachments.filterNot { it.id == attId }
        }
    }

    val handleOpenDocumentPreview: (AgentAttachment) -> Unit = { att ->
        uiScope.launch {
            val localFile = att.localTempFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            val localBytes = withContext(Dispatchers.IO) {
                when {
                    localFile != null -> runCatching { localFile.readBytes() }.getOrNull()
                    !att.uriString.isNullOrBlank() && att.uriString.startsWith("content://") -> {
                        runCatching {
                            context.contentResolver.openInputStream(Uri.parse(att.uriString))?.use { it.readBytes() }
                        }.getOrNull()
                    }
                    else -> null
                }
            }
            if (localBytes != null && localBytes.isNotEmpty()) {
                val opened = AgentAttachmentMediaHelper.openDocumentWithSystemViewer(
                    context = context,
                    bytes = localBytes,
                    fileName = att.name,
                    mimeType = att.mimeType
                )
                if (opened.isFailure) {
                    Toast.makeText(context, "No app available to open ${att.name}.", Toast.LENGTH_SHORT).show()
                }
            } else if (onDownloadAttachmentForPreview != null) {
                when (val downloaded = onDownloadAttachmentForPreview(att)) {
                    is com.example.agent.network.AgentApiResult.Success -> {
                        val opened = AgentAttachmentMediaHelper.openDocumentWithSystemViewer(
                            context = context,
                            bytes = downloaded.data.bytes,
                            fileName = downloaded.data.fileName,
                            mimeType = downloaded.data.mimeType
                        )
                        if (opened.isFailure) {
                            Toast.makeText(context, "No app available to open ${att.name}.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    is com.example.agent.network.AgentApiResult.HttpError -> {
                        Toast.makeText(
                            context,
                            downloaded.message.ifBlank { "Couldn't open document. Tap again to retry." },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    is com.example.agent.network.AgentApiResult.NetworkError -> {
                        Toast.makeText(
                            context,
                            downloaded.message.ifBlank { "Couldn't open document. Tap again to retry." },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    is com.example.agent.network.AgentApiResult.UnauthorizedSessionExpired -> {
                        Toast.makeText(
                            context,
                            downloaded.message.ifBlank { "Sign in to view this document." },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } else {
                Toast.makeText(context, "Document preview unavailable.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val handlePreviewAttachment: (AgentAttachment) -> Unit = { att ->
        if (att.isImage) {
            activeImagePreview = att
        } else {
            handleOpenDocumentPreview(att)
        }
    }

    BackHandler {
        when {
            voiceController.uiState.isListening -> {
                val preserved = voiceController.stopRecordingAndPreserve()
                promptFieldValue = TextFieldValue(
                    text = preserved,
                    selection = TextRange(preserved.length)
                )
                onUpdateDraftPrompt?.invoke(preserved)
            }
            isMessageSelectionMode -> {
                isMessageSelectionMode = false
                selectedMessageIds = emptySet()
            }
            activeUserMenuMessageId != null -> {
                activeUserMenuMessageId = null
            }
            showLibraryPage -> {
                onClearLibrarySelection?.invoke()
                showLibraryPage = false
            }
            showHistoryPage -> showHistoryPage = false
            showAttachMenu -> showAttachMenu = false
            else -> onBackClick()
        }
    }

    // Real Android Multi-Photo Picker (Zero-permission per Play Policy, up to 8 images)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            val att = resolveUriAttachment(context, uri, kind = "photo", fallbackName = "Photo.jpg")
            addAttachmentToDraft(att)
        }
    }

    // Real Android Camera Capture (Full-resolution TakePicture via FileProvider + fallback)
    val cameraTakePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val capturedFile = pendingCameraCaptureFile
        pendingCameraCaptureFile = null
        if (success && capturedFile != null && capturedFile.exists() && capturedFile.length() > 0L) {
            val att = AgentAttachment(
                name = capturedFile.name,
                mimeType = "image/jpeg",
                sizeBytes = capturedFile.length(),
                uriString = capturedFile.toURI().toString(),
                kind = "camera",
                uploadStatus = AgentAttachmentUploadStatus.SELECTED.wireValue,
                uploadProgress = 0f,
                localTempFilePath = capturedFile.absolutePath
            )
            addAttachmentToDraft(att)
        } else {
            runCatching { capturedFile?.delete() }
        }
    }

    val cameraPreviewFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            val file = runCatching {
                val uploadDir = File(context.cacheDir, "agent_uploads").apply { mkdirs() }
                val f = File(uploadDir, "Camera_${System.currentTimeMillis()}.jpg")
                FileOutputStream(f).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                f
            }.getOrNull()
            val att = AgentAttachment(
                name = file?.name ?: "Camera_photo.jpg",
                mimeType = "image/jpeg",
                sizeBytes = file?.length(),
                uriString = file?.toURI()?.toString(),
                kind = "camera",
                uploadStatus = AgentAttachmentUploadStatus.SELECTED.wireValue,
                uploadProgress = 0f,
                localTempFilePath = file?.absolutePath
            )
            addAttachmentToDraft(att)
        }
    }

    // Real Android Multi-Document Picker (Storage Access Framework)
    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            val att = resolveUriAttachment(
                context = context,
                uri = uri,
                kind = "file",
                fallbackName = "Document",
                takePersistablePermission = true
            )
            addAttachmentToDraft(att)
        }
    }

    // Runtime RECORD_AUDIO permission request for in-app SpeechRecognizer
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showAttachMenu = false
            voiceController.startRecording(promptFieldValue.text)
        } else {
            voiceController.showPermissionDeniedError()
        }
    }

    val startInlineVoiceRecording: () -> Unit = {
        if (!isRunActive) {
            showAttachMenu = false
            isSubmissionLocked = false
            val hasPermission = hasRecordAudioPermissionOverride ?: (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            )
            if (hasPermission) {
                voiceController.startRecording(promptFieldValue.text)
            } else {
                runCatching {
                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }.onFailure {
                    voiceController.showPermissionDeniedError()
                }
            }
        }
    }

    val stopInlineVoiceRecording: () -> Unit = {
        val preserved = voiceController.stopRecordingAndPreserve()
        promptFieldValue = TextFieldValue(
            text = preserved,
            selection = TextRange(preserved.length)
        )
        onUpdateDraftPrompt?.invoke(preserved)
    }

    val cancelInlineVoiceRecording: () -> Unit = {
        val restored = voiceController.cancelRecording()
        promptFieldValue = TextFieldValue(
            text = restored,
            selection = TextRange(restored.length)
        )
        onUpdateDraftPrompt?.invoke(restored)
    }

    val submitCurrentInput: () -> Unit = {
        if (!isRunActive && !isSubmissionLocked) {
            val hasFailedAttachment = selectedAttachments.any {
                it.parsedUploadStatus == AgentAttachmentUploadStatus.FAILED
            }
            val hasUploadingAttachment = selectedAttachments.any {
                it.parsedUploadStatus in listOf(
                    AgentAttachmentUploadStatus.PREPARING,
                    AgentAttachmentUploadStatus.UPLOAD_URL_READY,
                    AgentAttachmentUploadStatus.UPLOADING,
                    AgentAttachmentUploadStatus.COMPLETING
                )
            }
            if (hasFailedAttachment || hasUploadingAttachment) {
                // Keep prompt draft and attachments intact while alerting coordinator/UI
                if (hasFailedAttachment) {
                    onSendPrompt(promptFieldValue.text, selectedAttachments)
                }
            } else {
                val textToSend = voiceController.finalizeForSend(promptFieldValue.text)
                if (textToSend.isNotEmpty() || selectedAttachments.isNotEmpty()) {
                    isSubmissionLocked = true
                    val attachmentsSnapshot = selectedAttachments
                    showAttachMenu = false
                    askDexContextExcerpt = null
                    promptFieldValue = TextFieldValue("")
                    onUpdateDraftPrompt?.invoke("")
                    localAttachments = emptyList()
                    onSendPrompt(textToSend, attachmentsSnapshot)
                } else {
                    voiceController.markSendSettled(hasRemainingDraft = false)
                }
            }
        }
    }

    val isEmptyState = state.messages.isEmpty() &&
        state.structuredResponse == null &&
        state.status == AgentRunStatus.IDLE &&
        state.errorMessage == null

    // Reopening a chat: shimmer cards while it loads, and a clear retry card (never a blank screen) if it could not load.
    var sawHistorySync by remember(state.conversationId) { mutableStateOf(false) }
    LaunchedEffect(state.isSyncingHistory, state.conversationId) {
        if (state.isSyncingHistory && state.messages.isEmpty()) sawHistorySync = true
    }
    val showChatSkeleton = isEmptyState && state.isSyncingHistory
    val showChatLoadFailed = isEmptyState && !state.isSyncingHistory && sawHistorySync && !state.conversationId.isNullOrBlank()
    var showChatMenu by remember(state.conversationId) { mutableStateOf(false) }

    val density = LocalDensity.current
    var conversationViewportHeightPx by remember { mutableIntStateOf(0) }

    val listState = rememberLazyListState()
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) {
                true
            } else {
                val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
                if (lastVisible.index < total - 2) {
                    false
                } else if (lastVisible.index == total - 1) {
                    (lastVisible.offset + lastVisible.size) <= (info.viewportEndOffset + 72)
                } else {
                    true
                }
            }
        }
    }
    val showJumpToLatest by remember(isEmptyState) {
        derivedStateOf {
            if (isEmptyState) return@derivedStateOf false
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) return@derivedStateOf false
            val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            val isAwayFromLastItem = lastVisible.index < total - 1
            val isClippedBelowViewport = lastVisible.index == total - 1 &&
                (lastVisible.offset + lastVisible.size) > (info.viewportEndOffset + 48)
            isAwayFromLastItem || isClippedBelowViewport
        }
    }

    val isNearTop by remember {
        derivedStateOf {
            val firstIdx = listState.firstVisibleItemIndex
            firstIdx <= 1 && listState.layoutInfo.totalItemsCount > 0
        }
    }

    // Trigger older-page pagination when scrolling near top of a paginated conversation
    LaunchedEffect(isNearTop, state.hasMoreHistory, state.isLoadingOlderMessages, state.conversationId) {
        if (isNearTop && state.hasMoreHistory && !state.isLoadingOlderMessages) {
            onLoadOlderMessages?.invoke()
        }
    }

    // Track first & last message IDs to distinguish prepended older history from newly appended messages
    var previousFirstMessageId by remember(state.conversationId) { mutableStateOf<String?>(null) }
    var previousLastMessageId by remember(state.conversationId) { mutableStateOf<String?>(null) }
    var previousMessageCount by remember(state.conversationId) { mutableIntStateOf(0) }

    LaunchedEffect(state.messages.size, state.messages.firstOrNull()?.id, state.messages.lastOrNull()?.id) {
        val currentFirstId = state.messages.firstOrNull()?.id
        val currentLastId = state.messages.lastOrNull()?.id
        val deltaCount = state.messages.size - previousMessageCount

        val wasPrependedOlderHistory = previousFirstMessageId != null &&
            currentFirstId != null &&
            currentFirstId != previousFirstMessageId &&
            currentLastId == previousLastMessageId &&
            deltaCount > 0

        if (wasPrependedOlderHistory) {
            // Preserve visible scroll anchor when older messages are prepended — never jump to bottom
            runCatching {
                val targetIndex = (listState.firstVisibleItemIndex + deltaCount).coerceAtLeast(0)
                listState.scrollToItem(targetIndex, listState.firstVisibleItemScrollOffset)
            }
        } else {
            val lastRole = state.messages.lastOrNull()?.role
            if (!isEmptyState && (lastRole == "user" || isNearBottom)) {
                runCatching {
                    val total = listState.layoutInfo.totalItemsCount
                    if (total > 0) {
                        listState.animateScrollToItem(total - 1)
                    }
                }
            }
        }

        previousFirstMessageId = currentFirstId
        previousLastMessageId = currentLastId
        previousMessageCount = state.messages.size
    }

    LaunchedEffect(state.status, state.events.size, conversationViewportHeightPx) {
        if (!isEmptyState && (isNearBottom || isRunActive)) {
            runCatching {
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0) {
                    if (isRunActive) {
                        listState.scrollToItem(total - 1, scrollOffset = Int.MAX_VALUE / 4)
                    } else {
                        listState.animateScrollToItem(total - 1)
                    }
                }
            }
        }
    }

    val imeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && !isEmptyState && isNearBottom) {
            runCatching {
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0) {
                    listState.animateScrollToItem(total - 1)
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalAgentPalette provides palette,
        LocalAgentAskDexWithSelection provides handleAskDexWithSelection,
        LocalAgentClipboardFeedback provides showClipboardFeedback
    ) {
        var composerOverlayHeightDp by remember { mutableStateOf(88.dp) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AgentColors.Background)
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .testTag("dexcalc_agent_screen")
        ) {
            // Main Conversation / Empty-State Area (full-bleed so text scrolls under both top bar & bottom composer fade)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        if (size.height > 0) {
                            conversationViewportHeightPx = size.height
                        }
                    }
            ) {
                if (showChatSkeleton || showChatLoadFailed) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                            .padding(top = 84.dp, bottom = composerOverlayHeightDp + 12.dp)
                    ) {
                        if (showChatSkeleton) {
                            AgentChatSkeleton()
                        } else {
                            AgentChatLoadFailed(onRetry = { state.conversationId?.let(onSelectConversationThread) })
                        }
                    }
                } else if (isEmptyState) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp)
                            .padding(top = 68.dp, bottom = composerOverlayHeightDp + 12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AgentHomeEmptyState(
                            userName = userName,
                            onPickPrompt = { populateComposerDraft(it) }
                        )
                    }
                    } else {
                        val visibleMessages = remember(state.messages) {
                            deduplicateVisibleChatMessages(state.messages)
                        }
                        val newestVisibleMessage = visibleMessages.lastOrNull()
                        val hasActiveRunAssistantInMessages = !state.activeRunId.isNullOrBlank() &&
                            visibleMessages.any { it.role == "assistant" && it.runId == state.activeRunId }
                        val lastVisibleMessageIsAssistant = newestVisibleMessage?.role == "assistant"

                        // While a response is actively loading/generating, reserve bottom scroll clearance
                        // (~46% of the visible viewport height) so the active response / loading area is
                        // positioned around the vertical middle of the screen rather than pinned to the bottom edge.
                        val activeLoadingMiddleBottomPaddingDp = if (isRunActive) {
                            val dynamicMiddleDp = with(density) {
                                (conversationViewportHeightPx * 0.46f).toInt().toDp()
                            }
                            if (conversationViewportHeightPx > 0) {
                                dynamicMiddleDp.coerceIn(280.dp, 420.dp)
                            } else {
                                320.dp
                            }
                        } else {
                            0.dp
                        }

                        // Active Conversation Thread Scroll Area (scrolls under top bar & bottom fading composer backdrop)
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp)
                                .testTag("agent_conversation_list"),
                            contentPadding = PaddingValues(
                                top = 80.dp,
                                bottom = composerOverlayHeightDp + 16.dp + activeLoadingMiddleBottomPaddingDp
                            ),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                    items(visibleMessages, key = { it.stableUiKey }) { msg ->
                        if (msg.role == "user") {
                            AgentUserMessageBubble(
                                message = msg,
                                isExpanded = expandedUserMessageIds[msg.id] == true,
                                onToggleExpand = {
                                    expandedUserMessageIds[msg.id] = !(expandedUserMessageIds[msg.id] == true)
                                },
                                onPreviewImage = { img -> activeImagePreview = img },
                                onPreviewDocument = handleOpenDocumentPreview,
                                onResolveFreshUpload = onResolveFreshLibraryUpload,
                                isSelectionMode = isMessageSelectionMode,
                                isSelected = msg.id in selectedMessageIds,
                                isContextMenuOpen = activeUserMenuMessageId == msg.id,
                                onOpenContextMenu = {
                                    activeUserMenuMessageId = msg.id
                                },
                                onDismissContextMenu = {
                                    if (activeUserMenuMessageId == msg.id) {
                                        activeUserMenuMessageId = null
                                    }
                                },
                                onCopyMessage = { copiedText ->
                                    if (copiedText.isNotBlank()) {
                                        showClipboardFeedback("Copied to clipboard")
                                    }
                                },
                                onEditMessage = { exactMessageText ->
                                    populateComposerDraft(exactMessageText)
                                },
                                onSelectMessage = {
                                    activeUserMenuMessageId = null
                                    isMessageSelectionMode = true
                                    selectedMessageIds = selectedMessageIds + msg.id
                                },
                                onToggleSelection = {
                                    val next = if (msg.id in selectedMessageIds) {
                                        selectedMessageIds - msg.id
                                    } else {
                                        selectedMessageIds + msg.id
                                    }
                                    selectedMessageIds = next
                                    if (next.isEmpty()) {
                                        isMessageSelectionMode = false
                                    }
                                }
                            )
                        } else if (msg.role == "assistant") {
                            val effectiveMessage = if (localFeedbackOverrides.containsKey(msg.id)) {
                                msg.copy(feedbackRating = localFeedbackOverrides[msg.id])
                            } else {
                                msg
                            }
                            val shouldAnimateReply = msg.id in state.newlyCompletedAssistantMessageIds
                            val handleRevealTick: () -> Unit = {
                                if (isNearBottom && !isRunActive) {
                                    uiScope.launch {
                                        runCatching {
                                            val total = listState.layoutInfo.totalItemsCount
                                            if (total > 0) {
                                                listState.scrollToItem(total - 1, scrollOffset = Int.MAX_VALUE / 2)
                                            }
                                        }
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (msg.completedSteps.isNotEmpty() || msg.elapsedSeconds != null) {
                                    AgentProgressTimeline(
                                        events = emptyList(),
                                        status = AgentRunStatus.COMPLETED,
                                        elapsedSeconds = msg.elapsedSeconds,
                                        completedStepsOverride = msg.completedSteps,
                                        summaryKey = msg.id
                                    )
                                }

                                if (msg.structuredResponse != null) {
                                    val isLatestAssistant = visibleMessages.lastOrNull { it.role == "assistant" }?.id == msg.id
                                    AgentStructuredResponseView(
                                        response = msg.structuredResponse,
                                        pendingApprovals = if (isLatestAssistant) state.pendingApprovals else emptyList(),
                                        submittingApprovalId = state.submittingApprovalId,
                                        onNavigateTo = onNavigateTo,
                                        onExecuteToolRequest = onExecuteToolRequest,
                                        onApproveRequest = onApproveRequest,
                                        onSelectContinuationChip = { chipPrompt ->
                                            populateComposerDraft(chipPrompt)
                                        },
                                        onRetry = onRetry,
                                        onOpenSettings = { onNavigateTo(NavRoutes.SETTINGS) },
                                        onExecuteToolRequestWithResult = onExecuteToolRequestWithResult,
                                        artifactRepository = artifactRepository,
                                        threadId = state.conversationId,
                                        onOpenWebsitePreview = { website ->
                                            activeArtifactViewerTarget = AgentArtifactViewerTarget.fromWebsite(
                                                site = website,
                                                threadId = state.conversationId
                                            )
                                        },
                                        onOpenDocumentReference = { docRef ->
                                            if (onFetchDocumentReferenceOverride != null) {
                                                activeDocumentReferencePreview = docRef
                                            } else {
                                                activeArtifactViewerTarget = AgentArtifactViewerTarget.fromDocumentReference(
                                                    ref = docRef,
                                                    threadId = state.conversationId
                                                )
                                            }
                                        },
                                        onOpenArtifactViewer = { target ->
                                            activeArtifactViewerTarget = target
                                        },
                                        onFetchDocumentReferenceOverride = onFetchDocumentReferenceOverride,
                                        animateParagraphReveal = shouldAnimateReply,
                                        onRevealTick = handleRevealTick,
                                        animationsDisabledOverride = animationsDisabledOverride,
                                        revealKeyPrefix = msg.id
                                    )
                                } else if (msg.content.isNotBlank()) {
                                    AgentSelectableResponseContainer(
                                        messageId = msg.id,
                                        fallbackFullText = msg.content,
                                        onAskDexAgent = handleAskDexWithSelection,
                                        onCopiedFeedback = showClipboardFeedback
                                    ) {
                                        AgentParagraphBlock(
                                            text = msg.content,
                                            tone = "normal",
                                            blockId = msg.id,
                                            animateReveal = shouldAnimateReply,
                                            onRevealTick = handleRevealTick,
                                            animationsDisabledOverride = animationsDisabledOverride,
                                            revealKeyPrefix = msg.id
                                        )
                                    }
                                }

                                // Response actions beneath every completed assistant reply (hidden while running/regenerating).
                                // Retry icon is rendered ONLY when this item is the newest visible message in the conversation,
                                // has completed with a persisted server messageId, and is not currently regenerating.
                                val hasVisibleReplyBody = msg.structuredResponse != null || msg.content.isNotBlank()
                                val isBeingRegenerated = state.regeneratingMessageId == msg.id ||
                                    (state.regeneratingMessageId != null && state.regeneratingMessageId == msg.effectiveServerMessageId)
                                val isNewestVisibleConversationItem = newestVisibleMessage?.id == msg.id
                                val canShowRetryForMessage = msg.role == "assistant" &&
                                    isNewestVisibleConversationItem &&
                                    !isRunActive &&
                                    state.status == AgentRunStatus.COMPLETED &&
                                    effectiveMessage.hasPersistedServerMessageId &&
                                    !isBeingRegenerated
                                if (hasVisibleReplyBody && !isRunActive && !isBeingRegenerated) {
                                    AgentAssistantActionRow(
                                        message = effectiveMessage,
                                        isSpeaking = ttsController.speakingMessageId == msg.id,
                                        isFeedbackEnabled = !isRunActive && effectiveMessage.hasPersistedServerMessageId,
                                        isRegenerateEnabled = canShowRetryForMessage,
                                        showRetryButton = canShowRetryForMessage,
                                        onCopy = { replyText ->
                                            copyReplyTextToClipboard(context, replyText)
                                            showClipboardFeedback("Copied to clipboard")
                                        },
                                        onShare = { replyText ->
                                            if (replyText.isNotBlank()) {
                                                runCatching {
                                                    context.startActivity(buildReplyShareIntent(replyText))
                                                }
                                            }
                                        },
                                        onToggleReadAloud = { replyText ->
                                            ttsController.toggleSpeak(
                                                messageId = msg.id,
                                                text = replyText,
                                                onError = { err ->
                                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                        },
                                        onGoodResponse = {
                                            val nextRating = if (effectiveMessage.effectiveFeedbackRating == "up") null else "up"
                                            if (onSubmitMessageFeedback != null) {
                                                onSubmitMessageFeedback(effectiveMessage, nextRating) { res ->
                                                    if (res.isFailure) {
                                                        Toast.makeText(
                                                            context,
                                                            res.exceptionOrNull()?.message ?: "Couldn't save feedback.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            } else {
                                                localFeedbackOverrides = localFeedbackOverrides + (msg.id to nextRating)
                                            }
                                        },
                                        onBadResponse = {
                                            val nextRating = if (effectiveMessage.effectiveFeedbackRating == "down") null else "down"
                                            if (onSubmitMessageFeedback != null) {
                                                onSubmitMessageFeedback(effectiveMessage, nextRating) { res ->
                                                    if (res.isFailure) {
                                                        Toast.makeText(
                                                            context,
                                                            res.exceptionOrNull()?.message ?: "Couldn't save feedback.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            } else {
                                                localFeedbackOverrides = localFeedbackOverrides + (msg.id to nextRating)
                                            }
                                        },
                                        onRetryMessage = {
                                            ttsController.stop()
                                            if (onRegenerateMessage != null) {
                                                onRegenerateMessage(effectiveMessage)
                                            } else {
                                                onRetry()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Reopened chat: a small pulse where the newest reply will appear while the server history is being fetched.
                    if (state.isSyncingHistory && !isRunActive) {
                        item(key = "history_sync_indicator") { AgentHistorySyncIndicator() }
                    }

    // Live activity line while an agent run is actively executing (guarded against duplicate rendering)
                    if (isRunActive && state.status != AgentRunStatus.AWAITING_APPROVAL) {
                        item(key = "live_thinking_row") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("agent_live_thinking_container"),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AgentProgressTimeline(
                                    events = state.events,
                                    status = state.status,
                                    streamingAssistantText = state.streamingAssistantText,
                                    onCancelRun = onCancelRun,
                                    animationsDisabledOverride = animationsDisabledOverride
                                )
                                if (state.streamingAssistantText.isNotBlank() && !hasActiveRunAssistantInMessages) {
                                    AgentSelectableResponseContainer(
                                        messageId = "streaming_delta",
                                        fallbackFullText = state.streamingAssistantText,
                                        onAskDexAgent = handleAskDexWithSelection,
                                        onCopiedFeedback = showClipboardFeedback
                                    ) {
                                        AgentParagraphBlock(
                                            text = state.streamingAssistantText,
                                            tone = "normal",
                                            blockId = "streaming_delta"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Quiet cancelled status when the latest turn was cancelled before an answer arrived
                    if (state.status == AgentRunStatus.CANCELLED && !lastVisibleMessageIsAssistant) {
                        item(key = "cancelled_turn_status") {
                            AgentProgressTimeline(
                                events = state.events,
                                status = AgentRunStatus.CANCELLED
                            )
                        }
                    }

                    // Standalone approval / structured response when the current turn has not yet produced an assistant message
                    // While a run is still executing, its own answer does not exist yet. Any structuredResponse
                    // in state at that moment belongs to the PREVIOUS turn (restored when the thread was opened),
                    // so it must never be drawn under the new question. Approvals are still shown while active.
                    if (!lastVisibleMessageIsAssistant &&
                        !hasActiveRunAssistantInMessages &&
                        (state.pendingApprovals.isNotEmpty() ||
                            (!isRunActive && state.structuredResponse != null &&
                                state.status != AgentRunStatus.FAILED && state.status != AgentRunStatus.CANCELLED))
                    ) {
                        item(key = "standalone_structured_response") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (state.status == AgentRunStatus.COMPLETED && state.events.isNotEmpty()) {
                                    AgentProgressTimeline(
                                        events = state.events,
                                        status = state.status,
                                        elapsedSeconds = state.elapsedSeconds,
                                        summaryKey = state.activeRunId ?: "standalone"
                                    )
                                }
                                AgentStructuredResponseView(
                                    response = state.structuredResponse ?: AgentStructuredResponse(),
                                    pendingApprovals = state.pendingApprovals,
                                    submittingApprovalId = state.submittingApprovalId,
                                    onNavigateTo = onNavigateTo,
                                    onExecuteToolRequest = onExecuteToolRequest,
                                    onApproveRequest = onApproveRequest,
                                    onSelectContinuationChip = { chipPrompt ->
                                        populateComposerDraft(chipPrompt)
                                    },
                                    onRetry = onRetry,
                                    onOpenSettings = { onNavigateTo(NavRoutes.SETTINGS) },
                                    onExecuteToolRequestWithResult = onExecuteToolRequestWithResult,
                                    artifactRepository = artifactRepository,
                                    onOpenWebsitePreview = { website -> activeWebsitePreview = website },
                                    onOpenDocumentReference = { docRef -> activeDocumentReferencePreview = docRef },
                                    onFetchDocumentReferenceOverride = onFetchDocumentReferenceOverride
                                )
                            }
                        }
                    }

                    // Error State Card
                    if (!state.errorMessage.isNullOrBlank()) {
                        item(key = "error_state_card") {
                            val title = when {
                                state.isSessionExpired -> "Sign in required"
                                state.isOfflineError -> "Couldn't reach DexCalc AI"
                                state.errorCode == "RUN_IN_PROGRESS" -> "Reply in progress"
                                state.errorCode == "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST" -> "Request conflict"
                                else -> "Couldn't complete request"
                            }
                            val detail = if (state.isSessionExpired) {
                                "Sign in to your DexCalc account in Settings to run cloud AI calculations and sync."
                            } else {
                                state.errorMessage
                            }
                            AgentErrorStateCard(
                                title = title,
                                message = detail,
                                isAuthRequired = state.isSessionExpired,
                                onRetry = onRetry,
                                onOpenSettings = { onNavigateTo(NavRoutes.SETTINGS) }
                            )
                        }
                    }
                }
            }

                    // Fixed Top Bar Overlay (or Message Selection Top Bar when in selection mode)
                    val visibleUserMessages = remember(state.messages) {
                        state.messages.filter { it.role == "user" && it.isVisibleInChat }
                    }
                    if (isMessageSelectionMode) {
                        AgentMessageSelectionTopBar(
                            selectedCount = selectedMessageIds.size,
                            totalCount = visibleUserMessages.size,
                            onCopySelected = {
                                val combined = visibleUserMessages
                                    .filter { it.id in selectedMessageIds }
                                    .joinToString("\n\n") { it.content.trim() }
                                if (combined.isNotBlank()) {
                                    copyPlainTextToDeviceClipboard(context, "Selected messages", combined)
                                    showClipboardFeedback("Copied ${selectedMessageIds.size} message${if (selectedMessageIds.size == 1) "" else "s"}")
                                }
                                isMessageSelectionMode = false
                                selectedMessageIds = emptySet()
                            },
                            onShareSelected = {
                                val combined = visibleUserMessages
                                    .filter { it.id in selectedMessageIds }
                                    .joinToString("\n\n") { it.content.trim() }
                                if (combined.isNotBlank()) {
                                    runCatching {
                                        context.startActivity(buildReplyShareIntent(combined))
                                    }
                                }
                                isMessageSelectionMode = false
                                selectedMessageIds = emptySet()
                            },
                            onSelectAllToggle = {
                                val allIds = visibleUserMessages.map { it.id }.toSet()
                                selectedMessageIds = if (selectedMessageIds.size >= allIds.size) {
                                    emptySet()
                                } else {
                                    allIds
                                }
                            },
                            onExitSelectionMode = {
                                isMessageSelectionMode = false
                                selectedMessageIds = emptySet()
                            },
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            AgentColors.Background,
                                            AgentColors.Background.copy(alpha = 0.7f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(AgentColors.Surface1)
                                    .testTag("agent_close_button")
                                    .clickable(onClick = onBackClick),
                                contentAlignment = Alignment.Center
                            ) {
                                AgentStrokeGlyph(
                                    type = AgentGlyphType.BACK,
                                    modifier = Modifier.size(20.dp),
                                    color = AgentColors.Text,
                                    strokeWidthDp = 1.75.dp
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(AgentColors.Surface1)
                                        .semantics { contentDescription = "Chat history" }
                                        .testTag("agent_history_button")
                                        .clickable {
                                            showAttachMenu = false
                                            showHistoryPage = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AgentStrokeGlyph(
                                        type = AgentGlyphType.HISTORY,
                                        modifier = Modifier.size(22.dp),
                                        color = AgentColors.Text,
                                        strokeWidthDp = 1.75.dp
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(AgentColors.Surface1)
                                        .semantics { contentDescription = "New chat" }
                                        .testTag("agent_new_chat_button")
                                        .clickable {
                                            showAttachMenu = false
                                            if (voiceController.uiState.isListening) {
                                                voiceController.cancelRecording()
                                            }
                                            if (isRunActive) {
                                                showDiscardActiveRunDialog = true
                                            } else {
                                                promptFieldValue = TextFieldValue("")
                                                voiceController.onManualDraftEdited("")
                                                onUpdateDraftPrompt?.invoke("")
                                                localAttachments = emptyList()
                                                onStartNewConversation()
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AgentStrokeGlyph(
                                        type = AgentGlyphType.NEW_CHAT,
                                        modifier = Modifier.size(21.dp),
                                        color = AgentColors.Text,
                                        strokeWidthDp = 1.75.dp
                                    )
                                }

                                if (!state.conversationId.isNullOrBlank() && state.messages.isNotEmpty() && !state.isIncognito) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(AgentColors.Surface1)
                                            .semantics { contentDescription = "More options" }
                                            .testTag("agent_more_button")
                                            .clickable { showAttachMenu = false; showChatMenu = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.Icon(
                                            imageVector = androidx.compose.material.icons.Icons.Outlined.MoreHoriz,
                                            contentDescription = null,
                                            tint = AgentColors.Text,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showChatMenu && !state.conversationId.isNullOrBlank()) {
                        val menuThread = (state.pinnedConversationHistory + state.conversationHistory + state.archivedConversationHistory)
                            .firstOrNull { it.conversationId == state.conversationId }
                        AgentChatMoreMenu(
                            threadId = state.conversationId!!,
                            thread = menuThread,
                            projects = state.projects,
                            actions = AgentChatMenuActions(
                                onBuildShareText = onBuildShareText,
                                onPin = onPinThread,
                                onUnpin = onUnpinThread,
                                onRename = onRenameThread,
                                onArchive = onArchiveThreads,
                                onUnarchive = onUnarchiveThreads,
                                onMoveToProject = onMoveThreadsToProject,
                                onCreateProject = onCreateProject,
                                onDelete = onDeleteThread,
                                onLeaveChat = { onStartNewConversation() }
                            ),
                            onDismiss = { showChatMenu = false }
                        )
                    }

                    // Visual Clipboard Confirmation Pill
                    AnimatedVisibility(
                        visible = !clipboardFeedbackToastText.isNullOrBlank(),
                        enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = tween(140)),
                        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 66.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(AgentColors.Surface2)
                                .border(1.dp, AgentColors.Surface3, RoundedCornerShape(20.dp))
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                .testTag("agent_clipboard_toast"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = AgentColors.Positive,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = clipboardFeedbackToastText.orEmpty(),
                                fontFamily = AgentInterFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AgentColors.Text
                            )
                        }
                    }

                    // Floating Jump-to-Latest circular button (horizontally centered above composer & IME)
                    // Shares the exact same button component and click handler for both idle downward arrow
                    // and active AI generation 3-green-dot indicator.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showJumpToLatest || (isRunActive && !isEmptyState),
                        enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.88f, animationSpec = tween(160)),
                        exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.88f, animationSpec = tween(130)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = composerOverlayHeightDp + 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(AgentColors.Surface2.copy(alpha = 0.90f))
                                .border(1.dp, AgentColors.Surface3.copy(alpha = 0.95f), CircleShape)
                                .semantics {
                                    contentDescription = if (isRunActive) {
                                        "AI generating response — jump to latest message"
                                    } else {
                                        "Jump to latest message"
                                    }
                                }
                                .testTag("agent_jump_to_latest_button")
                                .clickable {
                                    uiScope.launch {
                                        val total = listState.layoutInfo.totalItemsCount
                                        if (total > 0) {
                                            runCatching {
                                                listState.animateScrollToItem(
                                                    index = total - 1,
                                                    scrollOffset = Int.MAX_VALUE / 2
                                                )
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRunActive) {
                                AgentGeneratingThreeDotsIndicator(
                                    dotColor = AgentColors.Positive,
                                    animationsDisabledOverride = animationsDisabledOverride
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    tint = AgentColors.Text,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Bottom Fading Backdrop + Anchored Inline Voice & Multiline Composer
                    // (More transparent at the top and more colored at the bottom so scrolling text gradually disappears under it, matching the top bar fade)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { size ->
                                with(density) {
                                    val measured = size.height.toDp()
                                    if (measured > 0.dp) {
                                        composerOverlayHeightDp = measured
                                    }
                                }
                            }
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        AgentColors.Background.copy(alpha = 0.55f),
                                        AgentColors.Background.copy(alpha = 0.85f),
                                        AgentColors.Background
                                    )
                                )
                            )
                            .padding(top = 18.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AnimatedVisibility(
                                visible = !askDexContextExcerpt.isNullOrBlank(),
                                enter = fadeIn(tween(140)) + expandVertically(tween(140)),
                                exit = fadeOut(tween(100)) + shrinkVertically(tween(100)),
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                AgentComposerAskDexContextChip(
                                    excerpt = askDexContextExcerpt.orEmpty(),
                                    onDismiss = { askDexContextExcerpt = null }
                                )
                            }

                            AgentInlineComposer(
                                promptFieldValue = promptFieldValue,
                                onPromptFieldValueChange = { newValue ->
                                    isSubmissionLocked = false
                                    promptFieldValue = newValue
                                    voiceController.onManualDraftEdited(newValue.text)
                                    onUpdateDraftPrompt?.invoke(newValue.text)
                                },
                                voiceState = voiceState,
                                selectedAttachments = selectedAttachments,
                                isRunActive = isRunActive,
                                isSendingInFlight = isSubmissionLocked,
                                composerFocusRequester = composerFocusRequester,
                                onToggleAttachMenu = { showAttachMenu = !showAttachMenu },
                                onRemoveAttachment = removeAttachmentFromDraft,
                                onRetryAttachmentUpload = onRetryDraftAttachmentUpload,
                                onStartVoiceRecording = startInlineVoiceRecording,
                                onStopVoiceRecording = stopInlineVoiceRecording,
                                onCancelVoiceRecording = cancelInlineVoiceRecording,
                                onSendClick = submitCurrentInput,
                                onCancelActiveRun = onCancelRun,
                                onDismissVoiceError = { voiceController.dismissError() },
                                onPreviewAttachment = handlePreviewAttachment,
                                onResolveFreshUpload = onResolveFreshLibraryUpload,
                                onReceiveRichImages = { candidates ->
                                    if (candidates.isEmpty()) {
                                        false
                                    } else {
                                        var insertedCount = 0
                                        var remainingSlots = (AgentRepository.MAX_ATTACHMENTS_PER_SEND - selectedAttachments.size)
                                            .coerceAtLeast(0)
                                        if (remainingSlots <= 0) {
                                            showClipboardFeedback(
                                                "You can attach up to ${AgentRepository.MAX_ATTACHMENTS_PER_SEND} files per message."
                                            )
                                            true
                                        } else {
                                            for (candidate in candidates) {
                                                if (remainingSlots <= 0) {
                                                    showClipboardFeedback(
                                                        "Attachment limit reached (${AgentRepository.MAX_ATTACHMENTS_PER_SEND} max)."
                                                    )
                                                    break
                                                }
                                                val fallbackExt = extensionForImageMimeType(candidate.mimeType) ?: "jpg"
                                                val sanitizedLabel = candidate.label
                                                    ?.trim()
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                    ?.take(32)
                                                    ?: "Screenshot_${System.currentTimeMillis()}"
                                                val fallbackName = if (sanitizedLabel.contains('.')) {
                                                    sanitizedLabel
                                                } else {
                                                    "$sanitizedLabel.$fallbackExt"
                                                }
                                                val prepared = resolveUriAttachment(
                                                    context = context,
                                                    uri = candidate.uri,
                                                    kind = "photo",
                                                    fallbackName = fallbackName,
                                                    takePersistablePermission = false
                                                )
                                                val candidateMime = candidate.mimeType
                                                    ?.substringBefore(';')
                                                    ?.trim()
                                                    ?.lowercase(Locale.US)
                                                val normalizedAttachment = if (
                                                    !candidateMime.isNullOrBlank() &&
                                                    candidateMime.startsWith("image/") &&
                                                    prepared.mimeType == "image/jpeg" &&
                                                    !candidateMime.contains("jpeg") &&
                                                    !candidateMime.contains("jpg")
                                                ) {
                                                    prepared.copy(mimeType = candidateMime)
                                                } else {
                                                    prepared
                                                }
                                                val cachedFile = normalizedAttachment.localTempFilePath?.let(::File)
                                                val hasReadableBytes = cachedFile != null &&
                                                    cachedFile.exists() &&
                                                    cachedFile.length() > 0L
                                                if (normalizedAttachment.parsedUploadStatus == AgentAttachmentUploadStatus.FAILED ||
                                                    !hasReadableBytes
                                                ) {
                                                    runCatching { cachedFile?.delete() }
                                                    val message = normalizedAttachment.errorMessage
                                                        ?.takeIf { it.isNotBlank() }
                                                        ?: "Couldn't insert image from keyboard."
                                                    showClipboardFeedback(message)
                                                } else {
                                                    showAttachMenu = false
                                                    isSubmissionLocked = false
                                                    addAttachmentToDraft(normalizedAttachment)
                                                    insertedCount++
                                                    remainingSlots--
                                                }
                                            }
                                            insertedCount > 0
                                        }
                                    }
                                },
                                onRichContentRejected = { message ->
                                    showClipboardFeedback(message)
                                },
                                modifier = Modifier
                                    .padding(horizontal = 14.dp)
                                    .padding(top = 4.dp, bottom = 8.dp)
                            )
                        }
                    }
            }

            // Plus Button -> Add to Chat Bottom Sheet (Camera / Photos / Files / From library)
            AnimatedVisibility(
                visible = showAttachMenu,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                AgentAddToChatBottomSheet(
                    onDismiss = { showAttachMenu = false },
                    onCameraClick = {
                        showAttachMenu = false
                        val captureTarget = AgentAttachmentMediaHelper.createCameraCaptureFileAndUri(context)
                        if (captureTarget != null) {
                            pendingCameraCaptureFile = captureTarget.first
                            runCatching {
                                cameraTakePictureLauncher.launch(captureTarget.second)
                            }.onFailure {
                                pendingCameraCaptureFile = null
                                runCatching {
                                    cameraPreviewFallbackLauncher.launch(null)
                                }.onFailure {
                                    Toast.makeText(context, "Camera unavailable on this device", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            runCatching {
                                cameraPreviewFallbackLauncher.launch(null)
                            }.onFailure {
                                Toast.makeText(context, "Camera unavailable on this device", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onPhotosClick = {
                        showAttachMenu = false
                        runCatching {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    },
                    onFilesClick = {
                        showAttachMenu = false
                        runCatching {
                            documentLauncher.launch(
                                AgentRepository.SUPPORTED_DOCUMENT_PICKER_MIME_TYPES
                            )
                        }
                    },
                    onFromLibraryClick = {
                        showAttachMenu = false
                        showLibraryPage = true
                        onLoadLibrary?.invoke(state.libraryState.filterKind, state.libraryState.searchQuery, true)
                    }
                )
            }

            // Full-Screen Library Page Slide-In from Right
            AnimatedVisibility(
                visible = showLibraryPage,
                enter = slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                )
            ) {
                AgentLibraryScreen(
                    libraryState = state.libraryState,
                    onBackClick = {
                        onClearLibrarySelection?.invoke()
                        showLibraryPage = false
                    },
                    onSelectFilter = { kind ->
                        onLoadLibrary?.invoke(kind, state.libraryState.searchQuery, true)
                    },
                    onSearchQueryChange = { query ->
                        onLoadLibrary?.invoke(state.libraryState.filterKind, query, true)
                    },
                    onToggleSelect = { uploadId ->
                        onToggleLibrarySelection?.invoke(uploadId)
                    },
                    onConfirmAddSelected = {
                        if (onAddSelectedLibraryItemsToDraft != null) {
                            onAddSelectedLibraryItemsToDraft.invoke()
                        } else {
                            val selected = state.libraryState.items.filter { it.effectiveUploadId in state.libraryState.selectedUploadIds }
                            selected.forEach { addAttachmentToDraft(it.toReadyDraftAttachment()) }
                        }
                        showLibraryPage = false
                    },
                    onLoadMore = {
                        onLoadMoreLibrary?.invoke()
                    },
                    onRetry = {
                        onLoadLibrary?.invoke(state.libraryState.filterKind, state.libraryState.searchQuery, true)
                    },
                    onResolveFreshUpload = onResolveFreshLibraryUpload
                )
            }

            LaunchedEffect(showHistoryPage) {
                if (showHistoryPage) {
                    onRefreshAccountThreads?.invoke()
                    onOpenProjectsView?.invoke()
                }
            }

            // Slide-Over Chats History Drawer & Expandable Panel (Spec v1.2 §3.3 & §3.4 + HTML Reference)
            AnimatedVisibility(
                visible = showHistoryPage,
                enter = slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                )
            ) {
                AgentChatsHistoryScreen(
                    onLoadArtifacts = artifactRepository?.let { repo -> suspend { loadAllArtifacts(repo) } },
                    onOpenArtifact = { item ->
                        activeArtifactViewerTarget = AgentArtifactViewerTarget(
                            artifactId = item.effectiveArtifactId,
                            title = item.effectiveTitle,
                            fileName = item.fileName,
                            mimeType = item.mimeType,
                            format = item.format ?: item.artifactType,
                            threadId = item.threadId,
                            sizeBytes = item.byteSize
                        )
                    },
                    threads = state.conversationHistory,
                    isDarkTheme = isDarkTheme,
                    pinnedThreads = state.pinnedConversationHistory,
                    archivedThreads = state.archivedConversationHistory,
                    archivedCount = state.archivedThreadsCount,
                    hasMoreArchivedThreads = state.hasMoreArchivedThreads,
                    isLoadingArchivedThreads = state.isLoadingArchivedThreads,
                    projects = state.projects,
                    projectThreadsByProjectId = state.projectThreadsByProjectId,
                    hasMoreProjectThreadsByProjectId = state.hasMoreProjectThreadsByProjectId,
                    isLoadingProjectThreads = state.isLoadingProjectThreads,
                    activeConversationId = state.conversationId,
                    pinLimit = state.pinLimit,
                    hasMoreThreads = state.hasMoreAccountThreads,
                    isLoadingMoreThreads = state.isLoadingMoreAccountThreads,
                    isRefreshingThreads = state.isRefreshingAccountThreads,
                    historyErrorMessage = state.accountThreadsErrorMessage,
                    onRetryHistory = onRefreshAccountThreads,
                    onLoadMoreThreads = onLoadMoreAccountThreads,
                    onOpenArchivedView = onOpenArchivedView,
                    onLoadMoreArchivedThreads = onLoadMoreArchivedThreads,
                    onOpenProjectsView = onOpenProjectsView,
                    onOpenProjectDetailView = onOpenProjectDetailView,
                    onLoadMoreProjectThreads = onLoadMoreProjectThreads,
                    onBackClick = { showHistoryPage = false },
                    onSelectThread = { convId ->
                        onSelectConversationThread(convId)
                        showHistoryPage = false
                    },
                    onNewChatClick = {
                        showHistoryPage = false
                        if (voiceController.uiState.isListening) {
                            voiceController.cancelRecording()
                        }
                        if (isRunActive) {
                            showDiscardActiveRunDialog = true
                        } else {
                            promptFieldValue = TextFieldValue("")
                            voiceController.onManualDraftEdited("")
                            onUpdateDraftPrompt?.invoke("")
                            localAttachments = emptyList()
                            onStartNewConversation()
                        }
                    },
                    onSearchThreads = onSearchThreads,
                    onSearchArchivedThreads = onSearchArchivedThreads,
                    onRenameThread = onRenameThread,
                    onPinThread = onPinThread,
                    onUnpinThread = onUnpinThread,
                    onArchiveThreads = onArchiveThreads,
                    onUnarchiveThreads = onUnarchiveThreads,
                    onMoveThreadsToProject = onMoveThreadsToProject,
                    onCreateProject = onCreateProject,
                    onBuildShareText = onBuildShareText,
                    onDeleteThread = onDeleteThread,
                    onDeleteThreads = onDeleteThreads,
                    onDeleteThreadsWithResult = onDeleteThreadsWithResult
                )
            }
        }
    }

    val imageToPreview = activeImagePreview
    if (imageToPreview != null) {
        AgentZoomableImageViewerDialog(
            attachment = imageToPreview,
            onDismiss = { activeImagePreview = null },
            onResolveFreshUpload = onResolveFreshLibraryUpload
        )
    }

    val artifactViewerTarget = activeArtifactViewerTarget
    if (artifactViewerTarget != null) {
        AgentFullScreenArtifactViewer(
            target = artifactViewerTarget,
            artifactRepository = artifactRepository,
            onDismiss = { activeArtifactViewerTarget = null },
            onAskAiToChange = { docRef ->
                activeArtifactViewerTarget = null
                if (onAskAiToChangeArtifact != null) {
                    onAskAiToChangeArtifact(docRef)
                } else {
                    val fileName = docRef.fileName?.takeIf { it.isNotBlank() }
                        ?: docRef.title?.takeIf { it.isNotBlank() }
                        ?: "Artifact"
                    addAttachmentToDraft(
                        AgentAttachment(
                            id = "docref_${docRef.artifactId ?: fileName.hashCode()}",
                            name = fileName,
                            mimeType = docRef.effectiveMimeType,
                            sizeBytes = docRef.sizeBytes,
                            kind = "document_reference",
                            uploadId = docRef.artifactId,
                            uploadStatus = AgentAttachmentUploadStatus.READY.wireValue,
                            uploadProgress = 1f,
                            signedUrl = docRef.downloadUrl ?: docRef.previewUrl
                        )
                    )
                }
                uiScope.launch {
                    runCatching { composerFocusRequester.requestFocus() }
                }
            },
            onRenameArtifact = onRenameArtifact,
            onDeleteArtifact = onDeleteArtifact
        )
    }

    val websiteToPreview = activeWebsitePreview
    if (websiteToPreview != null) {
        AgentWebsitePreviewSheet(
            website = websiteToPreview,
            artifactRepository = artifactRepository,
            threadId = state.conversationId,
            onDismiss = { activeWebsitePreview = null }
        )
    }

    val documentReferenceToPreview = activeDocumentReferencePreview
    if (documentReferenceToPreview != null) {
        AgentDocumentReferenceSheet(
            reference = documentReferenceToPreview,
            artifactRepository = artifactRepository,
            threadId = state.conversationId,
            customFetcher = onFetchDocumentReferenceOverride,
            onDismiss = { activeDocumentReferencePreview = null }
        )
    }

    // Confirm before discarding an active run when tapping New Chat
    if (showDiscardActiveRunDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardActiveRunDialog = false },
            containerColor = AgentColors.Surface1,
            title = {
                Text(
                    text = "Start a new chat?",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AgentColors.Text
                )
            },
            text = {
                Text(
                    text = "A request is currently running. Starting a new chat will cancel the current run.",
                    fontSize = 14.sp,
                    color = AgentColors.Muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardActiveRunDialog = false
                        onCancelRun()
                        promptFieldValue = TextFieldValue("")
                        onUpdateDraftPrompt?.invoke("")
                        localAttachments = emptyList()
                        onStartNewConversation()
                    }
                ) {
                    Text("New chat", color = AgentColors.Text, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardActiveRunDialog = false }) {
                    Text("Keep waiting", color = AgentColors.Muted)
                }
            }
        )
    }
}

@Composable
private fun AgentSuggestionRow(
    glyphType: AgentGlyphType,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AgentStrokeGlyph(
            type = glyphType,
            modifier = Modifier.size(20.dp),
            color = AgentColors.Muted,
            strokeWidthDp = 1.75.dp
        )
        Text(
            text = label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.2).sp,
            color = AgentColors.SubtleText
        )
    }
}

@Composable
private fun AgentAttachmentMenuRow(
    glyphType: AgentGlyphType,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AgentStrokeGlyph(
            type = glyphType,
            modifier = Modifier.size(20.dp),
            color = AgentColors.Text
        )
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AgentColors.Text
        )
    }
}

private fun resolveUriAttachment(
    context: Context,
    uri: Uri,
    kind: String,
    fallbackName: String,
    takePersistablePermission: Boolean = false
): AgentAttachment {
    return AgentRepository.prepareLocalAttachmentFromUri(
        context = context,
        uri = uri,
        kind = kind,
        fallbackName = fallbackName,
        takePersistablePermission = takePersistablePermission
    )
}

private fun extensionForImageMimeType(mimeType: String?): String? {
    return when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US)) {
        "image/png" -> "png"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        "image/bmp" -> "bmp"
        "image/avif" -> "avif"
        "image/tiff" -> "tiff"
        else -> null
    }
}

private fun extractMonthAndDay(startAtMillis: Long?, formattedDateTime: String): Pair<String, String> {
    if (startAtMillis != null && startAtMillis > 0L) {
        val date = Date(startAtMillis)
        val month = SimpleDateFormat("MMM", Locale.US).format(date).uppercase(Locale.US)
        val day = SimpleDateFormat("d", Locale.US).format(date)
        return month to day
    }
    val tokens = formattedDateTime.trim().split(" ", ",", "-")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val monthCandidate = tokens.firstOrNull { it.length >= 3 && it[0].isLetter() }
        ?.take(3)
        ?.uppercase(Locale.US)
        ?: "DEC"
    val dayCandidate = tokens.firstOrNull { it.all { ch -> ch.isDigit() } && it.length <= 2 }
        ?: "1"
    return monthCandidate to dayCandidate
}
