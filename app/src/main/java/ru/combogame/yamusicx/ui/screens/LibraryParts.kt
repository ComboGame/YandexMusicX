package ru.combogame.yamusicx.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*

class MusicUi(
    val library: LibraryModel,
    val local: LocalPlayer,
    val look: Appearance,
    val offline: OfflineModel,
    val switchTab: (Int) -> Unit,
    val open: (Sample?) -> Unit
) {
    var detail: Section?
        get() = library.detail.value
        set(value) {
            val current = detail
            if (value == null) library.artistParents.clear()
            else if (current?.type == "artist" && (current.type != value.type || current.id != value.id)) {
                library.artistParents.addLast(current)
            }
            library.detail.value = value
        }
    fun backDetail() { library.detail.value = library.artistParents.removeLastOrNull() }
    var selected by mutableStateOf<Song?>(null)
    var pendingArtists by mutableStateOf<Song?>(null)
    fun openArtist(song: Song) {
        val artist = song.credits.singleOrNull()
        when {
            artist != null -> detail = artist
            song.credits.isEmpty() && song.artistId != null && ',' !in song.artist ->
                detail = Section("artist",song.artistId,song.artist,"Исполнитель",null)
            else -> pendingArtists = song
        }
    }
    var openOffline by mutableStateOf(false)
    var settings by library.settings
    var query by library.query
    var searchResult by mutableStateOf(Results())
    var searchFor by mutableStateOf("")
    var searchPage = 0
    var searchHasMore = false
    private val historyKey=MusicApi.profile?.let { "search.$it" }
    var suggestions by mutableStateOf(historyKey?.let { key ->
        runCatching {
            val saved=org.json.JSONArray(look.prefs.getString(key,"[]"))
            List(minOf(12,saved.length())) { saved.getString(it) }
        }.getOrNull()
    }.orEmpty())
        private set
    fun history(query: String?=null) {
        suggestions=if(query==null) emptyList() else (listOf(query)+suggestions).distinctBy { it.lowercase() }.take(12)
        historyKey?.let { key ->
            val edit=look.prefs.edit()
            if(query==null) edit.remove(key) else edit.putString(key,org.json.JSONArray(suggestions).toString())
            edit.apply()
        }
    }
    var showOptions = false
    var signIn: () -> Unit = {}

    fun offlinePage() { openOffline=true; tab(3) }
    fun tab(num: Int) { detail = null; settings = ""; switchTab(num) }
    fun likeIcon(liked: Boolean) = if (look.heart) {
        if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder
    } else if (liked) Icons.Rounded.Check else Icons.Rounded.Add

    fun like(song: Song) {
        val entry=local.playback?.takeIf { it.song?.id==song.id && it.station!=null }?.current?.mediaId
        library.like(song) { if(entry!=null) AudioState.react?.invoke(entry,true) }
    }
    fun dislikeWaveEntry(entry: String) {
        val track = local.playback ?: return
        if (track.station == null || track.controller.currentMediaItem?.mediaId != entry || track.current.mediaId != entry ||
            track.song?.batch.isNullOrBlank()) return
        AudioState.react?.invoke(entry, false)
        if (track.controller.hasNextMediaItem()) track.move(true)
        else AudioState.nextWave?.invoke(entry)
    }
    fun search(text: String) { query = text; tab(1) }
    fun play(songs: List<Song>, index: Int, name: String) {
        if (library.uid == null) signIn() else { library.cancelMix(); local.play(songs,index,name) }
    }
    fun mix(key: String = library.mix, name: String = stations[key] ?: library.mixName, restart: Boolean = false) {
        if (library.uid == null) signIn() else library.wave(local,key,name,restart)
    }
}

fun clockText(ms: Long) = "%02d:%02d".format(ms/60000,ms/1000%60)

@Composable
fun Artwork(url: String?, modifier: Modifier, title: String = "", radius: Dp = 10.dp, animated: Boolean = true) {
    Box(modifier.clip(RoundedCornerShape(radius)).background(Panel),contentAlignment = Alignment.Center) {
        var failed by remember(url) { mutableStateOf(false) }
        if (url.isNullOrBlank() || failed) {
            Icon(Icons.Rounded.MusicNote,null,tint = Muted)
        } else {
            val context = LocalContext.current
            val request = remember(context,url,animated) {
                ImageRequest.Builder(context).data(url)
                    .crossfade(if (animated && android.animation.ValueAnimator.areAnimatorsEnabled()) 210 else 0)
                    .build()
            }
            AsyncImage(request,title.ifBlank { null },Modifier.fillMaxSize(),contentScale = ContentScale.Crop,
                onError = { failed = true })
        }
    }
}

@Composable
fun Header(title: String, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 50.dp)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),fontSize = 17.sp,fontWeight = FontWeight.SemiBold)
        if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,Modifier.size(29.dp)
            .background(Color.White.copy(.12f),CircleShape).padding(2.dp))
    }
}

@Composable
fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape).background(if(active) Green.copy(.17f) else Panel)
        .selectable(selected=active,onClick=onClick).padding(horizontal = 16.dp,vertical = 10.dp)) {
        Text(label,color = if(active) Green else Color.White,fontWeight = FontWeight.Medium,fontSize = 14.sp)
    }
}

@Composable
fun Message(message: String, action: String? = null, retry: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message,color = Muted,fontSize = 15.sp,textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) TextButton(onClick = retry) { Text(action,color = Green) }
    }
}

