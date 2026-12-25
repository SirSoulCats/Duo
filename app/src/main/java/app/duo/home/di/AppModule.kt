package app.duo.home.di

import app.duo.home.data.repository.AuthRepositoryImpl
import app.duo.home.data.repository.DashboardRepositoryImpl
import app.duo.home.data.repository.FamilyRepositoryImpl
import app.duo.home.data.repository.UserRepositoryImpl
import app.duo.home.data.repository.PokeRepositoryImpl
import app.duo.home.data.repository.RecipeRepositoryImpl
import app.duo.home.data.repository.FinanceRepositoryImpl
import app.duo.home.data.repository.KitchenRepositoryImpl
import app.duo.home.data.repository.ShoppingRepositoryImpl
import app.duo.home.data.repository.TaskRepositoryImpl
import app.duo.home.domain.repository.PokeRepository
import app.duo.home.domain.repository.RecipeRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.KitchenRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.DashboardRepository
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
    // Dev-декораторы: при выключенной «тестовой половинке» прозрачно делегируют в *Impl.
    @Binds abstract fun bindUser(impl: UserRepositoryImpl): UserRepository
    @Binds abstract fun bindFamily(impl: FamilyRepositoryImpl): FamilyRepository
    @Binds abstract fun bindDashboard(impl: DashboardRepositoryImpl): DashboardRepository
    @Binds abstract fun bindTasks(impl: TaskRepositoryImpl): TaskRepository
    @Binds abstract fun bindPokes(impl: PokeRepositoryImpl): PokeRepository
    @Binds abstract fun bindShopping(impl: ShoppingRepositoryImpl): ShoppingRepository
    @Binds abstract fun bindKitchen(impl: KitchenRepositoryImpl): KitchenRepository
    @Binds abstract fun bindRecipes(impl: RecipeRepositoryImpl): RecipeRepository
    @Binds abstract fun bindFinance(impl: FinanceRepositoryImpl): FinanceRepository
    @Binds abstract fun bindHouse(impl: app.duo.home.data.repository.HouseRepositoryImpl): app.duo.home.domain.repository.HouseRepository
    @Binds abstract fun bindDocuments(impl: app.duo.home.data.repository.DocumentsRepositoryImpl): app.duo.home.domain.repository.DocumentsRepository
}
