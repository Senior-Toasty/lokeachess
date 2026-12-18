use std::collections::HashMap;

use pgn_reader::{BufferedReader, RawHeader, SanPlus as PgnSanPlus, Skip, Visitor};
use shakmaty::fen::Fen;
use shakmaty::san::{San, SanPlus};
use shakmaty::uci::UciMove;
use shakmaty::variant::{Variant, VariantPosition};
use shakmaty::{
    Board, CastlingMode, Chess, Color, EnPassantMode, File, Move, Piece, Position, Rank, Role,
    Square,
};

use crate::chess::custom::{
    apply_custom_move_squares, apply_custom_uci_move, build_snapshot as build_custom_snapshot,
    parse_custom_fen, parse_custom_pgn_game, replay_custom_game_line,
};
use crate::chess::types::{
    parse_square_name, AppliedMoveResult, BoardPiece, ChessColor, ChessPiece, ChessVariant,
    DrawReason, GameOutcome, GameReplayResult, LegalMoveInfo, ParsedPgnGame, PgnHeader,
    PieceRole, PocketPiece, PositionSnapshot, PremoveStep, PremoveTarget,
};
use crate::error::LokeachessCoreError;

pub const STANDARD_START_FEN: &str =
    "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

pub(crate) fn parse_chess_fen(fen_str: &str) -> Result<Chess, LokeachessCoreError> {
    parse_variant_fen(ChessVariant::Standard, fen_str).map(|pos| match pos {
        VariantPosition::Chess(chess) => chess,
        _ => unreachable!("standard FEN must produce a standard position"),
    })
}

pub(crate) fn parse_variant_fen(
    variant: ChessVariant,
    fen_str: &str,
) -> Result<VariantPosition, LokeachessCoreError> {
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
    let setup = fen.into_setup();
    let (shakmaty_variant, castling_mode) = variant_engine_config(variant);
    VariantPosition::from_setup(shakmaty_variant, setup, castling_mode)
        .map_err(|err| LokeachessCoreError::InvalidFen {
            detail: format!("Illegal {variant:?} position '{trimmed}': {err}"),
        })
}

fn variant_engine_config(variant: ChessVariant) -> (Variant, CastlingMode) {
    let shakmaty_variant = match variant {
        ChessVariant::Standard | ChessVariant::Chess960 | ChessVariant::FromPosition => Variant::Chess,
        ChessVariant::KingOfTheHill => Variant::KingOfTheHill,
        ChessVariant::ThreeCheck => Variant::ThreeCheck,
        ChessVariant::Crazyhouse => Variant::Crazyhouse,
        ChessVariant::Antichess => Variant::Antichess,
        ChessVariant::Atomic => Variant::Atomic,
        ChessVariant::Horde => Variant::Horde,
        ChessVariant::RacingKings => Variant::RacingKings,
        ChessVariant::DuckChess => Variant::Chess,
    };
    let castling_mode = if variant == ChessVariant::Chess960 {
        CastlingMode::Chess960
    } else {
        CastlingMode::Standard
    };
    (shakmaty_variant, castling_mode)
}

pub(crate) fn position_to_fen(pos: &VariantPosition) -> String {
    Fen::from_position(pos.clone(), EnPassantMode::Legal).to_string()
}

fn repetition_key(pos: &VariantPosition) -> String {
    let full = position_to_fen(pos);
    let fields = full.split_whitespace().collect::<Vec<_>>();
    let keep = fields.len().saturating_sub(2);
    fields.into_iter().take(keep).collect::<Vec<_>>().join(" ")
}

fn castling_rights_string(pos: &VariantPosition) -> String {
    let fen = position_to_fen(pos);
    fen.split_whitespace()
        .nth(2)
        .unwrap_or("-")
        .to_string()
}

fn build_legal_move_info(pos: &VariantPosition, mv: &Move) -> LegalMoveInfo {
    let uci = mv.to_uci(pos.castles().mode()).to_string();
    let is_drop = matches!(mv, Move::Put { .. });
    let from_square = if is_drop {
        String::new()
    } else {
        uci.get(..2).unwrap_or_default().to_string()
    };
    let to_square = if is_drop {
        uci.split('@').nth(1).unwrap_or_default().to_string()
    } else {
        uci.get(2..4).unwrap_or_default().to_string()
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
        is_drop,
        captured_role,
        is_duck_move: false,
    }
}

