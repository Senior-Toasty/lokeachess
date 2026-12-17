use std::collections::HashMap;
use std::num::NonZeroU32;

use shakmaty::{attacks, Bitboard, Board, CastlingMode, Color, File, Move, Rank, Role, Square};

use crate::chess::engine::STANDARD_START_FEN;
use crate::chess::types::{
    AppliedMoveResult, BoardPiece, ChessColor, ChessPiece, ChessVariant, DrawReason, GameOutcome,
    LegalMoveInfo, ParsedPgnGame, PgnHeader, PieceRole, PositionSnapshot,
};
use crate::error::LokeachessCoreError;

const DUCK_FEN_EXTENSION: &str = "d";

#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct CustomPosition {
    pub variant: ChessVariant,
    pub board: Board,
    pub turn: Color,
    pub castling_rights: Bitboard,
    pub ep_square: Option<Square>,
    pub halfmoves: u32,
    pub fullmoves: NonZeroU32,
    pub duck: Option<Square>,
    pub duck_placement_required: bool,
}

impl CustomPosition {
    fn occupied(&self) -> Bitboard {
        self.board.occupied() | self.duck.map(Bitboard::from).unwrap_or(Bitboard::EMPTY)
    }

    fn is_duck_variant(&self) -> bool {
        self.variant == ChessVariant::DuckChess
    }

    fn duck_bitboard(&self) -> Bitboard {
        self.duck.map(Bitboard::from).unwrap_or(Bitboard::EMPTY)
    }

    fn king_square(&self, color: Color) -> Option<Square> {
        self.board.king_of(color)
    }

    pub(crate) fn fen(&self) -> String {
        let board = self.board_fen();
        let mut fen = format!(
            "{} {} {} {} {} {}",
            board,
            self.turn.char(),
            self.castling_rights_string(),
            self.ep_square.map(|sq| sq.to_string()).unwrap_or_else(|| "-".to_string()),
            self.halfmoves,
            self.fullmoves.get(),
        );
        if self.duck_placement_required {
            fen.push(' ');
            fen.push_str(DUCK_FEN_EXTENSION);
        }
        fen
    }

    fn board_fen(&self) -> String {
        let mut out = String::with_capacity(80);
        for rank_idx in (0..8u32).rev() {
            let rank = Rank::new(rank_idx);
            let mut empty = 0u32;
            for file_idx in 0..8u32 {
                let file = File::new(file_idx);
                let square = Square::from_coords(file, rank);
                if self.duck == Some(square) {
                    if empty > 0 {
                        out.push(char::from_digit(empty, 10).expect("rank run fits a digit"));
                        empty = 0;
                    }
                    out.push('*');
                } else if let Some(piece) = self.board.piece_at(square) {
                    if empty > 0 {
                        out.push(char::from_digit(empty, 10).expect("rank run fits a digit"));
                        empty = 0;
                    }
                    out.push(piece.char());
                } else {
                    empty += 1;
                }
            }
            if empty > 0 {
                out.push(char::from_digit(empty, 10).expect("rank run fits a digit"));
            }
            if rank_idx > 0 {
                out.push('/');
            }
        }
        out
    }

    fn castling_rights_string(&self) -> String {
        let mut rights = String::new();
        if self.castling_rights.contains(Square::H1) {
            rights.push('K');
        }
        if self.castling_rights.contains(Square::A1) {
            rights.push('Q');
        }
        if self.castling_rights.contains(Square::H8) {
            rights.push('k');
        }
        if self.castling_rights.contains(Square::A8) {
            rights.push('q');
        }
        if rights.is_empty() {
            "-".to_string()
        } else {
            rights
        }
    }

    pub(crate) fn repetition_key(&self) -> String {
        let fen = self.fen();
        let fields = fen.split_whitespace().collect::<Vec<_>>();
        let keep = fields.len().saturating_sub(2);
        fields.into_iter().take(keep).collect::<Vec<_>>().join(" ")
    }

    pub(crate) fn legal_moves(&self) -> Vec<Move> {
        if self.is_game_over() || self.duck_placement_required {
            return Vec::new();
        }
        self.piece_moves()
    }

    /// Duck squares the mover may pick: every empty square except the one the duck
    /// already occupies. Duck Chess has no check, so a placement is never rejected for
    /// exposing the king.
    pub(crate) fn legal_duck_moves(&self) -> Vec<Square> {
        if !self.duck_placement_required {
            return Vec::new();
        }
        let mut squares = Vec::new();
        for sq in !self.occupied() {
            if Some(sq) != self.duck {
                squares.push(sq);
            }
        }
        squares
    }

    pub(crate) fn is_game_over(&self) -> bool {
        !matches!(self.outcome(), GameOutcome::Ongoing)
    }

    pub(crate) fn outcome(&self) -> GameOutcome {
        let white_king = self.king_square(Color::White);
        let black_king = self.king_square(Color::Black);
        match (white_king, black_king) {
            (Some(_), None) => GameOutcome::VariantWin {
                winner: ChessColor::White,
            },
            (None, Some(_)) => GameOutcome::VariantWin {
                winner: ChessColor::Black,
            },
            (None, None) => GameOutcome::Draw {
                reason: DrawReason::VariantDraw,
            },
            (Some(_), Some(_)) => {
                if self.duck_placement_required {
                    if self.legal_duck_moves().is_empty() {
                        GameOutcome::VariantWin {
                            winner: ChessColor::from_shakmaty(self.turn),
                        }
                    } else {
                        GameOutcome::Ongoing
                    }
                } else if self.piece_moves().is_empty() {
                    // Duck Chess "fowling": the player without a move wins, which is what
                    // Fairy-Stockfish does (its duck variant scores a stalemate as a win
                    // for the side to move).
                    GameOutcome::VariantWin {
                        winner: ChessColor::from_shakmaty(self.turn),
                    }
                } else {
                    GameOutcome::Ongoing
                }
            }
        }
    }

    fn duck_turn_is_legal(&self, mv: &Move) -> bool {
        let next = match self.apply_piece_move_unchecked(mv) {
            Ok(next) => next,
            Err(_) => return false,
        };
        if next.king_square(self.turn.other()).is_none() {
            // Capturing the king ends the game, so there is no duck step left to place.
            return true;
        }
        next.duck_placement_required && !next.legal_duck_moves().is_empty()
    }

    fn piece_moves(&self) -> Vec<Move> {
        let mut moves = self.piece_moves_unfiltered();
        if self.is_duck_variant() {
            // Only moves that leave at least one duck square keep the turn playable.
            moves.retain(|mv| self.duck_turn_is_legal(mv));
        }
        moves
    }

    fn piece_moves_unfiltered(&self) -> Vec<Move> {
        let mut moves = Vec::new();
        let us = self.turn;
        let occupied = self.occupied();
        let duck = self.duck_bitboard();

        for from in self.board.by_color(us) {
            let piece = self
                .board
                .piece_at(from)
                .expect("bitboard iteration only yields occupied squares");
            match piece.role {
                Role::Pawn => self.gen_pawn_moves(from, &mut moves),
                Role::Knight | Role::Bishop | Role::Rook | Role::Queen | Role::King => {
                    let targets = attacks::attacks(from, piece, occupied)
                        & !self.board.by_color(us)
                        & !duck;
                    for to in targets {
                        moves.push(Move::Normal {
                            role: piece.role,
                            from,
                            capture: self.board.piece_at(to).map(|p| p.role),
                            to,
                            promotion: None,
                        });
                    }
                    if piece.role == Role::King {
                        self.gen_castling_moves(from, &mut moves);
                    }
                }
            }
        }
        moves
    }

