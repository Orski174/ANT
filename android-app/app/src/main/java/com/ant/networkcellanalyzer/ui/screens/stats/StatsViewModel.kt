package com.ant.networkcellanalyzer.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ant.networkcellanalyzer.domain.model.Stats
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class StatsUiState(
    val stats: Stats? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val fromDate: LocalDate? = null,
    val toDate: LocalDate? = null,
)

/**
 * ViewModel for the statistics screen.
 * Loads stats from the server and allows date-range filtering.
 */
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: CellDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState(isLoading = true))
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    private val iso8601 = DateTimeFormatter.ISO_DATE_TIME

    init {
        loadStats()
    }

    fun loadStats(from: LocalDate? = null, to: LocalDate? = null) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, fromDate = from, toDate = to)
            val fromIso = from?.atStartOfDay(ZoneOffset.UTC)?.format(iso8601)
            val toIso = to?.atTime(23, 59, 59)?.atOffset(ZoneOffset.UTC)?.format(iso8601)
            repository.fetchStats(fromIso, toIso)
                .onSuccess { stats ->
                    _uiState.value = _uiState.value.copy(stats = stats, isLoading = false)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(isLoading = false, error = err.message ?: "Unknown error")
                }
        }
    }
}
