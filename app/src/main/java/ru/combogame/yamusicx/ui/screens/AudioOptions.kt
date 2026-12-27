package ru.combogame.yamusicx.ui.screens

import androidx.core.content.edit
import androidx.core.net.toUri

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*
import androidx.media3.common.PlaybackParameters
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioOptions(ui: MusicUi, track: Playback, top: Dp, margin: Dp) {
    var effects by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    val player=track.controller
    val info=track.details
    val format=when(info?.type) {
        "audio/mpeg" -> "MP3"
        "audio/mp4a-latm" -> "AAC"
        "audio/flac" -> "FLAC"
        "audio/raw" -> "PCM"
        else -> info?.type?.substringAfter('/')?.uppercase() ?: "—"
    }
    val rate=info?.kbps?.let { "$it кбит/с" } ?: "—"
    val line=Color.White.copy(.19f)
    val quiet=Color.White.copy(.73f)
    val shape=RoundedCornerShape(14.dp)
    fun Modifier.sheet()=clip(shape).border(1.dp,line,shape)
    Column(Modifier.fillMaxSize().padding(top=top, start=margin,end=margin)) {
        Row(Modifier.fillMaxWidth().clip(CircleShape).border(1.dp,line,CircleShape)) {
            listOf("Опции","Эффекты").forEachIndexed { index,name ->
                val selected=(index==1)==effects
                Row(Modifier.weight(1f).heightIn(min=41.dp).clickable { effects=index==1 }
                    .background(if(selected) line else Color.Transparent),
                    horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    if(selected) Icon(Icons.Rounded.Check,null,Modifier.padding(end=8.dp).size(18.dp))
                    Text(name,fontSize=14.sp)
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical=15.dp),color=line)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if(effects && !AudioState.clean) EqualizerPanel(ui)
            else if(effects) {
                Text("В режиме «Чистый» эффекты отключены. Выберите «Микс», чтобы настроить эквалайзер.",color=Muted)
                Quality(ui)
            }
            else {
                if(!AudioState.clean) CrossfadeChoice(ui)
                var timerMenu by remember { mutableStateOf(false) }
                var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
                val timer=AudioState.timer
                LaunchedEffect(timer) { while(timer>0) { now=android.os.SystemClock.elapsedRealtime(); delay(1000) } }
                Row(Modifier.fillMaxWidth().sheet().background(Color.White.copy(.13f)).clickable { timerMenu=true }
                    .padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bedtime,null)
                    Column(Modifier.weight(1f).padding(start=12.dp)) {
                        Text("Таймер сна")
                        Text(if(timer>0) clockText((timer-now).coerceAtLeast(0)) else "Выключен",fontSize=13.sp,color=quiet)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null)
                    DropdownMenu(expanded=timerMenu,onDismissRequest={ timerMenu=false }) {
                        listOf(0,5,10,15,30,45,60,90).forEach { mins ->
                            DropdownMenuItem(text={ Text(if(mins==0) "Выключить" else "$mins мин") },onClick={
                                AudioState.timer=if(mins==0) 0L else android.os.SystemClock.elapsedRealtime()+mins*60000L
                                timerMenu=false
                            })
                        }
                    }
                }
                if(AudioState.clean) Text("Чистый звук · 1×. Для настройки скорости выберите «Микс» в параметрах звука.",color=quiet)
                else {
                var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
                var pitch by remember(player) { mutableFloatStateOf(player.playbackParameters.pitch) }
                var sync by rememberSaveable { mutableStateOf(false) }
                fun apply(speedValue: Float,pitchValue: Float) {
                    speed=(speedValue.coerceIn(.5f,2f)*20).roundToInt()/20f
                    pitch=(pitchValue.coerceIn(.5f,2f)*20).roundToInt()/20f
                    player.playbackParameters=PlaybackParameters(speed,pitch)
                }
                Row(Modifier.fillMaxWidth().sheet().background(Color.White.copy(.1f)),verticalAlignment=Alignment.CenterVertically) {
                    ToggleSetting("Связать скорость и тон",sync) { sync=it; if(it) apply(speed,speed) }
                }
                Column(Modifier.fillMaxWidth().sheet()) {
                    Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Speed,null)
                        Text("Скорость воспроизведения",Modifier.padding(start=10.dp),fontSize=15.sp)
                    }
                    HorizontalDivider(color=line)
                    Parameter("Скорость",speed) { apply(it,if(sync) it else pitch) }
                    OutlinedButton(onClick={ apply(1f,1f) },modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth(),
                        border=BorderStroke(1.dp,line)) { Text("Сбросить",color=Color.White) }
                    Parameter("Тон",pitch) { apply(if(sync) it else speed,it) }
                }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=13.dp).sheet().clickable { details=true }.heightIn(min=54.dp),
            verticalAlignment=Alignment.CenterVertically) {
            listOf(format to "Источник",rate to if(info?.nominalRate == true) "Заявлено" else "Битрейт").forEach { (text,label) ->
                Column(Modifier.weight(1f).padding(horizontal=11.dp)) {
                    Text(text,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                    Text(label,fontSize=12.sp,color=quiet)
                }
                VerticalDivider(Modifier.height(52.dp),color=line)
            }
            Icon(Icons.Rounded.KeyboardArrowUp,"Параметры звука",Modifier.padding(9.dp))
        }
    }
    if(details) ModalBottomSheet(onDismissRequest={ details=false },containerColor=Color.Black,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=20.dp)) {
            @Composable fun Technical(title:String,content:@Composable ColumnScope.()->Unit) {
                Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)
                    .border(1.dp,Color.White.copy(.16f),RoundedCornerShape(13.dp)).padding(bottom=8.dp)) {
                    Text(title,Modifier.padding(16.dp,12.dp),fontWeight=FontWeight.SemiBold,fontSize=15.sp)
                    HorizontalDivider(Modifier.padding(bottom=6.dp),color=Color.White.copy(.13f))
                    content()
                }
            }
            @Composable fun Value(label:String,value:String) {
                Row(Modifier.fillMaxWidth().padding(16.dp,3.dp),Arrangement.spacedBy(12.dp)) {
                    Text(label,Modifier.weight(1f),color=Muted,fontSize=14.sp)
                    Text(value,Modifier.weight(1f),textAlign=TextAlign.End,fontWeight=FontWeight.Medium,fontSize=14.sp)
                }
            }
            Technical("Источник") {
                if(info==null) Text("Параметры появятся после подготовки трека к воспроизведению.",
                    Modifier.padding(16.dp,6.dp),color=Muted,fontSize=14.sp)
                Value("Кодек",format)
                Value(if(info?.nominalRate == true) "Заявленный битрейт" else "Битрейт",rate)
                Value("Частота дискретизации",info?.sampleRate?.let { "$it Гц" } ?: "—")
                Value("Каналы",info?.channels?.toString() ?: "—")
                Value("Поток",track.recording?.sourceName ?: when {
                    track.song == null -> "Файл"
                    info == null -> "—"
                    else -> "Яндекс Музыка"
                })
                info?.offer?.let { offer ->
                    Value("Запрошенное качество",offer.mode.label)
                    Value("Доступные потоки",offer.available.entries.joinToString("\n") { (codec, rates) ->
                        if (rates.isEmpty()) codec else "$codec ${rates.joinToString(" / ")} кбит/с"
                    })
                    offer.reason?.let { Text(it,Modifier.padding(16.dp,6.dp),color=Muted,fontSize=14.sp) }
                }
            }
            Icon(Icons.Rounded.ArrowDownward,null,Modifier.align(Alignment.CenterHorizontally).padding(vertical=9.dp),tint=Muted)
            Technical("Вывод") {
                Value("AudioTrack",AudioState.pcm)
                Value("Маршрут Android",AudioState.route)
                Value("Профиль сети",if(AudioState.cellular) "Мобильная сеть" else "Wi-Fi")
            }
            Text("Параметры AudioTrack относятся к выходу приложения. Bluetooth может перекодировать звук.",
                Modifier.padding(16.dp,6.dp),color=Muted,fontSize=13.sp)
            HorizontalDivider(Modifier.padding(top=16.dp))
            Quality(ui)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Parameter(title: String,value: Float,update: (Float)->Unit) {
    val what=if(title=="Тон") "тон" else "скорость"
    Row(Modifier.fillMaxWidth().padding(16.dp,12.dp),Arrangement.SpaceBetween) {
        Text(title,fontSize=14.sp,color=Color.White.copy(.72f))
        Text("×%.2f".format(value),fontSize=14.sp)
    }
    Row(Modifier.fillMaxWidth().padding(bottom=9.dp),verticalAlignment=Alignment.CenterVertically) {
        Control(Icons.AutoMirrored.Rounded.KeyboardArrowLeft,"Уменьшить $what") { update(value-.05f) }
        Slider(value=value,onValueChange=update,modifier=Modifier.weight(1f),valueRange=.5f..2f,steps=29,
            thumb={ Box(Modifier.size(3.dp,34.dp).background(Color.White)) },
            track={ Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                repeat(13) { i ->
                    val x=size.width*i/12
                    drawLine(Color.White.copy(.4f),androidx.compose.ui.geometry.Offset(x,3f),androidx.compose.ui.geometry.Offset(x,size.height-3f),1.5.dp.toPx())
                }
            } })
        Control(Icons.AutoMirrored.Rounded.KeyboardArrowRight,"Увеличить $what") { update(value+.05f) }
    }
}

