package app.splayer.mobile.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import kotlinx.coroutines.launch

private const val musicHome = "https://music.163.com/"

private fun officialPage(uri: Uri): Boolean =
    uri.scheme == "https" && uri.host == "music.163.com" && uri.port in listOf(-1, 443) && uri.userInfo == null

// Only open the site's own login panel. The app never reads user input or adds a JS bridge.
private const val showLogin = """
    (function () {
        if (location.origin !== 'https://music.163.com') return;
        var viewport = document.querySelector('meta[name=viewport]');
        if (!viewport) {
            viewport = document.createElement('meta');
            viewport.name = 'viewport';
            document.head.appendChild(viewport);
        }
        viewport.content = 'width=580, user-scalable=yes';
        var attempts = 0;
        function choosePhone() {
            var links = document.querySelectorAll('a[data-action="switch"], a.other, button[data-action="switch"]');
            for (var i = 0; i < links.length; i++) {
                if (links[i].offsetWidth > 0 && links[i].textContent.trim() === '选择其他登录模式') {
                    links[i].click();
                    return;
                }
            }
            if (++attempts < 60) setTimeout(choosePhone, 250);
        }
        function openPanel() {
            var link = document.querySelector('a[data-action="login"]:not([data-type])');
            if (link) {
                link.click();
                if (SHOW_PHONE) {
                    attempts = 0;
                    setTimeout(choosePhone, 250);
                }
            }
            else if (++attempts < 24) setTimeout(openPanel, 250);
        }
        openPanel();
    })();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NeteaseLoginDialog(lib: Library, phone: Boolean, onClose: () -> Unit, onSuccess: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            securePolicy = SecureFlagPolicy.SecureOn,
            dismissOnClickOutside = false,
        ),
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val cookies = remember { CookieManager.getInstance() }
        var verifying by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(true) }
        var note by remember { mutableStateOf("") }
        val web = remember {
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowContentAccess = false
                    allowFileAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    // The mobile landing page offers app downloads instead of web sign-in.
                    userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                }
                cookies.setAcceptThirdPartyCookies(this, false)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        if (officialPage(request.url)) return false
                        note = "请在网易云音乐站内完成登录。"
                        return true
                    }
                    override fun onPageFinished(view: WebView, url: String) {
                        loading = false
                        if (officialPage(Uri.parse(url))) view.evaluateJavascript(showLogin.replace("SHOW_PHONE", phone.toString()), null)
                    }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) {
                            loading = false
                            note = "未能打开网易云音乐，请检查网络后刷新。"
                        }
                    }
                }
            }
        }
        DisposableEffect(web) {
            // This app uses web cookies only here. Plugin HTTP uses separate native requests.
            var active = true
            cookies.removeAllCookies { if (active) web.loadUrl(musicHome) }
            onDispose {
                active = false
                web.stopLoading()
                web.destroy()
                cookies.removeAllCookies(null)
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose, enabled = !verifying) { Text("取消") }
                    Text("网易云音乐", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(enabled = !verifying, onClick = {
                        note = ""
                        loading = true
                        if (officialPage(Uri.parse(web.url.orEmpty()))) web.reload() else web.loadUrl(musicHome)
                    }) { Text("刷新") }
                    Button(enabled = !verifying && !loading, onClick = {
                        if (!officialPage(Uri.parse(web.url.orEmpty()))) {
                            note = "请刷新后在网易云音乐官网登录。"
                            return@Button
                        }
                        val parts = cookies.getCookie(musicHome).orEmpty()
                            .split(';').map { it.trim() }
                        val musicU = parts.firstOrNull { it.startsWith("MUSIC_U=") }
                        val csrf = parts.firstOrNull { it.startsWith("__csrf=") }
                        val session = listOfNotNull(musicU, csrf).joinToString("; ")
                        if (musicU.isNullOrEmpty()) {
                            note = "暂未检测到登录，请先完成网页上的登录和确认。"
                            return@Button
                        }
                        verifying = true
                        scope.launch {
                            try {
                                CoreBridge.neteaseLoginCookie(lib, session)
                                onSuccess()
                            } catch (e: Exception) {
                                note = CoreBridge.netError(e)
                            } finally {
                                verifying = false
                            }
                        }
                    }) { Text("完成登录") }
                }
                Text(
                    note.ifEmpty {
                        when {
                            loading -> "正在打开 music.163.com…"
                            verifying -> "正在验证网易云登录状态…"
                            phone -> "music.163.com  ·  在官网选择手机号登录，可双指缩放。如果只看到二维码，点下方的「选择其他登录模式」。"
                            else -> "music.163.com  ·  请用另一台设备的网易云音乐 App 扫码，在扫码设备上确认。"
                        }
                    },
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (note.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                if (loading || verifying) LinearProgressIndicator(Modifier.fillMaxWidth())
                AndroidView(factory = { web }, modifier = Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}
