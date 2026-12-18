package io.github.minglaiyo.zlibx.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.backup.BackupArchiveException
import io.github.minglaiyo.zlibx.core.backup.BackupSnapshot
import io.github.minglaiyo.zlibx.core.backup.BackupSummary
import io.github.minglaiyo.zlibx.feature.backup.data.BackupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/** 备份页的 UI 状态：进行中 / 待确认的导入预览 / 最近一次结果。 */
data class BackupUiState(
    val busy: Boolean = false,
    val preview: BackupPreview? = null,
    val result: BackupResult? = null,
)

/** 导入前的确认信息，全部来自解密后的快照。 */
data class BackupPreview(
    val summary: BackupSummary,
    val createdAt: Long,
    val appVersionName: String,
)

sealed interface BackupResult {

    data class Exported(val summary: BackupSummary) : BackupResult

    data class Restored(val summary: BackupSummary) : BackupResult

    data class Failed(val kind: BackupErrorKind) : BackupResult
}

/** 失败分类；文案由 UI 层映射，避免把异常消息直接抛给用户。 */
enum class BackupErrorKind {
    WRONG_PASSWORD,
    UNSUPPORTED_FORMAT,
    IO,
    UNKNOWN,
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val repository: BackupRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    /** 已解密、等待用户确认的快照。确认前不写任何本机数据。 */
    private var pendingSnapshot: BackupSnapshot? = null

    fun export(uri: Uri, password: CharArray) {
        if (_uiState.value.busy) {
            password.fill('\u0000')
            return
        }
        _uiState.update { it.copy(busy = true, result = null) }
        viewModelScope.launch {
            val result = try {
                val snapshot = repository.export(uri, password)
                BackupResult.Exported(snapshot.summary())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                BackupResult.Failed(e.toErrorKind())
            } finally {
                password.fill('\u0000')
            }
            _uiState.update { it.copy(busy = false, result = result) }
        }
    }

    /** 解密并解析备份文件；成功后弹确认框，不落库。 */
    fun inspect(uri: Uri, password: CharArray) {
        if (_uiState.value.busy) {
            password.fill('\u0000')
            return
        }
        _uiState.update { it.copy(busy = true, result = null) }
        viewModelScope.launch {
            var failure: BackupErrorKind? = null
            try {
                val snapshot = repository.read(uri, password)
                pendingSnapshot = snapshot
                _uiState.update {
                    it.copy(
                        busy = false,
                        preview = BackupPreview(
                            summary = snapshot.summary(),
                            createdAt = snapshot.createdAt,
                            appVersionName = snapshot.appVersionName,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                failure = e.toErrorKind()
            } finally {
                password.fill('\u0000')
            }
            if (failure != null) {
                _uiState.update {
                    it.copy(busy = false, result = BackupResult.Failed(failure))
                }
            }
        }
    }

    /** 确认恢复：把预览中的快照合并写入本机。 */
    fun restore() {
        val snapshot = pendingSnapshot ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, result = null) }
        viewModelScope.launch {
            val result = try {
                repository.restore(snapshot)
                BackupResult.Restored(snapshot.summary())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                BackupResult.Failed(e.toErrorKind())
            }
            pendingSnapshot = null
            _uiState.update {
                it.copy(busy = false, preview = null, result = result)
            }
        }
    }

    fun dismissPreview() {
        pendingSnapshot = null
        _uiState.update { it.copy(preview = null) }
    }

    fun consumeResult() {
        _uiState.update { it.copy(result = null) }
    }

    private fun Throwable.toErrorKind(): BackupErrorKind = when (this) {
        is BackupArchiveException.WrongPasswordOrCorrupt -> BackupErrorKind.WRONG_PASSWORD
        is BackupArchiveException.UnsupportedFormat -> BackupErrorKind.UNSUPPORTED_FORMAT
        is IOException -> BackupErrorKind.IO
        else -> BackupErrorKind.UNKNOWN
    }
}