@Composable
fun CrossfadeChoice(ui: MusicUi) {
    var open by remember { mutableStateOf(false) }
    val ms=AudioState.crossfadeMs
    val summary=when {
        AudioState.beatMatched -> "Automix · сведение по ритму"
        AudioState.mixing -> "Идёт переход"
        ms==0 -> "Выключен"
        AudioState.automix -> "Automix · до ${ms/1000} с"
        else -> "${ms/1000} с"
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.15f))
        .clickable { open=true }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.GraphicEq,null)
        Column(Modifier.weight(1f).padding(start=12.dp)) {
            Text("Кроссфейд")
            Text(summary,color=Color.White.copy(.72f),fontSize=13.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null)
    }
    if(open) {
        var seconds by remember { mutableIntStateOf(ms/1000) }
        var auto by remember { mutableStateOf(AudioState.automix) }
        AlertDialog(onDismissRequest={ open=false },title={ Text("Кроссфейд") },text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if(seconds==0) "Выключен" else "Длительность · $seconds с",fontWeight=FontWeight.Medium)
                Slider(seconds.toFloat(),{ seconds=it.roundToInt(); if(seconds==0) auto=false },valueRange=0f..12f,steps=11)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Automix",Modifier.weight(1f),fontWeight=FontWeight.Medium)
                    Switch(checked=auto,onCheckedChange={ auto=it; if(it && seconds==0) seconds=5 })
                }
                Text("Сводит локальные файлы и оригиналы по ритму. Темп меняется до 6%. Если ритм не определён, работает обычный кроссфейд.",color=Muted,fontSize=14.sp)
                Spacer(Modifier.height(8.dp))
                Text("Соседние треки одного альбома Яндекса, короткие записи и очередь с перемешиванием играют без наложения.",color=Muted,fontSize=14.sp)
            }
        },confirmButton={ TextButton(onClick={
            AudioState.crossfadeMs=seconds*1000
            AudioState.automix=auto
            ui.look.prefs.edit().putInt("fade",seconds*1000).putBoolean("automix",auto).apply()
            open=false
        }) { Text("Применить",color=Green) } },dismissButton={ TextButton(onClick={ open=false }) { Text("Отмена") } })
    }
}

