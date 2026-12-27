package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass.Initial
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import ru.combogame.yamusicx.ui.theme.Appearance
import ru.combogame.yamusicx.ui.theme.Green
import ru.combogame.yamusicx.ui.theme.Muted
import ru.combogame.yamusicx.ui.theme.tabLabels
import kotlin.math.atan2

internal val GlassSecondary = Color(0xFFD3DCE6)
internal val Appearance.panelShape: Shape get() = if (docked) RectangleShape else RoundedCornerShape(25.dp)

internal fun Modifier.navigationSurface(haze: HazeState, look: Appearance): Modifier {
    val shape = look.panelShape
    val color = when (look.panelStyle) {
        0 -> Color(0xFF09090A)
        2 -> Color(0x8709090A)
        else -> Color(0xB309090A)
    }
    return clip(shape).then(if (look.blurPanel) Modifier.hazeEffect(haze) {
        backgroundColor = Color.Black
        blurRadius = 25.dp
    } else Modifier).background(color).border(1.dp, Color.White.copy(if (look.glass) .26f else .085f), shape)
}

private val gap = 4.dp

private class Pull(val origin: Offset, val width: Float) {
    var point by mutableStateOf(origin)
    var hover by mutableStateOf<Int?>(null)
    var released by mutableStateOf(false)
}

@Composable
internal fun NavigationTabs(look: Appearance, tab: Int, unit: Float, onSelect: (Int) -> Unit) {
    val tabs = look.tabs
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val feedback = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    var pull by remember(tabs, rtl) { mutableStateOf<Pull?>(null) }
    val animated = look.animations && android.animation.ValueAnimator.areAnimatorsEnabled()
    val gestures = Modifier.pointerInput(tabs, rtl) {
        awaitEachGesture {
            // Let selectable handle taps, keyboard and accessibility. Only intercept after a hold.
            val down = awaitFirstDown(pass = Initial)
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var waiting = true
                while (waiting) {
                    val change = awaitPointerEvent(Initial).changes.singleOrNull()
                    waiting = change != null && change.id == down.id && change.pressed && !change.isConsumed &&
                        (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
                }
                true
            }
            if (ended == true) return@awaitEachGesture

            val space = gap.roundToPx().toFloat()
            val stride = (size.width + space) / tabs.size
            val h = size.height.toFloat()
            fun center(slot: Int) = Offset((slot + .5f) * stride - space / 2f, h / 2f)
            fun slot(x: Float) = ((x + space / 2f) / stride).toInt().coerceIn(tabs.indices)
            fun tabAt(x: Float) = tabs[if (rtl) tabs.lastIndex - slot(x) else slot(x)]
            val start = slot(down.position.x)
            val glass = Pull(center(start), stride - space)
            glass.hover = tabAt(down.position.x)
            pull = glass
            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
            var landing = start
            try {
                while (true) {
                    val event = awaitPointerEvent(Initial)
                    val finger = event.changes.singleOrNull()
                    if (finger == null || finger.id != down.id || finger.isConsumed) {
                        event.changes.forEach { it.consume() }
                        break
                    }
                    finger.consume()
                    val at = finger.position
                    val limit = at.x.coerceIn(center(0).x, center(tabs.lastIndex).x)
                    val over = at - Offset(limit, h / 2f)
                    glass.point = Offset(limit, h / 2f) + over / (1f + over.getDistance() / (h * 1.4f))
                    val inside = at.x in 0f..size.width.toFloat() && at.y in 0f..h
                    val target = if (inside) tabAt(at.x) else null
                    if (target != null && target != glass.hover) {
                        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    glass.hover = target
                    if (!finger.pressed) {
                        if (target != null) {
                            landing = slot(at.x)
                            select(target)
                        }
                        break
                    }
                }
            } finally {
                glass.point = center(landing)
                glass.released = true
            }
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 8.dp * unit)
        .height(maxOf(48.dp, 51.dp * unit)).then(gestures)) {
        val glass = pull
        if (glass != null) key(glass) {
            ElasticGlass(glass, animated, Modifier.matchParentSize()) { pull = null }
        }
        val icons = remember { listOf(Icons.Outlined.Home, Icons.Rounded.Search, Icons.Rounded.Sensors,
            Icons.Outlined.MusicNote, Icons.Outlined.AccountCircle) }
        val holding = glass != null && !glass.released
        Row(Modifier.fillMaxSize().selectableGroup(), Arrangement.spacedBy(gap)) {
            tabs.forEach { index ->
                val selected = index == tab
                val highlight by animateColorAsState(
                    if (selected && look.highlight && !holding) Green.copy(.18f) else Color.Transparent,
                    if (animated) spring() else snap(), label = "Активная вкладка"
                )
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                    .background(highlight).selectable(selected, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center) {
                    val tint = when {
                        holding && glass?.hover == index -> lerp(Green, Color.White, .55f)
                        selected -> Green
                        else -> Muted
                    }
                    Icon(icons[index], tabLabels[index], tint = tint, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
private fun ElasticGlass(glass: Pull, animated: Boolean, modifier: Modifier, onSettled: () -> Unit) {
    val lift = remember { Animatable(0f) }
    LaunchedEffect(glass.released, animated) {
        val target = if (glass.released) 0f else 1f
        if (animated) lift.animateTo(target, spring(.65f, if (glass.released) 175f else 550f))
        else lift.snapTo(target)
        if (glass.released) onSettled()
    }
    // A faster leading edge follows the finger. The trailing edge stays slightly
    // tethered to the pressed tab, even when the finger stops moving.
    val delta = glass.point - glass.origin
    val trail = if (glass.released) glass.point else
        glass.point - delta * (.52f / (1f + delta.getDistance() / glass.width))
    val head by animateOffsetAsState(glass.point, if (animated) spring(.74f, 1450f) else snap(), label = "Край")
    val tail by animateOffsetAsState(trail, if (animated) spring(.62f, 285f) else snap(), label = "Шлейф")
    val accent = Green
    Canvas(modifier) {
        val strength = lift.value.coerceIn(0f, 1.12f)
        if (strength <= 0f) return@Canvas
        val h = size.height
        val w = glass.width.coerceAtMost(h * 1.6f)
        val vector = head - tail
        val length = vector.getDistance()
        val stretch = (length / h).coerceAtMost(.85f)
        val center = head - vector * (.5f * stretch * h / length.coerceAtLeast(1f))
        val angle = atan2(vector.y, vector.x) * 57.29578f
        val pill = Size(w, h) * (1f + .12f * strength)
        val corner = CornerRadius(pill.height * .44f)
        val top = Offset(-pill.width / 2, -pill.height / 2)
        val edge = Brush.linearGradient(listOf(Color.White.copy(.91f), accent.copy(.15f),
            Color.White.copy(.68f)), top, -top)
        val fill = Brush.verticalGradient(listOf(Color.White.copy(.42f), accent.copy(.22f),
            accent.copy(.12f), Color.White.copy(.29f)), top.y, -top.y)
        val alpha = strength.coerceAtMost(1f)
        withTransform({
            translate(center.x, center.y)
            rotate(angle, Offset.Zero)
            scale(1f + stretch * h / w, 1f - .2f * stretch, Offset.Zero)
            rotate(-angle, Offset.Zero)
        }) {
            drawRoundRect(Color.Black.copy(.35f * alpha), top, pill, corner)
            drawRoundRect(fill, top, pill, corner, alpha)
            drawRoundRect(edge, top, pill, corner, alpha * .14f, Stroke(5.dp.toPx()))
            drawRoundRect(edge, top, pill, corner, alpha, Stroke(1.dp.toPx()))
        }
    }
}
