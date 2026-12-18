package io.github.minglaiyo.zlibx

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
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
            ) {
                // 窗口底色跟随页面背景（含动态取色/深浅切换）：
                // 转场缩放、预测性返回露出窗口时与页面同色，不发白
                // （此前 XML 固定近白 #FFFBFE，与暖米白页面不一致）。
                val windowBackground = MaterialTheme.colorScheme.background
                SideEffect {
                    window.setBackgroundDrawable(
                        ColorDrawable(windowBackground.toArgb()),
                    )
                }
                ZlibxApp(transitionStyle = settings.transitionStyle)
            }
        }
    }
}
