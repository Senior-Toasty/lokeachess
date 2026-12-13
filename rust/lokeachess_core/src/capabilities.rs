/// Architectural domain capabilities planned for the Rust core.
///
/// Chess rule evaluation, puzzle verification, and move-tree preprocessing live here
/// in later phases, while Stockfish remains native C++ via its own engine process.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum CoreCapability {
    ChessRules,
    PuzzleProcessing,
    GameAnalysis,
}

impl CoreCapability {
    pub fn all() -> Vec<Self> {
        vec![
            Self::ChessRules,
            Self::PuzzleProcessing,
            Self::GameAnalysis,
        ]
    }

    pub fn identifier(self) -> &'static str {
        match self {
            Self::ChessRules => "chess_rules",
            Self::PuzzleProcessing => "puzzle_processing",
            Self::GameAnalysis => "game_analysis",
        }
    }
}

/// Metadata describing the compiled Rust core and UniFFI contract.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CoreMetadata {
    pub crate_name: String,
    pub crate_version: String,
    pub uniffi_contract: String,
    pub planned_capabilities: Vec<CoreCapability>,
}
