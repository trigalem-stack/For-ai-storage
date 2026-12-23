//! Проверки ядра: числа perft сверены с эталонными значениями (и с текущей
//! JavaScript-версией — она даёт ровно эти же числа).

use maia_core::*;

fn f(fen: &str) -> Pos {
    parse_fen(fen)
}

#[test]
fn стартовая_позиция_по_правилам() {
    let pos = f(START_FEN);
    assert_eq!(perft(&pos, 1), 20);
    assert_eq!(perft(&pos, 2), 400);
    assert_eq!(perft(&pos, 3), 8902);
    assert_eq!(perft(&pos, 4), 197281);
}

#[test]
fn kiwipete_считается() {
    let pos = f("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
    assert_eq!(perft(&pos, 1), 48);
    assert_eq!(perft(&pos, 2), 2039);
    assert_eq!(perft(&pos, 3), 97862);
}

#[test]
fn эндшпиль_и_проходная() {
    let pos = f("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
    assert_eq!(perft(&pos, 1), 14);
    assert_eq!(perft(&pos, 2), 191);
    assert_eq!(perft(&pos, 3), 2812);
    assert_eq!(perft(&pos, 4), 43238);
}

#[test]
fn превращение_и_связки() {
    let pos = f("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1");
    assert_eq!(perft(&pos, 1), 6);
    assert_eq!(perft(&pos, 2), 264);
    assert_eq!(perft(&pos, 3), 9467);
}

#[test]
fn позиция_с_шахом() {
    let pos = f("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8");
    assert_eq!(perft(&pos, 1), 44);
    assert_eq!(perft(&pos, 2), 1486);
    assert_eq!(perft(&pos, 3), 62379);
}

#[test]
fn миттельшпиль_с_рокировками() {
    let pos = f("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10");
    assert_eq!(perft(&pos, 1), 46);
    assert_eq!(perft(&pos, 2), 2079);
    assert_eq!(perft(&pos, 3), 89890);
}

#[test]
fn fen_разбирается_и_собирается_обратно() {
    let fens = [
        START_FEN,
        "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1",
        "rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2",
        "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1",
        "4k3/8/8/3b4/4P3/8/8/4K3 w - - 0 1",
    ];
    for fen in fens {
        assert_eq!(to_fen(&f(fen)), fen, "FEN не пережил разбор и сборку");
    }
}

#[test]
fn рокировка_возможна_и_снимает_права() {
    let pos = f("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
    let oo = uci_to_move(&pos, "e1g1").expect("короткая рокировка должна быть");
    assert_eq!(oo.castle, 1);
    let after = make_move(&pos, &oo);
    assert_eq!(after.sq[6], 6, "король встал на g1");
    assert_eq!(after.sq[5], 4, "ладья встала на f1");
    assert!(!after.castle.wk && !after.castle.wq, "права белых сняты");
    // король в шахе — рокироваться нельзя
    let checked = f("r3k2r/8/8/8/8/8/4r3/R3K2R w KQkq - 0 1");
    assert!(uci_to_move(&checked, "e1g1").is_none());
}

#[test]
fn взятие_на_проходе_работает_и_сбрасывается() {
    let mut pos = f(START_FEN);
    for uci in ["e2e4", "a7a6", "e4e5", "d7d5"] {
        let m = uci_to_move(&pos, uci).expect(uci);
        pos = make_move(&pos, &m);
    }
    assert_eq!(pos.ep, 43, "после d7d5 поле взятия на проходе — d6");
    let ep_cap = uci_to_move(&pos, "e5d6").expect("взятие на проходе должно быть");
    assert!(ep_cap.ep, "ход помечен как взятие на проходе");
    let after = make_move(&pos, &ep_cap);
    assert_eq!(after.sq[35], 0, "пешка d5 исчезла с доски");
    assert_eq!(after.ep, -1, "поле взятия на проходе сброшено");
    // без двойного хода взятия на проходе не бывает
    let quiet = f("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1");
    assert_eq!(quiet.ep, 20, "поле e3 после e2e4");
}

#[test]
fn превращение_даёт_четыре_хода() {
    let pos = f("8/P7/8/8/8/8/8/K6k w - - 0 1");
    let promos: Vec<String> = legal_moves(&pos)
        .iter()
        .map(move_to_uci)
        .filter(|u| u.starts_with("a7a8"))
        .collect();
    assert_eq!(promos.len(), 4, "четыре фигуры превращения: {:?}", promos);
    assert!(promos.contains(&"a7a8q".to_string()));
    assert!(promos.contains(&"a7a8n".to_string()));
}

#[test]
fn мат_и_пат_различаются() {
    // мат: чёрные под шахом, ходов нет
    let mate = f("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3");
    assert!(in_check(&mate, mate.turn));
    assert!(legal_moves(&mate).is_empty());
    // пат: ходов нет, но шаха тоже нет
    let stalemate = f("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
    assert!(!in_check(&stalemate, stalemate.turn));
    assert!(legal_moves(&stalemate).is_empty());
}

#[test]
fn перевес_материала_считается() {
    let pos = f("4k3/8/8/3b4/4P3/8/8/4K3 w - - 0 1");
    assert_eq!(ep::material(&pos), 100 - 330, "пешка против слона");
    assert!(ep::win_prob(0) > 0.49);
    assert!(ep::win_prob(300) > 0.74 && ep::win_prob(300) < 0.76);
}
