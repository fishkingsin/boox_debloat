package com.example.booxlockscreen.render

import com.example.booxlockscreen.data.BatteryState
import com.example.booxlockscreen.data.CurrentWeather
import com.example.booxlockscreen.data.ReadingProgress
import com.example.booxlockscreen.data.WeatherSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class CardTextTest {

    private val weather = CurrentWeather(temperatureC = 19.6, feelsLikeC = 19.1, condition = "Overcast", isDay = false, fetchedAt = 0L)
    private val instant = ZonedDateTime.parse("2026-12-06T09:05:00Z").toInstant().toEpochMilli()

    @Test fun dateHeaderAndTimeFormatInTheGivenLocaleAndZone() {
        assertEquals("Sunday, December 6, 2026", CardText.dateHeader(instant, Locale.US, ZoneId.of("UTC")))
        assertEquals("09:05", CardText.time(instant, ZoneId.of("UTC")))
    }

    @Test fun weatherHeadingAppendsLocationLabelWhenPresent() {
        assertEquals("WEATHER", CardText.weatherHeading(null))
        assertEquals("WEATHER", CardText.weatherHeading(""))
        assertEquals("WEATHER", CardText.weatherHeading("   "))
        assertEquals("WEATHER  •  Tokyo, Japan", CardText.weatherHeading("Tokyo, Japan"))
        assertEquals("WEATHER  •  Hong Kong (Yuen Long)", CardText.weatherHeading("  Hong Kong (Yuen Long)  "))
    }

    @Test fun weatherSummaryRoundsAndJoinsWithTheBullet() {
        assertEquals("20°C  •  Overcast", CardText.weatherSummary(weather))
    }

    @Test fun weatherDetailMarksCachedWeatherOlderThanTwoHours() {
        assertEquals("Feels 19°C", CardText.weatherDetail(weather, renderedAt = 7_199_999L))
        assertEquals("Feels 19°C  •  3 h old", CardText.weatherDetail(weather, renderedAt = 3L * 3_600_000L))
        val bare = weather.copy(feelsLikeC = null)
        assertEquals("3 h old", CardText.weatherDetail(bare, renderedAt = 3L * 3_600_000L))
        assertNull(CardText.weatherDetail(bare, renderedAt = 0L))
    }

    @Test fun progressAndPageLabelsHandleUnknownValues() {
        assertEquals("80% read", CardText.progressLabel(ReadingProgress("t", 80, 318)))
        assertEquals("No progress recorded yet", CardText.progressLabel(ReadingProgress("t", null, 318)))
        assertEquals("254 / 318 pages", CardText.pageLabel(ReadingProgress("t", 80, 318)))
        assertEquals("200 / 200 pages", CardText.pageLabel(ReadingProgress("t", 100, 200)))
        assertNull(CardText.pageLabel(ReadingProgress("t", null, 200)))
        assertNull(CardText.pageLabel(ReadingProgress("t", 50, null)))
    }

    @Test fun batteryLabelHandlesUnknownCapacityAndCharging() {
        assertEquals("Battery 84%", CardText.batteryLabel(BatteryState(84, charging = false)))
        assertEquals("Battery 84%, charging", CardText.batteryLabel(BatteryState(84, charging = true)))
        assertEquals("Battery unknown", CardText.batteryLabel(BatteryState(null, charging = false)))
    }

    @Test fun statusTextNamesWeatherSourceAndBook() {
        assertEquals(
            "Updated 09:05  •  Weather fresh  •  Reading 塵埃記",
            CardText.statusText(instant, WeatherSource.FRESH, "塵埃記", Locale.US, ZoneId.of("UTC")),
        )
        assertEquals(
            "Updated 09:05  •  Weather cached  •  Reading 塵埃記",
            CardText.statusText(instant, WeatherSource.CACHED, "塵埃記", Locale.US, ZoneId.of("UTC")),
        )
        assertEquals(
            "Updated 09:05  •  Weather offline  •  No book found",
            CardText.statusText(instant, WeatherSource.NONE, null, Locale.US, ZoneId.of("UTC")),
        )
    }
}
