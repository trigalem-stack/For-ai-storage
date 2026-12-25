#!/usr/bin/env node
/*
 * Собирает однофайловое приложение chess-maia/index.html:
 * правила + веса Maia 1900 + инференс + интерфейс в одном HTML без внешних запросов.
 * Дополнительно кладёт zip-архив для скачивания и копию в android/assets.
 *
 *   node build.mjs
 */
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const ROOT = path.dirname(fileURLToPath(import.meta.url));
const SRC = path.join(ROOT, 'src');
const read = (f) => fs.readFileSync(path.join(SRC, f), 'utf8');

let html = read('index.template.html');

// штамп сборки: дата + короткий хеш коммита (позволяет отличить версии APK/HTML)
import { execSync } from 'node:child_process';
let hash = '';
try {
  hash = execSync('git -C "' + ROOT + '" rev-parse --short HEAD', { encoding: 'utf8' }).trim();
} catch (e) { hash = ''; }
function stamp() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  return d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()) +
    (hash ? '-' + hash : '');
}
html = html.replace(/__BUILD__/g, stamp());
const parts = {
  '/*__ENGINE__*/': read('engine.js'),
  '/*__PIECES__*/': read('pieces.js'),
  '/*__EP__*/': read('ep.js'),
  '/*__ANALYSIS__*/': read('analysis.js'),
  '/*__REPORTER__*/': read('reporter.js'),
  // движок Stockfish: ссылки в его баннере/комментариях не должны светиться
  // как внешние — приложение обязано быть полностью офлайн
  '/*__STOCKFISH__*/': fs.readFileSync(path.join(ROOT, 'vendor', 'stockfish-17-lite-single.js'), 'utf8')
    .replace(/https:\/\//g, 'stockfish:\/\/'),
  // звуки ходов: 5 коротких mp3, встроены в HTML (работает и в APK, и в ZIP)
  '/*__SOUNDS__*/': (() => {
    const names = { move: 'move.mp3', capture: 'capture.mp3', check: 'check.mp3', promotion: 'promotion.mp3', checkmate: 'checkmate.mp3' };
    const o = {};
    for (const [k, f] of Object.entries(names)) {
      o[k] = 'data:audio/mpeg;base64,' + fs.readFileSync(path.join(ROOT, 'sounds', f)).toString('base64');
    }
    return JSON.stringify(o);
  })(),
  // WASM движка: base64, грузится в воркер как blob (см. sfWasmBytes)
  '/*__SFWASM__*/': fs.readFileSync(path.join(ROOT, 'vendor', 'stockfish-17-lite-single.wasm')).toString('base64')
};
for (const [needle, code] of Object.entries(parts)) {
  if (!html.includes(needle)) throw new Error('в шаблоне нет метки ' + needle);
  if (code.includes('</script')) throw new Error('код содержит </script — нужно экранировать');
  html = html.replace(needle, () => code);
}
html = html.replace('<!-- ==== шахматные правила ==== -->',
  '<!-- ==== шахматные правила (chess-maia/src/engine.js) ==== -->');
// для проверки: все крупные части на месте
for (const [needle, code] of Object.entries(parts)) {
  if (html.includes(needle)) throw new Error('метка не заменена: ' + needle);
}
const noNs = html.replace(/<!--[\s\S]*?-->/g, '').replace(/http:\/\/www\.w3\.org\/[^'"]*/g, '');
if (/https?:\/\//i.test(noNs)) {
  console.warn('внимание: в HTML есть внешние ссылки — приложение должно быть полностью офлайн');
}

const outIndex = path.join(ROOT, 'index.html');
fs.writeFileSync(outIndex, html);
console.log('index.html:', (fs.statSync(outIndex).size / 1048576).toFixed(2), 'МБ');

const assets = path.join(ROOT, 'android', 'assets');
fs.mkdirSync(assets, { recursive: true });
fs.copyFileSync(outIndex, path.join(assets, 'index.html'));
// многопоточный Stockfish (4 потока) — отдельными файлами, только для APK:
// страница из assets с COOP/COEP может поднять SharedArrayBuffer
fs.mkdirSync(path.join(assets, 'engines'), { recursive: true });
for (const f of ['stockfish-17.1-lite.js', 'stockfish-17.1-lite.wasm']) {
  fs.copyFileSync(path.join(ROOT, 'vendor', f), path.join(assets, 'engines', f));
}

// ---- zip для скачивания ----
const dist = path.join(ROOT, 'dist');
fs.mkdirSync(dist, { recursive: true });
const stage = path.join(dist, 'trigchess');
fs.rmSync(stage, { recursive: true, force: true });
fs.mkdirSync(stage, { recursive: true });
fs.copyFileSync(outIndex, path.join(stage, 'index.html'));
for (const f of ['README.txt', 'LICENSE-Maia-GPL-3.0.txt', 'LICENSE-chess.txt']) {
  const p = path.join(ROOT, 'docs', f);
  if (fs.existsSync(p)) fs.copyFileSync(p, path.join(stage, f));
}
const zipPath = path.join(dist, 'trigchess.zip');
fs.rmSync(zipPath, { force: true });
execFileSync('zip', ['-9', '-q', '-r', 'trigchess.zip', 'trigchess'], { cwd: dist });
console.log('zip:', (fs.statSync(zipPath).size / 1048576).toFixed(2), 'МБ');
