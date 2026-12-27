package com.uuapi.walletcanvas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.uuapi.walletcanvas.core.artwork.BadgeDrag
import com.uuapi.walletcanvas.core.artwork.BadgeRegionMath
import com.uuapi.walletcanvas.core.model.MosaicRect
import kotlin.math.hypot

/**
 * Interactive badge-region picker drawn over the downloaded original card art. Drag inside the
 * box to move it, drag a corner handle to resize it, or drag anywhere outside to draw a fresh
 * box. [onGestureStart] / [onGestureEnd] bracket each drag so the editor records one undo step.
 */
@Composable
internal fun BadgeRegionPicker(
    image: ImageBitmap,
    region: MosaicRect,
    onRegionChange: (MosaicRect) -> Unit,
    onGestureStart: () -> Unit,
    onGestureEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val currentRegion by rememberUpdatedState(region)
    val changeRegion by rememberUpdatedState(onRegionChange)
    val gestureStart by rememberUpdatedState(onGestureStart)
    val gestureEnd by rememberUpdatedState(onGestureEnd)
    val handleSlop = with(LocalDensity.current) { 24.dp.toPx() }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1).toFloat())
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val anchorX = (down.position.x / w).coerceIn(0f, 1f)
                    val anchorY = (down.position.y / h).coerceIn(0f, 1f)
                    val kind = BadgeRegionMath.hitTest(currentRegion, down.position.x, down.position.y, size.width, size.height, handleSlop)
                        ?: BadgeDrag.NEW
                    val downPx = down.position
                    var lastX = anchorX
                    var lastY = anchorY
                    var started = false
                    drag(down.id) { event ->
                        event.consume()
                        val px = event.position
                        val cx = (px.x / w).coerceIn(0f, 1f)
                        val cy = (px.y / h).coerceIn(0f, 1f)
                        if (!started) {
                            // A tap (no real movement) never changes the region or adds undo history.
                            val moved = hypot((px.x - downPx.x).toDouble(), (px.y - downPx.y).toDouble())
                            if (moved >= viewConfiguration.touchSlop) {
                                started = true
                                gestureStart()
                            }
                        }
                        if (started) {
                            val updated = if (kind == BadgeDrag.NEW) {
                                BadgeRegionMath.fromCorners(anchorX, anchorY, cx, cy)
                            } else {
                                BadgeRegionMath.drag(currentRegion, kind, cx - lastX, cy - lastY)
                            }
                            lastX = cx
                            lastY = cy
                            changeRegion(updated)
                        }
                    }
                    if (started) gestureEnd()
                }
            },
    ) {
        Image(
            bitmap = image,
            contentDescription = "原卡面，用于框选徽标区域",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val left = region.x * w
            val top = region.y * h
            val right = (region.x + region.w) * w
            val bottom = (region.y + region.h) * h
            val scrim = Color.Black.copy(alpha = 0.58f)
            // Dim everything except the kept badge region.
            if (top > 0f) drawRect(scrim, Offset(0f, 0f), Size(w, top))
            if (bottom < h) drawRect(scrim, Offset(0f, bottom), Size(w, h - bottom))
            if (left > 0f) drawRect(scrim, Offset(0f, top), Size(left, bottom - top))
            if (right < w) drawRect(scrim, Offset(right, top), Size(w - right, bottom - top))
            val radius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            // Soft dark outline under a crisp white frame keeps the selection readable on light art.
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.45f),
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = radius,
                style = Stroke(width = 4.dp.toPx()),
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = radius,
                style = Stroke(width = 2.dp.toPx()),
            )
            val outer = 9.dp.toPx()
            val inner = 5.5.dp.toPx()
            listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom)).forEach { corner ->
                drawCircle(Color.White, outer, corner)
                drawCircle(accent, inner, corner)
            }
        }
    }
}
