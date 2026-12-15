package io.github.minglaiyo.zlibx.feature.download.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.minglaiyo.zlibx.core.download.DownloadLinkResolver
import io.github.minglaiyo.zlibx.core.download.ResumableDownloader
import io.github.minglaiyo.zlibx.core.network.DohDns
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.feature.download.data.DownloadDao
import io.github.minglaiyo.zlibx.feature.download.data.DownloadDatabase
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DownloadModule {

    @Provides
    @Singleton
    fun provideDownloadDatabase(
        @ApplicationContext context: Context,
    ): DownloadDatabase = Room.databaseBuilder(
        context,
        DownloadDatabase::class.java,
        "zlibx.db",
    ).addMigrations(DOWNLOAD_MIGRATION_1_2).build()

    /** v0.13.0：DownloadEntity 增加 subfolder（长按下载指定子文件夹）。 */
    private val DOWNLOAD_MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN subfolder TEXT")
        }
    }


    @Provides
    fun provideDownloadDao(db: DownloadDatabase): DownloadDao = db.downloadDao()

    /** 下载执行客户端：手动重定向、长读超时；会话 Cookie 由拦截器按域注入（跨域 CDN 不带）。 */
    @Provides
    @Singleton
    @NamedDownload
    fun provideDownloadOkHttpClient(
        headerInterceptor: HeaderInterceptor,
        sessionCookieInterceptor: io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor,
        dohDns: DohDns,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(headerInterceptor)
        .addInterceptor(sessionCookieInterceptor)
        .dns(dohDns)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun provideResumableDownloader(@NamedDownload client: OkHttpClient): ResumableDownloader =
        ResumableDownloader(client)
}

/** 下载专用客户端限定符。 */
@javax.inject.Qualifier
annotation class NamedDownload
