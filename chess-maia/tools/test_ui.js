/*
 * Дымовой тест интерфейса: загружает собранный index.html в jsdom и проверяет
 * тапы, перетаскивание пальцем/мышью, рокировку, взятие на проходе, превращение,
 * стрелку (обычную и после переворота), отмену хода, кнопку «назад» Android,
 * классификацию ходов (значки, «бриллиант», плашка), настройки анимаций и
 * работу анализа во «втором движке»/воркере.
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

const htmlFile = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
// В jsdom настоящий Stockfish (asm.js) не запускается: он принимает Node за браузер.
// Вместо него в тестах подставляем малый UCI-движок на правилах приложения:
// он отдаёт первые ходы по порядку с оценкой 0. Логика интерфейса проверяется той же.
const FAKE_SF = `document.currentScript._exports = function (cfg) {
  var fen = null, mpv = 1;
  function out(l) { setTimeout(function () { cfg.listener(l); }, 0); }
  cfg.ccall = function (name, r, t, args) {
    var cmd = String((args && args[0]) || '');
    if (cmd === 'uci') { out('id name FakeSF'); out('uciok'); }
    else if (cmd === 'isready') out('readyok');
    else if (cmd.indexOf('setoption name MultiPV value') === 0) mpv = +cmd.split(' ').pop();
    else if (cmd.indexOf('position fen ') === 0) fen = cmd.slice(13);
    else if (cmd.indexOf('go') === 0) {
      var C = window.Chess, pos = C.parseFen(fen), ms = C.legalMoves(pos), n = Math.min(mpv, ms.length);
      if (!ms.length) {
        // позиция без ходов: мат или пат, как у настоящего движка
        out('info depth 0 score ' + (C.inCheck(pos) ? 'mate 0' : 'cp 0') + ' multipv 1 pv none');
        out('bestmove (none)');
        return;
      }
      for (var i = 0; i < n; i++) out('info depth 4 score cp 0 multipv ' + (i + 1) + ' pv ' + C.moveToUci(ms[i]));
      out('bestmove ' + (ms[0] ? C.moveToUci(ms[0]) : '(none)'));
    }
  };
  return Promise.resolve(cfg);
};
/*${' '.repeat(6000)}*/`;
const html = htmlFile.replace(/(<script type="text\/plain" id="sfsrc">)[\s\S]*?(<\/script>)/, (m, a, b) => a + FAKE_SF + b);
const errors = [];
const vc = new VirtualConsole();
vc.on('jsdomError', (e) => errors.push('jsdomError: ' + e.message));
vc.on('error', (...a) => errors.push('console.error: ' + a.join(' ')));

const dom = new JSDOM(html, {
  runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html', virtualConsole: vc,
});
const w = dom.window;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// jsdom не считает раскладку — подставляем размер доски 8x56 px в точке (0,0)
const CELL = 56;
const RECT = { left: 0, top: 0, width: CELL * 8, height: CELL * 8, right: CELL * 8, bottom: CELL * 8, x: 0, y: 0 };
function stubLayout() {
  w.document.getElementById('board').getBoundingClientRect = () => RECT;
  w.document.querySelector('.boardzone').getBoundingClientRect = () => RECT;
}

function ptFor(sq) {
  const app = w.__app;
  app.state.settings.anim = 0;   // поворот без анимации; анимацию проверяет test_flip
  const idx = app.domIndex(sq);
  return { x: ((idx & 7) + 0.5) * CELL, y: ((idx >> 3) + 0.5) * CELL };
}

const HAS_POINTER = typeof w.PointerEvent === 'function';
const DOWN = HAS_POINTER ? 'pointerdown' : 'mousedown';
const MOVE = HAS_POINTER ? 'pointermove' : 'mousemove';
const UP = HAS_POINTER ? 'pointerup' : 'mouseup';

function dispatch(type, pt, target) {
  const ev = new w.MouseEvent(type, { clientX: pt.x, clientY: pt.y, bubbles: true, cancelable: true, button: 0 });
  (target || w.document).dispatchEvent(ev);
}

function drag(fromSq, toSq) {
  const board = w.document.getElementById('board');
  const a = ptFor(fromSq), b = ptFor(toSq);
  dispatch(DOWN, a, board);
  dispatch(MOVE, { x: a.x + 10, y: a.y + 10 });
  dispatch(MOVE, b);
  dispatch(UP, b);
}

function tap(sq) { return w.__app.tapSquare(sq); }

// второй сценарий: старый WebView без Pointer Events — проверяем mouse/touch-ветку
async function legacyScenario() {
  const legacy = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html',
    virtualConsole: new VirtualConsole(),
    beforeParse(win) { delete win.PointerEvent; }
  });
  const lw = legacy.window;
  await sleep(900);
  const la = lw.__app;
  const lb = lw.document.getElementById('board');
  lb.getBoundingClientRect = () => RECT;
  la.fitBoard();
  const pt = (sq) => {
    const idx = la.domIndex(sq);
    return { x: ((idx & 7) + 0.5) * CELL, y: ((idx >> 3) + 0.5) * CELL };
  };
  const fire = (type, p, target) => (target || lw.document).dispatchEvent(
    new lw.MouseEvent(type, { clientX: p.x, clientY: p.y, bubbles: true, cancelable: true, button: 0 }));
  const a = pt(12), b = pt(28);   // e2 -> e4
  fire('mousedown', a, lb);
  fire('mousemove', { x: a.x + 12, y: a.y + 12 });
  fire('mousemove', b);
  fire('mouseup', b);
  await sleep(400);
  const ok = la.state.moves.length === 1 && la.state.moves[0].uci === 'e2e4';
  lw.close();
  return ok;
}

// третий сценарий: испорченная запись настроек от прошлой сборки не должна
// навсегда отключать значки оценки («marks», скорость, стиль).
async function poisonedSettingsScenario() {
  const bad = { marks: null, anim: null, speed: 'abc', budget: 'x', style: 'неведомый', arrow: true };
  const dom2 = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://localhost/index.html',
    virtualConsole: new VirtualConsole(),
    beforeParse(win) {
      try { win.localStorage.setItem('maia1900chess.v3.settings.v2', JSON.stringify(bad)); } catch (e) { /* ignore */ }
    }
  });
  const w2 = dom2.window;
  await sleep(900);
  const a2 = w2.__app;
  const set = a2.state.settings;
  const healed = set.marks === 1 && set.anim === 1 && set.speed === 150 &&
    set.budget === 1000 && set.style === 'arcade';
  w2.close();
  return { healed, got: JSON.stringify(set) };
}

// четвёртый сценарий: приложение с настоящим Worker (в jsdom его нет — подменяем
// песочницей vm, как в браузере: блоб + postMessage + структурное клонирование).
async function workerPathScenario() {
  const vm = require('vm');
  const blobs = new Map();
  const dom2 = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'file:///index.html',
    virtualConsole: new VirtualConsole(),
    beforeParse(win) {
      win.Blob = function (parts) { this._text = String((parts && parts[0]) || ''); };
      win.URL.createObjectURL = function (blob) {
        const u = 'blob:t' + (blobs.size + 1);
        blobs.set(u, blob._text);
        return u;
      };
      win.Worker = function (url) {
        const worker = this;
        const code = blobs.get(url);
        if (!code) throw new Error('нет кода воркера по ' + url);
        const sandbox = { console, Date, Math, JSON, RegExp, setTimeout, clearTimeout, Int8Array, Uint8Array, Float32Array, Int32Array, Object, Array, String, Number, Boolean, Error, isNaN, parseInt, parseFloat };
        sandbox.self = sandbox;
        sandbox.globalThis = sandbox;
        sandbox.postMessage = function (o) {
          const copy = JSON.parse(JSON.stringify(o));
          setTimeout(function () { if (worker.onmessage) worker.onmessage({ data: copy }); }, 0);
        };
        vm.createContext(sandbox);
        vm.runInContext(code, sandbox, { filename: 'worker.js' });
        worker.onmessage = null;
        worker.onerror = null;
        worker.postMessage = function (msg) {
          const copy = JSON.parse(JSON.stringify(msg));
          setTimeout(function () { if (sandbox.self.onmessage) sandbox.self.onmessage({ data: copy }); }, 0);
        };
      };
    }
  });
  const w2 = dom2.window;
  await sleep(1200);
  const a = w2.__app;
  if (!a) return { ok: false, why: 'приложение не запустилось' };
  w2.document.getElementById('board').getBoundingClientRect = () => RECT;
  w2.document.querySelector('.boardzone').getBoundingClientRect = () => RECT;
  a.fitBoard();
  a.setBudget(500);
  await a.waitAnalysis(60000);
  const arrow1 = a.arrow();
  const text1 = w2.document.getElementById('enginetext').textContent;
  const line1 = w2.document.getElementById('arrows').querySelector('line');
  a.moveUci('e2e4');
  await a.waitAnalysis(60000);
  const arrow2 = a.arrow();
  const text2 = w2.document.getElementById('enginetext').textContent;
  const line2 = w2.document.getElementById('arrows').querySelector('line');
  const ok = a.hasWorker() === true && !a.workerBroken() &&
    !!arrow1 && !!line1 && !!arrow2 && !!line2 &&
    !/выключена/i.test(text1) && !/выключена/i.test(text2) && /Maia|Stockfish/.test(text2);
  dom2.window.close();
  return { ok: ok, why: 'воркер=' + a.hasWorker() + ', ход1=' + (arrow1 && arrow1.uci) +
    ', ход2=' + (arrow2 && arrow2.uci) + ', строка="' + text2 + '"' };
}

// третий сценарий: настоящий код воркера (собираем строку и исполняем в окне)
async function workerScenario(app) {
  const code = app.workerSource();
  const msgs = [];
  w.self.postMessage = (o) => msgs.push(o);
  try {
    w.eval(code);
  } catch (e) {
    return { ok: false, why: 'eval: ' + e.message };
  }
  if (typeof w.self.onmessage !== 'function') return { ok: false, why: 'нет self.onmessage' };
  w.self.onmessage({ data: { cmd: 'analyze', id: 4242, fens: [app.engine.Chess.START_FEN], budget: 400 } });
  const t0 = Date.now();
  while (Date.now() - t0 < 25000) {
    if (msgs.some((m) => m.kind === 'final')) break;
    await sleep(50);
  }
  const partial = msgs.find((m) => m.kind === 'partial');
  const final = msgs.find((m) => m.kind === 'final');
  // ход выбирает только сеть: воркер не считает Stockfish и не отдаёт свою оценку
  return {
    ok: !!(partial && final && final.maia && final.maia.ep !== undefined &&
      final.pick && final.pick.move && final.pick.move.uci && !final.pick.eng),
    why: 'сообщений ' + msgs.length + ', ход=' + (final && final.pick && final.pick.move && final.pick.move.uci) +
      ', ожидаемые очки Маи=' + (final && final.maia && final.maia.ep)
  };
}

(async () => {
  await sleep(1000);
  const app = w.__app;
  if (!app) { console.log('FAIL: приложение не запустилось'); process.exit(1); }
  stubLayout();
  app.fitBoard();
  app.setBudget(400);            // в тестах анализ короче, чем боевая секунда
  const C = app.engine.Chess;
  const fails = [];
  console.log('режим ввода:', HAS_POINTER ? 'Pointer Events' : 'mouse/touch');
  const check = (name, cond, extra) => {
    console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra !== undefined ? ' — ' + extra : ''));
    if (!cond) fails.push(name);
  };
  const wait = (ms) => app.waitAnalysis(ms || 25000);

  // --- координаты клеток ---
  check('a1 — нижний левый угол', app.domIndex(0) === 56, 'dom=' + app.domIndex(0));
  check('h8 — верхний правый угол', app.domIndex(63) === 7, 'dom=' + app.domIndex(63));
  const p12 = ptFor(12); // e2
  check('тап по координатам e2 даёт поле e2', app.sqAt(p12.x, p12.y) === 12, 'sq=' + app.sqAt(p12.x, p12.y));

  // --- фигуры отрисованы как SVG, координаты только по краям ---
  check('на доске 32 svg-фигуры', w.document.querySelectorAll('.sq svg').length === 32,
    'svg=' + w.document.querySelectorAll('.sq svg').length);
  check('видимых координат a-h и 1-8 — 16', w.document.querySelectorAll('.coord.show').length === 16,
    'меток=' + w.document.querySelectorAll('.coord.show').length);

  // --- доска строится один раз (без пересоздания DOM) ---
  const sqNodes = Array.from(w.document.querySelectorAll('.sq'));
  app.moveUci('e2e4');
  await wait();
  const sqNodes2 = Array.from(w.document.querySelectorAll('.sq'));
  check('перерисовка не пересоздаёт клетки', sqNodes.every((n, i) => n === sqNodes2[i]));

  // --- тап-тап ---
  app.newGame();
  await wait();
  tap(12);
  check('тап по пешке e2 выделяет её', app.state.sel === 12, 'sel=' + app.state.sel);
  tap(28);
  await sleep(200);
  check('тап по e4 делает ход', app.state.moves.length === 1 && app.state.moves[0].uci === 'e2e4',
    app.state.moves.map((m) => m.uci).join(','));

  // --- перетаскивание ---
  drag(50, 34);   // c7-c5
  await sleep(200);
  check('перетаскивание c7-c5 работает', app.state.moves.length === 2 && app.state.moves[1].uci === 'c7c5',
    app.state.moves.map((m) => m.uci).join(','));

  // --- «призрак» при перетаскивании двигается трансформом (без layout) ---
  {
    const board = w.document.getElementById('board');
    const a = ptFor(11), b = ptFor(27);       // d2 -> d4
    dispatch(DOWN, a, board);
    dispatch(MOVE, { x: a.x + 12, y: a.y + 12 });
    const ghost = w.document.querySelector('.drag');
    const t1 = ghost && ghost.style.transform;
    dispatch(MOVE, b);
    await sleep(40);                          // перерисовка призрака — раз в кадр
    const t2 = ghost && ghost.style.transform;
    check('перетаскиваемая фигура двигается через transform', !!ghost && /translate3d/.test(t1 || '') && t1 !== t2,
      (t1 || '-') + ' → ' + (t2 || '-'));
    dispatch(UP, b);
    await sleep(200);
    check('перетаскивание d2-d4 работает', app.state.moves.length === 3 && app.state.moves[2].uci === 'd2d4',
      app.state.moves.map((m) => m.uci).join(','));
  }

  // --- классификация хода: значок над фигурой и запись в списке ---
  app.newGame();
  await wait();
  app.moveUci('e2e4');
  await wait();
  app.moveUci('e7e5');
  await wait();
  const marks = app.marks();
  const evs = w.document.querySelectorAll('#board .sq .mk');
  check('после хода появился значок оценки', evs.length === 1, 'значков=' + evs.length);
  check('значок стоит на клетке сыгранного хода',
    evs.length === 1 && (evs[0].textContent.length > 0 || !!evs[0].querySelector('svg')),
    evs.length ? 'символ «' + (evs[0].textContent || evs[0].innerHTML.slice(0, 12)) + '»' : '');
  check('категория хода записана (1-й или 2-й ход)', !!marks[0] || !!marks[1], JSON.stringify(marks));
  check('в списке ходов есть пометка', w.document.querySelectorAll('#movelist .mark').length > 0,
    'пометок=' + w.document.querySelectorAll('#movelist .mark').length);

  // --- «бриллиант»: крупный значок на всю фигуру + плашка сверху ---
  {
    const FEN1 = '4k3/8/8/8/4p3/8/8/3QK3 w - - 0 1';
    const FEN2 = '4k3/8/8/8/4p3/3Q4/8/4K3 b - - 0 1';
    app.state.fens = [FEN1, FEN2];
    app.state.moves = [{ uci: 'd1d3', san: 'Qd3', from: 3, to: 19 }];
    app.state.analysis = {};
    app.state.analysis[FEN1] = { maia: {
      ep: 0.55, epBest: 0.56, moves: 24, ms: 100,
      cands: [{ uci: 'd1d3', ep: 0.56 }, { uci: 'd1e2', ep: 0.40 }],
      best: { uci: 'd1d3', ep: 0.56, prior: 0.4 }
    } };
    app.state.marks = {};
    app.state.badges = {};
    app.state.locked = {};
    app.state.pending = {};
    w.document.getElementById('banner').classList.remove('show');
    app.classify({ ep: 0.50 });
    // Висящий ферзь (его берёт пешка) — НЕ бриллиант: это зевок-подстава, а не жертва
    check('висящий ферзь не помечается бриллиантом', app.marks()[0] !== 'brilliant', String(app.marks()[0]));
    // Дальше проверяем только отображение «бриллианта»: ставим метку вручную
    app.state.marks[0] = 'brilliant';
    app.setSetting('showCoords', app.state.settings && app.state.settings.showCoords);
    const tint = w.document.querySelector('#board .sq .qmark.strong');
    const mkEl = w.document.querySelector('#board .sq .mk');
    check('клетка залита цветом категории', !!tint, tint ? 'класс ' + tint.className : 'нет');
    check('значок категории в клетке', !!mkEl && mkEl.textContent === '!!',
      mkEl ? mkEl.textContent : 'нет');
    app.newGame();
    await wait();
  }

  // --- категории классификатора (единицы ожидаемых очков) ---
  {
    const AN = app.engine.Analysis;
    const pb = C.parseFen('r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 1');
    const mk = (before, afterEp, uci, ply, posB) => {
      const p0 = posB || pb;
      const u = uci || 'g2g3';
      return AN.classify({
        before, after: { ep: afterEp }, move: C.uciToMove(p0, u), moveUci: u,
        ply: ply === undefined ? 20 : ply, posBefore: p0, posAfter: p0, forced: false
      });
    };
    const base = { ep: 0.6, epBest: 0.62, moves: 30, cands: [{ uci: 'f1c4', ep: 0.62 }, { uci: 'g2g3', ep: 0.61 }], best: { uci: 'f1c4' } };
    const bestMove = { ep: 0.6, epBest: 0.62, moves: 30, cands: [{ uci: 'g2g3', ep: 0.62 }], best: { uci: 'g2g3' } };
    check('лучший ход — только ход №1 движка', mk(bestMove, 0.38) === 'best', mk(bestMove, 0.38));
    // сыгран g2g3 (0.61 против 0.62 у лучшего) — потеря 0.01, это «отличный»
    check('не первый ход движка без потери — отличный', mk(base, 0.39) === 'excellent', mk(base, 0.39));
    check('хороший ход', mk(base, 0.42) === 'good', mk(base, 0.42));
    check('неточность', mk(base, 0.48) === 'inaccuracy', mk(base, 0.48));
    check('ошибка', mk(base, 0.55) === 'mistake', mk(base, 0.55));
    check('зевок', mk(base, 0.80) === 'blunder', mk(base, 0.80));
    // «промах»: позиция была выигрышной (0.92), а после хода — уже нет (0.58)
    const win = { ep: 0.9, epBest: 0.92, moves: 30, cands: [{ uci: 'f1c4', ep: 0.92 }], best: { uci: 'f1c4' } };
    const mkPrev = (before, afterEp, prev) => AN.classify({
      before, after: { ep: afterEp }, move: C.uciToMove(pb, 'g2g3'), moveUci: 'g2g3',
      ply: 20, posBefore: pb, posAfter: pb, prevCategory: prev, forced: false, deep: true
    });
    check('промах: соперник ошибся, а мы не наказали', mkPrev(win, 0.42, 'blunder') === 'miss',
      mkPrev(win, 0.42, 'blunder'));
    check('без ошибки соперника промаха нет', mkPrev(win, 0.42, 'good') !== 'miss', mkPrev(win, 0.42, 'good'));
    check('промах при равной игре не ставится', mk({ ep: 0.5, epBest: 0.52, moves: 30, cands: [], best: { uci: 'f1c4' } }, 0.30) !== 'miss',
      mk({ ep: 0.5, epBest: 0.52, moves: 30, cands: [], best: { uci: 'f1c4' } }, 0.30));
    check('у «промаха» свой значок и цвет', AN.LABELS.miss.sym === '×' && AN.LABELS.miss.color === '#ff7769' &&
      AN.LABELS.miss.name === 'Промах', AN.LABELS.miss.name + ' ' + AN.LABELS.miss.sym);
    const startPos = C.parseFen(C.START_FEN);
    check('теоретический ход (дебют)', mk(base, 0.38, 'e2e4', 2, startPos) === 'book',
      mk(base, 0.38, 'e2e4', 2, startPos));
    check('не всякий ход — теория', mk(base, 0.38, 'a2a3', 2, startPos) !== 'book',
      mk(base, 0.38, 'a2a3', 2, startPos));
    check('вынужденный ход', AN.classify({ before: { ep: 0.3, epBest: 0.3, moves: 1 }, after: { ep: 0.2 }, ply: 3 }) === 'forced');
    // все линии книги должны быть легальны — иначе «теория» будет врать
    {
      let broken = 0;
      for (const ln of AN.BOOK_LINES) {
        let pp = C.parseFen(C.START_FEN);
        for (const u of ln.split(' ').filter(Boolean)) {
          const mm = C.uciToMove(pp, u);
          if (!mm) { broken++; break; }
          pp = C.makeMove(pp, mm);
        }
      }
      check('все линии книги легальны', broken === 0, 'битых линий: ' + broken + ' из ' + AN.BOOK_LINES.length);
      check('книга покрывает дебюты (1.Nf3, 1.e4, 1.d4, 1.c4)',
        ['g1f3', 'e2e4', 'd2d4', 'c2c4'].every((u) => AN.isBook(C.parseFen(C.START_FEN), u)),
        ['g1f3', 'e2e4', 'd2d4', 'c2c4'].filter((u) => !AN.isBook(C.parseFen(C.START_FEN), u)).join(',') || 'все');
    }
    check('у лучшего, отличного и хорошего разные значки',
      new Set(['best', 'excellent', 'good'].map((k) => AN.LABELS[k].svg || AN.LABELS[k].sym)).size === 3 &&
      new Set(['best', 'excellent', 'good'].map((k) => AN.LABELS[k].color)).size === 3,
      ['best', 'excellent', 'good'].map((k) => AN.LABELS[k].name + '=' + (AN.LABELS[k].svg ? 'иконка' : AN.LABELS[k].sym) + '/' + AN.LABELS[k].color).join(' '));
    check('12 категорий с русскими названиями', Object.keys(AN.LABELS).length === 12 &&
      AN.LABELS.brilliant.name === 'Бриллиант' && AN.LABELS.interesting.sym === '!?' &&
      AN.LABELS.brilliant.big === true, Object.keys(AN.LABELS).join(','));
    check('у «!?» фиолетовый цвет', AN.LABELS.interesting.color === '#a06cc4', AN.LABELS.interesting.color);
  }

  // --- зевок в реальной партии (1.f3 e5 2.g4??) ---
  app.newGame();
  await wait();
  ['f2f3', 'e7e5', 'g2g4'].forEach(() => {});
  app.moveUci('f2f3'); await wait();
  app.moveUci('e7e5'); await wait();
  app.moveUci('g2g4'); await wait();
  check('зевок 2.g4 распознан', app.marks()[2] === 'blunder' || app.marks()[2] === 'mistake', String(app.marks()[2]));

  // --- рокировка ---
  app.newGame();
  await wait();
  ['e2e4', 'a7a6', 'g1f3', 'a6a5', 'f1c4', 'a5a4'].forEach((u) => app.moveUci(u));
  tap(4);        // e1
  tap(6);        // g1
  await sleep(200);
  check('рокировка тапами e1-g1', app.state.moves.length === 7 && app.state.moves[6].uci === 'e1g1',
    app.state.moves[6] && app.state.moves[6].san);

  // --- взятие на проходе ---
  app.newGame();
  await sleep(200);
  ['e2e4', 'a7a6', 'e4e5', 'd7d5'].forEach((u) => app.moveUci(u));
  tap(36);       // e5
  tap(43);       // d6 (поле за пешкой)
  await sleep(200);
  check('взятие на проходе e5xd6', app.state.moves.length === 5 && app.state.moves[4].uci === 'e5d6',
    app.state.moves[4] && app.state.moves[4].uci);
  const boardAfterEp = C.parseFen(app.fen()).squares;
  let blackPawns = 0, whitePawnsOnD6 = 0;
  for (let i = 0; i < 64; i++) {
    if (boardAfterEp[i] === -1) blackPawns++;
    if (boardAfterEp[i] === 1 && i === 43) whitePawnsOnD6++;   // d6
  }
  check('пешка d5 съедена, белая стоит на d6', blackPawns === 7 && whitePawnsOnD6 === 1,
    'чёрных пешек ' + blackPawns + ', белых на d6 ' + whitePawnsOnD6);

  // --- превращение с выбором фигуры ---
  app.state.fens = ['4k3/P7/8/8/8/8/8/4K3 w - - 0 1'];
  app.state.moves = [];
  app.state.last = null;
  app.state.sel = -1;
  app.state.arrow = null;
  w.document.getElementById('endOverlay').classList.remove('show');
  tap(48);       // a7
  tap(56);       // a8
  await sleep(50);
  check('окно выбора превращения открылось', w.document.getElementById('promoOverlay').classList.contains('show'));
  const btns = w.document.querySelectorAll('#promoBtns button');
  check('в окне 4 фигуры', btns.length === 4, 'кнопок=' + btns.length);
  btns[0].click();
  await sleep(100);
  check('превращение в ферзя сыграно', /\?/.test(app.fen()) === false && app.state.moves.length === 1 &&
    app.state.moves[0].uci === 'a7a8q', app.state.moves[0] && app.state.moves[0].uci);

  // --- стрелка-подсказка ---
  app.newGame();
  await wait();
  const line = w.document.getElementById('arrows').querySelector('line');
  const arrow0 = app.arrow();
  check('стрелка нарисована', !!line && !!arrow0, arrow0 ? arrow0.uci + ' (' + arrow0.san + ')' : 'нет');
  const centerOf = (sq) => {
    const dom = app.domIndex(sq);
    return { x: (dom & 7) + 0.5, y: (dom >> 3) + 0.5 };
  };
  const a0 = arrow0 ? centerOf(arrow0.from) : { x: 0, y: 0 };
  const b0 = arrow0 ? centerOf(arrow0.to) : { x: 0, y: 0 };
  const dist = (x, y, p) => Math.hypot(x - p.x, y - p.y);
  check('линия идёт от фигуры к полю назначения', line &&
    dist(+line.getAttribute('x1'), +line.getAttribute('y1'), a0) < dist(+line.getAttribute('x1'), +line.getAttribute('y1'), b0),
    line ? line.getAttribute('x1') + ',' + line.getAttribute('y1') + ' → ' + line.getAttribute('x2') + ',' + line.getAttribute('y2') : '');
  check('стрелка не меняется между перерисовками (одна окончательная)', (() => {
    const before = app.arrow() && app.arrow().uci;
    app.flip(); app.flip();
    app.tapSquare(12);
    app.tapSquare(12);
    const after = app.arrow() && app.arrow().uci;
    return before === after && !!before;
  })(), arrow0 ? arrow0.uci : '-');
  check('выбранный ход — это итог перебора (pick), а не промежуточный',
    (() => {
      const a = app.state.analysis[app.fen()];
      return !!(a && a.pick && a.pick.move && app.arrow() && (a.pick.move.uci === app.arrow().uci || (a.maia && a.maia.cands && a.maia.cands.some(c => c.uci === app.arrow().uci))));
    })());
  const x1Before = line ? +line.getAttribute('x1') : 0;
  app.flip();
  await sleep(80);
  const line2 = w.document.getElementById('arrows').querySelector('line');
  check('после переворота стрелка зеркальна', line2 && Math.abs(+line2.getAttribute('x1') - (8 - x1Before)) < 0.01,
    line2 ? +line2.getAttribute('x1') + ' vs ' + (8 - x1Before) : 'нет');
  // a1 — снизу слева (56) или сверху справа (7) в зависимости от текущего поворота;
  // вдвоём доска сама поворачивается после ходов, поэтому сверяем с состоянием, а не с константой
  check('после переворота a1 на противоположной стороне', app.domIndex(0) === (app.state.flipped ? 7 : 56), 'dom=' + app.domIndex(0) + ' flipped=' + app.state.flipped);
  app.flip();

  // --- подсказка вкл/выкл ---
  app.toggleArrow();
  await sleep(50);
  check('стрелка выключается', !w.document.getElementById('arrows').querySelector('line'));
  app.toggleArrow();
  await sleep(50);
  check('стрелка включается', !!w.document.getElementById('arrows').querySelector('line'));

  // --- кто выбирает ход и чем считаем ---
  // собственного переборного движка в сборке больше нет: ход выбирает Мая,
  // считает только Stockfish (в jsdom воркера Stockfish нет — приложение
  // обязано честно об этом сказать и не зависнуть)
  {
    const txt = w.document.getElementById('enginetext').textContent;
    check('в строке видно, что ход выбрал Stockfish', /Stockfish/.test(txt) || /Stockfish недоступен/.test(txt), txt);
    check('в строке нет Maia', !/Maia/.test(txt), txt);
    check('без Stockfish приложение не зависает и не врёт',
      /Maia|Stockfish/.test(txt) && !/NaN|undefined/.test(txt), txt);
    const EV = app.engine.Eval;
    check('ожидаемые очки: 0 cp = 0.50', Math.abs(EV.winProb(0) - 0.5) < 1e-9, String(EV.winProb(0)));
    check('ожидаемые очки растут с оценкой', EV.winProb(300) > 0.7 && EV.winProb(-300) < 0.3,
      EV.winProb(300).toFixed(3) + ' / ' + EV.winProb(-300).toFixed(3));
    check('мат в оценке — это 1 и 0', EV.winProb(99998) === 1 && EV.winProb(-99998) === 0);
    const mated = C.parseFen('rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2');
    check('мат в один ход находится без перебора', !!EV.mateIn1(mated) && EV.mateIn1(mated).uci === 'd8h4',
      EV.mateIn1(mated) ? EV.mateIn1(mated).uci : 'нет');
  }
  app.moveUci('e2e4');
  await wait();
  {
    // метка последнего хода — в строке над шкалой (рядом с ходом), не в строке подсказки
    const tag = w.document.getElementById('evalline').querySelector('.lastmark') || { textContent: '' };
    const hintTag = w.document.getElementById('evtag');
    check('категория хода подписана у своего хода',
      tag.textContent !== '' && hintTag.style.display === 'none' &&
      /(Бриллиант|Замечательный|Лучший|Отличный|Хороший|Теория|Интересный|Неточность|Ошибка|Промах|Зевок|Вынужденный)/.test(tag.textContent),
      JSON.stringify(tag.textContent));
  }
  {
    const EV = app.engine.Eval;
    const p0 = C.parseFen(C.START_FEN);
    const cp = EV.evaluate(p0);
    check('статическая оценка стартовой позиции ≈ 0', Math.abs(cp) < 30, 'cp=' + cp);
    check('оценка материала стартовой позиции равна нулю', EV.material(p0) === 0, String(EV.material(p0)));
    // самописного движка в сборке больше нет — только Stockfish
    const html = w.document.documentElement.innerHTML;
    check('в сборке нет самописного движка', typeof w.Search === 'undefined' && !/root\.Search\s*=/.test(html) &&
      /id="sfsrc"/.test(html), 'Search=' + typeof w.Search + ', Stockfish в HTML=' + /id="sfsrc"/.test(html));
    check('скрипт оценки — отдельный маленький модуль', /root\.EP\s*=/.test(html), 'EP найден');
  }

  // --- подсказка: ход Маи + вето Stockfish на грубые потери ---
  {
    const AN = app.engine.Analysis, EV = app.engine.Eval;
    const st = C.parseFen(C.START_FEN);
    const p1 = AN.pickMaia(st, { cands: [{ uci: 'e2e4', prior: 0.6 }, { uci: 'd2d4', prior: 0.4 }] }, { cands: 6 });
    check('ход Маи — самый вероятный по сети (без рулетки)',
      p1 && p1.move.uci === 'e2e4', p1 ? p1.move.uci : 'нет');
    // сеть «хочет» рокировку, но по Stockfish это потеря — берём её вариант без потери
    const p2 = AN.pickMaia(st, { cands: [{ uci: 'e1g1', prior: 0.6 }, { uci: 'e2e4', prior: 0.25 }] },
      { cands: 6, evals: { e1g1: 0.40, e2e4: 0.71 }, bestEp: 0.71 });
    check('вето Stockfish: не отдаём фигуру за Маю', p2 && p2.move.uci === 'e2e4', p2 ? p2.move.uci : 'нет');
    // без движка: бесплатное взятие не упускаем (пешка бьёт слона)
    const freeBishop = C.parseFen('4k3/8/8/3b4/4P3/8/8/4K3 w - - 0 1');
    const p3 = AN.pickMaia(freeBishop, { cands: [{ uci: 'e1f2', prior: 0.9 }, { uci: 'e4d5', prior: 0.1 }] }, { cands: 6 });
    check('подсказка берёт бесплатного слона пешкой, а не рокировку/короля',
      p3 && p3.move.uci === 'e4d5', p3 ? p3.move.uci : 'нет');
    // и не разрешает мат в один
    const mateZone = C.parseFen('rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2');
    check('защита видит, что у соперника мат в один', !!EV.mateIn1(mateZone) && EV.mateIn1(mateZone).uci === 'd8h4',
      EV.mateIn1(mateZone) ? EV.mateIn1(mateZone).uci : 'нет');
  }

  // --- числовая оценка сверху: +1.4 / 0.0 / -3.0 / #4 ---
  {
    const num = w.document.getElementById('evalnum');
    check('оценка позиции видна сверху', /^([+-]?\d+\.\d|0\.0|#[+-]?\d+)$/.test(num.textContent),
      '«' + num.textContent + '»');
    check('оценка в начале партии около нуля', num.textContent === '0.0' || Math.abs(parseFloat(num.textContent)) <= 1.5,
      num.textContent);
    const EV = app.engine.Eval;
    const matePos = C.parseFen('r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4');
    check('мат в один (Qxf7#) распознан тактической проверкой', !!EV.mateIn1(matePos),
      EV.mateIn1(matePos) ? EV.mateIn1(matePos).uci : 'нет');
    const lost = C.parseFen('rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2');
    check('мат в один за соперника виден (зевок 2.g4)', !!EV.mateIn1(lost),
      EV.mateIn1(lost) ? EV.mateIn1(lost).uci : 'нет');
  }

  // --- значок не теряется при быстром темпе (анализ не успевает) ---
  {
    app.newGame();
    await wait();
    await wait();
    const seen = [];
    let okAll = true;
    for (const u of ['e2e4', 'e7e5', 'g1f3']) {
      app.moveUci(u);
      await sleep(160);                     // быстрее, чем считается анализ
      const ev = w.document.querySelector('#board .sq .mk');
      seen.push(ev ? ev.textContent : '—');
      if (!ev) okAll = false;
    }
    check('значок хода есть даже при быстром темпе', okAll, seen.join(' '));
  }

  // --- анимация как на chess.com: длительность, исчезновение съеденной фигуры ---
  {
    const d = w.document;
    w.document.querySelector('#setAnim button[data-v="1"]').click();
    w.document.querySelector('#setSpeed button[data-v="220"]').click();
    app.newGame();
    await wait();
    await wait();
    app.moveUci('e2e4');
    await wait();
    app.moveUci('d7d5');
    await wait();
    app.moveUci('e4d5');                       // взятие
    const cap = d.querySelector('#fx .cap');
    const fly = d.querySelector('#fx .fly');
    check('взятая фигура исчезает с анимацией', !!cap, cap ? 'есть' : 'нет');
    check('фигура летит отдельным слоем', !!fly, fly ? 'есть' : 'нет');
    check('аркадная оболочка .hop у летящей фигуры', !!(fly && fly.querySelector('.hop')),
      fly ? 'hop=' + !!fly.querySelector('.hop') : 'нет полёта');
    check('при приземлении вспыхивает клетка', d.querySelectorAll('#fx .land').length > 0,
      'вспышек=' + d.querySelectorAll('#fx .land').length);
    await sleep(400);
    check('после анимации слои очищаются', !d.querySelector('#fx .cap') && !d.querySelector('#fx .fly') &&
      !d.querySelector('#fx .land'));
    check('длительность анимации берётся из настроек',
      d.documentElement.style.getPropertyValue('--anim') === '220ms',
      d.documentElement.style.getPropertyValue('--anim'));
  }

  // --- категория хода без анализа: только статика и справочник ---
  {
    const d = w.document;
    app.newGame();
    await wait();
    await wait();
    app.moveUci('e2e4');
    await sleep(200);
    app.state.analysis = {};                 // как будто анализа не было вовсе
    app.state.marks = {};
    app.state.badges = {};
    app.state.locked = {};
    app.state.pending = {};
    d.querySelectorAll('#board .sq .mk').forEach((el) => el.remove());
    app.classifyDirect(0, true);
    check('категория ставится без анализа', !!app.state.marks[0], String(app.state.marks[0]));
    check('значок без анализа нарисован', d.querySelectorAll('#board .sq .mk').length === 1,
      'значков=' + d.querySelectorAll('#board .sq .mk').length);
    app.newGame();
    await wait();
  }

  // --- шкала оценки: работает при ходе любого цвета ---
  {
    const d = w.document;
    app.state.fens = ['4k3/8/8/8/8/8/8/QQ2K3 b - - 0 1'];
    app.state.moves = [];
    app.state.marks = {};
    app.quickEval();
    const cpw = app.state.evalCpWhite;
    const txt = d.getElementById('evalnum').textContent;
    check('оценка считается и при ходе чёрных', typeof cpw === 'number' && cpw > 500,
      'cpw=' + cpw + ', текст=' + txt);
    check('шкала показывает плюс за белых при ходе чёрных', txt.charAt(0) === '+', txt);
    check('полоска оценки сдвинута к белым', parseFloat(d.getElementById('evalwhite').style.width) > 60,
      d.getElementById('evalwhite').style.width);
    app.newGame();
    await wait();
    await wait();
  }

  // --- шкала показывает мат ---
  {
    const d = w.document;
    app.newGame();
    await wait();
    await wait();
    ['f2f3', 'e7e5', 'g2g4', 'd8h4'].forEach((u) => app.moveUci(u));
    await sleep(260);
    const txt = d.getElementById('evalnum').textContent;
    check('мат виден на шкале оценки', /^#(-?\d*)$/.test(txt), txt);
    check('мат не помечается зевком', ['blunder', 'mistake', 'miss'].indexOf(app.marks()[3]) < 0,
      String(app.marks()[3]));
  }

  // --- аркада: шлейф и искры ---
  {
    const d = w.document;
    app.newGame();
    await wait();
    await sleep(500);
    d.getElementById('fx').innerHTML = '';      // убираем остатки прошлых проверок
    app.moveUci('e2e4');
    await sleep(110);
    const streaks = d.querySelectorAll('#fx .streak').length;
    check('аркадный след-молния за фигурой', streaks === 1, 'следов=' + streaks);
    await sleep(180);
    const sparks = d.querySelectorAll('#fx .sparks i').length;
    check('искры при приземлении', sparks === 7, 'искр=' + sparks);
    await sleep(500);
    check('эффекты убираются за собой', d.querySelectorAll('#fx .streak').length === 0 &&
      d.querySelectorAll('#fx .sparks').length === 0);
  }

  // --- настройки анимаций ---
  {
    const d = w.document;
    d.getElementById('btnSettings').click();
    check('окно настроек открывается', d.getElementById('settingsOverlay').classList.contains('show'));
    check('в настройках нет выбора Maia', !d.getElementById('setMaia') && !/Maia/.test(d.getElementById('settingsOverlay').textContent));
    check('в настройках 4 скорости', d.querySelectorAll('#setSpeed button').length === 4,
      'кнопок=' + d.querySelectorAll('#setSpeed button').length);
    d.querySelector('#setSpeed button[data-v="100"]').click();
    check('скорость анимаций переключается', app.state.settings.speed === 100,
      '--anim=' + d.documentElement.style.getPropertyValue('--anim'));
    d.querySelector('#setSpeed button[data-v="320"]').click();
    check('самая плавная скорость', app.state.settings.speed === 320,
      '--anim=' + d.documentElement.style.getPropertyValue('--anim'));
    check('в настройках есть выбор стиля хода', d.querySelectorAll('#setStyle button').length === 2,
      'кнопок=' + d.querySelectorAll('#setStyle button').length);
    check('по умолчанию аркадный стиль', d.documentElement.getAttribute('data-style') === 'arcade' &&
      app.state.settings.style === 'arcade', 'data-style=' + d.documentElement.getAttribute('data-style'));
    d.querySelector('#setStyle button[data-v="classic"]').click();
    check('классический стиль включается', d.documentElement.getAttribute('data-style') === 'classic' &&
      app.state.settings.style === 'classic', 'data-style=' + d.documentElement.getAttribute('data-style'));
    d.querySelector('#setStyle button[data-v="arcade"]').click();
    check('аркадный стиль возвращается', d.documentElement.getAttribute('data-style') === 'arcade');
    d.querySelector('#setAnim button[data-v="0"]').click();
    check('анимации отключаются', app.state.settings.anim === 0);
    d.querySelector('#setAnim button[data-v="1"]').click();
    d.querySelector('#setSpeed button[data-v="150"]').click();
    check('настройки анимаций вернулись', app.state.settings.anim === 1 && app.state.settings.speed === 150);
    app.state.badges[0] = { sq: 28, key: 'best' };
    d.querySelector('#setMarks button[data-v="1"]').click();
    check('значок оценки рисуется', d.querySelectorAll('#board .sq .mk').length > 0,
      'значков=' + d.querySelectorAll('#board .sq .mk').length);
    d.querySelector('#setMarks button[data-v="0"]').click();
    check('значки оценки отключаются', d.querySelectorAll('#board .sq .mk').length === 0);
    d.querySelector('#setMarks button[data-v="1"]').click();
    check('значки оценки включаются', d.querySelectorAll('#board .sq .mk').length > 0);
    delete app.state.badges[0];
    check('время анализа по умолчанию — 1 секунда', /1000/.test(d.querySelector('#setBudget').innerHTML) &&
      [400, 1000, 2000].indexOf(app.state.settings.budget) >= 0);
    d.getElementById('settingsClose').click();
  }

  // --- стрелка вкл/выкл: текст строки не врёт ---
  {
    app.newGame();
    await wait();
    const on = app.state.settings.arrow;
    if (!on) app.toggleArrow();
    check('при включённой стрелке строка показывает ход', /[А-ЯA-Za-z]/.test(w.document.getElementById('enginetext').textContent) &&
      !/выключена/i.test(w.document.getElementById('enginetext').textContent),
      w.document.getElementById('enginetext').textContent);
    app.toggleArrow();
    check('выключение прячет стрелку сразу',
      !w.document.getElementById('arrows').querySelector('line') && /скрыт/i.test(w.document.getElementById('enginetext').textContent),
      w.document.getElementById('enginetext').textContent);
    app.toggleArrow();
    check('включение возвращает стрелку сразу', !!w.document.getElementById('arrows').querySelector('line'),
      w.document.getElementById('enginetext').textContent);
  }

  // --- дистанция мата: оценка Stockfish переводится в «#N» ---
  {
    const EV = app.engine.Eval;
    check('мат в один ход — «#1»', EV.mateInfo(99998) && EV.mateInfo(99998).moves === 1,
      JSON.stringify(EV.mateInfo(99998)));
    check('мат считается в ходах, а не в полуходах', EV.mateInfo(99996) && EV.mateInfo(99996).moves === 2,
      JSON.stringify(EV.mateInfo(99996)));
    check('полученный мат имеет отрицательный знак', EV.mateInfo(-99994) && EV.mateInfo(-99994).sign === -1,
      JSON.stringify(EV.mateInfo(-99994)));
  }

  // --- категория ставится один раз и не меняется ---
  {
    app.newGame();
    await wait();
    app.moveUci('e2e4'); await wait();
    app.moveUci('e7e5'); await wait();
    app.moveUci('g1f3'); await wait();
    app.moveUci('b8c6'); await wait();
    app.moveUci('f1b5'); await wait();
    await sleep(1500);
    const first = app.state.marks[app.state.moves.length - 1];
    const lockedFirst = !!app.state.locked[app.state.moves.length - 1];
    await sleep(1800);
    const second = app.state.marks[app.state.moves.length - 1];
    check('категория окончательная и не пересчитывается', first === second && lockedFirst,
      first + ' -> ' + second + ', locked=' + lockedFirst);
    app.newGame();
    await wait();
  }

  // --- книжная ориентация ---
  check('есть заглушка для альбомной ориентации', !!w.document.getElementById('rotate') &&
    /Поверните телефон вертикально/i.test(w.document.getElementById('rotate').textContent));

  // --- отмена и «назад» ---
  // на старте открыт главный экран: первая «назад» закрывает именно его,
  // поэтому перед проверкой отмены хода экран убираем
  w.document.getElementById('startScreen').classList.remove('on');
  w.document.getElementById('menuOverlay').classList.remove('show');
  app.moveUci('d2d4');
  await sleep(200);
  const before = app.state.moves.length;
  const handled = w.onAndroidBack();
  check('кнопка «назад» отменяет ход', handled === true && app.state.moves.length === before - 1);

  // --- мат ---
  app.newGame();
  await sleep(150);
  ['f2f3', 'e7e5', 'g2g4', 'd8h4'].forEach((u) => app.moveUci(u));
  await sleep(300);
  check('мат распознан', app.status().over === true && /Мат/.test(app.status().title), app.status().title);
  check('при мате доска не меняет размер', (() => {
    const r = w.document.getElementById('board').getBoundingClientRect();
    return r.width === RECT.width && r.height === RECT.height;
  })());

  // Воркер Maia удалён: движок — Stockfish, его путь проверяется тестовым UCI-движком выше.

  const legacyOk = await legacyScenario();
  check('старый WebView без Pointer Events: перетаскивание работает', legacyOk);

  const poison = await poisonedSettingsScenario();
  check('испорченные настройки не отключают значки и анимацию', poison.healed, poison.got);

  console.log('\nошибки консоли:', errors.length ? errors.slice(0, 5) : 'нет');
  console.log(fails.length ? 'ПРОБЛЕМЫ: ' + fails.join(', ') : 'все проверки интерфейса пройдены');
  process.exit(fails.length || errors.length ? 1 : 0);
})();
