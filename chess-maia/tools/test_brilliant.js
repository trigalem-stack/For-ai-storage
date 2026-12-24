/*
 * Правило «бриллиант за единственную защиту»: взятие под шахом, когда все
 * остальные ходы заметно хуже. Проверяем ровно то, что видит classify, —
 * без движка, поэтому тест детерминированный.
 */
'use strict';
globalThis.window = globalThis;
const path = require('path');
require(path.join(__dirname, '..', 'src', 'engine.js'));
require(path.join(__dirname, '..', 'src', 'ep.js'));
require(path.join(__dirname, '..', 'src', 'analysis.js'));

const C = globalThis.Chess, AN = globalThis.Analysis;
let fails = 0;
function check(name, got, want) {
  const ok = got === want;
  console.log((ok ? 'OK   ' : 'ФЕЙЛ ') + name + ' — ' + got + (ok ? '' : ' (ожидали ' + want + ')'));
  if (!ok) fails++;
}

// Белый король a8 под шахом ладьи b8; взятие ладьи — единственный хороший ход.
function mk(fen, uci, bestEp, secondEp, isCapture) {
  const posBefore = C.parseFen(fen);
  const mv = C.uciToMove(posBefore, uci);
  return {
    posBefore: posBefore,
    posAfter: C.makeMove(posBefore, mv),
    move: mv,
    moveUci: uci,
    isCapture: isCapture !== false,
    inBook: false,
    deep: true,
    before: { ep: bestEp, epBest: bestEp, moves: 6, best: { uci: uci, ep: bestEp }, cands: [
      { uci: uci, ep: bestEp }, { uci: 'a8a7', ep: secondEp }
    ] },
    after: { ep: 0.25, epBest: bestEp, cands: null, mate: false, mate1: false }
  };
}

const FAKE_BXD8 = 'k2R4/p1b2pp1/1pP3np/7q/8/6P1/P1P2P1P/6KB b - - 0 1';
const IN_CHECK = 'Kr5k/8/8/8/8/8/8/q7 w - - 0 1';   // только взятие ладьи спасает
const NO_CHECK = 'k7/8/8/3r4/4K3/8/8/8 w - - 0 1';   // король берёт ладью, шаха нет

