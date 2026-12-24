/*
 * Разметка по правилам WintrChess (+ промах из kibitz) на эталонной партии.
 * Данные — Stockfish 17 (harness), оценки переводятся в «с точки зрения белых».
 *   node tools/reporter_game.js
 */
const fs = require('fs');
const path = require('path');
require('../src/engine.js');
const R = require('../src/reporter.js');
const C = globalThis.Chess;
const H = require('./classify-harness.js');

const data = JSON.parse(fs.readFileSync(path.join(__dirname, 'reference-game.json'), 'utf8'));
const MATE = 100000;

// cp из harness — с точки зрения стороны, которая ходит, мат — близко к ±MATE
function whiteEval(cp, turn) {
  const rel = turn;                      // +1 белые ходят, −1 чёрные
  if (Math.abs(cp) >= MATE - 1000) {
    const moves = Math.ceil((MATE - Math.abs(cp)) / 2);
    const sign = (cp > 0 ? 1 : -1) * rel;
    return { type: 'mate', value: sign * moves };
  }
  return { type: 'centipawn', value: cp * rel };
}

(async () => {
  const eng = H.startEngine();
  eng.send('uci');
  await new Promise((r) => setTimeout(r, 1200));
  const MS = Number(process.env.MS || 900);

  let p = C.parseFen(C.START_FEN);
  const fens = [C.toFen(p)], turns = [p.turn], moves = [];
  for (const u of data.moves) {
    const m = C.uciToMove(p, u);
    if (!m) break;
    moves.push({ uci: u, move: m, pos: p });
    p = C.makeMove(p, m);
    fens.push(C.toFen(p));
    turns.push(p.turn);
  }
  const res = [];
  for (let i = 0; i < fens.length; i++) res.push(await eng.search(fens[i], MS, 2));
  eng.stop();

  const top = (i) => whiteEval(res[i].cands[0].cp, turns[i]);
  const counts = {};
  const notable = [];
  for (let i = 0; i < moves.length; i++) {
    const before = moves[i].pos;
    const after = C.makeMove(before, moves[i].move);
    const second = res[i].cands[1] ? whiteEval(res[i].cands[1].cp, turns[i]) : undefined;
    const label = R.classify({
      before, after, move: moves[i].move,
      topUci: res[i].cands[0].uci, playedUci: moves[i].uci,
      evalBefore: top(i), evalAfter: i + 1 < fens.length ? top(i + 1) : top(i),
      secondEval: second,
      lines: res[i].cands.map((c) => ({ uci: c.uci, evaluation: whiteEval(c.cp, turns[i]) })),
      playedUci: moves[i].uci,
      opponentPrevEval: i >= 1 ? top(i - 1) : undefined,
      theory: false
    });
    counts[label] = (counts[label] || 0) + 1;

    if (label !== 'best') notable.push((i + 1) + '. ' + moves[i].uci + ' — ' + label);
  }
  console.log('ходов:', moves.length, 'распределение:', JSON.stringify(counts));
  console.log(notable.join('\n'));
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
