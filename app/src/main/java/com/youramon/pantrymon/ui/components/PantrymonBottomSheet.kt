package com.youramon.pantrymon.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal class SheetDismissTracker(
    private val recentGestureWindowMs: Long = 400L
) {
    private var activePointerId: Long? = null
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var maxAbsDeltaX = 0f
    private var maxAbsDeltaY = 0f
    private var dragStartSheetOffsetPx: Float? = null
    private var maxSheetDragDownPx = 0f
    private var lastUpTimeMs = 0L

    fun onPointerDown(pointerId: Long, x: Float, y: Float, sheetOffsetPx: Float?) {
        if (activePointerId == null) {
            activePointerId = pointerId
            startX = x
            startY = y
            lastX = x
            lastY = y
            maxAbsDeltaX = 0f
            maxAbsDeltaY = 0f
            dragStartSheetOffsetPx = sheetOffsetPx
            maxSheetDragDownPx = 0f
        }
    }

    fun onPointerMove(pointerId: Long, x: Float, y: Float, sheetOffsetPx: Float?) {
        if (pointerId != activePointerId) return
        lastX = x
        lastY = y
        val sheetDeltaY = if (sheetOffsetPx != null && dragStartSheetOffsetPx != null) {
            (sheetOffsetPx - dragStartSheetOffsetPx!!).coerceAtLeast(0f)
        } else {
            0f
        }
        maxSheetDragDownPx = maxOf(maxSheetDragDownPx, sheetDeltaY)
        maxAbsDeltaX = maxOf(maxAbsDeltaX, abs(lastX - startX))
        maxAbsDeltaY = maxOf(maxAbsDeltaY, abs((lastY - startY) + sheetDeltaY))
    }

    fun onPointerUp(pointerId: Long, nowMs: Long, sheetOffsetPx: Float?) {
        if (pointerId != activePointerId) return
        val sheetDeltaY = if (sheetOffsetPx != null && dragStartSheetOffsetPx != null) {
            (sheetOffsetPx - dragStartSheetOffsetPx!!).coerceAtLeast(0f)
        } else {
            0f
        }
        maxSheetDragDownPx = maxOf(maxSheetDragDownPx, sheetDeltaY)
        activePointerId = null
        lastUpTimeMs = nowMs
    }

    fun isCurrentlyPredominantlyVerticalDown(
        touchSlopPx: Float,
        sheetOffsetPx: Float? = null
    ): Boolean {
        val sheetDeltaY = if (sheetOffsetPx != null && dragStartSheetOffsetPx != null) {
            (sheetOffsetPx - dragStartSheetOffsetPx!!).coerceAtLeast(0f)
        } else {
            maxSheetDragDownPx
        }
        val netDownY = (lastY - startY) + sheetDeltaY
        val absNetX = abs(lastX - startX)
        return netDownY > touchSlopPx && netDownY >= absNetX * 1.5f
    }

    fun shouldAllowDismiss(
        currentSheetOffsetPx: Float?,
        nowMs: Long,
        requiredDragPx: Float,
        touchSlopPx: Float
    ): Boolean {
        val sheetDeltaY = if (currentSheetOffsetPx != null && dragStartSheetOffsetPx != null) {
            (currentSheetOffsetPx - dragStartSheetOffsetPx!!).coerceAtLeast(0f)
        } else {
            0f
        }
        val effectiveSheetDrag = maxOf(sheetDeltaY, maxSheetDragDownPx)
        val gestureActiveOrRecent = activePointerId != null ||
            (lastUpTimeMs > 0L && (nowMs - lastUpTimeMs) in 0L..recentGestureWindowMs)
        val gestureMovedVertically = maxAbsDeltaY > touchSlopPx || effectiveSheetDrag > 1f

        if (!gestureActiveOrRecent || !gestureMovedVertically) {
            return true
        }

        val netDownY = (lastY - startY) + sheetDeltaY
        val absNetX = abs(lastX - startX)
        return netDownY >= requiredDragPx &&
            netDownY >= absNetX * 1.5f &&
            sheetDeltaY >= requiredDragPx * 0.85f
    }
}

internal fun computeRequiredDismissDragPx(
    sheetHeightPx: Float,
    minDragPx: Float,
    maxDragPx: Float
): Float {
    if (sheetHeightPx <= 0f) return maxDragPx
    val floor = minOf(minDragPx, sheetHeightPx * 0.40f)
    return (sheetHeightPx * 0.35f).coerceIn(floor, maxDragPx)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantrymonBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val minDragPx = with(density) { 130.dp.toPx() }
    val maxDragPx = with(density) { 170.dp.toPx() }
    val touchSlopPx = LocalViewConfiguration.current.touchSlop

    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var sheetStateRef by remember { mutableStateOf<SheetState?>(null) }
    val tracker = remember { SheetDismissTracker() }

    val currentOffset: () -> Float? = {
        runCatching { sheetStateRef?.requireOffset() }.getOrNull()
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target != SheetValue.Hidden) {
                true
            } else {
                val requiredDragPx = computeRequiredDismissDragPx(
                    sheetHeightPx = sheetHeightPx,
                    minDragPx = minDragPx,
                    maxDragPx = maxDragPx
                )
                tracker.shouldAllowDismiss(
                    currentSheetOffsetPx = currentOffset(),
                    nowMs = SystemClock.uptimeMillis(),
                    requiredDragPx = requiredDragPx,
                    touchSlopPx = touchSlopPx
                )
            }
        }
    )
    sheetStateRef = sheetState

    val nestedScrollGuard = remember(tracker, touchSlopPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                return if (available.y > 0f && !tracker.isCurrentlyPredominantlyVerticalDown(touchSlopPx, currentOffset())) {
                    Offset(0f, available.y)
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                return if (available.y > 0f) {
                    Velocity(0f, available.y)
                } else {
                    Velocity.Zero
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .observeSheetPointers(tracker, currentOffset),
                contentAlignment = Alignment.Center
            ) {
                BottomSheetDefaults.DragHandle()
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                .observeSheetPointers(tracker, currentOffset)
                .nestedScroll(nestedScrollGuard)
        ) {
            content()
        }
    }
}

private fun Modifier.observeSheetPointers(
    tracker: SheetDismissTracker,
    currentSheetOffset: () -> Float?
): Modifier = pointerInput(tracker) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val nowMs = SystemClock.uptimeMillis()
            val sheetOffset = currentSheetOffset()
            event.changes.forEach { change ->
                val id = change.id.value
                if (change.pressed && !change.previousPressed) {
                    tracker.onPointerDown(id, change.position.x, change.position.y, sheetOffset)
                } else if (change.pressed) {
                    tracker.onPointerMove(id, change.position.x, change.position.y, sheetOffset)
                } else if (change.previousPressed) {
                    tracker.onPointerMove(id, change.position.x, change.position.y, sheetOffset)
                    tracker.onPointerUp(id, nowMs, sheetOffset)
                }
            }
        }
    }
}
