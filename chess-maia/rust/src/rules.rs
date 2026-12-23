//! Правила шахмат: разбор FEN, генерация ходов, взятие на проходе, рокировка,
//! превращение, проверка шаха. Перенос `src/engine.js` один в один.

use crate::board::{Castling, Move, Pos, START_FEN};

const ROLE_OF_CHAR: [i8; 26] = [
    // a b c d e f g h i j k l m n o p q r s t u v w x y z
    0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 6, 0, 0, 2, 0, 1, 5, 4, 0, 0, 0, 0, 0, 0, 0, 0,
];
const CHAR_OF_ROLE: [char; 7] = [' ', 'p', 'n', 'b', 'r', 'q', 'k'];

const KNIGHT_D: [(i32, i32); 8] = [
    (1, 2), (2, 1), (2, -1), (1, -2), (-1, -2), (-2, -1), (-2, 1), (-1, 2),
];
const KING_D: [(i32, i32); 8] = [
    (1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1), (0, -1), (1, -1),
];
const BISHOP_D: [(i32, i32); 4] = [(1, 1), (1, -1), (-1, 1), (-1, -1)];
const ROOK_D: [(i32, i32); 4] = [(1, 0), (-1, 0), (0, 1), (0, -1)];

#[inline]
pub fn file(sq: i32) -> i32 {
    sq & 7
}
#[inline]
pub fn rank(sq: i32) -> i32 {
    sq >> 3
}
#[inline]
fn on_board(f: i32, r: i32) -> bool {
    (0..8).contains(&f) && (0..8).contains(&r)
}

/// Имя клетки: 12 -> "e2".
pub fn sq_name(sq: i32) -> String {
    let f = (b'a' + file(sq) as u8) as char;
    let r = (b'1' + rank(sq) as u8) as char;
    format!("{}{}", f, r)
}

fn name_to_sq(name: &str) -> i8 {
    let b = name.as_bytes();
    if b.len() < 2 {
        return -1;
    }
    let f = (b[0].wrapping_sub(b'a')) as i32;
    let r = (b[1].wrapping_sub(b'1')) as i32;
    if !(0..8).contains(&f) || !(0..8).contains(&r) {
        return -1;
    }
    (f + r * 8) as i8
}

/// Разбирает FEN. Пустая строка — начальная позиция.
pub fn parse_fen(fen: &str) -> Pos {
    let text = if fen.trim().is_empty() { START_FEN } else { fen.trim() };
    let parts: Vec<&str> = text.split_whitespace().collect();
    let mut pos = Pos::default();
    let rows: Vec<&str> = parts.first().copied().unwrap_or("").split('/').collect();
    for r in 0..8usize {
        let mut f = 0usize;
        let row = match rows.get(7 - r) {
            Some(v) => *v,
            None => continue,
        };
        for ch in row.chars() {
            if ('1'..='8').contains(&ch) {
                f += ch.to_digit(10).unwrap_or(0) as usize;
                continue;
            }
            let lower = ch.to_ascii_lowercase();
            let role = ROLE_OF_CHAR[(lower as u8 - b'a') as usize];
            if role == 0 || f > 7 {
                continue;
            }
            pos.sq[f + r * 8] = if ch.is_ascii_uppercase() { role } else { -role };
            f += 1;
        }
    }
    pos.turn = if parts.get(1).copied().unwrap_or("w") == "w" { 1 } else { -1 };
    let cast = parts.get(2).copied().unwrap_or("-");
    pos.castle = Castling {
        wk: cast.contains('K'),
        wq: cast.contains('Q'),
        bk: cast.contains('k'),
        bq: cast.contains('q'),
    };
    pos.ep = match parts.get(3).copied().unwrap_or("-") {
        "-" | "" => -1,
        s => name_to_sq(s),
    };
    pos.halfmove = parts.get(4).and_then(|s| s.parse().ok()).unwrap_or(0);
    pos.fullmove = parts.get(5).and_then(|s| s.parse().ok()).unwrap_or(1);
    pos
}

