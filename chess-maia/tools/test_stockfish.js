/*
 * Проверка встроенного Stockfish: движок запускается, отвечает по UCI,
 * и наш разбор строк (score cp / score mate / multipv / bestmove) даёт
 * правильные числа — те же, что видит интерфейс.
 *
 *   node tools/test_stockfish.js
 */
const { spawn } = require('child_process');
const path = require('path');
const fs = require('fs');

const ENGINE = path.join(__dirname, '..', 'vendor', 'stockfish-17-lite-single.js');
let fails = 0;
const ok = (name, cond, extra) => {
  console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra !== undefined ? ' — ' + extra : ''));
  if (!cond) fails++;
};

if (!fs.existsSync(ENGINE)) { console.log('FAIL нет vendor/stockfish-17-lite-single.js'); process.exit(1); }

// ── тот же разбор, что в интерфейсе ──
const MATE_CP = 100000;
function parseLine(line, job) {
  if (line.indexOf('info ') === 0) {
    if (line.indexOf(' score ') < 0 || line.indexOf(' pv ') < 0) return;
    const md = line.match(/ depth (\d+)/), sc = line.match(/ score (cp|mate) (-?\d+)/);
    const mp = line.match(/ multipv (\d+)/), pv = line.match(/ pv (.+)$/);
    if (!sc || !pv) return;
    const idx = mp ? (+mp[1] - 1) : 0;
    job.lines[idx] = {
      depth: md ? +md[1] : 0,
      cp: sc[1] === 'cp' ? +sc[2] : (sc[2] > 0 ? MATE_CP - Math.abs(+sc[2]) * 2 : -MATE_CP + Math.abs(+sc[2]) * 2),
      mate: sc[1] === 'mate' ? +sc[2] : null,
      uci: pv[1].trim().split(/\s+/)[0]
    };
  }
}

const proc = spawn(process.execPath, [ENGINE], { stdio: ['pipe', 'pipe', 'inherit'] });
let buf = '', job = { lines: [] }, waiters = [];
proc.stdout.on('data', (d) => {
  buf += d.toString();
  let i;
  while ((i = buf.indexOf('\n')) >= 0) {
    const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
    parseLine(line, job);
    for (const w of waiters.slice()) if (line.indexOf(w.needle) === 0 || (w.re && w.re.test(line))) {
      waiters = waiters.filter((x) => x !== w); w.resolve(line);
    }
  }
});
const send = (c) => proc.stdin.write(c + '\n');
const wait = (needle, ms = 30000) => new Promise((res, rej) => {
  const w = { needle, resolve: res };
  waiters.push(w);
  setTimeout(() => { if (waiters.includes(w)) { waiters = waiters.filter((x) => x !== w); rej(new Error('timeout ' + needle)); } }, ms);
});

(async () => {
  const t0 = Date.now();
  send('uci');
  await wait('uciok');
  ok('движок запускается и отвечает uciok', true, (Date.now() - t0) + ' мс');

  job = { lines: [] };
  send('setoption name MultiPV value 3');
  send('position fen rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1');
  send('go movetime 400');
  const bm = await wait('bestmove');
  const lines = job.lines.filter(Boolean).sort((a, b) => b.cp - a.cp);
  ok('разбор bestmove', /^bestmove [a-h][1-8][a-h][1-8]/.test(bm), bm);
  ok('разбор оценки (cp)', lines.length > 0 && typeof lines[0].cp === 'number', lines[0] ? 'cp=' + lines[0].cp : 'нет');
  ok('разбор глубины', lines.length > 0 && lines[0].depth >= 4, lines[0] ? 'глубина ' + lines[0].depth : 'нет');
  ok('разбор MultiPV (несколько вариантов)', lines.length >= 2, 'вариантов ' + lines.length);
  // время действительно уходит в глубину: 1,2 с заметно глубже, чем 0,4 с
  {
    const d1 = lines[0] ? lines[0].depth : 0;
    job = { lines: [] };
    send('setoption name MultiPV value 1');
    send('position fen rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1');
    send('go movetime 1200');
    await wait('bestmove');
    const l2 = job.lines.filter(Boolean).sort((a, b) => b.cp - a.cp);
    const d2 = l2[0] ? l2[0].depth : 0;
    ok('глубина растёт со временем', d2 > d1, '0,4 с: ' + d1 + ' → 1,2 с: ' + d2 + ' полуходов');
  }

  // мат в один ход: Ra8#
  job = { lines: [] };
  send('setoption name MultiPV value 1');
  send('position fen 6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1');
  send('go movetime 400');
  await wait('bestmove');
  const mate = job.lines.filter(Boolean)[0];
  ok('мат приходит как score mate', !!mate && mate.mate === 1, mate ? 'mate=' + mate.mate + ' cp=' + mate.cp : 'нет');
  ok('мат переводится в нашу шкалу (#1)', !!mate && mate.cp > MATE_CP - 100, mate ? 'cp=' + mate.cp : 'нет');

  send('quit');
  console.log(fails ? 'ПРОБЛЕМЫ: ' + fails : 'встроенный движок работает');
  process.exit(fails ? 1 : 0);
})();
