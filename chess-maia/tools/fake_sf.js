/*
 * Заглушка Stockfish для тестов в jsdom. Настоящий движок (WASM в Worker)
 * там не запускается, поэтому подменяем Worker на «малый UCI»: он отвечает
 * на uci/isready/setoption/position/go и отдаёт первые ходы по порядку
 * с оценкой 0. Логика интерфейса проверяется той же.
 *
 *   const html = require('./fake_sf').patchHtml(htmlFile, delayMs);
 */
'use strict';

function fakeEngineScript(delayMs) {
  return `(function () {
  var DELAY = ${Number(delayMs) || 0};
  function FakeWorker() { this.onmessage = null; this.onerror = null; this._fen = null; this._mpv = 1; }
  FakeWorker.prototype.postMessage = function (cmd) {
    var self = this;
    cmd = String(cmd);
    function out(l) { setTimeout(function () { if (self.onmessage) self.onmessage({ data: l }); }, DELAY); }
    if (cmd === 'uci') { out('id name FakeSF'); out('uciok'); }
    else if (cmd === 'isready') out('readyok');
    else if (cmd.indexOf('setoption name MultiPV value') === 0) this._mpv = +cmd.split(' ').pop();
    else if (cmd.indexOf('position fen ') === 0) this._fen = cmd.slice(13);
    else if (cmd.indexOf('go ') === 0) {
      var C = window.Chess, EPm = window.EP, pos = C.parseFen(this._fen), ms = C.legalMoves(pos), n = Math.min(this._mpv, ms.length);
      if (!ms.length) {
        // позиция без ходов: мат или пат, как у настоящего движка
        out('info depth 0 score ' + (C.inCheck(pos) ? 'mate 0' : 'cp 0') + ' multipv 1 pv none');
        out('bestmove (none)'); return;
      }
      // оценка каждого хода — статическая оценка позиции после него (с точки зрения
      // стороны, которая ходит); линии сортируются по ней, как у настоящего движка
      var scored = ms.map(function (m) {
        var np = C.makeMove(pos, m);
        // мат в один ход у соперника — настоящий движок его видит: оценка ±(MATE−1)
        // сам ход ставит мат — ходящему оценка +(MATE−1)
        if (!C.legalMoves(np).length && C.inCheck(np)) return { uci: C.moveToUci(m), cp: EPm.MATE - 1 };
        var m1 = EPm.mateIn1(np);
        if (m1) return { uci: C.moveToUci(m), cp: -(EPm.MATE - 1) };
        return { uci: C.moveToUci(m), cp: -Math.round(EPm.evaluate(np)) };
      }).sort(function (a, b) { return b.cp - a.cp; });
      for (var i = 0; i < n; i++) out('info depth 4 score cp ' + scored[i].cp + ' multipv ' + (i + 1) + ' pv ' + scored[i].uci);
      out('bestmove ' + scored[0].uci);
    }
  };
  FakeWorker.prototype.terminate = function () {};
  window.Worker = FakeWorker;
  URL.createObjectURL = function () { return 'blob:fake'; };
})();`;
}

// вставляет заглушку перед основным скриптом приложения
function patchHtml(html, delayMs) {
  const pre = '<script>' + fakeEngineScript(delayMs) + '</script>\n';
  const at = html.indexOf('<script data-src="ep">');
  if (at < 0) throw new Error('в HTML нет метки основного скрипта');
  return html.slice(0, at) + pre + html.slice(at);
}

module.exports = { patchHtml };
