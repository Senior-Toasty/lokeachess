use std::collections::HashMap;

use pgn_reader::{BufferedReader, RawHeader, SanPlus as PgnSanPlus, Skip, Visitor};
use shakmaty::fen::Fen;
use shakmaty::san::{San, SanPlus};
use shakmaty::uci::UciMove;
use shakmaty::{CastlingMode, Chess, EnPassantMode, Move, Position, Role};

use crate::chess::types::{
    parse_square_name, AppliedMoveResult, BoardPiece, ChessColor, ChessPiece, DrawReason,
    GameOutcome, GameReplayResult, LegalMoveInfo, ParsedPgnGame, PgnHeader, PieceRole,
    PositionSnapshot,
};
use crate::error::LokeachessCoreError;

pub const STANDARD_START_FEN: &str =
    "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

pub(crate) fn parse_chess_fen(fen_str: &str) -> Result<Chess, LokeachessCoreError> {
    let trimmed = fen_str.trim();
    if trimmed.is_empty() {
        return Err(LokeachessCoreError::InvalidFen {
            detail: "FEN string must not be empty.".to_string(),
        });
    }
    let fen: Fen = trimmed
        .parse()
        .map_err(|err| LokeachessCoreError::InvalidFen {
            detail: format!("Malformed FEN '{trimmed}': {err}"),
        })?;

    fen.into_position(CastlingMode::Standard)
        .map_err(|err| LokeachessCoreError::InvalidFen {
            detail: format!("Illegal chess position '{trimmed}': {err}"),
        })
}

pub(crate) fn position_to_fen(pos: &Chess) -> String {
    Fen::from_position(pos.clone(), EnPassantMode::Legal).to_string()
}

fn repetition_key(pos: &Chess) -> String {
    let full = position_to_fen(pos);
    full.split_whitespace().take(4).collect::<Vec<_>>().join(" ")
}

fn castling_rights_string(pos: &Chess) -> String {
    let castles = pos.castles();
    let mut s = String::new();
    if castles.has(shakmaty::Color::White, shakmaty::CastlingSide::KingSide) {
        s.push('K');
    }
    if castles.has(shakmaty::Color::White, shakmaty::CastlingSide::QueenSide) {
        s.push('Q');
    }
    if castles.has(shakmaty::Color::Black, shakmaty::CastlingSide::KingSide) {
        s.push('k');
    }
    if castles.has(shakmaty::Color::Black, shakmaty::CastlingSide::QueenSide) {
        s.push('q');
    }
    if s.is_empty() {
        "-".to_string()
    } else {
        s
    }
}

fn build_legal_move_info(pos: &Chess, mv: &Move) -> LegalMoveInfo {
    let uci = mv.to_uci(CastlingMode::Standard).to_string();
    let from_square = mv.from().map(|s| s.to_string()).unwrap_or_else(|| uci[..2].to_string());
    let to_square = if uci.len() >= 4 {
        uci[2..4].to_string()
    } else {
        mv.to().to_string()
    };
    let san = SanPlus::from_move(pos.clone(), mv).to_string();
    let captured_role = mv.capture().map(PieceRole::from_shakmaty);

    LegalMoveInfo {
        uci,
        san,
        from_square,
        to_square,
        promotion: mv.promotion().map(PieceRole::from_shakmaty),
        is_capture: mv.is_capture(),
        is_castling: mv.is_castle(),
        is_en_passant: mv.is_en_passant(),
        captured_role,
    }
}

