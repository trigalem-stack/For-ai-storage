/*
 * Проверка выбора движка: на изолированной странице (COOP/COEP, как в APK)
 * сначала поднимается многопоточный движок engines/stockfish-17.1-lite.js с
 * 4 потоками; если он не отвечает — тихо переходим на однопоточный (blob).
 * В обычном браузере (без изоляции) сразу однопоточный.
 *
 *   node tools/test_sf_fallback.js
 */
'use strict';
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try { ({ JSDOM, VirtualConsole } = require('jsdom')); }
catch (e) { console.log('jsdom не установлен — пропускаем (npm i jsdom)'); process.exit(0); }

const html = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
let fails = 0;
const ok = (name, cond, extra) => {
  console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra !== undefined ? ' — ' + extra : ''));
  if (!cond) fails++;
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// один прогон: isolated — страница изолирована; mode — 'uciok' (многопоточный отвечает) или 'silent' (молчит)
async function run(isolated, mode) {
  const made = [];           // все созданные воркеры: {url, sent: []}
  const vc = new VirtualConsole();
  const dom = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'https://maia.local/index.html', virtualConsole: vc,
    beforeParse(w) {
      // jsdom не умеет blob-URL: в браузере это есть, здесь — заглушка
      if (!w.URL.createObjectURL) w.URL.createObjectURL = () => 'blob:jsdom-' + Math.random().toString(36).slice(2);
      if (isolated) {
        w.__SF_MT__ = true;   // многопоточный включён флагом
        Object.defineProperty(w, 'crossOriginIsolated', { value: true });
        w.SharedArrayBuffer = SharedArrayBuffer;
      }
      w.Worker = function (url) {
        const rec = { url: String(url), sent: [], onmessage: null, onerror: null };
        made.push(rec);
        const self = this;
        this.postMessage = function (cmd) {
          rec.sent.push(String(cmd));
          // многопоточный: отвечаем uciok по режиму; однопоточный (blob) — всегда отвечает
          const isMt = rec.url.indexOf('engines/') >= 0;
          if (String(cmd) === 'uci') {
            if (!isMt || mode === 'uciok') setTimeout(() => rec.onmessage && rec.onmessage({ data: 'uciok' }), 5);
            else if (isMt && mode === 'silent') setTimeout(() => rec.onerror && rec.onerror(new Error('no start')), 20);
          }
        };
        this.terminate = function () { rec.terminated = true; };
        Object.defineProperty(this, 'onmessage', { get: () => rec.onmessage, set: (f) => { rec.onmessage = f; } });
        Object.defineProperty(this, 'onerror', { get: () => rec.onerror, set: (f) => { rec.onerror = f; } });
      };
    }
  });
  await sleep(300);
  // движок стартует при первом запросе анализа; вызываем тем же путём, что и приложение
  try { dom.window.sfInit && dom.window.sfInit(); } catch (e) { }
  await sleep(600);
  return made;
}

(async () => {
  // 1) изолированная страница, многопоточный отвечает
  let made = await run(true, 'uciok');
  const mt = made.find((m) => m.url.indexOf('engines/stockfish-17.1-lite.js') >= 0);
  ok('изоляция: первый воркер — многопоточный engines/stockfish-17.1-lite.js', !!mt, mt ? mt.url : made.map((m) => m.url).join(', '));
  // потоки по числу ядер: 4 на мощном устройстве, меньше — на слабом, но не меньше 1
  const cores = 2;   // jsdom отдаёт navigator.hardwareConcurrency = 2
  const want = 'setoption name Threads value ' + Math.max(1, Math.min(4, cores - 1));
  ok('изоляция: после uciok задаём потоки по числу ядер (до 4)', !!mt && mt.sent.indexOf(want) >= 0,
    mt ? mt.sent.filter((s) => /Threads/.test(s)).join(' | ') : '');
  ok('изоляция, многопоточный работает: второго (однопоточного) воркера нет', made.filter((m) => m.url.indexOf('blob:') === 0).length === 0,
    made.map((m) => m.url.slice(0, 40)).join(', '));

  // 2) изолированная страница, многопоточный молчит — переход на однопоточный
  made = await run(true, 'silent');
  const mtS = made.find((m) => m.url.indexOf('engines/') >= 0);
  const single = made.find((m) => m.url.indexOf('blob:') === 0);
  ok('отказ: многопоточный стартовал и упал', !!mtS && !!mtS.terminated, mtS ? 'terminated=' + !!mtS.terminated : 'нет');
  ok('отказ: затем поднимается однопоточный (blob)', !!single, made.map((m) => m.url.slice(0, 40)).join(', '));
  ok('отказ: однопоточный получает Threads 1', !!single && single.sent.indexOf('setoption name Threads value 1') >= 0,
    single ? single.sent.filter((s) => /Threads/.test(s)).join(' | ') : '');

  // 3) обычный браузер (без изоляции): сразу однопоточный, многопоточного нет
  made = await run(false, 'uciok');
  ok('без изоляции: многопоточного воркера нет', made.filter((m) => m.url.indexOf('engines/') >= 0).length === 0,
    made.map((m) => m.url.slice(0, 40)).join(', '));

  console.log(fails ? '\nПРОВАЛОВ: ' + fails : '\nВСЕ ПРОВЕРКИ ПРОШЛИ');
  process.exit(fails ? 1 : 0);
})().catch((e) => { console.error('ERR', e && e.stack); process.exit(1); });