pub(crate) fn build_snapshot(
    pos: &VariantPosition,
    variant: ChessVariant,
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

    let outcome = if let Some(variant_outcome) = pos.variant_outcome() {
        match variant_outcome {
            shakmaty::Outcome::Decisive { winner } => GameOutcome::VariantWin {
                winner: ChessColor::from_shakmaty(winner),
            },
            shakmaty::Outcome::Draw => GameOutcome::Draw {
                reason: DrawReason::VariantDraw,
            },
        }
    } else if is_checkmate {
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

    let mut pockets = Vec::new();
    if let Some(pocket_state) = pos.pockets() {
        let roles = [
            shakmaty::Role::Pawn,
            shakmaty::Role::Knight,
            shakmaty::Role::Bishop,
            shakmaty::Role::Rook,
            shakmaty::Role::Queen,
        ];
        for color in [shakmaty::Color::White, shakmaty::Color::Black] {
            for role in roles {
                let count = *pocket_state.piece(shakmaty::Piece { color, role });
                if count > 0 {
                    pockets.push(PocketPiece {
                        color: ChessColor::from_shakmaty(color),
                        role: PieceRole::from_shakmaty(role),
                        count: u32::from(count),
                    });
                }
            }
        }
    }

    let (remaining_checks_white, remaining_checks_black) = pos
        .remaining_checks()
        .map(|checks| (Some(u32::from(checks.white)), Some(u32::from(checks.black))))
        .unwrap_or((None, None));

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
        variant,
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
        remaining_checks_white,
        remaining_checks_black,
        pockets,
        pieces,
        legal_moves,
        outcome,
        duck_square: None,
        duck_placement_required: false,
    }
}

pub fn inspect_position(fen: &str) -> Result<PositionSnapshot, LokeachessCoreError> {
    inspect_variant_position(ChessVariant::Standard, fen)
}

pub fn inspect_variant_position(
    variant: ChessVariant,
    fen: &str,
) -> Result<PositionSnapshot, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        let pos = parse_custom_fen(variant, fen)?;
        return Ok(build_custom_snapshot(&pos, 1));
    }
    let pos = parse_variant_fen(variant, fen)?;
    Ok(build_snapshot(&pos, variant, 1))
}

fn resolve_uci_move(pos: &VariantPosition, uci_str: &str) -> Result<Move, LokeachessCoreError> {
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
    pos: &VariantPosition,
    variant: ChessVariant,
    mv: Move,
    repetition_counts: &mut HashMap<String, u32>,
) -> Result<(VariantPosition, AppliedMoveResult), LokeachessCoreError> {
    let fen_before = position_to_fen(pos);
    let moved_side = ChessColor::from_shakmaty(pos.turn());
    let uci = mv.to_uci(pos.castles().mode()).to_string();
    let san = SanPlus::from_move(pos.clone(), &mv).to_string();
    let captured_piece = mv.capture().map(|role| ChessPiece {
        color: moved_side.opposite(),
        role: PieceRole::from_shakmaty(role),
    });
    let promotion = mv.promotion().map(PieceRole::from_shakmaty);
    let is_castling = mv.is_castle();
    let is_en_passant = mv.is_en_passant();
    let is_drop = matches!(mv, Move::Put { .. });

    let next_pos = pos.clone().play(&mv).map_err(|err| {
        LokeachessCoreError::IllegalMove {
            detail: format!("Failed to play move '{uci}': {err}"),
        }
    })?;

    let key = repetition_key(&next_pos);
    let count = repetition_counts.entry(key).or_insert(0);
    *count += 1;
    let rep_count = *count;

    let snapshot_after = build_snapshot(&next_pos, variant, rep_count);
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
        is_drop,
        is_duck_move: false,
        position_after: snapshot_after,
    };

    Ok((next_pos, result))
}

