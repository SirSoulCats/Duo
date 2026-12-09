package app.duo.home.core.di

import android.content.Context
import app.duo.home.data.firebase.FirebaseProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Firebase подключается лениво (см. [FirebaseProvider]): приложение не падает,
 * если `google-services.json` ещё не добавлен — удобно для первого запуска и CI.
 */
@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseProvider(
        @ApplicationContext context: Context
    ): FirebaseProvider = FirebaseProvider(context)
}
