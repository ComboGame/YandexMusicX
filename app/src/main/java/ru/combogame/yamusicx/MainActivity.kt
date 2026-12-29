package ru.combogame.yamusicx

import android.os.Bundle
import ru.combogame.yamusicx.playback.rememberLocalPlayer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.navigation.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
                LaunchedEffect(library.uid) { offline.refreshProfile() }
                val local = rememberLocalPlayer()
                // Let the first Media3 snapshot restore the queue before showing transport controls.
                // A failed service connection must never block the library.
                var connecting by remember { mutableStateOf(signedIn == true && local.controller == null) }
                LaunchedEffect(Unit) {
                    if (connecting) {
                        withTimeoutOrNull(1200) { snapshotFlow { local.controller }.first { it != null } }
                        connecting = false
                    }
                }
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
                if (!connecting) NavHost(nav, startDestination = "home") {
                    composable("home") {
                        Home(ui,tab,covers,ready) {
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
                AnimatedVisibility(visible = connecting, enter = EnterTransition.None,
                    exit = fadeOut(tween(if (look.animations) 270 else 0))) { StartupMark() }
            }
        }
    }
}
