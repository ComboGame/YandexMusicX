package ru.combogame.yamusicx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.media3.common.Player as Transport

private enum class Mode { Cover, Lyrics, Options, Queue }

@Composable
fun Player(sample: Sample, art: Art?, track: Playback?, info: TrackInfo?, select: (Sample) -> Unit, ui: MusicUi, close: () -> Unit) {
    var hadTrack by remember { mutableStateOf(track != null) }
    LaunchedEffect(track != null) {
        if (track != null) hadTrack = true else if (hadTrack) close()
    }
    var mode by rememberSaveable { mutableStateOf(if(ui.showOptions) Mode.Options else Mode.Cover) }
    LaunchedEffect(Unit) { ui.showOptions=false }
    var menu by remember { mutableStateOf<String?>(null) }
    if (track!=null) menu?.let { id -> ItemMenu(track,id,ui,close) { menu=null } }
    BackHandler(mode!=Mode.Cover) { mode=Mode.Cover }
    fun toggle(next: Mode) { mode=if(mode==next) Mode.Cover else next }

    val cover = if(track!=null) info?.art else art
    val accent = if(ui.look.dynamic) cover?.tint ?: Color(0xff333038) else Panel
    val tint by animateColorAsState(accent,tween(460),label="Палитра")
    val shade = lerp(tint,Color.Black,if(tint.luminance()>.22f) .47f else .26f)
    val context=LocalContext.current
    val song=track?.song
    val title=song?.title ?: info?.title ?: track?.title ?: sample.title
    val artist=if(track==null) sample.artist else song?.artist ?: info?.artist ?: "На устройстве"
    val dismiss = rememberUpdatedState(close)
    val threshold = with(LocalDensity.current) { 54.dp.toPx() }
    var pulled by remember(mode) { mutableFloatStateOf(0f) }
    val slide = animateFloatAsState(pulled, tween(65), label="Сворачивание")
    // Only the unconsumed drag beyond the top edge dismisses a scrollable player.
    val drag = remember(threshold,mode) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                val dy = available.y.coerceAtLeast(-pulled)
                pulled += dy
                return Offset(0f,dy)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y <= 0f) return Offset.Zero
                pulled += available.y
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldClose = pulled >= threshold
                if (shouldClose) dismiss.value() else pulled = 0f
                return if (shouldClose) available else Velocity.Zero
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationY = slide.value }.background(Brush.verticalGradient(
        listOf(shade,lerp(shade,tint,.1f),lerp(shade,Color.Black,.25f))
    ))) {
        if(ui.look.dynamic && android.os.Build.VERSION.SDK_INT>=31 && track!=null) {
            Crossfade(cover,Modifier.matchParentSize(),animationSpec=tween(480),label="Свет обложки") { pic ->
                if(pic!=null) Image(pic.cover,null,Modifier.fillMaxSize().scale(1.35f).blur(75.dp),
                    contentScale=ContentScale.Crop,alpha=.43f)
            }
            Box(Modifier.matchParentSize().background(Color.Black.copy(.19f)))
        }
        val margin=maxWidth*.0444f
        val top=WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottom=maxOf(WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()-4.dp,maxHeight*.02f)
        val header=maxOf(top,maxHeight*.102f-24.dp)
        val start=maxOf(header+52.dp,maxHeight*.168f)
        val controlsGap=(maxHeight*.108f-62.dp).coerceIn(0.dp,38.dp)
        val timeGap=(maxHeight*.067f-48.dp).coerceIn(0.dp,14.dp)
        Column(Modifier.fillMaxSize().padding(bottom=bottom)) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                // Reserve metadata space before sizing the square above the fixed transport.
                val textHeight=with(LocalDensity.current) { maxOf(54.dp,54.sp.toDp()) }
                val badge=if (track?.recording != null) 34.dp else 0.dp
                val side=minOf(maxWidth-margin*2,(maxHeight-start-textHeight-badge-12.dp).coerceAtLeast(100.dp))
                val room=(maxHeight-start-side-textHeight-badge).coerceAtLeast(12.dp)
                when {
                    mode==Mode.Queue && track!=null -> Column(Modifier.fillMaxSize().padding(top=header)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=margin),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Далее",fontWeight=FontWeight.Bold,fontSize=24.sp)
                                Text(track.current.sourceTitle,color=Color.White.copy(.72f),fontSize=15.sp)
                            }
                            Control(Icons.Rounded.Add,"Добавить треки") { ui.tab(1); close() }
                        }
                        QueueList(track,Modifier.fillMaxWidth().weight(1f).padding(top=9.dp),ui,close)
                    }
                    mode==Mode.Options && track!=null -> AudioOptions(ui,track,header,margin)
                    mode==Mode.Lyrics && track!=null -> Column(Modifier.fillMaxSize().padding(horizontal=margin+8.dp).padding(top=header)) {
                        Row(Modifier.fillMaxWidth().pointerInput(Unit) {
                            var distance=0f
                            detectVerticalDragGestures(onDragStart={ distance=0f },onDragEnd={
                                if(distance>threshold) mode=Mode.Cover
                            }) { change,dy -> change.consume(); distance+=dy }
                        }.clickable(onClickLabel="Закрыть текст") { mode=Mode.Cover },
                            verticalAlignment=Alignment.CenterVertically) {
                            TrackCover(cover,title,Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)))
                            Column(Modifier.padding(start=18.dp).weight(1f)) {
                                Text(title,maxLines=1,fontSize=16.sp,lineHeight=21.sp,overflow=TextOverflow.Ellipsis)
                                Text(artist,color=Color.White.copy(.7f),maxLines=1,fontSize=12.sp,lineHeight=17.sp,overflow=TextOverflow.Ellipsis)
                            }
                        }
                        LyricsView(track,Modifier.weight(1f))
                    }
                    else -> Column(Modifier.fillMaxSize().nestedScroll(drag).verticalScroll(rememberScrollState())
                        .padding(horizontal=margin),horizontalAlignment=Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(header))
                        Row(Modifier.fillMaxWidth().height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                            Control(Icons.Rounded.KeyboardArrowDown,"Свернуть",action=close)
                            Column(Modifier.weight(1f).padding(start=22.dp)) {
                                Text("Сейчас играет",fontSize=12.sp,lineHeight=15.sp,color=Color.White.copy(.72f))
                                Text(track?.current?.sourceTitle ?: "Тестовая подборка",fontSize=13.sp,lineHeight=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                            Control(Icons.Outlined.Share,"Поделиться",action=song?.let { { shareSong(context,it) } })
                        }
                        Spacer(Modifier.height(start-header-48.dp))
                        if(track!=null) {
                            Box(Modifier.size(side).swipeTrack(track).clip(RoundedCornerShape(4))
                                .border(1.dp,Color.White.copy(.12f),RoundedCornerShape(4))) {
                                Crossfade(cover,label="Обложка") {
                                    if(it==null && song?.cover!=null) Artwork(song.cover,Modifier.fillMaxSize())
                                    else TrackCover(it,title,Modifier.fillMaxSize())
                                }
                            }
                        } else Crossfade(art,label="Обложка") { Cover(it,sample.title,Modifier.size(side)) }
                        Spacer(Modifier.height(room*.6f))
                        Row(Modifier.fillMaxWidth().heightIn(min=textHeight),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title,Modifier.basicMarquee(),maxLines=1,fontWeight=FontWeight.SemiBold,fontSize=22.sp,lineHeight=30.sp)
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    if(song?.explicit==true) Text(" E ",Modifier.padding(end=5.dp).border(1.dp,Color.White.copy(.65f),RoundedCornerShape(3.dp)),fontSize=11.sp)
                                    Text(track?.message ?: artist,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=16.sp,lineHeight=24.sp,
                                        color=Color.White.copy(.77f),modifier=if(song==null) Modifier else Modifier.clickable {
                                            ui.search(song.artist.substringBefore(",")); close()
                                        })
                                }
                            }
                            if(song!=null) {
                                val liked=song.id in ui.library.likedIds
                                Control(ui.likeIcon(liked),
                                    if(liked) "Убрать из любимых" else "Мне нравится",32) { ui.like(song) }
                            } else if(track!=null) Control(Icons.Rounded.MoreVert,"С файлом",28) { menu=track.ids[track.index] }
                        }
                        track?.recording?.let { RecordingBadge(it) }
                    }
                }
            }
            if(mode==Mode.Cover || mode==Mode.Lyrics || track==null) {
                Column(Modifier.fillMaxWidth().padding(horizontal=margin)) {
                    if(track!=null) {
                        Timeline(track)
                        Spacer(Modifier.height(timeGap))
                        TransportControls(track,ui)
                    } else {
                        Box(Modifier.fillMaxWidth().height(48.dp),contentAlignment=Alignment.CenterStart) {
                            Box(Modifier.padding(horizontal=10.dp).fillMaxWidth().height(4.dp).background(Color.White.copy(.35f),CircleShape))
                            Box(Modifier.size(21.dp).background(Color.White,CircleShape))
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),Arrangement.SpaceBetween) {
                            listOf("00:00",sample.duration).forEach { Text(it,fontSize=12.sp,color=Color.White.copy(.68f)) }
                        }
                        Row(Modifier.fillMaxWidth().height(76.dp),Arrangement.SpaceBetween,Alignment.CenterVertically) {
                            Control(Icons.Rounded.Repeat,"Повтор")
                            Control(Icons.Rounded.SkipPrevious,"Предыдущий пример",34) { select(sample.shift(-1)) }
                            Control(Icons.Rounded.PlayArrow,"Воспроизведение",32)
                            Control(Icons.Rounded.SkipNext,"Следующий пример",34) { select(sample.shift(1)) }
                            Control(Icons.Rounded.Shuffle,"Перемешать")
                        }
                    }
                }
                Spacer(Modifier.height(controlsGap))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=margin).height(48.dp),Arrangement.SpaceBetween) {
                @Composable fun Action(icon: ImageVector, label: String, tab: Mode?, onClick: ()->Unit) {
                    Box(Modifier.size(48.dp).semantics(mergeDescendants=true) {
                        if(tab!=null) selected=mode==tab
                    },contentAlignment=Alignment.Center) {
                        if(mode==tab) Box(Modifier.size(41.dp).background(Color.White.copy(.18f),RoundedCornerShape(12.dp)))
                        Control(icon,label,25,action=if(track!=null) onClick else null)
                    }
                }
                Action(Icons.Rounded.TextFields,"Текст",Mode.Lyrics) { toggle(Mode.Lyrics) }
                Action(Icons.Rounded.Tune,"Опции",Mode.Options) { toggle(Mode.Options) }
                if(track?.station!=null) Action(Icons.Rounded.Sensors,"Волна",Mode.Queue) { toggle(Mode.Queue) }
                else Action(Icons.AutoMirrored.Rounded.PlaylistPlay,"Очередь",Mode.Queue) { toggle(Mode.Queue) }
                Action(Icons.Rounded.MoreVert,"Меню",null) { menu=track?.current?.mediaId }
            }
        }
    }
}

