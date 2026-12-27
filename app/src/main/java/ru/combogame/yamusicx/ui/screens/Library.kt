package ru.combogame.yamusicx.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction

@Composable
fun SearchBar(
    query: String, hint: String, change: (String) -> Unit, done: () -> Unit = {},
    outlined: Boolean = false, trailing: (@Composable () -> Unit)? = null
) {
    val focus = LocalFocusManager.current
    val surface = if(outlined) Modifier.clip(CircleShape).border(1.dp,Color.White.copy(.14f),CircleShape)
        else Modifier.clip(RoundedCornerShape(14.dp)).background(Panel)
    BasicTextField(query,change,Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=if(outlined) 0.dp else 6.dp)
        .then(surface), singleLine = true,
        textStyle = LocalTextStyle.current.copy(color = Color.White,fontSize = 16.sp),cursorBrush = SolidColor(Green),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); done() }),
        decorationBox = { input ->
            Row(Modifier.fillMaxWidth().heightIn(min=52.dp).padding(start=15.dp,end=5.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search,null,Modifier.size(21.dp),tint=Muted)
                Box(Modifier.weight(1f).padding(horizontal=9.dp),contentAlignment=Alignment.CenterStart) {
                    if(query.isEmpty()) Text(hint,color=Muted,maxLines=1,fontSize=15.sp,overflow=TextOverflow.Ellipsis)
                    input()
                }
                if(query.isNotEmpty()) Control(Icons.Rounded.Close,"Очистить",22) { change("") }
                else trailing?.invoke()
            }
        })
}

@Composable
private fun Dictation(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val intent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT,"Поиск музыки")
    }
    var available by remember(context) { mutableStateOf(intent.resolveActivity(context.packageManager)!=null) }
    if(!available) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK)
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull { it.isNotBlank() }?.let(onResult)
    }
    Control(Icons.Outlined.Mic,"Голосовой поиск",22) {
        try { launcher.launch(intent) }
        catch (_: ActivityNotFoundException) { available=false }
        catch (_: SecurityException) { available=false }
    }
}

@Composable
private fun QueryHeading(title: String, clear: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start=18.dp,end=5.dp,top=10.dp).heightIn(min=48.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(title.uppercase(),Modifier.weight(1f).semantics { heading() },color=Muted,
            fontSize=12.sp,fontWeight=FontWeight.SemiBold)
        if(clear!=null) Control(Icons.Rounded.Close,"Очистить историю",22,action=clear)
    }
}

