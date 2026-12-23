/*
 * Выгружает веса Maia 1900 из src/model.js в компактный бинарник для нативного
 * Rust-движка: rust/assets/maia1900.bin
 *
 * Формат (little-endian):
 *   магия "MAIA1900" | u32 версия=1 | u32 blocks | u32 channels | u32 policyDim
 *   u32 слоёв | для каждого слоя: u32 len(name), name, u8 kind ('c' conv / 'f' fc)
 *   u32 nin, u32 nout, u32 oc(каналов на выходе),
 *   u32 len(w) (в int16), w, u32 len(scale) (в f32), scale, u32 len(b) (в f32), b
 *
 * Веса — int16, шаг квантования свой на каждый выходной канал (как в model.js:
 * b64i16(q) * scale[канал]). Список ходов политики — JSON в конце.
 */
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const root = path.join(__dirname, '..');
const sandbox = { window: {} };
vm.runInNewContext(fs.readFileSync(path.join(root, 'src/model.js'), 'utf8'), sandbox);
const M = sandbox.window.MAIA1900;
if (!M) throw new Error('нет window.MAIA1900');

const b64 = (s) => Buffer.from(s, 'base64');
const parts = [];
const u32 = (v) => { const b = Buffer.alloc(4); b.writeUInt32LE(v >>> 0); return b; };
const i32 = (v) => { const b = Buffer.alloc(4); b.writeInt32LE(v | 0); return b; };

parts.push(Buffer.from('MAIA1900', 'ascii'));
parts.push(u32(1), u32(M.blocks), u32(M.channels), u32(M.policy), u32(M.layers.length));
for (const L of M.layers) {
  const name = Buffer.from(L.name, 'utf8');
  parts.push(u32(name.length), name);
  parts.push(Buffer.from([L.kind === 'conv' ? 0x63 : 0x66]));
  parts.push(u32(L.nin), u32(L.nout), u32(L.oc || L.nout));
  const w = b64(L.q || L.w), s = b64(L.s), b = b64(L.b);
  parts.push(u32(w.length), w, u32(s.length), s, u32(b.length), b);
}
// список ходов политики — он же нужен нативному движку для выбора
const pm = Buffer.from(JSON.stringify(M.policyMoves), 'utf8');
parts.push(u32(pm.length), pm);

const out = path.join(root, 'rust', 'assets', 'maia1900.bin');
fs.mkdirSync(path.dirname(out), { recursive: true });
const buf = Buffer.concat(parts);
fs.writeFileSync(out, buf);
console.log('записано', out, (buf.length / 1048576).toFixed(2), 'МБ; слоёв', M.layers.length,
  '| ходов политики', M.policyMoves.length);