@Composable
private fun TransportControls(track: Playback,ui: MusicUi) {
    val player=track.controller
    Row(Modifier.fillMaxWidth().height(76.dp),Arrangement.SpaceBetween,Alignment.CenterVertically) {
        if(track.station!=null) {
            if(AudioState.waveError!=null) Control(Icons.Rounded.Refresh,"Повторить загрузку Волны") {
                AudioState.retryWave?.invoke()
            } else if(track.song?.batch!=null) Control(Icons.Outlined.ThumbDown,"Не нравится в Волне") {
                AudioState.react?.invoke(track.current.mediaId,false)
                if(player.hasNextMediaItem()) track.move(true)
                else ui.mix(track.station!!,track.current.sourceTitle,true)
            } else Spacer(Modifier.width(48.dp))
        }
        else Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {
            if(track.repeat!=Transport.REPEAT_MODE_OFF) Box(Modifier.size(41.dp).background(Color.White.copy(.17f),RoundedCornerShape(12.dp)))
            Control(if(track.repeat==Transport.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "Повтор") { player.repeatMode=(track.repeat+1)%3 }
        }
        Control(Icons.Rounded.SkipPrevious,"Предыдущий",32) { track.move(false) }
        Box(Modifier.size(66.dp).clip(CircleShape).background(Color.White.copy(.2f))
            .clickable { track.toggle() },contentAlignment=Alignment.Center) {
            if(track.buffering && track.playing) CircularProgressIndicator(Modifier.size(32.dp),color=Color.White,strokeWidth=2.dp)
            Icon(if(track.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if(track.playing) "Пауза" else "Слушать",Modifier.size(if(track.buffering) 20.dp else 30.dp))
        }
        Control(Icons.Rounded.SkipNext,"Следующий",32) {
            if(!player.hasNextMediaItem() && track.station!=null) ui.mix(track.station!!,track.current.sourceTitle,true)
            else track.move(true)
        }
        if(track.station!=null) Spacer(Modifier.width(48.dp))
        else Control(Icons.Rounded.Shuffle,"Перемешать",active=track.shuffle) { player.shuffleModeEnabled=!track.shuffle }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun Timeline(track: Playback) {
    val player = track.controller
    var duration by remember(track.uri, track.ids[track.index]) { mutableLongStateOf(0L) }
    var position by remember(track.uri, track.ids[track.index]) { mutableLongStateOf(0L) }
    var scrub by remember(track.uri, track.ids[track.index]) { mutableStateOf<Float?>(null) }
    LaunchedEffect(player, track.uri, track.ids[track.index]) {
        while (true) {
            duration = player.duration.takeIf { it > 0 } ?: track.song?.duration ?: 0L
            position = player.currentPosition.coerceIn(0, duration)
            delay(300)
        }
    }
    val shown = scrub ?: position.toFloat()
    Slider(value = shown, onValueChange = { scrub = it }, enabled = duration > 0,
        thumb = { Box(Modifier.size(21.dp).background(Color.White, CircleShape)) },
        track = { state ->
            Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(.32f), CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(state.value / state.valueRange.endInclusive)
                    .background(Color.White, CircleShape))
            }
        },
        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        onValueChangeFinished = { scrub?.let { position = it.toLong(); player.seekTo(position) }; scrub = null })
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
        listOf(shown.toLong(), duration).forEach {
            Text("%02d:%02d".format(it/60000, it/1000%60), color = Color.White.copy(.68f), fontSize = 12.sp,lineHeight=20.sp)
        }
    }
}
