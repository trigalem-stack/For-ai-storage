/*
 * Проверка меню, контроля времени, копирования FEN и итога партии:
 * собранный index.html грузится в jsdom, дальше — те же действия, что и пальцем.
 *
 *   npm i jsdom && node tools/test_menu.js
 */
'use strict';
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try { ({ JSDOM, VirtualConsole } = require('jsdom')); }
catch (e) { console.log('jsdom не установлен — пропускаем (npm i jsdom)'); process.exit(0); }

const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const errors = [];
const vc = new VirtualConsole();
vc.on('jsdomError', (e) => errors.push('jsdomError: ' + e.message));
vc.on('error', (...a) => errors.push('console.error: ' + a.join(' ')));
const dom = new JSDOM(html, {
  runScripts: 'dangerously', pretendToBeVisual: true, url: 'https://chess.local/index.html', virtualConsole: vc
});
const w = dom.window;
// звук в jsdom не проигрываем (нет медиа)
try { dom.window.HTMLMediaElement.prototype.play = function () { return Promise.resolve(); }; } catch (e) { }
const d = w.document;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// jsdom не считает раскладку — задаём размер доски и тапаем как палец
const CELL = 56;
const RECT = { left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 };
function stubLayout() {
  d.getElementById('board').getBoundingClientRect = () => RECT;
  d.querySelector('.boardzone').getBoundingClientRect = () => RECT;
}
function tapSq(sq) {
  const idx = w.__app.domIndex(sq);
  const x = ((idx & 7) + 0.5) * CELL, y = ((idx >> 3) + 0.5) * CELL;
  const type = typeof w.PointerEvent === 'function' ? 'pointerdown' : 'mousedown';
  const ev = new w.MouseEvent(type, { clientX: x, clientY: y, bubbles: true, cancelable: true, button: 0 });
  d.getElementById('board').dispatchEvent(ev);
}

let fails = 0;
function ok(cond, name, extra) {
  if (cond) console.log('OK   ' + name + (extra ? ' — ' + extra : ''));
  else { console.log('ФЕЙЛ ' + name + (extra ? ' — ' + extra : '')); fails++; }
}

