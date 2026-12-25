package ru.combogame.yamusicx.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.combogame.yamusicx.*
import ru.combogame.yamusicx.ui.theme.*
import ru.combogame.yamusicx.ui.components.*
import dev.chrisbanes.haze.*

@Composable
fun Home(sample: Sample, covers: Map<Sample, Art>, ready: Boolean?, open: (Sample) -> Unit) {
    val haze = rememberHazeState()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val margin = maxWidth*.0444f
        val top = maxOf(54.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding()+4.dp)
        Column(Modifier.fillMaxSize().hazeSource(haze).verticalScroll(rememberScrollState()).padding(top = top+58.dp, bottom = 194.dp)) {
            Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(
                listOf(Color.Black,Color(0xff134235),Color(0xff15754e),Color.Black)
            )).background(Brush.radialGradient(listOf(Green.copy(.36f), Color.Transparent), radius = 520f)),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Моя волна", fontSize = 31.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (ready == false) "Ошибка проверки JNI" else "Тестовый режим · без звука",
                        color = if (ready == false) MaterialTheme.colorScheme.error else Color.White.copy(.76f), fontSize = 15.sp)
                    Spacer(Modifier.height(17.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.background(Color.White.copy(.64f),RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black)
                            Text("Слушать  ",color = Color.Black,fontSize = 14.sp)
                        }
                        Box(Modifier.background(Color.White.copy(.16f),RoundedCornerShape(14.dp))) {
                            Control(Icons.Rounded.Tune, "Настройки волны")
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = margin),Arrangement.spacedBy(9.dp)) {
                listOf("Активно" to Icons.Rounded.Bolt,"Спокойно" to Icons.Rounded.Spa,"В дороге" to Icons.Rounded.DirectionsCar).forEach { (text, icon) ->
                    Row(Modifier.background(Panel,CircleShape).padding(12.dp,10.dp),verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon,null,tint = Green)
                        Text("  $text", fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = margin),Arrangement.spacedBy(16.dp)) {
                listOf("Мои треки" to Icons.Rounded.Favorite, "Недавнее" to Icons.Rounded.History,
                    "Альбомы" to Icons.Rounded.Album, "Артисты" to Icons.Rounded.Person).forEachIndexed { index, (text,icon) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val color = listOf(Green, Color(0xff8a94ec), Color(0xffe98a55),Color(0xff4dc8c2))[index]
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(17.dp))
                            .background(Brush.linearGradient(listOf(color.copy(.52f),Panel))),contentAlignment = Alignment.Center) {
                            Icon(icon,null, Modifier.size(36.dp),tint = color)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(text, fontSize = 12.sp,maxLines = 1)
                    }
                }
            }
            Text("Тестовая подборка", Modifier.padding(start = margin,top = 29.dp,bottom = 14.dp), fontSize = 17.sp,fontWeight = FontWeight.SemiBold)
            val cardWidth = this@BoxWithConstraints.maxWidth*.54f
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = margin), Arrangement.spacedBy(18.dp)) {
                Sample.entries.forEach { item ->
                    Box(Modifier.size(cardWidth).clip(RoundedCornerShape(10.dp)).clickable { open(item) }) {
                        Cover(covers[item],item.title,Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.53f),Color.Transparent))))
                        Text(item.title,Modifier.padding(16.dp),fontSize = 23.sp,fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.TopCenter).padding(top = top).background(Color.Black,CircleShape)
            .border(1.dp,Panel,CircleShape).padding(4.dp)) {
            listOf("Главная","Обзор").forEachIndexed { index, text ->
                Box(Modifier.size(94.dp,44.dp).background(if(index==0) Green.copy(.18f) else Color.Transparent,CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(text, color = if(index==0) Green else Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = margin)
            .padding(bottom = maxOf(14.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()-6.dp))
            .clip(RoundedCornerShape(26.dp)).hazeEffect(haze) {
                backgroundColor = Color.Black
                blurRadius = 28.dp
            }.background(Color(0xB309090A)).border(1.dp,Color.White.copy(.08f),RoundedCornerShape(26.dp))) {
            Row(Modifier.fillMaxWidth().height(70.dp).swipeUp { open(sample) }
                .clickable { open(sample) }.padding(horizontal = 12.dp),verticalAlignment = Alignment.CenterVertically) {
                Cover(covers[sample],null,Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(sample.title,fontSize = 16.sp,maxLines = 1)
                    Text(sample.artist,fontSize = 13.sp,color = Muted,maxLines = 1)
                }
                Control(Icons.Rounded.Close,"Закрыть очередь")
                Control(Icons.Rounded.PlayArrow,"Слушать",30)
            }
            HorizontalDivider(color = Color.White.copy(.08f))
            Row(Modifier.fillMaxWidth().padding(8.dp),Arrangement.SpaceBetween,Alignment.CenterVertically) {
                Box(Modifier.size(66.dp,56.dp).background(Green.copy(.18f),RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Home,"Главная",tint = Green,modifier = Modifier.size(28.dp))
                }
                Control(Icons.Rounded.Search,"Поиск")
                Control(Icons.Rounded.Sensors,"Моя волна")
                Control(Icons.Outlined.MusicNote,"Коллекция")
                Control(Icons.Outlined.AccountCircle,"Профиль")
            }
        }
    }
}

