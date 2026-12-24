/*
 * Собирает «эталонные» позиции бриллиантов и замечательных ходов из известных
 * жертвенных партий: на каждой позиции считает Stockfish, прогоняет наши
 * правила (src/analysis.js) и сохраняет пары FEN «до хода» / «после хода»,
 * на которых движок и правила согласны, что это жертва-лучший ход.
 *
 *   node tools/gen_brilliant_fixtures.js
 * Результат: tools/brilliant-cases.json (позиции можно проверять тестом).
 */
const fs = require('fs');
const path = require('path');
const harness = require('./classify-harness.js');

const root = path.join(__dirname, '..');
globalThis.window = globalThis;
['engine.js', 'ep.js', 'reporter.js', 'analysis.js'].forEach((f) =>
  eval(fs.readFileSync(path.join(root, 'src', f), 'utf8')));
const C = globalThis.Chess, E = globalThis.EP, AN = globalThis.Analysis;

// известные партии с настоящими жертвами (SAN)
const GAMES = [
  { name: 'Легаль (жертва ферзя)', sans: 'e4 e5 Nf3 d6 Bc4 Bg4 Nc3 g6 Nxe5 Bxd1 Bxf7+ Ke7 Nd5#'.split(' ') },
  { name: 'Морфи, оперная (Qb8+)', sans: ('e4 e5 Nf3 d6 d4 Bg4 dxe5 Bxf3 Qxf3 dxe5 Bc4 Nf6 Qb3 Qe7 ' +
      'Nc3 c6 Bg5 b5 Nxb5 cxb5 Bxb5+ Nbd7 O-O-O Rd8 Rxd7 Rxd7 Rd1 Qe6 Bxd7+ Nxd7 Qb8+ Nxb8 Rd8#').split(' ') }
];

// SAN → ход: перебираем легальные ходы и сравниваем с генератором записи
function sanToMove(pos, san) {
  const ms = C.legalMoves(pos);
  const norm = (s) => s.replace(/[+#!?]+$/, '');
  for (const m of ms) if (norm(C.moveNumber(pos, m)) === norm(san)) return m;
  return null;
}

// отдельные позиции из базы разбора (FEN «до» + жертвенный ход)
const POSITIONS = [
  // Каспаров — Топалов, Вейк-ан-Зее 1999: 24.Rxd4!! (жертва ладьи)
  { name: 'Каспаров — Топалов, Rxd4!!', fen: 'b2r3r/k4p1p/p2q1np1/NppP4/3p1Q2/P4PPB/1PP4P/1K1RR3 w - - 0 24', uci: 'd1d4' }
];

(async () => {
  const eng = harness.startEngine();
  eng.send('uci');
  await new Promise((r) => setTimeout(r, 1200));

  const cases = [];
  for (const g of GAMES) {
    let pos = C.parseFen(C.START_FEN);
    const fens = [C.toFen(pos)];
    const moves = [];
    let ok = true;
    for (const san of g.sans) {
      const m = sanToMove(pos, san);
      if (!m) { console.log('!! не разобрал ход', san, 'в', g.name); ok = false; break; }
      moves.push({ uci: C.moveToUci(m), move: m, san: san });
      pos = C.makeMove(pos, m);
      fens.push(C.toFen(pos));
    }
    if (!ok) continue;

    for (let i = 0; i < moves.length; i++) {
      const before = await eng.search(fens[i], 900, 3);
      const after = await eng.search(fens[i + 1], 900, 3);
      const posBefore = C.parseFen(fens[i]), posAfter = C.parseFen(fens[i + 1]);
      const bestEp = E.winProb(before.cp);
      const playedEp = 1 - E.winProb(after.cp);
      let key = null;
      try {
        key = AN.classify({
          before: { ep: bestEp, epBest: bestEp, moves: C.legalMoves(posBefore).length,
                    best: { uci: before.best }, cands: before.cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) })) },
          after: { ep: E.winProb(after.cp), epBest: E.winProb(after.cp),
                   cands: after.cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) })),
                   threat: AN.threatGain(posAfter), mate: false },
          move: moves[i].move, moveUci: moves[i].uci, ply: i,
          isCheck: C.inCheck(posAfter),
          isCapture: !!posBefore.squares[moves[i].move.to] || !!moves[i].move.ep,
          seeMove: posBefore.squares[moves[i].move.to]
            ? Math.round(AN.VAL[Math.abs(posBefore.squares[moves[i].move.to])] * 100) : 0,
          replyTo: after.best,
          posBefore: posBefore, posAfter: posAfter,
          forced: C.legalMoves(posBefore).length === 1,
          deep: true, isMate: false
        });
      } catch (e) { key = null; }
      const sac = AN.seeGain(posBefore, moves[i].move);
      if (key === 'brilliant' || key === 'great') {
        cases.push({ game: g.name, ply: i, san: moves[i].san, uci: moves[i].uci, key: key,
                     see: sac, fenBefore: fens[i], fenAfter: fens[i + 1] });
        console.log('★', g.name, moves[i].san, '→', key, '(SEE', sac + ')');
      }
    }
  }
  // отдельные позиции: тот же разбор, что и для партий
  for (const pc of POSITIONS) {
    const posB = C.parseFen(pc.fen);
    const mv = C.uciToMove(posB, pc.uci);
    if (!mv) { console.log('!! нелегальный ход', pc.uci, 'в', pc.name); continue; }
    const fenAfter = C.toFen(C.makeMove(posB, mv));
    const before = await eng.search(pc.fen, 900, 3);
    const after = await eng.search(fenAfter, 900, 3);
    const bestEp = E.winProb(before.cp);
    let key = null;
    try {
      key = AN.classify({
        before: { ep: bestEp, epBest: bestEp, moves: C.legalMoves(posB).length,
                  best: { uci: before.best }, cands: before.cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) })) },
        after: { ep: E.winProb(after.cp), epBest: E.winProb(after.cp),
                 cands: after.cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) })),
                 threat: AN.threatGain(C.parseFen(fenAfter)), mate: false },
        move: mv, moveUci: pc.uci, ply: 0,
        isCheck: C.inCheck(C.parseFen(fenAfter)),
        isCapture: !!posB.squares[mv.to] || !!mv.ep,
        seeMove: posB.squares[mv.to] ? Math.round(AN.VAL[Math.abs(posB.squares[mv.to])] * 100) : 0,
        replyTo: after.best,
        posBefore: posB, posAfter: C.parseFen(fenAfter),
        forced: C.legalMoves(posB).length === 1,
        deep: true, isMate: false
      });
    } catch (e) { key = null; }
    const sac = AN.seeGain(posB, mv);
    console.log((key === 'brilliant' ? '★' : '·'), pc.name, '→', key, '(SEE ' + sac + ')');
    if (key === 'brilliant' || key === 'great') {
      cases.push({ game: pc.name, ply: 0, san: C.moveNumber(posB, mv), uci: pc.uci, key: key,
                   see: sac, fenBefore: pc.fen, fenAfter: fenAfter });
    }
  }
  eng.stop();
  fs.writeFileSync(path.join(__dirname, 'brilliant-cases.json'), JSON.stringify(cases, null, 1));
  console.log('\nнайдено случаев:', cases.length);
  for (const c of cases) console.log('  ' + c.san + '  до: ' + c.fenBefore + '  после: ' + c.fenAfter);
})();
