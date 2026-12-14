package io.github.minglaiyo.zlibx.feature.reader.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.URI
import javax.inject.Inject

data class ReaderConfig(
    val url: String,
    val title: String,
    val userId: String?,
    val userKey: String?,
)

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val baseUrlRepository: BaseUrlRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val rawUrl: String = savedStateHandle.get<String>(ARG_URL).orEmpty()
    val title: String = savedStateHandle.get<String>(ARG_TITLE).orEmpty()

    private val _config = MutableStateFlow<ReaderConfig?>(null)
    val config: StateFlow<ReaderConfig?> = _config.asStateFlow()

    init {
        viewModelScope.launch {
            val baseUrl = baseUrlRepository.baseUrl.first()
            val host = URI(baseUrl).host.orEmpty()
            val rewritten = rewriteReaderUrl(rawUrl, host)
            val trusted = isTrustedReaderUrl(rewritten, host)
            val session = sessionManager.current()
            _config.value = ReaderConfig(
                url = rewritten,
                title = title,
                // 会话只写进给"当前线路的 reader 子域"，绝不拼进 URL。
                userId = if (trusted && session != null) session.userId else null,
                userKey = if (trusted && session != null) session.userKey else null,
            )
        }
    }

    companion object {
        const val ARG_URL = "url"
        const val ARG_TITLE = "title"

        private val READER_LANG_PREFIXES = setOf("zh", "en", "es", "fr", "de", "it", "pt", "ru", "ja", "ko")

        /** 对照原版 host_utils.dart readerDomainFor。 */
        fun readerDomainFor(line: String): String {
            val dot = line.indexOf('.')
            if (dot > 0 && READER_LANG_PREFIXES.contains(line.substring(0, dot))) {
                return "reader" + line.substring(dot)
            }
            return "reader.$line"
        }

        /** 把服务端给的 readOnlineUrl 改写到当前线路（域名 + cdn.reader 归一）。 */
        fun rewriteReaderUrl(url: String, lineHost: String): String {
            if (lineHost.isEmpty()) return url
            val reader = readerDomainFor(lineHost)
            return url
                .replace(Regex("cdn\\.reader\\."), "reader.")
                .replace(Regex("reader\\.[a-zA-Z0-9.\\-]+"), reader)
                .replace(Regex("z-library\\.[a-zA-Z]+"), lineHost)
        }

        /** 只给"当前线路 reader 子域 + https + 无 userinfo"注入会话。 */
        fun isTrustedReaderUrl(url: String, lineHostRaw: String): Boolean {
            val line = lineHostRaw.trim().lowercase().substringBefore(':')
            if (line.isEmpty()) return false
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return false
            val host = uri.host?.lowercase().orEmpty()
            if (host.isEmpty()) return false
            val reader = readerDomainFor(line)
            val bare = reader.removePrefix("reader.")
            return host == reader || host == bare ||
                host.endsWith(".$bare") || host == line || host.endsWith(".$line")
        }
    }
}
