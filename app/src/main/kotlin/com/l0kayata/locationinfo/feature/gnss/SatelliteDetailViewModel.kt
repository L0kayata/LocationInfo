package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.data.model.GnssConstellation
import com.l0kayata.locationinfo.data.model.SatelliteSignalInfo
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

@Immutable
data class SatelliteDetailUiState(
    val constellationType: Int,
    val constellation: GnssConstellation = GnssConstellation.fromType(constellationType),
    val svid: Int,
    val isCurrentlyVisible: Boolean = false,
    val signals: List<SatelliteSignalInfo> = emptyList(),
    val updatedAtMillis: Long? = null,
) {
    val primarySignal: SatelliteSignalInfo?
        get() = signals.firstOrNull()

    val anyUsedInFix: Boolean
        get() = signals.any { it.usedInFix }

    val hasEphemeris: Boolean
        get() = signals.any { it.hasEphemeris }

    val hasAlmanac: Boolean
        get() = signals.any { it.hasAlmanac }
}

class SatelliteDetailViewModel(
    private val constellationType: Int,
    private val svid: Int,
    gnssRepository: GnssRepository,
) : ViewModel() {

    private val initialState = SatelliteDetailUiState(
        constellationType = constellationType,
        svid = svid,
    )

    val uiState: StateFlow<SatelliteDetailUiState> = gnssRepository.gnssStatus
        .scan(initialState) { previous, status ->
            val matching = status.signals
                .filter { it.constellationType == constellationType && it.svid == svid }
                .sortedWith(
                    compareBy<SatelliteSignalInfo> { it.carrierFrequencyHz ?: Float.MAX_VALUE }
                        .thenByDescending { it.cn0DbHz },
                )

            if (matching.isNotEmpty()) {
                SatelliteDetailUiState(
                    constellationType = constellationType,
                    svid = svid,
                    isCurrentlyVisible = true,
                    signals = matching,
                    updatedAtMillis = status.updatedAtMillis,
                )
            } else {
                previous.copy(
                    isCurrentlyVisible = false,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = initialState,
        )

    companion object {
        fun factory(
            container: AppContainer,
            constellationType: Int,
            svid: Int,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SatelliteDetailViewModel(
                    constellationType = constellationType,
                    svid = svid,
                    gnssRepository = container.gnssRepository,
                )
            }
        }
    }
}