@Composable
private fun QueryRow(text: String, select: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { select(text) }.heightIn(min=62.dp).padding(horizontal=18.dp,vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search,null,Modifier.size(22.dp),tint=Muted)
        Text(text,Modifier.padding(start=16.dp),fontSize=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
fun SearchPage(ui: MusicUi, top: Dp, bottom: Dp) {
    val q = ui.query.trim()
    var selected by rememberSaveable(q) { mutableIntStateOf(0) }
    // Keep pagination tied to the cached response. On process recreation only the query survives.
    var page by remember(ui,q) { mutableIntStateOf(if(ui.searchFor==q) ui.searchPage else 0) }
    var canLoad by remember(ui,q) { mutableStateOf(ui.searchFor==q && ui.searchHasMore) }
    var error by remember(q) { mutableStateOf<String?>(null) }
    var retry by remember(q) { mutableIntStateOf(0) }
    var busy by remember(q) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val footer = if(WindowInsets.ime.getBottom(LocalDensity.current)>0) 12.dp else bottom
    val choices = remember(ui.library.chart,ui.library.likes) {
        (ui.library.chart.asSequence()+ui.library.likes.asSequence())
            .map { it.artist.substringBefore(",").trim() }.filter { it.isNotBlank() }.distinct().take(12).toList()
    }
    fun changeQuery(text: String) {
        ui.query=text.take(200)
    }
    fun selectQuery(text: String) {
        focus.clearFocus()
        changeQuery(text)
    }
    fun rememberQuery() {
        if (q.isNotBlank()) ui.history(q)
    }
    val scope=rememberCoroutineScope()
    fun selectCategory(index: Int) {
        selected=index
        scope.launch { list.scrollToItem(0) }
    }
    LaunchedEffect(q,page,retry) {
        error = null
        if(q.isEmpty()) { busy=false; list.scrollToItem(0); return@LaunchedEffect }
        if(ui.searchFor==q && ui.searchPage==page && retry==0) return@LaunchedEffect
        busy = true
        if(page==0) { delay(330); list.scrollToItem(0) }
        try {
            val result = withContext(Dispatchers.IO) { MusicApi.search(q,page) }
            val old = ui.searchResult
            val merge = page>0 && ui.searchFor==q
            ui.searchResult = if(!merge) result else Results(
                (old.tracks+result.tracks).distinctBy { it.id },(old.albums+result.albums).distinctBy { it.id },
                (old.artists+result.artists).distinctBy { it.id },(old.playlists+result.playlists).distinctBy { it.id })
            ui.searchFor = q
            ui.searchPage = page
            canLoad = if(merge) ui.searchResult!=old else result!=Results()
            ui.searchHasMore = canLoad
            busy=false
            delay(650)
            rememberQuery()
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) { error=e.hint() }
        finally { busy=false }
    }
    BackHandler(ui.query.isNotEmpty()) { selectQuery("") }
    Column(Modifier.fillMaxSize().padding(top=top).imePadding()) {
        SearchBar(ui.query,"Поиск",::changeQuery,::rememberQuery,outlined=true) { Dictation(::selectQuery) }
        val filters = listOf("Все","Треки","Альбомы","Исполнители","Плейлисты")
        if(q.isNotBlank()) LazyRow(contentPadding=PaddingValues(16.dp,8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            itemsIndexed(filters) { i,name -> Chip(name,selected==i) { selectCategory(i) } }
        }
        LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(bottom=footer)) {
            if(q.isBlank()) {
                if(ui.suggestions.isNotEmpty()) {
                    item { QueryHeading("Недавние запросы") { ui.history() } }
                    items(ui.suggestions) { QueryRow(it,::selectQuery) }
                }
                if(choices.isEmpty()) item { Message("Введите название песни, альбома или имя исполнителя") }
                else {
                    item { QueryHeading(if(ui.library.chart.isNotEmpty()) "Исполнители из чарта" else "Из вашей коллекции") }
                    items(choices) { QueryRow(it,::selectQuery) }
                }
            } else if(ui.searchFor!=q && busy) {
                items(ui.suggestions.filter { it.contains(q,true) }.take(4)) { QueryRow(it,::selectQuery) }
            } else if(ui.searchFor==q) {
                val r = ui.searchResult
                val trackView = selected==0 || selected==1
                if(trackView && r.tracks.isNotEmpty()) {
                    item { Header("Треки") { selectCategory(1) } }
                    songList(ui,r.tracks,"Поиск",limit=if(selected==0) 4 else r.tracks.size)
                }
                val groups = listOf(r.albums,r.artists,r.playlists)
                groups.forEachIndexed { index,values ->
                    if ((selected==0 || selected==index+2) && values.isNotEmpty()) {
                        item { Header(filters[index+2]) { selectCategory(index+2) } }
                        if (selected==0) item { Gallery(values,ui,index==1) }
                        else items(values) { SectionRow(ui,it) }
                    }
                }
                if (!busy && (selected==0 && groups.all { it.isEmpty() } && r.tracks.isEmpty() ||
                    selected==1 && r.tracks.isEmpty() || selected>=2 && groups[selected-2].isEmpty())) {
                    item { Message("Ничего не найдено") }
                }
                if (selected>0 && canLoad && !busy && error==null) item {
                    TextButton(onClick={ page++ },modifier=Modifier.fillMaxWidth()) { Text("Показать ещё",color=Green) }
                }
            }
            if(q.isNotBlank() && (busy || error!=null)) item { LoadingOrRetry(error) { retry++ } }
        }
    }
}

@Composable
internal fun SectionRow(ui: MusicUi, section: Section, choose: () -> Unit = { ui.detail=section }) {
    Row(Modifier.fillMaxWidth().clickable(onClick=choose).padding(16.dp,7.dp),verticalAlignment=Alignment.CenterVertically) {
        Artwork(section.cover,Modifier.size(58.dp),radius=if(section.type=="artist") 29.dp else 11.dp)
        Column(Modifier.weight(1f).padding(horizontal=14.dp)) {
            Text(section.name,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(section.by,color=Muted,fontSize=13.sp,maxLines=1)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=Muted)
    }
}

@Composable
private fun LibraryTabs(mode: Int, select: (Int) -> Unit, choose: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f,fill=false).clip(CircleShape).border(1.dp,Color.White.copy(.13f),CircleShape)
            .padding(4.dp).selectableGroup().horizontalScroll(rememberScrollState())) {
            listOf("Библиотека","Файлы","Офлайн").forEachIndexed { index,title ->
                val active = mode==index
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(active) {
                    if(active) {
                        withFrameNanos { }
                        requester.bringIntoView()
                    }
                }
                Box(Modifier.bringIntoViewRequester(requester).heightIn(min=44.dp)
                    .clip(CircleShape).background(if(active) Green.copy(.18f) else Color.Transparent)
                    .selectable(selected=active,role=Role.Tab) { select(index) }
                    .padding(horizontal=11.dp,vertical=5.dp),contentAlignment=Alignment.Center) {
                    Text(title,color=if(active) Green else Color.White,fontWeight=FontWeight.Medium,fontSize=14.sp,maxLines=1)
                }
            }
        }
        Box(Modifier.border(1.dp,Color.White.copy(.13f),CircleShape).size(52.dp),contentAlignment=Alignment.Center) {
            Control(Icons.Rounded.Add,"Добавить файлы",24,action=choose)
        }
    }
}

