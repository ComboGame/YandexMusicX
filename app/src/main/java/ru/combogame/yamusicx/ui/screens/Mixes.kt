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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*

import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import kotlin.math.hypot

internal fun MusicUi.waveAction() {
    val failed=library.failedWave
    when {
        failed!=null -> mix(failed.first,failed.second,true)
        AudioState.waveError!=null && local.playback?.station==library.mix -> AudioState.retryWave?.invoke()
        else -> mix()
    }
}

internal fun MusicUi.playStation(id:String,name:String=stations[id] ?: library.mixName) {
    val current=local.playback
    if(current?.station==id && current.playing && !current.failed) {
        library.cancelMix()
        return
    }
    mix(id,name,restart=current?.station!=id || current.failed || library.failedWave?.first==id)
}

@Composable
internal fun WavePage(ui:MusicUi,top:Dp,bottom:Dp,screenHeight:Dp,origin:Offset?,preview:String,
                      artwork:State<WaveArtwork?>,onPreview:(String)->Unit) {
    val lib=ui.library
    val guest=lib.uid==null
    val key=if(guest) preview else lib.starting ?: lib.failedWave?.first ?: lib.mix
    val track=ui.local.playback?.takeIf { !guest && it.station==key }
    val song=track?.song
    val failed=lib.failedWave!=null || (track!=null && (AudioState.waveError!=null || track.failed))
    val palette=waveColors(key,song?.id,if(song!=null) ui.local.info?.art else null)
    val ink by animateColorAsState(palette.a,tween(if(ui.look.animations) 550 else 0),label="Цвет волны")
    val list=rememberLazyListState()
    val scope=rememberCoroutineScope()
    val motion=ui.look.animations && android.animation.ValueAnimator.areAnimatorsEnabled()
    val start=remember { if(motion) origin else null }
    val enter=remember { Animatable(if(start==null) 1f else 0f) }
    LaunchedEffect(start) {
        if(start!=null) {
            list.scrollToItem(0)
            enter.animateTo(1f,tween(820,easing=LinearEasing))
        }
    }
    fun choose(id:String,name:String=stations.getValue(id)) {
        if(guest) onPreview(id) else ui.playStation(id,name)
        scope.launch { if(motion) list.animateScrollToItem(0) else list.scrollToItem(0) }
    }
    val aperture=remember { Path() }
    LazyColumn(state=list,modifier=Modifier.fillMaxSize().drawWithContent {
        val p=enter.value
        if(start==null || p>=.8f) drawContent() else {
            val range=hypot(size.width,size.height)
            val r=18.dp.toPx()+range*FastOutSlowInEasing.transform(p/.8f)
            aperture.reset()
            aperture.addOval(Rect(start,r))
            clipPath(aperture) { this@drawWithContent.drawContent() }
            drawCircle(ink.copy(.34f),r,start,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            drawCircle(ink.copy(.11f),r*.92f,start,style=androidx.compose.ui.graphics.drawscope.Stroke(r*.16f))
        }
    }.background(Color.Black),contentPadding=PaddingValues(bottom=bottom)) {
        item("wave") {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                // Leave room for the category selector and a labelled row above the floating bar.
                val height=(screenHeight-bottom-150.dp).coerceIn(404.dp,760.dp)
                Box(Modifier.fillMaxWidth().heightIn(min=height).graphicsLayer {
                    val t=FastOutSlowInEasing.transform(enter.value)
                    scaleX=.12f+t*.88f+.22f*kotlin.math.sin(t*3.14159f)
                    scaleY=scaleX
                    if(start!=null) translationY=(start.y-size.height*.5f)*(1f-t)
                },contentAlignment=Alignment.Center) {
                    WaveSilk(key,motion,Modifier.matchParentSize(),
                        songId=song?.id,playing=track?.playing==true && !track.buffering,colors=palette)
                    val lowInset = if(key!=PERSONAL) 40.dp else 8.dp
                    Box(Modifier.padding(top=top+46.dp,bottom=lowInset),contentAlignment=Alignment.Center) {
                        if(track!=null && song!=null) {
                            WaveTransport(ui,track,song,ink,failed,height-top-46.dp-lowInset,artwork.value,motion)
                        } else {
                            Row(Modifier.clip(CircleShape).background(Color.White)
                                .clickable(enabled=!lib.waveBusy,role=Role.Button) { if(guest) ui.signIn() else ui.waveAction() }
                                .heightIn(min=54.dp).padding(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                if(lib.waveBusy) CircularProgressIndicator(Modifier.size(21.dp),color=Color.Black,strokeWidth=2.dp)
                                else Icon(Icons.Rounded.PlayArrow,null,Modifier.size(27.dp),tint=Color.Black)
                                Text(when {
                                    guest -> "Войти с Яндекс ID"
                                    lib.waveBusy -> "Подбираем треки"
                                    failed -> "Повторить"
                                    else -> "Слушать"
                                },color=Color.Black,fontSize=16.sp,fontWeight=FontWeight.Bold)
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.TopCenter).padding(top=top).fillMaxWidth()
                        .padding(horizontal=12.dp),contentAlignment=Alignment.Center) {
                        IconButton(onClick={ ui.tab(0) },modifier=Modifier.align(Alignment.CenterStart)) {
                            Icon(Icons.Rounded.KeyboardArrowDown,"На главную",Modifier.size(28.dp))
                        }
                        Text("Моя волна",Modifier.padding(horizontal=52.dp).semantics { heading() },
                            color=if(song!=null) ink else Color.White,fontSize=if(song!=null) 17.sp else 21.sp,
                            fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,
                            style=LocalTextStyle.current.copy(shadow=Shadow(Color.Black,blurRadius=14f)))
                        IconButton(onClick={ lib.mixesOpen=true },modifier=Modifier.align(Alignment.CenterEnd)) {
                            Icon(Icons.Rounded.Tune,"Настроить волну",Modifier.size(25.dp))
                        }
                    }
                    if(key!=PERSONAL) {
                        Row(Modifier.align(Alignment.BottomCenter).clip(CircleShape)
                            .background(Color.Black.copy(.66f)).clickable { choose(PERSONAL) }.padding(horizontal=18.dp,vertical=8.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Text(stations[key] ?: lib.failedWave?.second ?: lib.mixName,
                                Modifier.weight(1f,fill=false),color=ink,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.Close,"Сбросить настройку",Modifier.padding(start=8.dp).size(18.dp),tint=ink)
                        }
                    }
                }
            }
        }
        item("filters") {
            Column(Modifier.fillMaxWidth().padding(top=10.dp).graphicsLayer {
                val progress=FastOutSlowInEasing.transform(((enter.value-.28f)/.72f).coerceIn(0f,1f))
                translationY=(1f-progress)*94.dp.toPx()
                alpha=progress
            }) {
                StationGrid(key,ink,::choose)
            }
        }
        val artists=(lib.likes+lib.chart).filter { it.artistId!=null }.distinctBy { it.artistId }.take(12)
        if(!guest && artists.isNotEmpty()) {
            item { Header("В стиле артиста") }
            item {
                LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(horizontal=16.dp)) {
                    items(artists) { song ->
                        val name=song.artist.substringBefore(",")
                        val id="artist:${song.artistId}"
                        Column(Modifier.width(102.dp).clip(RoundedCornerShape(14.dp))
                            .selectable(key==id,role=Role.Button) { choose(id,name) },horizontalAlignment=Alignment.CenterHorizontally) {
                            Artwork(song.credits.firstOrNull { it.id==song.artistId }?.cover ?: song.cover,
                                Modifier.size(90.dp).border(2.dp,if(id==key) ink else Color.Transparent,CircleShape),radius=45.dp)
                            Text(name,Modifier.padding(vertical=8.dp),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveTransport(ui: MusicUi, track: Playback, song: Song, ink: Color, failed: Boolean, space: Dp,
                          artwork: WaveArtwork?, motion: Boolean) {
    val liked = song.id in ui.library.likedIds
    val busy = ui.library.waveBusy
    val compact = space < 396.dp
    val playSize = if (compact) 68.dp else 76.dp
    val recording = track.recording
    val badgeHeight = if (recording == null) 0.dp else with(LocalDensity.current) {
        14.dp + maxOf(15.dp,16.sp.toDp())
    }
    val labelStyle = LocalTextStyle.current.copy(shadow=Shadow(Color.Black,blurRadius=12f))
    Column(Modifier.widthIn(max=480.dp).fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(song.artist,Modifier.clickable(role=Role.Button,onClickLabel="Открыть исполнителя") { ui.openArtist(song) }
            .padding(horizontal=14.dp,vertical=5.dp),style=labelStyle,textAlign=TextAlign.Center,
            fontWeight=FontWeight.Bold,fontSize=if (song.artist.length>21) 21.sp else 27.sp,lineHeight=29.sp,
            maxLines=2,overflow=TextOverflow.Ellipsis)
        WavePortrait(song,artwork,ui.local.info?.art?.cover,motion,ink,(space-playSize-174.dp-badgeHeight).coerceIn(145.dp,315.dp),
            openArtist={ ui.openArtist(song) },openTrack={ ui.open(null) })
        Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.115f))
                .border(1.dp,Color.White.copy(.10f),RoundedCornerShape(14.dp))
                .clickable(role=Role.Button,onClickLabel="Открыть плеер") { ui.open(null) }
                .heightIn(min=50.dp).padding(horizontal=12.dp,vertical=7.dp),contentAlignment=Alignment.Center) {
                Text(song.title,style=labelStyle,fontSize=17.sp,lineHeight=20.sp,fontWeight=FontWeight.Bold,
                    textAlign=TextAlign.Center,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            val action = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.10f))
            Box(action.clickable(role=Role.Button) { ui.like(song) },contentAlignment=Alignment.Center) {
                Icon(ui.likeIcon(liked),if(liked) "Убрать из любимых" else "Мне нравится",Modifier.size(29.dp),
                    tint=if(liked) Green else Color.White)
            }
            Box(action.clickable(role=Role.Button) { ui.selected=song },contentAlignment=Alignment.Center) {
                Icon(Icons.Rounded.MoreHoriz,"Меню трека",Modifier.size(28.dp))
            }
        }
        recording?.let { RecordingBadge(it,animated=motion) }
        Row(Modifier.fillMaxWidth().padding(top=if (compact) 6.dp else 12.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp,Alignment.CenterHorizontally)) {
            IconButton(onClick={ track.move(false) },enabled=!busy,modifier=Modifier.size(62.dp)) {
                Icon(Icons.Rounded.SkipPrevious,"Предыдущий",Modifier.size(42.dp))
            }
            Box(Modifier.size(playSize).clip(CircleShape).background(ink)
                .clickable(enabled=!busy,role=Role.Button) {
                    if (failed || !track.playing) ui.waveAction() else track.toggle()
                },contentAlignment=Alignment.Center) {
                if (busy || (track.buffering && track.playing)) CircularProgressIndicator(
                    Modifier.size(playSize-10.dp),color=Color.Black,strokeWidth=2.dp)
                val (icon,label) = when {
                    failed -> Icons.Rounded.Refresh to "Повторить"
                    track.playing -> Icons.Rounded.Pause to "Пауза"
                    else -> Icons.Rounded.PlayArrow to "Слушать"
                }
                Icon(icon,label,Modifier.size(42.dp),tint=Color.Black)
            }
            IconButton(onClick={
                if (track.controller.hasNextMediaItem()) track.move(true)
                else AudioState.nextWave?.invoke(track.current.mediaId)
            },enabled=!busy,modifier=Modifier.size(62.dp)) {
                Icon(Icons.Rounded.SkipNext,"Следующий",Modifier.size(42.dp))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=24.dp)) {
            Timeline(track,accent=ink,wave=true)
        }
    }
}

@Composable
private fun WavePortrait(
    song: Song, artwork: WaveArtwork?, cover: ImageBitmap?, motion: Boolean, ink: Color, height: Dp,
    openArtist: () -> Unit, openTrack: () -> Unit
) {
    val portrait = artwork?.portrait
    val duration = if (motion) 260 else 0
    Box(Modifier.fillMaxWidth().height(height).drawWithCache {
        val radius = size.height*.77f
        val light = Brush.radialGradient(listOf(ink.copy(.74f),ink.copy(.32f),Color.Transparent),
            Offset(size.width*.5f,size.height*.5f), radius)
        onDrawBehind { drawRect(light,Offset(0f,center.y-radius),Size(size.width,radius*2)) }
    },contentAlignment=Alignment.BottomCenter) {
        Crossfade(portrait,Modifier.fillMaxHeight().aspectRatio(1.25f)
            .clickable(enabled=portrait!=null,role=Role.Button,onClickLabel="Открыть исполнителя",onClick=openArtist),
            animationSpec=tween(duration),label="Портрет исполнителя") { photo ->
            if (photo!=null) {
                val transparent = photo.cutout
                Image(photo.image,"Фото исполнителя ${song.artist}",Modifier.fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy=CompositingStrategy.Offscreen
                        if (transparent) {
                            transformOrigin=TransformOrigin(.5f,1f)
                            scaleX=1.08f
                            scaleY=1.08f
                        }
                    }
                    .drawWithCache {
                        val mask = if (transparent) Brush.verticalGradient(.78f to Color.Black,1f to Color.Transparent)
                        else Brush.radialGradient(0f to Color.Black,.48f to Color.Black,.85f to Color.Black.copy(.35f),
                            1f to Color.Transparent,center=Offset(size.width*.5f,size.height*.45f),radius=size.height*.55f)
                        onDrawWithContent {
                            drawContent()
                            drawRect(mask,blendMode=BlendMode.DstIn)
                        }
                    },
                    alignment=if(transparent) Alignment.BottomCenter else Alignment.Center,
                    contentScale=if(transparent) ContentScale.Fit else ContentScale.Crop)
            }
        }
        // Reserve the same foreground slot throughout loading. Expand only after every portrait failed.
        val albumOnly = artwork!=null && portrait==null
        val coverSize by animateDpAsState(if (albumOnly) height*.68f else (height*.31f).coerceIn(52.dp,84.dp),
            tween(duration),label="Размер обложки")
        val inset by animateDpAsState(if (albumOnly) height*.16f else 8.dp,tween(duration),label="Положение обложки")
        val shape = RoundedCornerShape(14.dp)
        var placeholder by remember(song.id) { mutableStateOf(song.cover==null) }
        LaunchedEffect(song.id,cover) {
            if (cover==null && !placeholder) {
                delay(2500)
                placeholder=true
            }
        }
        val visible by animateFloatAsState(if (cover!=null || placeholder) 1f else 0f,
            tween(duration),label="Появление обложки")
        Crossfade(cover,Modifier.padding(bottom=inset).size(coverSize).graphicsLayer {
            alpha=visible
            this.shape=shape
            shadowElevation=10.dp.toPx()
        }.clip(shape).clickable(role=Role.Button,onClickLabel="Открыть плеер",onClick=openTrack)
            .border(1.dp,Color.White.copy(.22f),shape),animationSpec=tween(duration),label="Обложка песни") { bitmap ->
            if (bitmap!=null) Image(bitmap,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else if (placeholder) Box(Modifier.fillMaxSize().background(Panel),contentAlignment=Alignment.Center) {
                Icon(Icons.Rounded.MusicNote,null,tint=Muted)
            }
        }
    }
}

internal fun Playback.fractionPlayed(): Float {
    val duration = controller.duration.takeIf { it>0 } ?: song?.duration ?: 0L
    if (duration <= 0) return 0f
    return (controller.currentPosition.toFloat()/duration).coerceIn(0f,1f)
}

@Composable
internal fun StationGrid(key:String,ink:Color,choose:(String,String)->Unit) {
    val groups=listOf("mood:" to "Настроение","activity:" to "Занятия","genre:" to "Жанры")
    var group by rememberSaveable { mutableIntStateOf(groups.indexOfFirst { key.startsWith(it.first) }.coerceAtLeast(0)) }
    LaunchedEffect(key) {
        val selected=groups.indexOfFirst { key.startsWith(it.first) }
        if(selected>=0) group=selected
    }
    Column(Modifier.padding(horizontal=17.dp)) {
        Row(Modifier.align(Alignment.CenterHorizontally).horizontalScroll(rememberScrollState()).padding(bottom=12.dp).clip(CircleShape)
            .background(Panel).padding(4.dp)) {
            groups.forEachIndexed { index,(_,label) ->
                val selected=index==group
                Text(label,Modifier.clip(CircleShape).background(if(selected) ink.copy(.15f) else Color.Transparent)
                    .selectable(selected,role=Role.Tab) { group=index }.padding(horizontal=16.dp,vertical=11.dp),
                    color=if(selected) ink else Muted,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
            }
        }
        val entries=stations.entries.filter { it.key.startsWith(groups[group].first) }
        entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { index,(id,title) ->
                    val color=spectrum(id)
                    val selected=id==key
                    val shape=RoundedCornerShape(19.dp)
                    Box(Modifier.weight(1f).clip(shape).background(Brush.linearGradient(listOf(
                        lerp(Panel,color.b,if(selected) .41f else .24f),Color(0xFF0E1015))))
                        .border(1.dp,if(selected) color.a else color.a.copy(.12f),shape)
                        .selectable(selected,role=Role.Button) { choose(id,title) }.padding(13.dp)) {
                        Icon(if(selected) Icons.Rounded.CheckCircle else Icons.Rounded.PlayCircleOutline,null,
                            Modifier.size(23.dp),tint=if(selected) color.a else Color.White.copy(.76f))
                        Box(Modifier.align(Alignment.TopEnd).offset(5.dp,(-9).dp).size(58.dp)
                            .graphicsLayer { rotationZ=group*33f+index*9f }.stationArt(color))
                        Text(title,Modifier.padding(top=41.dp),fontSize=16.sp,lineHeight=20.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixSheet(ui: MusicUi) {
    val lib=ui.library
    var choice by remember { mutableStateOf(lib.mix) }
    ModalBottomSheet(onDismissRequest={ lib.mixesOpen=false },containerColor=Color.Black,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Настроить волну",Modifier.align(Alignment.CenterHorizontally),fontSize=24.sp,fontWeight=FontWeight.Bold)
            Chip("Моя волна",choice==PERSONAL) { choice=PERSONAL }
            listOf("Настроение","Занятие","Жанр").forEachIndexed { i,name ->
                Text(name,fontSize=15.sp,color=Muted)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    stations.filterKeys { it.startsWith(listOf("mood:","activity:","genre:")[i]) }.forEach { (key,title) ->
                        Chip(title,key==choice) { choice=key }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical=14.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={ lib.mixesOpen=false },modifier=Modifier.weight(1f)) { Text("Отмена") }
                Button(onClick={ lib.mixesOpen=false; ui.playStation(choice) },modifier=Modifier.weight(1f)) { Text("Слушать",color=Color.Black) }
            }
        }
    }
}
