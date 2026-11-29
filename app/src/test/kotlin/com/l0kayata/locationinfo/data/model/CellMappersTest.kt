package com.l0kayata.locationinfo.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellMappersTest {

    @Test
    fun buildCellTowerList_cleansUnavailableSentinelsAndComputesDerivedIds() {
        val raw = listOf(
            RawCellEntry.Nr(
                isRegistered = true,
                connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
                mcc = "460",
                mnc = "00",
                dbm = -85,
                level = 4,
                timestampMillis = 1_000L,
                nci = 123456789L,
                pci = 108,
                tac = CELL_UNAVAILABLE_INT,
                nrarfcn = 627264,
                bands = listOf(78, 78, -1),
                ssRsrp = -85,
                ssRsrq = CELL_UNAVAILABLE_INT,
                ssSinr = 21,
                csiRsrp = CELL_UNAVAILABLE_INT,
                timingAdvanceMicros = CELL_UNAVAILABLE_INT,
            ),
            RawCellEntry.Lte(
                isRegistered = true,
                connectionStatus = CELL_CONNECTION_SECONDARY_SERVING,
                mcc = "460",
                mnc = "01",
                dbm = CELL_UNAVAILABLE_INT,
                level = 3,
                timestampMillis = 1_000L,
                ci = (104857 shl 8) or 17,
                pci = 205,
                tac = 43210,
                earfcn = 1850,
                bandwidthKhz = 20_000,
                bands = listOf(3),
                rsrp = -94,
                rsrq = -11,
                rssnr = 15,
                rssi = CELL_UNAVAILABLE_INT,
                cqi = 12,
                cqiTableIndex = 2,
                timingAdvance = 4,
            ),
            RawCellEntry.Wcdma(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -102,
                level = 2,
                timestampMillis = 1_000L,
                cid = (512 shl 16) or 1234,
                lac = 1000,
                psc = 321,
                uarfcn = 10713,
                ecNo = -8,
            ),
            RawCellEntry.Gsm(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = " ",
                mnc = "",
                dbm = CELL_UNAVAILABLE_INT,
                level = 0,
                timestampMillis = 1_000L,
                cid = CELL_UNAVAILABLE_INT,
                lac = CELL_UNAVAILABLE_INT,
                bsic = 42,
                arfcn = 95,
                rssi = CELL_UNAVAILABLE_INT,
                bitErrorRate = 99,
                timingAdvance = CELL_UNAVAILABLE_INT,
            ),
        )

        val mapped = buildCellTowerList(raw)
        assertEquals(4, mapped.size)

        val nr = mapped[0] as CellTowerInfo.Nr
        assertEquals("nr:id:460_00:123456789:627264", nr.cellKey)
        assertEquals(123456789L, nr.nci)
        assertNull(nr.tac)
        assertNull(nr.ssRsrqDb)
        assertNull(nr.csiRsrpDbm)
        assertNull(nr.timingAdvanceMicros)
        assertEquals(listOf(78), nr.bands)
        assertEquals("n78", formatCellBands(nr))
        assertEquals(-85, nr.signalDbm)

        val lte = mapped[1] as CellTowerInfo.Lte
        assertEquals("lte:id:460_01:${(104857 shl 8) or 17}:1850", lte.cellKey)
        assertEquals(104857, lte.enbId)
        assertEquals(17, lte.sectorId)
        assertEquals("B3", formatCellBands(lte))
        assertEquals("20 MHz", formatBandwidthKhz(lte.bandwidthKhz))
        assertEquals(-94, lte.signalDbm)
        assertNull(lte.rssiDbm)

        val wcdma = mapped[2] as CellTowerInfo.Wcdma
        assertEquals(512, wcdma.rncId)
        assertEquals(1234, wcdma.shortCid)
        assertEquals("wcdma:id:___:${(512 shl 16) or 1234}:10713", wcdma.cellKey)

        val gsm = mapped[3] as CellTowerInfo.Gsm
        assertEquals("gsm:phy:95:42", gsm.cellKey)
        assertNull(gsm.cid)
        assertNull(gsm.signalDbm)
        assertNull(gsm.bitErrorRate)
    }

    @Test
    fun buildCellTowerList_deduplicatesSameFrameKeyCollisionsDeterministically() {
        val raw = listOf(
            RawCellEntry.Nr(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -95,
                level = 2,
                timestampMillis = 100L,
                nci = CELL_UNAVAILABLE_LONG,
                pci = 101,
                tac = CELL_UNAVAILABLE_INT,
                nrarfcn = 627264,
            ),
            RawCellEntry.Nr(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -99,
                level = 2,
                timestampMillis = 100L,
                nci = CELL_UNAVAILABLE_LONG,
                pci = 101,
                tac = CELL_UNAVAILABLE_INT,
                nrarfcn = 627264,
            ),
            RawCellEntry.Other(
                typeName = "Tdscdma",
                summary = "raw",
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                dbm = CELL_UNAVAILABLE_INT,
                level = 0,
                timestampMillis = 100L,
            ),
            RawCellEntry.Other(
                typeName = "Tdscdma",
                summary = "raw2",
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                dbm = CELL_UNAVAILABLE_INT,
                level = 0,
                timestampMillis = 100L,
            ),
        )

        val mapped = buildCellTowerList(raw)
        assertEquals(
            listOf(
                "nr:phy:627264:101",
                "nr:phy:627264:101#1",
                "other:Tdscdma",
                "other:Tdscdma#1",
            ),
            mapped.map { it.cellKey },
        )
        assertEquals(mapped.size, mapped.map { it.cellKey }.toSet().size)
    }

    @Test
    fun partitionAndSortCells_ordersServingByRoleAndPlacesNullSignalAtBottom() {
        val cells = buildCellTowerList(
            listOf(
                RawCellEntry.Lte(
                    isRegistered = false,
                    connectionStatus = CELL_CONNECTION_NONE,
                    mcc = null,
                    mnc = null,
                    dbm = CELL_UNAVAILABLE_INT,
                    level = 0,
                    timestampMillis = 1L,
                    ci = CELL_UNAVAILABLE_INT,
                    pci = 10,
                    tac = CELL_UNAVAILABLE_INT,
                    earfcn = 1850,
                ),
                RawCellEntry.Lte(
                    isRegistered = false,
                    connectionStatus = CELL_CONNECTION_NONE,
                    mcc = null,
                    mnc = null,
                    dbm = -92,
                    level = 3,
                    timestampMillis = 1L,
                    ci = CELL_UNAVAILABLE_INT,
                    pci = 11,
                    tac = CELL_UNAVAILABLE_INT,
                    earfcn = 1850,
                    rsrp = -92,
                ),
                RawCellEntry.Nr(
                    isRegistered = false,
                    connectionStatus = CELL_CONNECTION_SECONDARY_SERVING,
                    mcc = "460",
                    mnc = "00",
                    dbm = -89,
                    level = 3,
                    timestampMillis = 1L,
                    nci = 200L,
                    pci = 20,
                    tac = 1,
                    nrarfcn = 627264,
                    ssRsrp = -89,
                ),
                RawCellEntry.Lte(
                    isRegistered = true,
                    connectionStatus = CELL_CONNECTION_PRIMARY_SERVING,
                    mcc = "460",
                    mnc = "00",
                    dbm = -82,
                    level = 4,
                    timestampMillis = 1L,
                    ci = 100,
                    pci = 30,
                    tac = 1,
                    earfcn = 1850,
                    rsrp = -82,
                ),
                RawCellEntry.Lte(
                    isRegistered = false,
                    connectionStatus = CELL_CONNECTION_NONE,
                    mcc = null,
                    mnc = null,
                    dbm = -105,
                    level = 1,
                    timestampMillis = 1L,
                    ci = CELL_UNAVAILABLE_INT,
                    pci = 12,
                    tac = CELL_UNAVAILABLE_INT,
                    earfcn = 1850,
                    rsrp = -105,
                ),
            ),
        )

        val (serving, neighbors) = partitionAndSortCells(cells)

        assertEquals(2, serving.size)
        assertEquals(CELL_CONNECTION_PRIMARY_SERVING, serving[0].connectionStatus)
        assertEquals(CELL_CONNECTION_SECONDARY_SERVING, serving[1].connectionStatus)

        assertEquals(3, neighbors.size)
        assertEquals(-92, neighbors[0].signalDbm)
        assertEquals(-105, neighbors[1].signalDbm)
        assertNull(neighbors[2].signalDbm)
    }

    @Test
    fun buildCellTowerList_cleans3gppAllOnesNeighborSentinelsToPhysicalKeys() {
        val raw = listOf(
            RawCellEntry.Lte(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -97,
                level = 3,
                timestampMillis = 100L,
                ci = CELL_INVALID_28BIT_ID, // 268435455 (0x0FFFFFFF)
                pci = 264,
                tac = CELL_INVALID_16BIT_ID, // 65535 (0xFFFF)
                earfcn = 100,
                bands = listOf(1),
                rsrp = -97,
            ),
            RawCellEntry.Lte(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -99,
                level = 3,
                timestampMillis = 100L,
                ci = CELL_INVALID_28BIT_ID,
                pci = 294,
                tac = CELL_INVALID_16BIT_ID,
                earfcn = 100,
                bands = listOf(1),
                rsrp = -99,
            ),
            RawCellEntry.Nr(
                isRegistered = false,
                connectionStatus = CELL_CONNECTION_NONE,
                mcc = null,
                mnc = null,
                dbm = -95,
                level = 3,
                timestampMillis = 100L,
                nci = CELL_INVALID_36BIT_ID,
                pci = 412,
                tac = CELL_INVALID_24BIT_ID,
                nrarfcn = 627264,
            ),
        )

        val mapped = buildCellTowerList(raw)
        assertEquals(3, mapped.size)

        val lte1 = mapped[0] as CellTowerInfo.Lte
        assertNull(lte1.ci)
        assertNull(lte1.tac)
        assertEquals("lte:phy:100:264", lte1.cellKey)
        assertEquals("PCI 264", formatCellPrimaryId(lte1))

        val lte2 = mapped[1] as CellTowerInfo.Lte
        assertNull(lte2.ci)
        assertNull(lte2.tac)
        assertEquals("lte:phy:100:294", lte2.cellKey)
        assertEquals("PCI 294", formatCellPrimaryId(lte2))

        val nr = mapped[2] as CellTowerInfo.Nr
        assertNull(nr.nci)
        assertNull(nr.tac)
        assertEquals("nr:phy:627264:412", nr.cellKey)
        assertEquals("PCI 412", formatCellPrimaryId(nr))
    }

    @Test
    fun networkTypeAndOverrideLabels_map5gAndLteAccurately() {
        assertEquals("5G SA", resolveOverrideNetworkTypeLabel(networkType = 20, overrideNetworkType = 0))
        assertEquals("5G NSA", resolveOverrideNetworkTypeLabel(networkType = 13, overrideNetworkType = 3))
        assertEquals("5G+ / 5G-A", resolveOverrideNetworkTypeLabel(networkType = 20, overrideNetworkType = 5))
        assertEquals("LTE+", resolveOverrideNetworkTypeLabel(networkType = 13, overrideNetworkType = 1))
        assertEquals("4G LTE", resolveOverrideNetworkTypeLabel(networkType = 13, overrideNetworkType = 0))
        assertTrue(formatBandwidthKhz(15_000) == "15 MHz")
        assertTrue(formatBandwidthKhz(1_400) == "1.4 MHz")
    }
}