@Composable
fun EqualizerPanel(ui: MusicUi) {
    val prefs = ui.look.prefs
    val fx = Effects.selection
    val presets = remember { linkedMapOf(
        "Ровно" to List(6) { 0 },
        "Бас" to listOf(-4,6,3,0,0,1),
        "Вокал" to listOf(-3,-2,-1,3,4,1),
        "Детали" to listOf(-3,1,-1,0,3,5)
    ) }
    fun save(next: FxSettings) = Effects.save(prefs,next)
    val labels = listOf("Усиление","80 Гц","250 Гц","1 кГц","4 кГц","12 кГц")
    var rate by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var bars by remember { mutableStateOf(FloatArray(5)) }
    var cost by remember { mutableLongStateOf(0L) }
    DisposableEffect(Unit) {
        Effects.load(prefs)
        Effects.visible = true
        onDispose { Effects.visible = false }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val processor = Effects.active
            rate = processor?.rate ?: 0
            failed = Effects.failed
            val fresh = processor != null && System.nanoTime()-processor.measuredAt < 400_000_000L
            cost = if (fresh) processor!!.micros else 0
            bars = FloatArray(5) { i ->
                val value = if (fresh) processor!!.spectrum[i] else 0f
                max(bars[i]*0.72f, (1f + log10(value.coerceAtLeast(.0001f))/3f).coerceIn(0f,1f))
            }
            delay(100)
        }
    }
    ToggleSetting("Эквалайзер",fx.enabled && !failed) { save(fx.copy(enabled=it)) }
    Text(when {
        failed -> "Обработка остановлена из-за ошибки. Включите эквалайзер повторно."
        rate == 0 -> "Настройки сохранятся. Для обработки нужен трек PCM 16 бит, моно или стерео."
        !fx.enabled -> "Эффекты выключены. Выберите профиль или включите эквалайзер."
        else -> "PCM 16 бит · $rate Гц · ограничитель пиков" +
            if (cost > 0) " · $cost мкс на блок" else ""
    },color=Muted,fontSize=13.sp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        presets.forEach { (name,values) ->
            Chip(name,fx.enabled && fx.levels==values) { save(FxSettings(true,values)) }
        }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(.06f))
        .padding(12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        bars.forEachIndexed { index, level ->
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(46.dp),contentAlignment=Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(max(.045f,level)).clip(RoundedCornerShape(4.dp)).background(Green))
                }
                Text(labels[index+1],fontSize=11.sp,color=Muted,maxLines=1)
            }
        }
    }
    labels.forEachIndexed { index,label ->
        val value = fx.levels[index]
        val supported = rate==0 || index==0 || listOf(0,80,250,1000,4000,12000)[index] < rate*.48
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(label,Modifier.width(76.dp),fontSize=13.sp)
            Slider(value.toFloat(),{ v ->
                val db = v.roundToInt()
                if (db != value) save(fx.copy(levels=fx.levels.toMutableList().apply { set(index,db) }))
            },modifier=Modifier.weight(1f),enabled=fx.enabled && supported && !failed,
                valueRange=-12f..12f,steps=23)
            Text(if(supported) (if(value>0) "+" else "")+"$value дБ" else "—",
                Modifier.padding(start=6.dp).width(51.dp),fontSize=13.sp,color=Muted)
        }
    }
    if (rate in 1..25000) Text("Часть полос недоступна на этой частоте дискретизации.",color=Muted,fontSize=13.sp)
    Text("Float отключён. Скорость, тон и эффекты работают в режиме PCM 16 бит.",color=Muted,fontSize=13.sp)
    OutlinedButton(onClick={ save(FxSettings()) },modifier=Modifier.fillMaxWidth()) { Text("Сбросить эквалайзер") }
}