/// Squares a piece can be premoved to, from its type and square only.
///
/// A premove is not a legal move: it is played later, against a position that has not been
/// reached yet, so the list cannot come from `legal_moves()`. Chess.com builds the same list from
/// geometry: every square a bishop or rook could reach on an empty board, both pawn diagonals,
/// the two-square pawn push from the starting rank, castling destinations for a king on its home
/// square, and nothing else. That keeps the list honest for a piece that is pinned or blocked and
/// makes it independent of the opponent's reply.
///
/// `assumed` holds the premoves already queued. They are replayed on a copy of the position so a
/// chained premove starts from where the player's own pieces will be. Squares holding one of the
/// player's own pieces are dropped, because tapping those selects another piece.
pub fn premove_targets(
    variant: ChessVariant,
    fen: &str,
    from_square: &str,
    assumed: Vec<PremoveStep>,
) -> Result<Vec<PremoveTarget>, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        return Err(LokeachessCoreError::UnsupportedCapability {
            capability: "premove_targets is unavailable for custom-rule variants".to_string(),
        });
    }
    let pos = parse_variant_fen(variant, fen)?;
    if pos.is_game_over() {
        return Ok(Vec::new());
    }
    let from = parse_square_name(from_square)?;
    let mut board = pos.board().clone();
    for step in &assumed {
        apply_assumed_premove(&mut board, step)?;
    }
    let Some(piece) = board.piece_at(from) else {
        return Ok(Vec::new());
    };
    Ok(premove_geometry(piece, from)
        .into_iter()
        .filter(|(square, _)| {
            board
                .piece_at(*square)
                .map(|occupant| occupant.color != piece.color)
                .unwrap_or(true)
        })
        .map(|(square, promotes)| PremoveTarget {
            square: square.to_string(),
            promotes,
        })
        .collect())
}

/// Replays a queued premove on a board copy: the piece moves, captures whatever stands there,
/// promotes if asked, and takes its rook along when a king moves two files (castling).
fn apply_assumed_premove(
    board: &mut Board,
    step: &PremoveStep,
) -> Result<(), LokeachessCoreError> {
    let from = parse_square_name(&step.from_square)?;
    let to = parse_square_name(&step.to_square)?;
    let Some(piece) = board.remove_piece_at(from) else {
        return Ok(());
    };
    let (from_file, from_rank) = (square_file(from), square_rank(from));
    let (to_file, _) = (square_file(to), square_rank(to));
    if piece.role == Role::King && (to_file - from_file).abs() == 2 {
        let rook_from = square_at(if to_file > from_file { 7 } else { 0 }, from_rank);
        let rook_to = square_at(if to_file > from_file { 5 } else { 3 }, from_rank);
        if let (Some(rook_from), Some(rook_to)) = (rook_from, rook_to) {
            if let Some(rook) = board.remove_piece_at(rook_from) {
                board.set_piece_at(rook_to, rook);
            }
        }
    }
    let placed = match step.promotion {
        Some(role) if piece.role == Role::Pawn => Piece {
            color: piece.color,
            role: role.to_shakmaty(),
        },
        _ => piece,
    };
    board.set_piece_at(to, placed);
    Ok(())
}

const KNIGHT_STEPS: [(i8, i8); 8] = [
    (1, 2),
    (2, 1),
    (2, -1),
    (1, -2),
    (-1, -2),
    (-2, -1),
    (-2, 1),
    (-1, 2),
];

const KING_STEPS: [(i8, i8); 8] = [
    (1, 0),
    (1, 1),
    (0, 1),
    (-1, 1),
    (-1, 0),
    (-1, -1),
    (0, -1),
    (1, -1),
];

const BISHOP_DIRECTIONS: [(i8, i8); 4] = [(1, 1), (1, -1), (-1, -1), (-1, 1)];
const ROOK_DIRECTIONS: [(i8, i8); 4] = [(1, 0), (0, 1), (-1, 0), (0, -1)];

fn premove_geometry(piece: Piece, from: Square) -> Vec<(Square, bool)> {
    let file = square_file(from);
    let rank = square_rank(from);
    let white = piece.color == Color::White;
    let forward: i8 = if white { 1 } else { -1 };
    let last_rank: i8 = if white { 7 } else { 0 };
    let mut targets: Vec<(Square, bool)> = Vec::new();
    let mut push = |file: i8, rank: i8| {
        if let Some(square) = square_at(file, rank) {
            targets.push((square, rank == last_rank));
        }
    };
    match piece.role {
        Role::Pawn => {
            push(file, rank + forward);
            let start_rank = if white { 1 } else { 6 };
            if rank == start_rank {
                push(file, rank + 2 * forward);
            }
            push(file - 1, rank + forward);
            push(file + 1, rank + forward);
        }
        Role::Knight => {
            for (df, dr) in KNIGHT_STEPS {
                push(file + df, rank + dr);
            }
        }
        Role::Bishop => {
            for (df, dr) in BISHOP_DIRECTIONS {
                push_ray(&mut push, file, rank, df, dr);
            }
        }
        Role::Rook => {
            for (df, dr) in ROOK_DIRECTIONS {
                push_ray(&mut push, file, rank, df, dr);
            }
        }
        Role::Queen => {
            for (df, dr) in BISHOP_DIRECTIONS.iter().chain(ROOK_DIRECTIONS.iter()) {
                push_ray(&mut push, file, rank, *df, *dr);
            }
        }
        Role::King => {
            for (df, dr) in KING_STEPS {
                push(file + df, rank + dr);
            }
            // Castling is premoved by moving the king onto the square it would land on.
            if rank == if white { 0 } else { 7 } && file == 4 {
                push(6, rank);
                push(2, rank);
            }
        }
    }
    targets
}

