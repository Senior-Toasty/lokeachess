pub mod capabilities;
pub mod chess;
pub mod error;

pub use capabilities::{CoreCapability, CoreMetadata};
pub use chess::engine::{
    apply_move_squares, apply_uci_move, apply_variant_move_squares, apply_variant_uci_move,
    export_pgn_game, export_variant_pgn_game, inspect_position, inspect_variant_position,
    parse_pgn_game, parse_variant_pgn_game, premove_targets, replay_game_line,
    replay_variant_game_line, variant_start_fen, STANDARD_START_FEN,
};
pub use chess::types::{
    AppliedMoveResult, BoardPiece, ChessColor, ChessPiece, ChessVariant, DrawReason, GameOutcome,
    GameReplayResult, LegalMoveInfo, ParsedPgnGame, PgnHeader, PieceRole, PocketPiece,
    PositionSnapshot, PremoveStep, PremoveTarget,
};
pub use error::LokeachessCoreError;

uniffi::setup_scaffolding!();

/// Entry point object exposed to Kotlin via UniFFI.
///
/// Phase 1 established lifecycle, metadata inspection, and typed error propagation.
/// Phase 2 exposes authoritative chess rules, FEN/PGN parsing/export, and line replay via `shakmaty`.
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
                "chess_rules: active via shakmaty (legal moves, castling, en passant, promotion, draws, FEN/PGN)"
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

    pub fn standard_start_fen(&self) -> String {
        STANDARD_START_FEN.to_string()
    }

    pub fn variant_start_fen(
        &self,
        variant: ChessVariant,
        seed: u64,
    ) -> Result<String, LokeachessCoreError> {
        variant_start_fen(variant, seed)
    }

    pub fn inspect_position(&self, fen: String) -> Result<PositionSnapshot, LokeachessCoreError> {
        inspect_position(&fen)
    }

    pub fn inspect_variant_position(
        &self,
        variant: ChessVariant,
        fen: String,
    ) -> Result<PositionSnapshot, LokeachessCoreError> {
        inspect_variant_position(variant, &fen)
    }

    pub fn premove_targets(
        &self,
        variant: ChessVariant,
        fen: String,
        from_square: String,
        assumed: Vec<PremoveStep>,
    ) -> Result<Vec<PremoveTarget>, LokeachessCoreError> {
        premove_targets(variant, &fen, &from_square, assumed)
    }

    pub fn apply_move_squares(
        &self,
        fen: String,
        from_square: String,
        to_square: String,
        promotion: Option<PieceRole>,
    ) -> Result<AppliedMoveResult, LokeachessCoreError> {
        apply_move_squares(&fen, &from_square, &to_square, promotion)
    }

    pub fn apply_variant_move_squares(
        &self,
        variant: ChessVariant,
        fen: String,
        from_square: String,
        to_square: String,
        promotion: Option<PieceRole>,
    ) -> Result<AppliedMoveResult, LokeachessCoreError> {
        apply_variant_move_squares(variant, &fen, &from_square, &to_square, promotion)
    }

    pub fn apply_uci_move(
        &self,
        fen: String,
        uci: String,
    ) -> Result<AppliedMoveResult, LokeachessCoreError> {
        apply_uci_move(&fen, &uci)
    }

    pub fn apply_variant_uci_move(
        &self,
        variant: ChessVariant,
        fen: String,
        uci: String,
    ) -> Result<AppliedMoveResult, LokeachessCoreError> {
        apply_variant_uci_move(variant, &fen, &uci)
    }

    pub fn replay_game_line(
        &self,
        initial_fen: Option<String>,
        moves_uci: Vec<String>,
    ) -> Result<GameReplayResult, LokeachessCoreError> {
        replay_game_line(initial_fen.as_deref(), &moves_uci)
    }

    pub fn replay_variant_game_line(
        &self,
        variant: ChessVariant,
        initial_fen: Option<String>,
        moves_uci: Vec<String>,
    ) -> Result<GameReplayResult, LokeachessCoreError> {
        replay_variant_game_line(variant, initial_fen.as_deref(), &moves_uci)
    }

    pub fn parse_pgn(&self, pgn: String) -> Result<ParsedPgnGame, LokeachessCoreError> {
        parse_pgn_game(&pgn)
    }

    pub fn parse_variant_pgn(
        &self,
        variant: ChessVariant,
        pgn: String,
    ) -> Result<ParsedPgnGame, LokeachessCoreError> {
        parse_variant_pgn_game(variant, &pgn)
    }

    pub fn export_pgn(
        &self,
        headers: Vec<PgnHeader>,
        initial_fen: Option<String>,
        moves_uci: Vec<String>,
        result_override: Option<String>,
    ) -> Result<String, LokeachessCoreError> {
        export_pgn_game(
            &headers,
            initial_fen.as_deref(),
            &moves_uci,
            result_override.as_deref(),
        )
    }

    pub fn export_variant_pgn(
        &self,
        variant: ChessVariant,
        headers: Vec<PgnHeader>,
        initial_fen: Option<String>,
        moves_uci: Vec<String>,
        result_override: Option<String>,
    ) -> Result<String, LokeachessCoreError> {
        export_variant_pgn_game(
            variant,
            &headers,
            initial_fen.as_deref(),
            &moves_uci,
            result_override.as_deref(),
        )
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

    #[test]
    fn starting_position_has_20_legal_moves_and_ongoing_status() {
        let core = LokeachessCore::new();
        let snap = core
            .inspect_position(STANDARD_START_FEN.to_string())
            .expect("starting FEN should be valid");

        assert_eq!(snap.turn, ChessColor::White);
        assert_eq!(snap.legal_moves.len(), 20);
        assert_eq!(snap.pieces.len(), 32);
        assert!(!snap.is_check);
        assert!(!snap.is_checkmate);
        assert!(!snap.is_stalemate);
        assert_eq!(snap.castling_rights, "KQkq");
        assert_eq!(snap.outcome, GameOutcome::Ongoing);
    }

    #[test]
    fn invalid_fen_and_illegal_moves_return_typed_errors() {
        let core = LokeachessCore::new();

        let fen_err = core
            .inspect_position("invalid fen".to_string())
            .expect_err("invalid FEN must fail");
        assert!(matches!(fen_err, LokeachessCoreError::InvalidFen { .. }));

        let move_err = core
            .apply_move_squares(
                STANDARD_START_FEN.to_string(),
                "e2".to_string(),
                "e5".to_string(),
                None,
            )
            .expect_err("e2e5 must be illegal");
        assert!(matches!(move_err, LokeachessCoreError::IllegalMove { .. }));

        let sq_err = core
            .apply_move_squares(
                STANDARD_START_FEN.to_string(),
                "z9".to_string(),
                "e4".to_string(),
                None,
            )
            .expect_err("z9 must fail square validation");
        assert!(matches!(sq_err, LokeachessCoreError::InvalidSquare { .. }));
    }

    #[test]
    fn fools_mate_detects_checkmate_and_winner() {
        let core = LokeachessCore::new();
        let replay = core
            .replay_game_line(
                None,
                vec![
                    "f2f3".to_string(),
                    "e7e5".to_string(),
                    "g2g4".to_string(),
                    "d8h4".to_string(),
                ],
            )
            .expect("fools mate should replay");

        assert!(replay.current_position.is_check);
        assert!(replay.current_position.is_checkmate);
        assert!(replay.current_position.legal_moves.is_empty());
        assert_eq!(
            replay.current_position.outcome,
            GameOutcome::Checkmate {
                winner: ChessColor::Black
            }
        );
        assert_eq!(replay.applied_moves.last().unwrap().san, "Qh4#");
    }

    #[test]
    fn stalemate_and_insufficient_material_are_detected() {
        let core = LokeachessCore::new();

        let stalemate = core
            .inspect_position("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1".to_string())
            .expect("stalemate position valid");
        assert!(stalemate.is_stalemate);
        assert!(!stalemate.is_check);
        assert_eq!(
            stalemate.outcome,
            GameOutcome::Draw {
                reason: DrawReason::Stalemate
            }
        );

        let insufficient = core
            .inspect_position("8/8/8/4k3/8/8/4K3/5N2 w - - 0 1".to_string())
            .expect("K+N vs K valid");
        assert!(insufficient.is_insufficient_material);
        assert_eq!(
            insufficient.outcome,
            GameOutcome::Draw {
                reason: DrawReason::InsufficientMaterial
            }
        );
    }

    #[test]
    fn castling_en_passant_and_promotion_are_handled_correctly() {
        let core = LokeachessCore::new();

        // White kingside castling
        let castle = core
            .apply_move_squares(
                "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1".to_string(),
                "e1".to_string(),
                "g1".to_string(),
                None,
            )
            .expect("white O-O should succeed");
        assert!(castle.is_castling);
        assert_eq!(castle.uci, "e1g1");
        assert_eq!(castle.san, "O-O");

        // En passant capture
        let ep = core
            .apply_move_squares(
                "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1".to_string(),
                "e5".to_string(),
                "d6".to_string(),
                None,
            )
            .expect("en passant should succeed");
        assert!(ep.is_en_passant);
        assert_eq!(
            ep.captured_piece,
            Some(ChessPiece {
                color: ChessColor::Black,
                role: PieceRole::Pawn
            })
        );

        // Underpromotion to knight with check
        let promo = core
            .apply_move_squares(
                "3qk3/4P3/8/8/8/8/8/4K3 w - - 0 1".to_string(),
                "e7".to_string(),
                "d8".to_string(),
                Some(PieceRole::Knight),
            )
            .expect("knight promotion capture should succeed");
        assert_eq!(promo.promotion, Some(PieceRole::Knight));
        assert_eq!(promo.uci, "e7d8n");
    }

    #[test]
    fn threefold_repetition_and_fifty_move_rule_flags_work() {
        let core = LokeachessCore::new();
        let replay = core
            .replay_game_line(
                None,
                vec![
                    "g1f3".to_string(),
                    "g8f6".to_string(),
                    "f3g1".to_string(),
                    "f6g8".to_string(),
                    "g1f3".to_string(),
                    "g8f6".to_string(),
                    "f3g1".to_string(),
                    "f6g8".to_string(),
                ],
            )
            .expect("repetition line valid");
        assert!(replay.current_position.can_claim_threefold_repetition);
        assert!(!replay.current_position.is_fivefold_repetition);

        let fifty = core
            .inspect_position("4k3/8/8/8/8/8/8/4K2R w - - 100 60".to_string())
            .expect("halfmove 100 valid");
        assert!(fifty.can_claim_fifty_move_rule);
        assert!(!fifty.is_seventy_five_move_rule);
    }

    #[test]
    fn pgn_round_trip_preserves_moves_and_custom_fen() {
        let core = LokeachessCore::new();
        let pgn = r#"
[Event "Test Match"]
[White "Alice"]
[Black "Bob"]
[Result "1-0"]

1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7# 1-0
"#;
        let parsed = core
            .parse_pgn(pgn.to_string())
            .expect("Scholar's mate PGN should parse");
        assert_eq!(parsed.moves_uci, vec!["e2e4", "e7e5", "d1h5", "b8c6", "f1c4", "g8f6", "h5f7"]);
        assert_eq!(
            parsed.outcome,
            GameOutcome::Checkmate {
                winner: ChessColor::White
            }
        );

        let exported = core
            .export_pgn(parsed.headers.clone(), None, parsed.moves_uci.clone(), None)
            .expect("PGN export should succeed");
        let reparsed = core
            .parse_pgn(exported)
            .expect("Exported PGN should reparse cleanly");
        assert_eq!(reparsed.moves_uci, parsed.moves_uci);
        assert_eq!(reparsed.final_fen, parsed.final_fen);

        // Custom starting FEN PGN round-trip
        let custom_fen = "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1";
        let custom_pgn = core
            .export_pgn(
                vec![],
                Some(custom_fen.to_string()),
                vec!["e2e4".to_string()],
                None,
            )
            .expect("custom FEN PGN export should succeed");
        let parsed_custom = core
            .parse_pgn(custom_pgn)
            .expect("custom FEN PGN should parse");
        assert_eq!(parsed_custom.initial_fen, custom_fen);
        assert_eq!(parsed_custom.moves_uci, vec!["e2e4"]);
    }

    #[test]
    fn fivefold_repetition_and_seventy_five_move_rule_trigger_automatic_draw() {
        let core = LokeachessCore::new();
        let fivefold = core
            .replay_game_line(
                None,
                vec![
                    "g1f3".into(), "g8f6".into(), "f3g1".into(), "f6g8".into(),
                    "g1f3".into(), "g8f6".into(), "f3g1".into(), "f6g8".into(),
                    "g1f3".into(), "g8f6".into(), "f3g1".into(), "f6g8".into(),
                    "g1f3".into(), "g8f6".into(), "f3g1".into(), "f6g8".into(),
                ],
            )
            .expect("fivefold repetition sequence should replay");
        assert!(fivefold.current_position.is_fivefold_repetition);
        assert_eq!(
            fivefold.current_position.outcome,
            GameOutcome::Draw {
                reason: DrawReason::FivefoldRepetition
            }
        );
        assert!(fivefold.current_position.legal_moves.is_empty());

        let seventy_five = core
            .inspect_position("4k3/8/8/8/8/8/8/4K2R w - - 150 90".to_string())
            .expect("halfmove 150 valid");
        assert!(seventy_five.is_seventy_five_move_rule);
        assert_eq!(
            seventy_five.outcome,
            GameOutcome::Draw {
                reason: DrawReason::SeventyFiveMoveRule
            }
        );
    }

    #[test]
    fn castling_through_check_and_pinned_en_passant_are_rejected() {
        let core = LokeachessCore::new();

        // f1 attacked by black bishop on c4 -> O-O illegal
        let castle_err = core
            .apply_move_squares(
                "4k3/8/8/8/2b5/8/8/4K2R w K - 0 1".to_string(),
                "e1".to_string(),
                "g1".to_string(),
                None,
            )
            .expect_err("castling through check must fail");
        assert!(matches!(castle_err, LokeachessCoreError::IllegalMove { .. }));

        // Horizontal pin: white king on a5, white pawn on d5, black pawn on e5, black rook on h5 -> exd6 ep leaves king in check
        let ep_pin_err = core
            .apply_move_squares(
                "4k3/8/8/K2pP2r/8/8/8/8 w - d6 0 1".to_string(),
                "e5".to_string(),
                "d6".to_string(),
                None,
            )
            .expect_err("horizontally pinned en passant must be illegal");
        assert!(matches!(ep_pin_err, LokeachessCoreError::IllegalMove { .. }));
    }

    #[test]
    fn invalid_pgn_and_moves_after_game_over_are_rejected() {
        let core = LokeachessCore::new();

        let pgn_err = core
            .parse_pgn("1. e4 e5 2. Qh5 Qxf7#".to_string())
            .expect_err("illegal Queen jump in PGN must fail");
        assert!(matches!(pgn_err, LokeachessCoreError::InvalidPgn { .. }));

        let after_mate_err = core
            .replay_game_line(
                None,
                vec![
                    "f2f3".into(),
                    "e7e5".into(),
                    "g2g4".into(),
                    "d8h4".into(),
                    "e2e4".into(),
                ],
            )
            .expect_err("move after checkmate must fail");
        assert!(matches!(after_mate_err, LokeachessCoreError::IllegalMove { .. }));
    }

    #[test]
    fn all_piece_movements_and_promotion_variants_work() {
        let core = LokeachessCore::new();

        // Position containing all 6 white pieces with clean legal moves
        let fen = "4k3/8/8/8/3Q4/2B5/1N2P3/R3K3 w Q - 0 1";
        let pawn = core
            .apply_move_squares(fen.into(), "e2".into(), "e4".into(), None)
            .expect("pawn double push should be legal");
        assert_eq!(pawn.san, "e4");

        let knight = core
            .apply_move_squares(fen.into(), "b2".into(), "d3".into(), None)
            .expect("knight move should be legal");
        assert_eq!(knight.san, "Nd3");

        let bishop = core
            .apply_move_squares(fen.into(), "c3".into(), "a5".into(), None)
            .expect("bishop diagonal should be legal");
        assert_eq!(bishop.san, "Ba5");

        let rook = core
            .apply_move_squares(fen.into(), "a1".into(), "a7".into(), None)
            .expect("rook file move should be legal");
        assert_eq!(rook.san, "Ra7");

        let queen = core
            .apply_move_squares(fen.into(), "d4".into(), "h8".into(), None)
            .expect("queen diagonal move with check should be legal");
        assert_eq!(queen.san, "Qh8+");
        assert!(queen.is_check);

        let king_castle = core
            .apply_move_squares(fen.into(), "e1".into(), "c1".into(), None)
            .expect("queenside castling should be legal");
        assert!(king_castle.is_castling);
        assert_eq!(king_castle.san, "O-O-O");

        let king_step = core
            .apply_move_squares(fen.into(), "e1".into(), "f1".into(), None)
            .expect("king step should be legal");
        assert_eq!(king_step.san, "Kf1");

        // Queen, Rook, Bishop, Knight promotions
        let promo_fen = "8/P3k3/8/8/8/8/8/4K3 w - - 0 1";
        for (role, suffix, san) in [
            (PieceRole::Queen, "q", "a8=Q"),
            (PieceRole::Rook, "r", "a8=R"),
            (PieceRole::Bishop, "b", "a8=B"),
            (PieceRole::Knight, "n", "a8=N"),
        ] {
            let promoted = core
                .apply_move_squares(promo_fen.into(), "a7".into(), "a8".into(), Some(role))
                .expect("promotion role should succeed");
            assert_eq!(promoted.promotion, Some(role));
            assert_eq!(promoted.uci, format!("a7a8{suffix}"));
            assert_eq!(promoted.san, san);
        }
    }

    #[test]
    fn pgn_export_blocks_header_injection_and_escapes_backslashes() {
        let core = LokeachessCore::new();

        let newline_err = core
            .export_pgn(
                vec![PgnHeader {
                    key: "White".into(),
                    value: "Alice\"]\n[Result \"1-0".into(),
                }],
                None,
                vec!["e2e4".into()],
                None,
            )
            .expect_err("newline in header value must be rejected");
        assert!(matches!(newline_err, LokeachessCoreError::InvalidPgn { .. }));

        let bad_key_err = core
            .export_pgn(
                vec![PgnHeader {
                    key: "White \"x\"]\n[Site".into(),
                    value: "Alice".into(),
                }],
                None,
                vec!["e2e4".into()],
                None,
            )
            .expect_err("non-alphanumeric header key must be rejected");
        assert!(matches!(bad_key_err, LokeachessCoreError::InvalidPgn { .. }));

        let bad_result_err = core
            .export_pgn(
                vec![],
                None,
                vec!["e2e4".into()],
                Some("1-0\"]\n[White \"Hacker".into()),
            )
            .expect_err("malicious result_override must be rejected");
        assert!(matches!(bad_result_err, LokeachessCoreError::InvalidPgn { .. }));

        // Quotes and backslashes on a single line are safely escaped and round-trip cleanly.
        let escaped = core
            .export_pgn(
                vec![PgnHeader {
                    key: "White".into(),
                    value: r#"Alice "The\Boss"\"#.into(),
                }],
                None,
                vec!["e2e4".into()],
                Some("*".into()),
            )
            .expect("single-line quotes and backslashes should escape cleanly");
        let reparsed = core
            .parse_pgn(escaped)
            .expect("escaped PGN should parse back cleanly");
        assert_eq!(reparsed.moves_uci, vec!["e2e4"]);
        assert_eq!(reparsed.headers[0].value, r#"Alice "The\Boss"\"#);
    }

    #[test]
    fn variant_start_positions_are_available_and_typed() {
        let core = LokeachessCore::new();
        let variants = [
            ChessVariant::Standard,
            ChessVariant::Chess960,
            ChessVariant::KingOfTheHill,
            ChessVariant::ThreeCheck,
            ChessVariant::Crazyhouse,
            ChessVariant::Antichess,
            ChessVariant::Atomic,
            ChessVariant::Horde,
            ChessVariant::RacingKings,
        ];
        for variant in variants {
            let fen = core
                .variant_start_fen(variant, 42)
                .expect("variant start FEN should be available");
            let snapshot = core
                .inspect_variant_position(variant, fen.clone())
                .expect("variant start FEN should be valid");
            assert_eq!(snapshot.variant, variant, "variant mismatch for {variant:?}");
            assert_eq!(snapshot.outcome, GameOutcome::Ongoing);
            assert!(!snapshot.legal_moves.is_empty(), "{variant:?} must have legal moves");
            assert!(!snapshot.pieces.is_empty(), "{variant:?} must have pieces");
        }
    }

    #[test]
    fn atomic_finished_game_replays_and_reports_the_result() {
        let core = LokeachessCore::new();
        let fen = "4k3/4r3/8/8/8/8/8/4Q2K w - - 0 1";
        let replay = core
            .replay_variant_game_line(
                ChessVariant::Atomic,
                Some(fen.to_string()),
                vec!["e1e7".to_string()],
            )
            .expect("an atomic king explosion must replay");
        assert_eq!(replay.applied_moves.len(), 1);
        assert_eq!(
            replay.current_position.outcome,
            GameOutcome::VariantWin { winner: ChessColor::White },
        );
        let snapshot = core
            .inspect_variant_position(ChessVariant::Atomic, replay.current_position.fen.clone())
            .expect("the finished atomic position must be readable");
        assert_eq!(snapshot.outcome, GameOutcome::VariantWin { winner: ChessColor::White });
    }

    #[test]
    fn chess960_start_has_legal_layout_and_castling_rights() {
        let core = LokeachessCore::new();
        let fen = core
            .variant_start_fen(ChessVariant::Chess960, 7)
            .expect("chess960 start");
        let board = fen.split_whitespace().next().unwrap();
        let white_rank = board.split('/').last().unwrap();
        let mut king_file = None;
        let mut rook_files = Vec::new();
        let mut bishops = Vec::new();
        for (file, ch) in white_rank.chars().enumerate() {
            match ch.to_ascii_lowercase() {
                'k' => king_file = Some(file),
                'r' => rook_files.push(file),
                'b' => bishops.push(file),
                _ => {}
            }
        }
        assert_eq!(rook_files.len(), 2);
        assert_eq!(bishops.len(), 2);
        assert!(rook_files[0] < king_file.unwrap());
        assert!(king_file.unwrap() < rook_files[1]);
        assert_ne!(bishops[0] % 2, bishops[1] % 2, "bishops must be on opposite colours");
        let snapshot = core
            .inspect_variant_position(ChessVariant::Chess960, fen)
            .expect("chess960 start must parse");
        assert!((19..=20).contains(&snapshot.legal_moves.len()));
    }

    #[test]
    fn from_position_requires_explicit_fen_and_accepts_custom_position() {
        let core = LokeachessCore::new();
        let err = core
            .variant_start_fen(ChessVariant::FromPosition, 0)
            .expect_err("from position needs a FEN");
        assert!(matches!(err, LokeachessCoreError::InvalidInput { .. }));

        let snapshot = core
            .inspect_variant_position(
                ChessVariant::FromPosition,
                "8/8/8/8/8/8/4K3/7k w - - 0 1".to_string(),
            )
            .expect("custom position must parse");
        assert_eq!(snapshot.variant, ChessVariant::FromPosition);
    }

    #[test]
    fn king_of_the_hill_centre_win_is_detected() {
        let core = LokeachessCore::new();
        let applied = core
            .apply_variant_uci_move(
                ChessVariant::KingOfTheHill,
                "8/8/8/8/8/4K3/8/7k w - - 0 1".to_string(),
                "e3e4".to_string(),
            )
            .expect("king move to centre");
        assert_eq!(
            applied.position_after.outcome,
            GameOutcome::VariantWin {
                winner: ChessColor::White
            }
        );
    }

    #[test]
    fn three_check_tracks_remaining_checks() {
        let core = LokeachessCore::new();
        let fen = core
            .variant_start_fen(ChessVariant::ThreeCheck, 0)
            .expect("three-check start");
        let snapshot = core
            .inspect_variant_position(ChessVariant::ThreeCheck, fen)
            .expect("three-check position");
        assert_eq!(snapshot.remaining_checks_white, Some(3));
        assert_eq!(snapshot.remaining_checks_black, Some(3));
    }

    #[test]
    fn crazyhouse_drop_is_legal_and_updates_pocket() {
        let core = LokeachessCore::new();
        let applied = core
            .apply_variant_uci_move(
                ChessVariant::Crazyhouse,
                "8/8/8/8/8/8/8/K6k[Q] w - - 0 1".to_string(),
                "Q@e4".to_string(),
            )
            .expect("queen drop");
        assert!(applied.is_drop);
        assert!(applied.position_after.pockets.is_empty());
    }

    #[test]
    fn antichess_side_without_pieces_wins() {
        let core = LokeachessCore::new();
        let snapshot = core
            .inspect_variant_position(
                ChessVariant::Antichess,
                "8/8/8/8/8/8/8/4K3 b - - 0 1".to_string(),
            )
            .expect("antichess position without black pieces");
        assert_eq!(
            snapshot.outcome,
            GameOutcome::VariantWin {
                winner: ChessColor::Black
            }
        );
    }

    #[test]
    fn racing_kings_reaching_eighth_rank_wins() {
        let core = LokeachessCore::new();
        let applied = core
            .apply_variant_uci_move(
                ChessVariant::RacingKings,
                "8/6K1/8/8/8/8/8/7k w - - 0 1".to_string(),
                "g7g8".to_string(),
            )
            .expect("race to eighth rank");
        assert_eq!(
            applied.position_after.outcome,
            GameOutcome::VariantWin {
                winner: ChessColor::White
            }
        );
    }

    #[test]
    fn horde_start_has_no_white_king() {
        let core = LokeachessCore::new();
        let fen = core
            .variant_start_fen(ChessVariant::Horde, 0)
            .expect("horde start");
        let snapshot = core
            .inspect_variant_position(ChessVariant::Horde, fen)
            .expect("horde position");
        assert!(
            snapshot
                .pieces
                .iter()
                .all(|p| !(p.piece.color == ChessColor::White && p.piece.role == PieceRole::King))
        );
        assert!(
            snapshot
                .pieces
                .iter()
                .filter(|p| p.piece.color == ChessColor::White)
                .count()
                > 16
        );
    }

    #[test]
    fn premove_targets_mark_promotion_squares() {
        let core = LokeachessCore::new();
        let targets = core
            .premove_targets(
                ChessVariant::Standard,
                "k7/4P3/8/8/8/8/8/4K3 b - - 0 1".to_string(),
                "e7".to_string(),
                Vec::new(),
            )
            .expect("white pawn can premove a promotion");
        let squares: Vec<&str> = targets.iter().map(|target| target.square.as_str()).collect();
        assert_eq!(squares.len(), 3, "straight and both diagonals from e7");
        assert!(squares.contains(&"e8"));
        assert!(squares.contains(&"d8"));
        assert!(squares.contains(&"f8"));
        assert!(targets.iter().all(|target| target.promotes));
    }

    #[test]
    fn premove_targets_follow_piece_geometry() {
        let core = LokeachessCore::new();
        // Rook on a1 with its own pawn on a2: the geometry still covers the whole file, the
        // pawn square is dropped because tapping it selects a piece.
        let targets = core
            .premove_targets(
                ChessVariant::Standard,
                "4k3/8/8/8/8/8/P7/R3K3 b - - 0 1".to_string(),
                "a1".to_string(),
                Vec::new(),
            )
            .expect("rook targets");
        let squares: Vec<&str> = targets.iter().map(|t| t.square.as_str()).collect();
        assert!(squares.contains(&"a2") == false, "own pawn square is dropped");
        assert!(squares.contains(&"a8"));
        assert!(squares.contains(&"h1"));
        assert!(!squares.contains(&"b2"), "a rook does not move diagonally");

        let bishop = core
            .premove_targets(
                ChessVariant::Standard,
                "4k3/8/8/8/8/8/P7/R3K3 b - - 0 1".to_string(),
                "c1".to_string(),
                Vec::new(),
            )
            .expect("no piece, no targets");
        assert!(bishop.is_empty());
    }

    #[test]
    fn premove_targets_include_castling_squares() {
        let core = LokeachessCore::new();
        let targets = core
            .premove_targets(
                ChessVariant::Standard,
                "4k3/8/8/8/8/8/8/4K2R b K - 0 1".to_string(),
                "e1".to_string(),
                Vec::new(),
            )
            .expect("king targets");
        let squares: Vec<&str> = targets.iter().map(|t| t.square.as_str()).collect();
        assert!(squares.contains(&"g1"), "king side castling destination");
        assert!(squares.contains(&"c1"), "queen side castling destination");
        assert!(squares.contains(&"e2"), "king step");
    }

    #[test]
    fn premove_targets_use_the_position_after_the_queued_premoves() {
        let core = LokeachessCore::new();
        let fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1".to_string();
        let assumed = vec![PremoveStep {
            from_square: "e2".to_string(),
            to_square: "e4".to_string(),
            promotion: None,
        }];

        let moved_from = core
            .premove_targets(ChessVariant::Standard, fen.clone(), "e2".to_string(), assumed.clone())
            .expect("the pawn left e2");
        assert!(moved_from.is_empty(), "the pawn is no longer on e2");

        let landed = core
            .premove_targets(ChessVariant::Standard, fen, "e4".to_string(), assumed)
            .expect("the pawn stands on e4");
        let squares: Vec<&str> = landed.iter().map(|t| t.square.as_str()).collect();
        assert!(squares.contains(&"e5"));
        assert!(!squares.contains(&"e6"), "only the first step from the start rank");
        assert!(squares.contains(&"d5") && squares.contains(&"f5"), "pawn diagonals");
    }

    #[test]
    fn premove_targets_move_the_rook_with_a_castling_premove() {
        let core = LokeachessCore::new();
        let assumed = vec![PremoveStep {
            from_square: "e1".to_string(),
            to_square: "g1".to_string(),
            promotion: None,
        }];
        let targets = core
            .premove_targets(
                ChessVariant::Standard,
                "4k3/8/8/8/8/8/8/4K2R w K - 0 1".to_string(),
                "f1".to_string(),
                assumed,
            )
            .expect("the rook stands on f1 after castling");
        let squares: Vec<&str> = targets.iter().map(|t| t.square.as_str()).collect();
        assert!(squares.contains(&"f8"));
    }

    #[test]
    fn premove_targets_are_available_for_every_supported_variant() {
        let core = LokeachessCore::new();
        let variants = [
            ChessVariant::Standard,
            ChessVariant::Chess960,
            ChessVariant::KingOfTheHill,
            ChessVariant::ThreeCheck,
            ChessVariant::Crazyhouse,
            ChessVariant::Antichess,
            ChessVariant::Atomic,
            ChessVariant::Horde,
            ChessVariant::RacingKings,
        ];
        for variant in variants {
            let fen = core.variant_start_fen(variant, 7).expect("variant start FEN");
            let snapshot = core
                .inspect_variant_position(variant, fen.clone())
                .expect("variant start position");
            let premover = snapshot
                .pieces
                .iter()
                .filter(|piece| piece.piece.color != snapshot.turn)
                .find(|piece| {
                    core.premove_targets(
                        variant,
                        fen.clone(),
                        piece.square.clone(),
                        Vec::new(),
                    )
                    .map(|targets| !targets.is_empty())
                    .unwrap_or(false)
                });
            assert!(premover.is_some(), "no premove targets for {variant:?}");
        }

        let from_position = core
            .premove_targets(
                ChessVariant::FromPosition,
                STANDARD_START_FEN.to_string(),
                "a7".to_string(),
                Vec::new(),
            )
            .expect("from-position premove query");
        assert!(!from_position.is_empty());
    }

    #[test]
    fn premove_targets_are_rejected_for_custom_rule_variants() {
        let core = LokeachessCore::new();
        for variant in [ChessVariant::DuckChess] {
            let error = core
                .premove_targets(
                    variant,
                    STANDARD_START_FEN.to_string(),
                    "a7".to_string(),
                    Vec::new(),
                )
                .expect_err("custom variants must reject premove queries");
            assert!(matches!(
                error,
                LokeachessCoreError::UnsupportedCapability { .. }
            ));
        }
    }
}
