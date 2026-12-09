package com.sirsoulcats.duo.di

import com.sirsoulcats.duo.data.repository.AuthRepositoryImpl
import com.sirsoulcats.duo.data.repository.FamilyRepositoryImpl
import com.sirsoulcats.duo.data.repository.FcmTokenRepositoryImpl
import com.sirsoulcats.duo.domain.repository.AuthRepository
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import com.sirsoulcats.duo.domain.repository.FcmTokenRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindFamilyRepository(impl: FamilyRepositoryImpl): FamilyRepository

    @Binds
    @Singleton
    abstract fun bindFcmTokenRepository(impl: FcmTokenRepositoryImpl): FcmTokenRepository
}