pub(crate) fn build_snapshot(
    pos: &Chess,
    repetition_count_current: u32,
) -> PositionSnapshot {
    let fen = position_to_fen(pos);
    let turn = ChessColor::from_shakmaty(pos.turn());
    let is_check = pos.is_check();
    let is_checkmate = pos.is_checkmate();
    let is_stalemate = pos.is_stalemate();
    let is_insufficient_material = pos.is_insufficient_material();
    let halfmove_clock = pos.halfmoves();
    let fullmove_number = pos.fullmoves().get();

    let can_claim_threefold_repetition = repetition_count_current >= 3;
    let is_fivefold_repetition = repetition_count_current >= 5;
    let can_claim_fifty_move_rule = halfmove_clock >= 100;
    let is_seventy_five_move_rule = halfmove_clock >= 150;

    let outcome = if is_checkmate {
        GameOutcome::Checkmate {
            winner: turn.opposite(),
        }
    } else if is_stalemate {
        GameOutcome::Draw {
            reason: DrawReason::Stalemate,
        }
    } else if is_insufficient_material {
        GameOutcome::Draw {
            reason: DrawReason::InsufficientMaterial,
        }
    } else if is_fivefold_repetition {
        GameOutcome::Draw {
            reason: DrawReason::FivefoldRepetition,
        }
    } else if is_seventy_five_move_rule {
        GameOutcome::Draw {
            reason: DrawReason::SeventyFiveMoveRule,
        }
    } else {
        GameOutcome::Ongoing
    };

    let mut pieces = Vec::with_capacity(32);
    for (sq, piece) in pos.board().iter() {
        pieces.push(BoardPiece {
            square: sq.to_string(),
            piece: ChessPiece::from_shakmaty(piece),
        });
    }

    let legal_moves = if matches!(outcome, GameOutcome::Ongoing) {
        pos.legal_moves()
            .into_iter()
            .map(|mv| build_legal_move_info(pos, &mv))
            .collect()
    } else {
        Vec::new()
    };

    PositionSnapshot {
        fen,
        turn,
        is_check,
        is_checkmate,
        is_stalemate,
        is_insufficient_material,
        can_claim_threefold_repetition,
        is_fivefold_repetition,
        can_claim_fifty_move_rule,
        is_seventy_five_move_rule,
        halfmove_clock,
        fullmove_number,
        castling_rights: castling_rights_string(pos),
        en_passant_square: pos.legal_ep_square().map(|sq| sq.to_string()),
        pieces,
        legal_moves,
        outcome,
    }
}

pub fn inspect_position(fen: &str) -> Result<PositionSnapshot, LokeachessCoreError> {
    let pos = parse_chess_fen(fen)?;
    Ok(build_snapshot(&pos, 1))
}

fn resolve_uci_move(pos: &Chess, uci_str: &str) -> Result<Move, LokeachessCoreError> {
    let trimmed = uci_str.trim();
    let uci: UciMove = UciMove::from_ascii(trimmed.as_bytes()).map_err(|err| {
        LokeachessCoreError::IllegalMove {
            detail: format!("Invalid UCI move '{trimmed}': {err}"),
        }
    })?;

    uci.to_move(pos).map_err(|err| LokeachessCoreError::IllegalMove {
        detail: format!("Illegal move '{trimmed}' in current position: {err}"),
    })
}

fn apply_resolved_move(
    pos: &Chess,
    mv: Move,
    repetition_counts: &mut HashMap<String, u32>,
) -> Result<(Chess, AppliedMoveResult), LokeachessCoreError> {
    let fen_before = position_to_fen(pos);
    let moved_side = ChessColor::from_shakmaty(pos.turn());
    let uci = mv.to_uci(CastlingMode::Standard).to_string();
    let san = SanPlus::from_move(pos.clone(), &mv).to_string();
    let captured_piece = mv.capture().map(|role| ChessPiece {
        color: moved_side.opposite(),
        role: PieceRole::from_shakmaty(role),
    });
    let promotion = mv.promotion().map(PieceRole::from_shakmaty);
    let is_castling = mv.is_castle();
    let is_en_passant = mv.is_en_passant();

    let next_pos = pos.clone().play(&mv).map_err(|err| {
        LokeachessCoreError::IllegalMove {
            detail: format!("Failed to play move '{uci}': {err}"),
        }
    })?;

    let key = repetition_key(&next_pos);
    let count = repetition_counts.entry(key).or_insert(0);
    *count += 1;
    let rep_count = *count;

    let snapshot_after = build_snapshot(&next_pos, rep_count);
    let result = AppliedMoveResult {
        uci,
        san,
        fen_before,
        fen_after: snapshot_after.fen.clone(),
        moved_side,
        captured_piece,
        promotion,
        is_check: snapshot_after.is_check,
        is_checkmate: snapshot_after.is_checkmate,
        is_stalemate: snapshot_after.is_stalemate,
        is_castling,
        is_en_passant,
        position_after: snapshot_after,
    };

    Ok((next_pos, result))
}

