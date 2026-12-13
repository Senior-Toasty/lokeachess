package com.lokeachess.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lokeachess.app.R

@Composable
fun FoundationRoute(
    viewModel: FoundationViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    FoundationScreen(
        uiState = uiState,
        onVerifyBridge = viewModel::verifyBridge,
        onRetry = viewModel::loadCoreState,
        modifier = modifier,
    )
}

@Composable
fun FoundationScreen(
    uiState: FoundationUiState,
    onVerifyBridge: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.foundation_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = stringResource(R.string.foundation_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when (uiState) {
                FoundationUiState.Loading -> {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.rust_core_loading),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                is FoundationUiState.Error -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Button(onClick = onRetry) {
                                Text(text = stringResource(R.string.rust_core_verify_button))
                            }
                        }
                    }
                }

                is FoundationUiState.Ready -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.rust_core_section_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${uiState.metadata.crateName} v${uiState.metadata.crateVersion}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = "UniFFI contract ${uiState.metadata.uniffiContract}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            uiState.bridgeVerification?.let { verified ->
                                Text(
                                    text = verified,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Button(onClick = onVerifyBridge) {
                                Text(text = stringResource(R.string.rust_core_verify_button))
                            }
                        }
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.rust_core_capabilities_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            uiState.capabilityNotes.forEach { (label, description) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
