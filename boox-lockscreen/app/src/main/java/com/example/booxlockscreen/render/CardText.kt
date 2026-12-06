package com.example.booxlockscreen.render

import com.example.booxlockscreen.data.BatteryState
import com.example.booxlockscreen.data.CurrentWeather
import com.example.booxlockscreen.data.ReadingProgress
import com.example.booxlockscreen.data.Weather
import com.example.booxlockscreen.data.WeatherSource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

data class DashboardData(
    val renderedAt: Long,
    val weather: CurrentWeather?,
    val reading: ReadingProgress?,
    val battery: BatteryState,
    val locationLabel: String? = null,
)

object CardText {
    fun weatherHeading(locationLabel: String?): String {
        val trimmed = locationLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return "WEATHER"
        return "WEATHER  •  $trimmed"
    }

    fun dateHeader(renderedAt: Long, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochMilli(renderedAt))

    fun time(renderedAt: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofPattern("HH:mm")
            .withZone(zone)
            .format(Instant.ofEpochMilli(renderedAt))

    fun weatherSummary(weather: CurrentWeather): String =
        "${weather.temperatureC.roundToInt()}°C  •  ${weather.condition}"

    fun weatherDetail(weather: CurrentWeather, renderedAt: Long): String? {
        val parts = mutableListOf<String>()
        weather.feelsLikeC?.let { parts += "Feels ${it.roundToInt()}°C" }
        val age = renderedAt - weather.fetchedAt
        if (age >= Weather.STALE_AFTER_MS) parts += "${age / 3_600_000L} h old"
        return if (parts.isEmpty()) null else parts.joinToString("  •  ")
    }

    fun progressLabel(reading: ReadingProgress): String =
        reading.percent?.let { "$it% read" } ?: "No progress recorded yet"

    fun pageLabel(reading: ReadingProgress): String? {
        val percent = reading.percent ?: return null
        val totalPages = reading.totalPages ?: return null
        val current = (percent / 100.0 * totalPages).roundToInt()
        return "$current / $totalPages pages"
    }

    fun batteryLabel(battery: BatteryState): String = when {
        battery.percent == null -> "Battery unknown"
        battery.charging -> "Battery ${battery.percent}%, charging"
        else -> "Battery ${battery.percent}%"
    }

    fun statusText(
        renderedAt: Long,
        weatherSource: WeatherSource,
        bookTitle: String?,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val updated = DateTimeFormatter.ofPattern("HH:mm", locale)
            .withZone(zone)
            .format(Instant.ofEpochMilli(renderedAt))
        val weather = when (weatherSource) {
            WeatherSource.FRESH -> "Weather fresh"
            WeatherSource.CACHED -> "Weather cached"
            WeatherSource.NONE -> "Weather offline"
        }
        val book = bookTitle?.takeIf { it.isNotBlank() }?.let { "Reading $it" } ?: "No book found"
        return listOf("Updated $updated", weather, book).joinToString("  •  ")
    }
}
