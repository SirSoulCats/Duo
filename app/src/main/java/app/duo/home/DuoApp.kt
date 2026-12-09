package app.duo.home

import android.app.Application
import app.duo.home.core.notifications.DuoNotificationChannels
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DuoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DuoNotificationChannels.ensureCreated(this)
    }
}