fn push_ray(push: &mut impl FnMut(i8, i8), file: i8, rank: i8, df: i8, dr: i8) {
    let mut current_file = file + df;
    let mut current_rank = rank + dr;
    while let Some(_square) = square_at(current_file, current_rank) {
        push(current_file, current_rank);
        current_file += df;
        current_rank += dr;
    }
}

fn square_file(square: Square) -> i8 {
    i32::from(square) as i8 % 8
}

fn square_rank(square: Square) -> i8 {
    i32::from(square) as i8 / 8
}

fn square_at(file: i8, rank: i8) -> Option<Square> {
    if !(0..8).contains(&file) || !(0..8).contains(&rank) {
        return None;
    }
    Some(Square::from_coords(
        File::new(file as u32),
        Rank::new(rank as u32),
    ))
}

pub fn apply_move_squares(
    fen: &str,
    from_square: &str,
    to_square: &str,
    promotion: Option<PieceRole>,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    apply_variant_move_squares(
        ChessVariant::Standard,
        fen,
        from_square,
        to_square,
        promotion,
    )
}

pub fn apply_variant_move_squares(
    variant: ChessVariant,
    fen: &str,
    from_square: &str,
    to_square: &str,
    promotion: Option<PieceRole>,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        return apply_custom_move_squares(
            variant,
            fen,
            from_square,
            to_square,
            promotion,
        );
    }
    let pos = parse_variant_fen(variant, fen)?;
    if pos.is_game_over() {
        return Err(LokeachessCoreError::IllegalMove {
            detail: "Cannot submit move after game has ended.".to_string(),
        });
    }

    let from = parse_square_name(from_square)?;
    let to = parse_square_name(to_square)?;
    let promo_role: Option<Role> = promotion.map(PieceRole::to_shakmaty);
    let castling_mode = pos.castles().mode();

    let mut matched_move: Option<Move> = None;
    for candidate in pos.legal_moves() {
        if matches!(candidate, Move::Put { .. }) {
            continue;
        }
        let uci = candidate.to_uci(castling_mode).to_string();
        if uci.len() < 4 {
            continue;
        }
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
    let (_, applied) = apply_resolved_move(&pos, variant, mv, &mut counts)?;
    Ok(applied)
}

pub fn apply_uci_move(
    fen: &str,
    uci: &str,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    apply_variant_uci_move(ChessVariant::Standard, fen, uci)
}

pub fn apply_variant_uci_move(
    variant: ChessVariant,
    fen: &str,
    uci: &str,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        return apply_custom_uci_move(variant, fen, uci);
    }
    let pos = parse_variant_fen(variant, fen)?;
    if pos.is_game_over() {
        return Err(LokeachessCoreError::IllegalMove {
            detail: "Cannot submit move after game has ended.".to_string(),
        });
    }
    let mv = resolve_uci_move(&pos, uci)?;
    let mut counts = HashMap::new();
    counts.insert(repetition_key(&pos), 1);
    let (_, applied) = apply_resolved_move(&pos, variant, mv, &mut counts)?;
    Ok(applied)
}

pub fn replay_game_line(
    initial_fen: Option<&str>,
    moves_uci: &[String],
) -> Result<GameReplayResult, LokeachessCoreError> {
    replay_variant_game_line(ChessVariant::Standard, initial_fen, moves_uci)
}

