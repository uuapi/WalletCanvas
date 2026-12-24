package com.uuapi.walletcanvas.core.artwork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import java.io.File
import kotlin.math.max

/** Pure resampler with Lanczos3 kernel for crisp downscaling of large photos. */
object Lanczos3Resampler {
    private const val SUPPORT = 3
    private fun kernel(x: Double): Double {
        val ax = kotlin.math.abs(x)
        if (ax < 1e-9) return 1.0
        if (ax >= SUPPORT) return 0.0
        val pix = Math.PI * ax
        return SUPPORT * kotlin.math.sin(pix) * kotlin.math.sin(pix / SUPPORT) / (pix * pix)
    }

    fun resize(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
        if (src.width == dstW && src.height == dstH) return src
        val w = max(1, dstW)
        val h = max(1, dstH)
        val sp = IntArray(src.width * src.height)
        src.getPixels(sp, 0, src.width, 0, 0, src.width, src.height)
        val dp = IntArray(w * h)
        val sw = src.width.toDouble() / w
        val sh = src.height.toDouble() / h
        val xWeights = Array(w) { x -> buildWeights(x + 0.5, sw, src.width) }
        val yWeights = Array(h) { y -> buildWeights(y + 0.5, sh, src.height) }

        for (y in 0 until h) {
            val yw = yWeights[y]
            for (x in 0 until w) {
                val xw = xWeights[x]
                var a = 0.0; var r = 0.0; var g = 0.0; var b = 0.0; var wsum = 0.0
                for ((sy, wy) in yw) {
                    val row = sy * src.width
                    for ((sx, wx) in xw) {
                        val weight = wx * wy
                        val c = sp[row + sx]
                        a += ((c ushr 24) and 0xFF) * weight
                        r += ((c ushr 16) and 0xFF) * weight
                        g += ((c ushr 8) and 0xFF) * weight
                        b += (c and 0xFF) * weight
                        wsum += weight
                    }
                }
                val inv = 1.0 / max(1e-9, wsum)
                dp[y * w + x] = (clamp(a * inv) shl 24) or
                    (clamp(r * inv) shl 16) or (clamp(g * inv) shl 8) or clamp(b * inv)
            }
        }
        return Bitmap.createBitmap(dp, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun buildWeights(center: Double, scale: Double, srcSize: Int): List<Pair<Int, Double>> {
        val out = mutableListOf<Pair<Int, Double>>()
        val start = maxOf(0, kotlin.math.floor(center * scale - SUPPORT).toInt())
        val end = minOf(srcSize - 1, kotlin.math.ceil(center * scale + SUPPORT).toInt())
        for (i in start..end) out += i to kernel((i + 0.5) / max(1.0, scale) - center)
        return out
    }

    private fun clamp(v: Double): Int = kotlin.math.round(v).toInt().coerceIn(0, 255)
}

/** Single composer for preview and hook output; always rebuilds from the original source image. */
object ArtworkComposer {
    const val DEFAULT_WIDTH = 1032
    const val DEFAULT_HEIGHT = 812

    /** Shared entry for the coordinator and the in-app editor preview: spec (+ card key for the
     *  accent mark) in, card bitmap out. When the spec keeps the original card art, the original
     *  bitmap is used both as alpha mask (rounded corners) and as the top badge overlay. */
    fun composeCard(spec: DesignSpec, cardKey: String? = null): Bitmap {
        val original = spec.originalPath?.let { path ->
            runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull()
        }
        val badge = if (spec.preserveOriginalBadge && original != null) cropTopBand(original) else null
        return compose(
            spec = spec,
            original = original,
            badgeOverlay = badge,
            accentSeed = if (spec.accentFromCard) cardKey else null,
            namePainter = { canvas, rect ->
                if (spec.showCardName && spec.cardName.isNotBlank()) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = rect.height() * 0.055f
                        isFakeBoldText = true
                    }
                    canvas.drawText(spec.cardName, rect.width() * 0.07f, rect.height() * 0.88f, paint)
                }
            },
        )
    }

    private fun cropTopBand(src: Bitmap): Bitmap {
        val h = (src.height * 0.24f).toInt().coerceAtLeast(1)
        return Bitmap.createBitmap(src, 0, 0, src.width, h)
    }

    fun compose(
        spec: DesignSpec,
        original: Bitmap?,
        badgeOverlay: Bitmap? = null,
        accentSeed: String? = null,
        namePainter: (Canvas, Rect) -> Unit = { _, _ -> },
    ): Bitmap {
        val w = original?.width?.times(2) ?: DEFAULT_WIDTH
        val h = original?.height?.times(2) ?: DEFAULT_HEIGHT
        val base = loadBase(spec.sourcePath, w, h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val bright = spec.brightness.coerceIn(0.2f, 2f)
        val dim = 1f - spec.shade.coerceIn(0f, 0.75f)
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
            setScale(bright, bright, bright, 1f)
            postConcat(ColorMatrix().apply { setScale(dim, dim, dim, 1f) })
        })
        canvas.drawBitmap(base, 0f, 0f, paint)
        paint.colorFilter = null

