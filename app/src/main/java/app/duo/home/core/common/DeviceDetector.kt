package app.duo.home.core.common

import android.os.Build

object DeviceDetector {
    fun isNothingPhone(): Boolean =
        Build.MANUFACTURER.equals("Nothing", ignoreCase = true)

    fun deviceLabel(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}".trim()
}
