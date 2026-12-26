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
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.ui.components.*
import ru.combogame.yamusicx.ui.theme.*

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun Profile(source: PreviewSource, ui: MusicUi, top: Dp, bottom: Dp, signIn: ()->Unit) {
    val signedIn=ui.library.uid!=null
    var exit by remember { mutableStateOf(false) }
    val screen=ui.settings
    var filter by rememberSaveable { mutableStateOf("") }
    val menuScroll=rememberScrollState()
    val ime=WindowInsets.ime.getBottom(LocalDensity.current)>0
    if(exit) AlertDialog(onDismissRequest={ exit=false },title={ Text("Выйти из Яндекс Музыки?") },
        text={ Text("На этом устройстве завершится сеанс и закроется очередь Яндекс Музыки.") },
        confirmButton={ TextButton(onClick={
            exit=false
            android.webkit.WebStorage.getInstance().deleteAllData()
            android.webkit.CookieManager.getInstance().removeAllCookies { signIn() }
        }) { Text("Выйти",color=MaterialTheme.colorScheme.error) } },
        dismissButton={ TextButton(onClick={ exit=false }) { Text("Отмена") } })
    Column(Modifier.fillMaxSize().padding(top=top).imePadding()) {
        val dense = screen=="Настройки" && remember { derivedStateOf { menuScroll.value>0 } }.value
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp).heightIn(min=if(dense) 48.dp else 54.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if(screen.isNotEmpty()) Control(Icons.AutoMirrored.Rounded.ArrowBack,"Назад") {
                ui.settings=if (screen=="Настройки") "" else "Настройки"
            } else Box(Modifier.padding(horizontal=10.dp).size(46.dp).background(Green.copy(.16f),CircleShape),
                contentAlignment=Alignment.Center) {
                Icon(Icons.Outlined.Person,null,Modifier.size(29.dp),tint=Green)
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants=true) { heading() }) {
                Text(screen.ifBlank { "Профиль" },fontSize=if(dense) 20.sp else 21.sp,fontWeight=FontWeight.SemiBold)
                if(screen.isEmpty()) Text(if(signedIn) "Яндекс ID подключён" else "Без аккаунта",fontSize=13.sp,lineHeight=17.sp,color=Muted)
            }
            if(screen.isEmpty()) Control(Icons.Outlined.Settings,"Настройки") { ui.settings="Настройки" }
        }
        key(screen) {
            val scroll=if(screen=="Настройки" && filter.isBlank()) menuScroll else rememberScrollState()
            Column(Modifier.fillMaxWidth().padding(bottom=if(ime) 16.dp else bottom).verticalScroll(scroll)
                .padding(top=if(screen=="Настройки") 0.dp else 8.dp)) {
                when(screen) {
                    "" -> {
                        val library=ui.library
                        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp)
                            .clip(RoundedCornerShape(14.dp)).background(Green.copy(.065f))
                            .border(1.dp,Green.copy(.18f),RoundedCornerShape(14.dp))) {
                            if(signedIn) {
                                val count=if(library.ready) "Мне нравится · ${library.likedIds.size}" else "Треки и плейлисты"
                                Setting(Icons.Outlined.LibraryMusic,"Моя библиотека",count) { ui.tab(3) }
                            } else Setting(Icons.Rounded.Login,"Войти через Яндекс","Коллекция и персональная волна",signIn)
                        }
                        if(!signedIn) Setting(Icons.Outlined.LibraryMusic,"Моя библиотека","Файлы на устройстве") { ui.tab(3) }
                        Setting(Icons.Rounded.Sensors,"Моя волна","Настроения, занятия и жанры") { ui.tab(2) }
                        Setting(Icons.Rounded.History,"Недавнее","История текущего сеанса") {
                            ui.detail=Section("history","","Недавнее","В этом сеансе",null)
                        }
                        Setting(Icons.Outlined.OfflinePin,"Офлайн","Копии на устройстве и кэш обложек",ui::offlinePage)
                        Setting(Icons.Rounded.PhoneAndroid,"Локальное воспроизведение","Музыка с этого устройства") { ui.local.choose?.invoke() }
                        Setting(Icons.Outlined.Settings,"Настройки","Внешний вид, плеер и звук") { ui.settings="Настройки" }
                        if(signedIn) Setting(Icons.Rounded.Logout,"Выйти на этом устройстве","Яндекс ID") { exit=true }
                        DemoProfile(source)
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
                                Triple(Icons.Outlined.Palette,"Внешний вид","Цвет, шрифт, масштаб, плюс или сердце"),
                                Triple(Icons.Outlined.PhoneAndroid,"Нижняя панель","Стиль, размытие, выбор и порядок вкладок"),
                                Triple(Icons.Rounded.GraphicEq,"Сейчас играет","Динамический фон обложки"),
                                Triple(Icons.Outlined.MusicNote,"Воспроизведение и звук","Качество, эффекты, кроссфейд и оригиналы"),
                                Triple(Icons.Outlined.FileDownload,"Офлайн","Загрузки, лимит места и кэш обложек"),
                                Triple(Icons.Outlined.Info,"О приложении","Яндекс Музыка X")
                            ).forEach { (icon,name,details) ->
                                Setting(icon,name,details) { if(name=="Офлайн") ui.offlinePage() else ui.settings=name }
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
    block("Внешний вид","анимация волны") {
        ToggleSetting("Анимация волны",look.animations) { look.animations=it; look.save() }
    }
    block("Нижняя панель","стиль положение плавающая закреплённая") {
        Header("Стиль")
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
    block("Нижняя панель","фон активного элемента выделение подсветка") {
        ToggleSetting("Фон активного элемента",look.highlight) { look.highlight=it; look.save() }
    }
    block("Нижняя панель","фон панелей размытие стекло без размытия") {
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
    block("Нижняя панель","порядок вкладок вкладки скрыть показать выбор стартовый раздел сбросить раскладку") {
        TabEditor(look)
    }
    block("Нижняя панель","кнопка закрытия очереди") {
        ToggleSetting("Кнопка закрытия очереди",look.stopButton) { look.stopButton=it; look.save() }
    }
    block("Сейчас играет","цвета обложки динамический фон") {
        ToggleSetting("Цвета обложки",look.dynamic) { look.dynamic=it; look.save() }
    }
    block("Воспроизведение и звук","без цензуры оригиналы папка") {
        OriginalSettings()
    }
    block("Воспроизведение и звук","кроссфейд automix переходы сведение") {
        if(AudioState.clean && searching) Message("Кроссфейд доступен в режиме «Микс»")
        if(!AudioState.clean) Box(Modifier.padding(16.dp)) { CrossfadeChoice(ui) }
    }
    block("Воспроизведение и звук","эффекты эквалайзер усиление бас профили") {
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
    block("Воспроизведение и звук","качество аудио wi-fi wifi мобильная сеть загрузки микс чистый обработка flac") {
        Quality(ui)
    }
    block("Воспроизведение и звук","опции плеера скорость тон остановить закрыть очередь") {
        if (ui.local.playback==null && searching) Message("Опции плеера появятся при воспроизведении")
        if (ui.local.playback!=null) Setting(Icons.Rounded.Tune,"Опции плеера","Скорость, тон и эффекты") {
            ui.showOptions=true; ui.open(null)
        }
        if(ui.local.playback!=null) Setting(Icons.Rounded.Close,"Закрыть очередь","Остановить воспроизведение") { ui.local.playback?.stop() }
    }
    if(!searching && screen=="Воспроизведение и звук") {
        Setting(Icons.AutoMirrored.Outlined.QueueMusic,"Очередь и автозапуск",when {
            !look.keepQueue -> "Очередь не сохраняется"
            look.autoplay -> "Продолжать воспроизведение при запуске"
            else -> "Восстанавливать на паузе"
        }) { ui.settings="Общие" }
    }

    if(searching) {
        block("Офлайн","загрузки файлы кэш кеш обложек лимит места хранилище память") {
            Setting(Icons.Rounded.OfflinePin,"Управление файлами","Копии, лимит места и кэш обложек",ui::offlinePage)
        }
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
    var picker by remember { mutableStateOf<String?>(null) }
    val prefs=ui.look.prefs
    val modes=listOf(Triple("wifi","Wi-Fi",AudioState.wifi),
        Triple("mobile","Мобильная сеть",AudioState.mobile),Triple("downloads","Загрузки",AudioState.downloads))
    modes.forEach { (key,title,mode) ->
        Row(Modifier.fillMaxWidth().clickable { picker=key }.padding(horizontal=16.dp,vertical=13.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f))
            Text(mode.label,color=Green,fontSize=15.sp)
            Icon(Icons.Rounded.KeyboardArrowDown,null,tint=Muted)
        }
    }
    Text("Со следующего трека. Если нужного формата нет, плеер выберет доступный. Варианты для трека видны в «Источнике». Для загрузок пока сохраняется только предпочтение.",
        Modifier.padding(horizontal=16.dp),color=Muted,fontSize=13.sp,lineHeight=18.sp)
    Header("Обработка")
    Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(false to "Микс",true to "Чистый").forEach { (clean,title) ->
            Chip(title,AudioState.clean==clean) {
                prefs.edit().putBoolean("clean",clean).apply()
            }
        }
    }
    Text(if(AudioState.clean) "Скорость 1×, без эффектов и кроссфейда." else "Доступны скорость, тон, эффекты и кроссфейд.",
        Modifier.padding(16.dp),color=Muted,fontSize=13.sp)
    picker?.let { key ->
        val (_,title,selected)=modes.first { it.first==key }
        AlertDialog(onDismissRequest={ picker=null },title={ Text(title) },text={
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                QualityMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth().selectable(selected==mode,role=Role.RadioButton) {
                        prefs.edit().putString(key,mode.name).apply()
                        picker=null
                    }.padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(when(mode) {
                            QualityMode.AUTO -> "Авто · FLAC, если доступен"
                            QualityMode.SAVE -> "Экономия · до 128 кбит/с, если доступно"
                            else -> mode.label
                        },Modifier.weight(1f))
                        if(selected==mode) Icon(Icons.Rounded.Check,null,tint=Green)
                    }
                }
            }
        },confirmButton={ TextButton(onClick={ picker=null }) { Text("Закрыть") } })
    }
}

