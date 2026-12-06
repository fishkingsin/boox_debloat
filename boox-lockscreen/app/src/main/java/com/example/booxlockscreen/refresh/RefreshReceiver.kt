package com.example.booxlockscreen.refresh

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread

class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REFRESH) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        thread(name = "boox-lock-refresh") {
            try {
                val generator = DashboardGenerator(appContext)
                generator.generate(Trigger.BROADCAST)
                generator.enqueueWeatherIfStale()
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "broadcast refresh failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.booxlockscreen.action.REFRESH"
    }
}
