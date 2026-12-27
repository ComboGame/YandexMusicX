package ru.combogame.yamusicx.ui.screens

import ru.combogame.yamusicx.data.yandex.MusicApi
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import ru.combogame.yamusicx.R
import ru.combogame.yamusicx.ui.theme.*

const val LOGIN_URL = "https://passport.yandex.ru/auth?lang=ru&retpath=https%3A%2F%2Fmusic.yandex.ru%2F"

internal fun yandexHost(host: String?) = host != null &&
    listOf("yandex.ru", "yandex.com", "ya.ru", "yandex.kz", "yandex.by").any { host == it || host.endsWith(".$it") }

// Match the launcher instead of flashing the login page while restoring an existing session.
@Composable
internal fun StartupMark(skip: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().background(Color(0xff09090a)), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(108.dp))
        if (skip != null) {
            var slow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(750); slow = true }
            if (slow) {
                Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Проверяем вход в Яндекс Музыку…", color = Muted)
                    TextButton(onClick = skip) { Text("Без аккаунта", color = Green) }
                }
            }
        }
    }
}

@Composable
fun SignIn(enter: (String?) -> Unit) {
    var checking by remember { mutableStateOf(CookieManager.getInstance().hasCookies()) }
    var login by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (login) {
            LoginForm({ login = false; checking = true }) { login = false }
        } else {
            LaunchedEffect(checking) {
                if (checking) {
                    try {
                        val uid = ru.combogame.yamusicx.fetch { MusicApi.account() }
                        if (uid != null) {
                            enter(uid)
                            return@LaunchedEffect
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    checking = false
                }
            }
            if (checking) {
                StartupMark { enter(null) }
                return@Box
            }
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color(0xff171419), Color.Black, Color.Black)
            )).safeDrawingPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(176.dp).background(Brush.radialGradient(
                    listOf(Color(0x55ffb000), Color.Transparent)
                )), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, null, Modifier.size(108.dp), tint = Color(0xffffcc00))
                }
                Text("Яндекс Музыка X", fontSize = 29.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(when {
                    failed -> "Не удалось подтвердить вход. Попробуйте снова."
                    else -> "Войдите, чтобы слушать свою музыку"
                }, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.weight(1.3f))
                Button(onClick = { login = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xffffcc00), contentColor = Color.Black)) {
                    Text("Войти с Яндекс ID", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { enter(null) }) { Text("Без аккаунта", color = Muted) }
            }
        }
    }
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginForm(done: () -> Unit, close: () -> Unit) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf(true) }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().imePadding()) {
        AndroidView(modifier = Modifier.fillMaxSize(),factory = { context ->
            WebView(context).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(-1,-1)
                browser = this
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                webViewClient = object : WebViewClient() {
                    private fun returned(view: WebView, uri: android.net.Uri): Boolean {
                        if (uri.scheme != "https" || uri.host != "music.yandex.ru") return false
                        if (browser === view) {
                            view.stopLoading()
                            CookieManager.getInstance().flush()
                            done()
                        }
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (!request.isForMainFrame) return uri.scheme != "https"
                        return returned(view,uri) || uri.scheme != "https" || !yandexHost(uri.host)
                    }
                    override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
                        returned(view,android.net.Uri.parse(url))
                    }
                    override fun onPageFinished(view: WebView, url: String) { pending = false }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                        if (request.isForMainFrame) error = "Не удалось загрузить Яндекс ID"
                    }
                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                        if (request.isForMainFrame) error = "Ошибка Яндекс ID (${response.statusCode})"
                    }
                }
                post { if (isAttachedToWindow) loadUrl(LOGIN_URL) }
            }
        }, onRelease = { browser = null; it.stopLoading(); it.destroy() })
        if (pending) CircularProgressIndicator(Modifier.align(Alignment.Center))
        error?.let {
            Column(Modifier.fillMaxSize().background(Panel).padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text(it)
                Button(onClick = { error = null; browser?.loadUrl(LOGIN_URL) }) { Text("Повторить") }
                TextButton(onClick = close) { Text("Назад") }
            }
        }
    }
}