    fn gen_pawn_moves(&self, from: Square, moves: &mut Vec<Move>) {
        let us = self.turn;
        let direction: i32 = if us == Color::White { 8 } else { -8 };
        let start_rank = if us == Color::White { Rank::Second } else { Rank::Seventh };
        let promotion_rank = if us == Color::White { Rank::Eighth } else { Rank::First };
        let occupied = self.occupied();
        let duck = self.duck_bitboard();

        if let Some(one) = from.offset(direction) {
            if !occupied.contains(one) {
                if one.rank() == promotion_rank {
                    self.push_promotions(from, one, None, moves);
                } else {
                    moves.push(Move::Normal {
                        role: Role::Pawn,
                        from,
                        capture: None,
                        to: one,
                        promotion: None,
                    });
                    if from.rank() == start_rank {
                        if let Some(two) = one.offset(direction) {
                            if !occupied.contains(two) {
                                moves.push(Move::Normal {
                                    role: Role::Pawn,
                                    from,
                                    capture: None,
                                    to: two,
                                    promotion: None,
                                });
                            }
                        }
                    }
                }
            }
        }

        for to in attacks::pawn_attacks(us, from) {
            if duck.contains(to) {
                continue;
            }
            if let Some(captured) = self.board.piece_at(to) {
                if captured.color != us {
                    if to.rank() == promotion_rank {
                        self.push_promotions(from, to, Some(captured.role), moves);
                    } else {
                        moves.push(Move::Normal {
                            role: Role::Pawn,
                            from,
                            capture: Some(captured.role),
                            to,
                            promotion: None,
                        });
                    }
                }
            } else if self.ep_square == Some(to) {
                let captured_square = if us == Color::White {
                    to.offset(-8)
                } else {
                    to.offset(8)
                };
                if let Some(captured_square) = captured_square {
                    if let Some(captured) = self.board.piece_at(captured_square) {
                        if captured.color != us && captured.role == Role::Pawn {
                            moves.push(Move::EnPassant { from, to });
                        }
                    }
                }
            }
        }
    }

    fn push_promotions(
        &self,
        from: Square,
        to: Square,
        capture: Option<Role>,
        moves: &mut Vec<Move>,
    ) {
        for promotion in [Role::Queen, Role::Rook, Role::Bishop, Role::Knight] {
            moves.push(Move::Normal {
                role: Role::Pawn,
                from,
                capture,
                to,
                promotion: Some(promotion),
            });
        }
    }

    fn gen_castling_moves(&self, king: Square, moves: &mut Vec<Move>) {
        let us = self.turn;
        let home_rank = if us == Color::White { Rank::First } else { Rank::Eighth };
        let expected_king = if us == Color::White { Square::E1 } else { Square::E8 };
        if king != expected_king || king.rank() != home_rank {
            return;
        }
        let occupied = self.occupied();
        let (king_rook, queen_rook) = if us == Color::White {
            (Square::H1, Square::A1)
        } else {
            (Square::H8, Square::A8)
        };
        let (king_path, queen_path) = if us == Color::White {
            ([Square::F1, Square::G1], [Square::B1, Square::C1, Square::D1])
        } else {
            ([Square::F8, Square::G8], [Square::B8, Square::C8, Square::D8])
        };
        // Duck Chess has no check, so castling keeps only the movement rules: the king
        // and rook must still be at home with their rights, and every square between
        // them (the duck included) must be empty.
        if self.castling_rights.contains(king_rook)
            && self.rook_present(king_rook, us)
            && king_path.iter().all(|sq| !occupied.contains(*sq))
        {
            moves.push(Move::Castle {
                king,
                rook: king_rook,
            });
        }
        if self.castling_rights.contains(queen_rook)
            && self.rook_present(queen_rook, us)
            && queen_path.iter().all(|sq| !occupied.contains(*sq))
        {
            moves.push(Move::Castle {
                king,
                rook: queen_rook,
            });
        }
    }

    fn rook_present(&self, square: Square, color: Color) -> bool {
        self.board
            .piece_at(square)
            .is_some_and(|piece| piece.color == color && piece.role == Role::Rook)
    }

    pub(crate) fn apply_piece_move(&self, mv: &Move) -> Result<Self, LokeachessCoreError> {
        if self.duck_placement_required {
            return Err(LokeachessCoreError::IllegalMove {
                detail: "Place the duck before moving another piece.".to_string(),
            });
        }
        if self.is_game_over() {
            return Err(LokeachessCoreError::IllegalMove {
                detail: "Cannot submit move after game has ended.".to_string(),
            });
        }
        if !self.piece_moves().iter().any(|candidate| candidate == mv) {
            return Err(LokeachessCoreError::IllegalMove {
                detail: format!("Illegal move '{}'", move_uci(mv)),
            });
        }
        self.apply_piece_move_unchecked(mv)
    }

    fn apply_piece_move_unchecked(&self, mv: &Move) -> Result<Self, LokeachessCoreError> {
        let mover = self.turn;
        let mut next = self.clone();
        let mut captured_king = false;
        match *mv {
            Move::Normal {
                role,
                from,
                capture,
                to,
                promotion,
            } => {
                let _ = next.board.remove_piece_at(from);
                if capture.is_some() {
                    if let Some(captured) = next.board.remove_piece_at(to) {
                        captured_king = captured.role == Role::King;
                    }
                }
                next.board.set_piece_at(
                    to,
                    shakmaty::Piece {
                        color: mover,
                        role: promotion.unwrap_or(role),
                    },
                );
            }
            Move::EnPassant { from, to } => {
                let _ = next.board.remove_piece_at(from);
                let captured_square = if mover == Color::White {
                    to.offset(-8)
                } else {
                    to.offset(8)
                };
                if let Some(captured_square) = captured_square {
                    let _ = next.board.remove_piece_at(captured_square);
                }
                next.board.set_piece_at(
                    to,
                    shakmaty::Piece {
                        color: mover,
                        role: Role::Pawn,
                    },
                );
            }
            Move::Castle { king, rook } => {
                let _ = next.board.remove_piece_at(king);
                let _ = next.board.remove_piece_at(rook);
                let king_to = if rook.file() > king.file() {
                    Square::from_coords(File::G, king.rank())
                } else {
                    Square::from_coords(File::C, king.rank())
                };
                let rook_to = if rook.file() > king.file() {
                    Square::from_coords(File::F, king.rank())
                } else {
                    Square::from_coords(File::D, king.rank())
                };
                next.board.set_piece_at(
                    king_to,
                    shakmaty::Piece {
                        color: mover,
                        role: Role::King,
                    },
                );
                next.board.set_piece_at(
                    rook_to,
                    shakmaty::Piece {
                        color: mover,
                        role: Role::Rook,
                    },
                );
                next.clear_castling_for_color(mover);
            }
            Move::Put { .. } => {
                return Err(LokeachessCoreError::UnsupportedCapability {
                    capability: "Drops are not supported in this variant".to_string(),
                });
            }
        }

        if let Move::Normal {
            from,
            to,
            role,
            capture,
            ..
        } = *mv
        {
            if role == Role::King {
                next.clear_castling_for_color(mover);
            }
            next.clear_castling_for_square(from);
            if capture.is_some() {
                next.clear_castling_for_square(to);
            }
        }

        next.ep_square = match *mv {
            Move::Normal {
                role: Role::Pawn,
                from,
                to,
                capture: None,
                promotion: None,
            } if from.file() == to.file() && from.rank().distance(to.rank()) == 2 => {
                Some(Square::from_coords(
                    from.file(),
                    if mover == Color::White {
                        Rank::Third
                    } else {
                        Rank::Sixth
                    },
                ))
            }
            _ => None,
        };

        let zeroing = match *mv {
            Move::Normal { role, capture, .. } => role == Role::Pawn || capture.is_some(),
            Move::EnPassant { .. } => true,
            Move::Castle { .. } => false,
            Move::Put { .. } => true,
        };
        next.halfmoves = if zeroing {
            0
        } else {
            self.halfmoves.saturating_add(1)
        };

        if captured_king {
            next.duck_placement_required = false;
            next.turn = mover;
        } else if self.is_duck_variant() {
            next.duck_placement_required = true;
        } else {
            next.turn = mover.other();
            if mover == Color::Black && !self.is_duck_variant() {
                next.fullmoves = NonZeroU32::new(self.fullmoves.get().saturating_add(1))
                    .unwrap_or(self.fullmoves);
            }
        }

        Ok(next)
    }

