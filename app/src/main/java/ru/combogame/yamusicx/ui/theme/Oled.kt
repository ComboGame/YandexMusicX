package ru.combogame.yamusicx.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.*
import ru.combogame.yamusicx.R

val accents = listOf(0xFF1BD96A,0xFF88B8FF,0xFFFFBD59,0xFFFF7A9C,0xFFC7A1FF,0xFF65E3E4)
var Green by mutableStateOf(Color(accents.first()))
    private set

val tabLabels = listOf("Главная","Поиск","Моя волна","Библиотека","Профиль")
fun visibleTabs(value: String): List<Int> = value.split(",").mapNotNull { it.toIntOrNull() }
    .filter { it in tabLabels.indices }.distinct().let { if (4 in it) it else it + 4 }

class Appearance(context: Context) {
    val prefs = context.getSharedPreferences("appearance",Context.MODE_PRIVATE)
    var panelStyle by mutableIntStateOf(prefs.getInt("panelStyle",1))
    val blurPanel get() = panelStyle != 0
    val glass get() = panelStyle == 2
    var highlight by mutableStateOf(prefs.getBoolean("highlight",true))
    var stopButton by mutableStateOf(prefs.getBoolean("stopButton",false))
    var docked by mutableStateOf(prefs.getBoolean("docked",false))
    var dynamic by mutableStateOf(prefs.getBoolean("dynamic",true))
    var animations by mutableStateOf(prefs.getBoolean("animations",true))
    var accent by mutableIntStateOf(prefs.getInt("accent",0).coerceIn(accents.indices))
    var tabs by mutableStateOf(visibleTabs(prefs.getString("tabs","0,1,2,3,4").orEmpty()))
    var start by mutableIntStateOf(prefs.getInt("start",0).takeIf { it in tabs } ?: tabs.first())
    var font by mutableIntStateOf(prefs.getInt("font",0))
    var scale by mutableIntStateOf(prefs.getInt("scale",100).coerceIn(85,135))
    var heart by mutableStateOf(prefs.getBoolean("heart",false))
    var keepQueue by mutableStateOf(prefs.getBoolean("keepQueue",true))
    var autoplay by mutableStateOf(keepQueue && prefs.getBoolean("autoplay",false))

    fun resetInterface() {
        tabs=tabLabels.indices.toList()
        start=0
        font=0
        scale=100
        heart=false
        panelStyle=1
        highlight=true
        stopButton=false
        docked=false
        dynamic=true
        animations=true
        accent=0
        keepQueue=true
        autoplay=false
        save()
    }

    init { Green = Color(accents[accent]) }
    fun save() {
        Green = Color(accents[accent])
        if(start !in tabs) start=tabs.first()
        if(!keepQueue) autoplay=false
        prefs.edit().putString("tabs",tabs.joinToString(",")).putInt("start",start)
            .putInt("font",font).putInt("scale",scale).putBoolean("heart",heart)
            .putBoolean("keepQueue",keepQueue).putBoolean("autoplay",autoplay)
            .putInt("panelStyle",panelStyle).putBoolean("highlight",highlight)
            .putBoolean("stopButton",stopButton).putBoolean("docked",docked).putBoolean("dynamic",dynamic)
            .putBoolean("animations",animations).putInt("accent",accent).apply()
    }
}
val Muted = Color(0xFFB0BAC5)
val Panel = Color(0xFF101013)
private val inter = FontFamily(listOf(400, 500, 600, 700).map {
    Font(R.font.inter, weight = FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

@Composable
fun Oled(look: Appearance, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scaled = androidx.compose.ui.unit.Density(density.density,density.fontScale * look.scale / 100f)
    val family = when(look.font) {
        1 -> FontFamily.Default
        2 -> FontFamily.Serif
        else -> inter
    }
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Green, onPrimary = Color.Black,
            surface = Panel, background = Color.Black, error = Color(0xFFED4661)),
    ) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaled, LocalContentColor provides Color.White) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = family,color = Color.White),content)
        }
    }
}
