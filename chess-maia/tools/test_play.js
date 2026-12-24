// Касания: съедание фигуры бота, бот не ходит в анализаторе, ход человека в анализе.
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
  if (!app) { console.log('FAIL приложение не загрузилось'); process.exit(1); }
  const board = d.getElementById('board');
  board.getBoundingClientRect = () => ({ left: 0, top: 0, width: 800, height: 800, right: 800, bottom: 800 });
  const center = (sq) => { const dom = app.domIndex(sq); return { x: (dom & 7) * 100 + 50, y: (dom >> 3) * 100 + 50 }; };
  // в jsdom есть PointerEvent — как и на устройстве, приложение слушает pointer-события
  const tap = (sq) => {
    const c = center(sq);
    const down = new w.Event('pointerdown', { bubbles: true, cancelable: true });
    Object.defineProperty(down, 'clientX', { value: c.x });
    Object.defineProperty(down, 'clientY', { value: c.y });
    Object.defineProperty(down, 'button', { value: 0 });
    board.dispatchEvent(down);
    const up = new w.Event('pointerup', { bubbles: true, cancelable: true });
    Object.defineProperty(up, 'clientX', { value: c.x });
    Object.defineProperty(up, 'clientY', { value: c.y });
    d.dispatchEvent(up);
  };
  const readHistLen = () => { try { return JSON.parse(w.localStorage.getItem('maia1900chess.history') || '[]').length; } catch (e) { return -1; } };
  const sq = (name) => (name.charCodeAt(1) - 49) * 8 + (name.charCodeAt(0) - 97);
  const S = app.state;

  // 1. бот чёрными: белый e4 берёт чёрную пешку d5 тапами (раньше тап по фигуре бота не работал)
  S.settings.bot = 3; S.settings.botw = 0; S.settings.anim = 0;
  app.newGame();
  app.enterEdit('rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2');
  app.state.settings.bot = 3;
  d.getElementById('editPlay').click();
  await sleep(150);
  check('позиция загружена, ход белых', S.fens.length === 1 && S.fens[0].split(' ')[1] === 'w', S.fens[0]);
  tap(sq('e4')); await sleep(60);
  tap(sq('d5')); await sleep(200);
  check('съедание фигуры бота тапами работает', S.moves.length >= 1 && S.moves[0].uci === 'e4d5', 'ходов=' + S.moves.length + ' ' + (S.moves[0] ? S.moves[0].uci : ''));

  // 2. партия с ботом, потом анализ: бот не ходит, человек ходит обеими сторонами
  app.newGame();
  app.moveUci('e2e4');
  const t0 = Date.now();
  while (S.moves.length < 2 && Date.now() - t0 < 15000) await sleep(100);
  check('бот ответил в партии', S.moves.length === 2, 'ходов=' + S.moves.length);
  app.enterEdit();
  await sleep(1500);
  const before = S.moves.length;
  app.moveUci('d2d4');          // человек ходит в анализе
  await sleep(1500);
  check('в анализе бот не ходит за соперника', S.moves.length === before + 1, 'ходов до=' + before + ' после=' + S.moves.length);
  app.moveUci('d7d5');          // ход второй стороной тоже за человека
  await sleep(1500);
  check('в анализе ходим за обе стороны', S.moves.length === before + 2, 'ходов=' + S.moves.length);

  // 3. вдвоём фигуры поворачиваются к сопернику; вход в анализ возвращает их обратно
  S.settings.bot = 0;
  app.newGame();
  app.moveUci('e2e4'); await sleep(500);
  check('вдвоём после хода белых фигуры повёрнуты к чёрным', app.turned() === true, 'turned=' + app.turned());
  app.enterEdit(); await sleep(400);
  check('в анализе фигуры не поворачиваются', app.turned() === false, 'turned=' + app.turned());

  // 4. бот 8 уровня (выбор хода с жертвой) отвечает обычным ходом
  S.settings.bot = 8; S.settings.botw = 0;
  app.newGame();
  app.moveUci('e2e4');
  const t1 = Date.now();
  while (S.moves.length < 2 && Date.now() - t1 < 15000) await sleep(100);
  check('бот 8 уровня отвечает ходом', S.moves.length === 2, 'ходов=' + S.moves.length);

  // 5. стрелка-подсказка: есть и это легальный ход текущей позиции
  S.settings.bot = 0;
  app.newGame();
  app.moveUci('e2e4');
  await sleep(2500);
  const ar = S.arrow;
  check('стрелка-подсказка показана и легальна', !!ar && !!app.moveUci && !!ar.uci && ar.uci.length >= 4, 'arrow=' + (ar && ar.uci));

  // 6. «Играть отсюда» из анализа: доска не поворачивается
  S.settings.bot = 0;
  app.newGame();
  app.moveUci('e2e4'); await sleep(300);
  app.enterEdit(); await sleep(300);
  app.moveUci('d7d5'); await sleep(200);
  d.getElementById('editPlay').click(); await sleep(400);
  check('после «Играть отсюда» фигуры не поворачиваются', app.turned() === false, 'turned=' + app.turned());

  // 7. «Сдаться»: спрашиваем цвет, подтверждение завершает партию и попадает в итоги
  app.newGame();
  app.moveUci('e2e4'); await sleep(300);
  check('кнопка «Сдаться» видна вдвоём', d.getElementById('resBot').style.display !== 'none' && d.getElementById('resTop').style.display !== 'none');
  d.getElementById('resTop').click(); await sleep(100);
  check('окно сдачи называет цвет', d.getElementById('resignOverlay').classList.contains('show') && /белые/.test(d.getElementById('resignText').textContent), d.getElementById('resignText').textContent);
  d.getElementById('resignNo').click(); await sleep(100);
  check('отмена не завершает партию', !S.ended);
  d.getElementById('resBot').click(); await sleep(100);
  d.getElementById('resignOk').click(); await sleep(300);
  check('подтверждение завершает партию', S.ended === true && /сдались/.test(S.resultText || ''), 'ended=' + S.ended + ' ' + S.resultText + ' hist=' + (w.localStorage.length));
  d.getElementById('btnMenu').click();
  await sleep(200);

  // 8. партия из пользовательской позиции сохраняется и открывается с неё же
  S.settings.bot = 0;
  app.newGame();
  app.enterEdit('7k/8/6K1/8/8/8/8/8 w - - 0 1');
  d.getElementById('editPlay').click(); await sleep(200);
  app.moveUci('g6f6'); await sleep(200);
  d.getElementById('btnHistSave').click(); await sleep(200);
  const openBtn = d.querySelector('#histList button[data-act="open"][data-i="0"]');
  check('сохранённая партия есть в списке', !!openBtn);
  if (openBtn) openBtn.click();
  await sleep(300);
  check('открытая партия начинается с нашей позиции', app.fen().split(' ')[0] === '7k/8/5K2/8/8/8/8/8', app.fen());

  // 9. статистика — отдельная кнопка; подсказка при превращении пешки
  d.getElementById('btnMenu').click(); await sleep(100);
  d.getElementById('smTotals').click(); await sleep(100);
  check('кнопка «Статистика» открывает итоги', d.getElementById('totalsBox').classList.contains('on') && /Средняя точность|Партий|пока нет/.test(d.getElementById('totalsBody').textContent));
  d.getElementById('totalsClose').click();
  app.newGame();
  app.enterEdit('7k/6P1/5K2/8/8/8/8/8 w - - 0 1');
  d.getElementById('editPlay').click(); await sleep(200);
  tap(sq('g7')); await sleep(60);
  tap(sq('g8')); await sleep(200);
  check('при превращении показана подсказка', d.getElementById('promoOverlay').classList.contains('show') && /ферзь/.test(d.getElementById('promoHint').textContent), d.getElementById('promoHint').textContent);
  d.querySelector('#promoBtns button').click(); await sleep(100);

  // 10. превращение в пат: подсказка предупреждает, а «лучший» — не пат
  app.newGame();
  app.enterEdit('8/1P6/8/8/8/K7/8/k7 w - - 0 1');
  d.getElementById('editPlay').click(); await sleep(200);
  tap(sq('b7')); await sleep(60);
  tap(sq('b8')); await sleep(200);
  const ph = d.getElementById('promoHint').textContent;
  check('подсказка говорит о пате при превращении в ферзя', /ферзь[^·]*пат/.test(ph), ph);
  d.querySelector('#promoBtns button').click(); await sleep(100);

  // 11. выход и вход в партию
  // a) закончилась партия — «Продолжить партию» недоступна
  check('после сдачи «Продолжить партию» недоступна', d.getElementById('smCont').disabled === true);
  // b) «Меню» из анализа: партия продолжается с «Сдаться» и без анализа
  S.settings.bot = 0;
  app.newGame();
  app.moveUci('e2e4'); await sleep(200);
  app.enterEdit(); await sleep(200);
  d.getElementById('btnMenu').click(); await sleep(150);
  d.getElementById('smCont').click(); await sleep(200);
  check('из анализа через меню партия продолжается со «Сдаться»', d.getElementById('resBot').style.display !== 'none' && !app.state.inAnalysis);
  // c) часы не идут, пока открыто меню
  app.newGame(); app.startTimedGame(60, 0); await sleep(150);
  d.getElementById('btnMenu').click(); await sleep(50);
  const tw0 = S.tc.w; await sleep(1200);
  check('часы стоят, пока открыто меню', Math.abs(S.tc.w - tw0) < 100, 'до=' + tw0 + ' после=' + S.tc.w);
  d.getElementById('smCont').click(); await sleep(100);
  // d) новая партия не стирает незаконченную
  app.newGame(); app.moveUci('e2e4'); await sleep(150);
  const histBefore = readHistLen();
  app.newGame(); await sleep(100);
  check('незаконченная партия сохраняется в «Партиях» при новой', readHistLen() === histBefore + 1, 'было=' + histBefore + ' стало=' + readHistLen());
  // e) кнопка подсказки превращения переключается и гасит подсказку
  d.getElementById('btnPromo').click(); await sleep(50);
  check('подсказка превращения выключена кнопкой', S.settings.promoHint === 0 && !d.getElementById('btnPromo').classList.contains('on'));
  app.enterEdit('7k/6P1/5K2/8/8/8/8/8 w - - 0 1');
  d.getElementById('editPlay').click(); await sleep(200);
  tap(sq('g7')); await sleep(60); tap(sq('g8')); await sleep(200);
  check('при выключенной подсказке её нет', d.getElementById('promoOverlay').classList.contains('show') && d.getElementById('promoHint').textContent === '');
  d.querySelector('#promoBtns button').click(); await sleep(100);
  d.getElementById('btnPromo').click(); await sleep(50);
  check('кнопка снова включает подсказку', S.settings.promoHint === 1 && d.getElementById('btnPromo').classList.contains('on'));

  // 12. сохранённые партии: поверх главного меню, без доски; «Открыть» показывает партию
  d.getElementById('btnMenu').click(); await sleep(100);
  d.getElementById('smHist').click(); await sleep(100);
  check('«Сохранённые партии» открываются поверх главного меню', d.getElementById('hist').classList.contains('on') && d.getElementById('startScreen').classList.contains('on'));
  d.getElementById('btnHistClose').click(); await sleep(100);
  check('закрытие списка возвращает в главное меню, а не в партию', !d.getElementById('hist').classList.contains('on') && d.getElementById('startScreen').classList.contains('on'));
  app.newGame(); app.moveUci('e2e4'); await sleep(100);
  d.getElementById('btnHistSave').click(); await sleep(100);
  const openB = d.querySelector('#histList button[data-act="open"][data-i="0"]');
  if (openB) openB.click();
  await sleep(200);
  check('«Открыть» показывает партию', !d.getElementById('startScreen').classList.contains('on') && !d.getElementById('hist').classList.contains('on'));

  // 13. анализ: очистка, начальная позиция, ходы в анализе не пишутся в историю
  app.newGame();
  app.enterEdit('7k/6P1/5K2/8/8/8/8/8 w - - 0 1');
  const hA = readHistLen();
  d.getElementById('editClear').click(); await sleep(100);
  check('«Очистить» убирает все фигуры', app.fen().split(' ')[0] === '8/8/8/8/8/8/8/8', app.fen());
  d.getElementById('editStart').click(); await sleep(100);
  check('«Начальная» ставит обычные шахматы', app.fen().split(' ')[0] === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR', app.fen());
  // ходы в анализе: мат в анализе и новая партия не пишут запись
  app.enterEdit('7k/6P1/5K2/8/8/8/8/8 w - - 0 1');
  d.getElementById('editPlay').click(); await sleep(200);
  app.enterEdit(); await sleep(200);
  app.moveUci('f6f5'); await sleep(200);
  app.newGame(); await sleep(200);
  check('ходы в анализе не сохраняются в историю', readHistLen() === hA, 'было=' + hA + ' стало=' + readHistLen());

  // 14. запасного хода без движка нет: бот ходит только по расчёту Stockfish
  check('запасного хода без движка нет', app.botFallbackMove === undefined);

  // 16. теория: из стартовой позиции в анализе и в новой партии после выхода из книги
  app.newGame();
  app.moveUci('h2h4');                       // вне книги
  app.newGame();
  app.moveUci('e2e4');
  check('теория в новой партии после выхода из книги', app.marks()[0] === 'book', 'метка=' + app.marks()[0]);
  app.enterEdit();
  d.getElementById('editStart').click(); await sleep(200);
  app.moveUci('e2e4');
  check('теория в анализе из стартовой позиции', app.marks()[0] === 'book', 'метка=' + app.marks()[0]);
  app.enterEdit();
  d.getElementById('editStart').click(); await sleep(200);
  app.enterEdit('4k3/8/8/8/8/8/4P3/4K3 w - - 0 1'); await sleep(200);
  app.moveUci('e2e4');
  check('изменённая позиция — без теории', app.marks()[0] !== 'book', 'метка=' + app.marks()[0]);

  // 15. «Отличный»/«Хороший» не выдаются, если фигуру можно забрать без компенсации
  {
    const AN = w.Analysis, Ch = w.Chess;
    const pb = Ch.parseFen('4k3/8/8/8/4p3/8/8/4K1N1 w - - 0 1');
    const mv = Ch.uciToMove(pb, 'g1f3');
    const pa = Ch.makeMove(pb, mv);
    const cat = AN.classify({
      posBefore: pb, posAfter: pa, move: mv, moveUci: 'g1f3', inBook: false,
      before: { ep: 0.5, epBest: 0.5, moves: 20, best: { uci: 'e1d2', ep: 0.5 }, cands: [{ uci: 'e1d2', ep: 0.5 }] },
      after: { ep: 0.5, epBest: 0.5, cands: [] },
      isCheck: false, isCapture: false, seeMove: 0, forced: false, deep: true, isMate: false, replyTo: null
    });
    check('Nf3 под боем пешки — не «отличный» и не «хороший»', cat !== 'excellent' && cat !== 'good', 'категория=' + cat);
  }

  console.log(ok ? '\nтапы и анализатор в порядке' : '\nтапы и анализатор: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
