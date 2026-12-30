// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import gg.amshivang.swoop.core.command.TapKind
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/** Touches through `dispatchGesture`, or clicks/long-clicks bounded actionable controls before falling back to touch. */
class GestureDriver(
    private val service: PilotAccessibilityService,
    private val display: DisplayInfo,
    private val cursor: MuseCursor? = service.cursor,
) {
    /** Returns `click_action` or `gesture`, or null when neither went out. */
    suspend fun tap(xDp: Double, yDp: Double, kind: TapKind, node: AccessibilityNodeInfo?): String? {
        val x = display.toPx(xDp)
        val y = display.toPx(yDp)
        fun indicate() {
            val second = if (kind is TapKind.Double) TAP_MS + DOUBLE_GAP_MS else 0L
            cursor?.tap(x, y, (kind as? TapKind.Long)?.ms?.toLong() ?: (second + TAP_MS), second)
        }
        if (node != null && kind != TapKind.Double) {
            findActionableNode(node, x.roundToInt(), y.roundToInt(), kind)?.let { (target, actionId) ->
                if (target.performAction(actionId)) {
                    indicate()
                    return "click_action"
                }
            }
        }
        val gesture = GestureDescription.Builder()
        when (kind) {
            TapKind.Single -> gesture.addStroke(stroke(x, y, x, y, 0, TAP_MS))
            TapKind.Double -> {
                gesture.addStroke(stroke(x, y, x, y, 0, TAP_MS))
                gesture.addStroke(stroke(x, y, x, y, TAP_MS + DOUBLE_GAP_MS, TAP_MS))
            }
            is TapKind.Long -> gesture.addStroke(stroke(x, y, x, y, 0, kind.ms.toLong()))
        }
        return if (dispatch(gesture.build(), onCompleted = ::indicate)) "gesture" else null
    }

    suspend fun swipe(fromX: Double, fromY: Double, toX: Double, toY: Double, durationMs: Long): Boolean {
        val x = display.toPx(fromX)
        val y = display.toPx(fromY)
        val endX = display.toPx(toX)
        val endY = display.toPx(toY)
        val stroke = stroke(x, y, endX, endY, 0, durationMs)
        return dispatch(
            GestureDescription.Builder().addStroke(stroke).build(),
            onAccepted = { cursor?.swipe(x, y, endX, endY, durationMs) },
        )
    }

    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float, start: Long, duration: Long): GestureDescription.StrokeDescription {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        return GestureDescription.StrokeDescription(path, start, duration.coerceAtLeast(1))
    }

    /**
     * Resolves a direct native clickable control or walks up at most [MAX_ANCESTOR_DEPTH] ancestors for a
     * clickable/long-clickable target while skipping large scrollable or WebView root containers.
     */
    private fun findActionableNode(
        node: AccessibilityNodeInfo,
        x: Int,
        y: Int,
        kind: TapKind,
    ): Pair<AccessibilityNodeInfo, Int>? {
        if (kind == TapKind.Single) {
            directNativeClickable(node, x, y)?.let { return it to AccessibilityNodeInfo.ACTION_CLICK }
        }
        val size = display.sizePx()
        val screenArea = size.x.toLong() * size.y.toLong()
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= MAX_ANCESTOR_DEPTH) {
            if (isWebView(current) || current.isScrollable || isScrollableContainer(current)) return null
            val box = Rect().also(current::getBoundsInScreen)
            val area = box.width().toLong() * box.height().toLong()
            val isLargeRoot = depth > 0 && (current.parent == null || (screenArea > 0 && area >= screenArea * 3L / 4L))
            if (!isLargeRoot && !current.isEditable && current.isEnabled && box.contains(x, y)) {
                val actionId = when (kind) {
                    TapKind.Single -> if (current.isClickable && hasAction(current, AccessibilityNodeInfo.ACTION_CLICK)) {
                        AccessibilityNodeInfo.ACTION_CLICK
                    } else null
                    is TapKind.Long -> if (current.isLongClickable && hasAction(current, AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                        AccessibilityNodeInfo.ACTION_LONG_CLICK
                    } else null
                    TapKind.Double -> null
                }
                if (actionId != null) return current to actionId
            }
            current = current.parent
            depth++
        }
        return null
    }

    /** Restricts `performAction(ACTION_CLICK)` to the target node itself when it is a standard Android clickable control. */
    private fun directNativeClickable(node: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val cls = node.className?.toString() ?: return null
        if (cls !in NATIVE_CLICK_CLASSES || !node.isEnabled) return null
        if (!hasAction(node, AccessibilityNodeInfo.ACTION_CLICK)) return null
        val box = Rect().also(node::getBoundsInScreen)
        return if (box.contains(x, y)) node else null
    }

    private fun hasAction(node: AccessibilityNodeInfo, actionId: Int): Boolean =
        node.actionList.any { it.id == actionId }

    private fun isWebView(node: AccessibilityNodeInfo): Boolean {
        val cls = node.className?.toString() ?: return false
        return cls == "android.webkit.WebView" || cls.endsWith(".WebView")
    }

    private fun isScrollableContainer(node: AccessibilityNodeInfo): Boolean =
        node.className?.toString() in SCROLLABLE_CLASSES

    private enum class DispatchOutcome { COMPLETED, CANCELLED, REJECTED }

    private suspend fun dispatch(
        gesture: GestureDescription,
        onAccepted: () -> Unit = {},
        onCompleted: () -> Unit = {},
    ): Boolean {
        val first = dispatchOnce(gesture, onAccepted, onCompleted)
        if (first != DispatchOutcome.REJECTED) return first == DispatchOutcome.COMPLETED
        delay(RETRY_DELAY_MS)
        return dispatchOnce(gesture, onAccepted, onCompleted) == DispatchOutcome.COMPLETED
    }

    private suspend fun dispatchOnce(
        gesture: GestureDescription,
        onAccepted: () -> Unit,
        onCompleted: () -> Unit,
    ): DispatchOutcome = suspendCancellableCoroutine { cont ->
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (cont.isActive) {
                    onCompleted()
                    cont.resume(DispatchOutcome.COMPLETED)
                }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(DispatchOutcome.CANCELLED)
            }
        }
        if (service.dispatchGesture(gesture, callback, null)) {
            onAccepted()
        } else if (cont.isActive) {
            cont.resume(DispatchOutcome.REJECTED)
        }
    }

    private companion object {
        /** A longer touch stroke ensures slower touch pipelines and Compose/WebView targets register taps reliably. */
        const val TAP_MS = 90L
        const val DOUBLE_GAP_MS = 100L
        const val RETRY_DELAY_MS = 80L
        const val MAX_ANCESTOR_DEPTH = 4
        val NATIVE_CLICK_CLASSES = setOf(
            "android.widget.Button",
            "android.widget.ImageButton",
            "android.widget.CheckBox",
            "android.widget.RadioButton",
            "android.widget.Switch",
            "android.widget.ToggleButton",
            "android.widget.CompoundButton",
        )
        val SCROLLABLE_CLASSES = setOf(
            "android.widget.ScrollView",
            "android.widget.HorizontalScrollView",
            "android.widget.ListView",
            "android.widget.GridView",
            "androidx.core.widget.NestedScrollView",
            "androidx.recyclerview.widget.RecyclerView",
            "androidx.viewpager.widget.ViewPager",
            "androidx.viewpager2.widget.ViewPager2",
        )
    }
}