private fun android.content.SharedPreferences.lyricsPolicy() =
    LyricsPolicy(getBoolean("lyricsOnline",true),getBoolean("lyricsLrclib",true))

@Composable
internal fun LyricsSettings() {
    val prefs=LocalContext.current.getSharedPreferences("appearance",0)
    var policy by remember { mutableStateOf(prefs.lyricsPolicy()) }
    Header("Тексты песен")
    ToggleSetting("Искать тексты в сети",policy.online) {
        policy=policy.copy(online=it)
        prefs.edit { putBoolean("lyricsOnline",it) }
    }
    if(policy.online) ToggleSetting("Искать в LRCLIB",policy.lrclib) {
        policy=policy.copy(lrclib=it)
        prefs.edit { putBoolean("lyricsLrclib",it) }
    }
    Text(when {
        !policy.online -> "Только сохранённые тексты и ваши файлы LRC или TXT."
        policy.lrclib -> "При открытии текста LRCLIB получит название трека и имя исполнителя из каталога. Запасной источник — Яндекс Музыка."
        else -> "При открытии текста поиск идёт только в Яндекс Музыке. Сохранённые тексты доступны без сети."
    },Modifier.padding(horizontal=16.dp,vertical=4.dp),fontSize=13.sp,color=Muted)
}

