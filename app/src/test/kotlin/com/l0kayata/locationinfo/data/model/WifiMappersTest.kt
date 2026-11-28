package com.l0kayata.locationinfo.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiMappersTest {

    @Test
    fun resolveBandAndChannelAcrossAllBands() {
        // 2.4 GHz
        assertEquals(WifiBand.BAND_2_4_GHZ, resolveWifiBand(2412))
        assertEquals(1, convertFrequencyMhzToChannel(2412))
        assertEquals(6, convertFrequencyMhzToChannel(2437))
        assertEquals(13, convertFrequencyMhzToChannel(2472))
        assertEquals(14, convertFrequencyMhzToChannel(2484))

        // 5 GHz
        assertEquals(WifiBand.BAND_5_GHZ, resolveWifiBand(5180))
        assertEquals(36, convertFrequencyMhzToChannel(5180))
        assertEquals(149, convertFrequencyMhzToChannel(5745))
        assertEquals(165, convertFrequencyMhzToChannel(5825))

        // 6 GHz
        assertEquals(WifiBand.BAND_6_GHZ, resolveWifiBand(5955))
        assertEquals(2, convertFrequencyMhzToChannel(5935))
        assertEquals(1, convertFrequencyMhzToChannel(5955))
        assertEquals(33, convertFrequencyMhzToChannel(6115))
        assertEquals(233, convertFrequencyMhzToChannel(7115))

        // 60 GHz
        assertEquals(WifiBand.BAND_60_GHZ, resolveWifiBand(58320))
        assertEquals(1, convertFrequencyMhzToChannel(58320))

        // Unknown / invalid
        assertEquals(WifiBand.UNKNOWN, resolveWifiBand(0))
        assertNull(convertFrequencyMhzToChannel(0))
        assertNull(convertFrequencyMhzToChannel(2413))
    }

    @Test
    fun cleansConnectedSsidAndDecodesWifiSsidBytes() {
        assertEquals("Lab-5G", cleanConnectedSsid("\"Lab-5G\""))
        assertEquals("RawName", cleanConnectedSsid("RawName"))
        assertNull(cleanConnectedSsid("<unknown ssid>"))
        assertNull(cleanConnectedSsid("\"\""))
        assertNull(cleanConnectedSsid(null))

        assertEquals("", decodeWifiSsidBytes(null))
        assertEquals("", decodeWifiSsidBytes(ByteArray(0)))
        assertEquals("Office-WiFi7", decodeWifiSsidBytes("Office-WiFi7".toByteArray(Charsets.UTF_8)))
        assertEquals("测试网络", decodeWifiSsidBytes("测试网络".toByteArray(Charsets.UTF_8)))
        assertEquals("0xFFFE80", decodeWifiSsidBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x80.toByte())))
    }

    @Test
    fun normalizesBssidAndDetectsRedaction() {
        assertEquals("AA:BB:CC:DD:EE:FF", normalizeBssid("aa:bb:cc:dd:ee:ff"))
        assertNull(normalizeBssid("02:00:00:00:00:00"))
        assertNull(normalizeBssid("  "))
        assertNull(normalizeBssid(null))

        assertTrue(isWifiLocationRedacted("<unknown ssid>", "aa:bb:cc:dd:ee:ff"))
        assertTrue(isWifiLocationRedacted("\"Lab\"", "02:00:00:00:00:00"))
        assertFalse(isWifiLocationRedacted("\"Lab\"", "aa:bb:cc:dd:ee:ff"))
    }

    @Test
    fun buildsDeduplicatedCollisionProofWifiApList() {
        val entries = listOf(
            sampleRawEntry(bssid = "aa:bb:cc:dd:ee:01", ssid = "Old", rssi = -60, timestamp = 100L),
            sampleRawEntry(bssid = "AA:BB:CC:DD:EE:01", ssid = "New", rssi = -65, timestamp = 200L),
            sampleRawEntry(bssid = "aa:bb:cc:dd:ee:02", ssid = "Weak", rssi = -80, timestamp = 200L),
            sampleRawEntry(bssid = "aa:bb:cc:dd:ee:02", ssid = "Strong", rssi = -55, timestamp = 200L),
            sampleRawEntry(bssid = "", ssid = "NoMac1", rssi = -70, timestamp = 200L, freq = 2412),
            sampleRawEntry(bssid = "02:00:00:00:00:00", ssid = "NoMac2", rssi = -72, timestamp = 200L, freq = 2412),
        )

        val aps = buildWifiApList(entries)
        assertEquals(4, aps.size)
        assertEquals(4, aps.map { it.apKey }.distinct().size)

        val ap1 = aps.first { it.bssid == "AA:BB:CC:DD:EE:01" }
        assertEquals("New", ap1.ssid)

        val ap2 = aps.first { it.bssid == "AA:BB:CC:DD:EE:02" }
        assertEquals("Strong", ap2.ssid)
        assertEquals(-55, ap2.rssiDbm)
    }

    @Test
    fun resolvesStandardsWidthsSecurityAndFormatsSummary() {
        assertEquals("Wi-Fi 7 (11be)", resolveWifiStandardLabel(8))
        assertEquals("Wi-Fi 6", resolveWifiStandardShortLabel(6))
        assertEquals("320 MHz", resolveChannelWidthLabel(5))
        assertEquals("WPA3-SAE", resolveWifiSecurityTypeLabel(4))
        assertEquals("ACTIVE", resolveMloLinkStateLabel(3))

        val info = ConnectedWifiInfo(
            ssid = "Studio-6E",
            bssid = "AA:BB:CC:DD:EE:11",
            rssiDbm = -52,
            frequencyMhz = 6115,
            channel = 33,
            band = WifiBand.BAND_6_GHZ,
            wifiStandardLabel = "Wi-Fi 6 (11ax)",
            linkSpeedMbps = 2401,
            txLinkSpeedMbps = 2401,
            rxLinkSpeedMbps = 1921,
            securityTypeLabel = "WPA3-SAE",
        )

        assertEquals("Studio-6E · Wi-Fi 6 · -52 dBm", formatConnectedWifiSummary(info))
        assertEquals("6115 MHz (CH 33)", formatFrequencyChannel(6115, 33))
        assertEquals("2401 Mbps", formatLinkSpeed(2401))
        assertEquals("—", formatLinkSpeed(-1))
        assertEquals("TX 2401 / RX 1921 Mbps", formatTxRxSpeed(2401, 1921))
    }

    private fun sampleRawEntry(
        bssid: String?,
        ssid: String,
        rssi: Int,
        timestamp: Long,
        freq: Int = 5180,
    ) = RawWifiScanEntry(
        ssidBytes = ssid.toByteArray(Charsets.UTF_8),
        bssid = bssid,
        rssiDbm = rssi,
        frequencyMhz = freq,
        channelWidth = 2,
        centerFreq0Mhz = 5210,
        centerFreq1Mhz = 0,
        wifiStandard = 6,
        capabilities = "[WPA2-PSK-CCMP][ESS]",
        securityTypes = intArrayOf(2),
        timestampMicros = timestamp,
        supports80211mc = false,
        supports80211az = false,
        isPasspointNetwork = false,
        isTwtResponder = false,
        mldMacAddress = null,
        apMloLinkId = null,
        affiliatedLinks = emptyList(),
    )
}
