package ru.combogame.yamusicx.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*

private fun sizeText(bytes:Long) = when {
    bytes<1024 -> "$bytes Б"
    bytes<MIB -> "${bytes/1024} КБ"
    else -> "%.1f МБ".format(bytes.toDouble()/MIB)
}

@Composable
internal fun OfflineProgress(store: OfflineModel) {
    store.copying?.let { name ->
        Row(verticalAlignment=Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
            Text("$name · ${sizeText(store.bytes)}",Modifier.weight(1f).padding(10.dp),maxLines=2,overflow=TextOverflow.Ellipsis)
            TextButton(onClick=store::cancel) { Text("Отмена") }
        }
    }
    store.notice?.let { Text(it,color=Muted,modifier=Modifier.padding(vertical=8.dp)) }
}

@Composable
internal fun OfflinePage(ui:MusicUi,bottom:Dp,files:()->Unit) {
    val store=ui.offline
    val current=ui.local.playback
    val context=LocalContext.current
    var deleting by remember { mutableStateOf<CopyEntry?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    val tracks=remember(store.entries,filter) {
        store.entries.filter { it.item.mediaMetadata.title.toString().contains(filter.trim(),true) }
    }
    val listState=rememberLazyListState()
    LaunchedEffect(filter) { if(filter.isNotBlank()) listState.scrollToItem(0) }
    Box(Modifier.padding(horizontal=16.dp)) { OfflineProgress(store) }
    LazyColumn(Modifier.padding(bottom=bottom),state=listState,contentPadding=PaddingValues(16.dp)) {
        item {
            StorageCard(store)
            Text("Офлайн Яндекс Музыки недоступен. Во вкладке «Файлы» нажмите ↓ у своего трека, чтобы сохранить копию.",
                Modifier.padding(vertical=12.dp),fontSize=14.sp,color=Muted)
            if(store.entries.isEmpty()) OutlinedButton(onClick=files) { Text("Мои файлы") }
            else SearchBar(filter,"Поиск по имени файла",{ filter=it })
            if(tracks.isEmpty() && filter.isNotBlank()) Text("Ничего не найдено",color=Muted)
        }
        itemsIndexed(tracks,key={ _,entry -> entry.key }) { index,entry ->
            val uri=entry.item.requestMetadata.mediaUri
            val tags by produceState<TrackInfo?>(null,uri) {
                if(uri!=null) value=withContext(Dispatchers.IO) { readInfo(context,uri) }
            }
            val title=tags?.title ?: entry.item.mediaMetadata.title.toString()
            Row(Modifier.fillMaxWidth().clickable {
                ui.library.cancelMix()
                ui.local.playFile(index,tracks.map { it.item })
            }.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                TrackCover(tags?.art,title,Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)))
                Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                    Text(title,color=if(current?.uri==uri) Green else Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(listOfNotNull(tags?.artist,sizeText(entry.size)).joinToString(" · "),color=Muted,fontSize=13.sp)
                }
                IconButton(enabled=!store.busy,onClick={ deleting=entry }) { Icon(Icons.Rounded.DeleteOutline,"Удалить копию · $title") }
            }
        }
    }
    deleting?.let { entry ->
        val queued=current?.items?.any { it.requestMetadata.mediaUri==entry.item.requestMetadata.mediaUri }==true
        AlertDialog(onDismissRequest={ deleting=null },
            title={ Text(if(queued) "Копия в очереди" else "Удалить копию?") },
            text={ Text(if(queued) "Сначала уберите трек из очереди или закройте её."
                else "${entry.item.mediaMetadata.title}\nИсходный файл сохранится.") },
            confirmButton={ if(!queued) TextButton(onClick={
                store.remove(entry)
                deleting=null
            }) { Text("Удалить") } },
            dismissButton={ TextButton(onClick={ deleting=null }) { Text(if(queued) "Закрыть" else "Отмена") } })
    }
}

@Composable
internal fun StorageCard(store: OfflineModel) {
    var clear by remember { mutableStateOf(false) }
    LaunchedEffect(store) { store.updateCache() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Офлайн · ${store.entries.size}",fontSize=21.sp,fontWeight=FontWeight.Bold)
        Text("Копии · ${sizeText(store.used)} из ${store.limit} МБ",color=Muted)
        LinearProgressIndicator(progress={ (store.used.toFloat()/(store.limit*MIB)).coerceAtMost(1f) },
            modifier=Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            limits.forEach { mb ->
                Chip(if(mb<1024) "$mb МБ" else "${mb/1024} ГБ",store.limit==mb) { store.setQuota(mb) }
            }
        }
        if(store.used>store.limit*MIB) Text("Лимит превышен. Копии сохранены.",color=MaterialTheme.colorScheme.error)
        HorizontalDivider()
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Кэш обложек · ${sizeText(store.cache)}",Modifier.weight(1f))
            TextButton(enabled=!store.busy && store.cache>0,onClick={ clear=true }) { Text("Очистить") }
        }
    }
    if(clear) AlertDialog(onDismissRequest={ clear=false },
        title={ Text("Очистить кэш обложек?") },
        text={ Text("Аудиофайлы сохранятся.") },
        confirmButton={ TextButton(onClick={
            store.clearCovers()
            clear=false
        }) { Text("Очистить") } },
        dismissButton={ TextButton(onClick={ clear=false }) { Text("Отмена") } })
}