        if (spec.tintColor != 0) {
            val tint = Color.argb(
                0x73,
                Color.red(spec.tintColor),
                Color.green(spec.tintColor),
                Color.blue(spec.tintColor),
            )
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(w.toFloat(), 0f, w * 0.35f, h.toFloat(), Color.TRANSPARENT, tint, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tintPaint)
        }

        for (layer in spec.layers.filter { it.visible }) {
            drawLayer(canvas, layer, w, h)
        }
        if (spec.preserveOriginalBadge && badgeOverlay != null) {
            val dst = RectF(0f, 0f, w.toFloat(), w.toFloat() * badgeOverlay.height / badgeOverlay.width)
            canvas.drawBitmap(badgeOverlay, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        if (spec.showCardName && spec.cardName.isNotBlank()) {
            namePainter(canvas, Rect(0, 0, w, h))
        }
        if (accentSeed != null) {
            drawAccentMark(canvas, w, h, accentSeed)
        }
        if (original != null) {
            val mask = Bitmap.createScaledBitmap(original, w, h, true)
            canvas.drawBitmap(mask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
            mask.recycle()
        }
        return out
    }

    private fun loadBase(sourcePath: String?, w: Int, h: Int): Bitmap {
        val file = sourcePath?.let { runCatching { File(it) }.getOrNull() }
        if (file?.isFile == true) {
            val decoded = runCatching { BitmapFactoryCompat.decode(file.absolutePath) }.getOrNull()
            if (decoded != null) {
                val resized = Lanczos3Resampler.resize(decoded, w, h)
                if (resized !== decoded) decoded.recycle()
                return resized
            }
        }
        return DesignCatalog.render(DesignCatalog.resolve(sourcePath), w, h)
    }

    private fun drawLayer(canvas: Canvas, layer: LayerSpec, w: Int, h: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (layer.alpha.coerceIn(0f, 1f) * 255).toInt()
            color = layer.color
        }
        when (layer.kind) {
            "text" -> {
                if (layer.text.isBlank()) return
                paint.textSize = h * layer.size.coerceIn(0.02f, 0.3f)
                paint.isFakeBoldText = true
                canvas.drawText(layer.text, layer.x * w, layer.y * h, paint)
            }
            "dot" -> canvas.drawCircle(layer.x * w, layer.y * h, h * 0.08f * layer.scale, paint)
            else -> {
                val left = layer.x * w
                val top = layer.y * h
                val width = w * 0.28f * layer.scale
                val height = h * 0.1f * layer.scale
                canvas.drawRoundRect(RectF(left, top, left + width, top + height), height / 2f, height / 2f, paint)
            }
        }
    }

    /**
     * Deterministic per-card accent mark: same card key always yields the same hue, different
     * cards from the same issuer get different marks so look-alike cards stay distinguishable.
     */
    private fun drawAccentMark(canvas: Canvas, w: Int, h: Int, seed: String) {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(seed.toByteArray(Charsets.UTF_8))
        val hue = ((digest[0].toInt() and 0xFF) * 360f) / 256f
        val color = Color.HSVToColor(floatArrayOf(hue, 0.62f, 0.96f))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val left = w * 0.76f
        val top = h * 0.075f
        val right = w * 0.94f
        val bottom = h * 0.145f
        canvas.drawRoundRect(RectF(left, top, right, bottom), (bottom - top) / 2f, (bottom - top) / 2f, paint)
    }
}

private object BitmapFactoryCompat {
    fun decode(path: String): Bitmap? = android.graphics.BitmapFactory.decodeFile(path)
}

/** Six built-in designs rendered procedurally to exact card aspect ratio (JSON-driven later). */
object DesignCatalog {
    val ids = listOf("violet", "midnight", "aurora", "ocean", "holo", "pearl")

    fun resolve(templateId: String?): String = if (templateId in ids) templateId!! else "violet"

    fun render(templateId: String, w: Int, h: Int): Bitmap {
        val colors = when (resolve(templateId)) {
            "midnight" -> intArrayOf(0xFF141B2D.toInt(), 0xFF0A0F1C.toInt(), 0xFF2C3E6B.toInt())
            "aurora" -> intArrayOf(0xFF0F3D3E.toInt(), 0xFF16A085.toInt(), 0xFF7B2CBF.toInt())
            "ocean" -> intArrayOf(0xFF0B3C5D.toInt(), 0xFF1D6FA5.toInt(), 0xFF38BDF8.toInt())
            "holo" -> intArrayOf(0xFF4F46E5.toInt(), 0xFFEC4899.toInt(), 0xFF22D3EE.toInt())
            "pearl" -> intArrayOf(0xFFE5E7EB.toInt(), 0xFFF8FAFC.toInt(), 0xFFCBD5E1.toInt())
            else -> intArrayOf(0xFF4C1D95.toInt(), 0xFF7C3AED.toInt(), 0xFFC084FC.toInt())
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors[0], colors[1], Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = LinearGradient(w * 0.2f, h.toFloat(), w.toFloat(), 0f, Color.TRANSPARENT, colors[2], Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }
}
