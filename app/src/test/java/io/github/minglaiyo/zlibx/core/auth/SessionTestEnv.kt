package io.github.minglaiyo.zlibx.core.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** 测试环境：构造一个可操控会话的 [SessionManager]（不依赖 DataStore/加密存储）。 */
object SessionTestEnv {

    class MemSessionStore : SessionStore {
        val state = MutableStateFlow<SessionSnapshot?>(null)
        override val session: Flow<SessionSnapshot?> = state
        override suspend fun save(session: SessionSnapshot?) {
            state.value = session
        }
    }

    class MemBaseUrl(initial: String) : io.github.minglaiyo.zlibx.core.network.BaseUrlRepository {
        val state = MutableStateFlow(initial)
        override val baseUrl: Flow<String> = state
        override val pinned: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setBaseUrl(url: String) {
            state.value = url
        }
    }

    fun newManager(baseUrl: String = "https://bookroom.lifestyle"): SessionManager =
        SessionManager(MemSessionStore(), MemBaseUrl(baseUrl))
}
