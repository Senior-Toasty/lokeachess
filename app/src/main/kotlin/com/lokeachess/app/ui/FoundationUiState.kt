package com.lokeachess.app.ui

import com.lokeachess.core.rust.CoreMetadata

sealed interface FoundationUiState {
    data object Loading : FoundationUiState

    data class Ready(
        val metadata: CoreMetadata,
        val bridgeVerification: String?,
        val capabilityNotes: Map<String, String>,
    ) : FoundationUiState

    data class Error(
        val message: String,
    ) : FoundationUiState
}
