package dev.pavlov.foldlidshim

import android.app.Application
import org.lsposed.hiddenapibypass.HiddenApiBypass

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            HiddenApiBypass.addHiddenApiExemptions("L")
        } catch (_: Exception) {
        }
        Timeline.init(this)
        // Shows in the journal when the process was restarted and what came up after it.
        Timeline.event("process start pid=${android.os.Process.myPid()}")
    }
}
