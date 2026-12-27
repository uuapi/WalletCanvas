package com.uuapi.walletcanvas.core.artwork

import com.uuapi.walletcanvas.core.model.MosaicRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeRegionMathTest {
    private fun assertRect(expected: MosaicRect, actual: MosaicRect) {
        assertEquals("x", expected.x, actual.x, 1e-4f)
        assertEquals("y", expected.y, actual.y, 1e-4f)
        assertEquals("w", expected.w, actual.w, 1e-4f)
        assertEquals("h", expected.h, actual.h, 1e-4f)
    }

    @Test fun normalize_clamps_into_card_and_enforces_min_side() {
        assertRect(MosaicRect(0f, 0.8f, 0.3f, 0.2f), BadgeRegionMath.normalize(-0.2f, 0.9f, 0.3f, 0.2f))
        assertRect(MosaicRect(0.9f, 0.9f, 0.06f, 0.06f), BadgeRegionMath.normalize(0.9f, 0.9f, 0.02f, 0.01f))
        assertRect(MosaicRect(0.94f, 0.94f, 0.06f, 0.06f), BadgeRegionMath.normalize(1.2f, 1.2f, 0.02f, 0.01f))
        assertRect(MosaicRect(0f, 0f, 1f, 1f), BadgeRegionMath.normalize(0.5f, 0.5f, 2f, 2f))
    }

    @Test fun top_band_matches_the_legacy_fraction_range() {
        assertRect(MosaicRect(0f, 0f, 1f, 0.24f), BadgeRegionMath.topBand(0.24f))
        assertRect(MosaicRect(0f, 0f, 1f, 0.06f), BadgeRegionMath.topBand(0.01f))
        assertRect(MosaicRect(0f, 0f, 1f, 0.6f), BadgeRegionMath.topBand(0.9f))
    }

    @Test fun from_corners_accepts_any_drag_direction_with_a_minimum_side() {
        assertRect(MosaicRect(0.2f, 0.1f, 0.4f, 0.4f), BadgeRegionMath.fromCorners(0.6f, 0.5f, 0.2f, 0.1f))
        assertRect(MosaicRect(0.5f, 0.5f, 0.06f, 0.06f), BadgeRegionMath.fromCorners(0.5f, 0.5f, 0.51f, 0.51f))
    }

    @Test fun moving_slides_the_region_and_clamps_it_inside_the_card() {
        val start = MosaicRect(0.1f, 0.1f, 0.3f, 0.2f)
        assertRect(MosaicRect(0.15f, 0f, 0.3f, 0.2f), BadgeRegionMath.drag(start, BadgeDrag.MOVE, 0.05f, -0.5f))
        assertRect(MosaicRect(0.7f, 0.8f, 0.3f, 0.2f), BadgeRegionMath.drag(start, BadgeDrag.MOVE, 0.9f, 0.9f))
    }

    @Test fun corner_drags_keep_the_opposite_corner_fixed() {
        val start = MosaicRect(0.2f, 0.2f, 0.4f, 0.3f)
        assertRect(MosaicRect(0.15f, 0.25f, 0.45f, 0.25f), BadgeRegionMath.drag(start, BadgeDrag.TOP_LEFT, -0.05f, 0.05f))
        assertRect(MosaicRect(0.2f, 0.2f, 0.5f, 0.4f), BadgeRegionMath.drag(start, BadgeDrag.BOTTOM_RIGHT, 0.1f, 0.1f))
        assertRect(MosaicRect(0.2f, 0.25f, 0.35f, 0.25f), BadgeRegionMath.drag(start, BadgeDrag.TOP_RIGHT, -0.05f, 0.05f))
        assertRect(MosaicRect(0.15f, 0.2f, 0.45f, 0.35f), BadgeRegionMath.drag(start, BadgeDrag.BOTTOM_LEFT, -0.05f, 0.05f))
    }

    @Test fun corner_drags_respect_min_side_and_card_bounds() {
        val start = MosaicRect(0.2f, 0.2f, 0.4f, 0.3f)
        assertRect(MosaicRect(0.54f, 0.44f, 0.06f, 0.06f), BadgeRegionMath.drag(start, BadgeDrag.TOP_LEFT, 0.5f, 0.5f))
        assertRect(MosaicRect(0.2f, 0.2f, 0.8f, 0.8f), BadgeRegionMath.drag(start, BadgeDrag.BOTTOM_RIGHT, 2f, 2f))
        assertRect(MosaicRect(0.2f, 0.2f, 0.06f, 0.3f), BadgeRegionMath.drag(start, BadgeDrag.TOP_RIGHT, -1f, 0f))
    }

    @Test fun hit_test_finds_corner_handles_body_and_outside() {
        val rect = MosaicRect(0.2f, 0.2f, 0.4f, 0.3f)
        assertEquals(BadgeDrag.TOP_LEFT, BadgeRegionMath.hitTest(rect, 205f, 110f, 1000, 500, 30f))
        assertEquals(BadgeDrag.TOP_RIGHT, BadgeRegionMath.hitTest(rect, 598f, 95f, 1000, 500, 30f))
        assertEquals(BadgeDrag.BOTTOM_LEFT, BadgeRegionMath.hitTest(rect, 190f, 245f, 1000, 500, 30f))
        assertEquals(BadgeDrag.BOTTOM_RIGHT, BadgeRegionMath.hitTest(rect, 595f, 245f, 1000, 500, 30f))
        assertEquals(BadgeDrag.MOVE, BadgeRegionMath.hitTest(rect, 400f, 180f, 1000, 500, 30f))
        assertEquals(BadgeDrag.NEW, BadgeRegionMath.hitTest(rect, 50f, 450f, 1000, 500, 30f))
        assertNull(BadgeRegionMath.hitTest(rect, 10f, 10f, 0, 500, 30f))
    }

    @Test fun crop_maps_fractions_to_pixels_inside_the_bitmap() {
        assertEquals(listOf(200, 50, 400, 150), BadgeRegionMath.crop(1000, 500, MosaicRect(0.2f, 0.1f, 0.4f, 0.3f)).toList())
        assertEquals(listOf(0, 0, 1, 1), BadgeRegionMath.crop(1, 1, MosaicRect(0f, 0f, 1f, 1f)).toList())
        val edge = BadgeRegionMath.crop(37, 23, MosaicRect(0.99f, 0.99f, 0.06f, 0.06f))
        assertTrue(edge[0] + edge[2] <= 37)
        assertTrue(edge[1] + edge[3] <= 23)
        assertTrue(edge[2] >= 1 && edge[3] >= 1)
        // Over-sized or negative rects are normalized before cropping.
        assertEquals(listOf(0, 0, 40, 30), BadgeRegionMath.crop(40, 30, MosaicRect(-1f, -1f, 5f, 5f)).toList())
    }
}
