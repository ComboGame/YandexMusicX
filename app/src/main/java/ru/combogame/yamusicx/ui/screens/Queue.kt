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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.media3.common.MediaItem
import androidx.compose.ui.platform.LocalDensity

@Composable
fun QueueList(track: Playback, modifier: Modifier, ui: MusicUi? = null, dismiss: ()->Unit = {}) {
    var menu by remember { mutableStateOf<String?>(null) }
    val player=track.controller
    val state=rememberLazyListState(maxOf(track.index-1,0))
    val rowHeight=with(LocalDensity.current) { maxOf(64.dp,46.sp.toDp()) }
    val height=with(LocalDensity.current) { rowHeight.toPx() }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    LazyColumn(modifier,state=state) {
        items(track.count,key={ track.ids[it] }) { i ->
            val item=track.items[i]
            val id=item.mediaId
            val active=i==track.index
            val song=item.asSong()
            val localInfo by produceState<TrackInfo?>(null,item.requestMetadata.mediaUri) {
                val uri=item.requestMetadata.mediaUri
                if(song==null && uri!=null) value=withContext(Dispatchers.IO) { readInfo(context,uri) }
            }
            Row(Modifier.animateItem().fillMaxWidth().height(rowHeight).graphicsLayer {
                translationY=if(dragged==id) offset else 0f
            }.background(if(dragged==id) Panel else Color.Transparent)
                .clickable {
                    val index=(0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId==id } ?: return@clickable
                    player.seekToDefaultPosition(index)
                    player.prepare()
                    player.play()
                }.padding(start=18.dp,end=7.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(49.dp),contentAlignment=Alignment.Center) {
                    if(song==null) TrackCover(localInfo?.art,track.titles[i],Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)))
                    else Artwork(song.cover,Modifier.fillMaxSize())
                    if(active) Box(Modifier.fillMaxSize().background(Color.Black.copy(.55f),RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq,"Сейчас играет",tint=Color.White)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal=13.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(localInfo?.title ?: track.titles[i],Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=15.sp)
                        if(song?.explicit==true) { Spacer(Modifier.width(6.dp)); ExplicitBadge() }
                    }
                    Text(song?.artist ?: localInfo?.artist ?: "На устройстве",color=Color.White.copy(.65f),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                val duration = if (active && track.recording != null) player.duration else song?.duration ?: localInfo?.durationMs ?: 0L
                if(duration>0) Text(clockText(duration),color=Color.White.copy(.77f),fontSize=12.sp)
                Control(Icons.Rounded.MoreVert,"Действия ${i+1}",22) { menu=id }
                Box(Modifier.size(44.dp,48.dp).semantics {
                    fun moveBy(delta:Int):Boolean {
                        val current=(0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId==id } ?: return false
                        if(current+delta !in 0 until player.mediaItemCount) return false
                        player.moveMediaItem(current,current+delta)
                        return true
                    }
                    customActions=buildList {
                        if(i>0) add(CustomAccessibilityAction("Выше") { moveBy(-1) })
                        if(i<track.count-1) add(CustomAccessibilityAction("Ниже") { moveBy(1) })
                    }
                }.pointerInput(id,height) {
                    fun finish() { dragged=null; offset=0f }
                    detectVerticalDragGestures(onDragStart={ dragged=id; offset=0f },onDragCancel=::finish,onDragEnd=::finish) { change,dy ->
                        change.consume()
                        val index=(0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId==id }
                            ?: return@detectVerticalDragGestures
                        offset+=dy
                        val direction=when { offset>height*.55f -> 1; offset< -height*.55f -> -1; else -> 0 }
                        val next=index+direction
                        if(direction!=0 && next in 0 until player.mediaItemCount) {
                            player.moveMediaItem(index,next)
                            offset-=direction*height
                            val visible=state.layoutInfo.visibleItemsInfo
                            if(visible.isNotEmpty() && (next>=visible.last().index || next<=visible.first().index)) {
                                scope.launch { state.scrollToItem(maxOf(0,next-visible.size/2)) }
                            }
                        }
                    }
                },contentAlignment=Alignment.Center) { Icon(Icons.Rounded.DragHandle,"Переместить ${i+1}",tint=Color.White.copy(.65f)) }
            }
        }
    }
    menu?.let { ItemMenu(track,it,ui,dismiss) { menu=null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemMenu(track: Playback, id: String, ui: MusicUi? = null, dismiss: ()->Unit = {}, close: ()->Unit) {
    val index=track.ids.indexOf(id)
    if(index<0) { LaunchedEffect(id) { close() }; return }
    val player=track.controller
    val item=track.items[index]
    val song=item.asSong()
    val context=LocalContext.current
    ModalBottomSheet(onDismissRequest=close,containerColor=Color.Black,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=18.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp).background(Panel,RoundedCornerShape(12.dp)).padding(12.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if(song!=null) Artwork(song.cover,Modifier.size(46.dp))
                else TrackCover(if(index==track.index) ui?.local?.info?.art else null,track.titles[index],Modifier.size(46.dp))
                Column(Modifier.weight(1f).padding(start=12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(track.titles[index],Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium)
                        if(song?.explicit==true) { Spacer(Modifier.width(6.dp)); ExplicitBadge() }
                    }
                    Text(song?.artist ?: item.sourceTitle,color=Muted,fontSize=13.sp,maxLines=1)
                }
                if(song!=null && ui!=null) {
                    val liked=song.id in ui.library.likedIds
                    Control(ui.likeIcon(liked),if(liked) "Убрать из любимых" else "Мне нравится") { ui.like(song) }
                }
            }
            if(song!=null && ui!=null) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
                    @Composable fun RowScope.Quick(icon:ImageVector,label:String,onClick:()->Unit) {
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .clickable(role=Role.Button) { close(); onClick() }.padding(vertical=9.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            Icon(icon,null)
                            Text(label,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                    }
                    Quick(Icons.Outlined.Share,"Поделиться") { shareSong(context,song) }
                    Quick(Icons.Rounded.Sensors,"Волна") { ui.playStation("track:${song.id}",song.title); ui.tab(2); dismiss() }
                    Quick(Icons.Rounded.LibraryMusic,"Похожие") {
                        ui.detail=Section("similar",song.id,"Похожие треки",song.title,song.cover)
                        dismiss()
                    }
                }
                HorizontalDivider(Modifier.padding(16.dp,8.dp))
            }
            @Composable fun Option(label: String, icon: ImageVector, action: (Int) -> Unit) {
                Row(Modifier.fillMaxWidth().clickable {
                    val current=(0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId==id }
                    if(current!=null) action(current)
                    close()
                }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(icon,null,tint=Muted)
                    Text(label,Modifier.padding(start=16.dp))
                }
            }
            val copy=MediaItem.Builder().setMediaId("copy:$id").build()
            if(ui!=null && index==track.index && track.station!=null && song!=null) {
                if (!song.batch.isNullOrBlank()) {
                    Option("Не нравится в Волне",Icons.Outlined.ThumbDown) { ui.dislikeWaveEntry(id) }
                } else {
                    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ThumbDown,null,tint=Muted)
                        Column(Modifier.padding(start=16.dp)) {
                            Text("Не нравится в Волне",color=Muted)
                            Text("Оценка доступна для новых рекомендаций Волны",color=Muted,fontSize=12.sp)
                        }
                    }
                }
            }
            Option("Удалить из очереди",Icons.Outlined.Delete) { player.removeMediaItem(it) }
            Option("Воспроизвести далее",Icons.Rounded.SkipNext) { player.addMediaItem(player.currentMediaItemIndex+1,copy) }
            Option("Добавить в конец",Icons.Rounded.Add) { player.addMediaItem(copy) }
            if(index>0) Option("Выше",Icons.Rounded.KeyboardArrowUp) { if(it>0) player.moveMediaItem(it,it-1) }
            if(index<track.count-1) Option("Ниже",Icons.Rounded.KeyboardArrowDown) { if(it+1<player.mediaItemCount) player.moveMediaItem(it,it+1) }
            if(song!=null && ui!=null) {
                Option("Исполнитель",Icons.Rounded.Person) { ui.openArtist(song); dismiss() }
            }
            Option("Закрыть очередь",Icons.Rounded.StopCircle) { track.stop() }
        }
    }
}