    pub(crate) fn apply_duck_move(&self, to: Square) -> Result<Self, LokeachessCoreError> {
        if !self.is_duck_variant() {
            return Err(LokeachessCoreError::IllegalMove {
                detail: "This variant has no duck.".to_string(),
            });
        }
        if !self.duck_placement_required {
            return Err(LokeachessCoreError::IllegalMove {
                detail: "No duck placement is pending.".to_string(),
            });
        }
        if !self.legal_duck_moves().contains(&to) {
            return Err(LokeachessCoreError::IllegalMove {
                detail: format!("Illegal duck placement on '{to}'"),
            });
        }
        let mover = self.turn;
        let mut next = self.clone();
        next.duck = Some(to);
        next.duck_placement_required = false;
        next.turn = mover.other();
        if mover == Color::Black {
            next.fullmoves =
                NonZeroU32::new(self.fullmoves.get().saturating_add(1)).unwrap_or(self.fullmoves);
        }
        Ok(next)
    }

    fn clear_castling_for_color(&mut self, color: Color) {
        let squares = if color == Color::White {
            Bitboard::from(Square::H1) | Bitboard::from(Square::A1)
        } else {
            Bitboard::from(Square::H8) | Bitboard::from(Square::A8)
        };
        self.castling_rights &= !squares;
    }

    fn clear_castling_for_square(&mut self, square: Square) {
        if matches!(square, Square::H1 | Square::A1 | Square::H8 | Square::A8) {
            self.castling_rights &= !Bitboard::from(square);
        }
    }

}

fn move_uci(mv: &Move) -> String {
    mv.to_uci(CastlingMode::Standard).to_string()
}

pub(crate) fn parse_custom_fen(
    variant: ChessVariant,
    fen_str: &str,
) -> Result<CustomPosition, LokeachessCoreError> {
    if !matches!(variant, ChessVariant::DuckChess) {
        return Err(LokeachessCoreError::InvalidInput {
            detail: format!("{variant:?} is not a custom variant."),
        });
    }
    let trimmed = fen_str.trim();
    if trimmed.is_empty() {
        return Err(LokeachessCoreError::InvalidFen {
            detail: "FEN string must not be empty.".to_string(),
        });
    }
    let fields = trimmed.split_whitespace().collect::<Vec<_>>();
    if fields.len() < 6 || fields.len() > 7 {
        return Err(LokeachessCoreError::InvalidFen {
            detail: format!("A FEN must have 6 fields (plus an optional duck-step marker): '{trimmed}'"),
        });
    }
    let pending = if fields.len() == 7 {
        match fields[6] {
            "d" | "duck" | "pending" => true,
            other => {
                return Err(LokeachessCoreError::InvalidFen {
                    detail: format!("Unknown FEN extension field '{other}'."),
                });
            }
        }
    } else {
        false
    };
    if pending && variant != ChessVariant::DuckChess {
        return Err(LokeachessCoreError::InvalidFen {
            detail: "Only Duck Chess uses the duck-step marker.".to_string(),
        });
    }

    let rank_fields = fields[0].split('/').collect::<Vec<_>>();
    if rank_fields.len() != 8 {
        return Err(LokeachessCoreError::InvalidFen {
            detail: format!("FEN board field must have 8 ranks: '{}'", fields[0]),
        });
    }

    let mut normalized_board = String::with_capacity(fields[0].len());
    let mut duck = None;
    for (rank_idx, rank_field) in rank_fields.iter().enumerate() {
        let rank = Rank::new(7 - rank_idx as u32);
        let mut file_idx = 0u32;
        let mut empty = 0u32;
        for ch in rank_field.chars() {
            if let Some(digit) = ch.to_digit(10) {
                if digit == 0 || file_idx + digit > 8 {
                    return Err(LokeachessCoreError::InvalidFen {
                        detail: format!("Invalid rank '{rank_field}' in FEN."),
                    });
                }
                file_idx += digit;
                empty += digit;
            } else if ch == '*' {
                if file_idx >= 8 {
                    return Err(LokeachessCoreError::InvalidFen {
                        detail: format!("Duck marker overflows rank '{rank_field}' in FEN."),
                    });
                }
                if variant != ChessVariant::DuckChess {
                    return Err(LokeachessCoreError::InvalidFen {
                        detail: "The '*' duck marker is only valid in Duck Chess.".to_string(),
                    });
                }
                if duck.is_some() {
                    return Err(LokeachessCoreError::InvalidFen {
                        detail: "A Duck Chess FEN may contain only one duck.".to_string(),
                    });
                }
                duck = Some(Square::from_coords(File::new(file_idx), rank));
                file_idx += 1;
                empty += 1;
            } else if Role::from_char(ch).is_some() {
                if empty > 0 {
                    normalized_board.push(char::from_digit(empty, 10).expect("rank run fits"));
                    empty = 0;
                }
                normalized_board.push(ch);
                file_idx += 1;
            } else {
                return Err(LokeachessCoreError::InvalidFen {
                    detail: format!("Invalid character '{ch}' in FEN board field."),
                });
            }
        }
        if file_idx != 8 {
            return Err(LokeachessCoreError::InvalidFen {
                detail: format!("Rank '{rank_field}' does not contain 8 files."),
            });
        }
        if empty > 0 {
            normalized_board.push(char::from_digit(empty, 10).expect("rank run fits"));
        }
        if rank_idx < 7 {
            normalized_board.push('/');
        }
    }

    let standard_fen = format!(
        "{} {} {} {} {} {}",
        normalized_board, fields[1], fields[2], fields[3], fields[4], fields[5]
    );
    let fen: shakmaty::fen::Fen = standard_fen.parse().map_err(|err| LokeachessCoreError::InvalidFen {
        detail: format!("Malformed FEN '{trimmed}': {err}"),
    })?;
    let setup = fen.into_setup();

    Ok(CustomPosition {
        variant,
        board: setup.board,
        turn: setup.turn,
        castling_rights: setup.castling_rights,
        ep_square: setup.ep_square,
        halfmoves: setup.halfmoves,
        fullmoves: setup.fullmoves,
        duck,
        duck_placement_required: pending,
    })
}

