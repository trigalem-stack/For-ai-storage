/*
 * Проверка: позиция анализа переживает «выгрузку» приложения. Первый запуск
 * расставляет фигуры и сворачивает приложение (onPause → flush), второй запуск
 * с тем же localStorage должен вернуть ту же позицию и режим анализа.
 *
 *   node tools/test_persist.js
 */
'use strict';
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try { ({ JSDOM, VirtualConsole } = require('jsdom')); }
catch (e) { console.log('jsdom не установлен — пропускаем (npm i jsdom)'); process.exit(0); }

const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
const KEY = 'maia1900chess.v3';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let fails = 0;
function ok(cond, name, extra) {
  if (cond) console.log('OK   ' + name + (extra ? ' — ' + extra : ''));
  else { console.log('ФЕЙЛ ' + name + (extra ? ' — ' + extra : '')); fails++; }
}
function boot(storage) {
  const vc = new VirtualConsole();
  const dom = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'https://chess.local/index.html', virtualConsole: vc,
    beforeParse(w) { for (const k in storage) w.localStorage.setItem(k, storage[k]); }
  });
  return dom;
}
function dump(dom) {
  const out = {};
  for (let i = 0; i < dom.window.localStorage.length; i++) {
    const k = dom.window.localStorage.key(i); out[k] = dom.window.localStorage.getItem(k);
  }
  return out;
}

(async function () {
  // 1-й запуск: анализ позиции, на пустую доску ставим белого короля e1 и чёрного e8
  const d1 = boot({});
  await sleep(600);
  const w1 = d1.window, doc1 = d1.window.document;
  doc1.getElementById('smAnalysis').click();
  await sleep(50);
  const app1 = w1.__app;
  app1.state.fens = ['4k3/8/8/8/8/8/8/4K3 w - - 0 1'];
  app1.state.moves = [];
  app1.state.moves = [];
  // свернули приложение
  app1.flush();
  const saved = dump(d1);
  const raw = saved[KEY];
  ok(!!raw, 'позиция записана в localStorage');
  const data = raw ? JSON.parse(raw) : {};
  ok(data.edit && data.edit.on, 'режим «Анализ позиции» записан', JSON.stringify(data.edit));
  d1.window.close();

  // 2-й запуск (как после выгрузки из памяти)
  const d2 = boot(saved);
  await sleep(600);
  const app2 = d2.window.__app;
  const fen2 = app2.fen();
  ok(fen2.split(' ')[0] === '4k3/8/8/8/8/8/8/4K3', 'после перезапуска позиция анализа та же (голые короли)', fen2);
  ok(d2.window.document.getElementById('editbar').classList.contains('on'), 'после перезапуска открыт анализ');
  d2.window.close();

  // позиция с матом (ничья по правилам): тоже не должна сбрасываться
  const MATE = '7k/5Q2/6K1/8/8/8/8/8 b - - 0 1';
  const d3 = boot({ [KEY]: JSON.stringify({ fens: [MATE], moves: [], edit: { on: true, play: false, piece: 5 } }) });
  await sleep(600);
  ok(d3.window.__app.fen().split(' ')[0] === MATE.split(' ')[0], 'позиция с матом после перезапуска не сбрасывается', d3.window.__app.fen());
  d3.window.close();
  console.log(fails ? 'ПРОВАЛОВ: ' + fails : 'сохранение анализа переживает перезапуск');
  process.exit(fails ? 1 : 0);
})();
