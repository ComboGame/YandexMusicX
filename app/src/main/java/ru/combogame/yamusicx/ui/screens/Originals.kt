package ru.combogame.yamusicx.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import ru.combogame.yamusicx.data.yandex.MusicApi
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.playback.Originals
import ru.combogame.yamusicx.playback.Recording
import ru.combogame.yamusicx.ui.theme.Green
import ru.combogame.yamusicx.ui.theme.Muted

@Composable
internal fun RecordingBadge(recording: Recording, compact: Boolean = false) {
    val green = Color(0xFF40EA88)
    if (compact) {
        Icon(Icons.Rounded.Headphones,recording.label,Modifier.padding(horizontal=4.dp).size(18.dp),tint=green)
        return
    }
    Row(Modifier.padding(top=6.dp).background(Color.Black.copy(.45f),CircleShape)
        .border(1.dp,green.copy(.8f),CircleShape).padding(horizontal=10.dp,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.Headphones,null,Modifier.size(15.dp),tint=green)
        Text(recording.label,Modifier.padding(start=6.dp),color=green,fontSize=12.sp,lineHeight=16.sp,
            maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OriginalSettings() {
    val context = LocalContext.current
    val store = remember(MusicApi.profile) { Originals(context) }
    var enabled by remember(store) { mutableStateOf(store.enabled) }
    var tree by remember(store) { mutableStateOf(store.tree) }
    var count by remember(store) { mutableIntStateOf(store.count) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun scan(uri: Uri?) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.scan(uri) }
                tree = store.tree
                count = store.count
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                Toast.makeText(context,"Не удалось прочитать папку. Выберите её заново",Toast.LENGTH_LONG).show()
            } finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scan(uri)
    }
    ToggleSetting("Без цензуры",enabled) {
        enabled = it
        store.prefs.edit().putBoolean("enabled",it).apply()
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
        Text("Для треков и Волны. Назовите файл по ID трека, например 12345.flac. Выбор в меню трека имеет приоритет.",
            fontSize=13.sp,lineHeight=18.sp,color=Muted)
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick={ picker.launch(tree) },enabled=!busy,modifier=Modifier.weight(1f)) {
                Icon(Icons.Rounded.FolderOpen,null,tint=Green)
                Text(if (tree == null) "Выбрать папку оригиналов" else "Сменить папку · $count",
                    Modifier.padding(start=8.dp).weight(1f),fontSize=14.sp,color=Green)
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp))
            else if (tree != null) {
                IconButton(onClick={ scan(tree) }) { Icon(Icons.Rounded.Refresh,"Обновить список оригиналов") }
                IconButton(onClick={ scan(null) }) { Icon(Icons.Rounded.LinkOff,"Отключить папку") }
            }
        }
        if (tree != null && count == 0 && !busy)
            Text("Нет файлов с уникальными ID в корне папки",fontSize=13.sp,color=Muted)
    }
}

@Composable
internal fun ManualRecording(song: Song, close: () -> Unit) {
    val context = LocalContext.current
    val store = remember(MusicApi.profile) { Originals(context) }
    val assigned = store.manual(song.id) != null
    fun save(uri: Uri?) {
        val result = try {
            store.setManual(song.id,uri)
            when {
                uri == null -> "Ручная замена убрана"
                !store.enabled -> "Файл сохранён. Включите «Без цензуры» в настройках звука"
                else -> "Ручная замена сохранена"
            }
        } catch (_: Exception) { "Не удалось сохранить доступ к файлу" }
        Toast.makeText(context,result,Toast.LENGTH_SHORT).show()
        close()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) save(uri)
    }
    Row(Modifier.fillMaxWidth().clickable { picker.launch(arrayOf("audio/*")) }.padding(16.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.Headphones,null,tint=Muted)
        Column(Modifier.padding(start=16.dp).weight(1f)) {
            Text(if (assigned) "Сменить ручную замену" else "Без цензуры · выбрать файл",fontSize=16.sp)
            Text("ID трека · ${song.id}",color=Muted,fontSize=12.sp)
        }
        if (assigned) IconButton(onClick={ save(null) }) { Icon(Icons.Rounded.LinkOff,"Убрать ручную замену") }
    }
}
