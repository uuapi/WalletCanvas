package com.uuapi.walletcanvas.core.artwork

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withTranslation
import com.uuapi.walletcanvas.core.model.DesignSpec
import com.uuapi.walletcanvas.core.model.LayerSpec
import com.uuapi.walletcanvas.core.model.MosaicRect
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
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
    fun composeCard(spec: DesignSpec, cardKey: String? = null, targetWidth: Int? = null): Bitmap {
        val original = spec.originalPath?.let { path ->
            runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull()
        }
        val badgeRegion = if (spec.preserveOriginalBadge) {
            spec.badgeRegion?.let { BadgeRegionMath.normalize(it.x, it.y, it.w, it.h) }
        } else null
        val badge = if (spec.preserveOriginalBadge && original != null) {
            if (badgeRegion != null) cropRegion(original, badgeRegion) else cropTopBand(original, spec.badgeTopFraction)
        } else null
        return try {
            compose(
                spec = spec,
                original = original,
                badgeOverlay = badge,
                badgeRegion = badgeRegion,
                accentSeed = if (spec.accentFromCard) cardKey else null,
                targetWidth = targetWidth,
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
        } finally {
            // compose() has finished drawing both bitmaps; release their native memory right away
            // instead of waiting for the next GC.
            badge?.recycle()
            original?.recycle()
        }
    }

    private fun cropTopBand(src: Bitmap, fraction: Float): Bitmap {
        val h = (src.height * fraction.coerceIn(0.06f, 0.6f)).toInt().coerceAtLeast(1)
        return Bitmap.createBitmap(src, 0, 0, src.width, h)
    }

    /** Crops the manually selected badge region of the original card art (pixel rect from BadgeRegionMath). */
    private fun cropRegion(src: Bitmap, region: MosaicRect): Bitmap {
        val r = BadgeRegionMath.crop(src.width, src.height, region)
        return Bitmap.createBitmap(src, r[0], r[1], r[2], r[3])
    }

    fun compose(
        spec: DesignSpec,
        original: Bitmap?,
        badgeOverlay: Bitmap? = null,
        /** Manual badge region in card fractions; when set the overlay is drawn back into that same rect. */
        badgeRegion: MosaicRect? = null,
        accentSeed: String? = null,
        targetWidth: Int? = null,
        namePainter: (Canvas, Rect) -> Unit = { _, _ -> },
    ): Bitmap {
        val fullW = original?.width?.times(2) ?: DEFAULT_WIDTH
        val fullH = original?.height?.times(2) ?: DEFAULT_HEIGHT
        // Small previews compose straight at their target size instead of building a full-size
        // card and downscaling it afterwards; every dimension below is proportional to w / h.
        val factor = if (targetWidth != null && targetWidth in 1 until fullW) targetWidth.toFloat() / fullW else 1f
        val w = if (factor < 1f) (fullW * factor).roundToInt().coerceAtLeast(1) else fullW
        val h = if (factor < 1f) (fullH * factor).roundToInt().coerceAtLeast(1) else fullH
        val base = loadBase(spec, w, h)
        val out = createBitmap(w, h)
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
            // A manually picked region goes back exactly where it was on the original card; the
            // default top band still stretches across the full card width.
            val dst = badgeRegion?.let { r ->
                RectF(r.x * w, r.y * h, (r.x + r.w) * w, (r.y + r.h) * h)
            } ?: RectF(0f, 0f, w.toFloat(), w.toFloat() * badgeOverlay.height / badgeOverlay.width)
            canvas.drawBitmap(badgeOverlay, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        if (spec.showCardName && spec.cardName.isNotBlank()) {
            // Bottom shade behind the card name keeps white text readable on bright artwork.
            val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, h * 0.6f, 0f, h.toFloat(),
                    Color.TRANSPARENT, 0x73000000, Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, h * 0.6f, w.toFloat(), h.toFloat(), scrim)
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
            val mask = original.scale(w, h)
            canvas.drawBitmap(mask, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
            mask.recycle()
        }
        return out
    }

    /**
     * Decodes an image file, downsampling while both sides still stay at or above the requested
     * size. Large camera photos would otherwise be decoded at full sensor resolution just to be
     * cropped and shrunk to card size right afterwards.
     */
    private fun decodeSampled(path: String, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(path, bounds) }.getOrNull() ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull()
    }

    private fun loadBase(spec: DesignSpec, w: Int, h: Int): Bitmap {
        val file = spec.sourcePath?.let { runCatching { File(it) }.getOrNull() }
        if (file?.isFile == true) {
            // After a 90/270 degree rotation the source's height feeds the output width and vice versa.
            val swapped = spec.photoRotation % 180 != 0
            val decoded = decodeSampled(
                file.absolutePath,
                if (swapped) h else w,
                if (swapped) w else h,
            )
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
        canvas.withTranslation(layer.x * w, layer.y * h) {
            if (layer.rotation != 0f) canvas.rotate(layer.rotation)
            when (layer.kind) {
                "text" -> {
                    if (layer.text.isBlank()) return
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
                "sticker" -> {
                    // Built-in vector stickers share the imported sticker's footprint (top-left at
                    // the layer anchor, width 30% of the card) so switching between them is seamless.
                    val side = w * 0.3f * layer.scale
                    if (side > 0f) {
                        StickerCatalog.draw(canvas, layer.text.trim().lowercase(), side / 2f, side / 2f, side, paint.alpha)
                    }
                }
                "image" -> {
                    val dstWidth = w * 0.3f * layer.scale
                    // Decode the sticker no larger than it will actually be drawn.
                    val bmp = layer.imagePath?.let { path ->
                        decodeSampled(path, dstWidth.roundToInt().coerceAtLeast(1), 1)
                    }
                    if (bmp != null) {
                        try {
                            val dstHeight = dstWidth * bmp.height / bmp.width
                            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = paint.alpha }
                            canvas.drawBitmap(bmp, null, RectF(0f, 0f, dstWidth, dstHeight), imgPaint)
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                else -> {
                    val width = w * 0.28f * layer.scale
                    val height = h * 0.1f * layer.scale
                    canvas.drawRoundRect(RectF(0f, 0f, width, height), height / 2f, height / 2f, paint)
                }
            }
        }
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
        val left = w * 0.76f
        val top = h * 0.075f
        val right = w * 0.94f
        val bottom = h * 0.145f
        // Lit from the top-left: the pill fades from its base hue to a lighter tint.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(left, top, right, bottom, color, blendColor(color, Color.WHITE, 0.38f), Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(RectF(left, top, right, bottom), (bottom - top) / 2f, (bottom - top) / 2f, paint)
        val glint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(120, 255, 255, 255)
        }
        canvas.drawCircle(left + (bottom - top) * 0.95f, top + (bottom - top) * 0.38f, (bottom - top) * 0.14f, glint)
    }

    private fun blendColor(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * f).roundToInt().coerceIn(0, 255)
        }
        return Color.argb(ch(24), ch(16), ch(8), ch(0))
    }
}

/** Built-in designs rendered procedurally to exact card aspect ratio. */
object DesignCatalog {
    val ids = listOf(
        "gradient", "stripe", "dots", "grid", "wave",
        "diagonal", "mesh", "carbon", "noise", "prism",
    )

    fun label(id: String): String = when (id) {
        "stripe" -> "条纹"
        "dots" -> "圆点"
        "grid" -> "网格"
        "wave" -> "波浪"
        "diagonal" -> "斜切"
        "mesh" -> "弥散"
        "carbon" -> "碳纤"
        "noise" -> "颗粒"
        "prism" -> "棱镜"
        "gradient" -> "渐变"
        else -> id
    }

    fun resolve(templateId: String?): String = if (templateId in ids) templateId!! else "gradient"

    fun renderGradient(w: Int, h: Int, startColor: Int, endColor: Int, angleDeg: Float): Bitmap {
        val start = if (startColor == 0) 0xFF4F46E5.toInt() else startColor
        val end = if (endColor == 0) 0xFF22D3EE.toInt() else endColor
        val bmp = createBitmap(w, h)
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
        finish(c, w, h)
        return bmp
    }

    /**
     * Shared lighting pass applied to every built-in template: soft light from the top-left, a
     * faint diagonal sheen and a gentle vignette toward the edges. Purely deterministic (no
     * random state, no time) so hook-side and preview renders stay pixel-identical.
     */
    private fun finish(c: Canvas, w: Int, h: Int) {
        val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.08f, -h * 0.05f, w * 0.85f,
                intArrayOf(Color.argb(62, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), light)

        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.argb(30, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(14, 255, 255, 255)),
                floatArrayOf(0f, 0.32f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sheen)

        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.46f, max(w, h) * 0.78f,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(88, 0, 0, 0)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignette)
    }

    /** One smooth sine-like wave built from alternating quadratic arcs across the full width. */
    private fun wavePath(w: Int, h: Int, baseY: Float, amplitude: Float, cycles: Float, phase: Float): Path {
        val path = Path()
        val halfPeriod = w / (cycles * 2f)
        var x = -halfPeriod * (0.25f + phase)
        var up = true
        path.moveTo(x, baseY)
        while (x < w + halfPeriod) {
            val dir = if (up) -1f else 1f
            path.quadTo(x + halfPeriod / 2f, baseY + dir * amplitude * 4f / 3f, x + halfPeriod, baseY)
            x += halfPeriod
            up = !up
        }
        return path
    }

    private fun argb(color: Int, alpha: Int): Int = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun render(templateId: String, w: Int, h: Int): Bitmap {
        val id = resolve(templateId)
        val colors = when (id) {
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
            else -> intArrayOf(0xFF4F46E5.toInt(), 0xFF22D3EE.toInt(), 0xFFA78BFA.toInt())
        }
        val bmp = createBitmap(w, h)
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
                overlay.style = Paint.Style.STROKE
                overlay.strokeWidth = h * 0.035f
                var x = -h.toFloat()
                var index = 0
                while (x < w + h) {
                    // Every third stripe catches more light, so the pattern reads as ribbed satin.
                    overlay.alpha = if (index % 3 == 1) 54 else 24
                    c.drawLine(x, h.toFloat(), x + h, 0f, overlay)
                    x += h * 0.16f
                    index++
                }
                // Soft glow swath across the stripes.
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        w * 0.08f, h.toFloat(), w * 0.86f, 0f,
                        intArrayOf(Color.TRANSPARENT, Color.argb(52, 255, 255, 255), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glow)
            }
            "dots" -> {
                val step = w / 14f
                var row = 0
                var y = step / 2
                while (y < h) {
                    // Odd rows are offset half a step, and dots shrink and fade toward the
                    // bottom-right like a printed halftone field.
                    var x = step / 2 + if (row % 2 == 1) step / 2 else 0f
                    while (x < w + step) {
                        val t = ((x / w) * 0.45f + (y / h) * 0.55f).coerceIn(0f, 1f)
                        overlay.alpha = (62 * (1f - 0.6f * t)).toInt().coerceAtLeast(14)
                        c.drawCircle(x, y, h * (0.016f - 0.007f * t), overlay)
                        x += step
                    }
                    y += step * 0.9f
                    row++
                }
            }
            "grid" -> {
                val step = w / 12f
                val lineWidth = h * 0.004f
                // Vertical lines fade top → bottom, horizontal lines fade left → right, and small
                // bright nodes mark every crossing so the grid looks lit from one corner.
                val vertical = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = lineWidth
                    shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(),
                        argb(colors[2], 74), argb(colors[2], 10), Shader.TileMode.CLAMP,
                    )
                }
                var x = step
                while (x < w) { c.drawLine(x, 0f, x, h.toFloat(), vertical); x += step }
                val horizontal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = lineWidth
                    shader = LinearGradient(
                        0f, 0f, w.toFloat(), 0f,
                        argb(colors[2], 10), argb(colors[2], 66), Shader.TileMode.CLAMP,
                    )
                }
                var y = step
                while (y < h) { c.drawLine(0f, y, w.toFloat(), y, horizontal); y += step }
                y = step
                while (y < h) {
                    x = step
                    while (x < w) {
                        val t = ((x / w) + (y / h)) / 2f
                        overlay.alpha = (70 * (1f - 0.72f * t)).toInt().coerceAtLeast(14)
                        c.drawCircle(x, y, h * 0.0075f, overlay)
                        x += step
                    }
                    y += step
                }
            }
            "wave" -> {
                // Two translucent filled swells give the field depth behind the crest lines.
                val swells = listOf(
                    WaveSwell(0.74f, 0.10f, 1.15f, 0.10f, colors[2], 34),
                    WaveSwell(0.86f, 0.075f, 1.45f, 0.45f, Color.WHITE, 18),
                )
                swells.forEach { swell ->
                    val crest = wavePath(w, h, h * swell.base, h * swell.amp, swell.cycles, swell.phase)
                    val fill = Path(crest).apply {
                        lineTo((w + h).toFloat(), h.toFloat())
                        lineTo(-h.toFloat(), h.toFloat())
                        close()
                    }
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = swell.color
                        alpha = swell.alpha
                    }
                    c.drawPath(fill, fillPaint)
                }
                overlay.style = Paint.Style.STROKE
                overlay.strokeCap = Paint.Cap.ROUND
                val crests = listOf(
                    WaveSwell(0.34f, 0.055f, 0.85f, 0.00f, colors[2], 72),
                    WaveSwell(0.46f, 0.070f, 1.00f, 0.20f, colors[2], 48),
                    WaveSwell(0.58f, 0.060f, 1.20f, 0.40f, colors[2], 34),
                    WaveSwell(0.70f, 0.050f, 1.40f, 0.10f, Color.WHITE, 40),
                )
                crests.forEachIndexed { index, crest ->
                    overlay.alpha = crest.alpha
                    overlay.strokeWidth = h * (0.008f + crest.alpha * 0.00022f)
                    c.drawPath(wavePath(w, h, h * crest.base, h * crest.amp, crest.cycles, crest.phase), overlay)
                }
            }
            "diagonal" -> {
                // Translucent shadow band just left of the cut gives the plane some depth.
                val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(colors[0], 84) }
                val wedge = Path().apply {
                    moveTo(w * 0.55f, 0f)
                    lineTo(w * 0.43f, 0f)
                    lineTo(w * 0.08f, h.toFloat())
                    lineTo(w * 0.2f, h.toFloat())
                    close()
                }
                c.drawPath(wedge, shade)
                // Main lit plane.
                overlay.alpha = 52
                val plane = Path().apply {
                    moveTo(w * 0.55f, 0f)
                    lineTo(w.toFloat(), 0f)
                    lineTo(w.toFloat(), h.toFloat())
                    lineTo(w * 0.2f, h.toFloat())
                    close()
                }
                c.drawPath(plane, overlay)
                // Hot edge along the cut.
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = h * 0.012f
                    shader = LinearGradient(
                        w * 0.55f, 0f, w * 0.2f, h.toFloat(),
                        Color.argb(150, 255, 255, 255), Color.argb(30, 255, 255, 255), Shader.TileMode.CLAMP,
                    )
                }
                c.drawLine(w * 0.55f, 0f, w * 0.2f, h.toFloat(), edge)
                // Second, thinner line echoing the cut further right.
                val echo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = h * 0.005f
                    color = argb(colors[2], 90)
                }
                c.drawLine(w * 0.62f, 0f, w * 0.27f, h.toFloat(), echo)
            }
            "mesh" -> {
                val spots = listOf(
                    MeshSpot(0.20f, 0.24f, 0.44f, colors[2], 132),
                    MeshSpot(0.82f, 0.72f, 0.48f, colors[0], 128),
                    MeshSpot(0.56f, 0.12f, 0.34f, colors[1], 116),
                    MeshSpot(0.10f, 0.86f, 0.30f, colors[1], 96),
                    MeshSpot(0.94f, 0.22f, 0.26f, Color.WHITE, 56),
                    MeshSpot(0.42f, 0.58f, 0.22f, Color.WHITE, 40),
                )
                spots.forEach { spot ->
                    val cx = w * spot.x
                    val cy = h * spot.y
                    val radius = w * spot.radius
                    val soft = argb(spot.color, spot.alpha)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            cx, cy, radius,
                            intArrayOf(soft, argb(spot.color, spot.alpha / 3), Color.TRANSPARENT),
                            floatArrayOf(0f, 0.55f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    c.drawCircle(cx, cy, radius, p)
                }
            }
            "carbon" -> {
                // Fine two-pass weave: crossing diagonals alternate alpha so the cloth reads as
                // woven rather than as a flat hatch.
                val step = w / 34f
                val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colors[2]
                    style = Paint.Style.STROKE
                    strokeWidth = h * 0.009f
                    strokeCap = Paint.Cap.ROUND
                }
                val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colors[0]
                    style = Paint.Style.STROKE
                    strokeWidth = h * 0.012f
                }
                var x = -h.toFloat()
                var index = 0
                while (x < w + h) {
                    shade.alpha = 90
                    c.drawLine(x + step * 0.5f, 0f, x + step * 0.5f + h * 0.6f, h.toFloat(), shade)
                    light.alpha = if (index % 2 == 0) 46 else 22
                    c.drawLine(x, 0f, x + h * 0.6f, h.toFloat(), light)
                    light.alpha = if (index % 2 == 0) 22 else 46
                    c.drawLine(x + h * 0.6f, 0f, x, h.toFloat(), light)
                    x += step
                    index++
                }
                // Satin band across the weave.
                val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w.toFloat(), h.toFloat(),
                        intArrayOf(Color.TRANSPARENT, Color.argb(34, 255, 255, 255), Color.TRANSPARENT, Color.argb(18, 255, 255, 255)),
                        floatArrayOf(0f, 0.36f, 0.62f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), band)
            }
            "noise" -> {
                val random = java.util.Random(0x5EEDL)
                // Coarse soft specks first, then fine film grain on top; the fixed seed keeps the
                // output identical between preview and hook renders.
                val coarse = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 240) {
                    val gx = random.nextFloat() * w
                    val gy = random.nextFloat() * h
                    coarse.color = if (random.nextBoolean()) Color.WHITE else Color.BLACK
                    coarse.alpha = 8 + random.nextInt(16)
                    c.drawCircle(gx, gy, h * (0.006f + random.nextFloat() * 0.010f), coarse)
                }
                val grain = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 1500) {
                    val gx = random.nextFloat() * w
                    val gy = random.nextFloat() * h
                    val bright = random.nextBoolean()
                    grain.color = if (bright) Color.WHITE else Color.BLACK
                    grain.alpha = 14 + random.nextInt(26)
                    c.drawCircle(gx, gy, h * (0.002f + random.nextFloat() * 0.006f), grain)
                }
            }
            "prism" -> {
                // Refracting light bands: each band fades from a bright leading edge to its tail
                // and carries a thin highlight line along that edge.
                val bands = listOf(
                    Band(colors[2], 0.16f, 132),
                    Band(Color.rgb(34, 211, 238), 0.11f, 108),
                    Band(Color.rgb(250, 204, 21), 0.085f, 96),
                    Band(Color.WHITE, 0.032f, 72),
                )
                var offset = w * 0.02f
                val skew = h * 0.42f
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(96, 255, 255, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = h * 0.006f
                }
                bands.forEach { band ->
                    val path = Path().apply {
                        moveTo(offset, 0f)
                        lineTo(offset + w * band.width, 0f)
                        lineTo(offset + w * band.width - skew, h.toFloat())
                        lineTo(offset - skew, h.toFloat())
                        close()
                    }
                    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            offset, 0f, offset - skew, h.toFloat(),
                            argb(band.color, band.alpha), argb(band.color, band.alpha / 3), Shader.TileMode.CLAMP,
                        )
                    }
                    c.drawPath(path, bandPaint)
                    c.drawLine(offset, 0f, offset - skew, h.toFloat(), edge)
                    offset += w * band.width * 1.5f
                }
            }
        }
        finish(c, w, h)
        return bmp
    }

    private data class Band(
        val color: Int,
        val width: Float,
        val alpha: Int,
    )

    private data class WaveSwell(
        val base: Float,
        val amp: Float,
        val cycles: Float,
        val phase: Float,
        val color: Int,
        val alpha: Int,
    )

    private data class MeshSpot(
        val x: Float,
        val y: Float,
        val radius: Float,
        val color: Int,
        val alpha: Int,
    )
}