pub fn apply_move_squares(
    fen: &str,
    from_square: &str,
    to_square: &str,
    promotion: Option<PieceRole>,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    let pos = parse_chess_fen(fen)?;
    if pos.is_game_over() {
        return Err(LokeachessCoreError::IllegalMove {
            detail: "Cannot submit move after game has ended.".to_string(),
        });
    }

    let from = parse_square_name(from_square)?;
    let to = parse_square_name(to_square)?;
    let promo_role: Option<Role> = promotion.map(PieceRole::to_shakmaty);

    let mut matched_move: Option<Move> = None;
    for candidate in pos.legal_moves() {
        let uci = candidate.to_uci(CastlingMode::Standard).to_string();
        let candidate_from = &uci[..2];
        let candidate_to = &uci[2..4];
        if candidate_from == from.to_string()
            && candidate_to == to.to_string()
            && candidate.promotion() == promo_role
        {
            matched_move = Some(candidate);
            break;
        }
    }

    let mv = matched_move.ok_or_else(|| LokeachessCoreError::IllegalMove {
        detail: format!(
            "Illegal move from {from} to {to}{}",
            promotion
                .map(|p| format!(" promoting to {p:?}"))
                .unwrap_or_default()
        ),
    })?;

    let mut counts = HashMap::new();
    counts.insert(repetition_key(&pos), 1);
    let (_, applied) = apply_resolved_move(&pos, mv, &mut counts)?;
    Ok(applied)
}

pub fn apply_uci_move(
    fen: &str,
    uci: &str,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    let pos = parse_chess_fen(fen)?;
    if pos.is_game_over() {
        return Err(LokeachessCoreError::IllegalMove {
            detail: "Cannot submit move after game has ended.".to_string(),
        });
    }
    let mv = resolve_uci_move(&pos, uci)?;
    let mut counts = HashMap::new();
    counts.insert(repetition_key(&pos), 1);
    let (_, applied) = apply_resolved_move(&pos, mv, &mut counts)?;
    Ok(applied)
}

pub fn replay_game_line(
    initial_fen: Option<&str>,
    moves_uci: &[String],
) -> Result<GameReplayResult, LokeachessCoreError> {
    let start_fen_str = initial_fen
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(STANDARD_START_FEN);
    let mut pos = parse_chess_fen(start_fen_str)?;
    let canonical_initial_fen = position_to_fen(&pos);

    let mut counts = HashMap::new();
    counts.insert(repetition_key(&pos), 1);
    let mut last_rep_count = 1;
    let mut applied_moves = Vec::with_capacity(moves_uci.len());

    for (idx, raw_uci) in moves_uci.iter().enumerate() {
        let current_snapshot = build_snapshot(&pos, last_rep_count);
        if !matches!(current_snapshot.outcome, GameOutcome::Ongoing) {
            return Err(LokeachessCoreError::IllegalMove {
                detail: format!(
                    "Move #{} ('{raw_uci}') appears after the game has already ended.",
                    idx + 1
                ),
            });
        }
        let mv = resolve_uci_move(&pos, raw_uci)?;
        let (next_pos, applied) = apply_resolved_move(&pos, mv, &mut counts)?;
        last_rep_count = *counts.get(&repetition_key(&next_pos)).unwrap_or(&1);
        pos = next_pos;
        applied_moves.push(applied);
    }

    let current_position = build_snapshot(&pos, last_rep_count);
    Ok(GameReplayResult {
        initial_fen: canonical_initial_fen,
        current_position,
        applied_moves,
    })
}

struct PgnGameCollector {
    headers: Vec<PgnHeader>,
    initial_fen_override: Option<String>,
    pos: Option<Chess>,
    repetition_counts: HashMap<String, u32>,
    last_rep_count: u32,
    moves_uci: Vec<String>,
    moves_san: Vec<String>,
    result_tag: Option<String>,
    error: Option<LokeachessCoreError>,
}

impl Default for PgnGameCollector {
    fn default() -> Self {
        Self {
            headers: Vec::new(),
            initial_fen_override: None,
            pos: None,
            repetition_counts: HashMap::new(),
            last_rep_count: 1,
            moves_uci: Vec::new(),
            moves_san: Vec::new(),
            result_tag: None,
            error: None,
        }
    }
}

impl PgnGameCollector {
    fn ensure_position(&mut self) -> Result<&mut Chess, LokeachessCoreError> {
        if self.pos.is_none() {
            let start = self
                .initial_fen_override
                .as_deref()
                .unwrap_or(STANDARD_START_FEN);
            let chess = parse_chess_fen(start)?;
            self.repetition_counts.insert(repetition_key(&chess), 1);
            self.last_rep_count = 1;
            self.pos = Some(chess);
        }
        self.pos.as_mut().ok_or_else(|| LokeachessCoreError::Internal {
            reason: "Missing initialized PGN board state".to_string(),
        })
    }
}

impl Visitor for PgnGameCollector {
    type Result = Result<ParsedPgnGame, LokeachessCoreError>;

