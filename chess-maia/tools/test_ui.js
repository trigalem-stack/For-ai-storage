/*
 * Дымовой тест интерфейса: загружает собранный index.html в jsdom и проверяет
 * тапы, перетаскивание пальцем/мышью, рокировку, взятие на проходе, превращение,
 * стрелку (обычную и после переворота), отмену хода и кнопку «назад» Android.
 *
 *   npm i jsdom && node tools/test_ui.js
 */
'use strict';
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try {
  ({ JSDOM, VirtualConsole } = require('jsdom'));
} catch (e) {
  console.log('jsdom не установлен — пропускаем (npm i jsdom)');
  process.exit(0);
}

const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const errors = [];
const vc = new VirtualConsole();
vc.on('jsdomError', (e) => errors.push('jsdomError: ' + e.message));
vc.on('error', (...a) => errors.push('console.error: ' + a.join(' ')));

const dom = new JSDOM(html, {
  runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html', virtualConsole: vc
});
const w = dom.window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// jsdom не считает раскладку — подставляем размер доски 8x56 px в точке (0,0)
const CELL = 56;
function stubLayout() {
  const rect = { left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 };
  const board = w.document.getElementById('board');
  board.getBoundingClientRect = () => rect;
  const zone = w.document.querySelector('.boardzone');
  zone.getBoundingClientRect = () => ({ left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 });
}

function ptFor(sq) {
  const app = w.__app;
  const idx = app.domIndex(sq);
  return { x: ((idx & 7) + 0.5) * CELL, y: ((idx >> 3) + 0.5) * CELL };
}

const HAS_POINTER = typeof w.PointerEvent === 'function';
const DOWN = HAS_POINTER ? 'pointerdown' : 'mousedown';
const MOVE = HAS_POINTER ? 'pointermove' : 'mousemove';
const UP = HAS_POINTER ? 'pointerup' : 'mouseup';

function dispatch(type, pt, target) {
  const ev = new w.MouseEvent(type, { clientX: pt.x, clientY: pt.y, bubbles: true, cancelable: true, button: 0 });
  (target || w.document).dispatchEvent(ev);
}

function drag(fromSq, toSq) {
  const board = w.document.getElementById('board');
  const a = ptFor(fromSq), b = ptFor(toSq);
  dispatch(DOWN, a, board);
  dispatch(MOVE, { x: a.x + 10, y: a.y + 10 });
  dispatch(MOVE, b);
  dispatch(UP, b);
}

function tap(sq) { w.__app.tapSquare(sq); }

// второй сценарий: старый WebView без Pointer Events — проверяем mouse/touch-ветку
async function legacyScenario() {
  const legacy = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html',
    virtualConsole: new VirtualConsole(),
    beforeParse(win) { delete win.PointerEvent; }
  });
  const lw = legacy.window;
  await sleep(900);
  const la = lw.__app;
  const lb = lw.document.getElementById('board');
  const rect = { left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 };
  lb.getBoundingClientRect = () => rect;
  la.fitBoard();
  const pt = (sq) => {
    const idx = la.domIndex(sq);
    return { x: ((idx & 7) + 0.5) * CELL, y: ((idx >> 3) + 0.5) * CELL };
  };
  const fire = (type, p, target) => (target || lw.document).dispatchEvent(
    new lw.MouseEvent(type, { clientX: p.x, clientY: p.y, bubbles: true, cancelable: true, button: 0 }));
  const a = pt(12), b = pt(28);   // e2 -> e4
  fire('mousedown', a, lb);
  fire('mousemove', { x: a.x + 12, y: a.y + 12 });
  fire('mousemove', b);
  fire('mouseup', b);
  await sleep(100);
  const ok = la.state.moves.length === 1 && la.state.moves[0].uci === 'e2e4';
  console.log((ok ? 'OK   ' : 'FAIL ') + 'старый WebView без Pointer Events: перетаскивание работает');
  return ok;
}

