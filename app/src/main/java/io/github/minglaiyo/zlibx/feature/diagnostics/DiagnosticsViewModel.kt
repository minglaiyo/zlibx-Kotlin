package io.github.minglaiyo.zlibx.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DiagnosticsUiState {
    data object Running : DiagnosticsUiState
    data class Done(val report: String) : DiagnosticsUiState
}

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val runner: DiagnosticsRunner,
) : ViewModel() {

    private val _state = MutableStateFlow<DiagnosticsUiState>(DiagnosticsUiState.Running)
    val state: StateFlow<DiagnosticsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = DiagnosticsUiState.Running
        viewModelScope.launch {
            val report = runCatching { runner.run() }
                .getOrElse { "诊断失败: " + it.javaClass.simpleName + ": " + (it.message ?: "") }
            _state.value = DiagnosticsUiState.Done(report)
        }
    }
}
