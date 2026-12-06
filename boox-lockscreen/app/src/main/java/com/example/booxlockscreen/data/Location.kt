package com.example.booxlockscreen.data

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

data class RegionPreset(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
)

object RegionPresets {
    private const val MATCH_TOLERANCE = 0.001

    val all: List<RegionPreset> = listOf(
        RegionPreset("hk_yuen_long", "Hong Kong (Yuen Long)", 22.4445, 114.0222),
        RegionPreset("hk_central", "Hong Kong (Central)", 22.2819, 114.1583),
        RegionPreset("macau", "Macau", 22.1987, 113.5439),
        RegionPreset("taipei", "Taipei, Taiwan", 25.0330, 121.5654),
        RegionPreset("tokyo", "Tokyo, Japan", 35.6762, 139.6503),
        RegionPreset("osaka", "Osaka, Japan", 34.6937, 135.5023),
        RegionPreset("seoul", "Seoul, South Korea", 37.5665, 126.9780),
        RegionPreset("singapore", "Singapore", 1.3521, 103.8198),
        RegionPreset("shenzhen", "Shenzhen, China", 22.5431, 114.0579),
        RegionPreset("shanghai", "Shanghai, China", 31.2304, 121.4737),
        RegionPreset("beijing", "Beijing, China", 39.9042, 116.4074),
        RegionPreset("london", "London, UK", 51.5072, -0.1276),
        RegionPreset("new_york", "New York, US", 40.7128, -74.0060),
        RegionPreset("san_francisco", "San Francisco, US", 37.7749, -122.4194),
        RegionPreset("sydney", "Sydney, Australia", -33.8688, 151.2093),
    )

    fun findMatching(latitude: Double, longitude: Double): RegionPreset? =
        all.firstOrNull { preset ->
            abs(preset.latitude - latitude) <= MATCH_TOLERANCE &&
                abs(preset.longitude - longitude) <= MATCH_TOLERANCE
        }
}

data class NetworkLocation(
    val label: String,
    val latitude: Double,
    val longitude: Double,
)

object NetworkLocationParser {
    private const val FALLBACK_LABEL = "Detected location"

    fun parseIpWhoIs(body: String): NetworkLocation = try {
        val json = JSONObject(body)
        if (!json.optBoolean("success", true)) {
            throw IOException("ipwho.is lookup failed")
        }
        val latitude = json.coordinate("latitude", -90.0, 90.0)
        val longitude = json.coordinate("longitude", -180.0, 180.0)
        NetworkLocation(
            label = buildLabel(
                city = json.stringOrNull("city"),
                region = json.stringOrNull("region"),
                country = json.stringOrNull("country"),
            ),
            latitude = latitude,
            longitude = longitude,
        )
    } catch (e: JSONException) {
        throw IOException("invalid ipwho.is response", e)
    }

    fun parseGeoJs(body: String): NetworkLocation = try {
        val json = JSONObject(body)
        val latitude = json.coordinate("latitude", -90.0, 90.0)
        val longitude = json.coordinate("longitude", -180.0, 180.0)
        NetworkLocation(
            label = buildLabel(
                city = json.stringOrNull("city"),
                region = json.stringOrNull("region"),
                country = json.stringOrNull("country"),
            ),
            latitude = latitude,
            longitude = longitude,
        )
    } catch (e: JSONException) {
        throw IOException("invalid geojs response", e)
    }

    private fun buildLabel(city: String?, region: String?, country: String?): String {
        val locality = city ?: region
        return when {
            locality != null && country != null && !locality.equals(country, ignoreCase = true) ->
                "$locality, $country"
            locality != null -> locality
            country != null -> country
            else -> FALLBACK_LABEL
        }
    }

    private fun JSONObject.stringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

    private fun JSONObject.coordinate(key: String, min: Double, max: Double): Double {
        if (isNull(key)) throw IOException("missing $key")
        val value = when (val raw = opt(key)) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull() ?: throw IOException("invalid $key")
            else -> throw IOException("invalid $key")
        }
        if (!value.isFinite() || value < min || value > max) {
            throw IOException("$key out of range")
        }
        return value
    }
}

class NetworkLocationClient(
    private val primaryUrl: String = PRIMARY_URL,
    private val fallbackUrl: String = FALLBACK_URL,
) {
    fun detect(): NetworkLocation = try {
        NetworkLocationParser.parseIpWhoIs(fetch(primaryUrl))
    } catch (_: IOException) {
        NetworkLocationParser.parseGeoJs(fetch(fallbackUrl))
    }

    private fun fetch(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            val code = connection.responseCode
            if (code != 200) throw IOException("unexpected response code $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val PRIMARY_URL = "https://ipwho.is/?fields=success,city,region,country,latitude,longitude"
        const val FALLBACK_URL = "https://get.geojs.io/v1/ip/geo.json"
        private const val TIMEOUT_MS = 8_000
    }
}
