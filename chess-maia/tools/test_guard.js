// Бот: нельзя ходить за него и во время его хода; время партии сохраняется в записи.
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

  // бот чёрными: фигуры бота недоступны
  app.state.settings.bot = 3; app.state.settings.botw = 0;
  app.newGame();
  check('чёрная пешка бота не ходит', app.tryMove(52, 36) === false);
  check('белая пешка ходит', app.tryMove(12, 28) === true, 'ходов=' + app.state.moves.length);
  // сразу после хода человека ход за ботом: ни одна фигура человека не ходит
  check('во время хода бота человек не ходит', app.tryMove(11, 27) === false);
  const t0 = Date.now();
  while (app.state.moves.length < 2 && Date.now() - t0 < 15000) await sleep(100);
  check('бот ответил', app.state.moves.length === 2, 'ходов=' + app.state.moves.length);

  // запись партии хранит режим и время (без часов — clock: null)
  app.saveGame();
  await sleep(50);
  let rec = null;
  for (let i = 0; i < w.localStorage.length; i++) {
    try { const v = JSON.parse(w.localStorage.getItem(w.localStorage.key(i))); if (Array.isArray(v) && v[0] && v[0].moves) rec = v[0]; } catch (e) { }
  }
  check('в записи есть режим', !!rec && rec.bot === 3, rec ? JSON.stringify({ bot: rec.bot, clock: rec.clock }) : 'нет записи');
  check('в записи есть поле времени', !!rec && rec.clock === null, rec ? String(rec.clock) : '');

  // значок появляется сам, без отмены и возврата
  app.state.settings.bot = 0;
  app.newGame();
  app.moveUci('h2h3');   // не теория: значок ждёт расчёта
  const t1 = Date.now();
  while (app.state.marks[0] === undefined && Date.now() - t1 < 12000) await sleep(100);
  const markAt = Date.now() - t1;
  check('разметка хода появилась', app.state.marks[0] !== undefined, String(app.state.marks[0]));
  const tb = Date.now();
  while (!w.document.querySelector('#board .sq .mk') && Date.now() - tb < 3000) await sleep(100);
  check('значок появился на доске без отмены и возврата', !!w.document.querySelector('#board .sq .mk'),
    'разметка через ' + markAt + ' мс, значок на доске ' + (!!w.document.querySelector('#board .sq .mk') ? 'есть' : 'нет'));

  console.log(ok ? '\nбот и время в порядке' : '\nбот и время: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
