package com.example.booxlockscreen.data

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class CurrentWeather(
    val temperatureC: Double,
    val feelsLikeC: Double?,
    val condition: String,
    val isDay: Boolean,
    val fetchedAt: Long,
)

enum class WeatherSource { FRESH, CACHED, NONE }

object Weather {
    const val STALE_AFTER_MS = 7_200_000L

    fun url(latitude: Double, longitude: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
            "&current=temperature_2m,apparent_temperature,weather_code,is_day&timezone=auto"

    fun parse(body: String, fetchedAt: Long): CurrentWeather = try {
        val current = JSONObject(body).getJSONObject("current")
        val temperature = current.getDouble("temperature_2m")
        if (!temperature.isFinite()) throw IOException("invalid weather body")
        val wmoCode = current.optInt("weather_code")
        val isDay = current.optInt("is_day") == 1
        CurrentWeather(
            temperatureC = temperature,
            feelsLikeC = current.optDouble("apparent_temperature").takeIf { it.isFinite() },
            condition = condition(wmoCode, isDay),
            isDay = isDay,
            fetchedAt = fetchedAt,
        )
    } catch (e: JSONException) {
        throw IOException("invalid weather body", e)
    }

    fun needsFetch(cachedAt: Long?, now: Long, wifiActive: Boolean): Boolean =
        wifiActive && (cachedAt == null || now - cachedAt >= STALE_AFTER_MS)

    fun condition(wmoCode: Int, isDay: Boolean): String = when (wmoCode) {
        0 -> if (isDay) "Clear Sky" else "Clear Night"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "WMO $wmoCode"
    }
}

class WeatherClient(private val urlFor: (Double, Double) -> String = Weather::url) {
    fun fetch(latitude: Double, longitude: Double): CurrentWeather {
        val connection = URL(urlFor(latitude, longitude)).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        try {
            val code = connection.responseCode
            if (code != 200) throw IOException("unexpected response code $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return Weather.parse(body, System.currentTimeMillis())
        } finally {
            connection.disconnect()
        }
    }
}

class WeatherCache(context: Context) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)

    fun get(): CurrentWeather? {
        val temperature = prefs.getString("temperature_c", null)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: return null
        val condition = prefs.getString("condition", null) ?: return null
        val fetchedAt = prefs.getLong("fetched_at", -1L).takeIf { it >= 0L } ?: return null
        val feelsLike = prefs.getString("feels_like_c", null)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
        val isDay = prefs.getBoolean("is_day", true)
        return CurrentWeather(
            temperatureC = temperature,
            feelsLikeC = feelsLike,
            condition = condition,
            isDay = isDay,
            fetchedAt = fetchedAt,
        )
    }

    fun put(weather: CurrentWeather) {
        val editor = prefs.edit()
            .putString("temperature_c", weather.temperatureC.toString())
            .putString("condition", weather.condition)
            .putBoolean("is_day", weather.isDay)
            .putLong("fetched_at", weather.fetchedAt)
        if (weather.feelsLikeC != null) {
            editor.putString("feels_like_c", weather.feelsLikeC.toString())
        } else {
            editor.remove("feels_like_c")
        }
        editor.apply()
    }

    fun clear() {
        prefs.edit()
            .remove("temperature_c")
            .remove("feels_like_c")
            .remove("condition")
            .remove("is_day")
            .remove("fetched_at")
            .apply()
    }
}
