package com.l0kayata.locationinfo.data.model

import java.util.Locale

const val CELL_UNAVAILABLE_INT: Int = Int.MAX_VALUE
const val CELL_UNAVAILABLE_LONG: Long = Long.MAX_VALUE

// 3GPP / Modem HAL all-ones bitmask sentinels frequently emitted for neighbor cells
const val CELL_INVALID_16BIT_ID: Int = 0xFFFF // 65535 (LTE TAC / WCDMA LAC / GSM LAC & CID)
const val CELL_INVALID_24BIT_ID: Int = 0xFFFFFF // 16777215 (NR TAC)
const val CELL_INVALID_28BIT_ID: Int = 0x0FFFFFFF // 268435455 (LTE CI / WCDMA CID)
const val CELL_INVALID_36BIT_ID: Long = 0xFFFFFFFFFL // 68719476735L (NR NCI)

const val CELL_CONNECTION_NONE: Int = 0
const val CELL_CONNECTION_PRIMARY_SERVING: Int = 1
const val CELL_CONNECTION_SECONDARY_SERVING: Int = 2
const val CELL_CONNECTION_UNKNOWN: Int = Int.MAX_VALUE

/**
 * Pure Kotlin raw representation of an Android CellInfo entry for deterministic unit testing.
 */
sealed interface RawCellEntry {
    val isRegistered: Boolean
    val connectionStatus: Int
    val mcc: String?
    val mnc: String?
    val operatorAlphaLong: String?
    val operatorAlphaShort: String?
    val additionalPlmns: List<String>
    val dbm: Int
    val level: Int
    val timestampMillis: Long

    data class Nr(
        override val isRegistered: Boolean,
        override val connectionStatus: Int,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val dbm: Int,
        override val level: Int,
        override val timestampMillis: Long,
        val nci: Long,
        val pci: Int,
        val tac: Int,
        val nrarfcn: Int,
        val bands: List<Int> = emptyList(),
        val ssRsrp: Int = CELL_UNAVAILABLE_INT,
        val ssRsrq: Int = CELL_UNAVAILABLE_INT,
        val ssSinr: Int = CELL_UNAVAILABLE_INT,
        val csiRsrp: Int = CELL_UNAVAILABLE_INT,
        val csiRsrq: Int = CELL_UNAVAILABLE_INT,
        val csiSinr: Int = CELL_UNAVAILABLE_INT,
        val timingAdvanceMicros: Int = CELL_UNAVAILABLE_INT,
    ) : RawCellEntry

    data class Lte(
        override val isRegistered: Boolean,
        override val connectionStatus: Int,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val dbm: Int,
        override val level: Int,
        override val timestampMillis: Long,
        val ci: Int,
        val pci: Int,
        val tac: Int,
        val earfcn: Int,
        val bandwidthKhz: Int = CELL_UNAVAILABLE_INT,
        val bands: List<Int> = emptyList(),
        val rsrp: Int = CELL_UNAVAILABLE_INT,
        val rsrq: Int = CELL_UNAVAILABLE_INT,
        val rssnr: Int = CELL_UNAVAILABLE_INT,
        val rssi: Int = CELL_UNAVAILABLE_INT,
        val cqi: Int = CELL_UNAVAILABLE_INT,
        val cqiTableIndex: Int = CELL_UNAVAILABLE_INT,
        val timingAdvance: Int = CELL_UNAVAILABLE_INT,
    ) : RawCellEntry

    data class Wcdma(
        override val isRegistered: Boolean,
        override val connectionStatus: Int,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val dbm: Int,
        override val level: Int,
        override val timestampMillis: Long,
        val cid: Int,
        val lac: Int,
        val psc: Int,
        val uarfcn: Int,
        val ecNo: Int = CELL_UNAVAILABLE_INT,
    ) : RawCellEntry

