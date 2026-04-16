package com.ant.networkcellanalyzer.ui.screens.monitor

import android.annotation.SuppressLint
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ant.networkcellanalyzer.data.local.CellDataCollector
import com.ant.networkcellanalyzer.domain.model.CellMeasurement
import com.ant.networkcellanalyzer.domain.repository.CellDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MonitorUiState(
    val measurement: CellMeasurement? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val lastSubmitSuccess: Boolean? = null,
)

/**
 * ViewModel for the real-time monitoring screen.
 *
 * Polls [CellDataCollector] every 10 seconds, updates UI state,
 * and submits each measurement to the server via [CellDataRepository].
 */
@HiltViewModel
class MonitorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: CellDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MonitorUiState(isLoading = true))
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    private val collector = CellDataCollector(context)

    init {
        startPolling()
    }

    @SuppressLint("MissingPermission")
    private fun startPolling() {
        viewModelScope.launch {
            while (isActive) {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null)
                val measurement = collector.collect()
                if (measurement != null) {
                    _uiState.value = _uiState.value.copy(measurement = measurement, isLoading = false)
                    // Submit to server in a separate coroutine so UI isn't blocked
                    launch {
                        val result = repository.submitMeasurement(measurement)
                        _uiState.value = _uiState.value.copy(lastSubmitSuccess = result.isSuccess)
                    }
                } else {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Unable to read cell info. Check location permissions.",
                    )
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val measurement = collector.collect()
            if (measurement != null) {
                _uiState.value = _uiState.value.copy(measurement = measurement, isLoading = false)
                launch {
                    val result = repository.submitMeasurement(measurement)
                    _uiState.value = _uiState.value.copy(lastSubmitSuccess = result.isSuccess)
                }
            } else {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "Unable to read cell info. Check location permissions.",
                )
            }
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 3_000L
    }
}
