package io.github.minglaiyo.zlibx.core.network

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideLogSink(): LogSink = AndroidLogSink

    @Provides
    @Singleton
    fun provideSleeper(): Sleeper = ThreadSleeper

    @Provides
    @Singleton
    fun provideRetryInterceptor(sleeper: Sleeper): RetryInterceptor = RetryInterceptor(sleeper)

    /** 加密 DNS：绕过运营商对域名族的 DNS 污染（详见 [DohDns]）。 */
    @Provides
    @Singleton
    fun provideDohDns(): DohDns = DohDns.createDefault()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        cookieJar: CookieJar,
        headerInterceptor: HeaderInterceptor,
        sessionCookieInterceptor: io.github.minglaiyo.zlibx.core.auth.SessionCookieInterceptor,
        retryInterceptor: RetryInterceptor,
        loggingInterceptor: LoggingInterceptor,
        diamWallInterceptor: DiamWallInterceptor,
        dohDns: DohDns,
    ): OkHttpClient = OkHttpClientFactory.create(
        cookieJar = cookieJar,
        headerInterceptor = headerInterceptor,
        sessionCookieInterceptor = sessionCookieInterceptor,
        retryInterceptor = retryInterceptor,
        loggingInterceptor = loggingInterceptor,
        diamWallInterceptor = diamWallInterceptor,
        dns = dohDns,
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkBindingModule {

    /** 内存实现；阶段 4 换成加密持久化时只改这一处绑定。 */
    @Binds
    @Singleton
    abstract fun bindCookieJar(impl: InMemoryCookieJar): CookieJar

    @Binds
    @Singleton
    abstract fun bindBaseUrlRepository(impl: DataStoreBaseUrlRepository): BaseUrlRepository

    /** 线路测速：默认实现经 OkHttp 并发探测 `/eapi/info/languages`。 */
    @Binds
    @Singleton
    abstract fun bindLineSpeedTest(impl: LineSpeedTester): LineSpeedTest
}
