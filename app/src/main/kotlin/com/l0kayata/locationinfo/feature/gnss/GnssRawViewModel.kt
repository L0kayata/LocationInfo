package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.data.model.GnssHardwareInfo
import com.l0kayata.locationinfo.data.model.RawMeasurementSnapshot
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@Immutable
data class GnssRawUiState(
    val isPaused: Boolean = false,
    val hardwareInfo: GnssHardwareInfo = GnssHardwareInfo(),
    val snapshot: RawMeasurementSnapshot = RawMeasurementSnapshot(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class GnssRawViewModel(
    private val gnssRepository: GnssRepository,
) : ViewModel() {

    private val isPaused = MutableStateFlow(false)
    private val latestSnapshot = MutableStateFlow(RawMeasurementSnapshot())

    private val liveCollection = isPaused.flatMapLatest { paused ->
        if (paused) {
            emptyFlow()
        } else {
            gnssRepository.observeRawMeasurements()
                .onEach { incoming ->
                    latestSnapshot.value = incoming
                }
        }
    }.onStart { emit(RawMeasurementSnapshot()) }

    val uiState: StateFlow<GnssRawUiState> = combine(
        isPaused,
        latestSnapshot,
        liveCollection,
    ) { paused, snapshot, _ ->
        GnssRawUiState(
            isPaused = paused,
            hardwareInfo = gnssRepository.hardwareInfo,
            snapshot = snapshot,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GnssRawUiState(
            hardwareInfo = gnssRepository.hardwareInfo,
        ),
    )

    fun togglePause() {
        isPaused.update { !it }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GnssRawViewModel(gnssRepository = container.gnssRepository)
            }
        }
    }
}
