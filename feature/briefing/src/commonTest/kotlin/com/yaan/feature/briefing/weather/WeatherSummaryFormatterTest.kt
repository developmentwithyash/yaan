package com.yaan.feature.briefing.weather

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeatherSummaryFormatterTest {

    @Test
    fun `formats metric and imperial summaries with precipitation warnings and temperature deltas`() {
        val formatter = WeatherSummaryFormatter()

        val rainy = WeatherSnapshot(
            location = "Bengaluru",
            tempCelsius = 22.0,
            previousTempCelsius = 26.0,
            condition = "Heavy Showers",
            precipitationChancePercent = 85,
            windKmh = 18.0
        )

        val metricMd = formatter.formatCompactMarkdown(rainy, TemperatureUnit.METRIC)
        assertTrue(metricMd.contains("Bengaluru"))
        assertTrue(metricMd.contains("22°C"))
        assertTrue(metricMd.contains("-4°C"))
        assertTrue(metricMd.contains("85%"))
        assertTrue(metricMd.contains("warning", ignoreCase = true) || metricMd.contains("advisory", ignoreCase = true))

        val imperialMd = formatter.formatCompactMarkdown(rainy, TemperatureUnit.IMPERIAL)
        assertTrue(imperialMd.contains("72°F") || imperialMd.contains("71°F"))

        val clearHot = WeatherSnapshot(
            location = "Austin",
            tempCelsius = Double.NaN,
            previousTempCelsius = null,
            condition = "",
            precipitationChancePercent = 140
        )
        val safeMd = formatter.formatCompactMarkdown(clearHot, TemperatureUnit.METRIC)
        assertFalse(safeMd.contains("NaN"))
        assertTrue(safeMd.contains("100%"))
    }
}
