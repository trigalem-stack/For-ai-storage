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
const d = w.document;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

let fails = 0;
function ok(cond, name, extra) {
  if (cond) console.log('OK   ' + name + (extra ? ' — ' + extra : ''));
  else { console.log('ФЕЙЛ ' + name + (extra ? ' — ' + extra : '')); fails++; }
}

(async function () {
  await sleep(600);
  const app = w.__app;
  ok(!!app, 'приложение загрузилось');

  // ── меню новой партии ──
  d.getElementById('btnNew').click();
  ok(d.getElementById('menuOverlay').classList.contains('show'), 'кнопка «Новая» открывает меню');
  const chips = d.querySelectorAll('#menuTimes button');
  ok(chips.length >= 10, 'в меню есть все контроли времени', chips.length + ' вариантов');

  // выбор 5+3 и старт
  let idx = -1;
  for (let i = 0; i < chips.length; i++) if (chips[i].textContent === '5+3') idx = i;
  chips[idx].click();
  d.getElementById('menuStart').click();
  const S = app.state;
  ok(S.tc && S.tc.on && S.tc.base === 300000 && S.tc.inc === 3000, 'часы 5+3 включились',
    JSON.stringify({ base: S.tc && S.tc.base, inc: S.tc && S.tc.inc }));
  ok(d.getElementById('clockrow').classList.contains('on'), 'часы видны в шапке');
  ok(d.getElementById('clkW').textContent === '5:00', 'белым показано 5:00', d.getElementById('clkW').textContent);

  // ── прибавка времени после хода ──
  app.moveUci('e2e4');
  ok(S.tc.w > 300000, 'после хода белым начислена прибавка', 'w=' + Math.round(S.tc.w));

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

  // ── мат: итог партии, значки обеих сторон, автосохранение ──
  try { w.localStorage.removeItem('maia1900chess.history'); } catch (e) { /* ignore */ }
  // мат в два хода: 1.f3 e5 2.g4 Qh4# — классический «мат дурака»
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
