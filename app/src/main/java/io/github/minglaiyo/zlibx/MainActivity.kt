package io.github.minglaiyo.zlibx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.minglaiyo.zlibx.app.ZlibxApp
import io.github.minglaiyo.zlibx.core.designsystem.ZlibxTheme
import io.github.minglaiyo.zlibx.feature.settings.SettingsViewModel

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()

            ZlibxTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                paletteStyle = settings.paletteStyle,
                contrastLevel = settings.contrastLevel,
                seedPreset = settings.seedPreset,
                uiDensity = settings.uiDensity,
            ) {
                ZlibxApp()
            }
        }
    }
}
