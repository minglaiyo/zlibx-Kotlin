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
    ).build()

    @Provides
    fun provideDownloadDao(db: DownloadDatabase): DownloadDao = db.downloadDao()

    /** 下载执行客户端：不带 Cookie（跨域 CDN 不回放会话）、手动重定向、长读超时。 */
    @Provides
    @Singleton
    @NamedDownload
    fun provideDownloadOkHttpClient(
        headerInterceptor: HeaderInterceptor,
        dohDns: DohDns,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(headerInterceptor)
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