/// Собирает FEN обратно (проверка «разобрали — собрали — то же самое»).
pub fn to_fen(pos: &Pos) -> String {
    let mut out = String::new();
    for r in (0..8).rev() {
        let mut empty = 0;
        for f in 0..8 {
            let p = pos.sq[f + r * 8];
            if p == 0 {
                empty += 1;
                continue;
            }
            if empty > 0 {
                out.push_str(&empty.to_string());
                empty = 0;
            }
            let ch = CHAR_OF_ROLE[p.unsigned_abs() as usize];
            out.push(if p > 0 { ch.to_ascii_uppercase() } else { ch });
        }
        if empty > 0 {
            out.push_str(&empty.to_string());
        }
        if r > 0 {
            out.push('/');
        }
    }
    let mut cast = String::new();
    if pos.castle.wk {
        cast.push('K');
    }
    if pos.castle.wq {
        cast.push('Q');
    }
    if pos.castle.bk {
        cast.push('k');
    }
    if pos.castle.bq {
        cast.push('q');
    }
    if cast.is_empty() {
        cast.push('-');
    }
    let ep = if pos.ep >= 0 { sq_name(pos.ep as i32) } else { "-".to_string() };
    format!(
        "{} {} {} {} {} {}",
        out,
        if pos.turn > 0 { "w" } else { "b" },
        cast,
        ep,
        pos.halfmove,
        pos.fullmove
    )
}

/// Клетка короля стороны (1 — белые, -1 — чёрные), -1 если короля нет.
pub fn king_square(sq: &[i8; 64], side: i8) -> i32 {
    let want = 6 * side;
    for i in 0..64 {
        if sq[i] == want {
            return i as i32;
        }
    }
    -1
}

/// Бьёт ли сторона `by_side` клетку `target`.
pub fn is_attacked(sq: &[i8; 64], target: i32, by_side: i8) -> bool {
    if target < 0 {
        return false;
    }
    let f = file(target);
    let r = rank(target);

    // пешки: атакуют по диагонали «вперёд» для себя
    let pr = r - by_side as i32;
    if (0..8).contains(&pr) {
        for dx in [-1, 1] {
            let ff = f + dx;
            if !(0..8).contains(&ff) {
                continue;
            }
            if sq[(ff + pr * 8) as usize] == by_side {
                return true;
            }
        }
    }
    for d in KNIGHT_D {
        let (ff, rr) = (f + d.0, r + d.1);
        if on_board(ff, rr) && sq[(ff + rr * 8) as usize] == 2 * by_side {
            return true;
        }
    }
    for d in KING_D {
        let (ff, rr) = (f + d.0, r + d.1);
        if on_board(ff, rr) && sq[(ff + rr * 8) as usize] == 6 * by_side {
            return true;
        }
    }
    for d in BISHOP_D {
        let (mut ff, mut rr) = (f + d.0, r + d.1);
        while on_board(ff, rr) {
            let pc = sq[(ff + rr * 8) as usize];
            if pc != 0 {
                if pc == 3 * by_side || pc == 5 * by_side {
                    return true;
                }
                break;
            }
            ff += d.0;
            rr += d.1;
        }
    }
    for d in ROOK_D {
        let (mut ff, mut rr) = (f + d.0, r + d.1);
        while on_board(ff, rr) {
            let pc = sq[(ff + rr * 8) as usize];
            if pc != 0 {
                if pc == 4 * by_side || pc == 5 * by_side {
                    return true;
                }
                break;
            }
            ff += d.0;
            rr += d.1;
        }
    }
    false
}

/// Стоит ли сторона под шахом (`side` = 0 — та, чей ход).
pub fn in_check(pos: &Pos, side: i8) -> bool {
    let side = if side == 0 { pos.turn } else { side };
    let k = king_square(&pos.sq, side);
    k >= 0 && is_attacked(&pos.sq, k, -side)
}

