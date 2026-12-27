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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
internal fun RecordingBadge(recording: Recording, compact: Boolean = false, animated: Boolean = true) {
    val green = Color(0xFF40EA88)
    if (compact) {
        Row(Modifier.padding(horizontal=4.dp).clearAndSetSemantics { contentDescription = recording.label },
            verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Headphones,null,Modifier.size(18.dp),tint=green)
            if (recording.fckCensor) Text("FCK",Modifier.padding(start=3.dp),color=green,
                fontSize=10.sp,fontWeight=FontWeight.Bold,maxLines=1)
        }
        return
    }
    val motion = animated && android.animation.ValueAnimator.areAnimatorsEnabled()
    val reveal = remember(recording, motion) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(reveal) { if (motion) reveal.animateTo(1f, tween(820)) }
    Row(Modifier.padding(top=6.dp).graphicsLayer {
        val progress = (reveal.value * 3f).coerceAtMost(1f)
        alpha = progress
        translationY = 5.dp.toPx() * (1f - progress)
    }.drawBehind {
        val radius = size.width * .55f
        val light = Offset(size.width * (.12f + .76f * reveal.value), center.y)
        drawCircle(Brush.radialGradient(listOf(green.copy(.24f), Color.Transparent), light, radius),
            radius, light)
    }.background(Color(0xAA062219),CircleShape)
        .border(1.dp,green.copy(.5f),CircleShape).padding(horizontal=12.dp,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically) {
        if (recording.fckCensor) {
            Icon(Icons.Rounded.Headphones,null,Modifier.size(15.dp),tint=green)
            Spacer(Modifier.width(6.dp))
        }
        Text(if (recording.fckCensor) recording.label else "✦ YAX · Без цензуры",
            color=green, fontWeight=FontWeight.SemiBold, fontSize=12.sp,lineHeight=16.sp,
            maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OriginalSettings(song: Song?) {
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
        Text("Плеер автоматически ищет замену в FckCensorData по ID трека, в том числе в Моей волне. Сначала проверяет ручную замену и вашу папку. Если замены нет, играет версия Яндекса.",
            fontSize=13.sp,lineHeight=18.sp,color=Muted)
        Text("Папка необязательна. Для своих файлов используйте теги, имя «Исполнитель — Трек.flac» или ID «12345.flac».",
            Modifier.padding(top=10.dp),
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
        if (tree != null && !busy)
            Text(if (count == 0) "В корне папки нет подходящих файлов"
                else "После изменения файлов обновите список. Неоднозначные совпадения пропускаются.",
                fontSize=13.sp,lineHeight=18.sp,color=Muted)
    }
    ManualRecording(song,store)
}

@Composable
private fun ManualRecording(song: Song?, store: Originals) {
    val context = LocalContext.current
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var assigned by remember(store,song?.id) { mutableStateOf(song != null && store.manual(song.id) != null) }
    fun save(id: String, uri: Uri?) {
        val result = try {
            store.setManual(id,uri)
            if (id == song?.id) assigned = uri != null
            when {
                uri == null -> "Ручная замена убрана"
                !store.enabled -> "Файл сохранён. Включите «Без цензуры» в настройках"
                else -> "Ручная замена сохранена"
            }
        } catch (_: Exception) { "Не удалось сохранить доступ к файлу" }
        Toast.makeText(context,result,Toast.LENGTH_SHORT).show()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // The Wave may have advanced while the system picker was open.
        val id = pendingId
        pendingId = null
        if (uri != null && id != null && pendingProfile == MusicApi.profile) save(id,uri)
    }
    if (song == null) {
        Text("Чтобы выбрать файл вручную, откройте трек Яндекса в плеере.",
            Modifier.padding(16.dp),fontSize=13.sp,lineHeight=18.sp,color=Muted)
        return
    }
    Row(Modifier.fillMaxWidth().clickable {
        pendingId = song.id
        pendingProfile = MusicApi.profile
        picker.launch(arrayOf("audio/*"))
    }.padding(16.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.Headphones,null,tint=Muted)
        Column(Modifier.padding(start=16.dp).weight(1f)) {
            Text(if (assigned) "Сменить ручную замену" else "Выбрать файл вручную",fontSize=16.sp)
            Text("${song.artist} — ${song.title}",color=Muted,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text("ID трека · ${song.id}",color=Muted,fontSize=12.sp)
        }
        if (assigned) IconButton(onClick={ save(song.id,null) }) { Icon(Icons.Rounded.LinkOff,"Убрать ручную замену") }
    }
}
