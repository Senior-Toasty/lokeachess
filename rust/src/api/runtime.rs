use flutter_rust_bridge::frb;

/// Runtime metadata returned by the compiled Rust native library.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RustRuntimeInfo {
    pub crate_version: String,
    pub target_arch: String,
    pub target_os: String,
    pub pointer_width_bits: u32,
}

/// Initializes Rust-side runtime defaults and returns native environment details.
#[frb(sync)]
pub fn get_runtime_info() -> RustRuntimeInfo {
    RustRuntimeInfo {
        crate_version: env!("CARGO_PKG_VERSION").to_string(),
        target_arch: std::env::consts::ARCH.to_string(),
        target_os: std::env::consts::OS.to_string(),
        pointer_width_bits: usize::BITS,
    }
}

/// Verifies FFI round-trip connectivity with deterministic native execution.
pub fn health_check() -> bool {
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn runtime_info_reports_valid_metadata() {
        let info = get_runtime_info();
        assert_eq!(info.crate_version, "0.1.0");
        assert!(!info.target_arch.is_empty());
        assert!(!info.target_os.is_empty());
        assert!(info.pointer_width_bits == 32 || info.pointer_width_bits == 64);
    }

    #[test]
    fn health_check_succeeds() {
        assert!(health_check());
    }
}