    data class Gsm(
        override val isRegistered: Boolean,
        override val connectionStatus: Int,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val dbm: Int,
        override val level: Int,
        override val timestampMillis: Long,
        val cid: Int,
        val lac: Int,
        val bsic: Int,
        val arfcn: Int,
        val rssi: Int = CELL_UNAVAILABLE_INT,
        val bitErrorRate: Int = CELL_UNAVAILABLE_INT,
        val timingAdvance: Int = CELL_UNAVAILABLE_INT,
    ) : RawCellEntry

    data class Other(
        val typeName: String,
        val summary: String,
        override val isRegistered: Boolean,
        override val connectionStatus: Int,
        override val mcc: String? = null,
        override val mnc: String? = null,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val dbm: Int,
        override val level: Int,
        override val timestampMillis: Long,
    ) : RawCellEntry
}

fun cleanUnavailableInt(value: Int): Int? =
    value.takeUnless { it == CELL_UNAVAILABLE_INT || it == Int.MIN_VALUE }

fun cleanNonNegativeInt(value: Int): Int? =
    value.takeIf { it in 0 until CELL_UNAVAILABLE_INT }

fun cleanPositiveInt(value: Int): Int? =
    value.takeIf { it in 1 until CELL_UNAVAILABLE_INT }

fun cleanUnavailableLong(value: Long): Long? =
    value.takeIf { it in 0L until CELL_UNAVAILABLE_LONG }

fun cleanNrNci(value: Long): Long? =
    cleanUnavailableLong(value)?.takeIf { it < CELL_INVALID_36BIT_ID }

fun cleanNrTac(value: Int): Int? =
    cleanNonNegativeInt(value)?.takeIf { it < CELL_INVALID_24BIT_ID }

fun clean28BitCellId(value: Int): Int? =
    cleanNonNegativeInt(value)?.takeIf { it < CELL_INVALID_28BIT_ID }

fun clean16BitAreaOrCellId(value: Int): Int? =
    cleanNonNegativeInt(value)?.takeIf { it < CELL_INVALID_16BIT_ID }

fun cleanSignalDbm(value: Int): Int? =
    value.takeIf { it != CELL_UNAVAILABLE_INT && it in -180..-10 }

fun cleanNonBlankText(value: String?): String? =
    value?.trim()?.takeIf { it.isNotEmpty() }

fun resolveConnectionStatusLabel(connectionStatus: Int, isRegistered: Boolean): String = when (connectionStatus) {
    CELL_CONNECTION_PRIMARY_SERVING -> "主服务 (Primary)"
    CELL_CONNECTION_SECONDARY_SERVING -> "辅服务 (Secondary)"
    CELL_CONNECTION_NONE -> if (isRegistered) "已注册" else "邻区"
    else -> if (isRegistered) "已注册" else "邻区"
}

fun isServingCell(connectionStatus: Int, isRegistered: Boolean): Boolean =
    isRegistered ||
        connectionStatus == CELL_CONNECTION_PRIMARY_SERVING ||
        connectionStatus == CELL_CONNECTION_SECONDARY_SERVING

/**
 * Maps Android TelephonyManager.NETWORK_TYPE_* integer constants to readable labels.
 */
fun resolveNetworkTypeLabel(networkType: Int): String = when (networkType) {
    20 -> "5G NR"
    13 -> "4G LTE"
    19 -> "4G LTE CA"
    15 -> "3G HSPA+"
    10 -> "3G HSPA"
    9 -> "3G HSUPA"
    8 -> "3G HSDPA"
    3 -> "3G UMTS"
    17 -> "3G TD-SCDMA"
    14 -> "3G eHRPD"
    12 -> "3G EVDO B"
    6 -> "3G EVDO A"
    5 -> "3G EVDO 0"
    2 -> "2G EDGE"
    1 -> "2G GPRS"
    16 -> "2G GSM"
    4 -> "2G CDMA"
    7 -> "2G 1xRTT"
    11 -> "2G iDEN"
    18 -> "IWLAN"
    0 -> "未知"
    else -> "RAT($networkType)"
}

/**
 * Maps Android TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_* + base networkType to a clear user-facing label.
 */