pub(crate) fn build_legal_move_info(pos: &CustomPosition, mv: &Move) -> LegalMoveInfo {
    let uci = move_uci(mv);
    let from_square = uci.get(..2).unwrap_or_default().to_string();
    let to_square = uci.get(2..4).unwrap_or_default().to_string();
    LegalMoveInfo {
        uci,
        san: san_for_move(pos, mv),
        from_square,
        to_square,
        promotion: mv.promotion().map(PieceRole::from_shakmaty),
        is_capture: mv.is_capture(),
        is_castling: mv.is_castle(),
        is_en_passant: mv.is_en_passant(),
        is_drop: false,
        captured_role: mv.capture().map(PieceRole::from_shakmaty),
        is_duck_move: false,
    }
}

pub(crate) fn duck_legal_move_info(to: Square) -> LegalMoveInfo {
    LegalMoveInfo {
        uci: format!("D@{to}"),
        san: format!("D@{to}"),
        from_square: String::new(),
        to_square: to.to_string(),
        promotion: None,
        is_capture: false,
        is_castling: false,
        is_en_passant: false,
        is_drop: false,
        captured_role: None,
        is_duck_move: true,
    }
}

pub(crate) fn san_for_move(pos: &CustomPosition, mv: &Move) -> String {
    match *mv {
        Move::Normal {
            role,
            from,
            capture,
            to,
            promotion,
        } => {
            let mut san = String::new();
            if role == Role::Pawn {
                if capture.is_some() {
                    san.push(from.file().char());
                    san.push('x');
                }
            } else {
                san.push(role.upper_char());
                let alternatives = pos
                    .piece_moves()
                    .into_iter()
                    .filter(|candidate| {
                        candidate != mv
                            && candidate.role() == role
                            && candidate.to() == to
                            && candidate.from() != Some(from)
                    })
                    .collect::<Vec<_>>();
                if !alternatives.is_empty() {
                    let same_file = alternatives
                        .iter()
                        .any(|candidate| candidate.from().is_some_and(|sq| sq.file() == from.file()));
                    let same_rank = alternatives
                        .iter()
                        .any(|candidate| candidate.from().is_some_and(|sq| sq.rank() == from.rank()));
                    if !same_file {
                        san.push(from.file().char());
                    } else if !same_rank {
                        san.push(from.rank().char());
                    } else {
                        san.push(from.file().char());
                        san.push(from.rank().char());
                    }
                }
                if capture.is_some() {
                    san.push('x');
                }
            }
            san.push_str(&to.to_string());
            if let Some(promotion) = promotion {
                san.push('=');
                san.push(promotion.upper_char());
            }
            san
        }
        Move::EnPassant { from, to } => format!("{}x{}", from.file().char(), to),
        Move::Castle { king, rook } => {
            if rook.file() > king.file() {
                "O-O".to_string()
            } else {
                "O-O-O".to_string()
            }
        }
        Move::Put { role, to } => format!("{}@{}", role.upper_char(), to),
    }
}

pub(crate) fn apply_custom_move(
    pos: &CustomPosition,
    mv: &Move,
    repetition_counts: &mut HashMap<String, u32>,
) -> Result<(CustomPosition, AppliedMoveResult), LokeachessCoreError> {
    let fen_before = pos.fen();
    let moved_side = ChessColor::from_shakmaty(pos.turn);
    let uci = move_uci(mv);
    let san = san_for_move(pos, mv);
    let captured_piece = mv.capture().map(|role| ChessPiece {
        color: moved_side.opposite(),
        role: PieceRole::from_shakmaty(role),
    });
    let promotion = mv.promotion().map(PieceRole::from_shakmaty);
    let is_castling = mv.is_castle();
    let is_en_passant = mv.is_en_passant();
    let next = pos.apply_piece_move(mv)?;
    let key = next.repetition_key();
    let count = repetition_counts.entry(key).or_insert(0);
    *count += 1;
    let rep_count = *count;
    let snapshot_after = build_snapshot(&next, rep_count);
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
        is_drop: false,
        is_duck_move: false,
        position_after: snapshot_after,
    };
    Ok((next, result))
}

pub(crate) fn apply_custom_duck_move(
    pos: &CustomPosition,
    to: Square,
    repetition_counts: &mut HashMap<String, u32>,
) -> Result<(CustomPosition, AppliedMoveResult), LokeachessCoreError> {
    let fen_before = pos.fen();
    let moved_side = ChessColor::from_shakmaty(pos.turn);
    let next = pos.apply_duck_move(to)?;
    let key = next.repetition_key();
    let count = repetition_counts.entry(key).or_insert(0);
    *count += 1;
    let rep_count = *count;
    let snapshot_after = build_snapshot(&next, rep_count);
    let result = AppliedMoveResult {
        uci: format!("D@{to}"),
        san: format!("D@{to}"),
        fen_before,
        fen_after: snapshot_after.fen.clone(),
        moved_side,
        captured_piece: None,
        promotion: None,
        is_check: snapshot_after.is_check,
        is_checkmate: snapshot_after.is_checkmate,
        is_stalemate: snapshot_after.is_stalemate,
        is_castling: false,
        is_en_passant: false,
        is_drop: false,
        is_duck_move: true,
        position_after: snapshot_after,
    };
    Ok((next, result))
}

pub(crate) fn build_snapshot(pos: &CustomPosition, repetition_count_current: u32) -> PositionSnapshot {
    let fen = pos.fen();
    let turn = ChessColor::from_shakmaty(pos.turn);
    let outcome = pos.outcome();
    let can_claim_threefold_repetition = repetition_count_current >= 3;
    let is_fivefold_repetition = repetition_count_current >= 5;
    let can_claim_fifty_move_rule = pos.halfmoves >= 100;
    let is_seventy_five_move_rule = pos.halfmoves >= 150;
    let effective_outcome = if is_fivefold_repetition {
        GameOutcome::Draw {
            reason: DrawReason::FivefoldRepetition,
        }
    } else if is_seventy_five_move_rule {
        GameOutcome::Draw {
            reason: DrawReason::SeventyFiveMoveRule,
        }
    } else {
        outcome
    };

    let mut pieces = Vec::with_capacity(32);
    for (sq, piece) in pos.board.iter() {
        pieces.push(BoardPiece {
            square: sq.to_string(),
            piece: ChessPiece::from_shakmaty(piece),
        });
    }

    let is_check = false;
    let is_checkmate = false;
    let is_stalemate = false;
    let legal_moves = if matches!(effective_outcome, GameOutcome::Ongoing) {
        if pos.duck_placement_required {
            pos.legal_duck_moves()
                .into_iter()
                .map(duck_legal_move_info)
                .collect()
        } else {
            pos.legal_moves()
                .iter()
                .map(|mv| build_legal_move_info(pos, mv))
                .collect()
        }
    } else {
        Vec::new()
    };

    PositionSnapshot {
        fen,
        variant: pos.variant,
        turn,
        is_check,
        is_checkmate,
        is_stalemate,
        is_insufficient_material: false,
        can_claim_threefold_repetition,
        is_fivefold_repetition,
        can_claim_fifty_move_rule,
        is_seventy_five_move_rule,
        halfmove_clock: pos.halfmoves,
        fullmove_number: pos.fullmoves.get(),
        castling_rights: pos.castling_rights_string(),
        en_passant_square: pos.ep_square.map(|sq| sq.to_string()),
        remaining_checks_white: None,
        remaining_checks_black: None,
        pockets: Vec::new(),
        pieces,
        legal_moves,
        outcome: effective_outcome,
        duck_square: pos.duck.map(|sq| sq.to_string()),
        duck_placement_required: pos.duck_placement_required,
    }
}

