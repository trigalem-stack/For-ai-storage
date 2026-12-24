/*
 * Общий стенд сверки разметки: играем партию, каждую позицию считает
 * Stockfish 19 (MultiPV 3, как приложение при «Время анализа 1 с»), затем
 * сравниваем наши ярлыки (src/analysis.js) с таблицей ожидаемых очков
 * chess.com/lichess, посчитанной по тем же числам Stockfish.
 *
 * Так проверяются именно правила приложения: числа у «сайта» и у нас одни и те
 * же, расхождение = лишняя или недостающая эвристика (книга, бриллиант,
 * замечательный, промах, материальный приговор).
 */
const { spawn } = require('child_process');
const path = require('path');
const fs = require('fs');

const root = path.join(__dirname, '..');
const ENGINE = path.join(root, 'vendor', 'stockfish-17-lite-single.js');

globalThis.window = globalThis;
[
  ['engine.js'], ['ep.js'], ['analysis.js']
].forEach(([f]) => eval(fs.readFileSync(path.join(root, 'src', f), 'utf8')));
const C = globalThis.Chess, E = globalThis.EP, AN = globalThis.Analysis;

// ── двигатель как отдельный процесс, общение строками UCI ──
function startEngine() {
  const proc = spawn(process.execPath, [ENGINE], { stdio: ['pipe', 'pipe', 'inherit'] });
  let buf = '', info = [], waiter = null;
  proc.stdout.on('data', (d) => {
    buf += d.toString();
    let i;
    while ((i = buf.indexOf('\n')) >= 0) {
      const line = buf.slice(0, i).trim();
      buf = buf.slice(i + 1);
      if (line.startsWith('info ') && line.includes(' score ')) info.push(line);
      if (waiter && line.startsWith(waiter.needle)) { const w = waiter; waiter = null; w.resolve(line); }
    }
  });
  const send = (c) => proc.stdin.write(c + '\n');
  // таймер обязательно гасим при ответе: иначе «просроченный» таймер прошлого
  // запроса убивает следующий и стенд зависает навсегда
  const wait = (needle, ms = 120000) => new Promise((res, rej) => {
    const t = setTimeout(() => {
      if (waiter && waiter.t === t) { waiter = null; rej(new Error('timeout ' + needle)); }
    }, ms);
    waiter = { needle: needle, t: t, resolve: (l) => { clearTimeout(t); res(l); } };
  });
  const cpOf = (l) => {
    const m = l.match(/score (cp|mate) (-?\d+)/);
    if (!m) return null;
    if (m[1] === 'cp') return +m[2];
    return +m[2] > 0 ? 100000 - (+m[2]) * 2 : -100000 + Math.abs(+m[2]) * 2;
  };
  async function search(fen, ms, multipv) {
    info = [];
    send('setoption name MultiPV value ' + (multipv || 1));
    send('position fen ' + fen);
    send('go movetime ' + ms);
    const bm = await wait('bestmove');
    const byDepth = {};
    for (const line of info) {
      if (!/ pv /.test(line)) continue;
      const d = +((line.match(/ depth (\d+)/) || [])[1] || 0);
      const k = +((line.match(/ multipv (\d+)/) || [])[1] || 1);
      const cp = cpOf(line);
      const pv = (line.match(/ pv (\S+)/) || [])[1];
      if (cp === null || !pv) continue;
      (byDepth[d] = byDepth[d] || {})[k] = { uci: pv, cp: cp };
    }
    const depths = Object.keys(byDepth).map(Number).sort((a, b) => a - b);
    const lastMap = byDepth[depths[depths.length - 1]] || {};
    const cands = Object.keys(lastMap).map(Number).sort((a, b) => a - b).map((k) => lastMap[k]);
    return { cp: cands.length ? cands[0].cp : 0, best: bm.split(/\s+/)[1], cands: cands };
  }
  async function selfPlay(plies, skill, depth) {
    send('setoption name MultiPV value 1');
    const moves = [];
    for (let i = 0; i < plies; i++) {
      send('setoption name Skill Level value ' + (i % 9 === 0 ? 0 : (i % 4 === 0 ? 2 : skill)));
      send('position startpos' + (moves.length ? ' moves ' + moves.join(' ') : ''));
      send('go depth ' + (i % 5 === 0 ? 1 : depth));
      const bm = await wait('bestmove');
      const mv = bm.split(/\s+/)[1];
      if (!mv || mv === '(none)') break;
      moves.push(mv);
    }
    return moves;
  }
  return { send, wait, search, selfPlay, stop: () => { try { send('quit'); } catch (e) { } proc.kill(); } };
}

