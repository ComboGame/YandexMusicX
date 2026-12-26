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

import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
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
internal fun WavePage(ui:MusicUi,top:Dp,bottom:Dp,origin:Offset?,preview:String,onPreview:(String)->Unit) {
    val lib=ui.library
    val guest=lib.uid==null
    val key=if(guest) preview else lib.starting ?: lib.failedWave?.first ?: lib.mix
    val track=ui.local.playback?.takeIf { it.station==key }
    val failed=lib.failedWave!=null || (track!=null && AudioState.waveError!=null)
    val playing=track?.playing==true && !failed
    val palette=spectrum(key)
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
    }.background(Color.Black),contentPadding=PaddingValues(top=top,bottom=bottom)) {
        item("wave") {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().padding(horizontal=12.dp),contentAlignment=Alignment.Center) {
                    IconButton(onClick={ ui.tab(0) },modifier=Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.Rounded.KeyboardArrowDown,"На главную")
                    }
                    Text("Моя волна",Modifier.padding(horizontal=52.dp).semantics { heading() },
                        fontSize=21.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    IconButton(onClick={ lib.mixesOpen=true },modifier=Modifier.align(Alignment.CenterEnd)) {
                        Icon(Icons.Rounded.Tune,"Настроить волну")
                    }
                }
                WaveSilk(key,motion,Modifier.fillMaxWidth().heightIn(max=302.dp).aspectRatio(1.66f)
                    .graphicsLayer {
                        val t=FastOutSlowInEasing.transform(enter.value)
                        scaleX=.12f+t*.88f+.22f*kotlin.math.sin(t*3.14159f)
                        scaleY=scaleX
                        rotationZ=(1f-t)*-32f
                        if(start!=null) translationY=(start.y-size.height*.5f)*(1f-t)
                    })
                if(key!=PERSONAL) {
                    Row(Modifier.clip(CircleShape).clickable { choose(PERSONAL) }.padding(horizontal=18.dp,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Text(stations[key] ?: lib.failedWave?.second ?: lib.mixName,
                            Modifier.weight(1f,fill=false),color=ink,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.Close,"Сбросить настройку",Modifier.padding(start=8.dp).size(18.dp),tint=ink)
                    }
                }
                Row(Modifier.padding(top=4.dp).clip(CircleShape).background(Color.White)
                    .clickable(enabled=!lib.waveBusy,role=Role.Button) { if(guest) ui.signIn() else ui.waveAction() }
                    .heightIn(min=54.dp).padding(horizontal=24.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    if(lib.waveBusy) CircularProgressIndicator(Modifier.size(21.dp),color=Color.Black,strokeWidth=2.dp)
                    else Icon(if(playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,null,Modifier.size(27.dp),tint=Color.Black)
                    Text(when {
                        guest -> "Войти с Яндекс ID"
                        lib.waveBusy -> "Подбираем треки"
                        failed -> "Повторить"
                        playing -> "Пауза"
                        else -> "Слушать"
                    },color=Color.Black,fontSize=16.sp,fontWeight=FontWeight.Bold)
                }
                track?.recording?.let { RecordingBadge(it) }
            }
        }
        item("filters") {
            Column(Modifier.fillMaxWidth().padding(top=22.dp).graphicsLayer {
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
                            Artwork(song.cover,Modifier.size(90.dp).border(2.dp,if(id==key) ink else Color.Transparent,CircleShape),radius=45.dp)
                            Text(name,Modifier.padding(vertical=8.dp),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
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
                        Box(Modifier.align(Alignment.TopEnd).offset(5.dp,(-10).dp).size(72.dp)
                            .graphicsLayer { rotationZ=group*33f+index*9f }.stationArt(color))
                        Text(title,Modifier.padding(top=60.dp),fontSize=16.sp,lineHeight=20.sp,fontWeight=FontWeight.SemiBold)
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
