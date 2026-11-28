package com.l0kayata.locationinfo.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SignalLevelTest {

    @Test
    fun fromLevel_clampsOutOfBoundsValues() {
        assertEquals(SignalLevel.NONE, SignalLevel.fromLevel(-5))
        assertEquals(SignalLevel.NONE, SignalLevel.fromLevel(0))
        assertEquals(SignalLevel.POOR, SignalLevel.fromLevel(1))
        assertEquals(SignalLevel.MODERATE, SignalLevel.fromLevel(2))
        assertEquals(SignalLevel.GOOD, SignalLevel.fromLevel(3))
        assertEquals(SignalLevel.GREAT, SignalLevel.fromLevel(4))
        assertEquals(SignalLevel.GREAT, SignalLevel.fromLevel(99))
    }

    @Test
    fun fromWifiRssi_mapsExpectedThresholds() {
        assertEquals(SignalLevel.GREAT, SignalLevel.fromWifiRssi(-45))
        assertEquals(SignalLevel.GOOD, SignalLevel.fromWifiRssi(-62))
        assertEquals(SignalLevel.MODERATE, SignalLevel.fromWifiRssi(-72))
        assertEquals(SignalLevel.POOR, SignalLevel.fromWifiRssi(-82))
        assertEquals(SignalLevel.NONE, SignalLevel.fromWifiRssi(-95))
    }

    @Test
    fun fromCellRsrp_handlesNullAndThresholds() {
        assertEquals(SignalLevel.NONE, SignalLevel.fromCellRsrp(null))
        assertEquals(SignalLevel.GREAT, SignalLevel.fromCellRsrp(-80))
        assertEquals(SignalLevel.GOOD, SignalLevel.fromCellRsrp(-90))
        assertEquals(SignalLevel.MODERATE, SignalLevel.fromCellRsrp(-100))
        assertEquals(SignalLevel.POOR, SignalLevel.fromCellRsrp(-112))
        assertEquals(SignalLevel.NONE, SignalLevel.fromCellRsrp(-125))
    }
}