fun resolveOverrideNetworkTypeLabel(
    networkType: Int,
    overrideNetworkType: Int,
): String = when (overrideNetworkType) {
    5 -> "5G+ / 5G-A" // OVERRIDE_NETWORK_TYPE_NR_ADVANCED
    3 -> "5G NSA" // OVERRIDE_NETWORK_TYPE_NR_NSA
    2 -> "LTE-A Pro" // OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO
    1 -> "LTE+" // OVERRIDE_NETWORK_TYPE_LTE_CA
    else -> when (networkType) {
        20 -> "5G SA"
        else -> resolveNetworkTypeLabel(networkType)
    }
}

/**
 * Maps Android ServiceState.STATE_* constants to readable labels.
 */
fun resolveServiceStateLabel(serviceState: Int): String = when (serviceState) {
    0 -> "服务中" // STATE_IN_SERVICE
    1 -> "无服务" // STATE_OUT_OF_SERVICE
    2 -> "仅限紧急呼叫" // STATE_EMERGENCY_ONLY
    3 -> "射频关闭" // STATE_POWER_OFF
    else -> "未知"
}

/**
 * Maps Android ServiceState.DUPLEX_MODE_* constants to readable labels.
 */
fun resolveDuplexModeLabel(duplexMode: Int): String? = when (duplexMode) {
    1 -> "FDD"
    2 -> "TDD"
    else -> null
}

/**
 * Generates a collision-proof list of [CellTowerInfo] from raw entries.
 *
 * Key rules (aligned with design.md Section 6.6):
 * - With global ID: "{rat}:id:{mcc}_{mnc}:{nci/ci/cid}:{arfcn}" (missing fields -> "_")
 * - Without global ID (neighbor fallback):
 *   - NR: "nr:phy:{nrarfcn}:{pci}"
 *   - LTE: "lte:phy:{earfcn}:{pci}"
 *   - WCDMA: "wcdma:phy:{uarfcn}:{psc}"
 *   - GSM: "gsm:phy:{arfcn}:{bsic}"
 *   - Other: "other:{typeName}"
 * - Same-frame collisions append "#{occurrenceIndex}" starting at #1 (first item has no suffix).
 */
