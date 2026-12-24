// Бот Stockfish: на ход человека отвечает ход бота, и он легален.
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
    try { win.localStorage.setItem('maia1900chess.v3.settings.v2', JSON.stringify({ bot: 3, live: 1 })); } catch (e) { }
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
  console.log('settings', JSON.stringify(app.state.settings));
  app.newGame();
  check('бот играет чёрными', app.state.botSide === 'b', String(app.state.botSide));
  app.moveUci('e2e4');
  const t0 = Date.now();
  while (app.state.moves.length < 2 && Date.now() - t0 < 15000) await sleep(100);
  check('бот ответил на ход человека', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);
  check('ход бота — чёрными', app.state.moves.length === 2 && app.state.fens.length === 3 && app.state.moves[1] && app.state.moves[1].uci.length >= 4);
  check('ход человека снова за белыми', app.engine && (w.__app.state.fens[2].split(' ')[1] === 'w'));
  app.undo();
  check('отмена откатывает один полуход (ход бота)', app.state.moves.length === 1, 'ходов=' + app.state.moves.length);
  // после отмены хода бота он не переигрывает сам (ждёт человека)
  await sleep(1200);
  check('после отмены бот ждёт, не переигрывает сам', app.state.moves.length === 1, 'ходов=' + app.state.moves.length);
  app.redo();
  check('«Вернуть» возвращает ход бота', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);
  app.undo(); app.undo();
  check('две отмены — пустая доска', app.state.moves.length === 0, 'ходов=' + app.state.moves.length);
  // «Вернуть» на ход человека: теперь ход за ботом — он должен ответить (раньше зависал)
  app.moveUci('d2d4');
  const tr0 = Date.now();
  while (app.state.moves.length < 2 && Date.now() - tr0 < 15000) await sleep(100);
  app.undo(); app.undo();
  app.redo();
  const tr = Date.now();
  while (app.state.moves.length < 2 && Date.now() - tr < 15000) await sleep(100);
  check('«Вернуть» на ход человека — бот отвечает', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);
  // бот белыми: ходит первым, сразу после новой партии
  app.state.settings.bot = 2; app.state.settings.botw = 1;
  app.newGame();
  const t2 = Date.now();
  while (app.state.moves.length < 1 && Date.now() - t2 < 15000) await sleep(100);
  check('бот белыми ходит первым', app.state.moves.length === 1 && app.state.moves[0].uci.length >= 4, 'ходов=' + app.state.moves.length);
  check('после хода бота очередь человека (чёрными)', !!app.state.fens[1] && app.state.fens[1].split(' ')[1] === 'b', String(app.state.fens[1]));
  // история: разбор партии за раз сохраняет значки, открытие потом показывает их сразу
  app.saveGame();
  app.preAnalyze();
  const t1 = Date.now();
  let hist = [];
  while (Date.now() - t1 < 40000) {
    hist = JSON.parse(w.localStorage.getItem('maia1900chess.history') || '[]');
    if (hist[0] && hist[0].marks && !app.state.thinking) break;
    await sleep(200);
  }
  check('разбор партии завершился', !app.state.thinking && !!(hist[0] && hist[0].marks), 'думает=' + app.state.thinking);
  check('в истории сохранились значки партии', !!(hist[0] && hist[0].marks && hist[0].marks.some((k) => !!k)), JSON.stringify(hist[0] && hist[0].marks));
  app.newGame();
  app.openGame(0);
  check('открытая партия показывает значки сразу', Object.keys(app.state.marks).length > 0, JSON.stringify(app.state.marks));
  console.log(ok ? '\nбот работает' : '\nПРОБЛЕМЫ с ботом');
  w.close();
  process.exit(ok ? 0 : 1);
})();
