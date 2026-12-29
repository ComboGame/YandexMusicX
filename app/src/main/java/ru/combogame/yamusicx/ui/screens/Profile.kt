package ru.combogame.yamusicx.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*

@Composable
fun Profile(ui: MusicUi, top: Dp, bottom: Dp, signIn: ()->Unit) {
    val uid=ui.library.uid
    val screen=ui.settings
    var filter by rememberSaveable { mutableStateOf("") }
    val menuScroll=rememberScrollState()
    val ime=WindowInsets.ime.getBottom(LocalDensity.current)>0
    Column(Modifier.fillMaxSize().padding(top=top).imePadding()) {
        val dense = screen=="Настройки" && remember { derivedStateOf { menuScroll.value>0 } }.value
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp).heightIn(min=if(dense) 48.dp else 54.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if(screen.isNotEmpty()) Control(Icons.AutoMirrored.Rounded.ArrowBack,"Назад") {
                ui.settings=if (screen=="Настройки") "" else "Настройки"
            } else Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants=true) { heading() }) {
                Text(screen.ifBlank { "Профиль" },fontSize=if(dense) 20.sp else 21.sp,fontWeight=FontWeight.SemiBold)
            }
            if(screen.isEmpty()) Control(Icons.Outlined.Settings,"Настройки") { ui.settings="Настройки" }
        }
        key(screen) {
            val scroll=if(screen=="Настройки" && filter.isBlank()) menuScroll else rememberScrollState()
            Column(Modifier.fillMaxWidth().padding(bottom=if(ime) 16.dp else bottom).verticalScroll(scroll)
                .padding(top=if(screen=="Настройки") 0.dp else 8.dp)) {
                when(screen) {
                    "" -> {
                        AccountPanel(uid,signIn) {
                            android.webkit.WebStorage.getInstance().deleteAllData()
                            android.webkit.CookieManager.getInstance().removeAllCookies { signIn() }
                        }
                        Setting(Icons.Outlined.LibraryMusic,"Моя библиотека",
                            if(uid!=null && ui.library.ready) "Мне нравится · ${ui.library.likedIds.size}"
                            else if(uid!=null) "Треки и плейлисты" else "Файлы на устройстве") { ui.tab(3) }
                        Setting(Icons.Rounded.History,"Недавнее","История текущего сеанса") {
                            ui.detail=Section("history","","Недавнее","В этом сеансе",null)
                        }
                        Setting(Icons.Rounded.PhoneAndroid,"Локальное воспроизведение","Выбрать файлы на устройстве") { ui.local.choose?.invoke() }
                    }
                    "О приложении" -> Message("Яндекс Музыка X\n${LocalContext.current.packageManager.getPackageInfo(LocalContext.current.packageName,0).versionName}\nKotlin · Media3 · Rust")
                    else -> {
                        if(screen=="Настройки") {
                            SearchBar(filter,"Поиск по настройкам",{ filter=it })
                            if(filter.isNotBlank()) LaunchedEffect(filter) { scroll.scrollTo(0) }
                        }
                        if(screen=="Настройки" && filter.isBlank()) {
                            listOf(
                                Triple(Icons.Outlined.Settings,"Общие","Стартовый раздел, автозапуск, очередь и сброс"),
                                Triple(Icons.Outlined.Palette,"Внешний вид","Шрифт, цвета, анимация и нижняя панель"),
                                Triple(Icons.Rounded.PlayCircle,"Проигрыватель","Обложка, тексты и управление воспроизведением"),
                                Triple(Icons.Rounded.GraphicEq,"Звук и качество","Качество, эффекты, кроссфейд и Automix"),
                                Triple(Icons.Outlined.Headphones,"Без цензуры","FckCensorData, свои файлы и ручная замена"),
                                Triple(Icons.Outlined.FileDownload,"Хранилище","Загрузки, лимит места и кэш обложек"),
                                Triple(Icons.Outlined.Info,"О приложении","Яндекс Музыка X")
                            ).forEach { (icon,name,details) ->
                                Setting(icon,name,details) { ui.settings=name }
                            }
                        } else {
                            Preferences(ui,screen,if(screen=="Настройки") filter else "")
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun Preferences(ui:MusicUi,screen:String,filter:String) {
    val look=ui.look
    val terms=filter.trim().lowercase().replace('ё','е').split(Regex("\\s+"))
    val searching=screen=="Настройки"
    val blocks=mutableListOf<@Composable ()->Unit>()

    fun block(section:String, keywords:String, body:@Composable ()->Unit) {
        if (searching) {
            val text="$section $keywords".lowercase().replace('ё','е')
            if (!terms.all { it in text }) return
        } else if(screen!=section) return
        blocks += {
            key(section,keywords) {
                if(searching) Text(section,Modifier.padding(start=16.dp,top=16.dp),fontSize=13.sp,color=Green)
                body()
            }
        }
    }

    block("Общие","стартовый раздел запуск первая вкладка") {
        Header("Стартовый раздел")
        Options(look.tabs.map { tabLabels[it] },look.tabs.indexOf(look.start)) {
            look.start=look.tabs[it]; look.save()
        }
    }
    block("Общие","сохранять очередь сохранение автозапуск восстановление") {
        ToggleSetting("Сохранять очередь",look.keepQueue) { look.keepQueue=it; look.save() }
        if(searching && !look.keepQueue) Text("Для автозапуска включите сохранение очереди.",Modifier.padding(horizontal=16.dp),color=Muted)
        if(look.keepQueue) ToggleSetting("Автозапуск при восстановлении очереди",look.autoplay) {
            look.autoplay=it; look.save()
        }
    }
    block("Общие","сбросить настройки интерфейса сброс") {
        var confirm by rememberSaveable { mutableStateOf(false) }
        Setting(Icons.Rounded.RestartAlt,"Сбросить настройки интерфейса","Также вернёт исходные параметры запуска и очереди") { confirm=true }
        if(confirm) AlertDialog(onDismissRequest={confirm=false},title={ Text("Вернуть исходные настройки?") },
            text={Text("Файлы, аккаунт и настройки звука сохранятся.")},
            confirmButton={ TextButton(onClick={ look.resetInterface(); confirm=false }) { Text("Сбросить") } },
            dismissButton={ TextButton(onClick={confirm=false}) { Text("Отмена") } })
    }
    block("Внешний вид","шрифт inter системный с засечками") {
        Header("Шрифт")
        Options(listOf("Inter","Системный","С засечками"),look.font) { look.font=it; look.save() }
    }
    block("Внешний вид","масштаб размер текста сбросить масштаб") {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Масштаб · ${look.scale}%",Modifier.weight(1f).semantics { heading() },fontSize=17.sp,fontWeight=FontWeight.SemiBold)
            if(look.scale!=100) TextButton(onClick={ look.scale=100; look.save() },modifier=Modifier.semantics {
                contentDescription="Сбросить масштаб текста до 100%"
            }) { Text("100%") }
        }
        Slider(value=look.scale.toFloat(),onValueChange={ look.scale=kotlin.math.round(it).toInt() },
            valueRange=85f..135f,steps=9,onValueChangeFinished=look::save,modifier=Modifier.padding(horizontal=16.dp).semantics { contentDescription="Масштаб текста"; stateDescription="${look.scale}%" })
    }
    block("Внешний вид","кнопка мне нравится плюс сердце лайк") {
        Header("Кнопка «Мне нравится»")
        Options(listOf("Плюс","Сердце"),if(look.heart) 1 else 0) { look.heart=it==1; look.save() }
    }
    block("Внешний вид","цвет акцент тема") {
        Header("Акцент")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal=12.dp,vertical=4.dp),
            Arrangement.SpaceEvenly) {
            accents.forEachIndexed { index,color ->
                Box(Modifier.size(48.dp).clip(CircleShape)
                    .semantics { contentDescription=listOf("Зелёный","Голубой","Янтарный","Розовый","Сиреневый","Бирюзовый")[index] }
                    .selectable(selected=look.accent==index,role=Role.RadioButton) { look.accent=index; look.save() }
                    .padding(4.dp).background(Color(color),CircleShape),contentAlignment=Alignment.Center) {
                    if(index==look.accent) Icon(Icons.Rounded.Check,null,tint=Color.Black)
                }
            }
        }
    }
    block("Внешний вид","анимация волны обложки плеера") {
        ToggleSetting("Анимация волны и плеера",look.animations) { look.animations=it; look.save() }
    }
    block("Внешний вид","нижняя панель стиль положение плавающая закреплённая") {
        Header("Стиль нижней панели")
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal=16.dp).height(IntrinsicSize.Min),
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            listOf("Плавающая","Закреплённая").forEachIndexed { index,name ->
                val selected=look.docked==(index==1)
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                    .background(Panel).border(if(selected) 2.dp else 1.dp,if(selected) Green else Color.White.copy(.1f),RoundedCornerShape(18.dp))
                    .selectable(selected,role=Role.RadioButton) { look.docked=index==1; look.save() }.padding(vertical=13.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(50.dp).padding(horizontal=if(index==0) 22.dp else 12.dp),
                        contentAlignment=if(index==0) Alignment.Center else Alignment.BottomCenter) {
                        Row(Modifier.fillMaxWidth().background(Color.White.copy(.14f),if(index==0) CircleShape else RectangleShape)
                            .padding(10.dp),horizontalArrangement=Arrangement.SpaceAround) {
                            look.tabs.forEach { id ->
                                Box(Modifier.size(9.dp).background(if(id==look.start) Green else Muted.copy(.5f),CircleShape))
                            }
                        }
                    }
                    Text(name,Modifier.padding(top=10.dp),color=if(selected) Green else Color.White,fontSize=14.sp,textAlign=TextAlign.Center)
                }
            }
        }
    }
    block("Внешний вид","нижняя панель фон активного элемента выделение подсветка") {
        ToggleSetting("Фон активного элемента",look.highlight) { look.highlight=it; look.save() }
    }
    block("Внешний вид","нижняя панель фон панелей размытие стекло без размытия") {
        Header("Фон панелей")
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).selectableGroup().height(IntrinsicSize.Min).clip(CircleShape)
            .border(1.dp,Color.White.copy(.2f),CircleShape)) {
            listOf("Без размытия","Размытие","Стекло").forEachIndexed { index,name ->
                val selected=look.panelStyle==index
                Box(Modifier.weight(1f).fillMaxHeight().heightIn(min=48.dp).background(if(selected) Green.copy(.18f) else Color.Transparent)
                    .selectable(selected,role=Role.RadioButton) { look.panelStyle=index; look.save() }.padding(horizontal=6.dp,vertical=6.dp),
                    contentAlignment=Alignment.Center) {
                    Text(name,fontSize=13.sp,lineHeight=17.sp,textAlign=TextAlign.Center,color=if(selected) Green else Color.White)
                }
            }
        }
    }
    block("Внешний вид","нижняя панель порядок вкладок вкладки скрыть показать сбросить раскладку") {
        TabEditor(look)
    }
    block("Внешний вид","нижняя панель кнопка закрытия очереди") {
        ToggleSetting("Кнопка закрытия очереди",look.stopButton) { look.stopButton=it; look.save() }
    }
    block("Проигрыватель","сейчас играет цвета обложки динамический фон") {
        ToggleSetting("Цвета обложки",look.dynamic) { look.dynamic=it; look.save() }
    }
    block("Без цензуры","FckCensorData автоматическая замена оригиналы папка ручная замена выбрать файл") {
        OriginalSettings(ui.local.playback?.song)
    }
    block("Проигрыватель","текст песен синхронные строки lyrics lrclib внешние запросы") {
        LyricsSettings()
    }
    block("Звук и качество","кроссфейд automix переходы сведение") {
        if(AudioState.clean && searching) Message("Кроссфейд доступен в режиме «Микс»")
        if(!AudioState.clean) Box(Modifier.padding(16.dp)) { CrossfadeChoice(ui) }
    }
    block("Звук и качество","эффекты эквалайзер усиление бас профили") {
        if (AudioState.clean && searching) Message("Эффекты доступны в режиме «Микс»")
        if (!AudioState.clean) {
            var showEq by rememberSaveable { mutableStateOf(false) }
            Setting(Icons.Rounded.Equalizer,"Эффекты","Эквалайзер, усиление и профили") { showEq=true }
            if (showEq) ModalBottomSheet(onDismissRequest={ showEq=false },containerColor=Panel) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) { EqualizerPanel(ui) }
            }
        }
    }
    block("Звук и качество","качество аудио wi-fi wifi мобильная сеть загрузки микс чистый обработка flac") {
        Quality(ui)
    }
    block("Проигрыватель","опции плеера скорость тон остановить закрыть очередь") {
        if (ui.local.playback==null && searching) Message("Опции плеера появятся при воспроизведении")
        if (ui.local.playback!=null) Setting(Icons.Rounded.Tune,"Опции плеера","Скорость, тон и эффекты") {
            ui.showOptions=true; ui.open(null)
        }
        if(ui.local.playback!=null) Setting(Icons.Rounded.Close,"Закрыть очередь","Остановить воспроизведение") { ui.local.playback?.stop() }
    }
    block("Хранилище","офлайн загрузки файлы кэш кеш обложек лимит места память") {
        if(!searching) Box(Modifier.padding(horizontal=16.dp)) { StorageCard(ui.offline) }
        Setting(Icons.Rounded.OfflinePin,"Управление файлами","Открыть офлайн-копии в библиотеке",ui::offlinePage)
    }
    if(searching) {
        block("О приложении","версия яндекс музыка x") {
            Setting(Icons.Rounded.Info,"Версия приложения","Яндекс Музыка X") { ui.settings="О приложении" }
        }
        if(blocks.isEmpty()) Message("Настройки не найдены")
    }
    blocks.forEach { it() }
}

