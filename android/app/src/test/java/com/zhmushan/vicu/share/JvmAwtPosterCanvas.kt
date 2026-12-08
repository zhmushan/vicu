package com.zhmushan.vicu.share

import com.zhmushan.vicu.core.designsystem.share.PosterCanvas
import com.zhmushan.vicu.core.designsystem.share.PosterColor
import com.zhmushan.vicu.core.designsystem.share.PosterFontWeight
import com.zhmushan.vicu.core.designsystem.share.PosterPoint
import com.zhmushan.vicu.core.designsystem.share.PosterRect
import com.zhmushan.vicu.core.designsystem.share.PosterTextAlign
import com.zhmushan.vicu.core.designsystem.share.PosterTextStyle
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-JVM AWT/BufferedImage [PosterCanvas] allowing headless offline PNG poster generation
 * and pixel/luminance/contrast regression tests inside `testDebugUnitTest` without Android emulator
 * or Robolectric.
 */
class JvmAwtPosterCanvas(
    val widthPx: Int,
    val heightPx: Int,
) : PosterCanvas {

    init {
        System.setProperty("java.awt.headless", "true")
    }

    val image = BufferedImage(widthPx, heightPx, BufferedImage.TYPE_INT_ARGB)
    private val g: Graphics2D = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }

    override val width: Float get() = widthPx.toFloat()
    override val height: Float get() = heightPx.toFloat()

    override fun drawLinearGradient(
        rect: PosterRect,
        colors: List<PosterColor>,
        start: PosterPoint,
        end: PosterPoint,
    ) {
        if (colors.isEmpty()) return
        val c1 = colors.first().toAwtColor()
        val c2 = colors.last().toAwtColor()
        g.paint = GradientPaint(start.x, start.y, c1, end.x, end.y, c2)
        g.fill(java.awt.geom.Rectangle2D.Float(rect.left, rect.top, rect.width, rect.height))
    }

    override fun drawRadialGradient(
        center: PosterPoint,
        radius: Float,
        colors: List<PosterColor>,
        stops: List<Float>,
    ) {
        if (radius <= 0f || colors.size < 2) return
        val dist = if (stops.size == colors.size) {
            stops.toFloatArray()
        } else {
            FloatArray(colors.size) { idx -> idx.toFloat() / max(colors.size - 1, 1) }
        }
        g.paint = RadialGradientPaint(
            center.x,
            center.y,
            radius,
            dist,
            colors.map { it.toAwtColor() }.toTypedArray(),
        )
        g.fill(java.awt.geom.Ellipse2D.Float(center.x - radius, center.y - radius, radius * 2f, radius * 2f))
    }

    override fun drawRoundRect(
        rect: PosterRect,
        cornerRadius: Float,
        fillColor: PosterColor?,
        strokeColor: PosterColor?,
        strokeWidth: Float,
    ) {
        val rr = RoundRectangle2D.Float(rect.left, rect.top, rect.width, rect.height, cornerRadius * 2f, cornerRadius * 2f)
        if (fillColor != null && fillColor.alpha > 0f) {
            g.paint = fillColor.toAwtColor()
            g.fill(rr)
        }
        if (strokeColor != null && strokeWidth > 0f) {
            g.paint = strokeColor.toAwtColor()
            g.stroke = BasicStroke(strokeWidth)
            g.draw(rr)
        }
    }

    override fun drawCircle(
        center: PosterPoint,
        radius: Float,
        fillColor: PosterColor,
    ) {
        g.paint = fillColor.toAwtColor()
        g.fill(java.awt.geom.Ellipse2D.Float(center.x - radius, center.y - radius, radius * 2f, radius * 2f))
    }

    override fun drawLine(
        start: PosterPoint,
        end: PosterPoint,
        color: PosterColor,
        strokeWidth: Float,
    ) {
        g.paint = color.toAwtColor()
        g.stroke = BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(java.awt.geom.Line2D.Float(start.x, start.y, end.x, end.y))
    }

    override fun drawPolyline(
        points: List<PosterPoint>,
        color: PosterColor,
        strokeWidth: Float,
        closedFillColors: List<PosterColor>?,
        baselineY: Float,
    ) {
        if (points.size < 2) return
        if (!closedFillColors.isNullOrEmpty()) {
            val topY = points.minOf { it.y }
            val fillPath = Path2D.Float().apply {
                moveTo(points.first().x, baselineY)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, baselineY)
                closePath()
            }
            g.paint = GradientPaint(0f, topY, closedFillColors.first().toAwtColor(), 0f, baselineY, closedFillColors.last().toAwtColor())
            g.fill(fillPath)
        }
        val strokePath = Path2D.Float().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        }
        g.paint = color.toAwtColor()
        g.stroke = BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(strokePath)
    }

    override fun drawDonutArc(
        rect: PosterRect,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        color: PosterColor,
        strokeWidth: Float,
    ) {
        g.paint = color.toAwtColor()
        g.stroke = BasicStroke(strokeWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
        // AWT Arc2D uses CCW degrees from 3 o'clock while Android Canvas.drawArc uses CW
        g.draw(Arc2D.Float(rect.left, rect.top, rect.width, rect.height, -startAngleDeg, -sweepAngleDeg, Arc2D.OPEN))
    }

    override fun drawClippedRect(
        rect: PosterRect,
        block: PosterCanvas.() -> Unit,
    ) {
        val oldClip = g.clip
        g.clip(java.awt.geom.Rectangle2D.Float(rect.left, rect.top, rect.width, rect.height))
        block()
        g.clip = oldClip
    }

    override fun drawText(
        text: String,
        x: Float,
        y: Float,
        style: PosterTextStyle,
        maxWidth: Float?,
    ) {
        g.font = toAwtFont(style)
        g.paint = style.color.toAwtColor()
        val fm = g.fontMetrics
        val drawn = ellipsize(text, maxWidth, fm)
        val widthPx = fm.stringWidth(drawn).toFloat()
        val drawX = when (style.align) {
            PosterTextAlign.LEFT -> x
            PosterTextAlign.CENTER -> x - widthPx * 0.5f
            PosterTextAlign.RIGHT -> x - widthPx
        }
        g.drawString(drawn, drawX, y)
    }

    override fun measureTextWidth(text: String, style: PosterTextStyle): Float {
        g.font = toAwtFont(style)
        return g.fontMetrics.stringWidth(text).toFloat()
    }

    fun toPngBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }

    /** Fraction of pixels noticeably differing from corner background pixel. */
    fun nonBackgroundCoverage(sampleStep: Int = 8): Double {
        val bgRgb = image.getRGB(0, 0)
        val br = (bgRgb ushr 16) and 0xFF
        val bg = (bgRgb ushr 8) and 0xFF
        val bb = bgRgb and 0xFF
        var total = 0
        var varied = 0
        var y = 0
        while (y < heightPx) {
            var x = 0
            while (x < widthPx) {
                val rgb = image.getRGB(x, y)
                val dr = abs(((rgb ushr 16) and 0xFF) - br)
                val dg = abs(((rgb ushr 8) and 0xFF) - bg)
                val db = abs((rgb and 0xFF) - bb)
                if (dr + dg + db > 18) varied++
                total++
                x += sampleStep
            }
            y += sampleStep
        }
        return if (total == 0) 0.0 else varied.toDouble() / total
    }

    fun meanLuminance(sampleStep: Int = 16): Double {
        var total = 0
        var sum = 0.0
        var y = 0
        while (y < heightPx) {
            var x = 0
            while (x < widthPx) {
                val rgb = image.getRGB(x, y)
                val r = ((rgb ushr 16) and 0xFF) / 255.0
                val gr = ((rgb ushr 8) and 0xFF) / 255.0
                val b = (rgb and 0xFF) / 255.0
                sum += 0.2126 * r + 0.7152 * gr + 0.0722 * b
                total++
                x += sampleStep
            }
            y += sampleStep
        }
        return if (total == 0) 0.0 else sum / total
    }

    fun dispose() {
        g.dispose()
    }

    private fun toAwtFont(style: PosterTextStyle): Font {
        val family = if (style.monospaced) Font.MONOSPACED else Font.SANS_SERIF
        val awtWeight = if (style.weight in setOf(PosterFontWeight.SEMIBOLD, PosterFontWeight.BOLD, PosterFontWeight.BLACK)) {
            Font.BOLD
        } else {
            Font.PLAIN
        }
        return Font(family, awtWeight, max(1, style.sizePx.roundToInt()))
    }

    private fun ellipsize(text: String, maxWidth: Float?, fm: java.awt.FontMetrics): String {
        if (maxWidth == null || fm.stringWidth(text) <= maxWidth) return text
        val ellipsis = "..."
        val ellipsisW = fm.stringWidth(ellipsis)
        if (maxWidth <= ellipsisW) return ellipsis
        var end = text.length
        while (end > 0 && fm.stringWidth(text.substring(0, end)) + ellipsisW > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }

    private fun PosterColor.toAwtColor(): Color = Color(
        min(255, max(0, (red * 255f).roundToInt())),
        min(255, max(0, (green * 255f).roundToInt())),
        min(255, max(0, (blue * 255f).roundToInt())),
        min(255, max(0, (alpha * 255f).roundToInt())),
    )
}
