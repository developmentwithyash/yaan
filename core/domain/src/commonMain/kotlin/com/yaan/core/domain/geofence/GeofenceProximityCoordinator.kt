package com.yaan.core.domain.geofence

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class LocationTrigger(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
) {
    init {
        require(id.isNotBlank()) { "LocationTrigger id must not be blank" }
        require(latitude.isFinite() && latitude in -90.0..90.0) { "latitude ($latitude) must be in -90..90" }
        require(longitude.isFinite() && longitude in -180.0..180.0) { "longitude ($longitude) must be in -180..180" }
        require(radiusMeters.isFinite() && radiusMeters > 0.0) { "radiusMeters ($radiusMeters) must be > 0" }
    }
}

enum class GeofenceEventType {
    ENTER,
    EXIT,
}

data class GeofenceTriggerEvent(
    val triggerId: String,
    val eventType: GeofenceEventType,
    val distanceMeters: Double,
)

/**
 * Multiplatform geofence proximity evaluator using exact Haversine surface distance (Issue #130).
 */
class GeofenceProximityCoordinator {

    private val triggers = linkedMapOf<String, LocationTrigger>()
    private val insideState = mutableMapOf<String, Boolean>()

    fun register(trigger: LocationTrigger) {
        triggers[trigger.id] = trigger
        insideState.putIfAbsent(trigger.id, false)
    }

    fun unregister(triggerId: String) {
        triggers.remove(triggerId)
        insideState.remove(triggerId)
    }

    fun evaluateLocation(latitude: Double, longitude: Double): List<GeofenceTriggerEvent> {
        require(latitude.isFinite() && latitude in -90.0..90.0) { "latitude ($latitude) must be in -90..90" }
        require(longitude.isFinite() && longitude in -180.0..180.0) { "longitude ($longitude) must be in -180..180" }

        val emitted = mutableListOf<GeofenceTriggerEvent>()
        for (trigger in triggers.values) {
            val distance = haversineDistanceMeters(latitude, longitude, trigger.latitude, trigger.longitude)
            val isNowInside = distance <= trigger.radiusMeters
            val wasInside = insideState[trigger.id] ?: false
            if (isNowInside && !wasInside) {
                insideState[trigger.id] = true
                emitted.add(GeofenceTriggerEvent(trigger.id, GeofenceEventType.ENTER, distance))
            } else if (!isNowInside && wasInside) {
                insideState[trigger.id] = false
                emitted.add(GeofenceTriggerEvent(trigger.id, GeofenceEventType.EXIT, distance))
            }
        }
        return emitted
    }

    companion object {
        private const val EARTH_RADIUS_METERS = 6_371_000.0

        fun haversineDistanceMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val dLat = (lat2 - lat1) * PI / 180.0
            val dLon = (lon2 - lon1) * PI / 180.0
            val rLat1 = lat1 * PI / 180.0
            val rLat2 = lat2 * PI / 180.0
            val sinHalfLat = sin(dLat / 2.0)
            val sinHalfLon = sin(dLon / 2.0)
            val a = sinHalfLat * sinHalfLat + cos(rLat1) * cos(rLat2) * sinHalfLon * sinHalfLon
            val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
            return EARTH_RADIUS_METERS * c
        }
    }
}
