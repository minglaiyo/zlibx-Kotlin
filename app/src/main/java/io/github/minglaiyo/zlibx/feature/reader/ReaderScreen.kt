package io.github.minglaiyo.zlibx.feature.reader

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.minglaiyo.zlibx.R
import io.github.minglaiyo.zlibx.feature.reader.ui.ReaderConfig
import io.github.minglaiyo.zlibx.feature.reader.ui.ReaderViewModel
import java.net.URI

/**
 * 在线阅读器（对照 Flutter reader_screen.dart）：
 * - 会话 Cookie 在加载前用 CookieManager 写进 WebView（HttpOnly/Secure），不拼进 URL；
 * - 导航策略：https 站内留 WebView、站外跳浏览器；http 与非 http(s) 拦截；
 * - 顶部进度条 + 深色整页反转 + 捏合缩放 + 固定移动 UA。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var progress by remember { mutableStateOf(0) }
    val webViewHolder = remember { mutableStateOf<WebView?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            io.github.minglaiyo.zlibx.core.designsystem.components.AppTopBar(
                title = config?.title ?: stringResource(R.string.detail_read_online),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { webViewHolder.value?.reload() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.reader_refresh))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (progress in 1 until 100) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val cfg = config
            if (cfg != null) {
                ReaderWebView(
                    context = context,
                    config = cfg,
                    holder = webViewHolder,
                    onProgress = { progress = it },
                    onExternal = { url -> openExternal(context, url) },
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReaderWebView(
    context: Context,
    config: ReaderConfig,
    holder: androidx.compose.runtime.MutableState<WebView?>,
    onProgress: (Int) -> Unit,
    onExternal: (String) -> Unit,
) {
    val cookieManager = remember { CookieManager.getInstance() }

    DisposableEffect(Unit) {
        onDispose {
            // 退出删会话 Cookie（浏览器验证写入的 remix 对也一起清）。
            runCatching {
                val uri = URI(config.url)
                val host = uri.host.orEmpty()
                if (host.isNotBlank()) {
                    cookieManager.getCookie("https://$host/")?.let { raw ->
                        raw.split(";").map { it.trim() }.filter {
                            it.startsWith("remix_userid=") || it.startsWith("remix_userkey=")
                        }.forEach { pair ->
                            val name = pair.substringBefore("=")
                            cookieManager.setCookie("https://$host/", "$name=; Max-Age=0; Secure")
                        }
                    }
                }
            }
            // WebView.destroy 要销毁渲染进程里整页资源，常是十几到几十
            // 毫秒的主线程开销；页面在返回转场结束时才真正释放，这时
            // 立刻 destroy 会吃掉动画落定帧。推迟到转场结束后再做。
            holder.value?.let { web ->
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    { runCatching { web.destroy() } },
                    READER_DESTROY_DELAY_MS,
                )
            }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
                    builtInZoomControls = true
                    displayZoomControls = false
                    setSupportZoom(true)
                    loadWithOverviewMode = true
                    useWideViewPort = true
                }
                setBackgroundColor(Color.BLACK)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val url = request.url.toString()
                        val scheme = request.url.scheme?.lowercase()
                        if (scheme != "https") {
                            // http 与非 http(s) 一律拦截跳外部浏览器；https 站内留 WebView。
                            runCatching { onExternal(url) }
                            return true
                        }
                        val targetHost = request.url.host?.lowercase().orEmpty()
                        val currentHost = runCatching { URI(config.url).host?.lowercase() }.getOrNull().orEmpty()
                        val baseLine = currentHost.removePrefix("reader.")
                        val inside = targetHost.contains(baseLine) || targetHost.contains(currentHost)
                        if (!inside) {
                            runCatching { onExternal(url) }
                            return true
                        }
                        return false
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgress(newProgress)
                    }
                }
                holder.value = this
            }
        },
        update = { wv ->
            // Cookie 注入（仅受信任的当前线路 reader 域）在加载前完成。
            val host = runCatching { URI(config.url).host }.getOrNull().orEmpty()
            if (config.userKey != null && host.isNotBlank()) {
                val url = "https://$host/"
                cookieManager.setAcceptCookie(true)
                cookieManager.setCookie(url, "remix_userid=${config.userId.orEmpty()}; Path=/; Secure; HttpOnly")
                cookieManager.setCookie(url, "remix_userkey=${config.userKey}; Path=/; Secure; HttpOnly")
                cookieManager.flush()
            }
            wv.loadUrl(config.url)
        },
    )
}

private fun openExternal(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** WebView 延迟销毁时长：等返回转场（220ms）落定后再释放，避免卡落定帧。 */
private const val READER_DESTROY_DELAY_MS: Long = 400L
