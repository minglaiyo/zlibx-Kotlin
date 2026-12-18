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
    private val sessionManager: SessionManager,
) : ViewModel() {

    /** 登录态（来自会话仓库的持久化快照）。 */
    val session: StateFlow<SessionSnapshot?> = sessionManager.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = sessionManager.current(),
        )

    /** 本机保存的全部账号（含当前，最近使用在前），供切换账号。 */
    val accounts: StateFlow<List<SessionSnapshot>> = sessionManager.accountsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** 切换账号是否进行中（切完会复验刷新额度）。 */
    private val _switching = MutableStateFlow(false)
    val switching: StateFlow<Boolean> = _switching.asStateFlow()

    private val _authUi = MutableStateFlow(AccountAuthUiState())
    val authUi: StateFlow<AccountAuthUiState> = _authUi.asStateFlow()

    /**
     * 进入账号页时刷新资料/额度（best-effort）：失败（断网/墙）不打扰
     * 用户；服务端明确拒绝（凭据失效）会由 [AuthRepository.revalidate]
     * 清空会话，页面自动回到未登录态。
     *
     * 从我的图书馆/历史等二级页返回账号页会重新触发页面的
     * `LaunchedEffect(Unit)`：15 秒内不重复复验，避免网络请求与
     * busy 状态重组叠在返回动画首帧上（切账号走 [switchTo] 不受影响）。
     */
    fun refreshProfile() {
        if (_authUi.value.busy) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastProfileRefreshAt != 0L && now - lastProfileRefreshAt < PROFILE_REFRESH_MIN_INTERVAL_MS) {
            return
        }
        lastProfileRefreshAt = now
        viewModelScope.launch {
            _authUi.value = AccountAuthUiState(busy = true)
            authRepository.revalidate()
            _authUi.value = AccountAuthUiState(busy = false)
        }
    }

    private var lastProfileRefreshAt: Long = 0L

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

    /**
     * 切换到已保存账号：凭据直接来自本地（不重新登录），切换后
     * best-effort 复验刷新资料与额度；网络失败不打扰（下次进页再刷）。
     */
    fun switchTo(account: SessionSnapshot) {
        if (_switching.value) return
        viewModelScope.launch {
            _switching.value = true
            runCatching { sessionManager.switchTo(account.userId) }
            authRepository.revalidate()
            _switching.value = false
        }
    }

    /** 移除一个已保存账号（非当前登录）；当前账号走 [logout]。 */
    fun removeAccount(account: SessionSnapshot) {
        viewModelScope.launch { sessionManager.removeAccount(account.userId) }
    }

    private fun AppError.userMessage(): String = when (this) {
        is AppError.Auth -> message ?: "登录失败，请检查邮箱与密码或稍后再试"
        is AppError.Network -> message ?: "网络异常，请稍后再试"
        else -> "操作失败，请稍后再试"
    }

    private companion object {
        /** 重复进入账号页时的最短复验间隔（毫秒）。 */
        const val PROFILE_REFRESH_MIN_INTERVAL_MS = 15_000L
    }
}