fn push_pawn_moves(res: &mut Vec<Move>, from: i32, to: i32, promo_rank: i32, capture: bool) {
    if rank(to) == promo_rank {
        for promo in [5, 4, 3, 2] {
            let mut m = Move::new(from as u8, to as u8);
            m.promo = promo;
            res.push(m);
        }
    } else {
        let mut m = Move::new(from as u8, to as u8);
        if capture {
            // взятие помечается наличием фигуры на клетке; отдельный флаг не нужен
        }
        res.push(m);
    }
}

/// Псевдолегальные ходы (без проверки, остаётся ли король под шахом).
pub fn pseudo_moves(pos: &Pos) -> Vec<Move> {
    let mut res: Vec<Move> = Vec::with_capacity(64);
    let side = pos.turn;
    let sq = &pos.sq;
    for from in 0..64i32 {
        let pc = sq[from as usize];
        if pc == 0 || (pc > 0) != (side > 0) {
            continue;
        }
        let role = pc.abs();
        let (f, r) = (file(from), rank(from));
        if role == 1 {
            let dir = side as i32;
            let start_rank = if side > 0 { 1 } else { 6 };
            let promo_rank = if side > 0 { 7 } else { 0 };
            let one = from + dir * 8;
            if (0..64).contains(&one) && sq[one as usize] == 0 {
                push_pawn_moves(&mut res, from, one, promo_rank, false);
                if r == start_rank {
                    let two = from + dir * 16;
                    if sq[two as usize] == 0 {
                        let mut m = Move::new(from as u8, two as u8);
                        m.double = true;
                        res.push(m);
                    }
                }
            }
            for dx in [-1, 1] {
                let ff = f + dx;
                if !(0..8).contains(&ff) {
                    continue;
                }
                let t = from + dir * 8 + dx;
                if !(0..64).contains(&t) {
                    continue;
                }
                if t == pos.ep as i32 {
                    let mut m = Move::new(from as u8, t as u8);
                    m.ep = true;
                    res.push(m);
                } else if sq[t as usize] != 0 && (sq[t as usize] > 0) != (side > 0) {
                    push_pawn_moves(&mut res, from, t, promo_rank, true);
                }
            }
        } else if role == 2 || role == 6 {
            let offs: &[(i32, i32)] = if role == 2 { &KNIGHT_D } else { &KING_D };
            for d in offs {
                let (ff, rr) = (f + d.0, r + d.1);
                if !on_board(ff, rr) {
                    continue;
                }
                let t = ff + rr * 8;
                if sq[t as usize] == 0 || (sq[t as usize] > 0) != (side > 0) {
                    res.push(Move::new(from as u8, t as u8));
                }
            }
        } else {
            let mut dirs: Vec<(i32, i32)> = Vec::with_capacity(8);
            if role == 3 || role == 5 {
                dirs.extend_from_slice(&BISHOP_D);
            }
            if role == 4 || role == 5 {
                dirs.extend_from_slice(&ROOK_D);
            }
            for d in dirs {
                let (mut ff, mut rr) = (f + d.0, r + d.1);
                while on_board(ff, rr) {
                    let t = ff + rr * 8;
                    if sq[t as usize] == 0 {
                        res.push(Move::new(from as u8, t as u8));
                    } else {
                        if (sq[t as usize] > 0) != (side > 0) {
                            res.push(Move::new(from as u8, t as u8));
                        }
                        break;
                    }
                    ff += d.0;
                    rr += d.1;
                }
            }
        }
    }

    // рокировки: король на своём месте, ладья на месте, между ними пусто,
    // король не под шахом и не проходит через битое поле
    let k = king_square(sq, side);
    if k >= 0 {
        let home_rank = if side > 0 { 0 } else { 7 };
        if rank(k) == home_rank && file(k) == 4 {
            let (can_k, can_q) = if side > 0 {
                (pos.castle.wk, pos.castle.wq)
            } else {
                (pos.castle.bk, pos.castle.bq)
            };
            let k_attacked = is_attacked(sq, k, -side);
            if can_k
                && sq[(k + 1) as usize] == 0
                && sq[(k + 2) as usize] == 0
                && sq[(k + 3) as usize] == 4 * side
                && !k_attacked
                && !is_attacked(sq, k + 1, -side)
                && !is_attacked(sq, k + 2, -side)
            {
                let mut m = Move::new(k as u8, (k + 2) as u8);
                m.castle = 1;
                res.push(m);
            }
            if can_q
                && sq[(k - 1) as usize] == 0
                && sq[(k - 2) as usize] == 0
                && sq[(k - 3) as usize] == 0
                && sq[(k - 4) as usize] == 4 * side
                && !k_attacked
                && !is_attacked(sq, k - 1, -side)
                && !is_attacked(sq, k - 2, -side)
            {
                let mut m = Move::new(k as u8, (k - 2) as u8);
                m.castle = 2;
                res.push(m);
            }
        }
    }
    res
}

