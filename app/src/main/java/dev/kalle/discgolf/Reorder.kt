package dev.kalle.discgolf

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Hold a row, then drag it up or down. The list's own order changes while dragging, so the row
 * settles exactly where it is let go. Rows also offer Move up / Move down accessibility actions.
 */
class ReorderState(val list: LazyListState, private val keys: () -> List<Any>, private val move: (Int, Int) -> Unit) {
    var enabled = true
    var picked: () -> Unit = {}
    var dragging by mutableStateOf<Any?>(null); private set
    private var center by mutableFloatStateOf(0f)
    val offset: Float get() {
        val current = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == dragging } ?: return 0f
        return center - current.offset - current.size / 2f
    }
    fun start(key: Any): Boolean {
        if (!enabled) return false
        val hit = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key && it.key in keys() } ?: return false
        dragging = hit.key; center = hit.offset + hit.size / 2f
        return true
    }
    fun drag(dy: Float) {
        val key = dragging ?: return
        center += dy
        val items = list.layoutInfo.visibleItemsInfo
        val target = items.firstOrNull { it.key != key && it.key in keys() && center >= it.offset && center < it.offset + it.size } ?: return
        val order = keys()
        val from = order.indexOf(key); val to = order.indexOf(target.key)
        // Layout can still describe the old slots for a frame after a move. Never undo that
        // move against the finger's direction while waiting for the next layout.
        if ((dy < 0 && to < from) || (dy > 0 && to > from)) move(from, to)
    }
    fun end() { dragging = null; center = 0f }
    fun moveBy(key: Any, step: Int) {
        val order = keys(); val from = order.indexOf(key)
        if (from >= 0 && from + step in order.indices) move(from, from + step)
    }
}

@Composable fun rememberReorder(list: LazyListState, keys: List<Any>, move: (Int, Int) -> Unit): ReorderState {
    val currentKeys by rememberUpdatedState(keys)
    val currentMove by rememberUpdatedState(move)
    return remember(list) { ReorderState(list, { currentKeys }, { a, b -> currentMove(a, b) }) }
}

/** Configure the list; each row owns its gesture so the scroll container cannot steal its drag. */
fun Modifier.reorderable(state: ReorderState, enabled: Boolean = true, picked: () -> Unit = {}): Modifier {
    state.enabled = enabled; state.picked = picked
    return this
}

/** Put on each row: lifts the dragged row above its neighbours and follows the finger. */
@Composable fun Modifier.reorderItem(state: ReorderState, key: Any, label: String): Modifier {
    val lifted = state.dragging == key
    return this.pointerInput(state, key) {
        detectDragGesturesAfterLongPress(onDragStart = { if (state.start(key)) state.picked() }, onDragEnd = state::end, onDragCancel = state::end) { change, amount ->
            if (state.dragging == key) { change.consume(); state.drag(amount.y) }
        }
    }.zIndex(if (lifted) 1f else 0f)
        .graphicsLayer { translationY = if (lifted) state.offset else 0f }
        // Every reorderable row is a card, so its shadow follows the card's corners.
        .then(if (lifted) Modifier.shadow(10.dp, Card) else Modifier)
        .semantics {
            customActions = listOf(
                CustomAccessibilityAction((if (AppLanguage.swedish) "Flytta upp $label" else "Move $label up")) { state.moveBy(key, -1); true },
                CustomAccessibilityAction((if (AppLanguage.swedish) "Flytta ned $label" else "Move $label down")) { state.moveBy(key, 1); true })
        }
}

/** Haptic tick when a row is picked up. */
@Composable fun pickedFeedback(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
}
