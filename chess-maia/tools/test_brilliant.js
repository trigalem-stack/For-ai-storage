/*
 * Бриллиант, промах и критический ход — только правила WintrChess
 * (shared/src/lib/reporter: brilliant.ts, critical.ts, pieceSafety.ts,
 * dangerLevels.ts, pieceTrapped.ts) и промах из kibitz (miss.ts).
 * Жертвы, SEE и пороги «сорок сотых» здесь не проверяются: их в WintrChess нет.
 * Тест детерминированный: оценки задаём явно, движок не нужен.
 */
'use strict';
globalThis.window = globalThis;
const path = require('path');
require(path.join(__dirname, '..', 'src', 'engine.js'));
require(path.join(__dirname, '..', 'src', 'ep.js'));
require(path.join(__dirname, '..', 'src', 'reporter.js'));
const C = globalThis.Chess;
const R = globalThis.Reporter;

let fails = 0, passes = 0;
function check(name, got, want) {
  const ok = JSON.stringify(got) === JSON.stringify(want);
  if (ok) passes++; else fails++;
  console.log((ok ? 'ok   ' : 'FAIL ') + name + (ok ? '' : ` — получили ${JSON.stringify(got)}, ждали ${JSON.stringify(want)}`));
}

// оценка в сантипешках с точки зрения белых; mate — мат в N ходов (знак — сторона)
const cp = (v) => ({ type: 'centipawn', value: v });
const mate = (n) => ({ type: 'mate', value: n });

// классификация сыгранного хода по WintrChess (через Reporter.classify)
function classifyPlayed({ fen, uci, evalBefore, evalAfter, lines, secondEval, opponentPrevEval }) {
  const before = C.parseFen(fen);
  const move = C.uciToMove(before, uci);
  const after = C.makeMove(before, move);
  const top = lines && lines.length ? lines[0].uci : uci;
  return R.classify({
    before, after, move, topUci: top, playedUci: uci,
    evalBefore, evalAfter,
    secondEval: secondEval,
    lines: lines || [{ uci: top, evaluation: evalBefore }],
    opponentPrevEval: opponentPrevEval, theory: false,
  });
}

// ── 1. фигуры: безопасность и висячие фигуры (pieceSafety.ts) ──
{
  const p2 = C.parseFen('4k3/8/8/3r4/4P3/8/8/4K3 w - - 0 1');        // пешка e4 бьёт ладью d5
  const unsafeBlack = R.unsafePieces(p2, -1);
  check('ладья d5 под боем пешки e4 — небезопасна', unsafeBlack.some((x) => x.type === 4), true);
  const quiet = C.parseFen('4k3/8/8/3r4/8/8/8/4K3 w - - 0 1');
  check('ладья d5 без атак — безопасна', R.unsafePieces(quiet, -1).length, 0);
  check('шахматные функции импортированы', typeof R.isPieceSafe === 'function' && typeof R.isPieceTrapped === 'function', true);
}

// ── 2. бриллиант: проверка фигур до и после хода (brilliant.ts) ──
// ход, который спасает последнюю висящую фигуру, не бриллиант
{
  const fen = '4k3/8/8/3r4/4P3/8/8/4K3 w - - 0 1';                    // ладья d5 висит под e4
  const got = classifyPlayed({ fen, uci: 'e4e5', evalBefore: cp(0), evalAfter: cp(0), lines: [{ uci: 'e4e5', evaluation: cp(0) }] });
  check('спасение фигуры — не бриллиант', got === 'brilliant', false);
}

// ── 3. без фигуры в риске — не бриллиант ──
{
  const fen = '4k3/8/8/8/8/8/8/4K2Q w - - 0 1';
  const got = classifyPlayed({ fen, uci: 'h1h8', evalBefore: cp(900), evalAfter: cp(900), lines: [{ uci: 'h1h8', evaluation: cp(900) }] });
  check('ход ферзя без жертвы — не бриллиант', got === 'brilliant', false);
}

// ── 4. мат — лучший ход (checkmate short-circuit, classify.ts) ──
{
  const fen = '6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1';
  const got = classifyPlayed({ fen, uci: 'a1a8', evalBefore: mate(1), evalAfter: mate(-1000), lines: [{ uci: 'a1a8', evaluation: mate(1) }] });
  check('мат в один ход — лучший ход', got, 'best');
}

// ── 7. промах (kibitz miss.ts): соперник дал подарок, мы его не использовали ──
{
  const fen = '4k3/8/8/8/8/8/PPPP4/4K3 w - - 0 1';
  const base = { fen, uci: 'a2a3', evalBefore: cp(600), evalAfter: cp(50),
    lines: [{ uci: 'b2b3', evaluation: cp(600) }, { uci: 'a2a3', evaluation: cp(50) }] };
  check('промах: подарок соперника (0 → +600) не использован (+50)', classifyPlayed(Object.assign({}, base, { opponentPrevEval: cp(0) })), 'miss');
  check('без подарка соперника промаха нет', classifyPlayed(base) === 'miss', false);
  check('результат ниже 0.4 — промаха нет', classifyPlayed(Object.assign({}, base, { opponentPrevEval: cp(0), evalAfter: cp(-400), lines: [{ uci: 'b2b3', evaluation: cp(600) }, { uci: 'a2a3', evaluation: cp(-400) }] })) === 'miss', false);
}

console.log(`\nпроверок: ${passes + fails}, прошло: ${passes}, провалов: ${fails}`);
if (fails) console.log('ПРОВАЛОВ: ' + fails);
else console.log('правила WintrChess работают');
process.exit(fails ? 1 : 0);
