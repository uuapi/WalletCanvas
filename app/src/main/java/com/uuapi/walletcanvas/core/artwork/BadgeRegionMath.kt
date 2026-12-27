package com.uuapi.walletcanvas.core.artwork

import com.uuapi.walletcanvas.core.model.MosaicRect

/** Which part of a badge region a drag gesture grabbed. */
enum class BadgeDrag { MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, NEW }

/**
 * Pure geometry for the manual "keep original badge region" selection. Every coordinate is a
 * fraction of the card (0..1), so the same math drives the on-screen picker and the composer.
 */
object BadgeRegionMath {
    /** Smallest allowed side of a selected region, as a fraction of the card. */
    const val MIN_SIDE = 0.06f

    /** Clamps a rect into the card and enforces the minimum side, keeping it fully inside. */
    fun normalize(x: Float, y: Float, w: Float, h: Float): MosaicRect {
        val ww = w.coerceIn(MIN_SIDE, 1f)
        val hh = h.coerceIn(MIN_SIDE, 1f)
        val xx = x.coerceIn(0f, 1f - ww)
        val yy = y.coerceIn(0f, 1f - hh)
        return MosaicRect(xx, yy, ww, hh)
    }

    /** The classic full-width top band used before a manual region was picked. */
    fun topBand(fraction: Float): MosaicRect =
        normalize(0f, 0f, 1f, fraction.coerceIn(0.06f, 0.6f))

    /** Builds a normalized rect from two corner fractions (a fresh drag in any direction). */
    fun fromCorners(x0: Float, y0: Float, x1: Float, y1: Float): MosaicRect {
        val left = minOf(x0, x1).coerceIn(0f, 1f)
        val right = maxOf(x0, x1).coerceIn(0f, 1f)
        val top = minOf(y0, y1).coerceIn(0f, 1f)
        val bottom = maxOf(y0, y1).coerceIn(0f, 1f)
        return normalize(left, top, maxOf(right - left, MIN_SIDE), maxOf(bottom - top, MIN_SIDE))
    }

    /**
     * Applies a drag of (dx, dy) fractions. MOVE slides the whole rect inside the card; corner
     * handles move one edge pair while the opposite corner stays put and the minimum side holds.
     */
    fun drag(rect: MosaicRect, kind: BadgeDrag, dx: Float, dy: Float): MosaicRect {
        val r = normalize(rect.x, rect.y, rect.w, rect.h)
        return when (kind) {
            BadgeDrag.MOVE -> normalize(r.x + dx, r.y + dy, r.w, r.h)
            BadgeDrag.TOP_LEFT -> {
                val right = r.x + r.w
                val bottom = r.y + r.h
                val left = (r.x + dx).coerceIn(0f, right - MIN_SIDE)
                val top = (r.y + dy).coerceIn(0f, bottom - MIN_SIDE)
                normalize(left, top, right - left, bottom - top)
            }
            BadgeDrag.TOP_RIGHT -> {
                val left = r.x
                val bottom = r.y + r.h
                val right = (r.x + r.w + dx).coerceIn(left + MIN_SIDE, 1f)
                val top = (r.y + dy).coerceIn(0f, bottom - MIN_SIDE)
                normalize(left, top, right - left, bottom - top)
            }
            BadgeDrag.BOTTOM_LEFT -> {
                val right = r.x + r.w
                val top = r.y
                val left = (r.x + dx).coerceIn(0f, right - MIN_SIDE)
                val bottom = (r.y + r.h + dy).coerceIn(top + MIN_SIDE, 1f)
                normalize(left, top, right - left, bottom - top)
            }
            BadgeDrag.BOTTOM_RIGHT -> {
                val left = r.x
                val top = r.y
                val right = (r.x + r.w + dx).coerceIn(left + MIN_SIDE, 1f)
                val bottom = (r.y + r.h + dy).coerceIn(top + MIN_SIDE, 1f)
                normalize(left, top, right - left, bottom - top)
            }
            BadgeDrag.NEW -> fromCorners(r.x, r.y, r.x + dx, r.y + dy)
        }
    }

    /** Which drag a touch at pixel (px, py) on a w×h frame should start; null = outside. */
    fun hitTest(rect: MosaicRect, px: Float, py: Float, w: Int, h: Int, slopPx: Float): BadgeDrag? {
        if (w <= 0 || h <= 0) return null
        val left = rect.x * w
        val top = rect.y * h
        val right = (rect.x + rect.w) * w
        val bottom = (rect.y + rect.h) * h
        val nearLeft = kotlin.math.abs(px - left) <= slopPx
        val nearRight = kotlin.math.abs(px - right) <= slopPx
        val nearTop = kotlin.math.abs(py - top) <= slopPx
        val nearBottom = kotlin.math.abs(py - bottom) <= slopPx
        return when {
            nearLeft && nearTop -> BadgeDrag.TOP_LEFT
            nearRight && nearTop -> BadgeDrag.TOP_RIGHT
            nearLeft && nearBottom -> BadgeDrag.BOTTOM_LEFT
            nearRight && nearBottom -> BadgeDrag.BOTTOM_RIGHT
            px in left..right && py in top..bottom -> BadgeDrag.MOVE
            else -> BadgeDrag.NEW
        }
    }

    /** Pixel crop [left, top, width, height] of [rect] inside a bitmap of the given size. */
    fun crop(bitmapW: Int, bitmapH: Int, rect: MosaicRect): IntArray {
        val r = normalize(rect.x, rect.y, rect.w, rect.h)
        val left = (r.x * bitmapW).toInt().coerceIn(0, bitmapW - 1)
        val top = (r.y * bitmapH).toInt().coerceIn(0, bitmapH - 1)
        val right = ((r.x + r.w) * bitmapW).toInt().coerceIn(left + 1, bitmapW)
        val bottom = ((r.y + r.h) * bitmapH).toInt().coerceIn(top + 1, bitmapH)
        return intArrayOf(left, top, right - left, bottom - top)
    }
}
