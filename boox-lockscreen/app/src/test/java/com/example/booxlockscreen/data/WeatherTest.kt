package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class WeatherTest {

    private val body = """
        {"latitude":22.5,"longitude":114.0,"timezone":"Asia/Hong_Kong",
         "current_units":{"temperature_2m":"°C"},
         "current":{"time":"2026-12-06T00:15","interval":900,"temperature_2m":19.6,
                    "apparent_temperature":19.1,"weather_code":3,"is_day":0}}
    """.trimIndent()

    @Test fun parseReadsTheOpenMeteoCurrentBlock() {
        val weather = Weather.parse(body, 1_000L)
        assertEquals(19.6, weather.temperatureC, 0.0)
        assertEquals(19.1, weather.feelsLikeC!!, 0.0)
        assertEquals("Overcast", weather.condition)
        assertFalse(weather.isDay)
        assertEquals(1_000L, weather.fetchedAt)
    }

    @Test fun parseDropsFeelsLikeWhenItIsNull() {
        val weather = Weather.parse(body.replace("\"apparent_temperature\":19.1", "\"apparent_temperature\":null"), 0L)
        assertNull(weather.feelsLikeC)
        assertEquals(19.6, weather.temperatureC, 0.0)
    }

    @Test fun parseThrowsWhenCurrentIsMissing() {
        assertThrows(IOException::class.java) { Weather.parse("""{"error":true}""", 0L) }
    }

    @Test fun needsFetchRequiresWifiAndAStaleOrAbsentCache() {
        val now = 10_000_000L
        val stale = now - 7_200_000L
        assertTrue(Weather.needsFetch(null, now, wifiActive = true))
        assertFalse(Weather.needsFetch(now - 7_199_999L, now, wifiActive = true))
        assertTrue(Weather.needsFetch(stale, now, wifiActive = true))
        assertFalse(Weather.needsFetch(stale, now, wifiActive = false))
    }

    @Test fun conditionMapsWmoCodesByDayAndNight() {
        assertEquals("Clear Sky", Weather.condition(0, isDay = true))
        assertEquals("Clear Night", Weather.condition(0, isDay = false))
        assertEquals("Thunderstorm", Weather.condition(95, isDay = true))
        assertEquals("WMO 123", Weather.condition(123, isDay = true))
    }

    @Test fun urlContainsCoordinatesAndCurrentFields() {
        val url = Weather.url(22.4445, 114.0222)
        assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?"))
        assertTrue(url.contains("latitude=22.4445&longitude=114.0222"))
        assertTrue(url.contains("current=temperature_2m,apparent_temperature,weather_code,is_day"))
    }

    private class OneShotServer(statusLine: String, private val bodyFor: (String) -> String) : AutoCloseable {
        private val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port: Int get() = socket.localPort

        init {
            thread(start = true, isDaemon = true) {
                socket.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    val requestLine = reader.readLine().orEmpty()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val body = bodyFor(requestLine).toByteArray()
                    client.getOutputStream().apply {
                        write("$statusLine\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray())
                        write(body)
                        flush()
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    @Test fun fetchSendsTheCoordinatesAndReturnsTheParsedBlock() {
        OneShotServer("HTTP/1.1 200 OK") { request ->
            if (request.contains("/v1/forecast?latitude=1.0&longitude=2.0 ")) body else "{}"
        }.use { server ->
            val weather = WeatherClient { lat, lon ->
                "http://127.0.0.1:${server.port}/v1/forecast?latitude=$lat&longitude=$lon"
            }.fetch(1.0, 2.0)
            assertEquals(19.6, weather.temperatureC, 0.0)
            assertEquals("Overcast", weather.condition)
        }
    }

    @Test fun fetchThrowsOnANon200Response() {
        OneShotServer("HTTP/1.1 503 Unavailable") { "" }.use { server ->
            val client = WeatherClient { lat, lon ->
                "http://127.0.0.1:${server.port}/v1/forecast?latitude=$lat&longitude=$lon"
            }
            assertThrows(IOException::class.java) { client.fetch(1.0, 2.0) }
        }
    }
}
