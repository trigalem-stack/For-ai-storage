//! Шахматное ядро для нативного приложения (Rust).
//!
//! Это перенос уже проверенной JavaScript-реализации из `src/engine.js` и
//! `src/ep.js`: тот же формат позиции, те же правила, та же шкала оценки.
//! Тесты сверяют перенос с эталонными числами (perft, таблица ожидаемых очков),
//! поэтому «переписали на Rust» означает не «написали заново и надеемся», а
//! «посчитали те же цифры другим кодом».
//!
//! Квадраты: 0 = a1 ... 63 = h8. Фигуры: 1 пешка, 2 конь, 3 слон, 4 ладья,
//! 5 ферзь, 6 король; чёрные — со знаком минус.

pub mod board;
pub mod capi;
pub mod conv;
pub mod maia;
pub mod ep;
pub mod rules;

pub use board::{Castling, Move, Pos, START_FEN};
pub use rules::{
    in_check, is_attacked, king_square, legal_moves, make_move, move_to_uci, parse_fen,
    perft, pseudo_moves, sq_name, to_fen, uci_to_move,
};
