package com.ant.networkcellanalyzer.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ant.networkcellanalyzer.domain.model.MeasurementRecord
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val measurements: List<MeasurementRecord> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repository: CellDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState(isLoading = true))
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            repository.fetchMeasurements(limit = 200)
                .onSuccess { items ->
                    _uiState.value = HistoryUiState(measurements = items, isLoading = false)
                }
                .onFailure { err ->
                    _uiState.value = HistoryUiState(isLoading = false, error = err.message ?: "Unknown error")
                }
        }
    }
}