@Composable
private fun Setting(icon: ImageVector, title: String, description: String, onClick: ()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(role=Role.Button,onClick=onClick).heightIn(min=78.dp)
        .padding(horizontal=18.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=Color.White,modifier=Modifier.size(27.dp))
        Column(Modifier.weight(1f).padding(start=19.dp)) {
            Text(title,fontSize=16.sp,lineHeight=22.sp)
            Text(description,color=Muted,fontSize=14.sp,lineHeight=18.sp)
        }
    }
}

@Composable
fun ToggleSetting(title:String, checked:Boolean, onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked,role=Role.Switch,onValueChange=onChange).padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),fontSize=16.sp)
        Switch(checked,null)
    }
}

@Composable
fun Quality(ui: MusicUi) {
    Header("Качество аудио")
    QualityRows(ui)
}

private fun QualityMode.summary() = when(this) {
    QualityMode.FLAC -> "FLAC, ~1К кбит/с, ~10МБ в минуту"
    QualityMode.AUTO -> "Авто · FLAC, если доступен"
    QualityMode.MP3 -> "MP3, ~320 кбит/с, ~2,4 МБ в минуту"
    QualityMode.AAC -> "AAC, ~192 кбит/с, ~1,4 МБ в минуту"
    QualityMode.SAVE -> "Экономия, до 128 кбит/с, ~1 МБ в минуту"
}

