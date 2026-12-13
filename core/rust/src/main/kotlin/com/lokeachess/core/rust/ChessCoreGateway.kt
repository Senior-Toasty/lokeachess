package com.lokeachess.core.rust

/**
 * Clean Kotlin gateway abstracting the UniFFI Rust core for the Android application.
 */
interface ChessCoreGateway {
    suspend fun getMetadata(): Result<CoreMetadata>

    suspend fun verifyBridge(echoToken: String): Result<String>

    suspend fun describeCapability(capability: CoreCapability): Result<String>
}
