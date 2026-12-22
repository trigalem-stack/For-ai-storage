/*
 * Проверка правил шахмат (perft) — сравнение с известными значениями.
 * Запуск: node tools/perft.js
 */
'use strict';
globalThis.window = globalThis;
const path = require('path');
require(path.join(__dirname, '..', 'src', 'engine.js'));
const C = globalThis.Chess;

function perft(pos, d) {
  const ms = C.legalMoves(pos);
  if (d === 1) return ms.length;
  let n = 0;
  for (const m of ms) n += perft(C.makeMove(pos, m), d - 1);
  return n;
}

const cases = [
  ['стартовая позиция', C.START_FEN, [20, 400, 8902, 197281]],
  ['Kiwipete', 'r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1', [48, 2039, 97862]],
  ['позиция 3', '8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1', [14, 191, 2812, 43238, 674624]],
  ['позиция 4', 'r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1', [6, 264, 9467]],
  ['позиция 5', 'rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8', [44, 1486, 62379]],
  ['позиция 6', 'r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10', [46, 2079, 89890]]
];

let ok = true;
for (const [name, fen, exp] of cases) {
  const pos = C.parseFen(fen);
  exp.forEach((want, i) => {
    const got = perft(pos, i + 1);
    const pass = got === want;
    if (!pass) ok = false;
    console.log((pass ? 'OK   ' : 'FAIL ') + name + ' глубина ' + (i + 1) + ': ' + got + ' (ожидалось ' + want + ')');
  });
}
console.log(ok ? '\nвсе perft-тесты пройдены' : '\nесть расхождения!');
process.exit(ok ? 0 : 1);
