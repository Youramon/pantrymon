package com.youramon.pantrymon

import com.youramon.pantrymon.ui.components.SheetDismissTracker
import com.youramon.pantrymon.ui.components.computeRequiredDismissDragPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomSheetDismissPolicyTest {

    @Test
    fun `allows scrim tap and programmatic or accessibility dismiss without vertical drag`() {
        val tracker = SheetDismissTracker()
        assertTrue(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 0f,
                nowMs = 1_000L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `allows simple tap inside sheet without drag`() {
        val tracker = SheetDismissTracker()
        tracker.onPointerDown(pointerId = 1L, x = 200f, y = 300f, sheetOffsetPx = 100f)
        tracker.onPointerUp(pointerId = 1L, nowMs = 1_080L, sheetOffsetPx = 100f)

        assertTrue(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 100f,
                nowMs = 1_100L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `blocks diagonal swipe when user tries to scroll horizontally and drifts down`() {
        val tracker = SheetDismissTracker()
        tracker.onPointerDown(pointerId = 1L, x = 300f, y = 500f, sheetOffsetPx = 100f)
        tracker.onPointerMove(pointerId = 1L, x = 150f, y = 580f, sheetOffsetPx = 160f)

        // dx = 150, netDownY = 80 + 60 = 140 (< 150 * 1.5 = 225)
        assertFalse(tracker.isCurrentlyPredominantlyVerticalDown(touchSlopPx = 24f, sheetOffsetPx = 160f))

        tracker.onPointerUp(pointerId = 1L, nowMs = 1_200L, sheetOffsetPx = 160f)
        assertFalse(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 160f,
                nowMs = 1_220L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `blocks short downward swipe that does not meet deliberate distance threshold`() {
        val tracker = SheetDismissTracker()
        tracker.onPointerDown(pointerId = 1L, x = 200f, y = 400f, sheetOffsetPx = 100f)
        tracker.onPointerMove(pointerId = 1L, x = 204f, y = 480f, sheetOffsetPx = 240f)
        // netDownY = 80 + 140 = 220 (< required 400)
        assertTrue(tracker.isCurrentlyPredominantlyVerticalDown(touchSlopPx = 24f, sheetOffsetPx = 240f))
        tracker.onPointerUp(pointerId = 1L, nowMs = 1_150L, sheetOffsetPx = 240f)

        assertFalse(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 240f,
                nowMs = 1_160L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `blocks dismiss if user dragged far down then pulled back up`() {
        val tracker = SheetDismissTracker()
        tracker.onPointerDown(pointerId = 1L, x = 200f, y = 300f, sheetOffsetPx = 100f)
        tracker.onPointerMove(pointerId = 1L, x = 202f, y = 450f, sheetOffsetPx = 500f)
        tracker.onPointerMove(pointerId = 1L, x = 202f, y = 310f, sheetOffsetPx = 180f)
        tracker.onPointerUp(pointerId = 1L, nowMs = 1_300L, sheetOffsetPx = 180f)

        assertFalse(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 180f,
                nowMs = 1_310L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `allows clear straight downward pull past required threshold`() {
        val tracker = SheetDismissTracker()
        tracker.onPointerDown(pointerId = 1L, x = 200f, y = 300f, sheetOffsetPx = 100f)
        tracker.onPointerMove(pointerId = 1L, x = 215f, y = 360f, sheetOffsetPx = 480f)
        // netDownY = 60 + 380 = 440 >= 400; sheetDeltaY = 380 >= 340; absNetX = 15 (440 >= 22.5)
        assertTrue(tracker.isCurrentlyPredominantlyVerticalDown(touchSlopPx = 24f, sheetOffsetPx = 480f))
        tracker.onPointerUp(pointerId = 1L, nowMs = 1_250L, sheetOffsetPx = 480f)

        assertTrue(
            tracker.shouldAllowDismiss(
                currentSheetOffsetPx = 480f,
                nowMs = 1_260L,
                requiredDragPx = 400f,
                touchSlopPx = 24f
            )
        )
    }

    @Test
    fun `computeRequiredDismissDragPx scales proportionally for short and tall sheets`() {
        assertEquals(510f, computeRequiredDismissDragPx(sheetHeightPx = 0f, minDragPx = 390f, maxDragPx = 510f), 0.01f)
        assertEquals(510f, computeRequiredDismissDragPx(sheetHeightPx = 1800f, minDragPx = 390f, maxDragPx = 510f), 0.01f)
        assertEquals(420f, computeRequiredDismissDragPx(sheetHeightPx = 1200f, minDragPx = 390f, maxDragPx = 510f), 0.01f)
        // Short sheet (500px): floor = min(390, 200) = 200 -> 500 * 0.35 = 175 -> clamped to 200
        assertEquals(200f, computeRequiredDismissDragPx(sheetHeightPx = 500f, minDragPx = 390f, maxDragPx = 510f), 0.01f)
    }
}
