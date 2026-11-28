package com.l0kayata.locationinfo.feature.gnss

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0kayata.locationinfo.data.model.NmeaRecord
import com.l0kayata.locationinfo.data.repository.GnssRepository
import com.l0kayata.locationinfo.di.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update

@Immutable
enum class NmeaSentenceFilter(val code: String?) {
    ALL(null),
    GGA("GGA"),
    RMC("RMC"),
    GSA("GSA"),
    GSV("GSV"),
    VTG("VTG"),
    OTHER("OTHER");

    fun matches(record: NmeaRecord): Boolean = when (this) {
        ALL -> true
        OTHER -> record.sentenceType !in KNOWN_CODES
        else -> record.sentenceType == code
    }

    companion object {
        private val KNOWN_CODES = setOf("GGA", "RMC", "GSA", "GSV", "VTG")
    }
}

@Immutable
data class NmeaStreamUiState(
    val isPaused: Boolean = false,
    val selectedFilter: NmeaSentenceFilter = NmeaSentenceFilter.ALL,
    val totalBufferedCount: Int = 0,
    val visibleRecords: List<NmeaRecord> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class NmeaStreamViewModel(
    private val gnssRepository: GnssRepository,
    private val maxBufferSize: Int = DEFAULT_MAX_BUFFER_SIZE,
    private val uiThrottleMillis: Long = DEFAULT_UI_THROTTLE_MILLIS,
) : ViewModel() {

    private val isPaused = MutableStateFlow(false)
    private val selectedFilter = MutableStateFlow(NmeaSentenceFilter.ALL)

    private val bufferLock = Any()
    private val ringBuffer = ArrayDeque<NmeaRecord>(maxBufferSize)
    private val bufferSnapshot = MutableStateFlow<List<NmeaRecord>>(emptyList())

    private val liveIngestion: Flow<Unit> = isPaused.flatMapLatest { paused ->
        if (paused) {
            emptyFlow()
        } else {
            gnssRepository.observeNmeaStream()
                .onEach { record ->
                    synchronized(bufferLock) {
                        if (ringBuffer.size >= maxBufferSize) {
                            ringBuffer.removeLast()
                        }
                        ringBuffer.addFirst(record)
                    }
                }
                .conflate()
                .transform {
                    val snapshot = synchronized(bufferLock) { ringBuffer.toList() }
                    bufferSnapshot.value = snapshot
                    emit(Unit)
                    if (uiThrottleMillis > 0L) {
                        delay(uiThrottleMillis)
                    }
                }
        }
    }

    val uiState: StateFlow<NmeaStreamUiState> = combine(
        isPaused,
        selectedFilter,
        bufferSnapshot,
        liveIngestion.onStart { emit(Unit) },
    ) { paused, filter, records, _ ->
        NmeaStreamUiState(
            isPaused = paused,
            selectedFilter = filter,
            totalBufferedCount = records.size,
            visibleRecords = if (filter == NmeaSentenceFilter.ALL) {
                records
            } else {
                records.filter(filter::matches)
            },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NmeaStreamUiState(),
    )

    fun togglePause() {
        isPaused.update { !it }
    }

    fun selectFilter(filter: NmeaSentenceFilter) {
        selectedFilter.value = filter
    }

    fun clear() {
        synchronized(bufferLock) {
            ringBuffer.clear()
        }
        bufferSnapshot.value = emptyList()
    }

    companion object {
        const val DEFAULT_MAX_BUFFER_SIZE = 200
        const val DEFAULT_UI_THROTTLE_MILLIS = 250L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                NmeaStreamViewModel(gnssRepository = container.gnssRepository)
            }
        }
    }
}