@Composable
internal fun QualityRows(ui: MusicUi) {
    val prefs=ui.look.prefs
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val modes=listOf(Triple("wifi","Воспроизведение через Wi-Fi",AudioState.wifi),
        Triple("mobile","Воспроизведение через сотовую связь",AudioState.mobile),
        Triple("downloads","Кеширование/Загрузка",AudioState.downloads))
    @Composable fun Option(title: String, subtitle: String, arrow: Boolean = false, click: () -> Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min=72.dp).clickable(onClick=click)
            .padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title,color=Color.White,fontSize=17.sp,lineHeight=20.sp)
                Text(subtitle,color=Color.White.copy(.66f),fontSize=14.sp,lineHeight=19.sp)
            }
            if(arrow) Icon(if(expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                null,tint=Color.White.copy(.75f))
        }
    }
    modes.forEach { (key,title,mode) ->
        Option(title,mode.summary()) { picker=key }
    }
    Option("Дополнительно","Включить Float-выход",true) { expanded=!expanded }
    if(expanded) {
        ToggleSetting("Включить Float-выход", AudioState.floatOutput) {
            prefs.edit().putBoolean("floatOutput",it).apply()
        }
        Text("PCM 32 бит с плавающей точкой. При переключении воспроизведение ненадолго прервётся.",
            Modifier.padding(horizontal=16.dp),fontSize=14.sp,color=Muted)
        val stream=AudioState.details?.offer
        if(stream!=null) {
            val options=stream.available.entries.joinToString(" · ") { (codec,rates) ->
                if(rates.isEmpty()) codec else "$codec ${rates.joinToString("/")} кбит/с"
            }
            Text("Профиль · ${stream.mode.label}\nДоступные потоки · $options",
                Modifier.padding(16.dp),fontSize=13.sp,color=Muted)
        }
        AudioState.output?.let {
            Text("AudioTrack · ${it.hz} Гц. Bluetooth может перекодировать звук.",
                Modifier.padding(horizontal=16.dp),fontSize=13.sp,color=Muted)
        }
        Header("Обработка")
        Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(false to "Микс",true to "Чистый").forEach { (clean,title) ->
                Chip(title,AudioState.clean==clean) {
                    prefs.edit().putBoolean("clean",clean).apply()
                }
            }
        }
        Text(if(AudioState.clean) "Скорость 1×, без эффектов и кроссфейда." else "Доступны скорость, тон, эффекты и кроссфейд.",
            Modifier.padding(16.dp),color=Muted,fontSize=14.sp)
    }
    picker?.let { key ->
        val (_,title,selected)=modes.first { it.first==key }
        AlertDialog(onDismissRequest={ picker=null },title={ Text(title) },text={
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(if(key=="downloads") "Для новых разрешённых загрузок. Локальные файлы сохраняются без изменений."
                    else "Применяется со следующего трека. Расход трафика приблизительный.",fontSize=13.sp,color=Muted)
                QualityMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth().selectable(selected==mode,role=Role.RadioButton) {
                        prefs.edit().putString(key,mode.name).apply()
                        picker=null
                    }.padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(mode.summary(),Modifier.weight(1f))
                        if(selected==mode) Icon(Icons.Rounded.Check,null,tint=Green)
                    }
                }
            }
        },confirmButton={ TextButton(onClick={ picker=null }) { Text("Закрыть") } })
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun AccountPanel(uid:String?,signIn:()->Unit,load:suspend (String)->AccountCard? = MusicApi::accountCard,logout:()->Unit) {
    var open by rememberSaveable(uid) { mutableStateOf(false) }
    var exit by remember(uid) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var card by remember(uid) { mutableStateOf<AccountCard?>(null) }
    var loading by remember(uid) { mutableStateOf(uid!=null) }
    LaunchedEffect(uid,refresh) {
        if(uid==null) return@LaunchedEffect
        loading=true
        try { card=load(uid) }
        catch(e:CancellationException) { throw e }
        catch(_:Exception) { card=null }
        finally { loading=false }
    }
    val name=card?.name ?: if(uid==null) "Войти через Яндекс" else "Яндекс ID"
    val subtitle=when {
        uid==null -> "Коллекция и персональная волна"
        loading -> "Загружаем профиль…"
        card==null -> "Не удалось обновить профиль"
        card?.plus==true -> "Яндекс Плюс"
        card?.plus==false -> "Без подписки Плюс"
        else -> "Нет данных о подписке"
    }
    @Composable fun Avatar(side:Dp) {
        Box(Modifier.size(side).clip(CircleShape).background(Green.copy(.13f)),contentAlignment=Alignment.Center) {
            Icon(Icons.Outlined.Person,null,Modifier.size(side*.56f),tint=Green)
            card?.photo?.let { coil3.compose.AsyncImage(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
        }
    }
    val shape=RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp).clip(shape)
        .background(Brush.linearGradient(listOf(Green.copy(.18f),Panel)))
        .border(1.dp,Green.copy(.21f),shape)
        .clickable(role=Role.Button,onClickLabel=if(uid==null) "Войти" else "Открыть профиль Яндекса") {
            if(uid==null) signIn() else open=true
        }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
        Avatar(60.dp)
        Column(Modifier.weight(1f).padding(horizontal=14.dp)) {
            Text(name,fontSize=20.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(subtitle,color=if(card?.plus==true) Green else Muted,fontSize=13.sp,lineHeight=18.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=Muted)
    }
    if(open && uid!=null) ModalBottomSheet(onDismissRequest={open=false},containerColor=Panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=18.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Avatar(92.dp)
            Text(name,Modifier.padding(horizontal=18.dp,vertical=10.dp),fontSize=24.sp,
                fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
            Text(subtitle,color=if(card?.plus==true) Green else Muted)
            TextButton(onClick={refresh++},enabled=!loading) { Text("Обновить профиль") }
            HorizontalDivider(Modifier.padding(horizontal=16.dp))
            Setting(Icons.Rounded.Logout,"Выйти на этом устройстве","Яндекс ID") {
                open=false
                exit=true
            }
        }
    }
    if(exit) AlertDialog(onDismissRequest={ exit=false },title={ Text("Выйти из Яндекс Музыки?") },
        text={ Text("На этом устройстве завершится сеанс и закроется очередь Яндекс Музыки.") },
        confirmButton={ TextButton(onClick={
            exit=false
            logout()
        }) { Text("Выйти",color=MaterialTheme.colorScheme.error) } },
        dismissButton={ TextButton(onClick={ exit=false }) { Text("Отмена") } })
}

@Composable
private fun Options(labels: List<String>, index: Int, choose: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i,title -> Chip(title,i==index) { choose(i) } }
    }
}

