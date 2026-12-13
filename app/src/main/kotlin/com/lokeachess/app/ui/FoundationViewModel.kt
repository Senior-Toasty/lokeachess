package com.lokeachess.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lokeachess.core.rust.ChessCoreGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FoundationViewModel(
    private val chessCoreGateway: ChessCoreGateway,
) : ViewModel() {

    private val _uiState = MutableStateFlow<FoundationUiState>(FoundationUiState.Loading)
    val uiState: StateFlow<FoundationUiState> = _uiState.asStateFlow()

    init {
        loadCoreState()
    }

    fun loadCoreState() {
        viewModelScope.launch {
            _uiState.value = FoundationUiState.Loading
            val metadataResult = chessCoreGateway.getMetadata()
            val metadata = metadataResult.getOrElse { error ->
                _uiState.value = FoundationUiState.Error(
                    message = error.message ?: "Failed to inspect Rust core",
                )
                return@launch
            }

            val notes = buildMap {
                for (capability in metadata.plannedCapabilities) {
                    val note = chessCoreGateway.describeCapability(capability).getOrNull()
                    if (note != null) {
                        put(capability.label, note)
                    }
                }
            }

            _uiState.value = FoundationUiState.Ready(
                metadata = metadata,
                bridgeVerification = null,
                capabilityNotes = notes,
            )
        }
    }

    fun verifyBridge() {
        val current = _uiState.value as? FoundationUiState.Ready ?: return
        viewModelScope.launch {
            val result = chessCoreGateway.verifyBridge(echoToken = "phase-1-uniffi")
            result.onSuccess { response ->
                _uiState.value = current.copy(bridgeVerification = response)
            }.onFailure { error ->
                _uiState.value = FoundationUiState.Error(
                    message = error.message ?: "Bridge verification failed",
                )
            }
        }
    }

    companion object {
        fun factory(chessCoreGateway: ChessCoreGateway): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(FoundationViewModel::class.java)) {
                        return FoundationViewModel(chessCoreGateway) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
