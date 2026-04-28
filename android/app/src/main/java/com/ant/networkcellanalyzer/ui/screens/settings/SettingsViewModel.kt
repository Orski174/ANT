package com.ant.networkcellanalyzer.ui.screens.settings

import androidx.lifecycle.ViewModel
import com.ant.networkcellanalyzer.BuildConfig
import com.ant.networkcellanalyzer.data.remote.ServerConfigManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

data class SettingsUiState(
    val serverUrl: String = "",
    val saved: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val serverConfig: ServerConfigManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(serverUrl = serverConfig.baseUrl))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun onUrlChange(url: String) {
        _uiState.value = _uiState.value.copy(serverUrl = url, saved = false)
    }

    fun saveUrl() {
        serverConfig.baseUrl = _uiState.value.serverUrl
        _uiState.value = _uiState.value.copy(serverUrl = serverConfig.baseUrl, saved = true)
    }

    fun resetUrl() {
        serverConfig.reset()
        _uiState.value = SettingsUiState(serverUrl = serverConfig.baseUrl)
    }
}
