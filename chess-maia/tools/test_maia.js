/*
 * Проверка JS-инференса Maia-1900 против эталонных выходов нативного lc0 0.32.1
 * (файл evidence/native-reference.jsonl из проверки экспорта ONNX).
 * Запуск: node tools/test_maia.js /путь/к/каталогу/с/evidence
 */
'use strict';
globalThis.window = globalThis;
const fs = require('fs');
const path = require('path');
require(path.join(__dirname, '..', 'src', 'engine.js'));
require(path.join(__dirname, '..', 'src', 'model.js'));
require(path.join(__dirname, '..', 'src', 'maia.js'));

const C = globalThis.Chess;
const dir = process.argv[2] || '/tmp/work/bd/public/chess/engines/lc0/v0.32.1-maia1900-r8';
const ref = fs.readFileSync(path.join(dir, 'evidence', 'native-reference.jsonl'), 'utf8')
  .trim().split('\n').map(JSON.parse);
const corpus = JSON.parse(fs.readFileSync(path.join(dir, 'evidence', 'corpus.json'), 'utf8'));
const byId = new Map(corpus.map((c) => [c.id, c]));

Maia.init();

function historyFor(entry) {
  const c = byId.get(entry.id);
  if (!c) return [entry.fen];
  if (!c.moves || c.moves.length === 0) return [c.fen || entry.fen];
  const startFen = !c.startFen || c.startFen === 'startpos' ? C.START_FEN : c.startFen;
  const moves = c.moves || [];
  let pos = C.parseFen(startFen);
  const fens = [C.toFen(pos)];
  for (const uci of moves) {
    const m = C.uciToMove(pos, uci);
    if (!m) throw new Error('illegal replay ' + uci);
    pos = C.makeMove(pos, m);
    fens.push(C.toFen(pos));
  }
  if (c.fen && C.toFen(pos) !== c.fen) fens[fens.length - 1] = c.fen;
  return fens;
}

const verif = JSON.parse(fs.readFileSync(path.join(dir, 'evidence', 'verification.json'), 'utf8'));
const wdlById = new Map((verif.rows || []).map((r) => [r.id, r.wdl]));
let fails = 0, top = 0, total = 0, worstPrior = 0, worstWdl = 0;
const t0 = Date.now();
for (const row of ref) {
  const hist = historyFor(row);
  const fen = hist[hist.length - 1];
  const pos = C.parseFen(fen);
  const moves = C.legalMoves(pos);
  const res = Maia.evaluate(hist, moves, pos.turn < 0);
  total++;
  // lc0 записывает рокировку как «король берёт ладью» (e1h1), движок — как e1g1
  const castMap = { 'e1h1': 'e1g1', 'e1a1': 'e1c1', 'e8h8': 'e8g8', 'e8a8': 'e8c8' };
  const mine = new Map();
  for (const p of res.priors) {
    const u = C.moveToUci(p.move);
    mine.set(u, p.prior);
    for (const k in castMap) if (castMap[k] === u) mine.set(k, p.prior);
  }
  const expectedTop = row.bestmove;
  const myTop = res.best ? C.moveToUci(res.best.move) : '-';
  if (myTop === expectedTop) top++;
  let maxD = 0, worst = '';
  for (const t of row.topPriors) {
    const got = mine.get(t.uci);
    if (got === undefined) { console.log(`  ${row.id}: ход ${t.uci} отсутствует в политике!`); fails++; continue; }
    const d = Math.abs(got - t.prior);
    if (d > maxD) { maxD = d; worst = t.uci; }
  }
  worstPrior = Math.max(worstPrior, maxD);
  const refWdl = wdlById.get(row.id);
  if (refWdl) {
    let wd = 0;
    for (let i = 0; i < 3; i++) wd = Math.max(wd, Math.abs(res.wdl[i] - refWdl[i]));
    worstWdl = Math.max(worstWdl, wd);
  }
  // WDL из эталона: node.wl = q, используем wdl из verification.json рядом
  const ok = myTop === expectedTop && maxD < 0.02;
  if (!ok) fails++;
  const line = (ok ? 'OK   ' : 'FAIL ') + row.id.padEnd(28) +
    ' top=' + myTop.padEnd(6) + ' want=' + expectedTop.padEnd(6) +
    ' maxPriorDelta=' + maxD.toFixed(4) + ' (' + worst + ')';
  console.log(line);
}
console.log('');
console.log((total - fails) + '/' + total + ' позиций совпали, top-1: ' + top + '/' + total +
  ', худшее отклонение вероятности: ' + worstPrior.toFixed(4) +
  ', WDL: ' + worstWdl.toFixed(4) + ', ' + (Date.now() - t0) + ' мс на всё');
process.exit(fails ? 1 : 0);
