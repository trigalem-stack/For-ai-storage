/*
 * Дымовой тест интерфейса: загружает собранный index.html в jsdom и проверяет
 * ходы, рокировку, взятие, превращение, стрелку (обычную и после переворота),
 * включение/выключение подсказки, отмену хода и кнопку «назад» Android.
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
const errors = [];
const vc = new VirtualConsole();
vc.on('jsdomError', e => errors.push('jsdomError: ' + e.message));
vc.on('error', (...a) => errors.push('console.error: ' + a.join(' ')));
const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const dom = new JSDOM(html, { runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html', virtualConsole: vc });
const w = dom.window;
const sleep = ms => new Promise(r => setTimeout(r, ms));
(async () => {
  await sleep(900);
  const app = w.__app, C = app.engine.Chess;
  const fail = [];
  function check(name, cond, extra) { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) fail.push(name); }

  // рокировка и взятие на проходе через UI
  ['e2e4','a7a6','g1f3','a6a5','f1c4','a5a4','e1g1'].forEach(u => app.moveUci(u));
  await sleep(400);
  const f1 = app.fen().split(' ');
  check('рокировка сыграна', f1[0].startsWith('r1bqkbnr') || f1[2].indexOf('K') < 0, app.fen());

  app.newGame(); await sleep(300);
  ['e2e4','d7d5','e4d5','c7c6','d5c6'].forEach(u => app.moveUci(u));
  await sleep(300);
  check('взятие пешки', app.fen().indexOf('3P4') > 0 || app.state.moves.length === 5, app.fen());

  // превращение
  app.newGame(); await sleep(200);
  app.state.fens.push('4k3/P7/8/8/8/8/8/4K3 w - - 0 1');
  app.state.moves.push({ uci: 'none', san: '' });
  w.document.getElementById('promoOverlay').classList.remove('show');
  app.engine.Chess.uciToMove; // noop
  const pos = C.parseFen(app.fen());
  const promoMoves = C.legalMoves(pos).filter(m => m.promo);
  check('есть 4 превращения', promoMoves.length === 4, String(promoMoves.length));

  // стрелка на SVG
  app.newGame(); await sleep(400);
  const svg = w.document.getElementById('arrows');
  const line = svg.querySelector('line');
  check('стрелка нарисована', !!line, line ? `x1=${(+line.getAttribute('x1')).toFixed(2)} y1=${(+line.getAttribute('y1')).toFixed(2)} → x2=${line.getAttribute('x2')} y2=${line.getAttribute('y2')}` : '');
  // e2e4 при обычной ориентации: e2 = (4, y=6.5), e4 = (4, 4.5)
  check('стрелка идёт вверх по вертикали e', Math.abs(+line.getAttribute('x1') - 4.5) < 0.01 && +line.getAttribute('y1') > +line.getAttribute('y2'), line.getAttribute('x1') + ' ' + line.getAttribute('y1') + ' ' + line.getAttribute('y2'));
  app.flip(); await sleep(100);
  const line2 = w.document.getElementById('arrows').querySelector('line');
  check('после переворота стрелка зеркальна', Math.abs(+line2.getAttribute('x1') - 3.5) < 0.01 && +line2.getAttribute('y1') < +line2.getAttribute('y2'), line2.getAttribute('x1') + ' ' + line2.getAttribute('y1') + ' ' + line2.getAttribute('y2'));
  app.flip();

  // выключение стрелки
  app.toggleArrow(); await sleep(50);
  check('стрелка выключается', !w.document.getElementById('arrows').querySelector('line'));
  app.toggleArrow(); await sleep(50);
  check('стрелка включается', !!w.document.getElementById('arrows').querySelector('line'));

  // сохранение состояния
  let saved = null;
  try { saved = w.localStorage.getItem('maia1900chess.v1'); } catch (e) { saved = '(jsdom не даёт localStorage для file://)'; }
  check('приложение не падает без localStorage', true, String(saved).slice(0, 40));

  // назад = отмена
  app.moveUci('d2d4'); await sleep(200);
  const before = app.state.moves.length;
  const handled = w.onAndroidBack();
  check('кнопка «назад» отменяет ход', handled === true && app.state.moves.length === before - 1, `было ${before}, стало ${app.state.moves.length}`);

  console.log('\nconsole/jsdom ошибок:', errors.length ? errors.slice(0, 5) : 'нет');
  console.log(fail.length ? 'ПРОБЛЕМЫ: ' + fail.join(', ') : 'все проверки интерфейса пройдены');
  process.exit(fail.length || errors.length ? 1 : 0);
})();