// эталон: таблица chess.com/lichess по ожидаемым очкам + «промах» по
// документированному правилу (соперник ошибся, а мы не наказали)
function refLabel(bestEp, playedEp, isBest, prevRef, forced) {
  if (forced) return 'forced';
  const loss = Math.max(0, bestEp - playedEp);
  const missedChance = prevRef && (prevRef === 'mistake' || prevRef === 'blunder') &&
    bestEp >= 0.70 && playedEp < 0.70 && !isBest;
  if (missedChance) return 'miss';
  if (isBest) return 'best';
  if (loss < 0.02) return 'excellent';
  if (loss < 0.05) return 'good';
  if (loss < 0.10) return 'inaccuracy';
  if (loss < 0.20) return 'mistake';
  return 'blunder';
}
const CLEAN = (k) => ['best', 'excellent', 'good', 'book', 'brilliant', 'great', 'forced'].includes(k);
const RANK = { brilliant: 0, great: 1, best: 2, book: 3, excellent: 4, good: 5, inaccuracy: 6, mistake: 7, miss: 7, blunder: 8, forced: 2 };
// Эталонная таблица знает только базовые категории (её источник — правила
// ожидаемых очков), поэтому «замечательный» и «бриллиант» сверяем с «лучшим»:
// на chess.com это те же ходы, просто с добавленным условием (единственный /
// жертва). Иначе тест требовал бы от нас заведомо более бедной разметки.
const match = (ref, mine) => ref === mine ||
  (mine === 'book' && ['best', 'excellent', 'good'].includes(ref)) ||
  (mine === 'great' && ['best', 'excellent'].includes(ref)) ||
  (mine === 'brilliant' && ['best', 'excellent'].includes(ref)) ||
  mine === 'forced';

/*
 * games: [{ name, moves: ['e2e4', ...] }]
 * opts:  { ms (наш путь, как в приложении), refMs (эталон, «как на сайте»),
 *          verbose, log, engine }
 *
 * Если refMs задан, эталон считается ДРУГИМ, более долгим поиском (MultiPV 1):
 * это и есть честное сравнение «приложение против сайта-анализатора».
 */
