package com.clumsy.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkSettingsTest {
    @Test
    fun valuesAreClampedToSupportedRanges() {
        val settings = NetworkSettings(
            lagMs = -10,
            jitterMs = 50_000,
            packetLossPercent = 120,
            duplicatePercent = -5,
            reorderPercent = 101,
            throttleKbps = 200_000
        ).normalized()

        assertEquals(0, settings.lagMs)
        assertEquals(1_000, settings.jitterMs)
        assertEquals(100, settings.packetLossPercent)
        assertEquals(0, settings.duplicatePercent)
        assertEquals(100, settings.reorderPercent)
        assertEquals(100_000, settings.throttleKbps)
    }

    @Test
    fun defaultProfileHasThrottleDisabled() {
        assertEquals(0, NetworkSettings().normalized().throttleKbps)
    }
}
