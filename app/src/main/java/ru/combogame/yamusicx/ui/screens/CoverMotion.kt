package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.combogame.yamusicx.playback.Playback
import kotlin.math.abs
import kotlin.math.sign

// All three layers share one displacement, measured in cover widths. An edge
// stretches gently but never projects a non-existent entry into the queue.
internal fun dragOffset(raw: Float, previous: Boolean, next: Boolean): Float {
    val blocked = if (raw > 0) !previous else !next
    return if (blocked) raw / (2.8f + 6f * abs(raw)) else raw.coerceIn(-1f, 1f)
}

internal fun swipeDirection(distance: Float, speed: Float): Int = when {
    abs(distance) < .045f -> 0
    speed * sign(distance) < -1f -> 0
    abs(distance) >= .23f || speed * sign(distance) >= 1.15f -> -sign(distance).toInt()
    else -> 0
}

internal class CoverMotion(private val scope: CoroutineScope, val enabled: Boolean, val tick: () -> Unit) {
    var offset by mutableFloatStateOf(0f)
        private set
    var pressed by mutableStateOf(false)
    var touch by mutableStateOf(Offset.Zero)
    private var springJob: Job? = null
    private var current: String? = null
    private var previous: String? = null
    private var requested = 0

    fun follow(track: Playback) {
        val id = track.current.mediaId
        if (current != null && id != current) {
            // Rebase without a frame at rest, including a change made by the
            // headset, automatic advance, or a button during a previous spring.
            val step = if (requested != 0) requested else if (previous == id) -1 else 1
            if (enabled) offset = (offset + step).coerceIn(-1f, 1f)
            pressed = false
            requested = 0
            settle()
        }
        current = id
        previous = track.ids.getOrNull(track.controller.previousMediaItemIndex)
    }

    fun drag(value: Float) {
        springJob?.cancel()
        if (enabled) offset = value
    }

    fun settle() {
        springJob?.cancel()
        if (offset == 0f) return
        springJob = scope.launch {
            animate(offset, 0f, animationSpec = spring(dampingRatio = .79f, stiffness = 245f,
                visibilityThreshold = .0007f)) { position, _ -> offset = position }
            offset = 0f
        }
    }

    fun skip(track: Playback, step: Int) {
        val player = track.controller
        val target = if (step > 0) player.nextMediaItemIndex else player.previousMediaItemIndex
        if (player.currentMediaItem?.mediaId != track.current.mediaId || target !in track.ids.indices ||
            target == track.index || track.ids[target] != player.getMediaItemAt(target).mediaId) {
            settle()
            return
        }
        requested = step
        track.move(step > 0)
        tick()
        // Also returns a rejected seek to its origin if the session changed.
        settle()
    }
}

@Composable
internal fun rememberCoverMotion(track: Playback, animated: Boolean): CoverMotion {
    val scope = rememberCoroutineScope()
    val feedback = LocalHapticFeedback.current
    val enabled = animated && android.animation.ValueAnimator.areAnimatorsEnabled()
    val motion = remember(track.controller, enabled, feedback) {
        CoverMotion(scope, enabled) { feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    SideEffect { motion.follow(track) }
    return motion
}

internal fun Modifier.swipeTrack(track: Playback, motion: CoverMotion) =
    pointerInput(track.current.mediaId, track.ids, track.repeat, track.shuffle, motion) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            val span = size.width.coerceAtLeast(1).toFloat()
            val slop = viewConfiguration.touchSlop
            motion.pressed = motion.enabled
            motion.touch = down.position
            var dragging = false
            var base = 0f
            var traveled = 0f
            var step = 0
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val point = event.changes.singleOrNull() ?: break
                    if (point.id != down.id || point.isConsumed) break
                    if (!point.pressed) {
                        if (dragging) {
                            point.consume()
                            velocity.addPosition(point.uptimeMillis, point.position)
                            val speed = velocity.calculateVelocity().x / span
                            step = swipeDirection(traveled, speed)
                        }
                        break
                    }
                    val delta = point.position - down.position
                    if (!dragging) {
                        if (abs(delta.y) > slop && abs(delta.y) >= abs(delta.x)) break
                        if (abs(delta.x) <= slop) continue
                        dragging = true
                        base = motion.offset
                    }
                    point.consume()
                    velocity.addPosition(point.uptimeMillis, point.position)
                    motion.touch = point.position
                    traveled = delta.x / span
                    val player = track.controller
                    motion.drag(dragOffset(base + traveled,
                        player.hasPreviousMediaItem() && player.previousMediaItemIndex != track.index,
                        player.hasNextMediaItem() && player.nextMediaItemIndex != track.index))
                }
            } finally {
                motion.pressed = false
                if (dragging) {
                    if (step == 0) motion.settle() else motion.skip(track, step)
                }
            }
        }
    }
