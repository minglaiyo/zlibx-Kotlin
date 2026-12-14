package io.github.minglaiyo.zlibx.feature.library.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.feature.download.data.DownloadDao
import io.github.minglaiyo.zlibx.feature.download.data.DownloadEntity
import io.github.minglaiyo.zlibx.feature.download.data.DownloadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 书架 ViewModel：下载列表（进行中/已完成两个 tab）+ 删除/重试。 */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    downloadDao: DownloadDao,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    /** 进行中（QUEUED/RUNNING/FAILED）与已完成两个 tab。 */
    val tab = MutableStateFlow(LibraryTab.ACTIVE)

    val downloads: StateFlow<List<DownloadEntity>> = downloadDao.observeAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun switchTab(newTab: LibraryTab) {
        tab.value = newTab
    }

    fun remove(item: DownloadEntity) {
        viewModelScope.launch { downloadRepository.remove(item.id) }
    }

    /** 单条失败重试：置回队列并唤醒下载服务。 */
    fun retry(item: DownloadEntity) {
        viewModelScope.launch { downloadRepository.requeue(item.id) }
    }

    /** 全部失败重试。 */
    fun retryAllFailed() {
        viewModelScope.launch { downloadRepository.requeueAllFailed() }
    }
}

enum class LibraryTab { ACTIVE, COMPLETED }
