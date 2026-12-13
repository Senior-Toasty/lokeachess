package com.lokeachess.core.rust

/**
 * Typed Kotlin error hierarchy mapped from UniFFI Rust errors and native bridge failures.
 */
sealed class CoreError(override val message: String) : Exception(message) {
    data class InvalidInput(val detail: String) : CoreError(detail)

    data class InvalidFen(val detail: String) : CoreError(detail)

    data class InvalidPgn(val detail: String) : CoreError(detail)

    data class IllegalMove(val detail: String) : CoreError(detail)

    data class InvalidSquare(val detail: String) : CoreError(detail)

    data class UnsupportedCapability(val capability: String) :
        CoreError("Unsupported capability: $capability")

    data class Internal(val reason: String) : CoreError(reason)

    data class BridgeUnavailable(
        val detail: String,
        override val cause: Throwable? = null,
    ) : CoreError(detail)
}
