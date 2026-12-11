package com.zouhu.speedlimit.data.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner reference counting shared between CruiseService and AccelActivity. */
class LocationOwnerGateTest {

    @Test
    fun `first acquire activates and duplicate acquire by same owner is idempotent`() {
        val gate = LocationOwnerGate()
        assertFalse(gate.isActive)

        assertTrue(gate.acquire(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.isActive)
        assertEquals(1, gate.count)

        assertFalse(gate.acquire(LocationRepository.OWNER_ACCEL))
        assertEquals(1, gate.count)

        assertTrue(gate.release(LocationRepository.OWNER_ACCEL))
        assertFalse(gate.isActive)
        assertEquals(0, gate.count)
    }

    @Test
    fun `releasing one of two owners keeps listeners running until last owner releases`() {
        val gate = LocationOwnerGate()
        assertTrue(gate.acquire(LocationRepository.OWNER_SERVICE))
        assertFalse(gate.acquire(LocationRepository.OWNER_ACCEL))
        assertEquals(2, gate.count)

        // Closing AccelActivity while CruiseService is active must not tear down GPS.
        assertFalse(gate.release(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.isActive)
        assertEquals(1, gate.count)

        // Stopping CruiseService afterwards releases the last owner.
        assertTrue(gate.release(LocationRepository.OWNER_SERVICE))
        assertFalse(gate.isActive)
        assertEquals(0, gate.count)
    }

    @Test
    fun `releasing unknown or unacquired owner never stops active owners`() {
        val gate = LocationOwnerGate()
        assertTrue(gate.acquire(LocationRepository.OWNER_SERVICE))

        // e.g. AccelActivity opened without location permission then stopped
        assertFalse(gate.release(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.isActive)
        assertEquals(1, gate.count)

        // Releasing an empty gate is a safe no-op
        assertTrue(gate.release(LocationRepository.OWNER_SERVICE))
        assertFalse(gate.release(LocationRepository.OWNER_SERVICE))
    }

    @Test
    fun `re-acquiring after full release transitions zero to one again`() {
        val gate = LocationOwnerGate()
        assertTrue(gate.acquire(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.release(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.acquire(LocationRepository.OWNER_ACCEL))
        assertTrue(gate.isActive)
    }
}
