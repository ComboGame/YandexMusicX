package ru.combogame.yamusicx

import android.os.Bundle
import ru.combogame.yamusicx.playback.rememberLocalPlayer
import ru.combogame.yamusicx.data.yandex.PreviewSource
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
    private val offline by viewModels<OfflineModel>()
    private val library by viewModels<LibraryModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("demo", MODE_PRIVATE)
        val preview = PreviewSource(prefs.getBoolean("active", false)) {
            prefs.edit().putBoolean("active", it).apply()
        }
        setContent {
            val look = remember { ru.combogame.yamusicx.ui.theme.Appearance(applicationContext) }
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
            Oled(look) {
                var signedIn by model.signedIn
                if (signedIn == null) {
                    SignIn { uid ->
                        model.startAt(look.start)
                        library.connect(uid)
                        signedIn = uid != null
                    }
                    return@Oled
                }
                val local = rememberLocalPlayer()
                val tab by model.tab.collectAsState()
                val ui = remember(local,library.uid) { MusicUi(library,local,look,offline,model::switchTab) {
                    model.select(it ?: model.sample.value)
                    nav.navigate("player") { launchSingleTop = true }
                } }
                LaunchedEffect(local.playback?.current?.mediaId) {
                    local.playback?.let { current ->
                        current.station?.let { library.mix=it; library.mixName=current.current.mediaMetadata.albumTitle.toString() }
                    }
                    val current = local.playback?.song ?: return@LaunchedEffect
                    library.history = (listOf(current)+library.history).distinctBy { it.id }.take(100)
                }
                val notice = library.message
                LaunchedEffect(notice) {
                    if (notice != null) {
                        android.widget.Toast.makeText(applicationContext,notice,android.widget.Toast.LENGTH_SHORT).show()
                        library.message = null
                    }
                }
                NavHost(nav, startDestination = "home") {
                    composable("home") {
                        Home(ui,tab,covers,ready,preview) {
                            if (local.playback?.items?.any { it.requestMetadata.mediaUri?.scheme == "ymx" } == true) {
                                local.playback?.stop()
                            }
                            library.connect(null)
                            model.switchTab(0)
                            signedIn = null
                        }
                    }
                    composable("player", enterTransition = { androidx.compose.animation.slideInVertically { it } },
                        popExitTransition = { androidx.compose.animation.slideOutVertically { it } }) {
                        Player(sample, covers[sample], local.playback, local.info, model::select, ui) { nav.popBackStack() }
                    }
                }
            }
        }
    }
}