@Composable
private fun DemoProfile(source: PreviewSource) {
    var result by remember { mutableStateOf(source.collection()) }
    var demo by rememberSaveable { mutableStateOf(false) }
    var prompt by remember { mutableStateOf(false) }
    fun refresh() { result=source.collection() }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        HorizontalDivider()
        TextButton(onClick = { demo = !demo }) { Text("Для разработчиков") }
        if (!demo) return@Column
        Text("Демопрофиль хранится отдельно от Яндекс ID.", color = Muted)
        when (val state = result) {
            is CollectionResult.Error -> Text(state.issue.message)
            is CollectionResult.Tracks -> Text(if (state.items.isEmpty()) Issue.Empty.message
                else state.items.joinToString("\n") { it.title + " · " + it.artist })
        }
        if (!source.signedIn) {
            Button(onClick = { prompt = true }) { Text("Тестовый вход") }
        } else {
            Row {
                Button(onClick = { source.simulate(null); refresh() }) { Text("Восстановить") }
                TextButton(onClick = { source.logout(); refresh() }) { Text("Выйти") }
            }
            Text("Проверить сценарий", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Issue.entries.filterNot { it == Issue.SignedOut }.forEach { issue ->
                Text(issue.message.substringBefore('.'), modifier = Modifier.fillMaxWidth()
                    .clickable { source.simulate(issue); refresh() }.padding(vertical = 14.dp), color = Muted)
            }
        }
    }
    if (prompt) {
        fun finish(ok: Boolean) { source.completeLogin(ok); refresh(); prompt = false }
        AlertDialog(onDismissRequest = { finish(false) }, title = { Text("Открыть демопрофиль?") },
            text = { Text("Состояние сохранится только на этом устройстве.") },
            confirmButton = { TextButton(onClick = { finish(true) }) { Text("Войти") } },
            dismissButton = { TextButton(onClick = { finish(false) }) { Text("Отмена") } })
    }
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
    Text("Выберите вкладку для запуска. Потяните за ручку, чтобы изменить порядок.",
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
                Row(Modifier.weight(1f).heightIn(min=48.dp)
                    .selectable(look.start==id,enabled=index>=0,role=Role.RadioButton) {
                        look.start=id
                        look.save()
                    }.semantics { contentDescription="Открывать при запуске · $label" },
                    verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(look.start==id,onClick=null,enabled=index>=0)
                    Text(label,Modifier.padding(start=9.dp),fontSize=15.sp,lineHeight=20.sp,
                        color=if(index<0) Muted else Color.White)
                }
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
    TextButton(onClick={ look.tabs=original; look.start=original.first(); look.save() },
        modifier=Modifier.padding(start=8.dp),enabled=tabs!=original || look.start!=original.first()) {
        Text("Сбросить порядок и видимость вкладок")
    }
}
