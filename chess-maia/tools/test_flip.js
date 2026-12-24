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
// поворот стартует после анимации хода (speed + 40 мс) и длится до 600 мс: ждём с запасом
const waitTurn = async () => { await sleep(700); };
(async () => {
  await sleep(1000);
  const app = w.__app;
  let ok = true;
  const check = (name, cond, extra) => { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) ok = false; };
  check('приложение запустилось', !!app);
  if (!app) process.exit(1);

  // 1. вдвоём: доска стоит на месте; после хода белых фигуры повёрнуты к чёрным, после хода чёрных — обратно
  app.state.settings.bot = 0;
  app.newGame();
  app.moveUci('e2e4'); await waitTurn();
  check('вдвоём: после хода белых фигуры повёрнуты к чёрным', app.turned() === true && w.document.getElementById('board').classList.contains('turned'));
  check('вдвоём: доска (flipped) не переворачивается', app.state.flipped === false, 'flipped=' + app.state.flipped);
  app.moveUci('e7e5'); await waitTurn();
  check('вдвоём: после хода чёрных фигуры снова к белым', app.turned() === false && !w.document.getElementById('board').classList.contains('turned'));

  // 2. игра с ботом: ничего не поворачивается
  app.state.settings.bot = 3; app.state.settings.botw = 0;
  app.newGame();
  app.moveUci('e2e4'); await waitTurn();
  const t0 = Date.now();
  while (app.state.moves.length < 2 && Date.now() - t0 < 15000) await sleep(100);
  check('с ботом: ход бота сделан', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);
  check('с ботом: фигуры не поворачиваются', app.turned() === false && app.state.flipped === false);

  // 3. анализ позиции: ничего не поворачивается
  app.state.settings.bot = 0;
  app.newGame();
  app.enterEdit();
  app.moveUci('e2e4'); await waitTurn();
  check('в анализе ход сделан', app.state.moves.length === 1, 'ходов=' + app.state.moves.length);
  check('в анализе фигуры не поворачиваются', app.turned() === false);

  // 4. часы вдвоём: стоят по сторонам доски (белые внизу), поворачиваются вместе с фигурами
  app.state.settings.bot = 0;
  app.startTimedGame(180, 0);
  await sleep(150);
  const rowTop = w.document.getElementById('clockrow'), rowBot = w.document.getElementById('clockBot');
  const cW = w.document.getElementById('clkW'), cB = w.document.getElementById('clkB');
  check('часы: белые внизу, чёрные вверху', rowBot.contains(cW) && rowTop.contains(cB));
  app.moveUci('e2e4'); await waitTurn();
  check('часы: после хода белых оба окна повёрнуты к чёрным', cB.classList.contains('turned') && cW.classList.contains('turned'));
  check('часы переставились: внизу тот, чей ход (чёрные), вверху белые', rowBot.contains(cB) && rowTop.contains(cW));
  // 5. отмена/возврат: один полуход, фигуры и часы к тому, кто ходит
  app.undo(); await waitTurn();
  check('отмена хода: ходов 0 и фигуры к белым', app.state.moves.length === 0 && app.turned() === false && !cB.classList.contains('turned'),
    'ходов=' + app.state.moves.length);
  app.redo(); await waitTurn();
  check('возврат хода: ход сделан, фигуры к чёрным', app.state.moves.length === 1 && app.turned() === true,
    'ходов=' + app.state.moves.length);

  console.log(ok ? '\nповорот фигур и часов работает' : '\nповорот: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
