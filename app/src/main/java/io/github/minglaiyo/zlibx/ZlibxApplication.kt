package io.github.minglaiyo.zlibx

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.hilt.android.HiltAndroidApp
import io.github.minglaiyo.zlibx.core.errorreport.ErrorCategory
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import io.github.minglaiyo.zlibx.core.errorreport.ErrorSeverity
import io.github.minglaiyo.zlibx.core.network.CoverImageHttpClient
import io.github.minglaiyo.zlibx.core.network.DomainFailover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class ZlibxApplication : Application(), ImageLoaderFactory {

    @Inject
    lateinit var domainFailover: DomainFailover

    @Inject
    lateinit var authRepository: io.github.minglaiyo.zlibx.feature.auth.AuthRepository

    @Inject
    lateinit var errorReporter: ErrorReporter

    @Inject
    lateinit var okHttpClient: OkHttpClient

    /** 进程级作用域：不随任何界面销毁，用于启动预热。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // 最先安装崩溃收集器：之后任何初始化/界面异常都会留下报告。
        errorReporter.installCrashHandler()
        errorReporter.breadcrumb("app", "应用启动 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")

        // 启动预热线路：当前线路挂在被墙 IP 上时，第一次搜索会先等满
        // connectTimeout 才换线，用户看到的是十几秒白屏。这里在后台先选
        // 一遍，等用户输完关键词，线路通常已经切好。
        //
        // 失败不影响任何功能（搜索路径上还有一次同样的故障转移），
        // 但会记一条警告级报告，便于排查"启动时全线路不可达"。
        appScope.launch {
            runCatching { domainFailover.warmUp() }
                .onFailure { error ->
                    errorReporter.reportThrowable(
                        throwable = error,
                        source = "DomainFailover.warmUp",
                        category = ErrorCategory.NETWORK,
                        severity = ErrorSeverity.WARNING,
                    )
                }
        }
        // 启动会话复验：凭据失效（别处重登/服务端清理）时静默清空登录态，
        // 额度顺带刷新——设置页与下载路径读到的都是复验后的状态。
        appScope.launch {
            runCatching { authRepository.revalidate() }
                .onFailure { error ->
                    errorReporter.reportThrowable(
                        throwable = error,
                        source = "AuthRepository.revalidate",
                        category = ErrorCategory.AUTH,
                        severity = ErrorSeverity.WARNING,
                    )
                }
        }
    }

    /**
     * 封面加载器（Coil 的全局单例）：网络客户端从主客户端派生，见
     * [CoverImageHttpClient]；内存 / 磁盘缓存沿用 Coil 默认。
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { CoverImageHttpClient.from(okHttpClient) }
        .build()
}
