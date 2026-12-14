package io.github.minglaiyo.zlibx.feature.auth.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.minglaiyo.zlibx.core.auth.DataStoreSessionStore
import io.github.minglaiyo.zlibx.core.auth.SessionStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindingModule {

    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: DataStoreSessionStore): SessionStore
}
