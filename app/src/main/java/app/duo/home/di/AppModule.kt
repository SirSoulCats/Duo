package app.duo.home.di

import app.duo.home.data.repository.AuthRepositoryImpl
import app.duo.home.data.repository.FamilyRepositoryImpl
import app.duo.home.data.repository.UserRepositoryImpl
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    /** Firestore с включённым offline-кэшем (до 100 МБ) — всё работает без интернета. */
    @Provides
    @Singleton
    fun provideFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        runCatching {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(100L * 1024 * 1024)
                        .build(),
                )
                .build()
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindAuth(impl: AuthRepositoryImpl): AuthRepository
    @Binds abstract fun bindUser(impl: UserRepositoryImpl): UserRepository
    @Binds abstract fun bindFamily(impl: FamilyRepositoryImpl): FamilyRepository
}
