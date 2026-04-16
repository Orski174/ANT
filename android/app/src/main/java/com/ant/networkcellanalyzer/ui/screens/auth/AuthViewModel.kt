package com.ant.networkcellanalyzer.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ant.networkcellanalyzer.data.auth.AuthManager
import com.ant.networkcellanalyzer.data.remote.api.CellAnalyzerApiService
import com.ant.networkcellanalyzer.data.remote.dto.RegisterRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val isLoggedIn: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val api: CellAnalyzerApiService,
    private val authManager: AuthManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState(isLoggedIn = authManager.isLoggedIn))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun login(username: String, password: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { api.login(username, password) }
                .onSuccess { resp ->
                    authManager.token = resp.accessToken
                    _uiState.value = AuthUiState(isLoggedIn = true)
                }
                .onFailure { e ->
                    _uiState.value = AuthUiState(error = e.message ?: "Login failed")
                }
        }
    }

    fun register(username: String, email: String, password: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { api.register(RegisterRequest(username, email, password)) }
                .onSuccess { resp ->
                    if (resp.isSuccessful) {
                        login(username, password)
                    } else {
                        _uiState.value = AuthUiState(error = "Registration failed: ${resp.code()}")
                    }
                }
                .onFailure { e ->
                    _uiState.value = AuthUiState(error = e.message ?: "Registration failed")
                }
        }
    }

    fun logout() {
        authManager.logout()
        _uiState.value = AuthUiState(isLoggedIn = false)
    }
}