pub(crate) fn apply_custom_uci_move(
    variant: ChessVariant,
    fen: &str,
    uci: &str,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    let pos = parse_custom_fen(variant, fen)?;
    if pos.is_game_over() {
        return Err(LokeachessCoreError::IllegalMove {
            detail: "Cannot submit move after game has ended.".to_string(),
        });
    }
    let mut counts = HashMap::new();
    counts.insert(pos.repetition_key(), 1);
    let parts = match crate::chess::duck_engine::parse_engine_move(uci) {
        Some(engine_move) => vec![
            engine_move.piece_uci,
            format!("D@{}", engine_move.duck_square),
        ],
        None => uci
            .split(',')
            .map(str::trim)
            .filter(|part| !part.is_empty())
            .map(str::to_string)
            .collect::<Vec<_>>(),
    };
    if parts.is_empty() || parts.len() > 2 {
        return Err(LokeachessCoreError::IllegalMove {
            detail: format!("Invalid move token '{uci}'"),
        });
    }
    let mut current = pos;
    let mut last_result = None;
    for part in parts {
        let part = part.as_str();
        let result = if let Some(square) = parse_duck_uci(part) {
            let (next, applied) = apply_custom_duck_move(&current, square, &mut counts)?;
            current = next;
            applied
        } else {
            let mv = resolve_piece_move(&current, part)?;
            let (next, applied) = apply_custom_move(&current, &mv, &mut counts)?;
            current = next;
            applied
        };
        last_result = Some(result);
    }
    last_result.ok_or_else(|| LokeachessCoreError::IllegalMove {
        detail: format!("Invalid move token '{uci}'"),
    })
}

pub(crate) fn apply_custom_move_squares(
    variant: ChessVariant,
    fen: &str,
    from_square: &str,
    to_square: &str,
    promotion: Option<PieceRole>,
) -> Result<AppliedMoveResult, LokeachessCoreError> {
    let pos = parse_custom_fen(variant, fen)?;
    if pos.duck_placement_required {
        let to = parse_square(to_square)?;
        let mut counts = HashMap::new();
        counts.insert(pos.repetition_key(), 1);
        let (_, applied) = apply_custom_duck_move(&pos, to, &mut counts)?;
        return Ok(applied);
    }
    let from = parse_square(from_square)?;
    let to = parse_square(to_square)?;
    let promo = promotion.map(PieceRole::to_shakmaty);
    let mv = pos
        .piece_moves()
        .into_iter()
        .find(|candidate| {
            candidate.from() == Some(from)
                && candidate.to() == to
                && candidate.promotion() == promo
        })
        .ok_or_else(|| LokeachessCoreError::IllegalMove {
            detail: format!(
                "Illegal move from {from} to {to}{}",
                promotion
                    .map(|p| format!(" promoting to {p:?}"))
                    .unwrap_or_default()
            ),
        })?;
    let mut counts = HashMap::new();
    counts.insert(pos.repetition_key(), 1);
    let (_, applied) = apply_custom_move(&pos, &mv, &mut counts)?;
    Ok(applied)
}

pub(crate) fn replay_custom_game_line(
    variant: ChessVariant,
    initial_fen: Option<&str>,
    moves_uci: &[String],
) -> Result<(CustomPosition, Vec<AppliedMoveResult>, u32), LokeachessCoreError> {
    let start_fen = initial_fen
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(STANDARD_START_FEN);
    let mut pos = parse_custom_fen(variant, start_fen)?;
    let mut counts = HashMap::new();
    counts.insert(pos.repetition_key(), 1);
    let mut last_rep_count = 1;
    let mut applied_moves = Vec::new();

    for (idx, raw_uci) in moves_uci.iter().enumerate() {
        let parts = raw_uci
            .split(',')
            .map(str::trim)
            .filter(|part| !part.is_empty())
            .collect::<Vec<_>>();
        if parts.is_empty() || parts.len() > 2 {
            return Err(LokeachessCoreError::IllegalMove {
                detail: format!("Invalid move token '{}' at move #{}", raw_uci, idx + 1),
            });
        }
        for part in parts {
            if pos.is_game_over() {
                return Err(LokeachessCoreError::IllegalMove {
                    detail: format!(
                        "Move #{} ('{raw_uci}') appears after the game has already ended.",
                        idx + 1
                    ),
                });
            }
            if let Some(square) = parse_duck_uci(part) {
                let (next, applied) = apply_custom_duck_move(&pos, square, &mut counts)?;
                last_rep_count = *counts.get(&next.repetition_key()).unwrap_or(&1);
                pos = next;
                applied_moves.push(applied);
            } else {
                let mv = resolve_piece_move(&pos, part)?;
                let (next, applied) = apply_custom_move(&pos, &mv, &mut counts)?;
                last_rep_count = *counts.get(&next.repetition_key()).unwrap_or(&1);
                pos = next;
                applied_moves.push(applied);
            }
        }
    }
    Ok((pos, applied_moves, last_rep_count))
}

fn resolve_piece_move(pos: &CustomPosition, uci: &str) -> Result<Move, LokeachessCoreError> {
    let trimmed = uci.trim();
    if trimmed.len() < 4 {
        return Err(LokeachessCoreError::IllegalMove {
            detail: format!("Invalid UCI move '{trimmed}'"),
        });
    }
    let from = parse_square(trimmed.get(..2).ok_or_else(|| LokeachessCoreError::IllegalMove {
        detail: format!("Invalid UCI move '{trimmed}'"),
    })?)?;
    let to = parse_square(trimmed.get(2..4).ok_or_else(|| LokeachessCoreError::IllegalMove {
        detail: format!("Invalid UCI move '{trimmed}'"),
    })?)?;
    let promotion = if trimmed.len() > 4 {
        Role::from_char(trimmed.chars().nth(4).unwrap_or('q')).map(PieceRole::from_shakmaty)
    } else {
        None
    };
    let promo = promotion.map(PieceRole::to_shakmaty);
    pos.piece_moves()
        .into_iter()
        .find(|candidate| {
            candidate.from() == Some(from)
                && candidate.to() == to
                && candidate.promotion() == promo
        })
        .ok_or_else(|| LokeachessCoreError::IllegalMove {
            detail: format!("Illegal move '{trimmed}' in current position"),
        })
}

