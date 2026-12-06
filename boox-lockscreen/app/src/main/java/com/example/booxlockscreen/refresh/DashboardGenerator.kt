package com.example.booxlockscreen.refresh

import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.booxlockscreen.data.Battery
import com.example.booxlockscreen.data.KoreaderProgress
import com.example.booxlockscreen.data.NeoReaderProgress
import com.example.booxlockscreen.data.ReaderSource
import com.example.booxlockscreen.data.ReadingProgress
import com.example.booxlockscreen.data.ReadingProgressResolver
import com.example.booxlockscreen.data.RegionPresets
import com.example.booxlockscreen.data.Weather
import com.example.booxlockscreen.data.WeatherCache
import com.example.booxlockscreen.data.WeatherClient
import com.example.booxlockscreen.data.WeatherSource
import com.example.booxlockscreen.render.CardHeaderMode
import com.example.booxlockscreen.render.CardOrientation
import com.example.booxlockscreen.render.CardTheme
import com.example.booxlockscreen.render.DashboardData
import com.example.booxlockscreen.render.DashboardRenderer
import com.example.booxlockscreen.render.ScreensaverFile
import java.io.File
import java.io.IOException

enum class Trigger { MANUAL, BROADCAST, TILE, WORKER }

data class GenerateResult(
    val renderedAt: Long,
    val weatherSource: WeatherSource,
    val bookTitle: String?,
    val file: File,
    val durationMs: Long,
)

class DashboardGenerator(context: Context) {
    private val appContext = context.applicationContext

    fun generate(trigger: Trigger, fetchWeather: Boolean = false): GenerateResult {
        val startedAt = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            throw IllegalStateException("All-files access is required")
        }

        val prefs = appContext.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        val readerSource = ReaderSource.fromPref(prefs.getString(KEY_READER_SOURCE, null))
        val theme = CardTheme.fromBlackMode(prefs.getBoolean(KEY_BLACK_MODE, false))
        val headerMode = CardHeaderMode.fromReserveClockSpace(prefs.getBoolean(KEY_BOOX_CLOCK_SPACE, true))
        val orientation = currentOrientation()
        val reading = resolveReading(readerSource)
        val (latitude, longitude) = coordinates(prefs)
        val locationLabel = if (prefs.contains(KEY_LOCATION_LABEL)) {
            prefs.getString(KEY_LOCATION_LABEL, null)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            RegionPresets.findMatching(latitude, longitude)?.label
        }

        val cache = WeatherCache(appContext)
        var weather = cache.get()
        var weatherSource = if (weather != null) WeatherSource.CACHED else WeatherSource.NONE

        if (fetchWeather && isWifiActive()) {
            try {
                val fresh = WeatherClient().fetch(latitude, longitude)
                cache.put(fresh)
                weather = fresh
                weatherSource = WeatherSource.FRESH
            } catch (e: IOException) {
                Log.w(TAG, "weather fetch failed", e)
            }
        }

        val renderedAt = System.currentTimeMillis()
        val data = DashboardData(renderedAt, weather, reading, Battery.read(appContext), locationLabel)
        val bitmap = DashboardRenderer.render(data, orientation, theme, headerMode)
        val file = try {
            ScreensaverFile.write(bitmap)
        } finally {
            bitmap.recycle()
        }

        val durationMs = SystemClock.elapsedRealtime() - startedAt
        Log.i(
            TAG,
            "rendered via ${trigger.name.lowercase()} reader=${readerSource.prefValue} orientation=${orientation.name.lowercase()} theme=${theme.name.lowercase()} clockSpace=${headerMode == CardHeaderMode.BOOX_CLOCK_SPACE} weather=${weatherSource.name.lowercase()} book=${reading?.title ?: "none"} in $durationMs ms",
        )
        return GenerateResult(
            renderedAt = renderedAt,
            weatherSource = weatherSource,
            bookTitle = reading?.title,
            file = file,
            durationMs = durationMs,
        )
    }

    fun enqueueWeatherIfStale() {
        val cachedAt = WeatherCache(appContext).get()?.fetchedAt
        val now = System.currentTimeMillis()
        if (!Weather.needsFetch(cachedAt, now, isWifiActive())) return
        val request = OneTimeWorkRequestBuilder<RenderWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WEATHER,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun resolveReading(source: ReaderSource): ReadingProgress? = when (source) {
        ReaderSource.NEOREADER -> NeoReaderProgress.resolve(appContext)
        ReaderSource.KOREADER -> KoreaderProgress.resolve(Environment.getExternalStorageDirectory())
        ReaderSource.AUTO -> ReadingProgressResolver.select(
            ReaderSource.AUTO,
            NeoReaderProgress.resolve(appContext),
            KoreaderProgress.resolve(Environment.getExternalStorageDirectory()),
        )
    }

    private fun currentOrientation(): CardOrientation {
        val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            ?: Settings.System.getInt(appContext.contentResolver, Settings.System.USER_ROTATION, Surface.ROTATION_0)
        return CardOrientation.fromSurfaceRotation(rotation)
    }

    private fun isWifiActive(): Boolean {
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun coordinates(prefs: SharedPreferences): Pair<Double, Double> {
        val latitude = prefs.getString(KEY_LATITUDE, null)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: DEFAULT_LATITUDE
        val longitude = prefs.getString(KEY_LONGITUDE, null)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: DEFAULT_LONGITUDE
        return latitude to longitude
    }

    companion object {
        const val UNIQUE_WEATHER = "boox-lockscreen-weather"
        const val UNIQUE_PERIODIC = "boox-lockscreen-periodic"
        const val TAG = "BooxLock"

        const val SETTINGS_PREFS = "settings"
        const val KEY_LATITUDE = "latitude"
        const val KEY_LONGITUDE = "longitude"
        const val KEY_LOCATION_LABEL = "location_label"
        const val KEY_READER_SOURCE = "reader_source"
        const val KEY_BLACK_MODE = "black_mode"
        const val KEY_BOOX_CLOCK_SPACE = "boox_clock_space"
        private const val DEFAULT_LATITUDE = 22.4445
        private const val DEFAULT_LONGITUDE = 114.0222
    }
}
