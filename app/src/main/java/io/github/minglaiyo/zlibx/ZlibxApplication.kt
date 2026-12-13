package io.github.minglaiyo.zlibx

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ZlibxApplication : Application() {

    @Inject
    lateinit var domainFailover: DomainFailover

    /** 进程级作用域：不随任何界面销毁，用于启动预热。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // 启动预热线路：当前线路挂在被墙 IP 上时，第一次搜索会先等满
        // connectTimeout 才换线，用户看到的是十几秒白屏。这里在后台先选
        // 一遍，等用户输完关键词，线路通常已经切好。
        //
        // 完全静默：失败不影响任何功能，搜索路径上还有一次同样的故障转移。
        appScope.launch {
            runCatching { domainFailover.warmUp() }
        }
    }
}
