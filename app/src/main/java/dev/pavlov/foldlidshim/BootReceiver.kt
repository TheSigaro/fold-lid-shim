package dev.pavlov.foldlidshim

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // A package update kills the running service; both broadcasts may start a foreground service.
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val enabled = Prefs.isEnabled(context)
        Timeline.event("boot receiver action=${intent.action?.substringAfterLast('.')} enabled=$enabled")
        if (!enabled) return
        try {
            context.startForegroundService(Intent(context, FoldService::class.java))
        } catch (e: Exception) {
            // Without this record a refused start looks the same as a switched-off service.
            Log.e(Config.TAG, "BootReceiver: service start failed", e)
            Timeline.event("boot receiver start failed: ${e.javaClass.simpleName}: ${e.message}")
            ShimState.lastCallbackResult = "Служба не запустилась после загрузки: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}
