package com.uuapi.walletcanvas.core.artwork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation

/**
 * Built-in vector sticker pack for image layers. Stickers are drawn procedurally from paths,
 * so a design only stores the sticker id in [com.uuapi.walletcanvas.core.model.LayerSpec.text]
 * (kind = "sticker") and stays portable: no imported file, no asset, any output size.
 */
object StickerCatalog {
    data class Sticker(val id: String, val label: String)

    val all: List<Sticker> = listOf(
        Sticker("star", "星星"),
        Sticker("sparkle", "闪光"),
        Sticker("heart", "爱心"),
        Sticker("crown", "皇冠"),
        Sticker("bolt", "闪电"),
        Sticker("flower", "小花"),
        Sticker("diamond", "钻石"),
        Sticker("moon", "月亮"),
        Sticker("leaf", "叶子"),
        Sticker("sun", "太阳"),
        Sticker("shield", "盾牌"),
        Sticker("check", "对勾"),
    )

    private val labels = all.associate { it.id to it.label }

    /** Display label for a sticker id; unknown ids simply echo back. */
    fun label(id: String): String = labels[id] ?: id

    /** True when [id] names one of the built-in stickers. */
    fun has(id: String): Boolean = labels.containsKey(id)

    /** Renders a sticker into a square bitmap, used for picker thumbnails. */
    fun render(id: String, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(8)
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        draw(canvas, id, size / 2f, size / 2f, size.toFloat(), 255)
        return bitmap
    }

    /**
     * Draws [id] centred at ([cx], [cy]) inside a square of [size] pixels. Coordinates and
     * stroke widths are proportional to [size], so the same drawing works for a 96px thumbnail
     * and a full-resolution card. Unknown ids draw nothing.
     */
    fun draw(canvas: Canvas, id: String, cx: Float, cy: Float, size: Float, alpha: Int = 255) {
        val r = size / 2f
        if (r <= 0f) return
        canvas.withTranslation(cx, cy) {
            val layer = alpha < 255
            if (layer) saveLayerAlpha(-r * 1.1f, -r * 1.1f, r * 1.1f, r * 1.1f, alpha.coerceIn(0, 255))
            when (id) {
                "star" -> drawStar(this, r)
                "sparkle" -> drawSparkle(this, r)
                "heart" -> drawHeart(this, r)
                "crown" -> drawCrown(this, r)
                "bolt" -> drawBolt(this, r)
                "flower" -> drawFlower(this, r)
                "diamond" -> drawDiamond(this, r)
                "moon" -> drawMoon(this, r)
                "leaf" -> drawLeaf(this, r)
                "sun" -> drawSun(this, r)
                "shield" -> drawShield(this, r)
                "check" -> drawCheck(this, r)
            }
            if (layer) restore()
        }
    }

    // ---- paints -----------------------------------------------------------------------------