pub fn replay_variant_game_line(
    variant: ChessVariant,
    initial_fen: Option<&str>,
    moves_uci: &[String],
) -> Result<GameReplayResult, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        let start_fen_str = initial_fen
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(STANDARD_START_FEN);
        let start = parse_custom_fen(variant, start_fen_str)?;
        let canonical_initial_fen = start.fen();
        let (pos, applied_moves, last_rep_count) =
            replay_custom_game_line(variant, Some(&canonical_initial_fen), moves_uci)?;
        return Ok(GameReplayResult {
            initial_fen: canonical_initial_fen,
            current_position: build_custom_snapshot(&pos, last_rep_count),
            applied_moves,
        });
    }
    let start_fen_str = initial_fen
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(STANDARD_START_FEN);
    let mut pos = parse_variant_fen(variant, start_fen_str)?;
    let canonical_initial_fen = position_to_fen(&pos);

    let mut counts = HashMap::new();
    counts.insert(repetition_key(&pos), 1);
    let mut last_rep_count = 1;
    let mut applied_moves = Vec::with_capacity(moves_uci.len());

    for (idx, raw_uci) in moves_uci.iter().enumerate() {
        let current_snapshot = build_snapshot(&pos, variant, last_rep_count);
        if !matches!(current_snapshot.outcome, GameOutcome::Ongoing) {
            return Err(LokeachessCoreError::IllegalMove {
                detail: format!(
                    "Move #{} ('{raw_uci}') appears after the game has already ended.",
                    idx + 1
                ),
            });
        }
        let mv = resolve_uci_move(&pos, raw_uci)?;
        let (next_pos, applied) = apply_resolved_move(&pos, variant, mv, &mut counts)?;
        last_rep_count = *counts.get(&repetition_key(&next_pos)).unwrap_or(&1);
        pos = next_pos;
        applied_moves.push(applied);
    }

    let current_position = build_snapshot(&pos, variant, last_rep_count);
    Ok(GameReplayResult {
        initial_fen: canonical_initial_fen,
        current_position,
        applied_moves,
    })
}

pub fn variant_start_fen(
    variant: ChessVariant,
    seed: u64,
) -> Result<String, LokeachessCoreError> {
    if variant.requires_custom_fen() {
        return Err(LokeachessCoreError::InvalidInput {
            detail: "From Position requires an explicit starting FEN.".to_string(),
        });
    }
    if variant == ChessVariant::Chess960 {
        return Ok(generate_chess960_start_fen(seed));
    }
    if matches!(variant, ChessVariant::DuckChess) {
        return Ok(STANDARD_START_FEN.to_string());
    }
    let (shakmaty_variant, _) = variant_engine_config(variant);
    Ok(position_to_fen(&VariantPosition::new(shakmaty_variant)))
}

fn generate_chess960_start_fen(seed: u64) -> String {
    let mut state = seed.wrapping_add(0x9E37_79B9_7F4A_7C15);
    let mut back_rank: [Option<char>; 8] = [None; 8];

    let light_files = [1usize, 3, 5, 7];
    let light_bishop = light_files[next_random(&mut state) as usize % light_files.len()];
    back_rank[light_bishop] = Some('b');

    let dark_files = [0usize, 2, 4, 6];
    let dark_bishop = dark_files[next_random(&mut state) as usize % dark_files.len()];
    back_rank[dark_bishop] = Some('b');

    let mut free: Vec<usize> = (0..8).filter(|i| back_rank[*i].is_none()).collect();
    let queen_index = next_random(&mut state) as usize % free.len();
    back_rank[free.remove(queen_index)] = Some('q');

    let knight_one_index = next_random(&mut state) as usize % free.len();
    let knight_one = free.remove(knight_one_index);
    back_rank[knight_one] = Some('n');
    let knight_two_index = next_random(&mut state) as usize % free.len();
    let knight_two = free.remove(knight_two_index);
    back_rank[knight_two] = Some('n');

    let rook_one = free[0];
    let king = free[1];
    let rook_two = free[2];
    back_rank[rook_one] = Some('r');
    back_rank[king] = Some('k');
    back_rank[rook_two] = Some('r');

    let white_rank: String = back_rank.iter().map(|piece| piece.unwrap().to_ascii_uppercase()).collect();
    let black_rank: String = back_rank.iter().map(|piece| piece.unwrap()).collect();
    let rights = format!(
        "{}{}{}{}",
        (b'A' + rook_one as u8) as char,
        (b'A' + rook_two as u8) as char,
        (b'a' + rook_one as u8) as char,
        (b'a' + rook_two as u8) as char,
    );
    format!(
        "{black_rank}/pppppppp/8/8/8/8/PPPPPPPP/{white_rank} w {rights} - 0 1"
    )
}

