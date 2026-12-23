//! Ожидаемые очки и маты — перенос `src/ep.js` (без позиционных таблиц:
//! они нужны только для быстрой оценки до ответа движка, в нативном
//! приложении эту роль играет сам Stockfish).

use crate::board::Pos;
use crate::rules::{in_check, legal_moves, make_move, move_to_uci};

/// Оценка «мат» в сантипешках — та же, что у движка.
pub const MATE: i32 = 100_000;

/// Ценность фигур в сантипешках.
pub fn value(role: i8) -> i32 {
    match role.abs() {
        1 => 100,
        2 => 320,
        3 => 330,
        4 => 500,
        5 => 900,
        _ => 0,
    }
}

/// Материал: плюс — перевес белых.
pub fn material(pos: &Pos) -> i32 {
    let mut s = 0;
    for p in pos.sq.iter() {
        if *p == 0 || p.abs() == 6 {
            continue;
        }
        s += if *p > 0 { value(*p) } else { -value(*p) };
    }
    s
}

/// Ожидаемые очки 0..1 по оценке в сантипешках.
/// Формула как у lichess/chess.com: 1/(1+10^(-cp/400)).
pub fn win_prob(cp: i32) -> f64 {
    if cp >= MATE - 1000 {
        return 1.0;
    }
    if cp <= -MATE + 1000 {
        return 0.0;
    }
    let clamped = cp.clamp(-2000, 2000) as f64;
    // 0.00368208 = ln(10)/625 — та же константа, что в веб-версии
    1.0 / (1.0 + (-0.00368208 * clamped).exp())
}

/// Мат в N ходов, если оценка матовая. `None` — обычная оценка.
pub fn mate_info(cp: i32) -> Option<(i32, i32)> {
    if cp >= MATE - 1000 {
        return Some(((MATE - cp + 1) / 2, 1));
    }
    if cp <= -MATE + 1000 {
        return Some(((MATE + cp + 1) / 2, -1));
    }
    None
}

/// Мат в один ход за сторону, которая сейчас ходит.
pub fn mate_in_1(pos: &Pos) -> Option<(String, crate::board::Move)> {
    for m in legal_moves(pos) {
        let next = make_move(pos, &m);
        if legal_moves(&next).is_empty() && in_check(&next, next.turn) {
            return Some((move_to_uci(&m), m));
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ожидаемые_очки_симметричны() {
        assert!((win_prob(0) - 0.5).abs() < 1e-9);
        assert!((win_prob(100) + win_prob(-100) - 1.0).abs() < 1e-9);
        // +3 пешки — 0.7511 ожидаемых очков (та же цифра, что в JS)
        let w = win_prob(300);
        assert!((w - 0.7511).abs() < 0.002, "winProb(300) = {}", w);
        let w1 = win_prob(100);
        assert!((w1 - 0.5910).abs() < 0.002, "winProb(100) = {}", w1);
    }

    #[test]
    fn мат_в_один_находится() {
        // 1. f3 e5 2. g4?? — мат в один у чёрных: Qd8h4#
        let pos = crate::rules::parse_fen(
            "rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2",
        );
        let m = mate_in_1(&pos).expect("мат в один должен быть");
        assert_eq!(m.0, "d8h4");
        // а тут мата в один нет: чёрные закрываются пешкой g7-g6
        let blockable = crate::rules::parse_fen(
            "rnbqkbnr/ppppp1pp/8/5p2/4P3/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 2",
        );
        assert!(mate_in_1(&blockable).is_none());
    }

    #[test]
    fn матовая_оценка_переводится_в_ходы() {
        assert_eq!(mate_info(MATE - 2), Some((1, 1)));
        assert_eq!(mate_info(-MATE + 4), Some((2, -1)));
        assert_eq!(mate_info(0), None);
    }
}
