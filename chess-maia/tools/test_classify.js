/*
 * Сверка классификатора с эталонным анализатором.
 *
 * В tools/reference-game.json лежит партия на 70 полуходов и разметка,
 * сделанная Stockfish 19 lite (глубина 10) по таблице chess.com:
 * потеря ожидаемых очков 0 / 0.02 / 0.05 / 0.10 / 0.20.
 *
 * Тест играет эти же ходы в приложении (jsdom) и сравнивает ярлыки.
 * Требования (с запасом на то, что наш движок слабее эталонного):
 *   точное совпадение            ≥ 40%
 *   в пределах одной категории   ≥ 60%
 *   «хороший / проблемный»       ≥ 75%
 */
const fs = require('fs');
const path = require('path');
const { JSDOM, VirtualConsole } = require('jsdom');

const data = JSON.parse(fs.readFileSync(path.join(__dirname, 'reference-game.json'), 'utf8'));
const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const dom = new JSDOM(html, { runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html', virtualConsole: new VirtualConsole() });
const w = dom.window;
const d = w.document;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const RANK = { brilliant: 0, great: 1, best: 2, book: 3, excellent: 4, good: 5, inaccuracy: 6, mistake: 7, miss: 7, blunder: 8, forced: 2 };
const CLEAN = (k) => ['best', 'excellent', 'good', 'book', 'brilliant', 'great'].includes(k);
const okBook = (ref, mine) => ref === mine || (mine === 'book' && ['best', 'excellent', 'good'].includes(ref)) ||
  (mine === 'forced' && ref === 'best');

(async () => {
  await sleep(500);
  const app = w.__app;
  const CELL = 56;
  const rect = { left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 };
  d.getElementById('board').getBoundingClientRect = () => rect;
  d.querySelector('.boardzone').getBoundingClientRect = () => rect;
  app.fitBoard();
  app.setBudget(1000);
  await app.waitAnalysis(25000);

  const mine = [];
  for (const uci of data.moves) {
    try { app.moveUci(uci); } catch (e) { break; }
    let mk = null;
    for (let t = 0; t < 16; t++) {
      await sleep(150);
      mk = app.state.marks[app.state.moves.length - 1];
      if (mk && app.state.locked[app.state.moves.length - 1]) break;
    }
    mine.push(mk || '—');
  }

  const n = Math.min(mine.length, data.labels.length);
  let exact = 0, near = 0, bin = 0;
  const rows = [];
  for (let i = 0; i < n; i++) {
    const ref = data.labels[i].label, got = mine[i];
    if (okBook(ref, got)) exact++;
    else if (Math.abs((RANK[ref] ?? 9) - (RANK[got] ?? 9)) <= 1) near++;
    if (CLEAN(ref) === CLEAN(got)) bin++;
    rows.push((okBook(ref, got) ? 'OK  ' : '    ') + i + ' ' + data.labels[i].uci + ' эталон=' + ref + ' у нас=' + got);
  }
  const pct = (x) => Math.round((100 * x) / n);
  console.log(rows.filter((r) => r.startsWith('    ')).join('\n'));
  console.log('— сверка с Stockfish 19 lite: ' + n + ' полуходов');
  console.log('  точное совпадение:        ' + exact + '/' + n + ' (' + pct(exact) + '%)   нужно ≥ 40%');
  console.log('  в пределах категории:     ' + (exact + near) + '/' + n + ' (' + pct(exact + near) + '%)   нужно ≥ 60%');
  console.log('  «хороший / проблемный»:   ' + bin + '/' + n + ' (' + pct(bin) + '%)   нужно ≥ 75%');
  const bad = [];
  if (pct(exact) < 40) bad.push('точное совпадение ' + pct(exact) + '%');
  if (pct(exact + near) < 60) bad.push('в пределах категории ' + pct(exact + near) + '%');
  if (pct(bin) < 75) bad.push('двоичное согласие ' + pct(bin) + '%');
  if (bad.length) { console.log('ПРОБЛЕМЫ: ' + bad.join(', ')); process.exit(1); }
  console.log('сверка пройдена');
  process.exit(0);
})();
