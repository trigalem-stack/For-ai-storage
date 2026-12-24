// Значки: в каждой партии по 12 ходов разные дебюты; каждый ход получает значок,
// в том числе после отмены и возврата. Тест на тестовом движке (логика разметки та же).
// Движок — тот же малый UCI-движок, что в test_ui (в jsdom настоящий Stockfish не запускается).
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try { ({ JSDOM, VirtualConsole } = require('jsdom')); } catch (e) {
  console.log('jsdom не установлен — пропускаем тест бота'); process.exit(0);
}
const htmlFile = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const FAKE_SF = `document.currentScript._exports = function (cfg) {
  var fen = null, mpv = 1;
  function out(l) { setTimeout(function () { cfg.listener(l); }, 0); }
  cfg.ccall = function (name, r, t, args) {
    var cmd = String((args && args[0]) || '');
    if (cmd === 'uci') { out('id name FakeSF'); out('uciok'); }
    else if (cmd === 'isready') out('readyok');
    else if (cmd.indexOf('setoption name MultiPV value') === 0) mpv = +cmd.split(' ').pop();
    else if (cmd.indexOf('position fen ') === 0) fen = cmd.slice(13);
    else if (cmd.indexOf('go') === 0) {
      var C = window.Chess, pos = C.parseFen(fen), ms = C.legalMoves(pos), n = Math.min(mpv, ms.length);
      if (!ms.length) { out('info depth 0 score cp 0 multipv 1 pv none'); out('bestmove (none)'); return; }
      for (var i = 0; i < n; i++) out('info depth 4 score cp 0 multipv ' + (i + 1) + ' pv ' + C.moveToUci(ms[i]));
      out('bestmove ' + C.moveToUci(ms[ms.length - 1]));
    }
  };
  return Promise.resolve(cfg);
};
/*${' '.repeat(6000)}*/`;
const SLOW = FAKE_SF.replace('cfg.listener(l); }, 0)', 'cfg.listener(l); }, 250)');
const html = htmlFile.replace(/(<script type="text\/plain" id="sfsrc">)[\s\S]*?(<\/script>)/, (m, a, b) => a + SLOW + b);
const vc = new VirtualConsole();
const dom = new JSDOM(html, {
  runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://localhost/index.html', virtualConsole: vc,
  beforeParse(win) {
    try { win.localStorage.setItem('maia1900chess.v3.settings.v2', JSON.stringify({ bot: 0, live: 1 })); } catch (e) { }
  }
});
const w = dom.window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const GAMES = [
  ['e2e4','e7e5','g1f3','b8c6','f1b5','a7a6','b5a4','g8f6','e1g1','f8e7','f1e1','b7b5'],   // испанская
  ['e2e4','c7c5','g1f3','d7d6','d2d4','c5d4','f3d4','g8f6','b1c3','a7a6','f1e2','e7e5'],   // сицилианская
  ['d2d4','d7d5','c2c4','e7e6','b1c3','g8f6','c1g5','f8e7','e2e3','e8g8','g1f3','b8d7'],   // ферзевый гамбит
  ['e2e4','d7d5','e4d5','d8d5','b1c3','d5a5','d2d4','c7c6','g1f3','c8g4','f1e2','e7e6'],   // скандинавская
];
(async () => {
  await sleep(800);
  const app = w.__app;
  let ok = true, total = 0, missing = 0;
  const check = (name, cond, extra) => { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) ok = false; };
  if (!app) { console.log('FAIL приложение не загрузилось'); process.exit(1); }
  const S = app.state;
  const full = (fen) => { const a = S.analysis[fen]; return !!(a && a.full && a.maia && !a.quick); };
  // ход считается готовым, когда разобраны позиции до и после него и значок стоит
  const plyReady = (i) => full(S.fens[i]) && full(S.fens[i + 1]) && !!S.marks[i];
  const notReady = () => { const r = []; for (let i = 0; i < S.moves.length; i++) if (!plyReady(i)) r.push(i); return r; };
  async function waitAll(ms) {
    const t0 = Date.now();
    while (notReady().length && Date.now() - t0 < ms) await sleep(120);
    return notReady();
  }
  S.settings.bot = 0; S.settings.anim = 0;
  for (let g = 0; g < GAMES.length; g++) {
    app.newGame();
    const seq = GAMES[g];
    let gameBad = [];
    // быстрая игра: ходы идут подряд, пока расчёт предыдущей позиции ещё не закончен
    for (let k = 0; k < seq.length; k++) { app.moveUci(seq[k]); await sleep(90); }
    const left0 = await waitAll(12000);
    total += seq.length;
    if (left0.length) { gameBad.push('plies без значка: ' + left0.join(',')); missing += left0.length; }
    check('партия ' + (g + 1) + ': 12 ходов, значки на всех полуходах', gameBad.length === 0,
      gameBad.length ? gameBad.join('; ') : seq.length + ' ходов');
    // отмена и возврат: значки возвращаются сами
    for (let k = 0; k < 6; k++) app.undo();
    await sleep(60);
    const afterUndo = await waitAll(9000);
    check('партия ' + (g + 1) + ': после 6 отмен значки на оставшихся ходах', afterUndo.length === 0,
      afterUndo.length ? 'нет на plies ' + afterUndo.join(',') : 'ходов=' + S.moves.length);
    for (let k = 0; k < 6; k++) app.redo();
    await sleep(60);
    const afterRedo = await waitAll(9000);
    check('партия ' + (g + 1) + ': после 6 возвратов значки на всех ходах', afterRedo.length === 0,
      afterRedo.length ? 'нет на plies ' + afterRedo.join(',') : 'ходов=' + S.moves.length);
    // по одной отмене: каждый шаг — один полуход
    app.undo(); await sleep(60);
    check('партия ' + (g + 1) + ': одна отмена — один полуход', S.moves.length === seq.length - 1, 'ходов=' + S.moves.length);
    app.redo(); await sleep(60);
    await waitAll(9000);
  }
  check('все ходы всех партий получили значок', missing === 0, 'пропусков=' + missing + ' из ' + total + ' ходов');
  console.log(ok ? '\nзначки на всех ходах работают' : '\nзначки: есть пропуски');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