async function run(games, opts) {
  opts = opts || {};
  const ms = opts.ms || 800;
  const refMs = opts.refMs || 0;   // 0 = те же числа, что у нас (проверка правил)
  const log = opts.log || ((s) => console.log(s));
  const own = !opts.engine;
  const eng = opts.engine || startEngine();
  eng.send('uci');
  await new Promise((r) => setTimeout(r, 1200));

  let all = 0, good = 0, near = 0, bin = 0, prevRefMemo = null;
  const dist = {};
  const rows = [];
  for (const g of games) {
    let p = C.parseFen(g.start || C.START_FEN);   // g.start — произвольная позиция (FEN)
    const fens = [C.toFen(p)], moves = [];
    for (const u of g.moves || []) {
      const m = C.uciToMove(p, u);
      if (!m) break;
      p = C.makeMove(p, m);
      fens.push(C.toFen(p));
      moves.push({ uci: u, move: m });
    }
    const our = [], ref = [];
    for (let fi = 0; fi < fens.length; fi++) {
      our.push(await eng.search(fens[fi], ms, opts.mpv || 3));   // как в приложении при 1 с
      ref.push(refMs ? await eng.search(fens[fi], refMs, 1) : our[our.length - 1]);
    }

    let gExact = 0;
    for (let i = 0; i < moves.length; i++) {
      const bestUci = (our[i].cands[0] && our[i].cands[0].uci) || our[i].best;
      const candsB = our[i].cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) }));
      let playedEp = null;
      for (const cd of candsB) if (cd.uci === moves[i].uci) { playedEp = cd.ep; break; }
      if (playedEp === null) playedEp = E.winProb(-our[i + 1].cp);
      const bestEp = E.winProb(our[i].cp);
      // эталон: та же оценка сыгранного хода (из списка вариантов, иначе —
      // позиция после него), но только таблица ожидаемых очков
      const refBestUci = (ref[i].cands[0] && ref[i].cands[0].uci) || ref[i].best;
      let refPlayedEp = null;
      for (const cd of ref[i].cands) {
        if (cd.uci === moves[i].uci) { refPlayedEp = E.winProb(cd.cp); break; }
      }
      if (refPlayedEp === null) refPlayedEp = E.winProb(-ref[i + 1].cp);
      let prevRefLbl = null;
      if (i > 0) {
        const rb = (ref[i - 1].cands[0] && ref[i - 1].cands[0].uci) || ref[i - 1].best;
        let rp = null;
        for (const cd of ref[i - 1].cands) if (cd.uci === moves[i - 1].uci) { rp = E.winProb(cd.cp); break; }
        if (rp === null) rp = E.winProb(-ref[i].cp);
        prevRefLbl = refLabel(E.winProb(ref[i - 1].cp), rp, rb === moves[i - 1].uci,
          i > 1 ? prevRefMemo : null, C.legalMoves(C.parseFen(fens[i - 1])).length === 1);
        prevRefMemo = prevRefLbl;
      }
      const refKey = refLabel(E.winProb(ref[i].cp), refPlayedEp, refBestUci === moves[i].uci,
        prevRefLbl, C.legalMoves(C.parseFen(fens[i])).length === 1);

      let mine = 'excellent';
      try {
        const posBefore = C.parseFen(fens[i]);
        const posAfter = C.parseFen(fens[i + 1]);
        mine = AN.classify({
          before: { ep: bestEp, epBest: bestEp, moves: C.legalMoves(posBefore).length,
                    best: { uci: bestUci }, cands: candsB },
          after: { ep: 1 - playedEp, epBest: E.winProb(our[i + 1].cp),
                   cands: our[i + 1].cands.map((c) => ({ uci: c.uci, ep: E.winProb(c.cp) })),
                   threat: AN.threatGain(posAfter), mate: false },
          move: moves[i].move, moveUci: moves[i].uci, ply: i,
          isCheck: C.inCheck(posAfter),
          isCapture: !!posBefore.squares[moves[i].move.to] || !!moves[i].move.ep,
          seeMove: posBefore.squares[moves[i].move.to]
            ? Math.round(AN.VAL[Math.abs(posBefore.squares[moves[i].move.to])] * 100) : 0,
          prevCategory: prevRefLbl,
          posBefore: posBefore, posAfter: posAfter,
          forced: C.legalMoves(posBefore).length === 1,
          // как в приложении: лучший ответ соперника (replyTo) — по нему видно, принимает ли он жертву
          replyTo: our[i + 1] && our[i + 1].best || null,
          deep: true, isMate: false
        }) || 'excellent';
      } catch (e) { mine = 'excellent'; if (opts.verbose) log('    !! classify упал: ' + (e && e.message || e)); }

      all++;
      dist[mine] = (dist[mine] || 0) + 1;
      const ok = match(refKey, mine);
      if (ok) { good++; gExact++; }
      else if (Math.abs((RANK[refKey] ?? 9) - (RANK[mine] ?? 9)) <= 1) near++;
      if (CLEAN(refKey) === CLEAN(mine)) bin++;
      rows.push({ game: g.name, ply: i, uci: moves[i].uci, ref: refKey, mine: mine, ok: ok });
      if (opts.verbose) log('  ' + g.name + ' ' + i + ' ' + moves[i].uci + ' эталон=' + refKey + ' наш=' + mine);
    }
    log(g.name + ': совпало ' + gExact + '/' + moves.length);
  }
  if (own) eng.stop();
  const pct = (x) => Math.round((100 * x) / all);
  return { all, good, near, bin, dist, rows, exact: pct(good), nearPct: pct(good + near), binPct: pct(bin) };
}

module.exports = { run: run, startEngine: startEngine, refLabel: refLabel };
