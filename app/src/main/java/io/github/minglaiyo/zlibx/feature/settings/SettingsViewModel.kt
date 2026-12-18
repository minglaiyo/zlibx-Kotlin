package io.github.minglaiyo.zlibx.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.core.datastore.AppSettings
import io.github.minglaiyo.zlibx.core.datastore.SettingsRepository
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode
import io.github.minglaiyo.zlibx.core.network.BaseUrlRepository
import io.github.minglaiyo.zlibx.feature.auth.AuthRepository
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 账号区块状态：登录进行中 / 服务端拒绝原因。 */
data class AuthUiState(
    val loggingIn: Boolean = false,
    val error: String? = null,
)

/** 线路区块状态：当前 baseUrl、是否手动固定。测速与切换在线路页进行。 */
data class MirrorUiState(
    val baseUrl: String = "",
    val pinned: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val searchPreferences: SearchPreferences,
    private val authRepository: AuthRepository,
    private val baseUrlRepository: BaseUrlRepository,
    sessionManager: SessionManager,
) : ViewModel() {

    val uiState: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppSettings(),
        )

    val blockedKeywords: StateFlow<List<String>> = searchPreferences.blockedKeywords
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** 登录态（来自会话仓库的持久化快照）。 */
    val session: StateFlow<SessionSnapshot?> = sessionManager.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = sessionManager.current(),
        )

    private val _authUi = MutableStateFlow(AuthUiState())
    val authUi: StateFlow<AuthUiState> = _authUi.asStateFlow()

    /** 线路：当前 baseUrl + 固定态。 */
    val mirrorUi: StateFlow<MirrorUiState> = combine(
        baseUrlRepository.baseUrl,
        baseUrlRepository.pinned,
    ) { base, pinned -> MirrorUiState(baseUrl = base, pinned = pinned) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MirrorUiState(),
        )

    fun login(email: String, password: String) {
        if (_authUi.value.loggingIn) return
        _authUi.value = AuthUiState(loggingIn = true, error = null)
        viewModelScope.launch {
            when (val result = authRepository.login(email.trim(), password)) {
                is AppResult.Success -> _authUi.value = AuthUiState(loggingIn = false)
                is AppResult.Failure -> {
                    val err = result.error
                    _authUi.value = AuthUiState(
                        loggingIn = false,
                        error = (err as? AppError.Auth)?.message
                            ?: (err as? AppError.Network)?.message
                            ?: "登录失败，请检查邮箱与密码或稍后再试",
                    )
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }

    /** Cookie 导入登录（对照 Flutter 版 cookie_import）。 */
    fun importCookie(raw: String) {
        if (_authUi.value.loggingIn) return
        _authUi.value = AuthUiState(loggingIn = true, error = null)
        viewModelScope.launch {
            when (val result = authRepository.importCookie(raw)) {
                is AppResult.Success -> _authUi.value = AuthUiState(loggingIn = false)
                is AppResult.Failure -> {
                    val err = result.error
                    _authUi.value = AuthUiState(
                        loggingIn = false,
                        error = (err as? AppError.Auth)?.message
                            ?: (err as? AppError.Network)?.message
                            ?: "Cookie 导入失败，请检查文本",
                    )
                }
            }
        }
    }

    // 线路的测速、切换、自定义增删都在线路页（feature/lines LinesViewModel）；
    // 设置页这里只展示当前线路与固定态。

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setTransitionStyle(style: io.github.minglaiyo.zlibx.core.datastore.PageTransitionStyle) {
        viewModelScope.launch { settingsRepository.setTransitionStyle(style) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setBookGridMode(grid: Boolean) {
        viewModelScope.launch { settingsRepository.setBookGridMode(grid) }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setWifiOnlyDownloads(enabled) }
    }

    fun addBlockedKeyword(keyword: String) {
        viewModelScope.launch { searchPreferences.addBlockedKeyword(keyword) }
    }

    fun removeBlockedKeyword(keyword: String) {
        viewModelScope.launch { searchPreferences.removeBlockedKeyword(keyword) }
    }
}
