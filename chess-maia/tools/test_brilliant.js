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

console.log(fails ? 'ПРОВАЛОВ: ' + fails : 'правило бриллианта за защиту работает');
process.exit(fails ? 1 : 0);