@Composable
internal fun ExplicitBadge() {
    val ink = Color.White.copy(.76f)
    Box(Modifier.clearAndSetSemantics { contentDescription = "Ненормативная лексика" }
        .border(1.dp, ink.copy(alpha = .58f), RoundedCornerShape(5.dp))
        .defaultMinSize(21.dp, 16.dp).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
        Text("E", fontWeight = FontWeight.Bold, color = ink, fontSize = 10.sp, lineHeight = 14.sp)
    }
}

@Composable
fun SongRow(ui: MusicUi, song: Song, number: Int? = null, play: () -> Unit) {
    val current = ui.local.playback?.song?.id == song.id
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = play,onLongClick = { ui.selected = song })
        .padding(start = 16.dp,end = 1.dp).heightIn(min = 61.dp),verticalAlignment = Alignment.CenterVertically) {
        Artwork(song.cover,Modifier.size(47.dp),radius = 10.dp,animated=ui.look.animations)
        if (number != null) Text(number.toString(),Modifier.width(38.dp),fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,color = Muted)
        Column(Modifier.weight(1f).padding(start = if (number == null) 13.dp else 0.dp,end = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.title,Modifier.weight(1f,false),maxLines = 1,overflow = TextOverflow.Ellipsis,fontSize = 15.sp,
                    color = if (current) Green else Color.White)
                if (song.explicit) {
                    Spacer(Modifier.width(5.dp))
                    ExplicitBadge()
                }
            }
            Text(song.artist, maxLines = 1,overflow = TextOverflow.Ellipsis,fontSize = 13.sp,color = Muted)
        }
        if (song.duration > 0) Text(clockText(song.duration),color = Muted,fontSize = 12.sp)
        Control(Icons.Rounded.MoreVert,"Меню трека",21) { ui.selected = song }
    }
}

fun LazyListScope.songList(ui: MusicUi, list: List<Song>, name: String, numbers: Boolean = false, limit: Int = list.size) {
    items(minOf(list.size,limit)) { i -> SongRow(ui,list[i],if(numbers) i+1 else null) { ui.play(list,i,name) } }
}

@Composable
fun Gallery(sections: List<Section>, ui: MusicUi, circle: Boolean = false) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items(sections) { s ->
            Column(Modifier.width(132.dp).clickable { ui.detail = s }) {
                Artwork(s.cover,Modifier.size(132.dp),radius = if (circle) 66.dp else 12.dp,animated=ui.look.animations)
                Text(s.name,Modifier.padding(top = 7.dp),fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Text(s.by,color = Muted,fontSize = 12.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

fun shareSong(context: android.content.Context, song: Song) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT,"${song.artist} — ${song.title}\nhttps://music.yandex.ru/track/${song.id}")
    }
    context.startActivity(android.content.Intent.createChooser(send,"Поделиться"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(ui: MusicUi, song: Song, close: () -> Unit) {
    val context = LocalContext.current
    val lib = ui.library
    ModalBottomSheet(onDismissRequest = close,containerColor = Color.Black) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.cover,Modifier.size(46.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(song.title, Modifier.weight(1f, false), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (song.explicit) { Spacer(Modifier.width(6.dp)); ExplicitBadge() }
                    }
                    Text(song.artist,color = Muted,maxLines = 1)
                }
            }
            @Composable fun Choice(icon: ImageVector, title: String, click: () -> Unit) {
                Row(Modifier.fillMaxWidth().clickable { close(); click() }.padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon,null,tint = Muted)
                    Text(title,Modifier.padding(start=16.dp),fontSize = 16.sp)
                }
            }
            val liked = song.id in lib.likedIds
            if (lib.uid != null) {
                Choice(ui.likeIcon(liked),
                    if (liked) "Убрать из «Мне нравится»" else "Мне нравится") { ui.like(song) }
                ui.local.playback?.takeIf { it.song?.id == song.id && it.station != null && !it.song?.batch.isNullOrBlank() }
                    ?.let { track ->
                        Choice(Icons.Outlined.ThumbDown,"Не нравится в Волне") { ui.dislikeWaveEntry(track.current.mediaId) }
                    }
                if(!ui.offline.busy) Choice(Icons.Rounded.Download,"Сохранить офлайн · ${AudioState.downloads.label}") {
                    ui.offline.download(song)
                    ui.offlinePage()
                }
                Choice(Icons.Rounded.Sensors,"Волна по треку") { ui.mix("track:${song.id}",song.title,true) }
                Choice(Icons.Rounded.SkipNext,"Воспроизвести далее") { ui.local.enqueue(song,true) }
                Choice(Icons.Rounded.Add,"Добавить в конец очереди") { ui.local.enqueue(song,false) }
            }
            Choice(Icons.Rounded.Person,"Исполнитель") { ui.openArtist(song) }
            song.album?.let { id ->
                Choice(Icons.Rounded.Album,"Открыть альбом") { ui.detail = Section("album",id,song.albumName ?: song.title,song.artist,song.cover) }
            }
            Choice(Icons.Rounded.LibraryMusic,"Похожие треки") { ui.detail = Section("similar",song.id,"Похожие треки",song.title,song.cover) }
            Choice(Icons.Outlined.Share,"Поделиться") { shareSong(context,song) }
        }
    }
}