    fn begin_game(&mut self) {
        self.headers.clear();
        self.initial_fen_override = None;
        self.pos = None;
        self.repetition_counts.clear();
        self.last_rep_count = 1;
        self.moves_uci.clear();
        self.moves_san.clear();
        self.result_tag = None;
        self.error = None;
    }

    fn header(&mut self, key: &[u8], value: RawHeader<'_>) {
        let key_str = String::from_utf8_lossy(key).to_string();
        let val_str = value.decode_utf8_lossy().to_string();
        if key_str.eq_ignore_ascii_case("FEN") {
            self.initial_fen_override = Some(val_str.clone());
        } else if key_str.eq_ignore_ascii_case("Result") {
            self.result_tag = Some(val_str.clone());
        }
        self.headers.push(PgnHeader {
            key: key_str,
            value: val_str,
        });
    }

    fn end_headers(&mut self) -> Skip {
        if let Err(err) = self.ensure_position() {
            self.error = Some(err);
            return Skip(true);
        }
        Skip(false)
    }

    fn san(&mut self, san_plus: PgnSanPlus) {
        if self.error.is_some() {
            return;
        }
        let pos = match self.pos.take() {
            Some(p) => p,
            None => {
                self.error = Some(LokeachessCoreError::Internal {
                    reason: "Position uninitialized during PGN move parsing".to_string(),
                });
                return;
            }
        };

        let san_str = san_plus.to_string();
        let san_parsed: San = match san_plus.san.to_string().parse() {
            Ok(s) => s,
            Err(err) => {
                self.error = Some(LokeachessCoreError::InvalidPgn {
                    detail: format!("Invalid SAN move '{san_str}': {err}"),
                });
                return;
            }
        };

        let mv = match san_parsed.to_move(&pos) {
            Ok(m) => m,
            Err(err) => {
                self.error = Some(LokeachessCoreError::InvalidPgn {
                    detail: format!("Illegal PGN move '{san_str}': {err}"),
                });
                return;
            }
        };

        match apply_resolved_move(&pos, mv, &mut self.repetition_counts) {
            Ok((next_pos, applied)) => {
                self.last_rep_count = *self
                    .repetition_counts
                    .get(&repetition_key(&next_pos))
                    .unwrap_or(&1);
                self.moves_uci.push(applied.uci);
                self.moves_san.push(applied.san);
                self.pos = Some(next_pos);
            }
            Err(err) => {
                self.error = Some(err);
            }
        }
    }

    fn begin_variation(&mut self) -> Skip {
        Skip(true)
    }

    fn outcome(&mut self, outcome: Option<shakmaty::Outcome>) {
        if let Some(o) = outcome {
            self.result_tag = Some(o.to_string());
        }
    }

    fn end_game(&mut self) -> Self::Result {
        if let Some(err) = self.error.take() {
            return Err(err);
        }
        let pos = self.ensure_position()?.clone();
        let initial_fen = match self.initial_fen_override.as_deref() {
            Some(f) => position_to_fen(&parse_chess_fen(f)?),
            None => STANDARD_START_FEN.to_string(),
        };
        let snapshot = build_snapshot(&pos, self.last_rep_count);
        let derived_result = match &snapshot.outcome {
            GameOutcome::Checkmate {
                winner: ChessColor::White,
            } => "1-0",
            GameOutcome::Checkmate {
                winner: ChessColor::Black,
            } => "0-1",
            GameOutcome::Draw { .. } => "1/2-1/2",
            GameOutcome::Ongoing => "*",
        };

        Ok(ParsedPgnGame {
            headers: std::mem::take(&mut self.headers),
            initial_fen,
            moves_uci: std::mem::take(&mut self.moves_uci),
            moves_san: std::mem::take(&mut self.moves_san),
            final_fen: snapshot.fen,
            result_tag: self
                .result_tag
                .take()
                .unwrap_or_else(|| derived_result.to_string()),
            outcome: snapshot.outcome,
        })
    }
}

pub fn parse_pgn_game(pgn: &str) -> Result<ParsedPgnGame, LokeachessCoreError> {
    let trimmed = pgn.trim();
    if trimmed.is_empty() {
        return Err(LokeachessCoreError::InvalidPgn {
            detail: "PGN text must not be empty.".to_string(),
        });
    }

    let mut reader = BufferedReader::new_cursor(trimmed.as_bytes());
    let mut collector = PgnGameCollector::default();
    match reader.read_game(&mut collector) {
        Ok(Some(result)) => result,
        Ok(None) => Err(LokeachessCoreError::InvalidPgn {
            detail: "No PGN game found in input.".to_string(),
        }),
        Err(err) => Err(LokeachessCoreError::InvalidPgn {
            detail: format!("Failed to read PGN stream: {err}"),
        }),
    }
}