@Composable
private fun GenreChip(label: String, selected: Boolean, click: () -> Unit) {
    val shape=RoundedCornerShape(8.dp)
    Box(Modifier.selectable(selected=selected,role=Role.RadioButton,onClick=click).padding(vertical=6.dp)
        .background(if(selected) Green.copy(.18f) else Color.Transparent,shape)
        .border(1.dp,if(selected) Color.Transparent else Color.White.copy(.15f),shape)
        .heightIn(min=36.dp).padding(horizontal=15.dp,vertical=5.dp),contentAlignment=Alignment.Center) {
        Text(label,fontSize=14.sp,color=if(selected) Green else Color.White)
    }
}

@Composable
fun CollectionPage(ui: MusicUi,covers: Map<Sample, Art>,ready: Boolean?,top: Dp,bottom: Dp) {
    val lib = ui.library
    var mode by rememberSaveable { mutableIntStateOf(if(lib.uid==null) 1 else 0) }
    LaunchedEffect(ui.openOffline) {
        if(ui.openOffline) { mode=2; ui.openOffline=false }
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    val local=ui.local
    val current=local.playback
    val state=rememberLazyListState()
    val footer=if(WindowInsets.ime.getBottom(LocalDensity.current)>0) 12.dp else bottom
    val copied=remember(ui.offline.entries) { ui.offline.entries.map { it.key }.toSet() }
    val genres = remember(lib.likes) { lib.likes.mapNotNull { it.genre }.distinct().take(10) }
    val queryText = filter.trim()
    val results = remember(lib.likes,queryText,genre,sort) {
        val matched=lib.likes.filter {
            (genre==null || genre==it.genre) && (it.title.contains(queryText,true) || it.artist.contains(queryText,true))
        }
        when(sort) {
            1 -> matched.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            2 -> matched.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist })
            else -> matched
        }
    }
    LaunchedEffect(genres,lib.loading) {
        if(!lib.loading && genre?.let { it !in genres }==true) genre=null
    }
    val scope=rememberCoroutineScope()
    fun resetPosition() { scope.launch { state.scrollToItem(0) } }
    Column(Modifier.fillMaxSize().padding(top=top).imePadding()) {
        LibraryTabs(mode,{ mode=it },local.choose)
        if(mode==2) OfflinePage(ui,footer) { mode=1 }
        else if(mode==1) {
            val context=LocalContext.current
            var query by rememberSaveable { mutableStateOf("") }
            val shown=remember(local.files,query) {
                local.files.filter { it.mediaMetadata.title.toString().contains(query.trim(),ignoreCase=true) }
            }
            val listState=rememberLazyListState()
            var confirm by remember { mutableStateOf(false) }
            if(confirm) AlertDialog(onDismissRequest={confirm=false},
                title={Text("Сохранить в офлайне?")},
                text={Text("Выбрано файлов · ${shown.size}. Уже сохранённые пропустим. При отмене готовые копии останутся.")},
                confirmButton={TextButton(onClick={ confirm=false; ui.offline.copyAll(shown) }) { Text("Сохранить") }},
                dismissButton={TextButton(onClick={ confirm=false }) { Text("Отмена") }})
            if(local.files.isNotEmpty()) SearchBar(query,"Поиск по имени файла",{ query=it })
            LaunchedEffect(query) { if(query.isNotBlank()) listState.scrollToItem(0) }
            Box(Modifier.padding(horizontal=16.dp)) { OfflineProgress(ui.offline) }
            LazyColumn(Modifier.fillMaxWidth(),state=listState,contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=footer)) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text("На устройстве",fontSize=22.sp,fontWeight=FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=10.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick={ local.choose?.invoke() },enabled=local.choose!=null) { Text("Выбрать файлы") }
                        if(shown.size>1) TextButton(enabled=!ui.offline.busy,onClick={confirm=true}) {
                            Text("Сохранить офлайн · ${shown.size}")
                        }
                    }
                    if(ready==false) Text("Ошибка проверки JNI")
                    local.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    if(local.files.isNotEmpty() && shown.isEmpty()) Message("Ничего не найдено","Сбросить поиск") { query="" }
                }
                if(local.files.isNotEmpty()) {
                    itemsIndexed(shown,key={_,item -> item.requestMetadata.mediaUri.toString() }) { index,item ->
                        val uri=item.requestMetadata.mediaUri
                        val tags by produceState<TrackInfo?>(null,uri) {
                            if(uri!=null) value=withContext(Dispatchers.IO) { readInfo(context,uri) }
                        }
                        val title=tags?.title ?: item.mediaMetadata.title.toString()
                        Row(Modifier.fillMaxWidth().clickable { lib.cancelMix(); local.playFile(index,shown) }
                            .heightIn(min=61.dp),verticalAlignment=Alignment.CenterVertically) {
                            TrackCover(tags?.art,title,Modifier.size(47.dp).clip(RoundedCornerShape(10.dp)))
                            Column(Modifier.weight(1f).padding(start=12.dp)) {
                                Text(title,color=if(current?.uri==uri) Green else Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                                Text(tags?.artist ?: "На устройстве",color=Muted,fontSize=13.sp,maxLines=1)
                            }
                            val key=remember(uri) { uri?.let(::copyKey) }
                            if(key in copied)
                                Control(Icons.Rounded.OfflinePin,"В офлайне · $title") { mode=2 }
                            else IconButton(enabled=!ui.offline.busy,onClick={ ui.offline.copy(item) }) {
                                Icon(Icons.Rounded.Download,"Сохранить офлайн · $title")
                            }
                        }
                    }
                } else if(current!=null && current.song==null) item { QueueList(current,Modifier.fillMaxWidth().heightIn(max=450.dp)) }
                else if(lib.uid==null && current==null) item {
                    Text("Тестовая подборка",color=Muted)
                    Sample.entries.forEach { item ->
                        Row(Modifier.fillMaxWidth().swipeUp { ui.open(item) }.clickable { ui.open(item) },verticalAlignment=Alignment.CenterVertically) {
                            Cover(covers[item],null,Modifier.size(52.dp))
                            Column(Modifier.padding(12.dp)) {
                                Text(item.title)
                                Text(item.artist,color=Muted,fontSize=13.sp)
                            }
                        }
                    }
                }
            }
        } else if(lib.uid==null) Message("Мои треки и плейлисты появятся после входа","Войти с Яндекс ID",ui.signIn)
        else {
            SearchBar(filter,"Поиск по моим трекам",{ filter=it; resetPosition() }) {
                var open by remember { mutableStateOf(false) }
                Box {
                    Control(Icons.Outlined.Settings,"Сортировка треков",22,active=sort!=0) { open=true }
                    DropdownMenu(expanded=open,onDismissRequest={ open=false }) {
                        if(lib.moreLikes) Text("В загруженной части списка",Modifier.padding(16.dp),color=Muted,fontSize=13.sp)
                        listOf("Порядок в коллекции","По названию","По исполнителю").forEachIndexed { index,title ->
                            DropdownMenuItem(text={ Text(title) },leadingIcon={ RadioButton(selected=sort==index,onClick=null) },
                                onClick={ sort=index; open=false; resetPosition() })
                        }
                    }
                }
            }
            LazyColumn(state=state,contentPadding=PaddingValues(bottom=footer)) {
                if(queryText.isEmpty()) {
                    item {
                        val shortcuts=listOf(
                            Section("history","","Недавнее","В этом сеансе",lib.history.firstOrNull()?.cover),
                            Section("lists","","Плейлисты","Библиотека",lib.playlists.firstOrNull()?.cover),
                            Section("myAlbums","","Альбомы","По моим трекам",lib.likes.firstOrNull()?.cover),
                            Section("myArtists","","Исполнители","По моим трекам",lib.likes.getOrNull(1)?.cover)
                        )
                        LazyRow(contentPadding=PaddingValues(18.dp,12.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                            items(shortcuts+lib.playlists) { s ->
                                Column(Modifier.width(96.dp).clickable { ui.detail=s },horizontalAlignment=Alignment.CenterHorizontally) {
                                    Artwork(s.cover,Modifier.size(96.dp),radius=16.dp)
                                    Text(s.name,Modifier.padding(top=6.dp),maxLines=1,fontSize=12.sp,overflow=TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if(lib.listsError!=null) item { LoadingOrRetry(lib.listsError,lib::loadLists) }
                }
                item {
                    Row(Modifier.padding(start=18.dp,end=4.dp,top=6.dp),verticalAlignment=Alignment.CenterVertically) {
                        val count=if(genre!=null || queryText.isNotEmpty()) results.size else lib.likedIds.size
                        Row(Modifier.weight(1f).semantics(mergeDescendants=true) { heading() },verticalAlignment=Alignment.CenterVertically) {
                            Text("Мои треки",Modifier.weight(1f,fill=false),fontSize=21.sp,fontWeight=FontWeight.SemiBold)
                            Text("  $count",color=Muted,fontSize=17.sp)
                        }
                        Control(Icons.Rounded.Shuffle,"Случайный порядок",action=if(results.isEmpty()) null else {
                            { ui.play(results.shuffled(),0,"Мои треки") }
                        })
                        Control(Icons.Rounded.Refresh,"Обновить библиотеку") { lib.loadLikes(); lib.loadLists() }
                    }
                }
                if(genres.isNotEmpty()) item {
                    LazyRow(Modifier.selectableGroup(),horizontalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(18.dp,5.dp)) {
                        item { GenreChip("Все",genre==null) { genre=null; resetPosition() } }
                        items(genres) { value -> GenreChip(genreName(value),genre==value) { genre=value; resetPosition() } }
                    }
                }
                songList(ui,results,"Мои треки")
                when {
                    lib.loading || lib.likesError!=null -> item { LoadingOrRetry(lib.likesError) { lib.loadLikes() } }
                    lib.moreLikes -> item { TextButton(onClick={ lib.loadLikes(true) },modifier=Modifier.fillMaxWidth()) {
                        Text("Показать ещё",color=Green)
                    } }
                    results.isEmpty() && (queryText.isNotEmpty() || genre!=null) -> item {
                        Message("Ничего не найдено","Сбросить фильтры") { filter=""; genre=null; resetPosition() }
                    }
                    results.isEmpty() -> item { Message("В этом разделе пока нет треков") }
                }
            }
        }
    }
}

private fun genreName(value: String) = when(value) {
    "rusrap" -> "Русский рэп"
    "ruspop" -> "Русская поп-музыка"
    "rusrock" -> "Русский рок"
    "rap","hiphop" -> "Хип-хоп"
    "electronics" -> "Электроника"
    "pop" -> "Поп"
    "rock" -> "Рок"
    "dance" -> "Танцевальная"
    "alternative" -> "Альтернатива"
    "foreignrap" -> "Зарубежный рэп"
    else -> value.replaceFirstChar { it.uppercase() }
}

@Composable
fun DetailPage(ui:MusicUi,s:Section,top:Dp,bottom:Dp) {
    var list by remember(s) { mutableStateOf<List<Song>?>(null) }
    var retry by remember(s) { mutableIntStateOf(0) }
    var error by remember(s) { mutableStateOf<String?>(null) }
    var filter by rememberSaveable(s) { mutableStateOf("") }
    var search by rememberSaveable(s) { mutableStateOf(false) }
    var page by remember(s) { mutableIntStateOf(0) }
    var more by remember(s) { mutableStateOf(false) }
    var loading by remember(s) { mutableStateOf(false) }
    val lib=ui.library
    val artist=s.type=="artist"
    var expanded by rememberSaveable(s) { mutableStateOf(false) }
    var profile by remember(s) { mutableStateOf<ArtistProfile?>(null) }
    var profileError by remember(s) { mutableStateOf<String?>(null) }
    var profileRetry by remember(s) { mutableIntStateOf(0) }
    if (artist) LaunchedEffect(s,profileRetry) {
        lib.loadFollowedArtists()
        profileError=null
        try { profile=withContext(Dispatchers.IO) { MusicApi.artist(s.id) } }
        catch(e:Exception) { profileError=e.hint() }
    }
    LaunchedEffect(s,retry,page) {
        loading=true
        error=null
        try {
            val batch=when(s.type) {
                "history" -> lib.history
                "chart" -> lib.chart.ifEmpty { fetch { MusicApi.chart() } }
                "similar" -> fetch { MusicApi.similar(s.id) }
                "lists","releases","myAlbums","myArtists" -> emptyList()
                else -> fetch { MusicApi.content(s,page) }
            }
            val old=list.orEmpty()
            list=if(page==0) batch else (old+batch).distinctBy { it.id }
            more=artist && batch.isNotEmpty() && list.orEmpty().size>old.size
        } catch(e:Exception) { error=e.hint() } finally { loading=false }
    }
    BackHandler(search) { search=false; filter="" }
    Column(Modifier.fillMaxSize().padding(top=top).imePadding()) {
        Row(Modifier.padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Control(Icons.AutoMirrored.Rounded.ArrowBack,"Назад",action=ui::backDetail)
            Text(if(artist && !search) "Исполнитель" else s.name,Modifier.weight(1f),fontSize=19.sp,
                fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(s.type!="lists" && s.type!="releases") Control(Icons.Rounded.Search,"В списке") { search=!search; filter="" }
        }
        if(search) SearchBar(filter,"Поиск по трекам",{ filter=it })
        val tracks = list.orEmpty().ifEmpty { profile?.popular.orEmpty() }
        val shown = remember(tracks,filter) { tracks.filter { it.title.contains(filter,true) || it.artist.contains(filter,true) } }
        val state = rememberLazyListState()
        val preview = artist && !search && !expanded && shown.size > 5
        LazyColumn(state=state,contentPadding=PaddingValues(bottom=bottom)) {
            if (artist && !search) {
                item { ArtistHero(ui,profile?.artist ?: s,profile?.likes,shown,state) }
                if (profileError!=null) item { Message(profileError.orEmpty(),"Обновить карточку") { profileRetry++ } }
                if (shown.isNotEmpty()) item { Header("Треки") }
            }
            when {
                s.type=="myAlbums" || s.type=="myArtists" -> {
                    val albums = s.type=="myAlbums"
                    val entries = lib.likes.mapNotNull { song ->
                        if (albums) song.album?.let { Section("album",it,song.albumName ?: song.title,song.artist,song.cover) }
                        else song.credits.firstOrNull() ?: song.artistId?.let { Section("artist",it,song.artist.substringBefore(","),"Исполнитель",null) }
                    }.distinctBy { it.id }.filter { it.name.contains(filter,true) || it.by.contains(filter,true) }
                    items(entries) { SectionRow(ui,it) }
                    if(entries.isEmpty()) item { Message("Ничего не найдено") }
                    if(lib.moreLikes) item { TextButton(onClick={ lib.loadLikes(true) },modifier=Modifier.fillMaxWidth()) { Text("Показать ещё",color=Green) } }
                }
                s.type=="releases" -> items(lib.releases) { SectionRow(ui,it) }
                s.type=="lists" -> {
                    items(lib.playlists) { SectionRow(ui,it) }
                    if(lib.playlists.isEmpty()) item { Message(lib.listsError ?: "Плейлистов пока нет","Обновить",lib::loadLists) }
                }
                list==null && shown.isEmpty() -> item { LoadingOrRetry(error) { retry++ } }
                shown.isEmpty() -> item {
                    if(filter.isNotBlank()) Message("Ничего не найдено","Сбросить поиск") { filter="" }
                    else Message("Здесь пока нет доступных треков","Обновить") { page=0; retry++ }
                }
                else -> {
                    if (!search && s.type!="chart" && !artist) item {
                        Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Artwork(s.cover ?: shown.first().cover,Modifier.size(174.dp),radius=14.dp)
                            Text(s.name,Modifier.padding(top=12.dp),fontWeight=FontWeight.SemiBold,fontSize=21.sp,maxLines=2)
                            Text(s.by,color=Muted)
                            if(s.type=="playlist" && lib.uid!=null) {
                                TextButton(enabled=!lib.loading,onClick={
                                    if(!lib.ready) lib.loadLikes()
                                    else lib.preview=planTransfer(shown,lib.likedIds)
                                }) { Text(if(lib.ready) "Перенести в «Мне нравится»" else "Обновить лайки") }
                            }
                            Row(Modifier.padding(top=14.dp),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                Button(onClick={ ui.play(shown,0,s.name) },colors=ButtonDefaults.buttonColors(containerColor=Color.White)) {
                                    Icon(Icons.Rounded.PlayArrow,null,tint=Color.Black)
                                    Text(" Слушать",color=Color.Black)
                                }
                                Control(Icons.Rounded.Shuffle,"Перемешать") { ui.play(shown.shuffled(),0,s.name) }
                            }
                        }
                    }
                    songList(ui,shown,s.name,numbers=s.type=="chart",limit=if(preview) 5 else shown.size)
                }
            }
            if(artist && (list!=null || shown.isNotEmpty())) item {
                if(preview) TextButton(onClick={ expanded=true },modifier=Modifier.fillMaxWidth()) { Text("Все треки",color=Green) }
                else if(loading || error!=null) LoadingOrRetry(error) { retry++ }
                else if(more) TextButton(onClick={ page++ },modifier=Modifier.fillMaxWidth()) { Text("Показать ещё",color=Green) }
            }
            if (artist && !search) artistGalleries(ui,profile,shown)
        }
    }
}

@Composable
internal fun TransferDialog(lib:LibraryModel) {
    val plan=lib.preview
    val result=lib.report
    if(plan==null && result==null) return
    fun close() { if(!lib.transferring) { lib.preview=null; lib.report=null } }
    AlertDialog(onDismissRequest=::close,
        title={ Text(if(result==null) "Перенос в «Мне нравится»" else "Итоги переноса") },
        text={
            LazyColumn(Modifier.heightIn(max=360.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(result!=null) {
                    item { Text("Добавлено ${result.added} · пропущено ${result.skipped} · осталось ${result.remaining}") }
                    if(result.failed.isNotEmpty()) item { Text("Не удалось добавить · ${result.failed.size}",color=MaterialTheme.colorScheme.error) }
                } else if(plan!=null) {
                    item { Text("Уже в коллекции ${plan.liked} · повторов ${plan.repeats}") }
                    item { Text(if(lib.transferring) "Обработано ${lib.transferred} из ${plan.songs.size}"
                        else "Будет добавлено в ваш аккаунт · ${plan.songs.size}",color=Green) }
                }
                items(result?.failed ?: plan?.songs.orEmpty()) { Text("${it.artist} — ${it.title}",fontSize=14.sp) }
            }
        },
        confirmButton={
            if(lib.transferring) TextButton(enabled=!lib.stopTransfer,onClick={ lib.stopTransfer=true }) { Text("Остановить") }
            else if(plan!=null && plan.songs.isNotEmpty()) TextButton(onClick=lib::confirmTransfer) { Text("Добавить ${plan.songs.size}") }
        },
        dismissButton={ if(!lib.transferring) TextButton(onClick=::close) { Text(if(result!=null) "Готово" else "Отмена") } })
}
