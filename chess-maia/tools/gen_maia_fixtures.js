/*
 * Эталоны для сверки нативного Rust-прохода с JS-версией Maia 1900.
 * Для нескольких позиций считает плоскости, логиты политики и W/D/L нашей
 * JS-сетью (src/maia.js) и сохраняет их в rust/assets/maia_forward_fixtures.json.
 *
 *   node tools/gen_maia_fixtures.js
 */
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const root = path.join(__dirname, '..');
const sandbox = { window: {}, globalThis: null, console: console, performance: { now: () => Date.now() } };
sandbox.globalThis = sandbox;
sandbox.window = sandbox;
vm.createContext(sandbox);
for (const f of ['model.js', 'maia.js']) {
  vm.runInContext(fs.readFileSync(path.join(root, 'src', f), 'utf8'), sandbox, { filename: f });
}
const M = sandbox.Maia;
M.init();

const POSITIONS = [
  ['начальная позиция', ['rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1']],
  ['после 1.e4 e5', ['rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
    'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1',
    'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2']],
  ['миттельшпиль', ['r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R w KQkq - 6 5']]
];

const cases = [];
for (const [name, history] of POSITIONS) {
  const planes = M.encode(history);
  const res = M.forward(planes);
  // логиты политики лежат плоскостями 8x8: берём максимум и top-5 индексов
  const idx = [];
  for (let i = 0; i < res.logits.length; i++) idx.push([i, res.logits[i]]);
  idx.sort((a, b) => b[1] - a[1]);
  cases.push({
    name: name,
    fen: history[history.length - 1],
    planes: Array.from(planes),
    policyTop: idx.slice(0, 5).map((v) => v[0]),
    wdl: Array.from(res.wdl)
  });
  console.log(name, '→ wdl', Array.from(res.wdl).map((v) => v.toFixed(4)).join(' / '),
    '| top-1 логит', idx[0][0]);
}

// Текстовый формат: его читает Rust-тест без всяких зависимостей.
// Блоки разделены строкой "---", внутри: name, fen, planes, top, wdl.
const lines = [];
for (const c of cases) {
  lines.push(c.name);
  lines.push(c.fen);
  lines.push(c.planes.map((v) => v.toFixed(6)).join(','));
  lines.push(c.policyTop.join(','));
  lines.push(c.wdl.map((v) => v.toFixed(6)).join(','));
  lines.push('---');
}
const out = path.join(root, 'rust', 'assets', 'maia_forward_fixtures.txt');
fs.writeFileSync(out, lines.join('\n') + '\n');
console.log('записано', out, (fs.statSync(out).size / 1024).toFixed(0), 'КБ');