(async () => {
  await sleep(1000);
  const app = w.__app;
  if (!app) { console.log('FAIL: приложение не запустилось'); process.exit(1); }
  stubLayout();
  app.fitBoard();
  const C = app.engine.Chess;
  const fails = [];
  console.log('режим ввода:', HAS_POINTER ? 'Pointer Events' : 'mouse/touch');
  const check = (name, cond, extra) => {
    console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra !== undefined ? ' — ' + extra : ''));
    if (!cond) fails.push(name);
  };

  // --- координаты клеток ---
  check('a1 — нижний левый угол', app.domIndex(0) === 56, 'dom=' + app.domIndex(0));
  check('h8 — верхний правый угол', app.domIndex(63) === 7, 'dom=' + app.domIndex(63));
  const p12 = ptFor(12); // e2
  check('тап по координатам e2 даёт поле e2', app.sqAt(p12.x, p12.y) === 12, 'sq=' + app.sqAt(p12.x, p12.y));

  // --- фигуры отрисованы как SVG ---
  check('на доске 64 svg-фигуры', w.document.querySelectorAll('.sq svg').length === 32,
    'svg=' + w.document.querySelectorAll('.sq svg').length);
  check('есть координаты a-h и 1-8', w.document.querySelectorAll('.coord').length === 16,
    'меток=' + w.document.querySelectorAll('.coord').length);

  // --- тап-тап ---
  tap(12);
  check('тап по пешке e2 выделяет её', app.state.sel === 12, 'sel=' + app.state.sel);
  tap(28);
  await sleep(200);
  check('тап по e4 делает ход', app.state.moves.length === 1 && app.state.moves[0].uci === 'e2e4',
    app.state.moves.map((m) => m.uci).join(','));

  // --- перетаскивание ---
  drag(50, 34);   // c7-c5
  await sleep(200);
  check('перетаскивание c7-c5 работает', app.state.moves.length === 2 && app.state.moves[1].uci === 'c7c5',
    app.state.moves.map((m) => m.uci).join(','));

  // --- рокировка ---
  app.newGame();
  await sleep(200);
  ['e2e4', 'a7a6', 'g1f3', 'a6a5', 'f1c4', 'a5a4'].forEach((u) => app.moveUci(u));
  tap(4);        // e1
  tap(6);        // g1
  await sleep(200);
  check('рокировка тапами e1-g1', app.state.moves.length === 7 && app.state.moves[6].uci === 'e1g1',
    app.state.moves[6] && app.state.moves[6].san);

  // --- взятие на проходе ---
  app.newGame();
  await sleep(200);
  ['e2e4', 'a7a6', 'e4e5', 'd7d5'].forEach((u) => app.moveUci(u));
  tap(36);       // e5
  tap(43);       // d6 (поле за пешкой)
  await sleep(200);
  check('взятие на проходе e5xd6', app.state.moves.length === 5 && app.state.moves[4].uci === 'e5d6',
    app.state.moves[4] && app.state.moves[4].uci);
  const boardAfterEp = C.parseFen(app.fen()).squares;
  let blackPawns = 0, whitePawnsOnD6 = 0;
  for (let i = 0; i < 64; i++) {
    if (boardAfterEp[i] === -1) blackPawns++;
    if (boardAfterEp[i] === 1 && i === 43) whitePawnsOnD6++;   // d6
  }
  check('пешка d5 съедена, белая стоит на d6', blackPawns === 7 && whitePawnsOnD6 === 1,
    'чёрных пешек ' + blackPawns + ', белых на d6 ' + whitePawnsOnD6);

  // --- превращение с выбором фигуры ---
  app.state.fens = ['4k3/P7/8/8/8/8/8/4K3 w - - 0 1'];
  app.state.moves = [];
  app.state.last = null;
  app.state.sel = -1;
  app.state.arrow = null;
  w.document.getElementById('endOverlay').classList.remove('show');
  tap(48);       // a7
  tap(56);       // a8
  await sleep(50);
  check('окно выбора превращения открылось', w.document.getElementById('promoOverlay').classList.contains('show'));
  const btns = w.document.querySelectorAll('#promoBtns button');
  check('в окне 4 фигуры', btns.length === 4, 'кнопок=' + btns.length);
  btns[0].click();
  await sleep(100);
  check('превращение в ферзя сыграно', /\?/.test(app.fen()) === false && app.state.moves.length === 1 &&
    app.state.moves[0].uci === 'a7a8q', app.state.moves[0] && app.state.moves[0].uci);

  // --- стрелка ---
  app.newGame();
  await sleep(600);
  const line = w.document.getElementById('arrows').querySelector('line');
  check('стрелка нарисована', !!line, line ? line.getAttribute('x1') + ',' + line.getAttribute('y1') + ' → ' + line.getAttribute('x2') + ',' + line.getAttribute('y2') : '');
  check('стрелка e2-e4 смотрит вверх', line && Math.abs(+line.getAttribute('x1') - 4.5) < 0.01 && +line.getAttribute('y1') > +line.getAttribute('y2'));
  app.flip();
  await sleep(80);
  const line2 = w.document.getElementById('arrows').querySelector('line');
  check('после переворота стрелка зеркальна', line2 && Math.abs(+line2.getAttribute('x1') - 3.5) < 0.01);
  check('после переворота a1 сверху справа', app.domIndex(0) === 7, 'dom=' + app.domIndex(0));
  app.flip();

  // --- подсказка вкл/выкл ---
  app.toggleArrow();
  await sleep(50);
  check('стрелка выключается', !w.document.getElementById('arrows').querySelector('line'));
  app.toggleArrow();
  await sleep(50);
  check('стрелка включается', !!w.document.getElementById('arrows').querySelector('line'));

  // --- отмена и «назад» ---
  app.moveUci('d2d4');
  await sleep(200);
  const before = app.state.moves.length;
  const handled = w.onAndroidBack();
  check('кнопка «назад» отменяет ход', handled === true && app.state.moves.length === before - 1);

  // --- мат ---
  app.newGame();
  await sleep(150);
  ['f2f3', 'e7e5', 'g2g4', 'd8h4'].forEach((u) => app.moveUci(u));
  await sleep(300);
  check('мат распознан', app.status().over === true && /Мат/.test(app.status().title), app.status().title);

  const legacyOk = await legacyScenario();
  if (!legacyOk) fails.push('legacy drag');

  console.log('\nошибки консоли:', errors.length ? errors.slice(0, 5) : 'нет');
  console.log(fails.length ? 'ПРОБЛЕМЫ: ' + fails.join(', ') : 'все проверки интерфейса пройдены');
  process.exit(fails.length || errors.length ? 1 : 0);
})();
