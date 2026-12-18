use crate::error::LokeachessCoreError;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum ChessVariant {
    Standard,
    Chess960,
    KingOfTheHill,
    ThreeCheck,
    Crazyhouse,
    Antichess,
    Atomic,
    Horde,
    RacingKings,
    FromPosition,
    DuckChess,
}

impl ChessVariant {
    pub const fn uci_variant(self) -> &'static str {
        match self {
            Self::Standard | Self::Chess960 | Self::FromPosition => "chess",
            Self::KingOfTheHill => "kingofthehill",
            Self::ThreeCheck => "3check",
            Self::Crazyhouse => "crazyhouse",
            Self::Antichess => "antichess",
            Self::Atomic => "atomic",
            Self::Horde => "horde",
            Self::RacingKings => "racingkings",
            Self::DuckChess => "duck",
        }
    }

    pub const fn requires_custom_fen(self) -> bool {
        matches!(self, Self::FromPosition)
    }

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Standard => "Standard",
            Self::Chess960 => "Chess960",
            Self::KingOfTheHill => "King of the Hill",
            Self::ThreeCheck => "Three-Check",
            Self::Crazyhouse => "Crazyhouse",
            Self::Antichess => "Antichess",
            Self::Atomic => "Atomic",
            Self::Horde => "Horde",
            Self::RacingKings => "Racing Kings",
            Self::FromPosition => "From Position",
            Self::DuckChess => "Duck Chess",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum ChessColor {
    White,
    Black,
}

impl ChessColor {
    pub fn opposite(self) -> Self {
        match self {
            Self::White => Self::Black,
            Self::Black => Self::White,
        }
    }

    pub(crate) fn from_shakmaty(color: shakmaty::Color) -> Self {
        match color {
            shakmaty::Color::White => Self::White,
            shakmaty::Color::Black => Self::Black,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum PieceRole {
    Pawn,
    Knight,
    Bishop,
    Rook,
    Queen,
    King,
}

impl PieceRole {
    pub(crate) fn from_shakmaty(role: shakmaty::Role) -> Self {
        match role {
            shakmaty::Role::Pawn => Self::Pawn,
            shakmaty::Role::Knight => Self::Knight,
            shakmaty::Role::Bishop => Self::Bishop,
            shakmaty::Role::Rook => Self::Rook,
            shakmaty::Role::Queen => Self::Queen,
            shakmaty::Role::King => Self::King,
        }
    }

    pub(crate) fn to_shakmaty(self) -> shakmaty::Role {
        match self {
            Self::Pawn => shakmaty::Role::Pawn,
            Self::Knight => shakmaty::Role::Knight,
            Self::Bishop => shakmaty::Role::Bishop,
            Self::Rook => shakmaty::Role::Rook,
            Self::Queen => shakmaty::Role::Queen,
            Self::King => shakmaty::Role::King,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct ChessPiece {
    pub color: ChessColor,
    pub role: PieceRole,
}

impl ChessPiece {
    pub(crate) fn from_shakmaty(piece: shakmaty::Piece) -> Self {
        Self {
            color: ChessColor::from_shakmaty(piece.color),
            role: PieceRole::from_shakmaty(piece.role),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BoardPiece {
    pub square: String,
    pub piece: ChessPiece,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LegalMoveInfo {
    pub uci: String,
    pub san: String,
    pub from_square: String,
    pub to_square: String,
    pub promotion: Option<PieceRole>,
    pub is_capture: bool,
    pub is_castling: bool,
    pub is_en_passant: bool,
    pub is_drop: bool,
    pub captured_role: Option<PieceRole>,
    pub is_duck_move: bool,
}

/// One queued premove as the UI holds it.
///
/// The core replays these on a copy of the position so a chained premove is generated from the
/// squares the player's own pieces will stand on, not from the current ones.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PremoveStep {
    pub from_square: String,
    pub to_square: String,
    pub promotion: Option<PieceRole>,
}

/// A square a piece can be premoved to, and whether that premove promotes.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PremoveTarget {
    pub square: String,
    pub promotes: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct PocketPiece {
    pub color: ChessColor,
    pub role: PieceRole,
    pub count: u32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum DrawReason {
    Stalemate,
    InsufficientMaterial,
    ThreefoldRepetition,
    FivefoldRepetition,
    FiftyMoveRule,
    SeventyFiveMoveRule,
    Agreement,
    VariantDraw,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum GameOutcome {
    Ongoing,
    Checkmate { winner: ChessColor },
    VariantWin { winner: ChessColor },
    Draw { reason: DrawReason },
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PositionSnapshot {
    pub fen: String,
    pub variant: ChessVariant,
    pub turn: ChessColor,
    pub is_check: bool,
    pub is_checkmate: bool,
    pub is_stalemate: bool,
    pub is_insufficient_material: bool,
    pub can_claim_threefold_repetition: bool,
    pub is_fivefold_repetition: bool,
    pub can_claim_fifty_move_rule: bool,
    pub is_seventy_five_move_rule: bool,
    pub halfmove_clock: u32,
    pub fullmove_number: u32,
    pub castling_rights: String,
    pub en_passant_square: Option<String>,
    pub remaining_checks_white: Option<u32>,
    pub remaining_checks_black: Option<u32>,
    pub pockets: Vec<PocketPiece>,
    pub pieces: Vec<BoardPiece>,
    pub legal_moves: Vec<LegalMoveInfo>,
    pub outcome: GameOutcome,
    pub duck_square: Option<String>,
    pub duck_placement_required: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AppliedMoveResult {
    pub uci: String,
    pub san: String,
    pub fen_before: String,
    pub fen_after: String,
    pub moved_side: ChessColor,
    pub captured_piece: Option<ChessPiece>,
    pub promotion: Option<PieceRole>,
    pub is_check: bool,
    pub is_checkmate: bool,
    pub is_stalemate: bool,
    pub is_castling: bool,
    pub is_en_passant: bool,
    pub is_drop: bool,
    pub is_duck_move: bool,
    pub position_after: PositionSnapshot,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct GameReplayResult {
    pub initial_fen: String,
    pub current_position: PositionSnapshot,
    pub applied_moves: Vec<AppliedMoveResult>,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PgnHeader {
    pub key: String,
    pub value: String,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ParsedPgnGame {
    pub headers: Vec<PgnHeader>,
    pub initial_fen: String,
    pub moves_uci: Vec<String>,
    pub moves_san: Vec<String>,
    pub final_fen: String,
    pub result_tag: String,
    pub outcome: GameOutcome,
}

pub(crate) fn parse_square_name(name: &str) -> Result<shakmaty::Square, LokeachessCoreError> {
    let trimmed = name.trim();
    trimmed
        .parse::<shakmaty::Square>()
        .map_err(|_| LokeachessCoreError::InvalidSquare {
            detail: format!("Invalid board square '{name}'"),
        })
}
