package com.lokeachess.core.rust

/**
 * Metadata describing the native Rust core module and UniFFI contract.
 */
data class CoreMetadata(
    val crateName: String,
    val crateVersion: String,
    val uniffiContract: String,
    val plannedCapabilities: List<CoreCapability>,
)