@Composable
private fun TabEditor(look: Appearance) {
    Header("Порядок вкладок")
    Text("Перетащите вкладку за ручку или используйте стрелки.",
        Modifier.padding(horizontal=16.dp,vertical=4.dp),fontSize=14.sp,lineHeight=19.sp,color=Muted)
    val tabs=look.tabs
    val heights=remember { mutableMapOf<Int,Int>() }
    val original=tabLabels.indices.toList()
    (tabs + (original-tabs.toSet())).forEach { id ->
        key(id) {
            val index=tabs.indexOf(id)
            val label=tabLabels[id]
            var dragging by remember { mutableStateOf(false) }
            var offset by remember { mutableFloatStateOf(0f) }
            fun move(by:Int) {
                val order=look.tabs
                val from=order.indexOf(id)
                if(from<0 || from+by !in order.indices) return
                look.tabs=order.toMutableList().apply { removeAt(from); add(from+by,id) }
                look.save()
            }
            Row(Modifier.fillMaxWidth().onSizeChanged { heights[id]=it.height }
                .zIndex(if(dragging) 1f else 0f)
                .graphicsLayer { translationY=offset }
                .background(if(dragging) Panel else Color.Transparent)
                .padding(start=12.dp,end=4.dp).heightIn(min=64.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(label,Modifier.weight(1f).padding(start=4.dp),fontSize=15.sp,lineHeight=20.sp,
                    color=if(index<0) Muted else Color.White)
                if(index>0) Control(Icons.Rounded.ArrowUpward,"$label выше",21) { move(-1) }
                if(index>=0 && index<tabs.lastIndex) Control(Icons.Rounded.ArrowDownward,"$label ниже",21) { move(1) }
                IconToggleButton(checked=index>=0,enabled=id!=4,onCheckedChange={ checked ->
                    look.tabs=if(checked) tabs+id else tabs-id
                    look.save()
                },modifier=Modifier.semantics {
                    contentDescription="Вкладка $label"
                    stateDescription=when {
                        id==4 -> "Всегда доступна"
                        index>=0 -> "На панели"
                        else -> "Скрыта"
                    }
                }) {
                    Icon(when {
                        id==4 -> Icons.Outlined.Lock
                        index<0 -> Icons.Outlined.AddCircleOutline
                        else -> Icons.Outlined.RemoveCircleOutline
                    },null,tint=when { id==4 -> Muted; index<0 -> Green; else -> Color.White })
                }
                if(index>=0 && tabs.size>1) {
                    Box(Modifier.size(48.dp).pointerInput(id) {
                        fun finish() { dragging=false; offset=0f }
                        detectVerticalDragGestures(onDragStart={ dragging=true },onDragEnd=::finish,onDragCancel=::finish) { change,dy ->
                            change.consume()
                            val order=look.tabs
                            val from=order.indexOf(id)
                            offset+=dy
                            val direction=if(offset>0) 1 else -1
                            val next=order.getOrNull(from+direction)
                            if(next==null) {
                                offset=0f
                            } else {
                                val distance=(heights[next] ?: size.height)*direction
                                if(kotlin.math.abs(offset)>kotlin.math.abs(distance)*.55f) {
                                    move(direction)
                                    offset-=distance
                                }
                            }
                        }
                    },contentAlignment=Alignment.Center) { Icon(Icons.Rounded.DragHandle,null,tint=Muted) }
                }
            }
        }
    }
    TextButton(onClick={ look.tabs=original; look.save() },
        modifier=Modifier.padding(start=8.dp),enabled=tabs!=original) {
        Text("Сбросить порядок и видимость вкладок")
    }
}
