package com.example.booxlockscreen.refresh

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RenderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            DashboardGenerator(applicationContext).generate(Trigger.WORKER, fetchWeather = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(DashboardGenerator.TAG, "worker render failed", e)
        }
        Result.success()
    }
}
