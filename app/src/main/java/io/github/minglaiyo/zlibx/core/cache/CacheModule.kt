package io.github.minglaiyo.zlibx.core.cache

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/** 内容缓存装配：放 cacheDir，系统清缓存时可整目录回收，不占用户数据。 */
@Module
@InstallIn(SingletonComponent::class)
object CacheModule {

    private const val CACHE_DIR = "json-cache"

    @Provides
    @Singleton
    fun provideJsonDiskCache(@ApplicationContext context: Context): JsonDiskCache =
        JsonDiskCache(File(context.cacheDir, CACHE_DIR))
}
