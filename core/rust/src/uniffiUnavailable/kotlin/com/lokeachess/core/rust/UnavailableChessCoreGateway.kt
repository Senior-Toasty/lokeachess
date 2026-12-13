package com.lokeachess.core.rust

fun createChessCoreGateway(): ChessCoreGateway = UnavailableChessCoreGateway()

/**
 * Fallback gateway compiled only when native Rust/UniFFI bindings have not been generated
 * in the current build environment (e.g., containers without Cargo/NDK).
 * Reports [CoreError.BridgeUnavailable] honestly rather than faking Rust execution.
 */
class UnavailableChessCoreGateway : ChessCoreGateway {
    private val error = CoreError.BridgeUnavailable(
        detail = "Native Rust core (lokeachess_core) is not compiled in this environment; run ./scripts/build_rust_android.sh with Cargo and Android NDK.",
    )

    override suspend fun getMetadata(): Result<CoreMetadata> = Result.failure(error)

    override suspend fun verifyBridge(echoToken: String): Result<String> = Result.failure(error)

    override suspend fun describeCapability(capability: CoreCapability): Result<String> =
        Result.failure(error)
}
