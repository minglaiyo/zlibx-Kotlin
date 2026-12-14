package io.github.minglaiyo.zlibx.feature.history.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.feature.history.data.ViewHistoryItem
import io.github.minglaiyo.zlibx.feature.history.data.ViewHistoryStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 浏览历史 ViewModel。本地 DataStore 存储（全局共享不按账号，
 * ≤200 条，最近在前），清空走确认对话框。
 */
@HiltViewModel
class ViewHistoryViewModel @Inject constructor(
    private val viewHistoryStore: ViewHistoryStore,
) : ViewModel() {

    val entries: StateFlow<List<ViewHistoryItem>> = viewHistoryStore.entries
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun clear() {
        viewModelScope.launch { viewHistoryStore.clear() }
    }
}
