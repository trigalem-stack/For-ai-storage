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
['engine.js', 'ep.js', 'analysis.js'].forEach((f) =>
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
      const before = await eng.search(fens[i], 500, 3);
      const after = await eng.search(fens[i + 1], 500, 3);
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
  eng.stop();
  fs.writeFileSync(path.join(__dirname, 'brilliant-cases.json'), JSON.stringify(cases, null, 1));
  console.log('\nнайдено случаев:', cases.length);
  for (const c of cases) console.log('  ' + c.san + '  до: ' + c.fenBefore + '  после: ' + c.fenAfter);
})();
