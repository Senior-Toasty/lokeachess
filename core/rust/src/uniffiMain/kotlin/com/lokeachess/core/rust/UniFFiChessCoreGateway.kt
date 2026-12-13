package com.lokeachess.core.rust

import com.lokeachess.rust.uniffi.CoreCapability as UniffiCoreCapability
import com.lokeachess.rust.uniffi.CoreMetadata as UniffiCoreMetadata
import com.lokeachess.rust.uniffi.LokeachessCore
import com.lokeachess.rust.uniffi.LokeachessCoreException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun createChessCoreGateway(): ChessCoreGateway = UniFFiChessCoreGateway()

/**
 * UniFFI-backed implementation of [ChessCoreGateway].
 */
class UniFFiChessCoreGateway(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ChessCoreGateway {

    private val coreLock = Any()
    private var coreInstance: LokeachessCore? = null

    override suspend fun getMetadata(): Result<CoreMetadata> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.metadata().toDomain()
        }
    }

    override suspend fun verifyBridge(echoToken: String): Result<String> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.verifyBridge(echoToken)
        }
    }

    override suspend fun describeCapability(capability: CoreCapability): Result<String> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.describeCapability(capability.toUniffi())
            }
        }

    private inline fun <T> runBridgeCall(block: (LokeachessCore) -> T): Result<T> =
        try {
            val core = synchronized(coreLock) {
                coreInstance ?: LokeachessCore().also { coreInstance = it }
            }
            Result.success(block(core))
        } catch (ex: LokeachessCoreException) {
            Result.failure(ex.toDomain())
        } catch (err: UnsatisfiedLinkError) {
            Result.failure(
                CoreError.BridgeUnavailable(
                    detail = "Native Rust library 'lokeachess_core' failed to load: ${err.message}",
                    cause = err,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(
                CoreError.Internal(
                    reason = t.message ?: "Unexpected failure across UniFFI bridge",
                ),
            )
        }
}

internal fun UniffiCoreCapability.toDomain(): CoreCapability = when (this) {
    UniffiCoreCapability.CHESS_RULES -> CoreCapability.CHESS_RULES
    UniffiCoreCapability.PUZZLE_PROCESSING -> CoreCapability.PUZZLE_PROCESSING
    UniffiCoreCapability.GAME_ANALYSIS -> CoreCapability.GAME_ANALYSIS
}

internal fun CoreCapability.toUniffi(): UniffiCoreCapability = when (this) {
    CoreCapability.CHESS_RULES -> UniffiCoreCapability.CHESS_RULES
    CoreCapability.PUZZLE_PROCESSING -> UniffiCoreCapability.PUZZLE_PROCESSING
    CoreCapability.GAME_ANALYSIS -> UniffiCoreCapability.GAME_ANALYSIS
}

internal fun UniffiCoreMetadata.toDomain(): CoreMetadata = CoreMetadata(
    crateName = crateName,
    crateVersion = crateVersion,
    uniffiContract = uniffiContract,
    plannedCapabilities = plannedCapabilities.map { it.toDomain() },
)

internal fun LokeachessCoreException.toDomain(): CoreError = when (this) {
    is LokeachessCoreException.InvalidInput -> CoreError.InvalidInput(detail)
    is LokeachessCoreException.UnsupportedCapability -> CoreError.UnsupportedCapability(capability)
    is LokeachessCoreException.Internal -> CoreError.Internal(reason)
}
