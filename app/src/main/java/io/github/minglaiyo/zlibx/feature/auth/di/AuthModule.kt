package io.github.minglaiyo.zlibx.feature.auth.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.minglaiyo.zlibx.core.auth.EncryptedSessionStore
import io.github.minglaiyo.zlibx.core.auth.SessionStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindingModule {

    /** 加密持久化（阶段 4 出口标准：凭据不明文落盘）。 */
    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: EncryptedSessionStore): SessionStore
}