fn next_random(state: &mut u64) -> u64 {
    *state = state.wrapping_add(0x9E37_79B9_7F4A_7C15);
    let mut z = *state;
    z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
    z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
    z ^ (z >> 31)
}

struct PgnGameCollector {
    headers: Vec<PgnHeader>,
    initial_fen_override: Option<String>,
    pos: Option<VariantPosition>,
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
    fn ensure_position(&mut self) -> Result<&mut VariantPosition, LokeachessCoreError> {
        if self.pos.is_none() {
            let start = self
                .initial_fen_override
                .as_deref()
                .unwrap_or(STANDARD_START_FEN);
            let chess = parse_variant_fen(ChessVariant::Standard, start)?;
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

        match apply_resolved_move(&pos, ChessVariant::Standard, mv, &mut self.repetition_counts) {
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
            Some(f) => position_to_fen(&parse_variant_fen(ChessVariant::Standard, f)?),
            None => STANDARD_START_FEN.to_string(),
        };
        let snapshot = build_snapshot(&pos, ChessVariant::Standard, self.last_rep_count);
        let derived_result = match &snapshot.outcome {
            GameOutcome::Checkmate {
                winner: ChessColor::White,
            }
            | GameOutcome::VariantWin {
                winner: ChessColor::White,
            } => "1-0",
            GameOutcome::Checkmate {
                winner: ChessColor::Black,
            }
            | GameOutcome::VariantWin {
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

pub fn parse_variant_pgn_game(
    variant: ChessVariant,
    pgn: &str,
) -> Result<ParsedPgnGame, LokeachessCoreError> {
    if matches!(variant, ChessVariant::DuckChess) {
        parse_custom_pgn_game(variant, pgn)
    } else {
        parse_pgn_game(pgn)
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
            }
            | GameOutcome::VariantWin {
                winner: ChessColor::White,
            } => "1-0".to_string(),
            GameOutcome::Checkmate {
                winner: ChessColor::Black,
            }
            | GameOutcome::VariantWin {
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

pub fn export_variant_pgn_game(
    variant: ChessVariant,
    headers: &[PgnHeader],
    initial_fen: Option<&str>,
    moves_uci: &[String],
    result_override: Option<&str>,
) -> Result<String, LokeachessCoreError> {
    if !matches!(variant, ChessVariant::DuckChess) {
        return export_pgn_game(headers, initial_fen, moves_uci, result_override);
    }
    let start_fen = initial_fen
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(STANDARD_START_FEN);
    let start = parse_custom_fen(variant, start_fen)?;
    let (final_pos, applied_moves, _) =
        replay_custom_game_line(variant, Some(&start.fen()), moves_uci)?;
    let final_snapshot = build_custom_snapshot(&final_pos, 1);
    let result_tag = result_override
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .unwrap_or_else(|| match &final_snapshot.outcome {
            GameOutcome::Checkmate {
                winner: ChessColor::White,
            }
            | GameOutcome::VariantWin {
                winner: ChessColor::White,
            } => "1-0".to_string(),
            GameOutcome::Checkmate {
                winner: ChessColor::Black,
            }
            | GameOutcome::VariantWin {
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
        out.push_str(&format!("[Variant \"{}\"]\n", variant.display_name()));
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
        if !has_header("Variant") {
            out.push_str(&format!("[Variant \"{}\"]\n", variant.display_name()));
        }
        out.push_str(&format!("[Result \"{result_tag}\"]\n"));
    }
    if start.fen() != STANDARD_START_FEN {
        if !has_header("SetUp") {
            out.push_str("[SetUp \"1\"]\n");
        }
        if !has_header("FEN") {
            out.push_str(&format!("[FEN \"{}\"]\n", start.fen()));
        }
    }
    out.push('\n');

    let mut fullmove = start.fullmoves.get();
    let mut white_turn = start.turn == shakmaty::Color::White;
    let mut tokens = Vec::new();
    for (idx, applied) in applied_moves.iter().enumerate() {
        if applied.is_duck_move {
            tokens.push(applied.san.clone());
            if !white_turn {
                fullmove += 1;
            }
            white_turn = !white_turn;
            continue;
        }
        if white_turn {
            tokens.push(format!("{fullmove}. {}", applied.san));
        } else if idx == 0 {
            tokens.push(format!("{fullmove}... {}", applied.san));
        } else {
            tokens.push(applied.san.clone());
        }
    }
    tokens.push(result_tag);
    out.push_str(&tokens.join(" "));
    out.push('\n');
    Ok(out)
}
