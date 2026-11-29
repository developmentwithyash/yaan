package com.yaan.core.domain.geofence

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GeofenceProximityCoordinatorTest {

    @Test
    fun testHaversineDistanceAndEnterExitTransitions() {
        val office = LocationTrigger(
            id = "office",
            latitude = 37.7749,
            longitude = -122.4194,
            radiusMeters = 200.0
        )
        val coordinator = GeofenceProximityCoordinator()
        coordinator.register(office)

        // ~1km away -> outside (no ENTER event yet)
        val farEvents = coordinator.evaluateLocation(37.7840, -122.4194)
        assertTrue(farEvents.isEmpty())

        // Inside 50m -> triggers ENTER
        val enterEvents = coordinator.evaluateLocation(37.7752, -122.4194)
        assertEquals(1, enterEvents.size)
        assertEquals("office", enterEvents[0].triggerId)
        assertEquals(GeofenceEventType.ENTER, enterEvents[0].eventType)
        assertTrue(enterEvents[0].distanceMeters < 200.0)

        // Still inside -> idempotent (no repeat ENTER)
        assertTrue(coordinator.evaluateLocation(37.7749, -122.4194).isEmpty())

        // Move far outside -> triggers EXIT
        val exitEvents = coordinator.evaluateLocation(37.7900, -122.4194)
        assertEquals(1, exitEvents.size)
        assertEquals(GeofenceEventType.EXIT, exitEvents[0].eventType)
    }

    @Test
    fun testInvalidCoordinatesOrRadiusRejected() {
        assertFailsWith<IllegalArgumentException> { LocationTrigger("x", 95.0, 0.0, 100.0) }
        assertFailsWith<IllegalArgumentException> { LocationTrigger("x", 0.0, 181.0, 100.0) }
        assertFailsWith<IllegalArgumentException> { LocationTrigger("x", 0.0, 0.0, 0.0) }
    }
}
