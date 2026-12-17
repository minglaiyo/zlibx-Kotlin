package io.github.minglaiyo.zlibx.core.errorreport

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.minglaiyo.zlibx.BuildConfig
import java.io.File
import javax.inject.Singleton

/**
 * 错误报告体系的依赖装配：存储目录、轨迹缓冲、设备环境与全局实例注册。
 */
@Module
@InstallIn(SingletonComponent::class)
object ErrorReportModule {

    @Provides
    @Singleton
    fun provideErrorReportStore(@ApplicationContext context: Context): ErrorReportStore =
        ErrorReportStore(File(context.filesDir, ERROR_REPORT_DIR))

    @Provides
    @Singleton
    fun provideBreadcrumbBuffer(): BreadcrumbBuffer = BreadcrumbBuffer()

    @Provides
    @Singleton
    fun provideErrorEnvironment(): ErrorEnvironment = ErrorEnvironment(
        appVersion = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        device = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    )

    @Provides
    @Singleton
    fun provideErrorReporter(
        store: ErrorReportStore,
        breadcrumbs: BreadcrumbBuffer,
        environment: ErrorEnvironment,
        @ApplicationContext context: Context,
    ): ErrorReporter {
        val reporter = ErrorReporter(
            store = store,
            breadcrumbs = breadcrumbs,
            environment = environment,
            networkSummary = { networkSummary(context) },
            logger = { line -> Log.d(LOG_TAG, line) },
        )
        ErrorReporter.installGlobal(reporter)
        return reporter
    }

    /** 当前活动网络的一句话摘要，随错误报告保存，辅助判断是否断网。 */
    private fun networkSummary(context: Context): String? = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching null
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?: return@runCatching "无活动网络"
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WiFi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("蜂窝")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("以太网")
        }
        val validated = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            "已验证"
        } else {
            "未验证"
        }
        val metered = if (cm.isActiveNetworkMetered) "计费" else "不计费"
        "${transports.joinToString("+").ifEmpty { "未知" }} / $validated / $metered"
    }.getOrNull()

    private const val LOG_TAG = "ZlibxError"
    private const val ERROR_REPORT_DIR = "error-reports"
}
