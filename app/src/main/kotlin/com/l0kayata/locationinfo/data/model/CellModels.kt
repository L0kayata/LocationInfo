package com.l0kayata.locationinfo.data.model

import androidx.compose.runtime.Immutable

@Immutable
enum class CellRatType(
    val label: String,
    val shortLabel: String,
    val keyPrefix: String,
    val sortPriority: Int,
) {
    NR(label = "5G NR", shortLabel = "NR", keyPrefix = "nr", sortPriority = 0),
    LTE(label = "4G LTE", shortLabel = "LTE", keyPrefix = "lte", sortPriority = 1),
    WCDMA(label = "3G WCDMA", shortLabel = "WCDMA", keyPrefix = "wcdma", sortPriority = 2),
    GSM(label = "2G GSM", shortLabel = "GSM", keyPrefix = "gsm", sortPriority = 3),
    OTHER(label = "其他", shortLabel = "OTHER", keyPrefix = "other", sortPriority = 4),
}

@Immutable
data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val mccMnc: String,
    val countryIso: String? = null,
    val isDefaultData: Boolean = false,
    val isEmbedded: Boolean = false,
    val dataNetworkTypeLabel: String = "未知",
    val overrideNetworkTypeLabel: String = "未知",
    val serviceStateLabel: String = "未知",
    val isRoaming: Boolean = false,
    val operatorAlphaLong: String? = null,
    val duplexModeLabel: String? = null,
    val cellBandwidthsKhz: List<Int> = emptyList(),
) {
    val slotLabel: String
        get() = if (slotIndex >= 0) "SIM ${slotIndex + 1}" else "SIM"
}

@Immutable
sealed interface CellTowerInfo {
    val cellKey: String
    val rat: CellRatType
    val isRegistered: Boolean
    val isServing: Boolean
    val connectionStatus: Int
    val connectionStatusLabel: String
    val mcc: String?
    val mnc: String?
    val operatorAlphaLong: String?
    val operatorAlphaShort: String?
    val additionalPlmns: List<String>
    val signalDbm: Int?
    val signalLevel: Int
    val timestampMillis: Long

    val plmn: String?
        get() = if (!mcc.isNullOrBlank() && !mnc.isNullOrBlank()) "$mcc-$mnc" else null

    @Immutable
    data class Nr(
        override val cellKey: String,
        override val isRegistered: Boolean,
        override val isServing: Boolean,
        override val connectionStatus: Int,
        override val connectionStatusLabel: String,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val signalDbm: Int?,
        override val signalLevel: Int,
        override val timestampMillis: Long,
        val nci: Long?,
        val pci: Int?,
        val tac: Int?,
        val nrarfcn: Int?,
        val bands: List<Int> = emptyList(),
        val ssRsrpDbm: Int? = null,
        val ssRsrqDb: Int? = null,
        val ssSinrDb: Int? = null,
        val csiRsrpDbm: Int? = null,
        val csiRsrqDb: Int? = null,
        val csiSinrDb: Int? = null,
        val timingAdvanceMicros: Int? = null,
    ) : CellTowerInfo {
        override val rat: CellRatType = CellRatType.NR
    }

    @Immutable
    data class Lte(
        override val cellKey: String,
        override val isRegistered: Boolean,
        override val isServing: Boolean,
        override val connectionStatus: Int,
        override val connectionStatusLabel: String,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val signalDbm: Int?,
        override val signalLevel: Int,
        override val timestampMillis: Long,
        val ci: Int?,
        val pci: Int?,
        val tac: Int?,
        val earfcn: Int?,
        val bandwidthKhz: Int? = null,
        val bands: List<Int> = emptyList(),
        val rsrpDbm: Int? = null,
        val rsrqDb: Int? = null,
        val rssnrDb: Int? = null,
        val rssiDbm: Int? = null,
        val cqi: Int? = null,
        val cqiTableIndex: Int? = null,
        val timingAdvance: Int? = null,
    ) : CellTowerInfo {
        override val rat: CellRatType = CellRatType.LTE

        val enbId: Int?
            get() = ci?.takeIf { it >= 0 }?.ushr(8)

        val sectorId: Int?
            get() = ci?.takeIf { it >= 0 }?.and(0xFF)
    }

    @Immutable
    data class Wcdma(
        override val cellKey: String,
        override val isRegistered: Boolean,
        override val isServing: Boolean,
        override val connectionStatus: Int,
        override val connectionStatusLabel: String,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val signalDbm: Int?,
        override val signalLevel: Int,
        override val timestampMillis: Long,
        val cid: Int?,
        val lac: Int?,
        val psc: Int?,
        val uarfcn: Int?,
        val rscpDbm: Int? = null,
        val ecNoDb: Int? = null,
    ) : CellTowerInfo {
        override val rat: CellRatType = CellRatType.WCDMA

        val rncId: Int?
            get() = cid?.takeIf { it >= 0 }?.ushr(16)

        val shortCid: Int?
            get() = cid?.takeIf { it >= 0 }?.and(0xFFFF)
    }

    @Immutable
    data class Gsm(
        override val cellKey: String,
        override val isRegistered: Boolean,
        override val isServing: Boolean,
        override val connectionStatus: Int,
        override val connectionStatusLabel: String,
        override val mcc: String?,
        override val mnc: String?,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val signalDbm: Int?,
        override val signalLevel: Int,
        override val timestampMillis: Long,
        val cid: Int?,
        val lac: Int?,
        val bsic: Int?,
        val arfcn: Int?,
        val rssiDbm: Int? = null,
        val bitErrorRate: Int? = null,
        val timingAdvance: Int? = null,
    ) : CellTowerInfo {
        override val rat: CellRatType = CellRatType.GSM
    }

    @Immutable
    data class Other(
        override val cellKey: String,
        val typeName: String,
        val summary: String,
        override val isRegistered: Boolean,
        override val isServing: Boolean,
        override val connectionStatus: Int,
        override val connectionStatusLabel: String,
        override val mcc: String? = null,
        override val mnc: String? = null,
        override val operatorAlphaLong: String? = null,
        override val operatorAlphaShort: String? = null,
        override val additionalPlmns: List<String> = emptyList(),
        override val signalDbm: Int?,
        override val signalLevel: Int,
        override val timestampMillis: Long,
    ) : CellTowerInfo {
        override val rat: CellRatType = CellRatType.OTHER
    }
}

@Immutable
enum class CellRefreshStatus {
    IDLE,
    REFRESHING,
    FAILED,
    UNAVAILABLE,
}

@Immutable
data class CellSubscriptionState(
    val subscriptionId: Int,
    val simSlot: SimSlotInfo? = null,
    val servingCells: List<CellTowerInfo> = emptyList(),
    val neighborCells: List<CellTowerInfo> = emptyList(),
    val lastUpdatedAtMillis: Long? = null,
    val refreshStatus: CellRefreshStatus = CellRefreshStatus.IDLE,
    val unavailableReason: String? = null,
) {
    val allCells: List<CellTowerInfo>
        get() = servingCells + neighborCells
}
