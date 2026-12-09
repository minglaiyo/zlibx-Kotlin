package io.github.minglaiyo.zlibx.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.datastore.AppSettings
import io.github.minglaiyo.zlibx.core.datastore.SettingsRepository
import io.github.minglaiyo.zlibx.core.datastore.ThemeMode
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val searchPreferences: SearchPreferences,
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

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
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