fun buildCellTowerList(rawEntries: List<RawCellEntry>): List<CellTowerInfo> {
    if (rawEntries.isEmpty()) return emptyList()

    val keyCounts = HashMap<String, Int>(rawEntries.size)
    fun allocateKey(baseKey: String): String {
        val count = keyCounts.getOrDefault(baseKey, 0)
        keyCounts[baseKey] = count + 1
        return if (count == 0) baseKey else "$baseKey#$count"
    }

    return rawEntries.map { entry ->
        val mcc = cleanNonBlankText(entry.mcc)
        val mnc = cleanNonBlankText(entry.mnc)
        val alphaLong = cleanNonBlankText(entry.operatorAlphaLong)
        val alphaShort = cleanNonBlankText(entry.operatorAlphaShort)
        val plmns = entry.additionalPlmns.mapNotNull(::cleanNonBlankText).distinct()
        val serving = isServingCell(entry.connectionStatus, entry.isRegistered)
        val connLabel = resolveConnectionStatusLabel(entry.connectionStatus, entry.isRegistered)
        val level = entry.level.coerceIn(0, 4)

        when (entry) {
            is RawCellEntry.Nr -> {
                val nci = cleanNrNci(entry.nci)
                val pci = cleanNonNegativeInt(entry.pci)
                val tac = cleanNrTac(entry.tac)
                val nrarfcn = cleanNonNegativeInt(entry.nrarfcn)
                val ssRsrp = cleanSignalDbm(entry.ssRsrp)
                val csiRsrp = cleanSignalDbm(entry.csiRsrp)
                val signalDbm = ssRsrp ?: cleanSignalDbm(entry.dbm) ?: csiRsrp
                val baseKey = buildCellBaseKey(
                    ratPrefix = CellRatType.NR.keyPrefix,
                    mcc = mcc,
                    mnc = mnc,
                    globalId = nci?.toString(),
                    arfcn = nrarfcn,
                    physicalId = pci,
                )
                CellTowerInfo.Nr(
                    cellKey = allocateKey(baseKey),
                    isRegistered = entry.isRegistered,
                    isServing = serving,
                    connectionStatus = entry.connectionStatus,
                    connectionStatusLabel = connLabel,
                    mcc = mcc,
                    mnc = mnc,
                    operatorAlphaLong = alphaLong,
                    operatorAlphaShort = alphaShort,
                    additionalPlmns = plmns,
                    signalDbm = signalDbm,
                    signalLevel = level,
                    timestampMillis = entry.timestampMillis,
                    nci = nci,
                    pci = pci,
                    tac = tac,
                    nrarfcn = nrarfcn,
                    bands = entry.bands.filter { it > 0 }.distinct(),
                    ssRsrpDbm = ssRsrp,
                    ssRsrqDb = cleanUnavailableInt(entry.ssRsrq),
                    ssSinrDb = cleanUnavailableInt(entry.ssSinr),
                    csiRsrpDbm = csiRsrp,
                    csiRsrqDb = cleanUnavailableInt(entry.csiRsrq),
                    csiSinrDb = cleanUnavailableInt(entry.csiSinr),
                    timingAdvanceMicros = cleanNonNegativeInt(entry.timingAdvanceMicros),
                )
            }

            is RawCellEntry.Lte -> {
                val ci = clean28BitCellId(entry.ci)
                val pci = cleanNonNegativeInt(entry.pci)
                val tac = clean16BitAreaOrCellId(entry.tac)
                val earfcn = cleanNonNegativeInt(entry.earfcn)
                val rsrp = cleanSignalDbm(entry.rsrp)
                val signalDbm = rsrp ?: cleanSignalDbm(entry.dbm)
                val baseKey = buildCellBaseKey(
                    ratPrefix = CellRatType.LTE.keyPrefix,
                    mcc = mcc,
                    mnc = mnc,
                    globalId = ci?.toString(),
                    arfcn = earfcn,
                    physicalId = pci,
                )
                CellTowerInfo.Lte(
                    cellKey = allocateKey(baseKey),
                    isRegistered = entry.isRegistered,
                    isServing = serving,
                    connectionStatus = entry.connectionStatus,
                    connectionStatusLabel = connLabel,
                    mcc = mcc,
                    mnc = mnc,
                    operatorAlphaLong = alphaLong,
                    operatorAlphaShort = alphaShort,
                    additionalPlmns = plmns,
                    signalDbm = signalDbm,
                    signalLevel = level,
                    timestampMillis = entry.timestampMillis,
                    ci = ci,
                    pci = pci,
                    tac = tac,
                    earfcn = earfcn,
                    bandwidthKhz = cleanPositiveInt(entry.bandwidthKhz),
                    bands = entry.bands.filter { it > 0 }.distinct(),
                    rsrpDbm = rsrp,
                    rsrqDb = cleanUnavailableInt(entry.rsrq),
                    rssnrDb = cleanUnavailableInt(entry.rssnr),
                    rssiDbm = cleanSignalDbm(entry.rssi),
                    cqi = cleanNonNegativeInt(entry.cqi),
                    cqiTableIndex = cleanNonNegativeInt(entry.cqiTableIndex),
                    timingAdvance = cleanNonNegativeInt(entry.timingAdvance),
                )
            }

            is RawCellEntry.Wcdma -> {
                val cid = clean28BitCellId(entry.cid)
                val lac = clean16BitAreaOrCellId(entry.lac)
                val psc = cleanNonNegativeInt(entry.psc)
                val uarfcn = cleanNonNegativeInt(entry.uarfcn)
                val rscp = cleanSignalDbm(entry.dbm)
                val baseKey = buildCellBaseKey(
                    ratPrefix = CellRatType.WCDMA.keyPrefix,
                    mcc = mcc,
                    mnc = mnc,
                    globalId = cid?.toString(),
                    arfcn = uarfcn,
                    physicalId = psc,
                )
                CellTowerInfo.Wcdma(
                    cellKey = allocateKey(baseKey),
                    isRegistered = entry.isRegistered,
                    isServing = serving,
                    connectionStatus = entry.connectionStatus,
                    connectionStatusLabel = connLabel,
                    mcc = mcc,
                    mnc = mnc,
                    operatorAlphaLong = alphaLong,
                    operatorAlphaShort = alphaShort,
                    additionalPlmns = plmns,
                    signalDbm = rscp,
                    signalLevel = level,
                    timestampMillis = entry.timestampMillis,
                    cid = cid,
                    lac = lac,
                    psc = psc,
                    uarfcn = uarfcn,
                    rscpDbm = rscp,
                    ecNoDb = cleanUnavailableInt(entry.ecNo),
                )
            }

            is RawCellEntry.Gsm -> {
                val cid = clean16BitAreaOrCellId(entry.cid)
                val lac = clean16BitAreaOrCellId(entry.lac)
                val bsic = cleanNonNegativeInt(entry.bsic)
                val arfcn = cleanNonNegativeInt(entry.arfcn)
                val rssi = cleanSignalDbm(entry.rssi) ?: cleanSignalDbm(entry.dbm)
                val ber = cleanNonNegativeInt(entry.bitErrorRate)?.takeIf { it <= 7 }
                val baseKey = buildCellBaseKey(
                    ratPrefix = CellRatType.GSM.keyPrefix,
                    mcc = mcc,
                    mnc = mnc,
                    globalId = cid?.toString(),
                    arfcn = arfcn,
                    physicalId = bsic,
                )
                CellTowerInfo.Gsm(
                    cellKey = allocateKey(baseKey),
                    isRegistered = entry.isRegistered,
                    isServing = serving,
                    connectionStatus = entry.connectionStatus,
                    connectionStatusLabel = connLabel,
                    mcc = mcc,
                    mnc = mnc,
                    operatorAlphaLong = alphaLong,
                    operatorAlphaShort = alphaShort,
                    additionalPlmns = plmns,
                    signalDbm = rssi,
                    signalLevel = level,
                    timestampMillis = entry.timestampMillis,
                    cid = cid,
                    lac = lac,
                    bsic = bsic,
                    arfcn = arfcn,
                    rssiDbm = rssi,
                    bitErrorRate = ber,
                    timingAdvance = cleanNonNegativeInt(entry.timingAdvance),
                )
            }

            is RawCellEntry.Other -> {
                val normalizedType = cleanNonBlankText(entry.typeName) ?: "_"
                val baseKey = "other:$normalizedType"
                CellTowerInfo.Other(
                    cellKey = allocateKey(baseKey),
                    typeName = normalizedType,
                    summary = entry.summary.trim(),
                    isRegistered = entry.isRegistered,
                    isServing = serving,
                    connectionStatus = entry.connectionStatus,
                    connectionStatusLabel = connLabel,
                    mcc = mcc,
                    mnc = mnc,
                    operatorAlphaLong = alphaLong,
                    operatorAlphaShort = alphaShort,
                    additionalPlmns = plmns,
                    signalDbm = cleanSignalDbm(entry.dbm),
                    signalLevel = level,
                    timestampMillis = entry.timestampMillis,
                )
            }
        }
    }
}

