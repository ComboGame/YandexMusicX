package ru.combogame.yamusicx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import dev.chrisbanes.haze.*
import kotlin.math.*

@Composable
fun Home(ui: MusicUi, tab: Int, covers: Map<Sample, Art>, ready: Boolean?, preview: PreviewSource, signIn: () -> Unit) {
    val haze = rememberHazeState()
    val pages = rememberSaveableStateHolder()
    val lib = ui.library
    val detail = ui.detail
    val settings = ui.settings
    val first = rememberLazyListState()
    val second = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    var guestMood by rememberSaveable { mutableStateOf(PERSONAL) }
    var launch by remember { mutableStateOf<Offset?>(null) }
    fun openWave(at:Offset,key:String?=null) {
        launch=if(ui.look.animations && android.animation.ValueAnimator.areAnimatorsEnabled()) at else null
        guestMood=key ?: PERSONAL
        ui.tab(2)
        if(lib.uid!=null) {
            if(key==null) ui.waveAction()
            else ui.playStation(key)
        }
    }
    LaunchedEffect(tab) { if(tab!=2) launch=null }
    var overview by rememberSaveable { mutableStateOf(false) }
    SideEffect { ui.signIn = signIn }
    BackHandler(tab != ui.look.start || detail != null || settings.isNotEmpty() || (tab==0 && overview)) {
        when {
            detail != null -> ui.detail = null
            settings.isNotEmpty() -> ui.settings = if (settings == "Настройки") "" else "Настройки"
            tab != ui.look.start -> ui.tab(ui.look.start)
            else -> overview = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val margin = maxWidth*.0444f
        val top = maxOf(maxHeight*.0621f, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()+4.dp)
        val bottom = maxOf(18.dp,WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()-8.dp)
        val unit=(maxWidth/405.dp).coerceIn(.87f,1f)
        val compact = settings.isNotEmpty()
        val footer = bottom+if (ui.local.playback == null || compact) 82.dp else 150.dp
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            if(detail==null && (tab==0 || tab==2)) {
                AnimatedContent(tab,modifier=Modifier.fillMaxSize(),transitionSpec={
                    if(targetState==2 && launch!=null)
                        EnterTransition.None togetherWith (scaleOut(tween(600),targetScale=1.16f)+fadeOut(tween(520)))
                    else EnterTransition.None togetherWith ExitTransition.None
                },label="Вход в волну") { page ->
                    pages.SaveableStateProvider("tab-$page") {
                        if(page==2) WavePage(ui,top,footer,launch,guestMood) { guestMood=it } else {
                            LazyColumn(Modifier.fillMaxSize(),state = if(overview) second else first,
                                contentPadding = PaddingValues(top = top+54.dp*unit,bottom = footer)) {
                                if (overview) browseFeed(ui) else feed(ui,unit,::openWave)
                            }
                        }
                    }
                }
            } else pages.SaveableStateProvider(if(detail!=null) "detail-${detail.type}-${detail.id}" else "tab-$tab") {
                when {
                    detail != null -> DetailPage(ui,detail,top,footer)
                    tab == 1 -> SearchPage(ui,top,footer)
                    tab == 3 -> CollectionPage(ui,covers,ready,top,footer)
                    tab == 4 -> Profile(preview,ui,top,footer,signIn)
                }
            }
        }
        if (tab == 0 && detail == null) {
            Row(Modifier.align(Alignment.TopCenter).padding(top = top)
                .clip(CircleShape).background(Color.Black.copy(.91f)).border(1.dp,Color.White.copy(.09f),CircleShape).padding(4.dp)) {
                listOf("Главная","Обзор").forEachIndexed { index, text ->
                    val active = overview == (index == 1)
                    val bg by animateColorAsState(if(active) Green.copy(.18f) else Color.Transparent)
                    Box(Modifier.widthIn(min = this@BoxWithConstraints.maxWidth*.231f).heightIn(min = 44.dp*unit).clip(CircleShape)
                        .background(bg).selectable(active,role=Role.Tab) { overview = index == 1 }.padding(horizontal=10.dp),
                        contentAlignment = Alignment.Center) {
                        Text(text,color = if(active) Green else Muted,fontSize = 15.sp,fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        val panel = if (ui.look.docked) RectangleShape else RoundedCornerShape(25.dp)
        if (WindowInsets.ime.getBottom(LocalDensity.current)==0) {
            Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = if(ui.look.docked) 0.dp else margin)
                .padding(bottom = if(ui.look.docked) 0.dp else bottom).clip(panel)
                .then(if (ui.look.glass) Modifier.hazeEffect(haze) {
                    backgroundColor = Color.Black
                    blurRadius = 25.dp
                } else Modifier)
                .background(when(ui.look.panelStyle) { 0 -> Color(0xFF09090A); 2 -> Color(0x8709090A); else -> Color(0xB309090A) })
                .border(1.dp,Color.White.copy(if(ui.look.panelStyle==2) .26f else .085f),panel)
                .padding(bottom = if(ui.look.docked) bottom else 0.dp)) {
                val track = ui.local.playback
                if (track != null && !compact) MiniPlayer(ui,track,unit)
                Row(Modifier.fillMaxWidth().padding(horizontal=7.dp,vertical=8.dp*unit),Arrangement.spacedBy(4.dp),Alignment.CenterVertically) {
                    @Composable fun Tab(icon: ImageVector, name: String, index: Int) {
                        val selected = index == tab
                        val bg by animateColorAsState(if(selected && ui.look.highlight) Green.copy(.18f) else Color.Transparent)
                        Box(Modifier.weight(1f).height(maxOf(48.dp,51.dp*unit)).clip(RoundedCornerShape(16.dp)).background(bg)
                            .selectable(selected=selected, role=Role.Tab) {
                                if(index==0 && tab==0 && detail==null) {
                                    if(overview) overview=false else scrollScope.launch { first.animateScrollToItem(0) }
                                }
                                ui.tab(index)
                            },contentAlignment = Alignment.Center) {
                            Icon(icon,name,tint = if(selected) Green else Muted,modifier = Modifier.size(26.dp))
                        }
                    }
                    val icons = listOf(Icons.Outlined.Home, Icons.Rounded.Search, Icons.Rounded.Sensors,
                        Icons.Outlined.MusicNote, Icons.Outlined.AccountCircle)
                    ui.look.tabs.forEach { index -> Tab(icons[index],tabLabels[index],index) }

                }
            }
        }
    }
    TransferDialog(lib)
    if (lib.mixesOpen) MixSheet(ui)
    ui.selected?.let { SongMenu(ui,it) { ui.selected = null } }
}

@Composable
private fun MiniPlayer(ui: MusicUi, track: Playback, unit: Float) {
    val info = ui.local.info
    val title = track.song?.title ?: info?.title ?: track.title
    var progress by remember(track.current.mediaId) { mutableFloatStateOf(0f) }
    LaunchedEffect(track.current.mediaId,track.playing,track.recording) {
        while (true) {
            val duration = track.controller.duration.takeIf { it>0 } ?: track.song?.duration ?: 1L
            progress = (track.controller.currentPosition.toFloat()/duration.coerceAtLeast(1)).coerceIn(0f,1f)
            if (!track.playing) break
            delay(600)
        }
    }
    Box(Modifier.fillMaxWidth().height(75.dp*unit).swipeUp { ui.open(null) }
        .swipeTrack(track).combinedClickable(onClick = { ui.open(null) },onLongClick = { ui.selected = track.song })) {
        Box(Modifier.align(Alignment.BottomStart).height(1.dp).fillMaxWidth(progress).background(Green.copy(.65f)))
        Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(start=12.dp,end=14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (info?.art != null || track.song == null) TrackCover(info?.art,title,Modifier.size(41.dp).clip(RoundedCornerShape(10.dp)))
            else Artwork(track.song?.cover,Modifier.size(41.dp))
            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                Text(title,fontSize = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Text(track.message ?: track.song?.artist ?: info?.artist ?: "На устройстве",fontSize = 13.sp,
                    color = if(track.failed) MaterialTheme.colorScheme.error else Muted,maxLines = 1,overflow = TextOverflow.Ellipsis)
            }
            track.recording?.let { RecordingBadge(it,compact=true) }
            if (ui.look.stopButton) {
                Control(Icons.Rounded.Close,"Закрыть очередь",23) { track.stop() }
                Spacer(Modifier.width(10.dp))
            }
            if (track.buffering && track.playing) CircularProgressIndicator(Modifier.padding(13.dp).size(22.dp).clickable { track.toggle() },strokeWidth=2.dp)
            else Control(if(track.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(track.playing) "Пауза" else "Слушать",29) { track.toggle() }
        }
    }
    HorizontalDivider(color=Color.White.copy(.08f))
}

internal fun Modifier.swipeTrack(track: Playback) = pointerInput(track.current.mediaId) {
    var distance = 0f
    detectHorizontalDragGestures(onDragStart = { distance = 0f },onDragEnd = {
        if (abs(distance)>65.dp.toPx()) track.move(distance<0)
    }) { change, dx -> change.consume(); distance+=dx }
}

@Composable
private fun WaveBanner(ui: MusicUi, unit:Float, openWave:(Offset,String?)->Unit) {
    val lib = ui.library
    val active = ui.local.playback?.let { it.station == lib.mix && it.playing } == true
    val button=remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().heightIn(min = 226.dp*unit),contentAlignment = Alignment.Center) {
        WaveSilk(lib.starting ?: lib.mix,ui.look.animations,Modifier.matchParentSize(),banner=true)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val failed=lib.failedWave
            val station = failed?.second ?: stations[lib.mix] ?: lib.mixName
            Text(station,Modifier.padding(horizontal=16.dp),fontSize = 30.sp,fontWeight = FontWeight.SemiBold,maxLines = 1,overflow=TextOverflow.Ellipsis)
            Text("Музыкальные рекомендации для вас",
                fontSize=15.sp,color=Color.White.copy(.8f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,
                modifier=Modifier.padding(horizontal=22.dp))
            ui.local.playback?.takeIf { it.station == lib.mix && failed == null }?.let { track ->
                track.recording?.let {
                    Text(track.title,Modifier.padding(horizontal=22.dp).padding(top=8.dp),fontSize=14.sp,
                        maxLines=1,overflow=TextOverflow.Ellipsis)
                    RecordingBadge(it)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp),verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clip(RoundedCornerShape(13.dp)).background(Color.White)
                    .onGloballyPositioned { button.value=it.boundsInRoot().center }
                    .clickable(enabled = !lib.waveBusy,role=Role.Button) {
                        if(active && failed==null) ui.waveAction() else openWave(button.value,null)
                    }.padding(horizontal=14.dp).heightIn(min=44.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    if (lib.waveBusy) CircularProgressIndicator(Modifier.size(22.dp),color=Color.Black,strokeWidth=2.dp)
                    else Icon(if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,null,Modifier.size(26.dp),tint=Color.Black)
                    Text(if(failed!=null || AudioState.waveError!=null && ui.local.playback?.station==lib.mix) "Повторить"
                        else if (active) "Пауза" else "Слушать",color=Color.Black,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                }
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(.18f))
                    .clickable { lib.mixesOpen = true },contentAlignment=Alignment.Center) {
                    Icon(Icons.Rounded.Tune,"Настроить волну")
                }
            }
        }
    }
}

private fun LazyListScope.feed(ui: MusicUi, unit:Float, openWave:(Offset,String?)->Unit) {
    val lib = ui.library
    item { WaveBanner(ui,unit,openWave) }
    item {
        LazyRow(horizontalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(horizontal=16.dp)) {
            items(stations.entries.drop(1).take(8)) { (key,title) ->
                val center=remember { mutableStateOf(Offset.Zero) }
                Row(Modifier.clip(CircleShape).background(if(lib.mix==key) Green.copy(.18f) else Panel)
                    .onGloballyPositioned { center.value=it.boundsInRoot().center }
                    .clickable { openWave(center.value,key) }.padding(start=6.dp,end=15.dp).heightIn(min=44.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    val (icon,color) = when(key) {
                        "mood:energetic" -> Icons.Rounded.Bolt to Color(0xFFFFAF4E)
                        "mood:calm" -> Icons.Rounded.Spa to Color(0xFFBA89FE)
                        "mood:sad" -> Icons.Rounded.WaterDrop to Color(0xFF759FFF)
                        "mood:happy" -> Icons.Rounded.WbSunny to Color(0xFFFFD75A)
                        else -> Icons.Rounded.GraphicEq to Green
                    }
                    Icon(icon,null,tint=color,modifier=Modifier.size(30.dp))
                    Text("  $title",fontSize=14.sp)
                }
            }
        }
    }
    item {
        Row(Modifier.fillMaxWidth().padding(start=18.dp*unit,end=18.dp*unit,top=30.dp*unit,bottom=6.dp),Arrangement.spacedBy(17.dp*unit)) {
            listOf("Чарт","Мои треки","Недавнее","Плейлисты").forEachIndexed { i,title ->
                val art = when(i) {0->lib.chart.firstOrNull()?.cover; 1->lib.likes.firstOrNull()?.cover
                    2->lib.history.firstOrNull()?.cover; else->lib.playlists.firstOrNull()?.cover}
                Column(Modifier.weight(1f).clickable {
                    when(i) {
                        0 -> ui.detail=Section("chart","","Чарт Яндекс Музыки","Популярное",art)
                        1 -> ui.tab(3)
                        2 -> ui.detail=Section("history","","Недавнее","В этом сеансе",art)
                        else -> ui.detail=Section("lists","","Плейлисты","Библиотека",art)
                    }
                },horizontalAlignment=Alignment.CenterHorizontally) {
                    val mod = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                    if (art != null) Artwork(art,mod,radius=16.dp)
                    else Tile(i,mod) {
                        Icon(listOf(Icons.Rounded.BarChart,Icons.Rounded.Favorite,Icons.Rounded.History,Icons.Rounded.LibraryMusic)[i],null,Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(title,fontSize=if(unit<.93f) 11.sp else 12.sp,lineHeight=16.sp,
                        maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                    if(i==1 && lib.likedIds.isNotEmpty()) Text("${lib.likedIds.size} всего",color=Muted,fontSize=11.sp)
                }
            }
        }
    }
    if(lib.uid == null) {
        item { Message("Слушайте свою волну и музыку из коллекции","Войти с Яндекс ID",ui.signIn) }
    } else {
        if (lib.releases.isNotEmpty()) {
            item { Header("Новые релизы") { ui.detail=Section("releases","","Новые релизы","Яндекс Музыка",null) } }
            item { Gallery(lib.releases,ui) }
        } else if(lib.chart.any { it.album!=null }) {
            item { Header("Альбомы из чарта") { ui.detail=Section("chart","","Чарт Яндекс Музыки","Популярное",null) } }
            item { Gallery(lib.chart.filter { it.album!=null }.distinctBy { it.album }.take(18)
                .map { Section("album",it.album!!,it.albumName ?: it.title,it.artist,it.cover) },ui) }
        }
        genreShelf(ui)
        if(lib.likes.isNotEmpty()) {
            item { Header("Мои треки") { ui.tab(3) } }
            songList(ui,lib.likes,"Мои треки",limit=5)
        }
        if(lib.playlists.isNotEmpty()) {
            item { Header("Плейлисты") { ui.tab(3) } }
            item { Gallery(lib.playlists,ui) }
        }
        if(lib.chart.isNotEmpty()) item { Header("В тренде") { ui.detail=Section("chart","","Чарт Яндекс Музыки","Популярное",null) } }
        if(lib.chart.isNotEmpty()) item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width=maxWidth*.81f
                LazyRow {
                    items(lib.chart.take(12).chunked(3).size) { group ->
                        Column(Modifier.width(width)) {
                            val start=group*3
                            for(index in start until minOf(start+3,lib.chart.size)) {
                                SongRow(ui,lib.chart[index],index+1) { ui.play(lib.chart,index,"Чарт") }
                            }
                        }
                    }
                }
            }
        }
        item { Header("Настроения и занятия") }
        item { StationGrid(lib.mix,Green) { key,name ->
            ui.playStation(key,name)
            ui.tab(2)
        } }
    }
}

@Composable
fun LoadingOrRetry(error: String?, retry: ()->Unit) {
    if(error!=null) Message(error,"Повторить",retry) else Box(Modifier.fillMaxWidth().padding(30.dp),contentAlignment=Alignment.Center) {
        CircularProgressIndicator(Modifier.size(26.dp),strokeWidth=2.dp)
    }
}

private fun LazyListScope.genreShelf(ui:MusicUi) {
    item { Header("Жанры") }
    item {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width=maxWidth*.54f
            LazyRow(contentPadding=PaddingValues(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                items(stations.entries.filter { it.key.startsWith("genre:") }.chunked(2)) { entries ->
                    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        entries.forEach { (key,title) ->
                            val color=spectrum(key)
                            Row(Modifier.width(width).heightIn(min=62.dp).clip(RoundedCornerShape(13.dp))
                                .background(Brush.linearGradient(listOf(lerp(color.b,Color.Black,.43f),lerp(color.a,Color.Black,.54f))))
                                .clickable { ui.playStation(key,title) }.padding(horizontal=13.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PlayArrow,null)
                                Text(title,Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                                Box(Modifier.size(44.dp).stationArt(color))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.browseFeed(ui: MusicUi) {
    val lib = ui.library
    item {
        LaunchedEffect(Unit) { if (lib.chart.isEmpty()) lib.refresh() }
        val song = lib.chart.firstOrNull()
        Box(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp).heightIn(min=205.dp).clip(RoundedCornerShape(17.dp))
            .clickable { ui.detail=Section("chart","","Чарт Яндекс Музыки","Популярное",song?.cover) }) {
            if(song==null) WaveSilk("mood:calm",ui.look.animations,Modifier.matchParentSize(),banner=true)
            else Artwork(song.cover,Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(.9f)))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text("Чарт",fontSize=30.sp,fontWeight=FontWeight.Bold)
                Text("Популярное в Яндекс Музыке",fontSize=15.sp)
            }
        }
    }
    if(lib.uid!=null) genreShelf(ui)
    if(lib.releases.isNotEmpty()) {
        item { Header("Новые релизы") }
        item { Gallery(lib.releases,ui) }
    }
    if (lib.chart.isEmpty()) item { LoadingOrRetry(lib.chartError,lib::refresh) }
    else {
        if(lib.chart.any { it.artistId!=null }) {
            item { Header("Исполнители") }
            item { Gallery(lib.chart.filter { it.artistId!=null }.distinctBy { it.artistId }.take(14)
                .map { Section("artist",it.artistId!!,it.artist.substringBefore(","),"Исполнитель",it.cover) },ui,true) }
        }
        item { Header("Чарт Яндекс Музыки") }
        songList(ui,lib.chart,"Чарт",numbers=true)
    }
}

@Composable
private fun Tile(index: Int, modifier: Modifier, content: @Composable () -> Unit) {
    val color = listOf(0xfff44f85,0xff9865ff,0xffff8141,0xff009edf)[index]
    Box(modifier.background(Brush.linearGradient(listOf(Color(color),Panel))),contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            repeat(36) { i ->
                drawCircle(Color.White.copy(.18f),w*(.18f+i*.027f),Offset(w*(.76f+.18f*sin(i*.09f+index)),w*.87f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w*.009f))
            }
        }
        content()
    }
}
