package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.Panel
import kotlin.math.abs

internal data class CoverPage(
    val slot: Int,
    val key: String,
    val song: Song?,
    val title: String,
    val artist: String,
    val art: Art?
)

// Keep only the visible page and its neighbours. A preview stays in composition
// as it becomes current, until the full-resolution image replaces it.
@Composable
internal fun coverPages(track: Playback, current: TrackInfo?, preview: Boolean): List<CoverPage> {
    val context = LocalContext.current
    val slots = buildList {
        val player = track.controller
        if (preview && player.previousMediaItemIndex in track.items.indices && player.previousMediaItemIndex != track.index)
            add(-1 to player.previousMediaItemIndex)
        add(0 to track.index)
        if (preview && player.nextMediaItemIndex in track.items.indices && player.nextMediaItemIndex != track.index)
            add(1 to player.nextMediaItemIndex)
    }
    val pages = mutableMapOf<Int, CoverPage>()
    for ((slot, i) in slots.distinctBy { it.second }) {
        val item = track.items[i]
        val uri = item.requestMetadata.mediaUri
        key(item.mediaId, uri) {
            val song = remember(item) { item.asSong() }
            var saved by remember { mutableStateOf<TrackInfo?>(null) }
            val active = slot == 0
            LaunchedEffect(active, current.takeIf { active }) {
                if (active) {
                    if (current != null && (current.art != null || saved == null)) saved = current
                } else if (saved == null || (saved?.art == null && song?.cover != null)) {
                    saved = when {
                        song?.cover != null -> TrackInfo(song.title, song.artist, loadArtwork(context, song.cover, true))
                        song == null && uri != null -> withContext(Dispatchers.IO) { readInfo(context, uri) }
                        else -> null
                    }
                }
            }
            val info = if (active) current ?: saved else saved
            pages[i] = CoverPage(slot, item.mediaId, song, song?.title ?: info?.title ?: track.titles[i],
                song?.artist ?: info?.artist ?: "На устройстве", info?.art ?: saved?.art)
        }
    }
    return slots.map { (slot, i) -> pages.getValue(i).copy(slot = slot) }
}

@Composable
internal fun BoxScope.PlayerBackdrop(pages: List<CoverPage>, motion: CoverMotion?, dynamic: Boolean) {
    if (!dynamic) {
        Box(Modifier.matchParentSize().background(Panel))
        return
    }
    val tints = pages.map { page ->
        key(page.key, page.slot.takeIf { pages.count { p -> p.key == page.key } > 1 }) {
            val hue = (page.title.hashCode() and 0xffff) % 360f
            val base = page.art?.tint ?: Color.hsv(hue, .45f, .52f)
            page.slot to animateColorAsState(base, tween(if (motion?.enabled == true) 260 else 0), label = "Палитра")
        }
    }.toMap()
    Box(Modifier.matchParentSize().drawBehind {
        val x = motion?.offset ?: 0f
        val center = tints.getValue(0).value
        val other = tints[if (x > 0) -1 else 1]?.value ?: center
        val tint = lerp(center, other, abs(x).coerceAtMost(1f))
        val shade = lerp(tint, Color.Black, (.20f + tint.luminance() * .75f).coerceAtMost(.72f))
        drawRect(Brush.verticalGradient(listOf(shade, lerp(shade, tint, .12f), lerp(shade, Color.Black, .52f))))
    })
    if (android.os.Build.VERSION.SDK_INT >= 31 && motion != null) {
        for (page in pages) {
            val art = page.art ?: continue
            Image(art.cover, null, Modifier.matchParentSize().graphicsLayer {
                val x = page.slot + motion.offset
                alpha = .40f * (1f - abs(x)).coerceAtLeast(0f)
                translationX = size.width * x * .12f
                scaleX = 1.4f
                scaleY = 1.4f
            }.blur(70.dp), contentScale = ContentScale.Crop)
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(.19f)))
    }
}

@Composable
internal fun PlayerCovers(track: Playback, pages: List<CoverPage>, motion: CoverMotion, side: Dp) {
    val pressure = animateFloatAsState(if (motion.pressed) 1f else 0f,
        spring(dampingRatio = .78f, stiffness = 505f), label = "Касание обложки")
    val shape = RoundedCornerShape(4)
    Box(Modifier.size(side).swipeTrack(track, motion)) {
        for (page in pages) {
            val active = page.slot == 0
            Box(Modifier.fillMaxSize().then(if (active) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer {
                    val x = page.slot + motion.offset
                    val distance = abs(x).coerceAtMost(1f)
                    val press = pressure.value * (1f - distance)
                    translationX = x * size.width * 1.075f
                    translationY = distance * size.height * .042f
                    rotationZ = x * 5.2f
                    rotationY = x * -11f + press * (motion.touch.x / size.width - .5f) * 7f
                    rotationX = press * (.5f - motion.touch.y / size.height) * 7f
                    cameraDistance = 13f * density
                    scaleX = 1f - .105f * distance - .029f * press
                    scaleY = scaleX
                    alpha = ((1f - distance) * 7f).coerceAtMost(1f)
                    shadowElevation = (8f + 13f * press) * density
                    this.shape = shape
                    clip = true
                }.border(1.dp, Color.White.copy(.14f), shape).drawWithContent {
                    drawContent()
                    val distance = abs(page.slot + motion.offset).coerceAtMost(1f)
                    if (distance > 0f) drawRect(Color.Black.copy(.27f * distance))
                    if (pressure.value > 0f && active) {
                        val point = motion.touch - Offset(motion.offset * size.width, 0f)
                        drawRect(Brush.radialGradient(listOf(Color.White.copy(.15f * pressure.value), Color.Transparent),
                            point, size.width * .68f))
                    }
                }) {
                TrackCover(page.art, page.title, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun PlayerLabels(
    pages: List<CoverPage>, motion: CoverMotion?, error: String?, modifier: Modifier, open: (Song) -> Unit
) {
    Box(modifier.clipToBounds()) {
        for (page in pages) {
            val active = page.slot == 0
            Column(Modifier.fillMaxWidth().then(if (active) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer {
                    val x = page.slot + (motion?.offset ?: 0f)
                    translationX = size.width * x * .32f
                    alpha = (1f - abs(x) * 1.72f).coerceIn(0f, 1f)
                }) {
                Text(page.title, if (active) Modifier.basicMarquee() else Modifier, maxLines = 1,
                    fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 30.sp,
                    overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (page.song?.explicit == true) { ExplicitBadge(); Spacer(Modifier.width(6.dp)) }
                    val clickable = active && page.song != null && error == null
                    Text(if (active) error ?: page.artist else page.artist, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontSize = 16.sp, lineHeight = 24.sp,
                        color = Color.White.copy(.78f), modifier = if (!clickable) Modifier else Modifier.clickable(
                            role = Role.Button, onClickLabel = "Открыть исполнителя") { open(requireNotNull(page.song)) })
                }
            }
        }
    }
}
