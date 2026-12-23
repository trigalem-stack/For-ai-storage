/*
 * Классификация ходов в стиле chess.com по данным анализа:
 *   before — анализ позиции ДО хода (epBest — лучшие ожидаемые очки ходящего)
 *   after  — анализ позиции ПОСЛЕ хода (ep — ожидаемые очки того, кто теперь ходит,
 *            то есть соперника; значит ходящий получил 1 - ep)
 * Потеря = before.epBest - (1 - after.ep) — в «ожидаемых очках» (0…1), как на chess.com.
 * Порог: 0.02 лучший, 0.05 отличный, 0.10 хороший, 0.13 неточность, 0.20 ошибка,
 *        0.30 промах/зевок.
 * Возвращает ключ категории, который интерфейс превращает в значок и цвет.
 */
(function (root) {
  'use strict';

  var LABELS = {
    brilliant: { name: 'Бриллиант', short: 'Бриллиант', sym: '!!', color: '#26c2a3', big: true },
    great: { name: 'Замечательный ход', short: 'Замечательный', sym: '!', color: '#749bbf', big: true },
    best: { name: 'Лучший ход', short: 'Лучший', sym: '★', color: '#81b64c', big: false },
    excellent: { name: 'Отличный ход', short: 'Отличный', sym: '✓', color: '#81b64c', big: false },
    good: { name: 'Хороший ход', short: 'Хороший', sym: '✓', color: '#95bb4a', big: false },
    book: { name: 'Теоретический ход', short: 'Теория', sym: '≣', color: '#a88865', big: false },
    interesting: { name: 'Интересный ход', short: 'Интересный', sym: '!?', color: '#a06cc4', big: false },
    inaccuracy: { name: 'Неточность', short: 'Неточность', sym: '?!', color: '#f7c631', big: false },
    mistake: { name: 'Ошибка', short: 'Ошибка', sym: '?', color: '#ffa459', big: false },
    miss: { name: 'Промах', short: 'Промах', sym: '×', color: '#ff7769', big: false },
    blunder: { name: 'Зевок', short: 'Зевок', sym: '??', color: '#fa412d', big: false },
    forced: { name: 'Вынужденный ход', short: 'Вынужденный', sym: '→', color: '#9c9a97', big: false }
  };

  // дебютный «учебник»: ходы, которые в теории встречаются постоянно.
  // Нужен, чтобы «Теория» появлялась с первого хода, ещё до анализа.
  var BOOK = {};
  ('e2e4 d2d4 c2c4 g1f3 b1c3 e2e3 d2d3 g2g3 b2b3 a2a3 h2h3 f2f4 b2b4 g2g4 h2h4 ' +
    'e7e5 c7c5 e7e6 c7c6 g8f6 b8c6 d7d5 d7d6 g7g6 b7b6 a7a6 h7h6 f7f5 b7b5 f7f6 h7h5 ' +
    'f1b5 f1c4 f1d3 f1e2 c1g5 c1f4 c1e3 c8g4 c8f5 c8e6 f8b4 f8c5 f8e7 f8d6 f8g7 ' +
    'b1a3 b1d2 g1h3 g8h6 b8a6 b8d7 f6g4 f3g5 ' +
    'd1d2 d1d3 d1e2 d1c2 d8d7 d8d6 d8e7 a1b1 f1e1 f8e8 h1f1 h1e1 d1e1 d8e8 ' +
    'c2c3 c7c6 d2d4 d7d5 e4e5 d4d5 c4c5 f4f5 e5d5 c5d5 ' +
    'e4d5 e5d4 c4d5 c5d4 d4c5 d5c4 f3e5 c6e5 e4f5 c4f1 e5f6 d5e4 ' +
    'e1g1 e8g8 e1c1 e8c8 b5c6 b4c3 g5f6 g4f3 c1b2 c8b7 a2a4 h2h4 a7a5 h7h5 ' +
    'b2b4 b7b5 b4b5 a2a4 a4b5 f1g2 f8g7 b1c3 g8f6 g1f3 g1e2 c3e2 ' +
    'd1b3 d8b6 c1a3 c8a6 f3d4 f6d5 c4c3 c5c4 c3d4 d5b4').split(' ').forEach(function (u) { BOOK[u] = 1; });

  var VAL = { 1: 1, 2: 3, 3: 3, 4: 5, 5: 9, 6: 100 };

  // сколько материала отдаёт ход: фигура под боем минус взятый материал
  function materialGiven(posBefore, move, posAfter) {
    var piece = Math.abs(posBefore.squares[move.from]);
    var captured = move.ep ? 1 : (posBefore.squares[move.to] ? Math.abs(posBefore.squares[move.to]) : 0);
    var side = posBefore.turn;
    var gained = captured ? VAL[captured] : 0;
    var target = move.promo || piece;
    var attacked = root.Chess.isAttacked(posAfter.squares, move.to, -side);
    var defended = root.Chess.isAttacked(posAfter.squares, move.to, side);
    var risk = attacked ? (defended ? VAL[target] * 0.35 : VAL[target]) : 0;
    return Math.max(0, risk - gained);
  }

  // порядок «серьёзности»: чем больше число, тем хуже ход
  var SEVERITY = {
    brilliant: 0, great: 1, best: 2, book: 3, excellent: 4, good: 5,
    interesting: 6, inaccuracy: 7, mistake: 8, miss: 9, blunder: 10, forced: 2
  };
  var REPLY_BIAS = 0.05;   // поправка: у соперника всегда есть «лучший ответ»

  function byLoss(loss, ctx) {
    if (loss <= 0.02) return 'best';
    if (loss <= 0.05) return 'excellent';
    if (loss <= 0.10) return 'good';
    if (loss <= 0.14 && ctx.sharp) return 'interesting';
    if (loss <= 0.14) return 'inaccuracy';
    if (loss <= 0.20) return 'mistake';
    if (ctx.bestEp >= 0.72 && ctx.played >= 0.42) return 'miss';
    return 'blunder';
  }

  // максимальный материальный выигрыш соперника прямым взятием в позиции после хода
  // (простая SEE: ценность взятой фигуры минус ценность бьющей, если её защищают)
  function threatGain(posAfter) {
    var squares = posAfter.squares, side = posAfter.turn;
    var ms = root.Chess.legalMoves(posAfter);
    var best = 0;
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i];
      var victim = m.ep ? 1 : (squares[m.to] ? Math.abs(squares[m.to]) : 0);
      if (!victim) continue;
      var attacker = Math.abs(squares[m.from]);
      var defended = root.Chess.isAttacked(squares, m.to, -side);
      var gain = VAL[victim] - (defended ? VAL[attacker] : 0);
      if (m.promo) gain += VAL[m.promo] - 1;
      if (gain > best) best = gain;
    }
    return best;
  }

  /*
   * input: {before, after, move, moveUci, ply, isCheck, isCapture, posBefore, posAfter,
   *         forced, verify:{ep}}
   * before — анализ позиции до хода, after — после хода (после: {ep, epBest, cands}).
   * verify  — проверка вторым движком (ожидаемые очки ходящего в позиции после хода).
   */
  function classify(input) {
    var before = input.before, after = input.after;
    if (!before || !after) return null;
    if (input.forced || before.moves === 1) return 'forced';

    var afterEp = (after.ep === null || after.ep === undefined) ? 0.5 : after.ep;
    var played = 1 - afterEp;                                  // очки ходящего после его хода
    var bestEp = (before.epBest === undefined || before.epBest === null) ? before.ep : before.epBest;
    if (bestEp === undefined || bestEp === null) return null;
    var loss = Math.max(0, bestEp - played);

    var bestUci = before.best ? before.best.uci : null;
    var isBest = (bestUci && bestUci === input.moveUci) || loss <= 0.02;

    // насколько лучший ход отрывается от второго по оценке
    var second = -1;
    if (before.cands) {
      for (var i = 0; i < before.cands.length; i++) {
        var c = before.cands[i];
        if (c.uci === bestUci || c.ep === undefined) continue;
        if (c.ep > second) second = c.ep;
      }
    }
    var gap = second >= 0 ? Math.max(0, bestEp - second) : 0;

    var sacrifice = 0;
    if (input.move && input.posBefore && input.posAfter) {
      sacrifice = materialGiven(input.posBefore, input.move, input.posAfter);
    }
    var ctx = { sharp: sacrifice >= 1 || !!input.isCheck || !!input.isCapture, bestEp: bestEp, played: played };

    var key;
    // теория: ход из дебютного справочника в первых ходах и без раздачи материала
    if (input.ply < 20 && BOOK[input.moveUci] && sacrifice < 1) key = 'book';
    // бриллиант: лучший ход с жертвой материала, позиция остаётся хорошей
    else if (isBest && sacrifice >= 1.2 && played >= 0.5) key = 'brilliant';
    // замечательный: единственный хороший ход
    else if (isBest && gap >= 0.12 && played >= 0.35) key = 'great';
    else key = byLoss(loss, ctx);

    // вторая проверка: не получил ли соперник сильный ответ (тактика в один ход)
    if (after.epBest !== null && after.epBest !== undefined &&
        after.cands && after.cands.length > 1 &&
        key !== 'brilliant' && key !== 'great' && key !== 'book') {
      var tacticalLoss = Math.max(0, bestEp - (1 - after.epBest) - REPLY_BIAS);
      var keyT = byLoss(tacticalLoss, ctx);
      if (SEVERITY[keyT] > SEVERITY[key]) key = keyT;
    }

    // проверка вторым движком: что соперник получает после хода (мат в один ход / материал)
    if (key !== 'brilliant' && key !== 'great') {
      var threat = after.threat || 0;
      if (key === 'book') threat = 0;      // теорию проверяем только на мат
      var keyT2 = null;
      if (after.mate && bestEp >= 0.30) keyT2 = 'blunder';
      else if (threat >= 3 && bestEp >= 0.35) keyT2 = 'blunder';
      else if (threat >= 2 && bestEp >= 0.45) keyT2 = 'mistake';
      else if (threat >= 1.2 && bestEp >= 0.55) keyT2 = 'inaccuracy';
      if (keyT2 && SEVERITY[keyT2] > SEVERITY[key]) key = keyT2;
    }

    // перепроверка вторым движком: если он сильно расходится, снимаем «бриллиант»/«замечательный»
    if ((key === 'brilliant' || key === 'great') && input.verify && input.verify.ep !== null &&
        input.verify.ep !== undefined && input.verify.ep < played - 0.22) {
      key = 'best';
    }
    return key;
  }


  /*
   * «Готовый ход»: перебор кандидатов Маи вторым движком.
   * Возвращает ровно один ход + оценку позиции для шкалы сверху.
   *   pick.move  — {uci, san?, ev (сантипешки за ходящего), mateIn, prior}
   *   pick.eng   — {cp, best, mateIn, depth}  (оценка позиции, с точки зрения ходящего)
   */
  function pickMove(pos, maia, opts) {
    var C = root.Chess, S = root.Search;
    opts = opts || {};
    var t0 = Date.now();
    // глубина 3 — заметно стабильнее: на 4 неполный перебор давал скачки ±1.3
    var deep = S.search(pos, { depth: opts.depth || 3, timeMs: opts.timeMs || 110, qdepth: 3 });
    var eng = {
      cp: deep.cp,
      best: deep.best ? C.moveToUci(deep.best) : null,
      mateIn: deep.mateIn,
      depth: deep.depth,
      nodes: deep.nodes
    };
    var cands = (maia && maia.cands ? maia.cands : []).slice(0, opts.cands === undefined ? 5 : opts.cands);
    var list = [], i;
    for (i = 0; i < cands.length; i++) {
      if (cands[i] && cands[i].move) list.push({ uci: cands[i].uci, move: cands[i].move, prior: cands[i].prior || 0 });
    }
    if (deep.best) {
      var deepUci = C.moveToUci(deep.best), known = false;
      for (i = 0; i < list.length; i++) if (list[i].uci === deepUci) known = true;
      if (!known) list.push({ uci: deepUci, move: deep.best, prior: 0 });
    }
    var best = null;
    for (i = 0; i < list.length; i++) {
      var it = list[i], r;
      try {
        r = S.searchMove(pos, it.move, { depth: opts.verifyDepth || 2, qdepth: 2, timeMs: 40 });
      } catch (e) { continue; }
      // оценка хода ходящим + небольшой бонус за «человечность» хода по Мае
      // и приоритет ходу, который движок считает лучшим при более глубоком поиске
      var score = r.cp + (it.prior || 0) * 10 + (eng.best && it.uci === eng.best ? 18 : 0);
      if (!best || score > best.score) {
        best = { score: score, uci: it.uci, ev: r.cp, mateIn: r.mateIn, prior: it.prior };
      }
    }
    return { move: best, eng: eng, checked: list.length, ms: Date.now() - t0 };
  }

  root.Analysis = {
    LABELS: LABELS,
    classify: classify,
    materialGiven: materialGiven,
    threatGain: threatGain,
    pickMove: pickMove,
    lossOf: function (before, after) {
      if (!before || !after) return null;
      var bestEp = (before.epBest === undefined || before.epBest === null) ? before.ep : before.epBest;
      var ep = (after.ep === null || after.ep === undefined) ? 0.5 : after.ep;
      return Math.max(0, bestEp - (1 - ep));
    }
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
