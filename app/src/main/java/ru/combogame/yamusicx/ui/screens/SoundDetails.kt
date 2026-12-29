package ru.combogame.yamusicx.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import ru.combogame.yamusicx.playback.*
import ru.combogame.yamusicx.data.yandex.QualityMode

private val secondary = Color.White.copy(.72f)
private val outline = Color.White.copy(.16f)

@Composable
private fun Technical(title:String, content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().border(1.dp,outline,RoundedCornerShape(12.dp)).padding(bottom=14.dp)) {
        Text(title,Modifier.padding(horizontal=16.dp,vertical=14.dp),color=secondary,fontSize=14.sp,lineHeight=19.sp)
        HorizontalDivider(Modifier.padding(bottom=14.dp),color=outline)
        content()
    }
}

@Composable
private fun Value(label:String,value:Any?) {
    Row(Modifier.fillMaxWidth().heightIn(min=22.dp).padding(horizontal=16.dp),
        horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f).padding(end=6.dp),color=secondary,fontSize=15.sp,lineHeight=19.sp)
        Text(value?.toString() ?: "—",Modifier.widthIn(max=144.dp),textAlign=TextAlign.End,
            fontWeight=FontWeight.SemiBold,fontSize=15.sp,lineHeight=19.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundDetails(ui: MusicUi,info:AudioDetails?,close:()->Unit) {
    var quality by rememberSaveable { mutableStateOf(false) }
    val sheet=rememberModalBottomSheetState(skipPartiallyExpanded=false)
    val output=AudioState.output
    val offer=info?.offer
    val lossless=info?.type=="audio/flac"
    val reason=when {
        lossless -> null
        info?.recording!=null -> "Играет другая версия трека · ${info.recording.sourceName}"
        offer?.reason!=null -> offer.reason
        info!=null && offer==null -> "Воспроизводится локальный файл."
        offer?.mode==QualityMode.SAVE -> "Включена экономия трафика."
        else -> null
    }
    ModalBottomSheet(onDismissRequest=close,sheetState=sheet,containerColor=Color.Black,
        contentColor=Color.White,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp),
        dragHandle={ BottomSheetDefaults.DragHandle(color=secondary) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp)) {
            Surface(onClick={ quality=true },shape=RoundedCornerShape(12.dp),
                color=Color(0xFF121212),contentColor=Color.White,modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(when {
                        lossless -> "Без потерь · FLAC"
                        info==null -> "Подготовка аудио"
                        info.type=="audio/raw" -> "PCM"
                        (info.kbps ?: 0)>=256 || (info.type=="audio/mp4a-latm" && (info.kbps ?: 0)>=192) -> "Высокое"
                        else -> "Обычное"
                    },fontSize=17.sp,lineHeight=21.sp,fontWeight=FontWeight.SemiBold)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Качество аудио",fontSize=14.sp,lineHeight=19.sp,color=secondary)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,Modifier.size(18.dp),tint=secondary)
                    }
                }
            }
            if(reason!=null) Text(reason,Modifier.padding(top=8.dp),fontSize=14.sp,lineHeight=17.sp,color=secondary)
            Text("Технические детали",Modifier.padding(vertical=16.dp),fontSize=14.sp,color=secondary)
            Technical("ИСТОЧНИК") {
                Value("Битрейт",info?.kbps?.let { if(info.nominalRate) "~$it кбит/с" else "$it кбит/с" })
                Value("Частота дискретизации",info?.sampleRate?.let { "$it Гц" })
                Value("Кодек",info?.type)
                Value("Глубина",info?.depth)
                Value("Количество каналов",info?.channels)
            }
            Icon(Icons.Rounded.ArrowDownward,null,Modifier.align(Alignment.CenterHorizontally)
                .padding(vertical=8.dp).size(24.dp),tint=secondary)
            Technical("ВЫВОД") {
                Value("Название устройства",AudioState.device)
                Value("Режим",output?.let { "Pcm" })
                Value("Тип устройства",AudioState.route)
                Value("Кодирование",output?.encoding)
                Value("Глубина",output?.depth)
                Value("Количество каналов",output?.channels)
            }
            Spacer(Modifier.height(14.dp))
        }
    }
    if(quality) ModalBottomSheet(onDismissRequest={ quality=false },containerColor=Color.Black,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),dragHandle=null,
        shape=RoundedCornerShape(topStart=14.dp,topEnd=14.dp),contentColor=Color.White) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).verticalScroll(rememberScrollState())) {
            Row(Modifier.height(64.dp).padding(start=4.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={ quality=false }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Назад") }
                Text("Качество аудио",Modifier.padding(start=4.dp),fontSize=22.sp,fontWeight=FontWeight.SemiBold)
            }
            QualityRows(ui)
        }
    }
}