@Composable
fun LyricsView(track: Playback,modifier: Modifier) {
    val recording=track.recording
    val song=if(recording==null) track.song else track.song?.copy(duration=track.controller.duration)
        ?.takeIf { it.duration>0 && track.controller.currentMediaItem?.mediaId==track.current.mediaId }
    val context=LocalContext.current
    val policy=remember(context) { context.getSharedPreferences("appearance",0).lyricsPolicy() }
    val audio=recording?.uri?.toUri() ?: track.uri?.takeIf { song==null }
    val key=Triple(track.current.mediaId,audio,song?.duration)
    val scope=rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    fun updateText(target: android.net.Uri, document: android.net.Uri?) {
        scope.launch {
            busy=true
            try {
                fetch {
                    if(document!=null) importLyrics(context,target,document)
                    else check(lyricsFile(context,target).delete())
                }
                revision++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val message=if(document==null) "Не удалось убрать текст" else "Выберите LRC или TXT в UTF-8 до 256 КБ"
                android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_LONG).show()
            } finally { busy=false }
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { document ->
        val target=pending
        pending=null
        if(target!=null && document!=null) updateText(target,document)
    }
    var selected by remember(key) { mutableStateOf<LyricsSource?>(null) }
    var refresh by remember(key,selected) { mutableIntStateOf(0) }
    var sheet by remember(key) { mutableStateOf<LyricSheet?>(null) }
    var lines by remember(key) { mutableStateOf<List<Line>?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var active by remember(key) { mutableIntStateOf(-1) }
    var follow by remember(key) { mutableStateOf(true) }
    var sources by remember(key) { mutableStateOf(false) }
    val state=remember(key,selected,revision) { LazyListState() }
    LaunchedEffect(key,policy,selected,revision,refresh) {
        error=null
        lines=null
        sheet=null
        active=-1
        try {
            val local=audio?.let { uri ->
                fetch { lyricsFile(context,uri).takeIf { it.isFile }?.inputStream()?.use(::readLyrics)?.let(::parseLyrics) }
            }
            if(local!=null) lines=local
            else if(song!=null) {
                // A replacement may differ from the catalog version. Match its actual length,
                // and never send local tags, names or paths to either service.
                val order=when {
                    recording!=null -> listOf(LyricsSource.LRCLIB)
                    selected!=null -> listOfNotNull(selected)
                    else -> LyricsSource.entries
                }
                LyricsRepository(context.cacheDir,MusicApi.profile).load(song,policy,order,refresh>0).collect {
                    sheet=it
                    lines=it.lines
                }
            }
            if(lines==null) lines=emptyList()
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { error=e.hint(); lines=emptyList() }
    }
    LaunchedEffect(key,lines) {
        val lyrics=lines ?: return@LaunchedEffect
        if(lyrics.firstOrNull()?.time==null) return@LaunchedEffect
        while(true) {
            val now=track.controller.currentPosition
            val index=lyrics.indexOfLast { (it.time ?: Long.MAX_VALUE)<=now }
            active=index
            delay(180)
        }
    }
    // A user drag can cancel the scroll animation without stopping the clock.
    LaunchedEffect(state,active,follow) {
        if(follow && active>=0 && !state.isScrollInProgress) state.animateScrollToItem(maxOf(0,active-2))
    }
    Column(modifier.padding(top=16.dp)) {
        val rows=lines
        val timed=rows?.firstOrNull()?.time!=null
        when {
            rows==null -> Box(Modifier.weight(1f)) { LoadingOrRetry(null) {} }
            rows.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                val retry=error!=null || (song!=null && policy.online && (recording==null || policy.lrclib))
                Message(error ?: when {
                    audio!=null -> "Добавьте текст к этому треку"
                    !policy.online -> "Сохранённого текста нет. Поиск в сети выключен."
                    else -> "Текст не найден"
                },if(retry) "Повторить" else null) { revision++ }
            }
            else -> LazyColumn(Modifier.weight(1f),state=state,contentPadding=PaddingValues(vertical=8.dp)) {
                itemsIndexed(rows) { index,line ->
                    val color by animateColorAsState(
                        if(line.time==null || index==active) Color.White else Color.White.copy(.52f),
                        tween(180),label="Строка текста")
                    Text(line.text,Modifier.fillMaxWidth().then(if(line.time!=null) Modifier.clickable {
                        track.controller.seekTo(line.time)
                    } else Modifier).padding(vertical=8.dp),fontSize=22.sp,lineHeight=31.sp,
                        fontWeight=FontWeight.SemiBold,color=color)
                }
            }
        }
        if(audio!=null && sheet==null) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            TextButton(modifier=Modifier.weight(1f),enabled=!busy,onClick={
                pending=audio
                picker.launch(arrayOf("*/*"))
            }) {
                Icon(Icons.Rounded.FolderOpen,null,tint=Color.White)
                Spacer(Modifier.width(8.dp))
                Text(if(rows.isNullOrEmpty()) "Открыть LRC или TXT" else "Заменить текст",color=Color.White,maxLines=2)
                Spacer(Modifier.weight(1f))
            }
            if(timed) FollowButton(follow) { follow=!follow }
            if(!rows.isNullOrEmpty()) IconButton(enabled=!busy,onClick={ updateText(audio,null) }) {
                Icon(Icons.Rounded.DeleteOutline,"Убрать текст",tint=Color.White)
            }
        }
        if(song!=null && (audio==null || sheet!=null)) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            val label=sheet?.source?.label ?: selected?.label ?: "Авто"
            Box(Modifier.weight(1f)) {
                TextButton(onClick={ sources=true },enabled=policy.online && (recording==null || policy.lrclib)) {
                    Text(if(sheet?.cached==true) "Кэш · $label" else "Источник · $label",color=Color.White,maxLines=1,
                        overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                    if(policy.online && (recording==null || policy.lrclib))
                        Icon(Icons.Rounded.KeyboardArrowDown,null,tint=Color.White)
                }
                DropdownMenu(expanded=sources,onDismissRequest={ sources=false }) {
                    if(recording==null) {
                        DropdownMenuItem(text={ Text("Автоматически") },onClick={ sources=false; selected=null })
                        LyricsSource.entries.filter(policy::allows).forEach { source ->
                            DropdownMenuItem(text={ Text(source.label) },onClick={ sources=false; selected=source })
                        }
                    }
                    DropdownMenuItem(text={ Text("Обновить текст") },onClick={ sources=false; refresh++ })
                }
            }
            if(audio!=null) IconButton(enabled=!busy,onClick={
                pending=audio
                picker.launch(arrayOf("*/*"))
            }) { Icon(Icons.Rounded.FolderOpen,"Открыть LRC или TXT",tint=Color.White) }
            if(timed) FollowButton(follow) { follow=!follow }
            Control(Icons.Outlined.Share,"Поделиться треком") { shareSong(context,song) }
        }
    }
}

@Composable
private fun FollowButton(enabled: Boolean, toggle: () -> Unit) {
    Control(Icons.Rounded.FormatListBulleted,if(enabled) "Выключить автопрокрутку" else "Включить автопрокрутку",
        active=enabled,action=toggle)
}
