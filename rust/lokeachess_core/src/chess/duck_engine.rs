//! Translation between the app's two-step Duck Chess turn and the single move token that
//! Fairy-Stockfish uses for its `duck` variant.
//!
//! The app stores a turn as two steps (`e2e4` then `D@e5`). The engine reports the same
//! turn as one token: the piece move, a comma, then the square the piece landed on
//! followed by the square the duck was placed on (`e2e4,e4e5`). This module is the only
//! place that knows both shapes.

/// One engine move token split into the piece move and the duck placement.
#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct EngineDuckMove {
    pub(crate) piece_uci: String,
    pub(crate) duck_square: String,
}

/// Parses `e2e4,e4e5` (and promotion or castling variants such as `a7a8q,a8b1`) into the
/// piece move and the duck square. Returns `None` when the token is not in engine shape,
/// which is how the caller tells engine input from the app's own `e2e4` / `D@e5` steps.
pub(crate) fn parse_engine_move(move_text: &str) -> Option<EngineDuckMove> {
    let (piece, placement) = move_text.trim().split_once(',')?;
    if placement.contains(',') {
        return None;
    }
    let piece = piece.trim();
    let placement = placement.trim();
    if !is_piece_uci(piece) || placement.len() != 4 {
        return None;
    }
    let (landing, duck_square) = placement.split_at(2);
    if landing != &piece[2..4] || !is_square(duck_square) {
        return None;
    }
    Some(EngineDuckMove {
        piece_uci: piece.to_string(),
        duck_square: duck_square.to_string(),
    })
}

/// Builds the engine token for a piece move plus a duck placement.
#[cfg_attr(not(test), allow(dead_code))]
pub(crate) fn format_engine_move(piece_uci: &str, duck_square: &str) -> String {
    format!("{piece_uci},{}{duck_square}", &piece_uci[2..4])
}

fn is_piece_uci(token: &str) -> bool {
    let bytes = token.as_bytes();
    let promotion_ok = match bytes.len() {
        4 => true,
        5 => matches!(bytes[4], b'q' | b'r' | b'b' | b'n'),
        _ => false,
    };
    promotion_ok && is_square(&token[0..2]) && is_square(&token[2..4])
}

fn is_square(token: &str) -> bool {
    let bytes = token.as_bytes();
    bytes.len() == 2 && (b'a'..=b'h').contains(&bytes[0]) && (b'1'..=b'8').contains(&bytes[1])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn engine_tokens_round_trip_through_the_apps_two_steps() {
        let parsed = parse_engine_move("e2e4,e4e5").expect("engine token");
        assert_eq!(parsed.piece_uci, "e2e4");
        assert_eq!(parsed.duck_square, "e5");
        assert_eq!(format_engine_move("e2e4", "e5"), "e2e4,e4e5");
    }

    #[test]
    fn promotions_and_castling_keep_the_full_piece_move() {
        let promotion = parse_engine_move("a7a8q,a8b1").expect("promotion token");
        assert_eq!(promotion.piece_uci, "a7a8q");
        assert_eq!(promotion.duck_square, "b1");
        assert_eq!(format_engine_move("a7a8q", "b1"), "a7a8q,a8b1");

        let castle = parse_engine_move("e1g1,g1c1").expect("castling token");
        assert_eq!(castle.piece_uci, "e1g1");
        assert_eq!(castle.duck_square, "c1");
    }

    #[test]
    fn app_steps_are_not_mistaken_for_engine_tokens() {
        assert!(parse_engine_move("e2e4").is_none());
        assert!(parse_engine_move("D@e5").is_none());
        assert!(parse_engine_move("e2e4,D@e5").is_none());
        assert!(parse_engine_move("e2e4,e5").is_none());
        assert!(parse_engine_move("e2e4,e4z9").is_none());
        assert!(parse_engine_move("e2e4,f5e5").is_none());
        assert!(parse_engine_move("e2e4,e4e5,e5e6").is_none());
        assert!(parse_engine_move("e2e4x,e4e5").is_none());
    }
}
