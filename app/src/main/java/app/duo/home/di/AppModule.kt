package app.duo.home.di

import app.duo.home.data.auth.AuthRepository
import app.duo.home.data.auth.AuthRepositoryImpl
import app.duo.home.data.device.DeviceRepositoryImpl
import app.duo.home.data.firestore.FamilyRepository
import app.duo.home.data.firestore.FamilyRepositoryImpl
import app.duo.home.data.settings.AppearanceRepositoryImpl
import app.duo.home.domain.repository.AppearanceRepository
import app.duo.home.domain.repository.DeviceRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindAppearanceRepository(impl: AppearanceRepositoryImpl): AppearanceRepository

    @Binds
    @Singleton
    abstract fun bindDeviceRepository(impl: DeviceRepositoryImpl): DeviceRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindFamilyRepository(impl: FamilyRepositoryImpl): FamilyRepository
}