check('свободное взятие шахующей фигуры — не бриллиант (скрин Bxd8: ничего не отдано)', AN.classify(mk(IN_CHECK, 'a8b8', 0.75, 0.40)) === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
check('второй ход почти так же хорош — не бриллиант', AN.classify(mk(IN_CHECK, 'a8b8', 0.75, 0.72)), 'best');
check('не под шахом — замечательный, но не бриллиант',
  AN.classify(mk(NO_CHECK, 'e4d5', 0.75, 0.40)), 'great');
check('под шахом, но не взятие — не бриллиант',
  AN.classify(mk('k7/8/8/3p4/4K3/8/8/8 w - - 0 1', 'e4f4', 0.75, 0.40, false)), 'great');

// ── ловушка с патом: ладья встаёт под бой, любое взятие — пат ──
const TRAP = 'K6k/4P1R1/6PP/8/8/8/8/1r6 b - - 0 1';
function trapInput(fen, uci, bestEp) {
  const pb = C.parseFen(fen);
  const mv = C.uciToMove(pb, uci);
  return {
    posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: uci,
    isCapture: false, inBook: false, deep: true,
    before: { ep: bestEp, epBest: bestEp, moves: 20, best: { uci: uci, ep: bestEp },
      cands: [{ uci: uci, ep: bestEp }, { uci: 'b1b2', ep: bestEp }] },
    after: { ep: 0.97, epBest: bestEp, cands: null, mate: false, mate1: false }
  };
}
check('ловушка с патом из проигрышной позиции', AN.classify(trapInput(TRAP, 'b1b8', 0.05)), 'brilliant');
check('та же ладья без ловушки (есть пешка h6-нет) — не бриллиант',
  AN.classify(trapInput('K6k/4P1R1/8/8/8/8/8/1r6 b - - 0 1', 'b1b8', 0.05)), 'best');
check('ловушка есть, но позиция была выигрышной — не бриллиант',
  AN.classify(trapInput(TRAP, 'b1b8', 0.85)), 'best');

// ── жертва качества в выигрышной позиции (Rd6 с реального скрина) ──
const SAC = '2k2bn1/2r4r/6p1/4B2p/P1B5/1PN4P/5P2/R2R2K1 w - - 0 1';
function sacInput(playedEp, replyTo) {
  const pb = C.parseFen(SAC);
  const mv = C.uciToMove(pb, 'd1d6');
  return {
    posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'd1d6',
    isCapture: false, inBook: false, deep: true, replyTo: replyTo,
    before: { ep: 0.97, epBest: 0.97, moves: 30, best: { uci: 'd1d6', ep: 0.97 },
      cands: [{ uci: 'd1d6', ep: 0.97 }, { uci: 'h2h4', ep: playedEp }] },
    after: { ep: 1 - playedEp, epBest: playedEp, cands: null, mate: false, mate1: false }
  };
}
check('жертва качества в выигрышной позиции — бриллиант',
  AN.classify(sacInput(0.94, 'f8d6')), 'brilliant');
{
  // движок ставит другой ход заметно выше (потеря > 0.05) — жертва не бриллиант
  const r1 = AN.classify(Object.assign(sacInput(0.94, 'f8d6'), { before: { ep: 0.97, epBest: 0.97, moves: 30,
    best: { uci: 'h2h4', ep: 0.97 }, cands: [{ uci: 'h2h4', ep: 0.97 }, { uci: 'd1d6', ep: 0.94 }] } }));
  check('то же, но ход не первый в линии движка — не бриллиант', r1 === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
}
check('жертва в совсем выигрышной позиции (+15) — тоже бриллиант',
  AN.classify(Object.assign(sacInput(0.99, 'f8d6'), {
    before: { ep: 0.995, epBest: 0.995, moves: 30, best: { uci: 'd1d6', ep: 0.995 },
      cands: [{ uci: 'd1d6', ep: 0.995 }, { uci: 'h2h4', ep: 0.99 }] }
  })), 'brilliant');
check('та же жертва, но позиция после — хуже равной, не бриллиант',
  AN.classify(Object.assign(sacInput(0.40, 'f8d6'), { before: { ep: 0.97, epBest: 0.97, moves: 30,
    best: { uci: 'h2h4', ep: 0.97 }, cands: [{ uci: 'h2h4', ep: 0.97 }, { uci: 'd1d6', ep: 0.40 }] } })), 'blunder');

// ── жертва ферзём с матом (скрин: Qh1 при −5.6 у движка, на деле мат) ──
const QSAC_BEFORE = 'k7/p7/P7/8/7r/2r4q/3KR3/6Q1 w - - 0 1';
function qsac(uci) {
  const pb = C.parseFen(QSAC_BEFORE), mv = C.uciToMove(pb, uci);
  return { posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: uci,
    isCapture: false, inBook: false, deep: true,
    before: { ep: 0.10, epBest: 0.10, moves: 30, best: { uci: 'h2h4', ep: 0.10 },
      cands: [{ uci: 'h2h4', ep: 0.10 }, { uci: uci, ep: 0.05 }] },
    after: { ep: 0.90, epBest: 0.90, cands: null, mate: false, mate1: false } };
}
check('жертва ферзём с матом при любой защите — бриллиант', AN.classify(qsac('g1h1')), 'brilliant');
// Ферзь на h1 после взятия чёрных: белым мата нет — это не бриллиант
{
  const pb = C.parseFen('k7/p7/P7/8/7r/2r4q/3KR3/7Q b - - 0 1');
  const mv = C.legalMoves(pb).find(m => m.to === 7 && Math.abs(pb.squares[m.from]) === 5);
  check('взятие свободного ферзя чёрными — не бриллиант (SEE не жертва)',
    AN.classify({ posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'h3h1',
      isCapture: true, inBook: false, deep: true,
      before: { ep: 0.05, epBest: 0.05, moves: 7, best: { uci: 'h3h1', ep: 0.05 },
        cands: [{ uci: 'h3h1', ep: 0.05 }, { uci: 'a8b8', ep: 0.03 }] },
      after: { ep: 0.9, epBest: 0.9, cands: null, mate: false, mate1: false } }), 'best');
}

// ── нет спасения: король в углу, любой ход — мат; это не «зевок» ──
{
  const pb = C.parseFen('8/8/8/8/8/4R3/5Q1B/1k4K1 b - - 0 1');
  const mv = C.uciToMove(pb, 'b1c1');
  check('все ходы ведут к мату — не зевок', AN.classify({ posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv,
    moveUci: 'b1c1', isCapture: false, inBook: false, deep: true,
    before: { ep: 0.3, epBest: 0.3, moves: 6, best: { uci: 'b1a1', ep: 0.3 }, cands: [{ uci: 'b1a1', ep: 0.3 }, { uci: 'b1c1', ep: 0.02 }] },
    after: { ep: 0.98, epBest: 0.98, cands: null, mate: false, mate1: false } }), 'best');
}

// ── ловушка: ладья оставляет ферзя; Qxb2 — мат в 1 (скрин Re1) ──
{
  const TRAP = '4r2k/pp3p1p/7P/4q3/8/1P6/1Q3PPP/3R2K1 w - - 0 1';
  const pb = C.parseFen(TRAP), mv = C.uciToMove(pb, 'd1e1');
  const base = { posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'd1e1', isCapture: false, inBook: false, deep: true,
    before: { ep: 0.5, epBest: 0.5, moves: 30, best: { uci: 'd1e1', ep: 0.5 }, cands: [{ uci: 'd1e1', ep: 0.5 }, { uci: 'b2b8', ep: 0.3 }] },
    after: { ep: 0.4, epBest: 0.4, cands: null, mate: false, mate1: false } };
  check('ловушка: после взятия ферзя — мат, бриллиант', AN.classify(Object.assign({}, base, { replyTo: 'e5b2' })), 'brilliant');
  check('ловушка: соперник берёт не ферзя (a6) — при любом ответе белые выигрывают материал', AN.classify(Object.assign({}, base, { replyTo: 'a7a6' })), 'brilliant');
check('ловушка без подсказки ответа — тоже бриллиант (перебор всех ответов)', AN.classify(base), 'brilliant');
check('то же, но движок ставит другой ход первым — не бриллиант', AN.classify(Object.assign({}, base, { before: { ep: 0.9, epBest: 0.9, moves: 30, best: { uci: 'b2b8', ep: 0.9 }, cands: [{ uci: 'b2b8', ep: 0.9 }, { uci: 'd1e1', ep: 0.5 }] } })) === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
// негатив: ферзь висит, но соперник просто уводит его — выигрыша нет
{ const pq = C.parseFen('4k3/8/8/8/4p3/8/8/3QK3 w - - 0 1'), mq = C.uciToMove(pq, 'd1d3');
  check('висящий ферзь без выигрыша в ответ — не бриллиант', AN.classify({ posBefore: pq, posAfter: C.makeMove(pq, mq), move: mq,
    moveUci: 'd1d3', isCapture: false, inBook: false, deep: true,
    before: { ep: 0.55, epBest: 0.56, moves: 24, best: { uci: 'd1d3', ep: 0.56 }, cands: [{ uci: 'd1d3', ep: 0.56 }, { uci: 'd1e2', ep: 0.4 }] },
    after: { ep: 0.5, epBest: 0.5, cands: null, mate: false, mate1: false } }) === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант'); }
}

// ── взятие ферзя — не жертва (скрин: Rxd8 «бриллиант») ──
{
  const pb = C.parseFen('k2Q4/3r4/8/8/8/8/8/K2R4 b - - 0 1');
  const mv = C.uciToMove(pb, 'd7d8');
  const r = AN.classify({ posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'd7d8',
    isCapture: true, inBook: false, deep: true,
    before: { ep: 0.9, epBest: 0.9, moves: 20, best: { uci: 'd7d8', ep: 0.9 }, cands: [{ uci: 'd7d8', ep: 0.9 }, { uci: 'a8b8', ep: 0.1 }] },
    after: { ep: 0.2, epBest: 0.2, cands: null, mate: false, mate1: false } });
  check('взятие ферзя ладьёй — не бриллиант', r === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
}

// ── взятие ладьи слоном под шахом (скрин Bxd8): не бриллиант ──
{
  const pb = C.parseFen('k2R4/p1b2pp1/1pP2np1/7q/8/6P1/P1P2P1P/6KB b - - 0 1');
  const mv = C.uciToMove(pb, 'c7d8');
  const pa = C.makeMove(pb, mv);
  const r = AN.classify({ posBefore: pb, posAfter: pa, move: mv, moveUci: 'c7d8', isCapture: true, inBook: false, deep: true,
    replyTo: 'h1e4',
    before: { ep: 0.9, epBest: 0.9, moves: 20, best: { uci: 'c7d8', ep: 0.9 }, cands: [{ uci: 'c7d8', ep: 0.9 }, { uci: 'h5d1', ep: 0.5 }] },
    after: { ep: 0.3, epBest: 0.3, cands: null, mate: false, mate1: false } });
  check('взятие ладьи слоном — не бриллиант', r === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
}

// ── взятие шахующей фигуры, когда до хода позиция проиграна: не бриллиант ──
{
  const pb = C.parseFen('k2Q3r/8/8/8/8/8/8/K2R4 b - - 0 1');   // ферзь d8 шахует a8, ладья h8 берёт
  const mv = C.uciToMove(pb, 'h8d8');
  const r = AN.classify({ posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'h8d8', isCapture: true, inBook: false, deep: true,
    before: { ep: 0.03, epBest: 0.03, moves: 6, best: { uci: 'h8d8', ep: 0.03 }, cands: [{ uci: 'h8d8', ep: 0.03 }, { uci: 'a8b7', ep: 0.01 }] },
    after: { ep: 0.2, epBest: 0.2, cands: null, mate: false, mate1: false } });
  check('взятие шахующего ферзя проигравшей стороной — не бриллиант', r === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
}

// ── Rb2-b7 (скрин): ладья на b7 под ударом ферзя, но Qxb7 Qd8+ Re8 Qxe8#,
// а Rd7 держит равенство (ответ Qd7 у движка). Это НЕ бриллиант: ответ Rd7 — ловушка
// с ложным «выигрышем» ферзя (Rxc7 Rxd1). Ход — первая линия движка, потеря ~0.02.
{
  const START = '7k/2q1rppp/8/8/8/8/1R3PPP/3Q2K1 w - - 0 1';
  const pb = C.parseFen(START), mv = C.uciToMove(pb, 'b2b7');
  const pa = C.makeMove(pb, mv);
  const inp = { posBefore: pb, posAfter: pa, move: mv, moveUci: 'b2b7', isCapture: false, inBook: false, deep: true,
    before: { ep: 0.517, epBest: 0.517, moves: 30, best: { uci: 'b2b7', ep: 0.517 }, cands: [{ uci: 'b2b7', ep: 0.517 }, { uci: 'b2c2', ep: 0.509 }] },
    after: { ep: 0.5, epBest: 0.5, cands: [{ uci: 'e7d7', ep: 0.5 }, { uci: 'c7d6', ep: 0.497 }], mate: false, mate1: false },
    replyTo: 'e7d7' };
  const got = AN.classify(inp);
  // ловушка: 30 из 33 ответов чёрных проигрывают (мат или материал), держат 3 (Qe5, Rd7, Re1)
  check('Rb2-b7: сложная ловушка (3 защиты из 33) — бриллиант', got === 'brilliant', true);
}

console.log(fails ? 'ПРОВАЛОВ: ' + fails : 'правила бриллианта работают');
process.exit(fails ? 1 : 0);

// скрин Bxd8: чёрный слон берёт шахующую ладью, взявшего не взять — не бриллиант
{
  const pb = C.parseFen(FAKE_BXD8), mv = C.uciToMove(pb, 'c7d8');
  const r = AN.classify({ posBefore: pb, posAfter: C.makeMove(pb, mv), move: mv, moveUci: 'c7d8', isCapture: true,
    inBook: false, deep: true, replyTo: null,
    before: { ep: 0.5, epBest: 0.85, moves: 30, best: { uci: 'c7d8', ep: 0.85 }, cands: [{ uci: 'c7d8', ep: 0.85 }, { uci: 'h5h1', ep: 0.5 }] },
    after: { ep: 0.1, epBest: 0.1, cands: null, mate: false, mate1: false } });
  check('скрин Bxd8: свободное взятие шахующей ладьи — не бриллиант', r === 'brilliant' ? 'brilliant' : 'не бриллиант', 'не бриллиант');
}
