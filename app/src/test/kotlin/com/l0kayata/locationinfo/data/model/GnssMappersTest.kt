package com.l0kayata.locationinfo.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GnssMappersTest {

    @Test
    fun buildSatelliteSignals_generatesCollisionProofKeysAndDeduplicatesPhysicalSatellites() {
        val entries = listOf(
            // GPS #12 L1
            RawSatelliteEntry(
                constellationType = GnssConstellation.GPS.typeId,
                svid = 12,
                cn0DbHz = 38.5f,
                basebandCn0DbHz = 34.0f,
                elevationDegrees = 60f,
                azimuthDegrees = 120f,
                carrierFrequencyHz = 1_575_420_000f,
                hasEphemeris = true,
                hasAlmanac = true,
                usedInFix = true,
            ),
            // GPS #12 L5 (same physical satellite, second frequency)
            RawSatelliteEntry(
                constellationType = GnssConstellation.GPS.typeId,
                svid = 12,
                cn0DbHz = 35.0f,
                basebandCn0DbHz = null,
                elevationDegrees = 60f,
                azimuthDegrees = 120f,
                carrierFrequencyHz = 1_176_450_000f,
                hasEphemeris = true,
                hasAlmanac = true,
                usedInFix = true,
            ),
            // Duplicate HAL entry with identical constellation/svid/frequency
            RawSatelliteEntry(
                constellationType = GnssConstellation.GPS.typeId,
                svid = 12,
                cn0DbHz = 34.0f,
                basebandCn0DbHz = null,
                elevationDegrees = 60f,
                azimuthDegrees = 120f,
                carrierFrequencyHz = 1_176_450_000f,
                hasEphemeris = true,
                hasAlmanac = true,
                usedInFix = false,
            ),
            // BeiDou #23 without carrier frequency (duplicate null freq)
            RawSatelliteEntry(
                constellationType = GnssConstellation.BEIDOU.typeId,
                svid = 23,
                cn0DbHz = 28.0f,
                basebandCn0DbHz = null,
                elevationDegrees = 35f,
                azimuthDegrees = 220f,
                carrierFrequencyHz = null,
                hasEphemeris = false,
                hasAlmanac = true,
                usedInFix = false,
            ),
            RawSatelliteEntry(
                constellationType = GnssConstellation.BEIDOU.typeId,
                svid = 23,
                cn0DbHz = 27.0f,
                basebandCn0DbHz = null,
                elevationDegrees = 35f,
                azimuthDegrees = 220f,
                carrierFrequencyHz = null,
                hasEphemeris = false,
                hasAlmanac = true,
                usedInFix = false,
            ),
        )

        val signals = buildSatelliteSignals(entries)
        assertEquals(5, signals.size)
        assertEquals(5, signals.map { it.signalKey }.toSet().size)
        assertEquals("1:12:1575420:0", signals[0].signalKey)
        assertEquals("L1", signals[0].frequencyBandLabel)
        assertEquals("1:12:1176450:0", signals[1].signalKey)
        assertEquals("L5", signals[1].frequencyBandLabel)
        assertEquals("1:12:1176450:1", signals[2].signalKey)
        assertEquals("5:23:null:0", signals[3].signalKey)
        assertEquals("5:23:null:1", signals[4].signalKey)

        val snapshot = GnssStatusSnapshot(isStarted = true, signals = signals)
        assertEquals(5, snapshot.trackedSignalCount)
        assertEquals(2, snapshot.visiblePhysicalSatelliteCount)
        assertEquals(1, snapshot.usedPhysicalSatelliteCount)
    }

    @Test
    fun resolveFrequencyBandLabel_mapsMajorConstellationsAndFallsBackToMhz() {
        assertEquals("L1", resolveFrequencyBandLabel(GnssConstellation.GPS, 1_575_420_000f))
        assertEquals("L5", resolveFrequencyBandLabel(GnssConstellation.GPS, 1_176_450_000f))
        assertEquals("B1I", resolveFrequencyBandLabel(GnssConstellation.BEIDOU, 1_561_098_000f))
        assertEquals("B1C", resolveFrequencyBandLabel(GnssConstellation.BEIDOU, 1_575_420_000f))
        assertEquals("B2a", resolveFrequencyBandLabel(GnssConstellation.BEIDOU, 1_176_450_000f))
        assertEquals("G1", resolveFrequencyBandLabel(GnssConstellation.GLONASS, 1_602_000_000f))
        assertEquals("E1", resolveFrequencyBandLabel(GnssConstellation.GALILEO, 1_575_420_000f))
        assertEquals("E5a", resolveFrequencyBandLabel(GnssConstellation.GALILEO, 1_176_450_000f))
        assertEquals("S", resolveFrequencyBandLabel(GnssConstellation.IRNSS, 2_492_028_000f))
        assertEquals("1400.00 MHz", resolveFrequencyBandLabel(GnssConstellation.GPS, 1_400_000_000f))
        assertNull(resolveFrequencyBandLabel(GnssConstellation.GPS, null))
        assertNull(resolveFrequencyBandLabel(GnssConstellation.GPS, Float.NaN))
    }

    @Test
    fun parseNmeaRecord_extractsTalkerAndSentenceType() {
        val gga = parseNmeaRecord(1L, "\$GNGGA,001415.00,3113.8250,N\r\n", 1000L)
        assertEquals("GN", gga.talkerId)
        assertEquals("GGA", gga.sentenceType)
        assertEquals("\$GNGGA,001415.00,3113.8250,N", gga.rawMessage)

        val rmc = parseNmeaRecord(2L, "\$GPRMC,001415.00,A", 2000L)
        assertEquals("GP", rmc.talkerId)
        assertEquals("RMC", rmc.sentenceType)

        val proprietary = parseNmeaRecord(3L, "\$PMTKAL3,B,0000*5A", 2500L)
        assertEquals("PMTK", proprietary.talkerId)
        assertEquals("AL3", proprietary.sentenceType)

        val empty = parseNmeaRecord(4L, "   ", 3000L)
        assertEquals("OTHER", empty.sentenceType)
    }

    @Test
    fun formattingHelpers_produceExpectedOutput() {
        assertEquals("3.45 m", formatDistanceMeters(3.452f))
        assertEquals("125.6 m", formatDistanceMeters(125.62f))
        assertEquals("1.50 km", formatDistanceMeters(1_500f))
        assertEquals("—", formatDistanceMeters(Float.NaN))

        val loc = LocationSnapshot(
            source = LocationSourceType.FRAMEWORK_GPS,
            latitude = 31.230416,
            longitude = 121.473701,
            accuracyMeters = 3.2f,
        )
        assertEquals("31.230416, 121.473701 ±3.2m", formatLocationWithAccuracy(loc))

        assertEquals("CODE_LOCK | BIT_SYNC", formatGnssMeasurementState(0b11))
        assertEquals("VALID | HALF_CYCLE_RES", formatAdrState(0b1001))
        assertEquals("NOT_DETECTED", formatMultipathIndicator(2))
    }
}
