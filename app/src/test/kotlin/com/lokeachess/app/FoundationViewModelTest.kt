package com.lokeachess.app

import com.lokeachess.app.ui.FoundationUiState
import com.lokeachess.app.ui.FoundationViewModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.CoreCapability
import com.lokeachess.core.rust.CoreError
import com.lokeachess.core.rust.CoreMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FoundationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadCoreStatePopulatesMetadataAndCapabilityNotes() = runTest(testDispatcher) {
        val gateway = StubGateway(
            metadataResult = Result.success(
                CoreMetadata(
                    crateName = "lokeachess_core",
                    crateVersion = "0.1.0",
                    uniffiContract = "0.28",
                    plannedCapabilities = listOf(CoreCapability.CHESS_RULES),
                ),
            ),
            verifyResult = Result.success("lokeachess_core:0.1.0|phase-1-uniffi"),
        )

        val viewModel = FoundationViewModel(gateway)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is FoundationUiState.Ready)
        val ready = state as FoundationUiState.Ready
        assertEquals("lokeachess_core", ready.metadata.crateName)
        assertEquals(
            "chess_rules: ready",
            ready.capabilityNotes[CoreCapability.CHESS_RULES.label],
        )

        viewModel.verifyBridge()
        advanceUntilIdle()

        val verifiedState = viewModel.uiState.value as FoundationUiState.Ready
        assertEquals("lokeachess_core:0.1.0|phase-1-uniffi", verifiedState.bridgeVerification)
    }

    @Test
    fun loadCoreStateSurfacesErrorWhenBridgeIsUnavailable() = runTest(testDispatcher) {
        val gateway = StubGateway(
            metadataResult = Result.failure(CoreError.BridgeUnavailable("native library missing")),
            verifyResult = Result.failure(CoreError.BridgeUnavailable("native library missing")),
        )

        val viewModel = FoundationViewModel(gateway)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(FoundationUiState.Error("native library missing"), state)
    }

    private class StubGateway(
        private val metadataResult: Result<CoreMetadata>,
        private val verifyResult: Result<String>,
    ) : ChessCoreGateway {
        override suspend fun getMetadata(): Result<CoreMetadata> = metadataResult

        override suspend fun verifyBridge(echoToken: String): Result<String> = verifyResult

        override suspend fun describeCapability(capability: CoreCapability): Result<String> =
            Result.success("${capability.id}: ready")

        override suspend fun getStandardStartFen() =
            Result.failure<String>(CoreError.UnsupportedCapability("test"))

        override suspend fun inspectPosition(fen: String) =
            Result.failure<com.lokeachess.core.rust.ChessPositionSnapshot>(
                CoreError.UnsupportedCapability("test"),
            )

        override suspend fun applyMove(
            fen: String,
            fromSquare: String,
            toSquare: String,
            promotion: com.lokeachess.core.rust.ChessPieceRole?,
        ) = Result.failure<com.lokeachess.core.rust.AppliedMoveModel>(
            CoreError.UnsupportedCapability("test"),
        )

        override suspend fun applyUciMove(fen: String, uci: String) =
            Result.failure<com.lokeachess.core.rust.AppliedMoveModel>(
                CoreError.UnsupportedCapability("test"),
            )

        override suspend fun replayGameLine(initialFen: String?, movesUci: List<String>) =
            Result.failure<com.lokeachess.core.rust.GameReplayModel>(
                CoreError.UnsupportedCapability("test"),
            )

        override suspend fun parsePgn(pgn: String) =
            Result.failure<com.lokeachess.core.rust.ParsedPgnModel>(
                CoreError.UnsupportedCapability("test"),
            )

        override suspend fun exportPgn(
            headers: List<com.lokeachess.core.rust.PgnHeaderModel>,
            initialFen: String?,
            movesUci: List<String>,
            resultOverride: String?,
        ) = Result.failure<String>(CoreError.UnsupportedCapability("test"))
    }
}