fn parse_duck_uci(value: &str) -> Option<Square> {
    let trimmed = value.trim();
    let lower = trimmed.to_ascii_lowercase();
    if let Some(rest) = lower.strip_prefix("d@") {
        return rest.parse::<Square>().ok();
    }
    if let Some(rest) = lower.strip_prefix("duck@") {
        return rest.parse::<Square>().ok();
    }
    None
}

fn parse_square(name: &str) -> Result<Square, LokeachessCoreError> {
    name.trim()
        .parse::<Square>()
        .map_err(|_| LokeachessCoreError::InvalidSquare {
            detail: format!("Invalid board square '{name}'"),
        })
}

pub(crate) fn parse_custom_pgn_game(
    variant: ChessVariant,
    pgn: &str,
) -> Result<ParsedPgnGame, LokeachessCoreError> {
    let trimmed = pgn.trim_start_matches('\u{feff}').trim();
    if trimmed.is_empty() {
        return Err(LokeachessCoreError::InvalidPgn {
            detail: "PGN text must not be empty.".to_string(),
        });
    }

    let mut headers = Vec::new();
    let mut movetext = String::new();
    let mut in_movetext = false;
    for line in trimmed.lines() {
        let line = line.trim();
        if !in_movetext && line.starts_with('[') {
            if let Some(header) = parse_pgn_header_line(line) {
                headers.push(header);
                continue;
            }
        }
        if line.is_empty() {
            if !headers.is_empty() {
                in_movetext = true;
            }
            continue;
        }
        in_movetext = true;
        movetext.push_str(line);
        movetext.push('\n');
    }

    let header_value = |key: &str| {
        headers
            .iter()
            .find(|h| h.key.eq_ignore_ascii_case(key))
            .map(|h| h.value.clone())
    };
    let initial_fen = header_value("FEN")
        .filter(|fen| !fen.trim().is_empty())
        .unwrap_or_else(|| STANDARD_START_FEN.to_string());
    let mut pos = parse_custom_fen(variant, &initial_fen)?;
    let initial_fen = pos.fen();

    let cleaned = strip_pgn_annotations(&movetext);
    let mut moves_uci = Vec::new();
    let mut moves_san = Vec::new();
    let mut counts = HashMap::new();
    counts.insert(pos.repetition_key(), 1);

    for raw_token in cleaned.split_whitespace() {
        let mut token = raw_token
            .trim_matches(|c: char| matches!(c, '!' | '?'))
            .trim();
        if token.starts_with(|c: char| c.is_ascii_digit()) && token.contains('.') {
            token = token.trim_start_matches(|c: char| c.is_ascii_digit() || c == '.');
        }
        let castling = token.trim_end_matches('+').trim_end_matches('#');
        if castling == "0-0" {
            token = "O-O";
        } else if castling == "0-0-0" {
            token = "O-O-O";
        }
        if token.is_empty()
            || matches!(token, "1-0" | "0-1" | "1/2-1/2" | "*")
            || token.starts_with('$')
            || token.chars().all(|c| c == '.')
            || is_move_number(token)
        {
            continue;
        }
        if pos.is_game_over() {
            return Err(LokeachessCoreError::IllegalMove {
                detail: "PGN contains moves after the game ended.".to_string(),
            });
        }
        if let Some(square) = parse_duck_uci(token) {
            let (next, applied) = apply_custom_duck_move(&pos, square, &mut counts)?;
            moves_uci.push(applied.uci.clone());
            moves_san.push(applied.san.clone());
            pos = next;
            continue;
        }
        let normalized = token
            .trim_end_matches('+')
            .trim_end_matches('#')
            .trim();
        let mv = pos
            .piece_moves()
            .into_iter()
            .find(|mv| {
                let san = san_for_move(&pos, mv);
                san == normalized
                    || move_uci(mv) == normalized
                    || san.trim_end_matches('+').trim_end_matches('#') == normalized
            })
            .ok_or_else(|| LokeachessCoreError::IllegalMove {
                detail: format!("PGN move '{token}' is not legal in the current position."),
            })?;
        let (next, applied) = apply_custom_move(&pos, &mv, &mut counts)?;
        moves_uci.push(applied.uci.clone());
        moves_san.push(applied.san.clone());
        pos = next;
    }

    let snapshot = build_snapshot(&pos, 1);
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
    let result_tag = header_value("Result").unwrap_or_else(|| derived_result.to_string());
    if !matches!(result_tag.as_str(), "1-0" | "0-1" | "1/2-1/2" | "*") {
        return Err(LokeachessCoreError::InvalidPgn {
            detail: format!("Invalid PGN result tag '{result_tag}'."),
        });
    }

    Ok(ParsedPgnGame {
        headers,
        initial_fen,
        moves_uci,
        moves_san,
        final_fen: snapshot.fen,
        result_tag,
        outcome: snapshot.outcome,
    })
}

fn parse_pgn_header_line(line: &str) -> Option<PgnHeader> {
    let body = line.strip_prefix('[')?.strip_suffix(']')?;
    let (key, value) = body.split_once('"')?;
    let value = value.strip_suffix('"')?;
    let key = key.trim();
    if key.is_empty() {
        return None;
    }
    let mut unescaped = String::with_capacity(value.len());
    let mut chars = value.chars();
    while let Some(ch) = chars.next() {
        if ch == '\\' {
            unescaped.push(chars.next()?);
        } else {
            unescaped.push(ch);
        }
    }
    Some(PgnHeader {
        key: key.to_string(),
        value: unescaped,
    })
}

fn strip_pgn_annotations(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut chars = text.chars().peekable();
    let mut brace_depth = 0usize;
    let mut paren_depth = 0usize;
    while let Some(ch) = chars.next() {
        match ch {
            '{' => brace_depth += 1,
            '}' => brace_depth = brace_depth.saturating_sub(1),
            '(' => paren_depth += 1,
            ')' => paren_depth = paren_depth.saturating_sub(1),
            ';' if brace_depth == 0 && paren_depth == 0 => {
                while let Some(next) = chars.next() {
                    if next == '\n' {
                        break;
                    }
                }
                out.push(' ');
            }
            _ if brace_depth == 0 && paren_depth == 0 => out.push(ch),
            _ => {}
        }
    }
    out
}

