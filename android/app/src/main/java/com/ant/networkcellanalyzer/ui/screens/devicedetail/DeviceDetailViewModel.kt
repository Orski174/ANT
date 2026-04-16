package com.ant.networkcellanalyzer.ui.screens.devicedetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ant.networkcellanalyzer.domain.model.DeviceTimeseries
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DeviceDetailUiState(
    val deviceId: String = "",
    val timeseries: DeviceTimeseries? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val selectedHours: Int = 24,
)

@HiltViewModel
class DeviceDetailViewModel @Inject constructor(
    private val repository: CellDataRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val deviceId: String = checkNotNull(savedStateHandle["deviceId"])

    private val _uiState = MutableStateFlow(DeviceDetailUiState(deviceId = deviceId, isLoading = true))
    val uiState: StateFlow<DeviceDetailUiState> = _uiState.asStateFlow()

    init {
        load(_uiState.value.selectedHours)
    }

    fun load(hours: Int = _uiState.value.selectedHours) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, selectedHours = hours)
            repository.fetchTimeseries(deviceId = deviceId, hours = hours)
                .onSuccess { ts ->
                    _uiState.value = _uiState.value.copy(timeseries = ts, isLoading = false)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(isLoading = false, error = err.message ?: "Unknown error")
                }
        }
    }
}
