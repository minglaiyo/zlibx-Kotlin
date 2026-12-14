package io.github.minglaiyo.zlibx.feature.search.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.minglaiyo.zlibx.core.network.DiamWallInterceptor
import io.github.minglaiyo.zlibx.core.network.DohDns
import io.github.minglaiyo.zlibx.core.network.HeaderInterceptor
import io.github.minglaiyo.zlibx.core.network.LoggingInterceptor
import io.github.minglaiyo.zlibx.core.network.NetworkClient
import io.github.minglaiyo.zlibx.core.network.NetworkConstants
import io.github.minglaiyo.zlibx.core.network.OkHttpClientFactory
import io.github.minglaiyo.zlibx.feature.search.data.DataStoreSearchPreferences
import io.github.minglaiyo.zlibx.feature.search.data.MirrorProvider
import io.github.minglaiyo.zlibx.feature.search.data.SearchRepositoryImpl
import io.github.minglaiyo.zlibx.feature.search.data.SlumMirrorProvider
import io.github.minglaiyo.zlibx.feature.search.domain.SearchPreferences
import io.github.minglaiyo.zlibx.feature.search.domain.SearchRepository
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SearchModule {

    /**
     * Anna/LibGen 用的外部客户端。对照 Flutter 版的 Anna/LibGen Dio：
     * 不存 Cookie（不回放任何 Cookie）、不重试（镜像轮询本身就是重试）、
     * 读超时 8s（Flutter：首镜像 8s、后续 4s，这里统一 8s，见回复里的疑点）。
     * 其余与主客户端一致：桌面 Chrome UA、日志、直通 DiamWall。
     */
    @Provides
    @Singleton
    @Named("external")
    fun provideExternalOkHttpClient(
        headerInterceptor: HeaderInterceptor,
        loggingInterceptor: LoggingInterceptor,
        diamWallInterceptor: DiamWallInterceptor,
        dohDns: DohDns,
    ): OkHttpClient = OkHttpClientFactory.create(
        cookieJar = CookieJar.NO_COOKIES,
        headerInterceptor = headerInterceptor,
        // 外部源（Anna/LibGen）不注入会话 Cookie：会话只属于主镜像域。
        sessionCookieInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
        retryInterceptor = Interceptor { chain -> chain.proceed(chain.request()) },
        loggingInterceptor = loggingInterceptor,
        diamWallInterceptor = diamWallInterceptor,
        dns = dohDns,
        connectTimeoutMillis = NetworkConstants.CONNECT_TIMEOUT_MILLIS,
        readTimeoutMillis = EXTERNAL_READ_TIMEOUT_MILLIS,
        writeTimeoutMillis = NetworkConstants.WRITE_TIMEOUT_MILLIS,
    )

    @Provides
    @Singleton
    fun provideSearchPreferences(
        dataStore: DataStore<Preferences>,
    ): SearchPreferences = DataStoreSearchPreferences(dataStore)

    @Provides
    @Singleton
    fun provideMirrorProvider(
        networkClient: NetworkClient,
        dataStore: DataStore<Preferences>,
    ): MirrorProvider = SlumMirrorProvider(networkClient, dataStore)

    const val EXTERNAL_READ_TIMEOUT_MILLIS: Long = 8_000
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SearchBindingModule {

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchRepositoryImpl): SearchRepository
}