fn is_move_number(token: &str) -> bool {
    let digits = token.trim_end_matches('.').trim_end_matches("...");
    !digits.is_empty() && digits.chars().all(|c| c.is_ascii_digit())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn apply(fen: &str, variant: ChessVariant, uci: &str) -> AppliedMoveResult {
        apply_custom_uci_move(variant, fen, uci).expect("move should be legal")
    }

    #[test]
    fn duck_move_requires_a_duck_placement_before_the_turn_passes() {
        let fen = STANDARD_START_FEN;
        let piece = apply(fen, ChessVariant::DuckChess, "e2e4");
        assert!(piece.position_after.duck_placement_required);
        assert_eq!(piece.position_after.turn, ChessColor::White);
        assert_eq!(piece.position_after.duck_square, None);
        assert!(piece.position_after.legal_moves.iter().all(|mv| mv.is_duck_move));

        let duck = apply(&piece.fen_after, ChessVariant::DuckChess, "D@e5");
        assert!(!duck.position_after.duck_placement_required);
        assert_eq!(duck.position_after.turn, ChessColor::Black);
        assert_eq!(duck.position_after.duck_square.as_deref(), Some("e5"));
        assert!(duck.is_duck_move);
    }

    #[test]
    fn duck_blocks_pawns_and_sliders_but_does_not_give_check() {
        let fen = "4k3/8/8/8/8/4*3/4P3/4K3 w - - 0 1";
        let snapshot = build_snapshot(&parse_custom_fen(ChessVariant::DuckChess, fen).unwrap(), 1);
        assert!(!snapshot.legal_moves.iter().any(|mv| mv.uci == "e2e3"));
        assert!(!snapshot.legal_moves.iter().any(|mv| mv.uci == "e2e4"));

        let open_fen = "4k3/8/8/8/8/3*4/4P3/4K3 w - - 0 1";
        let open_snapshot =
            build_snapshot(&parse_custom_fen(ChessVariant::DuckChess, open_fen).unwrap(), 1);
        assert!(open_snapshot.legal_moves.iter().any(|mv| mv.uci == "e2e4"));

        let rook_fen = "7k/8/8/8/8/8/8/R2*K3 w - - 0 1";
        let rook_snapshot =
            build_snapshot(&parse_custom_fen(ChessVariant::DuckChess, rook_fen).unwrap(), 1);
        assert!(!rook_snapshot.legal_moves.iter().any(|mv| mv.uci == "a1d1"));
        assert!(rook_snapshot.legal_moves.iter().any(|mv| mv.uci == "a1a4"));
        assert!(!rook_snapshot.is_check);
    }

    #[test]
    fn duck_fen_round_trips_the_duck_and_pending_marker() {
        let fen = "4k3/8/8/8/4*3/8/4P3/4K3 w - - 0 1";
        let pos = parse_custom_fen(ChessVariant::DuckChess, fen).unwrap();
        assert_eq!(pos.duck, Some(Square::E4));
        assert!(!pos.duck_placement_required);
        assert_eq!(pos.fen(), fen);

        let pending = apply(fen, ChessVariant::DuckChess, "e2e3");
        assert!(pending.fen_after.ends_with(" d"));
        let reparsed = parse_custom_fen(ChessVariant::DuckChess, &pending.fen_after).unwrap();
        assert!(reparsed.duck_placement_required);
        assert_eq!(reparsed.fen(), pending.fen_after);
    }

    #[test]
    fn duck_pgn_round_trips_duck_placements() {
        let pgn = "[Variant \"Duck Chess\"]\n[Result \"*\"]\n\n1. e4 D@d5 e5 D@f4 *\n";
        let parsed = parse_custom_pgn_game(ChessVariant::DuckChess, pgn).unwrap();
        assert_eq!(parsed.moves_uci, vec!["e2e4", "D@d5", "e7e5", "D@f4"]);
        assert_eq!(parsed.moves_san, vec!["e4", "D@d5", "e5", "D@f4"]);
        assert_eq!(parsed.result_tag, "*");
        let final_pos = parse_custom_fen(ChessVariant::DuckChess, &parsed.final_fen).unwrap();
        assert_eq!(final_pos.duck, Some(Square::F4));
        assert_eq!(final_pos.turn, Color::White);
    }

    #[test]
    fn duck_marker_cannot_overflow_a_rank() {
        assert!(parse_custom_fen(
            ChessVariant::DuckChess,
            "4k3/8/8/8/8/8/8/8* w - - 0 1",
        )
        .is_err());
    }

    #[test]
    fn duck_king_may_move_into_an_attack() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "4k3/8/8/8/8/4n3/8/4K3 w - - 0 1",
        )
        .unwrap();
        let moves = pos.legal_moves();
        assert!(moves.iter().any(|mv| move_uci(mv) == "e1f1"));
        assert!(moves.iter().any(|mv| move_uci(mv) == "e1f2"));
    }

    #[test]
    fn duck_piece_move_may_ignore_an_attack_on_its_king() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "4k3/8/8/8/8/8/4rP2/4K3 w - - 0 1",
        )
        .unwrap();
        let moves = pos.legal_moves();
        assert!(moves.iter().any(|mv| move_uci(mv) == "f2f3"));
        assert!(moves.iter().any(|mv| move_uci(mv) == "e1e2"));

        // The opponent may then capture the king, which ends the game.
        let exposed = pos
            .apply_piece_move(
                &moves
                    .into_iter()
                    .find(|mv| move_uci(mv) == "f2f3")
                    .expect("f2f3 should be legal"),
            )
            .and_then(|next| next.apply_duck_move(Square::H5))
            .expect("duck placement should be legal");
        let capture = exposed
            .legal_moves()
            .into_iter()
            .find(|mv| move_uci(mv) == "e2e1")
            .expect("capturing the king should be legal");
        // Capturing the king ends the turn: no duck step follows.
        let after = exposed
            .apply_piece_move(&capture)
            .expect("capturing the king should be legal");
        assert_eq!(
            after.outcome(),
            GameOutcome::VariantWin {
                winner: ChessColor::Black
            }
        );
    }

    #[test]
    fn duck_castling_ignores_attacks_on_the_king_path() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "k4r2/8/8/8/8/8/8/4K2R w K - 0 1",
        )
        .unwrap();
        assert!(pos.legal_moves().iter().any(|mv| move_uci(mv) == "e1g1"));
    }

    #[test]
    fn duck_castling_is_blocked_by_the_duck() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "k7/8/8/8/8/8/8/R*2K2R w KQ - 0 1",
        )
        .unwrap();
        assert!(pos.legal_moves().iter().any(|mv| move_uci(mv) == "e1g1"));
        assert!(!pos.legal_moves().iter().any(|mv| move_uci(mv) == "e1c1"));
    }

    #[test]
    fn duck_placement_may_expose_its_own_king() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "k3r3/8/8/8/4*3/8/P7/4K3 w - - 0 1",
        )
        .unwrap();
        let mv = pos
            .legal_moves()
            .into_iter()
            .find(|mv| move_uci(mv) == "a2a3")
            .expect("pawn move should be legal");
        let next = pos.apply_piece_move(&mv).unwrap();
        let duck_moves = next.legal_duck_moves();
        assert_eq!(duck_moves.len(), 63 - 4);
        assert!(duck_moves.contains(&Square::E3));
        assert!(duck_moves.contains(&Square::D4));
        assert!(!duck_moves.contains(&Square::E4));
    }

    #[test]
    fn duck_player_without_moves_wins_the_game() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "7k/8/8/8/p1p5/PpPp4/*P1P4/KN6 w - - 0 1",
        )
        .unwrap();
        assert!(pos.legal_moves().is_empty());
        assert_eq!(
            pos.outcome(),
            GameOutcome::VariantWin {
                winner: ChessColor::White
            }
        );
    }

    #[test]
    fn duck_king_capture_wins_the_game() {
        let pos = parse_custom_fen(
            ChessVariant::DuckChess,
            "4k3/8/8/8/8/8/4R3/4K3 w - - 0 1",
        )
        .unwrap();
        let mv = pos
            .legal_moves()
            .into_iter()
            .find(|mv| move_uci(mv) == "e2e8")
            .expect("capturing the king should be legal");
        let next = pos
            .apply_piece_move(&mv)
            .expect("capturing the king should be legal");
        assert_eq!(
            next.outcome(),
            GameOutcome::VariantWin {
                winner: ChessColor::White
            }
        );
        assert_eq!(build_snapshot(&next, 1).outcome, next.outcome());
    }

    fn engine_pair_moves(pos: &CustomPosition) -> Vec<String> {
        use crate::chess::duck_engine::format_engine_move;
        let mut pairs = Vec::new();
        for mv in pos.legal_moves() {
            let piece_uci = move_uci(&mv);
            let next = pos
                .apply_piece_move(&mv)
                .expect("legal move must apply cleanly");
            let duck_squares = if next.duck_placement_required {
                next.legal_duck_moves()
            } else {
                // Capturing the king ends the game, but the engine still enumerates a
                // duck placement for that turn, so mirror it here.
                (!next.occupied())
                    .into_iter()
                    .filter(|sq| Some(*sq) != next.duck)
                    .collect()
            };
            for sq in duck_squares {
                pairs.push(format_engine_move(&piece_uci, &sq.to_string()));
            }
        }
        pairs.sort();
        pairs
    }

    fn duck_perft(pos: &CustomPosition, depth: u32) -> u64 {
        if depth == 0 {
            return 1;
        }
        if pos.duck_placement_required {
            return pos
                .legal_duck_moves()
                .into_iter()
                .map(|sq| {
                    let next = pos
                        .apply_duck_move(sq)
                        .expect("listed duck placement must apply");
                    duck_perft(&next, depth - 1)
                })
                .sum();
        }
        let mut total = 0;
        for mv in pos.legal_moves() {
            let next = pos
                .apply_piece_move(&mv)
                .expect("listed move must apply cleanly");
            if next.duck_placement_required {
                total += duck_perft(&next, depth);
            } else if depth == 1 {
                // The king was captured, so the game ends without a duck step.
                total += 1;
            }
        }
        total
    }

    #[test]
    fn duck_perft_matches_fairy_stockfish() {
        // Counts recorded with `go perft` in Fairy-Stockfish's duck variant.
        let cases = [
            (STANDARD_START_FEN, 2u32, 379_440u64),
            ("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1", 2, 1_940_435),
            ("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", 2, 143_316),
        ];
        for (fen, depth, expected) in cases {
            let pos = parse_custom_fen(ChessVariant::DuckChess, fen).unwrap();
            assert_eq!(duck_perft(&pos, depth), expected, "perft {depth} for {fen}");
        }
    }

    #[test]
    fn duck_move_lists_match_fairy_stockfish() {
        let fixture = include_str!("../../tests/fixtures/duck_engine_moves.txt");
        let mut checked = 0;
        for line in fixture.lines() {
            let line = line.trim();
            if line.is_empty() || line.starts_with('#') {
                continue;
            }
            let (fen, moves) = line.split_once(" ||| ").expect("fixture line shape");
            let pos = parse_custom_fen(ChessVariant::DuckChess, fen)
                .unwrap_or_else(|err| panic!("engine FEN '{fen}' must parse: {err:?}"));
            let mut expected: Vec<String> = moves.split(' ').map(str::to_string).collect();
            expected.sort();
            let actual = engine_pair_moves(&pos);
            assert_eq!(actual, expected, "move list mismatch for {fen}");
            checked += 1;
        }
        assert!(checked >= 20, "expected a meaningful fixture, saw {checked}");
    }

    #[test]
    fn engine_move_tokens_apply_as_one_full_turn() {
        let result =
            apply_custom_uci_move(ChessVariant::DuckChess, STANDARD_START_FEN, "e2e4,e4e5")
                .expect("engine token should apply as a whole turn");
        assert_eq!(result.position_after.duck_square.as_deref(), Some("e5"));
        assert_eq!(result.position_after.turn, ChessColor::Black);
        assert!(!result.position_after.duck_placement_required);
        assert_eq!(result.position_after.duck_square.as_deref(), Some("e5"));
    }

    #[test]
    fn app_steps_still_apply_one_at_a_time() {
        let piece = apply_custom_uci_move(ChessVariant::DuckChess, STANDARD_START_FEN, "e2e4")
            .expect("piece step should apply");
        assert!(piece.position_after.duck_placement_required);
        let duck = apply_custom_uci_move(ChessVariant::DuckChess, &piece.fen_after, "D@e5")
            .expect("duck step should apply");
        assert_eq!(duck.position_after.turn, ChessColor::Black);
        assert_eq!(duck.position_after.duck_square.as_deref(), Some("e5"));
        assert!(!duck.position_after.duck_placement_required);
        assert_eq!(
            duck.fen_after,
            "rnbqkbnr/pppppppp/8/4*3/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
        );
    }

    #[test]
    fn duck_fullmove_number_advances_once_per_black_turn() {
        let start = STANDARD_START_FEN;
        let white = apply_custom_uci_move(ChessVariant::DuckChess, start, "e2e4").unwrap();
        assert_eq!(white.position_after.fullmove_number, 1);
        let white_duck =
            apply_custom_uci_move(ChessVariant::DuckChess, &white.fen_after, "D@d5").unwrap();
        assert_eq!(white_duck.position_after.fullmove_number, 1);
        let black = apply_custom_uci_move(
            ChessVariant::DuckChess,
            &white_duck.fen_after,
            "e7e5",
        )
        .unwrap();
        assert_eq!(black.position_after.fullmove_number, 1);
        let black_duck =
            apply_custom_uci_move(ChessVariant::DuckChess, &black.fen_after, "D@e6").unwrap();
        assert_eq!(black_duck.position_after.fullmove_number, 2);
    }

    #[test]
    fn duck_pgn_export_numbers_turns_not_plies() {
        let moves = vec![
            "e2e4".to_string(),
            "D@d5".to_string(),
            "e7e5".to_string(),
            "D@f4".to_string(),
        ];
        let pgn = crate::chess::engine::export_variant_pgn_game(
            ChessVariant::DuckChess,
            &[],
            None,
            &moves,
            None,
        )
        .unwrap();
        assert!(pgn.contains("1. e4 D@d5 e5 D@f4 *"), "{pgn}");
        let parsed = parse_custom_pgn_game(ChessVariant::DuckChess, &pgn).unwrap();
        assert_eq!(parsed.moves_uci, moves);
    }

    #[test]
    fn duck_replay_splits_engine_move_pairs() {
        let moves = vec!["e2e4,D@d5".to_string(), "e7e5,D@f4".to_string()];
        let (pos, applied, _) = replay_custom_game_line(ChessVariant::DuckChess, None, &moves).unwrap();
        assert_eq!(applied.len(), 4);
        assert_eq!(pos.duck, Some(Square::F4));
        assert_eq!(pos.turn, Color::White);
        assert!(!pos.duck_placement_required);
    }
}
