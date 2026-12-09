package com.sirsoulcats.duo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.sirsoulcats.duo.data.work.FamilySyncScheduler
import com.sirsoulcats.duo.presentation.app.DuoApp
import com.sirsoulcats.duo.presentation.theme.DuoTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var familySyncScheduler: FamilySyncScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        familySyncScheduler.schedulePeriodicTokenSync()
        setContent {
            DuoTheme {
                DuoApp()
            }
        }
    }
}