internal fun buildCellBaseKey(
    ratPrefix: String,
    mcc: String?,
    mnc: String?,
    globalId: String?,
    arfcn: Int?,
    physicalId: Int?,
): String {
    val arfcnPart = arfcn?.toString() ?: "_"
    return if (globalId != null) {
        val mccPart = mcc ?: "_"
        val mncPart = mnc ?: "_"
        "$ratPrefix:id:${mccPart}_${mncPart}:$globalId:$arfcnPart"
    } else {
        val phyPart = physicalId?.toString() ?: "_"
        "$ratPrefix:phy:$arfcnPart:$phyPart"
    }
}

/**
 * Splits mapped cells into Serving (Primary -> Secondary -> Registered) and Neighbor lists,
 * sorting by signal strength descending with `signalDbm == null` placed at the bottom.
 */
fun partitionAndSortCells(cells: List<CellTowerInfo>): Pair<List<CellTowerInfo>, List<CellTowerInfo>> {
    val (serving, neighbors) = cells.partition { it.isServing }

    val servingComparator = compareBy<CellTowerInfo> { cell ->
        when (cell.connectionStatus) {
            CELL_CONNECTION_PRIMARY_SERVING -> 0
            CELL_CONNECTION_SECONDARY_SERVING -> 1
            else -> 2
        }
    }
        .thenBy { it.rat.sortPriority }
        .thenBy { it.signalDbm == null }
        .thenByDescending { it.signalDbm ?: Int.MIN_VALUE }
        .thenBy { it.cellKey }

    val neighborComparator = compareBy<CellTowerInfo> { it.signalDbm == null }
        .thenByDescending { it.signalDbm ?: Int.MIN_VALUE }
        .thenBy { it.rat.sortPriority }
        .thenBy { it.cellKey }

    return serving.sortedWith(servingComparator) to neighbors.sortedWith(neighborComparator)
}

