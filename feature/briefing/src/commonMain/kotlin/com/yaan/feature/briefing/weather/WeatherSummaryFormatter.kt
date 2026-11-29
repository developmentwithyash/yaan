package com.yaan.feature.briefing.weather

import kotlin.math.roundToInt

enum class TemperatureUnit {
    METRIC,
    IMPERIAL,
}

data class WeatherSnapshot(
    val location: String,
    val tempCelsius: Double,
    val previousTempCelsius: Double? = null,
    val condition: String,
    val precipitationChancePercent: Int,
    val windKmh: Double? = null,
)

/**
 * Formats meteorological data into concise Markdown briefing summary bullets (#120).
 */
class WeatherSummaryFormatter {

    fun formatCompactMarkdown(
        snapshot: WeatherSnapshot,
        unit: TemperatureUnit = TemperatureUnit.METRIC,
    ): String {
        val locationLabel = snapshot.location.trim().ifEmpty { "Local Area" }
        val conditionLabel = snapshot.condition.trim().ifEmpty { "Conditions unavailable" }
        val precipClamped = snapshot.precipitationChancePercent.coerceIn(0, 100)

        val tempText = if (snapshot.tempCelsius.isFinite()) {
            val converted = convertTemperature(snapshot.tempCelsius, unit)
            "${converted.roundToInt()}${unitSymbol(unit)}"
        } else {
            "--${unitSymbol(unit)}"
        }

        val deltaText = snapshot.previousTempCelsius
            ?.takeIf { it.isFinite() && snapshot.tempCelsius.isFinite() }
            ?.let { prev ->
                val currentConverted = convertTemperature(snapshot.tempCelsius, unit).roundToInt()
                val prevConverted = convertTemperature(prev, unit).roundToInt()
                val diff = currentConverted - prevConverted
                val sign = if (diff > 0) "+" else ""
                " ($sign$diff${unitSymbol(unit)} vs yesterday)"
            }
            .orEmpty()

        val precipAdvisory = if (precipClamped >= 50) {
            " | Precipitation warning: $precipClamped% rain chance — pack umbrella"
        } else {
            " | Precip: $precipClamped%"
        }

        val windText = snapshot.windKmh
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { kmh ->
                if (unit == TemperatureUnit.IMPERIAL) {
                    " | Wind ${(kmh * 0.621371).roundToInt()} mph"
                } else {
                    " | Wind ${kmh.roundToInt()} km/h"
                }
            }
            .orEmpty()

        return "- **Weather ($locationLabel):** $tempText$deltaText, $conditionLabel$precipAdvisory$windText"
    }

    private fun convertTemperature(celsius: Double, unit: TemperatureUnit): Double =
        when (unit) {
            TemperatureUnit.METRIC -> celsius
            TemperatureUnit.IMPERIAL -> (celsius * 9.0 / 5.0) + 32.0
        }

    private fun unitSymbol(unit: TemperatureUnit): String =
        when (unit) {
            TemperatureUnit.METRIC -> "°C"
            TemperatureUnit.IMPERIAL -> "°F"
        }
}
