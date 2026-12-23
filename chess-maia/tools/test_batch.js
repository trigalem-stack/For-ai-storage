/*
 * Проверка пакетного пути (4 потока): подставляем NativeMaia, который считает
 * те же числа обычным JS-проходом, и убеждаемся, что разбор выдаёт тот же
 * результат, что и без нативной части. Так проверяется вся обвязка:
 * кодирование пачки, разбор ответа и порядок кандидатов.
 */
'use strict';
globalThis.window = globalThis;
const path = require('path');
require(path.join(__dirname, '..', 'src', 'engine.js'));
require(path.join(__dirname, '..', 'src', 'model.js'));
require(path.join(__dirname, '..', 'src', 'maia.js'));

const C = globalThis.Chess;
Maia.init();

function run(hist, opts) {
  const job = Maia.beginAnalysis(hist, opts);
  let guard = 0;
  while (!job.isDone() && guard++ < 500) job.step();
  return job.result;
}

function snapshot(r) {
  return {
    ep: +r.ep.toFixed(4),
    epBest: +r.epBest.toFixed(4),
    cands: r.cands.map((c) => [c.uci, +c.prior.toFixed(5), +(c.ep === undefined ? -1 : c.ep).toFixed(4)])
  };
}

const hist = [C.START_FEN];
const opts = { budgetMs: 5000, candidates: 8 };

const base = snapshot(run(hist, opts));
const noNative = run(hist, opts);
if (noNative.ms > 4000) console.log('ВНИМАНИЕ: базовый разбор долгий, ' + noNative.ms + ' мс');

let calls = 0, rows = 0;
globalThis.NativeMaia = {
  ready: () => 1,
  evalBatch(joined) {
    calls++;
    return joined.split('\n').map((row) => {
      rows++;
      const planes = new Float32Array(row.length);
      for (let i = 0; i < row.length; i++) planes[i] = row[i] === '1' ? 1 : 0;
      const out = Maia.forward(planes);
      const w = Array.from(out.wdl);
      return w[0].toFixed(5) + ';' + w[1].toFixed(5) + ';' + w[2].toFixed(5) + '|';
    });
  }
};

const withNative = snapshot(run(hist, opts));
let fails = 0;
if (!calls) { console.log('ОШИБКА: пакетный вызов не использован'); fails++; }
if (rows !== base.cands.length) { console.log('ОШИБКА: в пачке ' + rows + ' позиций, кандидатов ' + base.cands.length); fails++; }
if (Math.abs(withNative.ep - base.ep) > 2e-3) { console.log('ОШИБКА: ep ' + withNative.ep + ' != ' + base.ep); fails++; }
if (withNative.epBest !== base.epBest) {
  // допускаем расхождение только в пределах 2e-3
  if (Math.abs(withNative.epBest - base.epBest) > 2e-3) { console.log('ОШИБКА: epBest ' + withNative.epBest + ' != ' + base.epBest); fails++; }
}
for (let i = 0; i < base.cands.length; i++) {
  const a = base.cands[i], b = withNative.cands[i];
  if (a[0] !== b[0]) { console.log('ОШИБКА: порядок кандидатов, #' + i + ' ' + a[0] + ' != ' + b[0]); fails++; break; }
  if (Math.abs(a[2] - b[2]) > 2e-3) { console.log('ОШИБКА: ep кандидата ' + a[0] + ' ' + b[2] + ' != ' + a[2]); fails++; }
}

console.log(fails ? 'ПАКЕТ: ' + fails + ' ошибок' : 'ПАКЕТ: OK (вызовов ' + calls + ', позиций ' + rows + ', ep ' + base.ep + ')');
process.exit(fails ? 1 : 0);
