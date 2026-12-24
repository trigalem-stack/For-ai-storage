// Доска вдвоём: переворачивается после хода; в игре с ботом и в анализе — нет.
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
const html = htmlFile.replace(/(<script type="text\/plain" id="sfsrc">)[\s\S]*?(<\/script>)/, (m, a, b) => a + FAKE_SF + b);
const vc = new VirtualConsole();
const dom = new JSDOM(html, {
  runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://localhost/index.html', virtualConsole: vc,
  beforeParse(win) {
    try { win.localStorage.setItem('maia1900chess.v3.settings.v2', JSON.stringify({ bot: 0, live: 1 })); } catch (e) { }
  }
});
const w = dom.window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
(async () => {
  await sleep(1000);
  const app = w.__app;
  let ok = true;
  const check = (name, cond, extra) => { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) ok = false; };
  check('приложение запустилось', !!app);
  if (!app) process.exit(1);

  // 1. вдвоём: после хода белых доска повёрнута к чёрным, после хода чёрных — обратно
  app.state.settings.bot = 0;
  app.newGame();
  app.state.flipped = false;
  app.moveUci('e2e4');
  check('вдвоём: после хода белых доска повёрнута к чёрным', app.state.flipped === true, 'flipped=' + app.state.flipped);
  app.moveUci('e7e5');
  check('вдвоём: после хода чёрных доска снова к белым', app.state.flipped === false, 'flipped=' + app.state.flipped);

  // 2. игра с ботом: доска не поворачивается
  app.state.settings.bot = 3; app.state.settings.botw = 0;
  app.newGame();
  app.state.flipped = false;
  app.moveUci('e2e4');
  const t0 = Date.now();
  while (app.state.moves.length < 2 && Date.now() - t0 < 15000) await sleep(100);
  check('с ботом: ход бота сделан', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);
  check('с ботом: доска не поворачивается', app.state.flipped === false, 'flipped=' + app.state.flipped);

  // 3. анализ позиции: доска не поворачивается
  app.state.settings.bot = 0;
  app.newGame();
  app.enterEdit();
  app.state.flipped = false;
  app.moveUci('e2e4');
  check('в анализе ход сделан', app.state.moves.length === 1, 'ходов=' + app.state.moves.length);
  check('в анализе доска не поворачивается', app.state.flipped === false, 'flipped=' + app.state.flipped);

  console.log(ok ? '\nповорот доски работает' : '\nповорот доски: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
