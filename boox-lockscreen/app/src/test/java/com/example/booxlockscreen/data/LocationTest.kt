package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class LocationTest {

    @Test fun findMatchingReturnsPresetForExactAndWithinToleranceCoordinates() {
        assertEquals(15, RegionPresets.all.size)
        val exact = RegionPresets.findMatching(22.4445, 114.0222)
        assertEquals("hk_yuen_long", exact?.id)
        assertEquals("Hong Kong (Yuen Long)", exact?.label)

        val withinTolerance = RegionPresets.findMatching(22.4454, 114.0213)
        assertEquals("hk_yuen_long", withinTolerance?.id)

        assertNull(RegionPresets.findMatching(22.4460, 114.0222))
        assertNull(RegionPresets.findMatching(0.0, 0.0))
    }

    @Test fun parseIpWhoIsReadsCityAndCountryAndDeduplicatesMatchingNames() {
        val tokyo = NetworkLocationParser.parseIpWhoIs(
            """{"success":true,"city":"Tokyo","region":"Tokyo","country":"Japan","latitude":35.6762,"longitude":139.6503}""",
        )
        assertEquals(NetworkLocation("Tokyo, Japan", 35.6762, 139.6503), tokyo)

        val singapore = NetworkLocationParser.parseIpWhoIs(
            """{"success":true,"city":"Singapore","region":"Central Singapore","country":"Singapore","latitude":1.3521,"longitude":103.8198}""",
        )
        assertEquals(NetworkLocation("Singapore", 1.3521, 103.8198), singapore)
    }

    @Test fun parseIpWhoIsFallsBackToRegionOrDefaultLabelWhenCityIsBlank() {
        val regionOnly = NetworkLocationParser.parseIpWhoIs(
            """{"success":true,"city":"  ","region":"Queensland","country":"Australia","latitude":-27.47,"longitude":153.02}""",
        )
        assertEquals(NetworkLocation("Queensland, Australia", -27.47, 153.02), regionOnly)

        val allBlank = NetworkLocationParser.parseIpWhoIs(
            """{"success":true,"city":"","region":null,"country":"","latitude":22.3,"longitude":114.2}""",
        )
        assertEquals(NetworkLocation("Detected location", 22.3, 114.2), allBlank)
    }

    @Test fun parseIpWhoIsRejectsFailureAndInvalidCoordinates() {
        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseIpWhoIs(
                """{"success":false,"message":"reserved range","latitude":22.3,"longitude":114.2}""",
            )
        }
        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseIpWhoIs(
                """{"success":true,"city":"Nowhere","country":"X","latitude":91.0,"longitude":0.0}""",
            )
        }
        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseIpWhoIs(
                """{"success":true,"city":"Nowhere","country":"X","latitude":0.0,"longitude":-181.0}""",
            )
        }
        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseIpWhoIs("not json")
        }
    }

    @Test fun parseGeoJsReadsStringCoordinatesDeduplicatesLabelAndRejectsInvalidBodies() {
        val thimphu = NetworkLocationParser.parseGeoJs(
            """{"city":"Thimphu","region":"Thimphu","country":"Bhutan","latitude":"27.47","longitude":"89.6431"}""",
        )
        assertEquals(NetworkLocation("Thimphu, Bhutan", 27.47, 89.6431), thimphu)

        val singapore = NetworkLocationParser.parseGeoJs(
            """{"city":"Singapore","region":"Singapore","country":"Singapore","latitude":1.3521,"longitude":103.8198}""",
        )
        assertEquals(NetworkLocation("Singapore", 1.3521, 103.8198), singapore)

        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseGeoJs("""{"city":"Broken","latitude":"nope","longitude":"10.0"}""")
        }
        assertThrows(IOException::class.java) {
            NetworkLocationParser.parseGeoJs("not json")
        }
    }

    private class OneShotServer(private val statusLine: String, private val body: String) : AutoCloseable {
        private val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val url: String get() = "http://127.0.0.1:${socket.localPort}/"

        init {
            thread(start = true, isDaemon = true) {
                try {
                    socket.accept().use { client ->
                        val reader = client.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        val bytes = body.toByteArray()
                        client.getOutputStream().apply {
                            write("$statusLine\r\nConnection: close\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                            write(bytes)
                            flush()
                        }
                    }
                } catch (_: IOException) {
                }
            }
        }

        override fun close() = socket.close()
    }

    @Test fun detectUsesPrimaryWhenItSucceeds() {
        OneShotServer(
            "HTTP/1.1 200 OK",
            """{"success":true,"city":"Tokyo","country":"Japan","latitude":35.6762,"longitude":139.6503}""",
        ).use { primary ->
            OneShotServer("HTTP/1.1 503 Unavailable", "").use { fallback ->
                val result = NetworkLocationClient(primary.url, fallback.url).detect()
                assertEquals(NetworkLocation("Tokyo, Japan", 35.6762, 139.6503), result)
            }
        }
    }

    @Test fun detectFallsBackToSecondaryWhenPrimaryFails() {
        OneShotServer("HTTP/1.1 503 Unavailable", "").use { primary ->
            OneShotServer(
                "HTTP/1.1 200 OK",
                """{"city":"Seoul","country":"South Korea","latitude":"37.5665","longitude":"126.9780"}""",
            ).use { fallback ->
                val result = NetworkLocationClient(primary.url, fallback.url).detect()
                assertEquals(NetworkLocation("Seoul, South Korea", 37.5665, 126.9780), result)
            }
        }
    }

    @Test fun detectThrowsWhenBothEndpointsFail() {
        OneShotServer("HTTP/1.1 503 Unavailable", "").use { primary ->
            OneShotServer("HTTP/1.1 500 Internal Server Error", "").use { fallback ->
                assertThrows(IOException::class.java) {
                    NetworkLocationClient(primary.url, fallback.url).detect()
                }
            }
        }
    }
}
