package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.ui.theme.*
import ru.combogame.yamusicx.ui.components.*

@Composable
fun Player(sample: Sample, art: Art?, select: (Sample) -> Unit, close: () -> Unit) {
    val tint by animateColorAsState(art?.tint ?: Panel, label = "Палитра")
    val shade = lerp(tint, Color.Black, if (tint.luminance() > .22f) .49f else .25f)
    val dismiss = rememberUpdatedState(close)
    val threshold = with(LocalDensity.current) { 54.dp.toPx() }
    // Only the unconsumed drag beyond the top edge dismisses a scrollable player.
    val drag = remember(threshold) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (consumed.y < 0f) pulled = 0f
                if (available.y <= 0f) return Offset.Zero
                pulled += available.y
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldClose = pulled >= threshold
                pulled = 0f
                if (shouldClose) dismiss.value()
                return if (shouldClose) available else Velocity.Zero
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(shade, lerp(shade, tint, .16f), lerp(shade, Color.Black, .26f))
    )).nestedScroll(drag)) {
        val margin = maxWidth * .0444f
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val side = minOf(maxWidth - margin*2, maxHeight*.48f)
        val header = maxOf(top, maxHeight*.102f - 24.dp)
        val start = maxOf(header + 52.dp, maxHeight*.168f)
        val gap = maxOf(0.dp, maxHeight - start - side - bottom - 280.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = margin),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(header))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Control(Icons.Rounded.KeyboardArrowDown, "Свернуть", action = close)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text("Сейчас играет", fontSize = 12.sp, color = Color.White.copy(.7f))
                    Text("Тестовая подборка", fontSize = 13.sp)
                }
                Control(Icons.Outlined.Share, "Поделиться")
            }
            Spacer(Modifier.height(start - header - 48.dp))
            Crossfade(art, label = "Обложка") { Cover(it, sample.title, Modifier.size(side)) }
            Spacer(Modifier.height(20.dp + gap*.17f))
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(sample.title, fontWeight = FontWeight.SemiBold, fontSize = 23.sp)
                    Text(sample.artist, fontSize = 16.sp, color = Color.White.copy(.72f))
                }
                Control(Icons.Rounded.Add, "Добавить", 32)
            }
            Spacer(Modifier.height(27.dp + gap*.04f))
            Box(Modifier.fillMaxWidth().height(24.dp),contentAlignment = Alignment.CenterStart) {
                Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(4.dp).background(Color.White.copy(.35f),CircleShape))
                Box(Modifier.size(21.dp).background(Color.White.copy(.87f),CircleShape))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(32.dp), Arrangement.SpaceBetween,Alignment.CenterVertically) {
                listOf("00:00",sample.duration).forEach { Text(it, fontSize = 12.sp, color = Color.White.copy(.62f)) }
            }
            Spacer(Modifier.height(gap*.19f))
            Row(Modifier.fillMaxWidth().height(76.dp),Arrangement.SpaceBetween,Alignment.CenterVertically) {
                Control(Icons.Rounded.Repeat, "Повтор")
                Control(Icons.Rounded.SkipPrevious, "Предыдущий пример", 34) { select(sample.shift(-1)) }
                Box(Modifier.size(66.dp).background(Color.White.copy(.19f), CircleShape),contentAlignment = Alignment.Center) {
                    Control(Icons.Rounded.PlayArrow, "Воспроизведение", 32)
                }
                Control(Icons.Rounded.SkipNext, "Следующий пример", 34) { select(sample.shift(1)) }
                Control(Icons.Rounded.Shuffle, "Перемешать")
            }
            Spacer(Modifier.height(gap*.57f))
            Row(Modifier.fillMaxWidth().height(48.dp),Arrangement.SpaceBetween) {
                Control(Icons.Rounded.TextFields, "Текст")
                Control(Icons.Rounded.Tune, "Опции")
                Control(Icons.AutoMirrored.Rounded.PlaylistPlay, "Очередь")
                Control(Icons.Rounded.MoreVert, "Меню")
            }
            Spacer(Modifier.height(maxOf(0.dp, bottom - 6.dp)))
        }
    }
}


