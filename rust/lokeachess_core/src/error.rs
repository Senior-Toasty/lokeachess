use thiserror::Error;

/// Typed error surface exported across the UniFFI Kotlin-Rust boundary.
#[derive(Debug, Clone, PartialEq, Eq, Error, uniffi::Error)]
pub enum LokeachessCoreError {
    #[error("Invalid input: {detail}")]
    InvalidInput { detail: String },

    #[error("Unsupported capability: {capability}")]
    UnsupportedCapability { capability: String },

    #[error("Internal core failure: {reason}")]
    Internal { reason: String },
}
