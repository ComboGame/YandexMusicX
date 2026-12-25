package ru.combogame.yamusicx.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.*
import ru.combogame.yamusicx.R

val Green = Color(0xFF1BD96A)
val Muted = Color(0xFFB0BAC5)
val Panel = Color(0xFF101013)
private val inter = FontFamily(listOf(400, 500, 600, 700).map {
    Font(R.font.inter, weight = FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

@Composable
fun Oled(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Green, onPrimary = Color.Black,
            surface = Panel, background = Color.Black, error = Color(0xFFED4661)),
    ) {
        ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = inter, color = Color.White), content)
    }
}
