package com.uuapi.walletcanvas.core.artwork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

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
        val badge = if (spec.preserveOriginalBadge && original != null) {
            cropTopBand(original, spec.badgeTopFraction)
        } else null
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
                        setShadowLayer(rect.height() * 0.006f, 0f, rect.height() * 0.003f, 0x99000000.toInt())
                    }
                    canvas.drawText(spec.cardName, rect.width() * 0.07f, rect.height() * 0.88f, paint)
                }
            },
        )
    }

    private fun cropTopBand(src: Bitmap, fraction: Float): Bitmap {
        val h = (src.height * fraction.coerceIn(0.06f, 0.6f)).toInt().coerceAtLeast(1)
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
        val base = loadBase(spec, w, h)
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

        if (spec.shine) {
            val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w * 0.7f, h * 0.7f,
                    intArrayOf(0x33FFFFFF, 0x00FFFFFF, 0x22FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.45f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), shinePaint)
        }

        // Redaction mosaics are applied to the base image before text / badges / layers.
        if (spec.mosaicRects.isNotEmpty()) {
            spec.mosaicRects.forEach { rect -> pixelateRegion(out, rect, w, h) }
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
        if (spec.borderColor != 0 && spec.borderWidth > 0f) {
            val stroke = h * spec.borderWidth.coerceIn(0.002f, 0.05f)
            val inset = stroke / 2f
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = spec.borderColor
                style = Paint.Style.STROKE
                strokeWidth = stroke
            }
            canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), h * 0.06f, h * 0.06f, borderPaint)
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

    private fun loadBase(spec: DesignSpec, w: Int, h: Int): Bitmap {
        val file = spec.sourcePath?.let { runCatching { File(it) }.getOrNull() }
        if (file?.isFile == true) {
            val decoded = runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (decoded != null) {
                return preparePhoto(decoded, spec, w, h)
            }
        }
        if (spec.templateId == "gradient" && (spec.gradientStart != 0 || spec.gradientEnd != 0)) {
            return DesignCatalog.renderGradient(w, h, spec.gradientStart, spec.gradientEnd, spec.gradientAngle)
        }
        return DesignCatalog.render(DesignCatalog.resolve(spec.templateId), w, h)
    }

    /** Applies flip / rotation, centre-crops to the card aspect ratio, then Lanczos3-resizes. */
    private fun preparePhoto(src: Bitmap, spec: DesignSpec, w: Int, h: Int): Bitmap {
        var current = src
        if (spec.photoFlip || spec.photoRotation != 0) {
            val matrix = Matrix()
            if (spec.photoFlip) matrix.postScale(-1f, 1f)
            if (spec.photoRotation != 0) matrix.postRotate(spec.photoRotation.toFloat())
            val transformed = runCatching {
                Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            }.getOrNull()
            if (transformed != null && transformed !== current) {
                current.recycle()
                current = transformed
            }
        }
        val srcRatio = current.width.toFloat() / current.height
        val dstRatio = w.toFloat() / h
        var cropped = current
        if (kotlin.math.abs(srcRatio - dstRatio) > 0.01f) {
            val region = if (srcRatio > dstRatio) {
                val cw = (current.height * dstRatio).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(current, (current.width - cw) / 2, 0, cw, current.height)
            } else {
                val ch = (current.width / dstRatio).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(current, 0, (current.height - ch) / 2, current.width, ch)
            }
            if (region !== current) {
                current.recycle()
                cropped = region
            }
        }
        val resized = Lanczos3Resampler.resize(cropped, w, h)
        if (resized !== cropped) cropped.recycle()
        return resized
    }

    private fun drawLayer(canvas: Canvas, layer: LayerSpec, w: Int, h: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (layer.alpha.coerceIn(0f, 1f) * 255).toInt()
            color = layer.color
        }
        canvas.save()
        canvas.translate(layer.x * w, layer.y * h)
        if (layer.rotation != 0f) canvas.rotate(layer.rotation)
        when (layer.kind) {
            "text" -> {
                if (layer.text.isBlank()) { canvas.restore(); return }
                paint.textSize = h * layer.size.coerceIn(0.02f, 0.3f)
                paint.isFakeBoldText = layer.bold
                paint.typeface = when (layer.typeface) {
                    "serif" -> Typeface.SERIF
                    "monospace" -> Typeface.MONOSPACE
                    "cursive" -> Typeface.create("cursive", Typeface.NORMAL)
                    else -> Typeface.DEFAULT
                }
                if (layer.shadow) {
                    paint.setShadowLayer(h * 0.008f, 0f, h * 0.004f, 0x99000000.toInt())
                }
                val textWidth = paint.measureText(layer.text)
                val startX = when (layer.align) {
                    "center" -> -textWidth / 2f
                    "right" -> -textWidth
                    else -> 0f
                }
                canvas.drawText(layer.text, startX, 0f, paint)
            }
            "dot" -> canvas.drawCircle(0f, 0f, h * 0.08f * layer.scale, paint)
            "image" -> {
                val bmp = layer.imagePath?.let { path ->
                    runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull()
                }
                if (bmp != null) {
                    val dstWidth = w * 0.3f * layer.scale
                    val dstHeight = dstWidth * bmp.height / bmp.width
                    val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = paint.alpha }
                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, dstWidth, dstHeight), imgPaint)
                }
            }
            else -> {
                val width = w * 0.28f * layer.scale
                val height = h * 0.1f * layer.scale
                canvas.drawRoundRect(RectF(0f, 0f, width, height), height / 2f, height / 2f, paint)
            }
        }
        canvas.restore()
    }

    /** Pixelates a fractional rectangle in place using 16px blocks (redaction mosaic). */
    private fun pixelateRegion(target: Bitmap, rect: MosaicRect, w: Int, h: Int) {
        val left = (rect.x.coerceIn(0f, 1f) * w).toInt().coerceIn(0, w - 1)
        val top = (rect.y.coerceIn(0f, 1f) * h).toInt().coerceIn(0, h - 1)
        val right = ((rect.x + rect.w).coerceIn(0f, 1f) * w).toInt().coerceIn(left + 1, w)
        val bottom = ((rect.y + rect.h).coerceIn(0f, 1f) * h).toInt().coerceIn(top + 1, h)
        val rw = right - left
        val rh = bottom - top
        val block = max(8, minOf(rw, rh) / 6)
        val pixels = IntArray(rw * rh)
        runCatching {
            target.getPixels(pixels, 0, rw, left, top, rw, rh)
            var by = 0
            while (by < rh) {
                val bh = minOf(block, rh - by)
                var bx = 0
                while (bx < rw) {
                    val bw = minOf(block, rw - bx)
                    var a = 0L; var r = 0L; var g = 0L; var b = 0L; var n = 0L
                    for (y in by until by + bh) {
                        val row = y * rw
                        for (x in bx until bx + bw) {
                            val c = pixels[row + x]
                            a += (c ushr 24) and 0xFF
                            r += (c ushr 16) and 0xFF
                            g += (c ushr 8) and 0xFF
                            b += c and 0xFF
                            n++
                        }
                    }
                    val avg = (((a / n).toInt() and 0xFF) shl 24) or
                        (((r / n).toInt() and 0xFF) shl 16) or
                        (((g / n).toInt() and 0xFF) shl 8) or
                        ((b / n).toInt() and 0xFF)
                    for (y in by until by + bh) {
                        val row = y * rw
                        for (x in bx until bx + bw) pixels[row + x] = avg
                    }
                    bx += block
                }
                by += block
            }
            target.setPixels(pixels, 0, rw, left, top, rw, rh)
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

/** Built-in designs rendered procedurally to exact card aspect ratio. */
object DesignCatalog {
    val ids = listOf(
        "violet", "midnight", "aurora", "ocean", "holo", "pearl",
        "stripe", "dots", "grid", "wave", "diagonal", "mesh",
        "carbon", "noise", "prism", "gradient",
    )

    fun label(id: String): String = when (id) {
        "violet" -> "紫罗兰"
        "midnight" -> "午夜"
        "aurora" -> "极光"
        "ocean" -> "海洋"
        "holo" -> "霓虹"
        "pearl" -> "珍珠"
        "stripe" -> "条纹"
        "dots" -> "圆点"
        "grid" -> "网格"
        "wave" -> "波浪"
        "diagonal" -> "斜切"
        "mesh" -> "弥散"
        "carbon" -> "碳纤"
        "noise" -> "颗粒"
        "prism" -> "棱镜"
        "gradient" -> "自定义渐变"
        else -> id
    }

    fun resolve(templateId: String?): String = if (templateId in ids) templateId!! else "violet"

    fun renderGradient(w: Int, h: Int, startColor: Int, endColor: Int, angleDeg: Float): Bitmap {
        val start = if (startColor == 0) 0xFF4F46E5.toInt() else startColor
        val end = if (endColor == 0) 0xFF22D3EE.toInt() else endColor
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = (cos(rad) * w / 2.0).toFloat()
        val dy = (sin(rad) * h / 2.0).toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, start, end, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    fun render(templateId: String, w: Int, h: Int): Bitmap {
        val id = resolve(templateId)
        val colors = when (id) {
            "midnight" -> intArrayOf(0xFF141B2D.toInt(), 0xFF0A0F1C.toInt(), 0xFF2C3E6B.toInt())
            "aurora" -> intArrayOf(0xFF0F3D3E.toInt(), 0xFF16A085.toInt(), 0xFF7B2CBF.toInt())
            "ocean" -> intArrayOf(0xFF0B3C5D.toInt(), 0xFF1D6FA5.toInt(), 0xFF38BDF8.toInt())
            "holo" -> intArrayOf(0xFF4F46E5.toInt(), 0xFFEC4899.toInt(), 0xFF22D3EE.toInt())
            "pearl" -> intArrayOf(0xFFE5E7EB.toInt(), 0xFFF8FAFC.toInt(), 0xFFCBD5E1.toInt())
            "stripe" -> intArrayOf(0xFF0F172A.toInt(), 0xFF1E3A8A.toInt(), 0xFF60A5FA.toInt())
            "dots" -> intArrayOf(0xFF1F2937.toInt(), 0xFF374151.toInt(), 0xFFF59E0B.toInt())
            "grid" -> intArrayOf(0xFF0B1220.toInt(), 0xFF0F766E.toInt(), 0xFF5EEAD4.toInt())
            "wave" -> intArrayOf(0xFF1E1B4B.toInt(), 0xFF4338CA.toInt(), 0xFFF472B6.toInt())
            "diagonal" -> intArrayOf(0xFF7C2D12.toInt(), 0xFFEA580C.toInt(), 0xFFFDE68A.toInt())
            "mesh" -> intArrayOf(0xFF312E81.toInt(), 0xFFDB2777.toInt(), 0xFF22D3EE.toInt())
            "carbon" -> intArrayOf(0xFF0B0F19.toInt(), 0xFF1F2937.toInt(), 0xFF4B5563.toInt())
            "noise" -> intArrayOf(0xFF111827.toInt(), 0xFF1E293B.toInt(), 0xFF94A3B8.toInt())
            "prism" -> intArrayOf(0xFF0F172A.toInt(), 0xFF7C3AED.toInt(), 0xFFF472B6.toInt())
            "gradient" -> intArrayOf(0xFF4F46E5.toInt(), 0xFF22D3EE.toInt(), 0xFFA78BFA.toInt())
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

        val overlay = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors[2] }
        when (id) {
            "stripe" -> {
                overlay.alpha = 26
                overlay.strokeWidth = h * 0.035f
                var x = -h.toFloat()
                while (x < w + h) {
                    c.drawLine(x, h.toFloat(), x + h, 0f, overlay)
                    x += h * 0.16f
                }
            }
            "dots" -> {
                overlay.alpha = 34
                val step = w / 14f
                var y = step / 2
                while (y < h) {
                    var x = step / 2
                    while (x < w) {
                        c.drawCircle(x, y, h * 0.012f, overlay)
                        x += step
                    }
                    y += step
                }
            }
            "grid" -> {
                overlay.alpha = 22
                overlay.strokeWidth = h * 0.004f
                val step = w / 12f
                var x = step
                while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), overlay); x += step }
                var y = step
                while (y < h) { c.drawLine(0f, y, w.toFloat(), y, overlay); y += step }
            }
            "wave" -> {
                overlay.alpha = 30
                overlay.style = Paint.Style.STROKE
                overlay.strokeWidth = h * 0.02f
                for (i in 0 until 4) {
                    val path = Path()
                    val baseY = h * (0.35f + i * 0.16f)
                    path.moveTo(0f, baseY)
                    var x = 0f
                    while (x < w) {
                        val next = x + w / 8f
                        path.quadTo(x + w / 16f, baseY - h * 0.08f, next, baseY)
                        x = next
                    }
                    c.drawPath(path, overlay)
                }
            }
            "diagonal" -> {
                overlay.alpha = 46
                val path = Path().apply {
                    moveTo(w * 0.55f, 0f)
                    lineTo(w.toFloat(), 0f)
                    lineTo(w.toFloat(), h.toFloat())
                    lineTo(w * 0.2f, h.toFloat())
                    close()
                }
                c.drawPath(path, overlay)
            }
            "mesh" -> {
                val spots = listOf(
                    Triple(w * 0.2f, h * 0.25f, colors[2]),
                    Triple(w * 0.8f, h * 0.7f, colors[0]),
                    Triple(w * 0.55f, h * 0.15f, colors[1]),
                )
                spots.forEach { (cx, cy, color) ->
                    val soft = Color.argb(120, Color.red(color), Color.green(color), Color.blue(color))
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(cx, cy, w * 0.45f, soft, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    }
                    c.drawCircle(cx, cy, w * 0.45f, p)
                }
            }
            "carbon" -> {
                val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colors[2]
                    alpha = 34
                    strokeWidth = h * 0.012f
                }
                val step = w / 26f
                var x = -h.toFloat()
                while (x < w + h) {
                    c.drawLine(x, 0f, x + h * 0.6f, h.toFloat(), light)
                    c.drawLine(x + h * 0.6f, 0f, x, h.toFloat(), light)
                    x += step
                }
            }
            "noise" -> {
                val random = java.util.Random(0x5EEDL)
                val grain = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 1400) {
                    val gx = random.nextFloat() * w
                    val gy = random.nextFloat() * h
                    val bright = random.nextBoolean()
                    grain.color = if (bright) Color.WHITE else Color.BLACK
                    grain.alpha = 14 + random.nextInt(26)
                    c.drawCircle(gx, gy, h * (0.002f + random.nextFloat() * 0.006f), grain)
                }
            }
            "prism" -> {
                val bands = listOf(
                    colors[2] to 0.14f,
                    Color.argb(90, 34, 211, 238) to 0.1f,
                    Color.argb(80, 250, 204, 21) to 0.08f,
                )
                var offset = w * 0.05f
                bands.forEach { (color, widthFraction) ->
                    val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                    val path = Path().apply {
                        moveTo(offset, 0f)
                        lineTo(offset + w * widthFraction, 0f)
                        lineTo(offset + w * widthFraction - h * 0.5f, h.toFloat())
                        lineTo(offset - h * 0.5f, h.toFloat())
                        close()
                    }
                    c.drawPath(path, band)
                    offset += w * widthFraction * 1.6f
                }
            }
        }
        return bmp
    }
}