(async function () {
  await sleep(600);
  const app = w.__app;
  stubLayout();
  app.fitBoard();
  ok(!!app, 'приложение загрузилось');

  // ── главный экран ──
  ok(d.getElementById('startScreen').classList.contains('on'), 'при запуске открыт главный экран');
  d.getElementById('btnNew').click();
  ok(d.getElementById('startScreen').classList.contains('on'), '«Новая» возвращает в главное меню');
  d.getElementById('smNew').click();
  ok(d.getElementById('menuOverlay').classList.contains('show') &&
     d.getElementById('startScreen').classList.contains('on'),
    'из главного меню открывается выбор времени');
  const chips = d.querySelectorAll('#menuTimes button');
  ok(chips.length >= 10, 'в меню есть все контроли времени', chips.length + ' вариантов');

  // выбор 5+3 и старт
  let idx = -1;
  for (let i = 0; i < chips.length; i++) if (chips[i].textContent === '5+3') idx = i;
  chips[idx].click();
  d.getElementById('menuStart').click();
  const S = app.state;
  ok(!d.getElementById('startScreen').classList.contains('on'), 'после старта главный экран закрыт');
  ok(S.tc && S.tc.on && S.tc.base === 300000 && S.tc.inc === 3000, 'часы 5+3 включились',
    JSON.stringify({ base: S.tc && S.tc.base, inc: S.tc && S.tc.inc }));
  ok(d.getElementById('clockrow').classList.contains('on'), 'часы видны в шапке');
  ok(d.getElementById('clkW').lastChild.textContent === '5:00', 'белым показано 5:00', d.getElementById('clkW').textContent);

  // ── прибавка времени после хода ──
  app.moveUci('e2e4');
  ok(S.tc.w > 300000, 'после хода белым начислена прибавка', 'w=' + Math.round(S.tc.w));

  // ── сворачивание приложения сохраняет партию ──
  try { w.localStorage.removeItem('maia1900chess.v3'); } catch (e) { /* ignore */ }
  app.flush();
  let snap = null;
  try { snap = JSON.parse(w.localStorage.getItem('maia1900chess.v3') || 'null'); } catch (e) { snap = null; }
  ok(snap && snap.fens && snap.fens.length === 2, 'при сворачивании партия записана',
    snap ? 'ходов ' + (snap.moves || []).length : 'нет записи');
  ok(snap && snap.tc && snap.tc.on, 'в записи есть часы', snap && snap.tc ? String(snap.tc.base) : '—');

  // ── FEN в буфер ──
  let copied = null;
  try {
    Object.defineProperty(w.navigator, 'clipboard', {
      value: { writeText: (t) => { copied = t; return Promise.resolve(); } }, configurable: true
    });
  } catch (e) { /* старый jsdom — сработает запасной путь */ }
  d.getElementById('btnFen').click();
  const fen = app.fen();
  ok(copied === fen || d.getElementById('toast').textContent.indexOf(fen) >= 0,
    'FEN копируется во время партии', String(copied || d.getElementById('toast').textContent).slice(0, 40));

  // ── вставка FEN ──
  d.getElementById('btnMenu').click();
  d.getElementById('smFen').click();
  ok(d.getElementById('fenOverlay').classList.contains('show'), 'окно вставки FEN открылось');
  d.getElementById('fenInput').value = '8/8/8/3q4/8/8/4K3/7k w - - 0 1';
  d.getElementById('fenLoad').click();
  ok(app.fen().indexOf('3q4') >= 0, 'FEN загружен на доску', app.fen());
  ok(!S.moves.length, 'после вставки FEN ходов нет');

  // ── редактор позиции: поставить и стереть фигуру ──
  d.getElementById('btnMenu').click();
  d.getElementById('smAnalysis').click();
  ok(d.getElementById('editbar').classList.contains('on'), 'панель редактора видна');
  ok(d.getElementById('editPal').querySelectorAll('button').length === 13,
    'в палитре 12 фигур и ластик', d.getElementById('editPal').querySelectorAll('button').length);
  // ставим чёрную ладью на a8 (клетка 56), потом стираем её
  var palBtns = d.getElementById('editPal').querySelectorAll('button');
  var rookBlack = null;
  for (var pi = 0; pi < palBtns.length; pi++) if (palBtns[pi].getAttribute('data-pc') === '-4') rookBlack = palBtns[pi];
  rookBlack.click();
  ok(/Выбрано:/.test(d.getElementById('editHint').textContent) &&
     /чёрная ладья/.test(d.getElementById('editHint').textContent),
    'подсказка говорит, что выбрано', d.getElementById('editHint').textContent);
  tapSq(28);                                 // e4 — пустая клетка
  ok(app.fen().split('/')[4] === '4r3', 'чёрная ладья поставлена на e4', app.fen());
  // палитра перерисовалась — берём кнопки заново
  var palNow = d.getElementById('editPal').querySelectorAll('button');
  var erase = null;
  for (var ei = 0; ei < palNow.length; ei++) if (palNow[ei].getAttribute('data-pc') === '99') erase = palNow[ei];
  erase.click();
  tapSq(28);
  ok(app.fen().split('/')[4] === '8', 'фигура стёрта с e4', app.fen());
  // белый ферзь — проверяем и обычный тап, и запасной путь touchend
  var palNow2 = d.getElementById('editPal').querySelectorAll('button');
  var qWhite = null;
  for (var qi = 0; qi < palNow2.length; qi++) if (palNow2[qi].getAttribute('data-pc') === '5') qWhite = palNow2[qi];
  qWhite.click();
  tapSq(27);                                  // d4
  ok(app.fen().split('/')[4] === '3Q4', 'белый ферзь поставлен на d4', app.fen());
  var te = new w.Event('touchend', { bubbles: true });
  Object.defineProperty(te, 'changedTouches', { value: [{ clientX: ((app.domIndex(26) & 7) + 0.5) * CELL,
    clientY: ((app.domIndex(26) >> 3) + 0.5) * CELL }] });
  d.getElementById('board').dispatchEvent(te);   // c4
  ok(app.fen().split('/')[4] === '2QQ4', 'постановка работает и по touchend', app.fen());

  // в анализаторе можно ходить: режим «Ходы»
  ok(!!d.getElementById('editMoves') && !!d.getElementById('editStop') && !!d.getElementById('editFen'),
    'в панели есть «Ходы», «Стоп» и «FEN»');
  app.enterEdit('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1');   // обычная позиция для ходов
  d.getElementById('editMoves').click();
  tapSq(12);                                  // e2
  tapSq(28);                                  // e4
  ok(S.moves.length === 1, 'в анализаторе можно играть ходы', 'ходов ' + S.moves.length);
  d.getElementById('editUndo').click();
  ok(S.moves.length === 0, 'кнопка «Отменить» в анализаторе отменяет ход');

  // «Играть отсюда» — стартуем партию с этой позиции
  d.getElementById('editPlay').click();
  ok(!d.getElementById('editbar').classList.contains('on'), 'режим редактора выключился');
  d.getElementById('editClose').click();
  ok(d.getElementById('startScreen').classList.contains('on'), '«Выход» возвращает в главное меню');

  // ── мат: итог партии, значки обеих сторон, автосохранение ──
  try { w.localStorage.removeItem('maia1900chess.history'); } catch (e) { /* ignore */ }
  // мат в два хода: 1.f3 e5 2.g4 Qh4# — классический «мат дурака»
  d.getElementById('startScreen').classList.remove('on');
  app.newGame();
  app.moveUci('f2f3');
  app.moveUci('e7e5');
  app.moveUci('g2g4');
  app.moveUci('d8h4');
  await sleep(600);
  ok(d.getElementById('endOverlay').classList.contains('show'), 'после мата открывается итог');
  const text = d.getElementById('endText').textContent;
  ok(text.indexOf('Значки белых') >= 0 && text.indexOf('Значки чёрных') >= 0,
    'в итоге показаны значки обеих сторон', text.slice(0, 60));
  ok(text.indexOf('Точность') >= 0, 'в итоге показана точность');
  let hist = [];
  try { hist = JSON.parse(w.localStorage.getItem('maia1900chess.history') || '[]'); } catch (e) { hist = []; }
  ok(hist.length >= 1 && /Мат/.test((hist[0] || {}).result || ''), 'партия сохранена сама',
    JSON.stringify(hist.map((g) => g.result)));

  // ── время истекло: партия завершается ──
  d.getElementById('btnNew').click();
  d.getElementById('smNew').click();
  for (let i = 0; i < chips.length; i++) if (chips[i].textContent === '1+0') idx = i;
  d.querySelectorAll('#menuTimes button')[idx].click();
  d.getElementById('menuStart').click();
  app.state.tc.w = 120;                     // осталось 0,12 с
  await sleep(700);
  ok(app.state.timeOut === 'w', 'флаг падает у белых', String(app.state.timeOut));
  ok(/Время белых/.test(d.getElementById('endTitle').textContent), 'итог по времени',
    d.getElementById('endTitle').textContent);

  ok(!errors.length, 'ошибки консоли: нет', errors.join(' | ').slice(0, 200));
  console.log(fails ? 'ПРОВАЛОВ: ' + fails : 'меню, часы, FEN и итог партии работают');
  process.exit(fails ? 1 : 0);
})();