fn validate_pgn_header_key(key: &str) -> Result<&str, LokeachessCoreError> {
    if key.is_empty() || !key.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_') {
        return Err(LokeachessCoreError::InvalidPgn {
            detail: format!("Invalid PGN header key '{key}'."),
        });
    }
    Ok(key)
}

fn escape_pgn_header_value(key: &str, value: &str) -> Result<String, LokeachessCoreError> {
    if value.chars().any(|c| c.is_control()) {
        return Err(LokeachessCoreError::InvalidPgn {
            detail: format!("PGN header '{key}' contains illegal control characters."),
        });
    }
    let mut escaped = String::with_capacity(value.len());
    for ch in value.chars() {
        match ch {
            '\\' => escaped.push_str("\\\\"),
            '"' => escaped.push_str("\\\""),
            _ => escaped.push(ch),
        }
    }
    Ok(escaped)
}

fn validate_pgn_result_tag(result: &str) -> Result<&str, LokeachessCoreError> {
    match result {
        "1-0" | "0-1" | "1/2-1/2" | "*" => Ok(result),
        _ => Err(LokeachessCoreError::InvalidPgn {
            detail: format!("Invalid PGN result tag '{result}'."),
        }),
    }
}

pub fn export_pgn_game(
    headers: &[PgnHeader],
    initial_fen: Option<&str>,
    moves_uci: &[String],
    result_override: Option<&str>,
) -> Result<String, LokeachessCoreError> {
    let replay = replay_game_line(initial_fen, moves_uci)?;
    let result_tag = result_override
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .unwrap_or_else(|| match &replay.current_position.outcome {
            GameOutcome::Checkmate {
                winner: ChessColor::White,
            } => "1-0".to_string(),
            GameOutcome::Checkmate {
                winner: ChessColor::Black,
            } => "0-1".to_string(),
            GameOutcome::Draw { .. } => "1/2-1/2".to_string(),
            GameOutcome::Ongoing => "*".to_string(),
        });
    validate_pgn_result_tag(&result_tag)?;

    let mut out = String::new();
    let has_header = |k: &str| headers.iter().any(|h| h.key.eq_ignore_ascii_case(k));

    if headers.is_empty() {
        out.push_str("[Event \"Local Over-the-Board\"]\n");
        out.push_str("[Site \"Lokeachess\"]\n");
        out.push_str("[Date \"????.??.??\"]\n");
        out.push_str("[Round \"-\"]\n");
        out.push_str("[White \"White\"]\n");
        out.push_str("[Black \"Black\"]\n");
        out.push_str(&format!("[Result \"{result_tag}\"]\n"));
    } else {
        for h in headers {
            let valid_key = validate_pgn_header_key(&h.key)?;
            if valid_key.eq_ignore_ascii_case("Result") {
                continue;
            }
            let escaped = escape_pgn_header_value(valid_key, &h.value)?;
            out.push_str(&format!("[{valid_key} \"{escaped}\"]\n"));
        }
        out.push_str(&format!("[Result \"{result_tag}\"]\n"));
    }

    if replay.initial_fen != STANDARD_START_FEN {
        if !has_header("SetUp") {
            out.push_str("[SetUp \"1\"]\n");
        }
        if !has_header("FEN") {
            out.push_str(&format!("[FEN \"{}\"]\n", replay.initial_fen));
        }
    }

    out.push('\n');

    let start_pos = parse_chess_fen(&replay.initial_fen)?;
    let mut fullmove = start_pos.fullmoves().get();
    let mut white_turn = start_pos.turn() == shakmaty::Color::White;
    let mut movetext_tokens = Vec::new();

    for (idx, applied) in replay.applied_moves.iter().enumerate() {
        if white_turn {
            movetext_tokens.push(format!("{fullmove}. {}", applied.san));
        } else if idx == 0 {
            movetext_tokens.push(format!("{fullmove}... {}", applied.san));
            fullmove += 1;
        } else {
            movetext_tokens.push(applied.san.clone());
            fullmove += 1;
        }
        white_turn = !white_turn;
    }
    movetext_tokens.push(result_tag);
    out.push_str(&movetext_tokens.join(" "));
    out.push('\n');

    Ok(out)
}
