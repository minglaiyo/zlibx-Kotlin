package io.github.minglaiyo.zlibx.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setWifiOnlyDownloads(enabled: Boolean)
    suspend fun setPaletteStyle(style: PaletteStyleOption)
    suspend fun setContrastLevel(level: ContrastLevel)
    suspend fun setSeedPreset(preset: SeedPreset)
    suspend fun setUiDensity(density: UiDensity)
}

class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { throwable ->
            // 读取失败按默认值继续，避免设置页整页崩溃；写失败仍会向上抛。
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            AppSettings(
                themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
                wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: true,
                paletteStyle = PaletteStyleOption.fromKey(prefs[Keys.PALETTE_STYLE]),
                contrastLevel = ContrastLevel.fromKey(prefs[Keys.CONTRAST_LEVEL]),
                seedPreset = SeedPreset.fromKey(prefs[Keys.SEED_PRESET]),
                uiDensity = UiDensity.fromKey(prefs[Keys.UI_DENSITY]),
            )
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
    }

    override suspend fun setPaletteStyle(style: PaletteStyleOption) {
        dataStore.edit { it[Keys.PALETTE_STYLE] = style.key }
    }

    override suspend fun setContrastLevel(level: ContrastLevel) {
        dataStore.edit { it[Keys.CONTRAST_LEVEL] = level.key }
    }

    override suspend fun setSeedPreset(preset: SeedPreset) {
        dataStore.edit { it[Keys.SEED_PRESET] = preset.key }
    }

    override suspend fun setUiDensity(density: UiDensity) {
        dataStore.edit { it[Keys.UI_DENSITY] = density.key }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val PALETTE_STYLE = stringPreferencesKey("palette_style")
        val CONTRAST_LEVEL = stringPreferencesKey("contrast_level")
        val SEED_PRESET = stringPreferencesKey("seed_preset")
        val UI_DENSITY = stringPreferencesKey("ui_density")
    }
}
