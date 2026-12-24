// Онлайн-партия: два окна приложения соединяются через имитацию PeerJS в памяти.
// Проверяем: создание, вход по коду, ходы в обе стороны, блокировку чужих фигур,
// отмену в онлайне, сохранение в «Партиях» и продолжение после переподключения.
// Настоящий брокер PeerJS и WebRTC здесь не проверяются (нет сети) — см. README.
const fs = require('fs');
const path = require('path');
let JSDOM, VirtualConsole;
try { ({ JSDOM, VirtualConsole } = require('jsdom')); } catch (e) {
  console.log('jsdom не установлен — пропускаем тест онлайна'); process.exit(0);
}
const htmlFile = fs.readFileSync(path.join(__dirname, '..', 'index.html'), 'utf8');
// без настоящего PeerJS (он нужен сети); вместо него — FakePeer ниже
let html = htmlFile.replace(/<script id="peerjs-lib">[\s\S]*?<\/script>/, '<script id="peerjs-lib"></script>');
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
      if (!ms.length) { out('info depth 0 score cp 0 multipv 1 pv none'); out('bestmove (none)'); return; }
      for (var i = 0; i < n; i++) out('info depth 4 score cp 0 multipv ' + (i + 1) + ' pv ' + C.moveToUci(ms[i]));
      out('bestmove ' + C.moveToUci(ms[ms.length - 1]));
    }
  };
  return Promise.resolve(cfg);
};
/*${' '.repeat(6000)}*/`;
html = html.replace(/(<script type="text\/plain" id="sfsrc">)[\s\S]*?(<\/script>)/, (m, a, b) => a + FAKE_SF + b);

// ---- имитация PeerJS: общий брокер в памяти ----
const hub = { peers: {} };
class Emitter {
  constructor() { this.h = {}; }
  on(ev, fn) { (this.h[ev] = this.h[ev] || []).push(fn); return this; }
  emit(ev, ...a) { (this.h[ev] || []).slice().forEach((f) => f(...a)); }
}
class FakeConn extends Emitter {
  constructor() { super(); this.open = false; this.closed = false; this.other = null; }
  send(data) {
    if (!this.open || !this.other) return;
    const o = this.other, copy = JSON.parse(JSON.stringify(data));
    setTimeout(() => { if (!o.closed) o.emit('data', copy); }, 2);
  }
  close() {
    if (this.closed) return;
    this.closed = true; this.open = false; this.emit('close');
    const o = this.other;
    if (o && !o.closed) { o.closed = true; o.open = false; o.emit('close'); }
  }
}
class FakePeer extends Emitter {
  constructor(id) {
    super();
    this.id = id || ('r' + Math.random().toString(36).slice(2, 10));
    this.open = false; this.destroyed = false; this.conns = [];
    if (hub.peers[this.id] && !hub.peers[this.id].destroyed) {
      this.destroyed = true;
      setTimeout(() => this.emit('error', { type: 'unavailable-id' }), 2);
      return;
    }
    hub.peers[this.id] = this;
    setTimeout(() => { if (!this.destroyed) { this.open = true; this.emit('open', this.id); } }, 2);
  }
  connect(id) {
    const a = new FakeConn();
    const target = hub.peers[id];
    setTimeout(() => {
      if (!target || target.destroyed || !target.open) { this.emit('error', { type: 'peer-unavailable' }); return; }
      const b = new FakeConn();
      a.other = b; b.other = a; a.open = true; b.open = true;
      target.conns.push(b); this.conns.push(a);
      target.emit('connection', b);
      a.emit('open');
    }, 2);
    return a;
  }
  destroy() {
    if (this.destroyed) return;
    this.destroyed = true; this.open = false;
    if (hub.peers[this.id] === this) delete hub.peers[this.id];
    this.conns.forEach((c) => c.close());
  }
  reconnect() { }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
function makeWin(storage) {
  const vc = new VirtualConsole();
  const dom = new JSDOM(html, {
    runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://localhost/index.html', virtualConsole: vc,
    beforeParse(win) {
      win.Peer = FakePeer;
      try {
        win.localStorage.setItem('maia1900chess.v3.settings.v2', JSON.stringify({ bot: 0, live: 1 }));
        for (const k of Object.keys(storage || {})) win.localStorage.setItem(k, storage[k]);
      } catch (e) { }
    }
  });
  return dom.window;
}
function storageOf(win) {
  const out = {};
  for (let i = 0; i < win.localStorage.length; i++) { const k = win.localStorage.key(i); out[k] = win.localStorage.getItem(k); }
  return out;
}

(async () => {
  let ok = true;
  const check = (name, cond, extra) => { console.log((cond ? 'OK   ' : 'FAIL ') + name + (extra ? ' — ' + extra : '')); if (!cond) ok = false; };

  const A = makeWin();           // хост
  await sleep(800);
  const a = A.__app;
  check('приложение запустилось', !!a);
  if (!a) process.exit(1);

  a.online.create('Тест', 'w');
  await sleep(120);
  const code = a.state.online && a.state.online.code;
  check('хост занял место L01', code === 'L01', String(code));
  check('хост ждёт игрока (роль host, белые)', a.state.online.role === 'host' && a.state.online.color === 'w');
  check('партия попала в «Партии» с кодом', JSON.stringify(storageOf(A)).includes(code));

  const B = makeWin();           // гость
  await sleep(800);
  const b = B.__app;
  b.online.join(code);
  await sleep(400);
  check('гость подключился к партии', b.state.online && b.state.online.role === 'guest');
  check('гость получил чёрные от хоста', b.state.online.color === 'b', String(b.state.online.color));
  check('хост видит соперника', a.state.online.opp === 'Игрок', String(a.state.online.opp));

  // ход белых на стороне хоста
  a.moveUci('e2e4');
  await sleep(200);
  check('ход хоста дошёл до гостя', b.state.moves.length === 1 && b.state.moves[0].uci === 'e2e4', 'ходов=' + b.state.moves.length);

  // гость не может сыграть фигурой хоста (сейчас ходят чёрные, e2 — белые)
  // клетки движка: индекс = ранг*8 + файл (e2 = 12). Сейчас ход чёрных.
  // хост (белые) пытается сыграть чёрной пешкой e7 (52 -> 36): легально для чёрных, но не его ход
  check('хост не может ходить чёрной пешкой', a.tryMove(52, 36) === false && a.state.moves.length === 1, 'ходов=' + a.state.moves.length);
  // гость (чёрные) пытается сыграть белой пешкой d2 (11 -> 27): не его фигура и не его ход
  check('гость не ходит белой пешкой', b.tryMove(11, 27) === false && b.state.moves.length === 1, 'ходов=' + b.state.moves.length);
  // ход чёрных у гостя
  // свой ход гостя — тем же путём, что и касание по доске
  check('гость ходит своей чёрной пешкой e7e5', b.tryMove(52, 36) === true);
  await sleep(200);
  check('ход гостя дошёл до хоста', a.state.moves.length === 2 && a.state.moves[1].uci === 'e7e5', 'ходов=' + a.state.moves.length);

  // отмена — только с согласия соперника
  a.undo();
  await sleep(150);
  check('отмена ждёт согласия (ходов ещё 2, у гостя запрос)', a.state.moves.length === 2 && !!a.online.prop() && b.online.pendingAsk());
  b.online.answer(true);
  await sleep(250);
  check('после согласия ход отменён у обоих', a.state.moves.length === 1 && b.state.moves.length === 1, 'хост=' + a.state.moves.length + ' гость=' + b.state.moves.length);
  check('после отмены доступен «Вернуть» у инициатора', a.state.redoStack && a.state.redoStack.length === 1);
  // возврат — тоже с согласия
  a.redo();
  await sleep(150);
  b.online.answer(true);
  await sleep(250);
  check('возврат хода с согласия соперника', a.state.moves.length === 2 && b.state.moves.length === 2, 'хост=' + a.state.moves.length + ' гость=' + b.state.moves.length);
  // ничья: отказ — партия продолжается
  a.online.propose('draw');
  await sleep(150);
  b.online.answer(false);
  await sleep(200);
  check('отказ от ничьи — партия идёт', !a.state.ended && !b.state.ended && a.state.moves.length === 2 && !a.online.prop());

  // сохранение: запись партии с кодом у обоих
  check('хост сохранил онлайн-партию', JSON.stringify(storageOf(A)).includes(code));
  check('гость сохранил онлайн-партию', JSON.stringify(storageOf(B)).includes(code));

  // обрыв связи: гость закрывает соединение и перезапускается; хост ждёт
  b.online.drop();
  await sleep(120);
  check('хост видит обрыв в статусе', /отключился/.test(a.online.status() || ''), String(a.online.status()));

  const storeB = storageOf(B);
  const B2 = makeWin(storeB);    // «перезапуск» гостя
  await sleep(1200);
  const b2 = B2.__app;
  check('гость после перезапуска продолжил партию', b2.state.online && b2.state.online.code === code && b2.state.moves.length === 2, 'ходов=' + b2.state.moves.length);
  a.moveUci('d2d4');
  await sleep(300);
  check('после переподключения ход хоста дойдёт до гостя', b2.state.moves.length === 3 && b2.state.moves[2].uci === 'd2d4', 'ходов=' + b2.state.moves.length);

  // сохранение переживает перезапуск с той же позиции
  check('позиция совпадает у обоих', a.fen() === b2.fen(), a.fen() + ' | ' + b2.fen());

  // сдача: соперник получает победу, сдавший — поражение; место на брокере освобождается
  b2.online.resign();
  b2.online.confirmAsk();
  await sleep(200);
  check('сдача: сдавший проиграл', /Вы сдались/.test(b2.online.status() || '') && b2.state.ended === true, String(b2.online.status()));
  check('сдача: соперник выиграл', /Соперник сдался/.test(a.online.status() || '') && a.state.ended === true, String(a.online.status()));
  await sleep(1600);
  check('после итога место L01 освобождено на брокере', !hub.peers['trig-L01'] || hub.peers['trig-L01'].destroyed);

  // открытые партии: два хоста занимают L01 и L02, третий игрок их видит
  const D = makeWin();
  await sleep(600);
  D.__app.online.create('Вторая', 'b');
  await sleep(120);
  const E = makeWin();
  await sleep(600);
  E.__app.online.create('Третья', 'w');
  await sleep(120);
  check('второй хост занял L02, если L01 занято', E.__app.state.online.code === 'L02', String(E.__app.state.online.code));
  const F = makeWin();
  await sleep(600);
  const found = await new Promise((resolve) => F.__app.online.scan((list, err) => resolve({ list, err })));
  const names = (found.list || []).map((g) => g.name + '/' + g.code).sort().join(',');
  check('список открытых партий показывает оба места', names === 'Вторая/L01,Третья/L02', names + (found.err ? ' (ошибка сети)' : ''));

  console.log(ok ? '\nонлайн работает' : '\nонлайн: есть ошибки');
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.log('FAIL исключение: ' + (e && e.stack || e)); process.exit(1); });
