//! Позиция и ход — простые структуры без зависимостей.

pub const START_FEN: &str = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

/// Права на рокировку.
#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub struct Castling {
    pub wk: bool,
    pub wq: bool,
    pub bk: bool,
    pub bq: bool,
}

/// Позиция целиком: доска, чей ход, права, поле взятия на проходе, счётчики.
#[derive(Clone, PartialEq, Eq, Debug)]
pub struct Pos {
    pub sq: [i8; 64],
    pub turn: i8,
    pub castle: Castling,
    pub ep: i8,
    pub halfmove: u16,
    pub fullmove: u16,
}

/// Ход. `promo` — фигура превращения (2..5), 0 — без превращения.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Move {
    pub from: u8,
    pub to: u8,
    pub promo: i8,
    pub ep: bool,
    pub double: bool,
    pub castle: u8,
}

impl Move {
    pub fn new(from: u8, to: u8) -> Self {
        Move { from, to, promo: 0, ep: false, double: false, castle: 0 }
    }
}

impl Default for Pos {
    fn default() -> Self {
        Pos {
            sq: [0; 64],
            turn: 1,
            castle: Castling::default(),
            ep: -1,
            halfmove: 0,
            fullmove: 1,
        }
    }
}
