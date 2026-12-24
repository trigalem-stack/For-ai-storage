// Партии: имя, удаление в два нажатия, статистика иконками, подписи часов.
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
  await sleep(800);
  const d = w.document, app = w.__app;
  let ok = true;
  const check = (name, cond, extra) => { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) ok = false; };
  const $ = (id) => d.getElementById(id);
  const q = (sel) => d.querySelector(sel);
  const clickAct = (act, i) => { const b = d.querySelector('#histList [data-act="' + act + '"][data-i="' + i + '"]'); if (!b) return false; b.click(); return true; };
  const records = () => JSON.parse(w.localStorage.getItem('maia1900chess.history') || '[]');

  // с ботом белыми: часы подписаны «Бот» и «Вы»
  app.state.settings.bot = 3; app.state.settings.botw = 1;
  app.startTimedGame(300, 0);
  await sleep(200);
  check('с ботом белыми: белые — «Бот»', $('clkW').querySelector('small').textContent === 'Бот', $('clkW').textContent);
  check('с ботом белыми: чёрные — «Вы»', $('clkB').querySelector('small').textContent === 'Вы', $('clkB').textContent);
  app.state.settings.bot = 0;

  // партия с 4 ходами, с часами 3+2 и сохранением вручную
  app.startTimedGame(180, 2);
  app.moveUci('e2e4'); app.moveUci('e7e5'); app.moveUci('g1f3'); app.moveUci('b8c6');
  await sleep(300);
  $('btnHistSave').click();
  await sleep(100);
  check('партия сохранена вручную', records().length === 1, 'записей=' + records().length);
  check('в записи есть статистика точности', !!(records()[0] && records()[0].stats && 'acc' in records()[0].stats));

  // часы: подписи сторон, а не только цифры
  check('подпись белых в часах', $('clkW').querySelector('small') && $('clkW').querySelector('small').textContent === 'Белые');
  check('подпись чёрных в часах', $('clkB').querySelector('small') && $('clkB').querySelector('small').textContent === 'Чёрные');

  // переименование
  check('кнопка «Имя» есть', clickAct('rename', 0));
  check('появилось поле имени', !!$('hnameIn'));
  $('hnameIn').value = 'Дебют по Фролову';
  check('сохранение имени', clickAct('renameOk', 0));
  check('имя записано в партию', records()[0].name === 'Дебют по Фролову', String(records()[0].name));
  check('имя показано в списке', d.querySelector('#histList .hname').textContent === 'Дебют по Фролову');

  // удаление в два нажатия
  check('первое нажатие «Удалить» только спрашивает', clickAct('del', 0) && records().length === 1);
  check('второе нажатие удаляет', clickAct('del', 0) && records().length === 0);

  // статистика: иконки, без слов
  app.state.settings.bot = 0;
  app.startTimedGame(0, 0);
  app.moveUci('e2e4'); app.moveUci('e7e5');
  await sleep(200);
  $('btnHistSave').click();
  await sleep(100);
  // незаконченная партия перед новой сохраняется сама (1), текущая — вручную (2)
  check('сохранена вторая партия', records().length === 2);
  check('кнопка статистики есть', clickAct('stats', 0));
  const body = $('statBody').innerHTML;
  check('статистика открыта', $('statBox').classList.contains('on'));
  check('точность показана', body.indexOf('Точность') >= 0, body.slice(0, 120));
  check('значки в статистике — иконки, не слова', body.indexOf('Значки') < 0 || body.indexOf('bic') >= 0);
  check('в статистике нет слов-названий значков', !/Неточность|Теория|Лучший|Отличный/.test($('statBody').textContent));
  $('statClose').click();
  check('статистика закрывается', !$('statBox').classList.contains('on'));

  // итог: значки иконками
  check('кнопка статистики текущей партии есть', !!$('btnHistStat'));

  console.log(ok ? '\nпартии в порядке' : '\nпартии: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
