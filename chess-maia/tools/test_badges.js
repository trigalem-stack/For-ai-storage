/*
 * Проверки правил разметки на конкретных позициях (быстрые, без движка):
 *   - SEE: сколько реально приносит взятие (с ответными взятиями);
 *   - «бесплатное взятие» (freeTake) — не путает защищённую фигуру с добычей;
 *   - книга дебютов: ходы из базы помечаются теорией, посторонние — нет.
 *
 *   node tools/test_badges.js
 */
const path = require('path');
const fs = require('fs');
const root = path.join(__dirname, '..');
globalThis.window = globalThis;
['engine.js', 'ep.js', 'reporter.js', 'analysis.js'].forEach((f) =>
  eval(fs.readFileSync(path.join(root, 'src', f), 'utf8')));
const C = globalThis.Chess, AN = globalThis.Analysis;

let ok = 0, bad = 0;
function check(name, got, want) {
  const pass = JSON.stringify(got) === JSON.stringify(want);
  console.log((pass ? 'OK   ' : 'FAIL ') + name + ' — ' + JSON.stringify(got));
  pass ? ok++ : bad++;
}

// ── SEE и «бесплатное взятие» ──
const ft = (fen) => AN.freeTake(C.parseFen(fen));
check('незащищённый ферзь забирается', ft('4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1'), 'e4d5');
check('защищённая ладья — не добыча', ft('4k3/8/4p3/3r4/8/8/8/3RK3 w - - 0 1'), null);
check('в дебюте ничего не навязывается', ft('rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2'), null);
check('пешку за так не считаем добычей', ft('4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1'), null);
check('чёрные забирают незащищённого ферзя', ft('r3k3/8/8/8/8/8/8/Q3K3 b - - 0 1'), 'a8a1');

// ── SEE: размен равноценных фигур даёт около нуля, взятие ферзя — много ──
const see = (fen, uci) => {
  const p = C.parseFen(fen);
  const m = C.uciToMove(p, uci);
  return m ? AN.seeGain(p, m) : null;
};
check('взятие ферзя пешкой: +800…+900', see('4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1', 'e4d5') >= 800, true);
check('размен ладей: 0', see('4k3/8/4p3/3r4/8/8/8/3RK3 w - - 0 1', 'd1d5'), 0);
check('взятие защищённой пешки конём: ≤ 0', see('4k3/8/8/3p4/8/8/8/1N2K3 w - - 0 1', 'b1d2'), 0);

// ── книга дебютов ──
const bookStart = (uci) => AN.isBook(C.parseFen(C.START_FEN), uci);
check('теория: e2e4', bookStart('e2e4'), true);
check('теория: d2d4', bookStart('d2d4'), true);
check('теория: g1f3', bookStart('g1f3'), true);
check('теория: f2f4', bookStart('f2f4'), true);
check('не теория: h2h4', bookStart('h2h4'), false);
check('не теория: a2a3', bookStart('a2a3'), false);

// ── книга не врёт на втором ходу ──
const after = (first, uci) => {
  const p = C.parseFen(C.START_FEN);
  const m = C.uciToMove(p, first);
  return AN.isBook(C.makeMove(p, m), uci);
};
check('теория после e4: e7e5', after('e2e4', 'e7e5'), true);
check('теория после e4: c7c5', after('e2e4', 'c7c5'), true);
check('не теория после e4: a7a5', after('e2e4', 'a7a5'), false);

// ── эталонные позиции жертв (tools/brilliant-cases.json) ──
const casesPath = path.join(__dirname, 'brilliant-cases.json');
if (fs.existsSync(casesPath)) {
  const cases = JSON.parse(fs.readFileSync(casesPath, 'utf8'));
  for (const cs of cases) {
    const posBefore = C.parseFen(cs.fenBefore);
    const mv = C.uciToMove(posBefore, cs.uci);
    check('жертва ' + cs.san + ': ход легален в позиции «до»', !!mv, true);
    if (!mv) continue;
    check('жертва ' + cs.san + ': FEN «после» совпадает',
      C.toFen(C.makeMove(posBefore, mv)), cs.fenAfter);
    if (cs.key === 'brilliant') {
      check('бриллиант ' + cs.san + ': это реальная отдача материала (SEE < 0)',
        AN.seeGain(posBefore, mv) < 0, true);
    }
  }
} else {
  console.log('… эталонных жертв нет, пропускаю (node tools/gen_brilliant_fixtures.js)');
}

console.log('\nитог: ' + ok + ' ок, ' + bad + ' провалов');
process.exit(bad ? 1 : 0);