/// Делает ход и возвращает новую позицию (позиция неизменяемая).
pub fn make_move(pos: &Pos, m: &Move) -> Pos {
    let mut next = pos.clone();
    let side = pos.turn;
    let pc = next.sq[m.from as usize];
    next.sq[m.from as usize] = 0;
    if m.ep {
        let victim = (m.to as i32 - 8 * side as i32) as usize;
        next.sq[victim] = 0;
    }
    next.sq[m.to as usize] = if m.promo != 0 { m.promo * side } else { pc };
    if m.castle == 1 {
        let from = m.from as i32;
        next.sq[(from + 1) as usize] = next.sq[(from + 3) as usize];
        next.sq[(from + 3) as usize] = 0;
    } else if m.castle == 2 {
        let from = m.from as i32;
        next.sq[(from - 1) as usize] = next.sq[(from - 4) as usize];
        next.sq[(from - 4) as usize] = 0;
    }
    if pc == 6 {
        if side > 0 {
            next.castle.wk = false;
            next.castle.wq = false;
        } else {
            next.castle.bk = false;
            next.castle.bq = false;
        }
    }
    if pc == 4 {
        match m.from {
            0 => next.castle.wq = false,
            7 => next.castle.wk = false,
            56 => next.castle.bq = false,
            63 => next.castle.bk = false,
            _ => {}
        }
    }
    match m.to {
        0 => next.castle.wq = false,
        7 => next.castle.wk = false,
        56 => next.castle.bq = false,
        63 => next.castle.bk = false,
        _ => {}
    }
    let capture = pos.sq[m.to as usize] != 0 || m.ep;
    next.turn = -side;
    next.ep = if m.double { ((m.from as i32 + m.to as i32) / 2) as i8 } else { -1 };
    next.halfmove = if pc.abs() == 1 || capture { 0 } else { pos.halfmove + 1 };
    next.fullmove = pos.fullmove + if side > 0 { 0 } else { 1 };
    next
}

/// Полностью легальные ходы.
pub fn legal_moves(pos: &Pos) -> Vec<Move> {
    let side = pos.turn;
    let mut res = Vec::with_capacity(48);
    for m in pseudo_moves(pos) {
        let next = make_move(pos, &m);
        let k = king_square(&next.sq, side);
        if k >= 0 && !is_attacked(&next.sq, k, -side) {
            res.push(m);
        }
    }
    res
}

/// Ход в формате UCI: e2e4, e7e8q.
pub fn move_to_uci(m: &Move) -> String {
    let mut s = sq_name(m.from as i32) + &sq_name(m.to as i32);
    if m.promo != 0 {
        s.push(CHAR_OF_ROLE[m.promo as usize]);
    }
    s
}

/// Находит легальный ход по строке UCI.
pub fn uci_to_move(pos: &Pos, uci: &str) -> Option<Move> {
    legal_moves(pos).into_iter().find(|m| move_to_uci(m) == uci)
}

/// Число листьев дерева ходов — эталонная проверка правил.
pub fn perft(pos: &Pos, depth: u32) -> u64 {
    if depth == 0 {
        return 1;
    }
    let moves = legal_moves(pos);
    if depth == 1 {
        return moves.len() as u64;
    }
    let mut total = 0;
    for m in moves {
        total += perft(&make_move(pos, &m), depth - 1);
    }
    total
}
