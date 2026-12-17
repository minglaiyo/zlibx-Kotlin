package io.github.minglaiyo.zlibx.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.auth.SessionManager
import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import io.github.minglaiyo.zlibx.core.common.AppError
import io.github.minglaiyo.zlibx.core.common.AppResult
import io.github.minglaiyo.zlibx.feature.auth.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 登录 / Cookie 导入的界面状态：进行中标志与失败原因。 */
data class AccountAuthUiState(
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * 账号页视图模型（对齐 Flutter 版 AccountScreen 的行为）：
 *
 * - 观察登录态（SessionManager 持久化快照）；
 * - 进入页面时 best-effort 复验会话并刷新「今日剩余下载」额度——
 *   额度只在登录/启动时拉取，别处下载后进 tab 看到的数字是旧的；
 * - 承担原设置页的账号职能：密码登录、Cookie 导入、退出登录。
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    sessionManager: SessionManager,
) : ViewModel() {

    /** 登录态（来自会话仓库的持久化快照）。 */
    val session: StateFlow<SessionSnapshot?> = sessionManager.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = sessionManager.current(),
        )

    private val _authUi = MutableStateFlow(AccountAuthUiState())
    val authUi: StateFlow<AccountAuthUiState> = _authUi.asStateFlow()

    /**
     * 进入账号页时刷新资料/额度（best-effort）：失败（断网/墙）不打扰
     * 用户；服务端明确拒绝（凭据失效）会由 [AuthRepository.revalidate]
     * 清空会话，页面自动回到未登录态。
     */
    fun refreshProfile() {
        if (_authUi.value.busy) return
        viewModelScope.launch {
            _authUi.value = AccountAuthUiState(busy = true)
            authRepository.revalidate()
            _authUi.value = AccountAuthUiState(busy = false)
        }
    }

    fun login(email: String, password: String) {
        if (_authUi.value.busy) return
        _authUi.value = AccountAuthUiState(busy = true, error = null)
        viewModelScope.launch {
            when (val result = authRepository.login(email.trim(), password)) {
                is AppResult.Success -> _authUi.value = AccountAuthUiState(busy = false)
                is AppResult.Failure -> _authUi.value = AccountAuthUiState(
                    busy = false,
                    error = result.error.userMessage(),
                )
            }
        }
    }

    /** Cookie 导入登录（对照 Flutter 版 cookie_import）。 */
    fun importCookie(raw: String) {
        if (_authUi.value.busy) return
        _authUi.value = AccountAuthUiState(busy = true, error = null)
        viewModelScope.launch {
            when (val result = authRepository.importCookie(raw)) {
                is AppResult.Success -> _authUi.value = AccountAuthUiState(busy = false)
                is AppResult.Failure -> _authUi.value = AccountAuthUiState(
                    busy = false,
                    error = result.error.userMessage(),
                )
            }
        }
    }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }

    private fun AppError.userMessage(): String = when (this) {
        is AppError.Auth -> message ?: "登录失败，请检查邮箱与密码或稍后再试"
        is AppError.Network -> message ?: "网络异常，请稍后再试"
        else -> "操作失败，请稍后再试"
    }
}
