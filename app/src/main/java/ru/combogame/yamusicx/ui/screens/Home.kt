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
import dev.chrisbanes.haze.*
import kotlin.math.*

@Composable
fun Home(ui: MusicUi, tab: Int, covers: Map<Sample, Art>, ready: Boolean?, signIn: () -> Unit) {
    val haze = rememberHazeState()
    val pages = rememberSaveableStateHolder()
    val lib = ui.library
    val waveArtwork = rememberWaveArtwork(ui)
    val detail = ui.detail
    val settings = ui.settings
    val first = rememberLazyListState()
    val second = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    var guestMood by rememberSaveable { mutableStateOf(PERSONAL) }
    var launch by remember { mutableStateOf<Offset?>(null) }
    fun openWave(at: Offset) {
        launch = if(ui.look.animations && android.animation.ValueAnimator.areAnimatorsEnabled()) at else null
        guestMood = PERSONAL
        ui.tab(2)
        val current = ui.local.playback
        if (lib.uid != null && (current?.station != lib.mix || !current.playing || current.failed ||
                lib.failedWave != null || AudioState.waveError != null)) ui.waveAction()
    }
    LaunchedEffect(tab) { if(tab!=2) launch=null }
    var overview by rememberSaveable { mutableStateOf(false) }
    SideEffect { ui.signIn = signIn }
    BackHandler(tab != ui.look.start || detail != null || settings.isNotEmpty() || (tab==0 && overview)) {
        when {
            detail != null -> ui.backDetail()
            settings.isNotEmpty() -> ui.settings = if (settings == "Настройки") "" else "Настройки"
            tab != ui.look.start -> ui.tab(ui.look.start)
            else -> overview = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val margin = maxWidth*.0444f
        val top = maxOf(maxHeight*.0621f, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()+4.dp)
        val bottom = maxOf(if (tab==2 && detail==null) 12.dp else 18.dp,
            WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()-8.dp)
        val unit=(maxWidth/405.dp).coerceIn(.87f,1f)
        val waveKey = lib.starting ?: lib.failedWave?.first ?: lib.mix
        val waveControls = tab == 2 && detail == null && lib.uid != null && ui.local.playback?.station == waveKey
        val compact = settings.isNotEmpty() || waveControls
        val footer = bottom+if (ui.local.playback == null || compact) 82.dp else 150.dp
        Box(Modifier.fillMaxSize().then(if (ui.look.blurPanel) Modifier.hazeSource(haze) else Modifier)) {
            if(detail==null && (tab==0 || tab==2)) {
                AnimatedContent(tab,modifier=Modifier.fillMaxSize(),transitionSpec={
                    if(targetState==2 && launch!=null)
                        EnterTransition.None togetherWith (scaleOut(tween(600),targetScale=1.16f)+fadeOut(tween(520)))
                    else EnterTransition.None togetherWith ExitTransition.None
                },label="Вход в волну") { page ->
                    pages.SaveableStateProvider("tab-$page") {
                        if(page==2) WavePage(ui,top,footer,this@BoxWithConstraints.maxHeight,launch,guestMood,waveArtwork) { guestMood=it } else {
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
                    tab == 4 -> Profile(ui,top,footer,signIn)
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
        if (WindowInsets.ime.getBottom(LocalDensity.current)==0) {
            if (tab==2 && detail==null && !ui.look.docked) {
                // Keep the fade outside hazeSource so the glass samples the original card colours.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(footer-16.dp)
                    .background(Brush.verticalGradient(0f to Color.Transparent,.8f to Color.Black)))
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = if(ui.look.docked) 0.dp else margin)
                .padding(bottom = if(ui.look.docked) 0.dp else bottom)) {
                // Only clip the backdrop. The held tab can stretch beyond the panel.
                Box(Modifier.matchParentSize().navigationSurface(haze, ui.look))
                Column(Modifier.padding(bottom = if(ui.look.docked) bottom else 0.dp)) {
                    val track = ui.local.playback
                    if (track != null && !compact) {
                        Column(Modifier.clip(ui.look.panelShape)) { MiniPlayer(ui,track,unit) }
                    }
                    NavigationTabs(ui.look, tab, unit) { index ->
                        if(index==0 && tab==0 && detail==null) {
                            if(overview) overview=false else scrollScope.launch { first.animateScrollToItem(0) }
                        }
                        ui.tab(index)
                    }
                }
            }
        }
    }
    TransferDialog(lib)
    if (lib.mixesOpen) MixSheet(ui)
    ui.selected?.let { SongMenu(ui,it) { ui.selected = null } }
    ArtistPicker(ui)
}

@Composable
private fun MiniPlayer(ui: MusicUi, track: Playback, unit: Float) {
    val motion = rememberCoverMotion(track,ui.look.animations)
    val info = ui.local.info
    val title = track.song?.title ?: info?.title ?: track.title
    var progress by remember(track.current.mediaId) { mutableFloatStateOf(0f) }
    LaunchedEffect(track.current.mediaId,track.playing,track.recording) {
        while (true) {
            progress = track.fractionPlayed()
            if (!track.playing) break
            delay(600)
        }
    }
    Box(Modifier.fillMaxWidth().height(75.dp*unit).swipeUp { ui.open(null) }
        .swipeTrack(track,motion).combinedClickable(onClick = { ui.open(null) },onLongClick = { ui.selected = track.song })) {
        Box(Modifier.align(Alignment.BottomStart).height(1.dp).fillMaxWidth(progress).background(Green.copy(.65f)))
        Row(Modifier.align(Alignment.Center).fillMaxWidth().graphicsLayer {
            translationX = motion.offset * size.width * .28f
            alpha = 1f - abs(motion.offset).coerceAtMost(1f) * .75f
        }.padding(start=12.dp,end=14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (track.song == null) TrackCover(info?.art,title,Modifier.size(41.dp).clip(RoundedCornerShape(10.dp)))
            else Artwork(track.song?.cover,Modifier.size(41.dp),animated=ui.look.animations)
            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f,false),fontSize = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    if(track.song?.explicit==true) { Spacer(Modifier.width(6.dp)); ExplicitBadge() }
                }
                Text(track.message ?: track.song?.artist ?: info?.artist ?: "На устройстве",fontSize = 13.sp,
                    color = when {
                        track.failed -> MaterialTheme.colorScheme.error
                        ui.look.blurPanel -> GlassSecondary
                        else -> Muted
                    },maxLines = 1,overflow = TextOverflow.Ellipsis)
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

@Composable
private fun WaveBanner(ui: MusicUi, unit: Float, openWave: (Offset) -> Unit) {
    val lib = ui.library
    val wave = ui.local.playback?.takeIf { lib.uid != null && it.station != null }
    val busy = lib.waveBusy
    val playing = wave?.playing == true
    val song = wave?.song
    val label = when {
        busy -> "Подбираем треки"
        playing -> "Пауза"
        wave?.failed == true || lib.failedWave != null -> "Повторить"
        wave != null -> "Продолжить"
        else -> "Слушать"
    }
    val key = lib.starting ?: wave?.station ?: lib.mix
    val palette = waveColors(key, song?.id, if (song != null) ui.local.info?.art else null)
    var button by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().heightIn(min = 226.dp*unit), contentAlignment = Alignment.Center) {
        WaveSilk(key, ui.look.animations, Modifier.matchParentSize(), banner=true, songId=song?.id,
            playing=playing && !wave.buffering && !busy, colors=palette)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
            Column(Modifier.clickable(role=Role.Button, onClickLabel="Открыть Волну") {
                ui.tab(2)
            }, horizontalAlignment=Alignment.CenterHorizontally) {
                Text("Моя волна", fontSize = 31.sp, fontWeight = FontWeight.Bold)
                Text(when {
                    busy -> "Подбираем музыку для вас"
                    wave?.failed == true -> "Не удалось воспроизвести трек"
                    playing && wave.buffering -> "Загружаем трек…"
                    song != null -> "${song.artist} · ${song.title}"
                    else -> "Музыкальные рекомендации для вас"
                }, fontSize = 15.sp, color = Color.White.copy(.86f), maxLines=1, overflow=TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.clip(CircleShape).background(Color.White)
                .onGloballyPositioned { button = it.boundsInRoot().center }
                .clickable(enabled=!busy, role=Role.Button) {
                    // Control the active queue in place. A new recommendation starts in the full Wave.
                    if (wave != null && (playing || lib.failedWave == null)) wave.toggle()
                    else openWave(button)
                }
                .then(if (ui.look.animations) Modifier.animateContentSize(tween(190)) else Modifier)
                .padding(start=15.dp,end=21.dp).heightIn(min=48.dp),
                horizontalArrangement=Arrangement.spacedBy(4.dp),
                verticalAlignment=Alignment.CenterVertically) {
                if (busy) CircularProgressIndicator(Modifier.size(21.dp),color=Color.Black,strokeWidth=2.dp)
                else Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,null,Modifier.size(26.dp),tint=Color.Black)
                Text(label,color=Color.Black,fontSize=15.sp,fontWeight=FontWeight.Bold)
            }
        }
    }
}

private fun LazyListScope.feed(ui: MusicUi, unit: Float, openWave: (Offset) -> Unit) {
    val lib = ui.library
    val chartPending = lib.uid != null && lib.chart.isEmpty() && lib.chartError == null
    val likesPending = lib.loading && !lib.ready
    item("banner") { WaveBanner(ui,unit,openWave) }
    item("shortcuts") {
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
                    val pending = when(i) {
                        0 -> chartPending
                        1 -> likesPending
                        3 -> lib.loadingLists
                        else -> false
                    }
                    if (art != null) Artwork(art,mod,radius=16.dp,animated=ui.look.animations)
                    else if (pending) Box(mod.background(Panel))
                    else Tile(i,mod) {
                        Icon(listOf(Icons.Rounded.BarChart,Icons.Rounded.Favorite,Icons.Rounded.History,Icons.Rounded.LibraryMusic)[i],null,Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(title,fontSize=if(unit<.93f) 11.sp else 12.sp,lineHeight=16.sp,
                        maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                    if (i==1 && (likesPending || lib.likedIds.isNotEmpty())) {
                        Text(if (likesPending) " " else "${lib.likedIds.size} всего",color=Muted,fontSize=11.sp)
                    }
                }
            }
        }
    }
    if(lib.uid == null) {
        item { Message("Слушайте свою волну и музыку из коллекции","Войти с Яндекс ID",ui.signIn) }
    } else {
        // Keep the first shelves in their final slots regardless of network response order.
        // Chart albums are a fallback only after the releases request has finished.
        val pending = lib.loadingReleases || (lib.releases.isEmpty() && chartPending)
        item("featured") {
            Shelf(pending,ui.look.animations) {
                if (lib.releases.isNotEmpty()) {
                    Header("Новые релизы") { ui.detail=Section("releases","","Новые релизы","Яндекс Музыка",null) }
                    Gallery(lib.releases,ui)
                } else if(lib.chart.any { it.album!=null }) {
                    Header("Альбомы из чарта") { ui.detail=Section("chart","","Чарт Яндекс Музыки","Популярное",null) }
                    Gallery(lib.chart.filter { it.album!=null }.distinctBy { it.album }.take(18)
                        .map { Section("album",it.album!!,it.albumName ?: it.title,it.artist,it.cover) },ui)
                }
            }
        }
        item("likes") {
            Shelf(likesPending,ui.look.animations,tracks=true) {
                if(lib.likes.isNotEmpty()) {
                    Header("Мои треки") { ui.tab(3) }
                    lib.likes.take(5).forEachIndexed { index, song ->
                        SongRow(ui,song) { ui.play(lib.likes,index,"Мои треки") }
                    }
                }
            }
        }
        item("playlists") {
            Shelf(lib.loadingLists && lib.playlists.isEmpty(),ui.look.animations) {
                if(lib.playlists.isNotEmpty()) {
                    Header("Плейлисты") { ui.detail=Section("lists","","Плейлисты","Библиотека",null) }
                    Gallery(lib.playlists,ui)
                }
            }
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
    }
}

@Composable
private fun Shelf(loading: Boolean, animated: Boolean, tracks: Boolean = false, content: @Composable () -> Unit) {
    AnimatedContent(loading, transitionSpec = {
        val duration = if (animated) 220 else 0
        (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration / 2)))
            .using(SizeTransform(clip=false) { _,_ -> tween(duration) })
    }, label="Загрузка раздела") { pending ->
        Column(Modifier.fillMaxWidth()) {
            if (!pending) content()
            else {
                Box(Modifier.padding(start=16.dp,top=17.dp,bottom=17.dp).size(124.dp,16.dp)
                    .background(Panel,CircleShape))
                if (tracks) repeat(5) {
                    Row(Modifier.height(61.dp).padding(start=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(47.dp).background(Panel,RoundedCornerShape(10.dp)))
                        Box(Modifier.padding(start=13.dp).size(130.dp,14.dp).background(Panel,CircleShape))
                    }
                } else Row(Modifier.fillMaxWidth().padding(start=16.dp), horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    repeat(4) {
                        Column(Modifier.requiredWidth(132.dp)) {
                            Box(Modifier.size(132.dp).background(Panel,RoundedCornerShape(12.dp)))
                            Box(Modifier.padding(top=10.dp,bottom=22.dp).size(88.dp,12.dp).background(Panel,CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LoadingOrRetry(error: String?, retry: ()->Unit) {
    if(error!=null) Message(error,"Повторить",retry) else Box(Modifier.fillMaxWidth().padding(30.dp),contentAlignment=Alignment.Center) {
        CircularProgressIndicator(Modifier.size(26.dp),strokeWidth=2.dp)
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
    if(lib.releases.isNotEmpty()) {
        item { Header("Новые релизы") }
        item { Gallery(lib.releases,ui) }
    }
    if (lib.chart.isEmpty()) item { LoadingOrRetry(lib.chartError,lib::refresh) }
    else {
        if(lib.chart.any { it.artistId!=null }) {
            item { Header("Исполнители") }
            item { Gallery(lib.chart.filter { it.artistId!=null }.distinctBy { it.artistId }.take(14)
                .map { it.credits.firstOrNull() ?: Section("artist",it.artistId!!,it.artist.substringBefore(","),"Исполнитель",it.cover) },ui,true) }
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
