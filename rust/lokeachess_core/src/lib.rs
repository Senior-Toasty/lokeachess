pub mod capabilities;
pub mod error;

pub use capabilities::{CoreCapability, CoreMetadata};
pub use error::LokeachessCoreError;

uniffi::setup_scaffolding!();

/// Entry point object exposed to Kotlin via UniFFI.
///
/// Phase 1 establishes lifecycle, metadata inspection, and typed error propagation.
/// Domain modules for chess rules, puzzles, and analysis will attach here in Phases 2-4.
#[derive(Debug, Default, uniffi::Object)]
pub struct LokeachessCore;

#[uniffi::export]
impl LokeachessCore {
    #[uniffi::constructor]
    pub fn new() -> Self {
        Self
    }

    pub fn metadata(&self) -> CoreMetadata {
        CoreMetadata {
            crate_name: env!("CARGO_PKG_NAME").to_string(),
            crate_version: env!("CARGO_PKG_VERSION").to_string(),
            uniffi_contract: "0.28".to_string(),
            planned_capabilities: CoreCapability::all(),
        }
    }

    pub fn verify_bridge(&self, echo_token: String) -> Result<String, LokeachessCoreError> {
        let trimmed = echo_token.trim();
        if trimmed.is_empty() {
            return Err(LokeachessCoreError::InvalidInput {
                detail: "Bridge verification token must not be empty.".to_string(),
            });
        }

        Ok(format!(
            "{}:{}|{}",
            env!("CARGO_PKG_NAME"),
            env!("CARGO_PKG_VERSION"),
            trimmed
        ))
    }

    pub fn describe_capability(
        &self,
        capability: CoreCapability,
    ) -> Result<String, LokeachessCoreError> {
        let description = match capability {
            CoreCapability::ChessRules => {
                "chess_rules: reserved for Phase 2 legal move generation and variant state"
            }
            CoreCapability::PuzzleProcessing => {
                "puzzle_processing: reserved for Phase 4 puzzle validation and filtering"
            }
            CoreCapability::GameAnalysis => {
                "game_analysis: reserved for Phase 3 PGN/evaluation aggregation (Stockfish stays native C++)"
            }
        };
        Ok(description.to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn metadata_reports_crate_and_capabilities() {
        let core = LokeachessCore::new();
        let meta = core.metadata();

        assert_eq!(meta.crate_name, "lokeachess_core");
        assert_eq!(meta.crate_version, env!("CARGO_PKG_VERSION"));
        assert_eq!(meta.uniffi_contract, "0.28");
        assert_eq!(
            meta.planned_capabilities,
            vec![
                CoreCapability::ChessRules,
                CoreCapability::PuzzleProcessing,
                CoreCapability::GameAnalysis,
            ]
        );
    }

    #[test]
    fn verify_bridge_returns_formatted_echo_for_valid_token() {
        let core = LokeachessCore::new();
        let response = core
            .verify_bridge("  phase1-probe  ".to_string())
            .expect("non-empty token should succeed");

        assert_eq!(response, "lokeachess_core:0.1.0|phase1-probe");
    }

    #[test]
    fn verify_bridge_rejects_blank_token_with_typed_error() {
        let core = LokeachessCore::new();
        let err = core
            .verify_bridge("   ".to_string())
            .expect_err("blank token should return InvalidInput");

        assert_eq!(
            err,
            LokeachessCoreError::InvalidInput {
                detail: "Bridge verification token must not be empty.".to_string(),
            }
        );
    }

    #[test]
    fn describe_capability_returns_expected_identifier_prefix() {
        let core = LokeachessCore::new();
        for capability in CoreCapability::all() {
            let desc = core
                .describe_capability(capability)
                .expect("all declared capabilities should be describable");
            assert!(
                desc.starts_with(capability.identifier()),
                "description '{desc}' must start with '{}'",
                capability.identifier()
            );
        }
    }
}
