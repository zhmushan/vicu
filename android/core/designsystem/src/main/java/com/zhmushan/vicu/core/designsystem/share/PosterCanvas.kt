package com.zhmushan.vicu.core.designsystem.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin color value supporting both Android Bitmap rendering and pure-JVM AWT/headless
 * pixel regression tests.
 */
data class PosterColor(
    val red: Float,
    val green: Float,
    val blue: Float,
    val alpha: Float = 1f,
) {
    fun withAlpha(multiplier: Float): PosterColor = copy(alpha = (alpha * multiplier).coerceIn(0f, 1f))

    fun toArgbInt(): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        val r = (red.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        val g = (green.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        val b = (blue.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** WCAG relative contrast ratio against pure white (`#FFFFFF`). */
    val contrastAgainstWhite: Double
        get() {
            fun linearize(c: Float): Double {
                val srgb = c.toDouble().coerceIn(0.0, 1.0)
                return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
            }
            val luminance = 0.2126 * linearize(red) + 0.7152 * linearize(green) + 0.0722 * linearize(blue)
            return 1.05 / (luminance + 0.05)
        }

    companion object {
        val WHITE = PosterColor(1f, 1f, 1f, 1f)
        val BLACK = PosterColor(0f, 0f, 0f, 1f)
        val TRANSPARENT = PosterColor(0f, 0f, 0f, 0f)
        val BRAND = PosterColor(0x10 / 255f, 0xB9 / 255f, 0x81 / 255f, 1f)

        fun fromRgb255(r: Int, g: Int, b: Int, a: Float = 1f): PosterColor =
            PosterColor(r / 255f, g / 255f, b / 255f, a)
    }
}

data class PosterRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerX: Float get() = left + width * 0.5f
    val centerY: Float get() = top + height * 0.5f

    fun inset(dx: Float, dy: Float): PosterRect = PosterRect(
        left = left + dx,
        top = top + dy,
        width = (width - 2f * dx).coerceAtLeast(0f),
        height = (height - 2f * dy).coerceAtLeast(0f),
    )
}

data class PosterPoint(
    val x: Float,
    val y: Float,
)

enum class PosterFontWeight {
    REGULAR,
    MEDIUM,
    SEMIBOLD,
    BOLD,
    BLACK,
}

enum class PosterTextAlign {
    LEFT,
    CENTER,
    RIGHT,
}

data class PosterTextStyle(
    val sizePx: Float,
    val color: PosterColor,
    val weight: PosterFontWeight = PosterFontWeight.REGULAR,
    val align: PosterTextAlign = PosterTextAlign.LEFT,
    val monospaced: Boolean = false,
)

/**
 * Backend-agnostic 2D vector drawing surface for offscreen share posters.
 * Implemented by [AndroidBitmapPosterCanvas] on device and headless `JvmAwtPosterCanvas` in unit tests.
 */
interface PosterCanvas {
    val width: Float
    val height: Float

    fun drawLinearGradient(
        rect: PosterRect,
        colors: List<PosterColor>,
        start: PosterPoint,
        end: PosterPoint,
    )

    fun drawRadialGradient(
        center: PosterPoint,
        radius: Float,
        colors: List<PosterColor>,
        stops: List<Float>,
    )

    fun drawRoundRect(
        rect: PosterRect,
        cornerRadius: Float,
        fillColor: PosterColor?,
        strokeColor: PosterColor? = null,
        strokeWidth: Float = 0f,
    )

    fun drawCircle(
        center: PosterPoint,
        radius: Float,
        fillColor: PosterColor,
    )

    fun drawLine(
        start: PosterPoint,
        end: PosterPoint,
        color: PosterColor,
        strokeWidth: Float,
    )

    fun drawPolyline(
        points: List<PosterPoint>,
        color: PosterColor,
        strokeWidth: Float,
        closedFillColors: List<PosterColor>? = null,
        baselineY: Float = 0f,
    )

    fun drawDonutArc(
        rect: PosterRect,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        color: PosterColor,
        strokeWidth: Float,
    )

    fun drawClippedRect(
        rect: PosterRect,
        block: PosterCanvas.() -> Unit,
    )

    fun drawText(
        text: String,
        x: Float,
        y: Float,
        style: PosterTextStyle,
        maxWidth: Float? = null,
    )

    fun measureTextWidth(
        text: String,
        style: PosterTextStyle,
    ): Float
}

/**
 * Delegating [PosterCanvas] that records drawn text strings and primitive counts
 * so JVM tests can verify privacy redaction and layout completeness directly.
 */
class RecordingPosterCanvas(
    private val delegate: PosterCanvas,
) : PosterCanvas {
    val drawnTexts = mutableListOf<String>()
    var roundRectCount: Int = 0
        private set
    var polylineCount: Int = 0
        private set
    var arcCount: Int = 0
        private set

    override val width: Float get() = delegate.width
    override val height: Float get() = delegate.height

    override fun drawLinearGradient(
        rect: PosterRect,
        colors: List<PosterColor>,
        start: PosterPoint,
        end: PosterPoint,
    ) = delegate.drawLinearGradient(rect, colors, start, end)

    override fun drawRadialGradient(
        center: PosterPoint,
        radius: Float,
        colors: List<PosterColor>,
        stops: List<Float>,
    ) = delegate.drawRadialGradient(center, radius, colors, stops)

    override fun drawRoundRect(
        rect: PosterRect,
        cornerRadius: Float,
        fillColor: PosterColor?,
        strokeColor: PosterColor?,
        strokeWidth: Float,
    ) {
        roundRectCount++
        delegate.drawRoundRect(rect, cornerRadius, fillColor, strokeColor, strokeWidth)
    }

    override fun drawCircle(center: PosterPoint, radius: Float, fillColor: PosterColor) =
        delegate.drawCircle(center, radius, fillColor)

    override fun drawLine(start: PosterPoint, end: PosterPoint, color: PosterColor, strokeWidth: Float) =
        delegate.drawLine(start, end, color, strokeWidth)

    override fun drawPolyline(
        points: List<PosterPoint>,
        color: PosterColor,
        strokeWidth: Float,
        closedFillColors: List<PosterColor>?,
        baselineY: Float,
    ) {
        polylineCount++
        delegate.drawPolyline(points, color, strokeWidth, closedFillColors, baselineY)
    }

    override fun drawDonutArc(
        rect: PosterRect,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        color: PosterColor,
        strokeWidth: Float,
    ) {
        arcCount++
        delegate.drawDonutArc(rect, startAngleDeg, sweepAngleDeg, color, strokeWidth)
    }

    override fun drawClippedRect(rect: PosterRect, block: PosterCanvas.() -> Unit) {
        delegate.drawClippedRect(rect) {
            this@RecordingPosterCanvas.block()
        }
    }

    override fun drawText(
        text: String,
        x: Float,
        y: Float,
        style: PosterTextStyle,
        maxWidth: Float?,
    ) {
        drawnTexts += text
        delegate.drawText(text, x, y, style, maxWidth)
    }

    override fun measureTextWidth(text: String, style: PosterTextStyle): Float =
        delegate.measureTextWidth(text, style)
}

/**
 * Light/Dark visual theme tokens for share posters matching `ShareCardStyle` in `AssetShareSupport.swift`.
 */
data class SharePosterStyle(
    val isDark: Boolean,
    val backgroundColors: List<PosterColor>,
    val primaryText: PosterColor,
    val secondaryText: PosterColor,
    val tertiaryText: PosterColor,
    val badgeText: PosterColor,
    val badgeBackground: PosterColor,
    val pillBackground: PosterColor,
    val metricTitleText: PosterColor,
    val metricBackground: PosterColor,
    val metricBorder: PosterColor,
    val divider: PosterColor,
    val positive: PosterColor,
    val negative: PosterColor,
    val ambientGlowOpacity: Float,
    val dotGridColor: PosterColor,
    val dotGridOpacity: Float,
    val chartGrid: PosterColor,
    val chartHighlight: PosterColor,
    val chartFillOpacity: Float,
) {
    companion object {
        fun forTheme(isDark: Boolean): SharePosterStyle = if (isDark) {
            SharePosterStyle(
                isDark = true,
                backgroundColors = listOf(
                    PosterColor(0.072f, 0.076f, 0.086f),
                    PosterColor(0.024f, 0.026f, 0.032f),
                ),
                primaryText = PosterColor.WHITE,
                secondaryText = PosterColor.WHITE.withAlpha(0.76f),
                tertiaryText = PosterColor.WHITE.withAlpha(0.42f),
                badgeText = PosterColor.WHITE.withAlpha(0.76f),
                badgeBackground = PosterColor.WHITE.withAlpha(0.09f),
                pillBackground = PosterColor.WHITE.withAlpha(0.075f),
                metricTitleText = PosterColor.WHITE.withAlpha(0.48f),
                metricBackground = PosterColor.WHITE.withAlpha(0.065f),
                metricBorder = PosterColor.WHITE.withAlpha(0.085f),
                divider = PosterColor.WHITE.withAlpha(0.09f),
                positive = PosterColor.fromRgb255(0x30, 0xD1, 0x58),
                negative = PosterColor.fromRgb255(0xFF, 0x45, 0x3A),
                ambientGlowOpacity = 0.14f,
                dotGridColor = PosterColor.WHITE,
                dotGridOpacity = 0.07f,
                chartGrid = PosterColor.WHITE.withAlpha(0.055f),
                chartHighlight = PosterColor.WHITE.withAlpha(0.22f),
                chartFillOpacity = 0.18f,
            )
        } else {
            SharePosterStyle(
                isDark = false,
                backgroundColors = listOf(
                    PosterColor(0.992f, 0.993f, 0.996f),
                    PosterColor(0.957f, 0.961f, 0.969f),
                ),
                primaryText = PosterColor(0.060f, 0.065f, 0.075f),
                secondaryText = PosterColor(0.310f, 0.330f, 0.360f),
                tertiaryText = PosterColor(0.480f, 0.500f, 0.530f),
                badgeText = PosterColor(0.250f, 0.270f, 0.300f),
                badgeBackground = PosterColor.BLACK.withAlpha(0.055f),
                pillBackground = PosterColor.WHITE.withAlpha(0.76f),
                metricTitleText = PosterColor(0.450f, 0.470f, 0.505f),
                metricBackground = PosterColor.WHITE.withAlpha(0.78f),
                metricBorder = PosterColor.BLACK.withAlpha(0.065f),
                divider = PosterColor.BLACK.withAlpha(0.075f),
                positive = PosterColor.fromRgb255(0x28, 0xA7, 0x45),
                negative = PosterColor.fromRgb255(0xE0, 0x31, 0x31),
                ambientGlowOpacity = 0.085f,
                dotGridColor = PosterColor.BLACK,
                dotGridOpacity = 0.055f,
                chartGrid = PosterColor.BLACK.withAlpha(0.055f),
                chartHighlight = PosterColor.WHITE.withAlpha(0.82f),
                chartFillOpacity = 0.16f,
            )
        }
    }
}

/**
 * 5-step WCAG AA (>= 4.5:1 against white label) heatmap color palette ported 1:1 from
 * `ThemeShareHeatPalette` in `Features/Markets/ThemeShareSheet.swift`.
 */
class ThemeShareHeatPalette(
    isDark: Boolean,
) {
    val separator: PosterColor
    private val upSteps: List<PosterColor>
    private val downSteps: List<PosterColor>
    private val flat: PosterColor
    private val overflow: PosterColor

    init {
        if (isDark) {
            upSteps = listOf(
                PosterColor.fromRgb255(44, 74, 60),
                PosterColor.fromRgb255(38, 92, 62),
                PosterColor.fromRgb255(30, 108, 62),
                PosterColor.fromRgb255(20, 122, 58),
                PosterColor.fromRgb255(15, 132, 57),
            )
            downSteps = listOf(
                PosterColor.fromRgb255(92, 54, 52),
                PosterColor.fromRgb255(124, 52, 48),
                PosterColor.fromRgb255(156, 50, 44),
                PosterColor.fromRgb255(188, 48, 40),
                PosterColor.fromRgb255(217, 48, 37),
            )
            flat = PosterColor.fromRgb255(70, 73, 79)
            overflow = flat
            separator = PosterColor.BLACK.withAlpha(0.32f)
        } else {
            upSteps = listOf(
                PosterColor.fromRgb255(86, 124, 104),
                PosterColor.fromRgb255(52, 128, 84),
                PosterColor.fromRgb255(20, 124, 60),
                PosterColor.fromRgb255(10, 106, 48),
                PosterColor.fromRgb255(4, 86, 38),
            )
            downSteps = listOf(
                PosterColor.fromRgb255(158, 104, 98),
                PosterColor.fromRgb255(176, 84, 76),
                PosterColor.fromRgb255(200, 56, 46),
                PosterColor.fromRgb255(176, 38, 30),
                PosterColor.fromRgb255(146, 26, 22),
            )
            flat = PosterColor.fromRgb255(108, 113, 121)
            overflow = flat
            separator = PosterColor.WHITE.withAlpha(0.30f)
        }
    }

    fun rgb(
        changePercent: BigDecimal?,
        smallestMove: BigDecimal,
        largestMove: BigDecimal,
    ): PosterColor {
        changePercent ?: return overflow
        val rounded = changePercent.setScale(2, java.math.RoundingMode.HALF_UP)
        if (rounded.compareTo(BigDecimal.ZERO) == 0) {
            return flat
        }
        val idx = step(
            changePercent = changePercent.toDouble(),
            smallestMove = smallestMove.toDouble(),
            largestMove = largestMove.toDouble(),
        )
        return if (rounded > BigDecimal.ZERO) upSteps[idx] else downSteps[idx]
    }

    companion object {
        const val STEP_COUNT = 5
        val LABEL_COLOR: PosterColor = PosterColor.WHITE

        fun step(changePercent: Double, smallestMove: Double, largestMove: Double): Int {
            val span = largestMove - smallestMove
            if (!span.isFinite() || span <= 0.0) {
                return STEP_COUNT / 2
            }
            val position = min(max((kotlin.math.abs(changePercent) - smallestMove) / span, 0.0), 1.0)
            return min((position * STEP_COUNT).toInt(), STEP_COUNT - 1)
        }
    }
}

object PositionsSharePalette {
    val SLICE_COLORS: List<PosterColor> = listOf(
        PosterColor(0.290f, 0.435f, 0.647f),
        PosterColor(0.239f, 0.569f, 0.549f),
        PosterColor(0.831f, 0.635f, 0.298f),
        PosterColor(0.486f, 0.435f, 0.624f),
        PosterColor(0.557f, 0.588f, 0.643f),
        PosterColor(0.784f, 0.478f, 0.420f),
    )
}

/**
 * Production Android `android.graphics.Bitmap` + `android.graphics.Canvas` backend for share posters.
 */
class AndroidBitmapPosterCanvas(
    widthPx: Int,
    heightPx: Int,
) : PosterCanvas {
    val bitmap: Bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override val width: Float = widthPx.toFloat()
    override val height: Float = heightPx.toFloat()

    override fun drawLinearGradient(
        rect: PosterRect,
        colors: List<PosterColor>,
        start: PosterPoint,
        end: PosterPoint,
    ) {
        if (colors.isEmpty()) return
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            start.x,
            start.y,
            end.x,
            end.y,
            colors.map { it.toArgbInt() }.toIntArray(),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
        paint.shader = null
    }

    override fun drawRadialGradient(
        center: PosterPoint,
        radius: Float,
        colors: List<PosterColor>,
        stops: List<Float>,
    ) {
        if (colors.isEmpty() || radius <= 0f) return
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            center.x,
            center.y,
            radius,
            colors.map { it.toArgbInt() }.toIntArray(),
            stops.toFloatArray(),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(center.x, center.y, radius, paint)
        paint.shader = null
    }

    override fun drawRoundRect(
        rect: PosterRect,
        cornerRadius: Float,
        fillColor: PosterColor?,
        strokeColor: PosterColor?,
        strokeWidth: Float,
    ) {
        val rf = RectF(rect.left, rect.top, rect.right, rect.bottom)
        if (fillColor != null) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.color = fillColor.toArgbInt()
            if (cornerRadius <= 0f) {
                canvas.drawRect(rf, paint)
            } else {
                canvas.drawRoundRect(rf, cornerRadius, cornerRadius, paint)
            }
        }
        if (strokeColor != null && strokeWidth > 0f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.color = strokeColor.toArgbInt()
            paint.strokeWidth = strokeWidth
            if (cornerRadius <= 0f) {
                canvas.drawRect(rf, paint)
            } else {
                canvas.drawRoundRect(rf, cornerRadius, cornerRadius, paint)
            }
        }
    }

    override fun drawCircle(center: PosterPoint, radius: Float, fillColor: PosterColor) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = fillColor.toArgbInt()
        canvas.drawCircle(center.x, center.y, radius, paint)
    }

    override fun drawLine(start: PosterPoint, end: PosterPoint, color: PosterColor, strokeWidth: Float) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.color = color.toArgbInt()
        paint.strokeWidth = strokeWidth
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(start.x, start.y, end.x, end.y, paint)
    }

    override fun drawPolyline(
        points: List<PosterPoint>,
        color: PosterColor,
        strokeWidth: Float,
        closedFillColors: List<PosterColor>?,
        baselineY: Float,
    ) {
        if (points.size < 2) return
        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                lineTo(points[i].x, points[i].y)
            }
        }
        if (closedFillColors != null && closedFillColors.size >= 2) {
            val fillPath = Path(linePath).apply {
                lineTo(points.last().x, baselineY)
                lineTo(points.first().x, baselineY)
                close()
            }
            val minY = points.minOf { it.y }
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                0f,
                minY,
                0f,
                baselineY,
                closedFillColors.map { it.toArgbInt() }.toIntArray(),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(fillPath, paint)
            paint.shader = null
        }

        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.color = color.toArgbInt()
        paint.strokeWidth = strokeWidth
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(linePath, paint)
    }

    override fun drawDonutArc(
        rect: PosterRect,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        color: PosterColor,
        strokeWidth: Float,
    ) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.color = color.toArgbInt()
        paint.strokeWidth = strokeWidth
        paint.strokeCap = Paint.Cap.BUTT
        canvas.drawArc(RectF(rect.left, rect.top, rect.right, rect.bottom), startAngleDeg, sweepAngleDeg, false, paint)
    }

    override fun drawClippedRect(rect: PosterRect, block: PosterCanvas.() -> Unit) {
        val saved = canvas.save()
        canvas.clipRect(rect.left, rect.top, rect.right, rect.bottom)
        try {
            this.block()
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    override fun drawText(
        text: String,
        x: Float,
        y: Float,
        style: PosterTextStyle,
        maxWidth: Float?,
    ) {
        if (text.isEmpty()) return
        configureTextPaint(style)
        val display = if (maxWidth != null && maxWidth > 0f) {
            ellipsizeToWidth(text, maxWidth)
        } else {
            text
        }
        canvas.drawText(display, x, y, paint)
    }

    override fun measureTextWidth(text: String, style: PosterTextStyle): Float {
        configureTextPaint(style)
        return paint.measureText(text)
    }

    fun toPngByteArray(): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun configureTextPaint(style: PosterTextStyle) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = style.color.toArgbInt()
        paint.textSize = style.sizePx
        paint.textAlign = when (style.align) {
            PosterTextAlign.LEFT -> Paint.Align.LEFT
            PosterTextAlign.CENTER -> Paint.Align.CENTER
            PosterTextAlign.RIGHT -> Paint.Align.RIGHT
        }
        val baseFamily = if (style.monospaced) Typeface.MONOSPACE else Typeface.SANS_SERIF
        val tfStyle = when (style.weight) {
            PosterFontWeight.BOLD, PosterFontWeight.BLACK, PosterFontWeight.SEMIBOLD -> Typeface.BOLD
            else -> Typeface.NORMAL
        }
        paint.typeface = Typeface.create(baseFamily, tfStyle)
        if (style.monospaced) {
            paint.fontFeatureSettings = "tnum"
        }
    }

    private fun ellipsizeToWidth(text: String, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var low = 0
        var high = text.length
        while (low < high) {
            val mid = (low + high + 1) / 2
            val candidate = text.substring(0, mid) + ellipsis
            if (paint.measureText(candidate) <= maxWidth) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        return if (low > 0) text.substring(0, low) + ellipsis else ellipsis
    }
}
