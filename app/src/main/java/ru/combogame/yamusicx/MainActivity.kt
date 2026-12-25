package ru.combogame.yamusicx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.navigation.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.combogame.yamusicx.playback.AudioBridge
import ru.combogame.yamusicx.ui.components.Art
import ru.combogame.yamusicx.ui.screens.*
import ru.combogame.yamusicx.ui.theme.Oled

class MainActivity : ComponentActivity() {
    private val model by viewModels<DemoModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val nav = rememberNavController()
            val sample by model.sample.collectAsState()
            val covers by produceState<Map<Sample, Art>>(emptyMap()) {
                value = withContext(Dispatchers.Default) { Sample.entries.associateWith(::Art) }
            }
            val ready by produceState<Boolean?>(null) {
                value = withContext(Dispatchers.Default) {
                    try { AudioBridge.selfTest() } catch (_: LinkageError) { false }
                }
            }
            Oled {
                NavHost(nav, startDestination = "home") {
                    composable("home") {
                        Home(sample, covers, ready) {
                            model.select(it)
                            nav.navigate("player") { launchSingleTop = true }
                        }
                    }
                    composable("player") {
                        Player(sample, covers[sample], model::select) { nav.popBackStack() }
                    }
                }
            }
        }
    }
}
