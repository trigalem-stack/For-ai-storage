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

const IN_CHECK = 'Kr5k/8/8/8/8/8/8/q7 w - - 0 1';   // только взятие ладьи спасает
const NO_CHECK = 'k7/8/8/3r4/4K3/8/8/8 w - - 0 1';   // король берёт ладью, шаха нет

check('взятие под шахом, остальные ходы резко хуже', AN.classify(mk(IN_CHECK, 'a8b8', 0.75, 0.40)), 'brilliant');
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

console.log(fails ? 'ПРОВАЛОВ: ' + fails : 'правила бриллианта работают');
process.exit(fails ? 1 : 0);