fun formatCellPrimaryId(cell: CellTowerInfo): String = when (cell) {
    is CellTowerInfo.Nr -> cell.nci?.let { "NCI $it" }
        ?: cell.pci?.let { "PCI $it" }
        ?: "5G NR"
    is CellTowerInfo.Lte -> cell.ci?.let { "CI $it" }
        ?: cell.pci?.let { "PCI $it" }
        ?: "4G LTE"
    is CellTowerInfo.Wcdma -> cell.cid?.let { "CID $it" }
        ?: cell.psc?.let { "PSC $it" }
        ?: "3G WCDMA"
    is CellTowerInfo.Gsm -> cell.cid?.let { "CID $it" }
        ?: cell.bsic?.let { "BSIC $it" }
        ?: "2G GSM"
    is CellTowerInfo.Other -> cell.typeName
}

fun formatCellBands(cell: CellTowerInfo): String? = when (cell) {
    is CellTowerInfo.Nr -> cell.bands.takeIf { it.isNotEmpty() }?.joinToString(" / ") { "n$it" }
    is CellTowerInfo.Lte -> cell.bands.takeIf { it.isNotEmpty() }?.joinToString(" / ") { "B$it" }
    else -> null
}

fun formatBandwidthKhz(bandwidthKhz: Int?): String? {
    val bw = bandwidthKhz?.takeIf { it > 0 } ?: return null
    return if (bw >= 1_000) {
        val mhz = bw / 1_000.0
        if (bw % 1_000 == 0) {
            "${bw / 1_000} MHz"
        } else {
            String.format(Locale.US, "%.1f MHz", mhz)
        }
    } else {
        "$bw kHz"
    }
}

fun formatBandwidthsKhz(bandwidthsKhz: List<Int>): String? =
    bandwidthsKhz.mapNotNull(::formatBandwidthKhz)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" + ")

fun formatSignalDbm(dbm: Int?): String = dbm?.let { "$it dBm" } ?: "—"

fun formatSignalDb(db: Int?): String = db?.let { "$it dB" } ?: "—"

fun formatServingCellSummary(cell: CellTowerInfo?): String? {
    if (cell == null) return null
    val idText = formatCellPrimaryId(cell)
    val signalText = cell.signalDbm?.let { " ($it\u00A0dBm)" } ?: ""
    return "${cell.rat.shortLabel} $idText$signalText"
}

fun formatSimOverviewSummary(sim: SimSlotInfo): String {
    val carrier = sim.carrierName.ifBlank { sim.displayName }.ifBlank { sim.slotLabel }
    val network = sim.overrideNetworkTypeLabel.takeIf { it.isNotBlank() && it != "未知" }
        ?: sim.dataNetworkTypeLabel.takeIf { it.isNotBlank() && it != "未知" }
    return if (network != null) {
        "${sim.slotLabel} · $carrier · $network"
    } else {
        "${sim.slotLabel} · $carrier"
    }
}
