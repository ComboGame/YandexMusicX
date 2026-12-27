package ru.combogame.yamusicx.ui.screens

import android.animation.ValueAnimator
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.fetch
import ru.combogame.yamusicx.hint
import ru.combogame.yamusicx.ui.components.Control
import ru.combogame.yamusicx.ui.theme.*
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistPicker(ui: MusicUi) {
    val song = ui.pendingArtists ?: return
    var artists by remember(song) { mutableStateOf(song.credits) }
    var error by remember(song) { mutableStateOf<String?>(null) }
    var retry by remember(song) { mutableIntStateOf(0) }
    fun select(artist: Section) {
        ui.pendingArtists = null
        ui.detail = artist
    }
    // Older saved queues have a single artist ID and a combined display string.
    LaunchedEffect(song,retry) {
        if (artists.isNotEmpty()) return@LaunchedEffect
        error = null
        try {
            artists = fetch { MusicApi.tracks(listOf(song.id)).firstOrNull()?.credits.orEmpty() }
            if (artists.isEmpty()) error = "Нет сведений об исполнителе"
            artists.singleOrNull()?.let(::select)
        } catch (e: Exception) { error = e.hint() }
    }
    ModalBottomSheet(onDismissRequest = { ui.pendingArtists=null },containerColor = Panel) {
        Header("Выберите исполнителя")
        if (artists.isEmpty()) {
            LoadingOrRetry(error) { retry++ }
            if (error != null) {
                song.artistId?.let { id ->
                    val primary = Section("artist",id,song.artist.substringBefore(","),"Исполнитель",null)
                    SectionRow(ui,primary) { select(primary) }
                }
                TextButton(onClick={ ui.pendingArtists=null; ui.search(song.artist) },modifier=Modifier.fillMaxWidth()) {
                    Text("Искать по имени")
                }
            }
        } else LazyColumn(contentPadding=PaddingValues(bottom=20.dp)) {
            items(artists,key={it.id}) { artist -> SectionRow(ui,artist) { select(artist) } }
        }
    }
}

@Composable
internal fun ArtistHero(ui: MusicUi, artist: Section, likes: Long?, songs: List<Song>, state: LazyListState) {
    val lib = ui.library
    val moving = ui.look.animations && ValueAnimator.areAnimatorsEnabled()
    val following = lib.followedArtists?.contains(artist.id)
    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
        val heroHeight = (maxWidth * .72f).coerceIn(230.dp,350.dp)
        val accent = Green
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(accent.copy(.34f),Panel))),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Person,null,Modifier.size(120.dp),tint=Color.White.copy(.14f))
            if (artist.cover!=null) AsyncImage(artist.cover,null,
                Modifier.fillMaxSize().graphicsLayer {
                    if (moving && state.firstVisibleItemIndex == 0) translationY = state.firstVisibleItemScrollOffset * .32f
                },contentScale=ContentScale.Crop)
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(.06f), .37f to Color.Transparent, .78f to Color.Black.copy(.72f), 1f to Color.Black
        )))
        Column(Modifier.fillMaxWidth().heightIn(min=heroHeight).padding(start=18.dp,end=18.dp,top=90.dp),
            verticalArrangement=Arrangement.Bottom) {
            Text(artist.name,Modifier.semantics { heading() },fontSize=34.sp,lineHeight=38.sp,
                fontWeight=FontWeight.Bold,maxLines=3,overflow=TextOverflow.Ellipsis,
                style=LocalTextStyle.current.copy(shadow=Shadow(Color.Black.copy(.8f),blurRadius=18f)))
            Row(Modifier.fillMaxWidth().padding(top=5.dp).heightIn(min=48.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if (likes!=null) {
                    Icon(Icons.Rounded.Favorite,"Лайки",Modifier.size(17.dp),tint=Green)
                    Text(remember(likes) { NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru-RU")).format(likes) },
                        fontSize=15.sp,color=Color.White,fontWeight=FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                if (following!=null) {
                    OutlinedButton(onClick={ lib.toggleArtist(artist.id) },enabled=artist.id !in lib.pendingFollows,
                        contentPadding=PaddingValues(horizontal=12.dp,vertical=6.dp),
                        border=BorderStroke(1.dp,if(following) Green.copy(.52f) else Color.White.copy(.5f)),
                        colors=ButtonDefaults.outlinedButtonColors(contentColor=if(following) Green else Color.White)) {
                        Icon(if(following) Icons.Rounded.Check else Icons.Rounded.Add,null,Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if(following) "Вы подписаны" else "Подписаться",fontSize=13.sp,lineHeight=16.sp)
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=6.dp,top=10.dp,bottom=8.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
        Button(onClick={ ui.play(songs,0,artist.name) },enabled=songs.isNotEmpty(),
            modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(6.dp),
            colors=ButtonDefaults.buttonColors(containerColor=Green,contentColor=Color.Black)) {
            Icon(Icons.Rounded.PlayArrow,null)
            Text("Слушать",fontWeight=FontWeight.SemiBold,fontSize=15.sp)
        }
        Button(onClick={ ui.mix("artist:${artist.id}",artist.name,true) },
            modifier=Modifier.weight(1f).heightIn(min=48.dp).semantics { contentDescription="Волна по исполнителю" },
            contentPadding=PaddingValues(6.dp),colors=ButtonDefaults.buttonColors(
                containerColor=Green.copy(.15f),contentColor=Green)) {
            Icon(Icons.Rounded.Sensors,null)
            Text(" Волна",fontWeight=FontWeight.SemiBold,fontSize=15.sp)
        }
        val shuffle: () -> Unit = { ui.play(songs.shuffled(),0,artist.name) }
        Control(Icons.Rounded.Shuffle,"Перемешать",action=shuffle.takeIf { songs.isNotEmpty() })
    }
}

internal fun LazyListScope.artistGalleries(ui: MusicUi, profile: ArtistProfile?, tracks: List<Song>) {
    val albums = profile?.albums.orEmpty().ifEmpty {
        tracks.mapNotNull { song ->
            song.album?.let { Section("album",it,song.albumName ?: song.title,song.artist,song.cover) }
        }.distinctBy { it.id }
    }
    if (albums.isNotEmpty()) {
        item { Header("Альбомы") }
        item { Gallery(albums,ui) }
    }
    if (profile!=null && profile.similar.isNotEmpty()) {
        item { Header("Похожие исполнители") }
        item { Gallery(profile.similar,ui,true) }
    }
}