    private fun fill(color: Int, alpha: Int = 255): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
        this.alpha = alpha
    }

    private fun gradient(r: Float, top: Int, bottom: Int, diagonal: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = if (diagonal) {
                LinearGradient(-r, -r, r, r, top, bottom, Shader.TileMode.CLAMP)
            } else {
                LinearGradient(0f, -r, 0f, r, top, bottom, Shader.TileMode.CLAMP)
            }
        }

    private fun stroke(color: Int, width: Float, alpha: Int = 255): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        this.alpha = alpha
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun Path.polygon(vararg points: Pair<Float, Float>): Path = apply {
        points.forEachIndexed { index, (x, y) ->
            if (index == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    // ---- shapes -----------------------------------------------------------------------------

    private fun drawStar(canvas: Canvas, r: Float) {
        val path = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) r * 0.96f else r * 0.44f
            val angle = Math.toRadians((-90 + i * 36).toDouble())
            val x = (radius * Math.cos(angle)).toFloat()
            val y = (radius * Math.sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, gradient(r, 0xFFFFE082.toInt(), 0xFFFFA000.toInt()))
        // Soft highlight on the upper-left arm.
        canvas.drawOval(RectF(-r * 0.42f, -r * 0.62f, -r * 0.12f, -r * 0.30f), fill(0xFFFFFFFF.toInt(), 0x55))
    }

    private fun sparklePath(cx: Float, cy: Float, rr: Float): Path = Path().apply {
        moveTo(cx, cy - rr)
        quadTo(cx + rr * 0.1f, cy - rr * 0.1f, cx + rr, cy)
        quadTo(cx + rr * 0.1f, cy + rr * 0.1f, cx, cy + rr)
        quadTo(cx - rr * 0.1f, cy + rr * 0.1f, cx - rr, cy)
        quadTo(cx - rr * 0.1f, cy - rr * 0.1f, cx, cy - rr)
        close()
    }

    private fun drawSparkle(canvas: Canvas, r: Float) {
        val main = gradient(r, 0xFFFFFFFF.toInt(), 0xFFFFD54F.toInt())
        canvas.drawPath(sparklePath(0f, 0f, r * 0.86f), main)
        canvas.drawPath(sparklePath(r * 0.58f, -r * 0.56f, r * 0.28f), fill(0xFFFFF8E1.toInt()))
        canvas.drawPath(sparklePath(-r * 0.62f, r * 0.5f, r * 0.2f), fill(0xFFFFECB3.toInt()))
    }

    private fun drawHeart(canvas: Canvas, r: Float) {
        val path = Path().apply {
            moveTo(0f, r * 0.9f)
            cubicTo(-r * 1.32f, r * 0.1f, -r * 1.02f, -r * 0.95f, -r * 0.46f, -r * 0.60f)
            cubicTo(-r * 0.2f, -r * 0.45f, 0f, -r * 0.26f, 0f, -r * 0.08f)
            cubicTo(0f, -r * 0.26f, r * 0.2f, -r * 0.45f, r * 0.46f, -r * 0.60f)
            cubicTo(r * 1.02f, -r * 0.95f, r * 1.32f, r * 0.1f, 0f, r * 0.9f)
            close()
        }
        canvas.drawPath(path, gradient(r, 0xFFFF8FB8.toInt(), 0xFFE91E63.toInt()))
        canvas.withRotation(-35f) {
            drawOval(RectF(-r * 0.56f, -r * 0.36f, -r * 0.34f, -r * 0.14f), fill(0xFFFFFFFF.toInt(), 0x66))
        }
    }

    private fun drawCrown(canvas: Canvas, r: Float) {
        val body = Path().polygon(
            -r * 0.86f to r * 0.52f,
            -r * 0.96f to -r * 0.34f,
            -r * 0.46f to r * 0.04f,
            0f to -r * 0.74f,
            r * 0.46f to r * 0.04f,
            r * 0.96f to -r * 0.34f,
            r * 0.86f to r * 0.52f,
        )
        canvas.drawPath(body, gradient(r, 0xFFFFE082.toInt(), 0xFFFFA000.toInt()))
        canvas.drawRoundRect(RectF(-r * 0.88f, r * 0.42f, r * 0.88f, r * 0.68f), r * 0.07f, r * 0.07f, fill(0xFFFB8C00.toInt()))
        // Gems on the three tips and across the band.
        canvas.drawCircle(-r * 0.96f, -r * 0.34f, r * 0.14f, fill(0xFFEF5350.toInt()))
        canvas.drawCircle(0f, -r * 0.74f, r * 0.15f, fill(0xFF42A5F5.toInt()))
        canvas.drawCircle(r * 0.96f, -r * 0.34f, r * 0.14f, fill(0xFFEF5350.toInt()))
        canvas.drawCircle(-r * 0.42f, r * 0.55f, r * 0.08f, fill(0xFF42A5F5.toInt()))
        canvas.drawCircle(0f, r * 0.55f, r * 0.08f, fill(0xFFFFF176.toInt()))
        canvas.drawCircle(r * 0.42f, r * 0.55f, r * 0.08f, fill(0xFF42A5F5.toInt()))
    }

    private fun drawBolt(canvas: Canvas, r: Float) {
        val path = Path().polygon(
            r * 0.2f to -r * 0.98f,
            -r * 0.56f to r * 0.08f,
            -r * 0.06f to r * 0.08f,
            -r * 0.28f to r * 0.98f,
            r * 0.6f to -r * 0.18f,
            r * 0.1f to -r * 0.18f,
        )
        canvas.drawPath(path, gradient(r, 0xFFFFF176.toInt(), 0xFFFF9800.toInt()))
    }

    private fun drawFlower(canvas: Canvas, r: Float) {
        val petal = gradient(r, 0xFFFF9EC7.toInt(), 0xFFEC407A.toInt())
        val halfW = r * 0.34f
        val halfH = r * 0.46f
        for (i in 0 until 6) {
            canvas.withRotation(i * 60f) {
                translate(0f, -r * 0.5f)
                drawOval(RectF(-halfW, -halfH, halfW, halfH), petal)
            }
        }
        canvas.drawCircle(0f, 0f, r * 0.3f, fill(0xFFFFD54F.toInt()))
        canvas.drawCircle(0f, 0f, r * 0.16f, fill(0xFFFFA000.toInt()))
    }

    private fun drawDiamond(canvas: Canvas, r: Float) {
        val outline = Path().polygon(
            -r * 0.42f to -r * 0.72f,
            r * 0.42f to -r * 0.72f,
            r * 0.96f to -r * 0.16f,
            0f to r * 0.94f,
            -r * 0.96f to -r * 0.16f,
        )
        canvas.drawPath(outline, gradient(r, 0xFFB3E5FC.toInt(), 0xFF29B6F6.toInt()))
        // Lighter table facet on top.
        canvas.drawPath(
            Path().polygon(
                -r * 0.42f to -r * 0.72f,
                r * 0.42f to -r * 0.72f,
                r * 0.3f to -r * 0.16f,
                -r * 0.3f to -r * 0.16f,
            ),
            fill(0xFFFFFFFF.toInt(), 0x33),
        )
        val edge = stroke(0xFFFFFFFF.toInt(), r * 0.05f, 0x99)
        canvas.drawLine(-r * 0.96f, -r * 0.16f, r * 0.96f, -r * 0.16f, edge)
        canvas.drawLine(-r * 0.42f, -r * 0.72f, -r * 0.3f, -r * 0.16f, edge)
        canvas.drawLine(r * 0.42f, -r * 0.72f, r * 0.3f, -r * 0.16f, edge)
        canvas.drawLine(-r * 0.3f, -r * 0.16f, 0f, r * 0.94f, edge)
        canvas.drawLine(r * 0.3f, -r * 0.16f, 0f, r * 0.94f, edge)
    }

    private fun drawMoon(canvas: Canvas, r: Float) {
        val moon = Path().apply {
            fillType = Path.FillType.WINDING
            addCircle(0f, 0f, r * 0.86f, Path.Direction.CW)
        }
        val cut = Path().apply { addCircle(r * 0.4f, -r * 0.2f, r * 0.72f, Path.Direction.CW) }
        moon.op(cut, Path.Op.DIFFERENCE)
        canvas.drawPath(moon, gradient(-r, 0xFFFFF59D.toInt(), 0xFFFFCA28.toInt(), diagonal = true))
        canvas.drawPath(sparklePath(r * 0.56f, -r * 0.44f, r * 0.28f), fill(0xFFFFF8E1.toInt()))
        canvas.drawCircle(r * 0.2f, r * 0.56f, r * 0.07f, fill(0xFFFFF8E1.toInt()))
    }

    private fun drawLeaf(canvas: Canvas, r: Float) {
        val leaf = Path().apply {
            moveTo(-r * 0.76f, r * 0.76f)
            cubicTo(-r * 0.92f, -r * 0.14f, -r * 0.3f, -r * 0.86f, r * 0.86f, -r * 0.8f)
            cubicTo(r * 0.82f, r * 0.3f, r * 0.26f, r * 0.92f, -r * 0.76f, r * 0.76f)
            close()
        }
        canvas.drawPath(leaf, gradient(r, 0xFF81C784.toInt(), 0xFF2E7D32.toInt(), diagonal = true))
        val vein = stroke(0xFFE8F5E9.toInt(), r * 0.06f, 0xCC)
        canvas.drawLine(-r * 0.64f, r * 0.64f, r * 0.58f, -r * 0.52f, vein)
        canvas.drawLine(-r * 0.28f, r * 0.22f, -r * 0.02f, r * 0.06f, vein)
        canvas.drawLine(0.02f, -0.1f * r, 0.32f * r, -0.16f * r, vein)
        canvas.drawLine(-r * 0.1f, r * 0.02f, -r * 0.14f, -r * 0.28f, vein)
        canvas.drawLine(r * 0.16f, -r * 0.22f, r * 0.16f, -r * 0.5f, vein)
    }

    private fun drawSun(canvas: Canvas, r: Float) {
        val ray = stroke(0xFFFFB300.toInt(), r * 0.14f)
        for (i in 0 until 8) {
            val angle = Math.toRadians((i * 45).toDouble())
            val cos = Math.cos(angle).toFloat()
            val sin = Math.sin(angle).toFloat()
            canvas.drawLine(r * 0.64f * cos, r * 0.64f * sin, r * 0.94f * cos, r * 0.94f * sin, ray)
        }
        canvas.drawCircle(0f, 0f, r * 0.5f, gradient(r, 0xFFFFEE58.toInt(), 0xFFFB8C00.toInt()))
        canvas.drawCircle(-r * 0.14f, -r * 0.16f, r * 0.1f, fill(0xFFFFFFFF.toInt(), 0x55))
    }

    private fun drawShield(canvas: Canvas, r: Float) {
        val shield = Path().apply {
            moveTo(0f, -r * 0.9f)
            lineTo(r * 0.8f, -r * 0.62f)
            lineTo(r * 0.8f, 0f)
            cubicTo(r * 0.8f, r * 0.5f, r * 0.4f, r * 0.82f, 0f, r * 0.95f)
            cubicTo(-r * 0.4f, r * 0.82f, -r * 0.8f, r * 0.5f, -r * 0.8f, 0f)
            lineTo(-r * 0.8f, -r * 0.62f)
            close()
        }
        canvas.drawPath(shield, gradient(r, 0xFF64B5F6.toInt(), 0xFF1565C0.toInt()))
        val inner = Path().apply {
            moveTo(0f, -r * 0.68f)
            lineTo(r * 0.6f, -r * 0.47f)
            lineTo(r * 0.6f, 0f)
            cubicTo(r * 0.6f, r * 0.36f, r * 0.3f, r * 0.62f, 0f, r * 0.72f)
            cubicTo(-r * 0.3f, r * 0.62f, -r * 0.6f, r * 0.36f, -r * 0.6f, 0f)
            lineTo(-r * 0.6f, -r * 0.47f)
            close()
        }
        canvas.drawPath(inner, stroke(0xFFFFFFFF.toInt(), r * 0.06f, 0x66))
        canvas.drawPath(sparklePath(0f, 0f, r * 0.28f), fill(0xFFFFFFFF.toInt(), 0xAA))
    }

    private fun drawCheck(canvas: Canvas, r: Float) {
        canvas.drawCircle(0f, 0f, r * 0.88f, gradient(r, 0xFF66BB6A.toInt(), 0xFF2E7D32.toInt()))
        canvas.drawCircle(0f, 0f, r * 0.76f, stroke(0xFFFFFFFF.toInt(), r * 0.06f, 0x44))
        val tick = Path().apply {
            moveTo(-r * 0.42f, r * 0.02f)
            lineTo(-r * 0.12f, r * 0.32f)
            lineTo(r * 0.46f, -r * 0.32f)
        }
        canvas.drawPath(tick, stroke(0xFFFFFFFF.toInt(), r * 0.2f))
    }
}
