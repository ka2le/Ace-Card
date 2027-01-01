package dev.kalle.discgolf

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class HoleSlide(val from: Round, val to: Round, val direction: Int)

/** A hole is one page: its identity, scores and controls travel together. */
@Composable internal fun HoleGallery(
    round: Round,
    store: ScoreStore,
    swipeEnabled: Boolean = true,
    content: @Composable (Round, Boolean, ((Round) -> Round) -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    var offset by remember(round.id) { mutableFloatStateOf(0f) }
    var settling by remember(round.id) { mutableStateOf(false) }
    var slide by remember(round.id) { mutableStateOf<HoleSlide?>(null) }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = with(density) { maxWidth.toPx() }
        // A little movement reveals the neighbour; a deliberate further pull accepts it.
        val threshold = minOf(with(density) { 80.dp.toPx() }, width * .23f)
        fun neighbour(source: Round, direction: Int): Round? = when {
            direction < 0 && source.canAdvance -> source.next()
            direction > 0 && source.hole > 0 -> source.previous()
            else -> null
        }
        fun settle(target: Round?, direction: Int) {
            if (settling) return
            val source = store.book.active?.takeIf { it.id == round.id } ?: return
            settling = true
            // Persist first. A failed write returns to the saved hole instead of displaying a
            // successful navigation; merely peeking never records par or closes a roster.
            if (target != null && target.hole != source.hole) {
                store.round { target }
                if (store.error == null) slide = store.book.active?.let { HoleSlide(source, it, direction) }
            }
            scope.launch {
                try {
                    val destination = if (slide != null) direction * width else 0f
                    animate(offset, destination, animationSpec = tween(
                        durationMillis = if (slide == null) 140 else 180,
                        easing = FastOutSlowInEasing
                    )) { value, _ -> offset = value }
                } finally {
                    offset = 0f
                    slide = null
                    settling = false
                }
            }
        }
        val navigate: ((Round) -> Round) -> Unit = { transform ->
            if (!settling && offset == 0f) {
                store.book.active?.takeIf { it.id == round.id }?.let { source ->
                    val target = transform(source)
                    if (target.hole != source.hole) settle(target, if (target.hole > source.hole) -1 else 1)
                }
            }
        }
        Box(Modifier.fillMaxSize().pointerInput(round.id, width, swipeEnabled) {
            if (!swipeEnabled) return@pointerInput
            detectHorizontalDragGestures(
                onDragCancel = { if (!settling && offset != 0f) settle(null, 0) },
                onDragEnd = {
                    if (!settling && offset != 0f) {
                        val direction = if (offset < 0f) -1 else 1
                        val source = store.book.active?.takeIf { it.id == round.id }
                        settle(if (abs(offset) >= threshold && source != null) neighbour(source, direction) else null, direction)
                    }
                }
            ) { change, amount ->
                if (!settling) {
                    change.consume()
                    val source = store.book.active?.takeIf { it.id == round.id }
                    val proposed = offset + amount
                    val direction = if (proposed < 0f) -1 else 1
                    // The first/finished-last hole has a small resisted pull, not a phantom page.
                    offset = if (source != null && neighbour(source, direction) != null)
                        proposed.coerceIn(-width, width)
                    else (offset + amount * .2f).coerceIn(-threshold * .5f, threshold * .5f)
                }
            }
        }) {
            val displayed = slide?.from ?: round
            val direction = slide?.direction ?: if (offset < 0f) -1 else 1
            val preview = slide?.to ?: if (offset != 0f) neighbour(displayed, direction) else null
            // Keep the current composition in place so scroll position and inline drafts survive
            // a cancelled swipe. The preview has no focus, accessibility or pointer actions.
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = offset }
                .onPreviewKeyEvent { settling }
                .then(if (settling) Modifier.clearAndSetSemantics {} else Modifier)) {
                content(displayed, true, navigate)
            }
            if (preview != null) Box(Modifier.fillMaxSize()
                .graphicsLayer { translationX = offset - direction * width }
                .focusProperties { canFocus = false }
                .clearAndSetSemantics {}) {
                content(preview, false, {})
            }
            // Prevent a tap on a moving +/− control from editing the newly persisted hole.
            if (settling || offset != 0f) Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            })
        }
    }
}
