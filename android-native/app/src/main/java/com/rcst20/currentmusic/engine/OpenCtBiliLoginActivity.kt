package com.rcst20.currentmusic.engine

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Isolated non-exported Activity for first-party Bilibili web login.
 * Extracts SESSDATA into AndroidKeyStore-backed BiliCredentialVault and immediately clears WebView cookies.
 */
class OpenCtBiliLoginActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val owner = intent.getLongExtra("owner", 0L)
        if (owner != NLTV_LOCAL_OWNER) {
            finish()
            return
        }
        clearBiliWebCookies()
        setContent {
            val appearance = remember { EngineAppearance(this) }
            val dark = appearance.theme == ThemeChoice.DARK ||
                (appearance.theme != ThemeChoice.LIGHT && isSystemInDarkTheme())
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MaterialTheme(colorScheme = nltvColors(dark, this)) {
                Box {
                    BiliWebLoginScreen(
                        owner = owner,
                        onSuccess = {
                            clearBiliWebCookies()
                            setResult(Activity.RESULT_OK)
                            finish()
                        },
                        onClose = {
                            clearBiliWebCookies()
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        clearBiliWebCookies()
        super.onDestroy()
    }

    companion object {
        private const val LOGIN_URL = "https://passport.bilibili.com/h5-app/passport/login"

        internal fun intent(context: Context, owner: Long): Intent =
            Intent(context, OpenCtBiliLoginActivity::class.java).putExtra("owner", owner)

        private fun isAllowedLoginHost(host: String): Boolean {
            val h = host.lowercase()
            return h == "bilibili.com" || h.endsWith(".bilibili.com") ||
                h == "biligame.com" || h.endsWith(".biligame.com") ||
                h == "hdslb.com" || h.endsWith(".hdslb.com") ||
                h == "biliapi.net" || h.endsWith(".biliapi.net") ||
                h == "geetest.com" || h.endsWith(".geetest.com")
        }

        private fun collectBiliCookies(): String {
            val manager = CookieManager.getInstance()
            manager.flush()
            val merged = linkedMapOf<String, String>()
            for (domain in listOf(
                "https://www.bilibili.com",
                "https://m.bilibili.com",
                "https://api.bilibili.com",
                "https://passport.bilibili.com"
            )) {
                val raw = manager.getCookie(domain).orEmpty()
                raw.split(';').forEach { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) {
                        val k = part.substring(0, idx).trim()
                        val v = part.substring(idx + 1).trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) merged[k] = v
                    }
                }
            }
            return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
        }

        private fun clearBiliWebCookies() {
            runCatching {
                val manager = CookieManager.getInstance()
                manager.removeAllCookies(null)
                manager.flush()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun BiliWebLoginScreen(owner: Long, onSuccess: () -> Unit, onClose: () -> Unit) {
        val scope = rememberCoroutineScope()
        var web by remember { mutableStateOf<WebView?>(null) }
        var progress by remember { mutableIntStateOf(0) }
        var verifying by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf<String?>(null) }
        var completed by remember { mutableStateOf(false) }

        fun tryExtract(explicit: Boolean) {
            if (verifying || completed) return
            val rawCookie = collectBiliCookies()
            if (!rawCookie.contains("SESSDATA=")) {
                if (explicit) status = "尚未检测到登录完成，请先在下方网页完成 B 站登录。"
                return
            }
            verifying = true
            status = "正在验证本机 B 站会话…"
            scope.launch {
                try {
                    val account = OpenCtBiliPassportClient.shared.verifyCookieString(rawCookie)
                    val saved = OpenCtBiliAccountStore(this@OpenCtBiliLoginActivity, owner).save(account)
                    if (!saved) throw IllegalStateException("本机加密保存失败，请重试")
                    completed = true
                    runCatching { web?.clearCache(true); web?.clearHistory() }
                    onSuccess()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (explicit) status = e.message ?: "会话验证失败，请重新登录"
                } finally {
                    verifying = false
                }
            }
        }

        LaunchedEffect(completed) {
            while (!completed) {
                delay(1500)
                if (!verifying && !completed) tryExtract(explicit = false)
            }
        }

        BackHandler {
            val view = web
            if (view != null && view.canGoBack()) view.goBack() else onClose()
        }

        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            CtPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_back), "关闭") }
                    Text(
                        "网页登录哔哩哔哩",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { tryExtract(explicit = true) }, enabled = !verifying) {
                        Text(if (verifying) "验证中…" else "验证登录")
                    }
                    IconButton(onClick = { status = null; web?.reload() }) {
                        Icon(painterResource(R.drawable.ic_refresh), "刷新")
                    }
                }
            }
            if (progress in 1..99 || verifying) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            status?.let { msg ->
                Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    CtMessage(msg)
                }
            }
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Text(
                    "完成后将自动加密提取本机登录会话并立即清除浏览器 Cookie，不会上传至流声服务器。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val target = request?.url ?: return true
                                if (target.scheme != "https") return true
                                val host = target.host.orEmpty()
                                return !isAllowedLoginHost(host)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                tryExtract(explicit = false)
                            }
                        }
                        web = this
                        loadUrl(LOGIN_URL)
                    }
                },
                onRelease = { view ->
                    runCatching {
                        view.stopLoading()
                        view.clearHistory()
                        view.clearCache(true)
                        view.destroy()
                    }
                }
            )
        }
    }
}
