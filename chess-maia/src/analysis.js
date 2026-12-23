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
    best: { name: 'Лучший ход', short: 'Лучший', sym: '★', color: '#6fbf3d', big: false,
      svg: '<svg viewBox="0 0 24 24" fill="#fff"><path d="M12 3.1l2.7 5.6 6.1.9-4.4 4.3 1.1 6.1-5.5-3-5.5 3 1.1-6.1L3.2 9.6l6.1-.9z"/></svg>' },
    excellent: { name: 'Отличный ход', short: 'Отличный', sym: '✓', color: '#8fbe55', big: false,
      svg: '<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M2.5 12.6l3.8 3.8 6.6-7.6"/><path d="M10.6 16.4l1.6 1.6 8.3-9.6"/></svg>' },
    good: { name: 'Хороший ход', short: 'Хороший', sym: '✓', color: '#b0c470', big: false,
      svg: '<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4.5 12.8l4.6 4.6L19.5 6.8"/></svg>' },
    book: { name: 'Теоретический ход', short: 'Теория', color: '#a88865', big: false,
      svg: '<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5.6A2.6 2.6 0 0 1 6.6 3H19v14.4H6.6A2.6 2.6 0 0 0 4 20z"/><path d="M4 20a2.6 2.6 0 0 1 2.6-2.6H19V21H6.6"/></svg>' },
    interesting: { name: 'Интересный ход', short: 'Интересный', sym: '!?', color: '#a06cc4', big: false },
    inaccuracy: { name: 'Неточность', short: 'Неточность', sym: '?!', color: '#f7c631', big: false },
    mistake: { name: 'Ошибка', short: 'Ошибка', sym: '?', color: '#ffa459', big: false },
    miss: { name: 'Промах', short: 'Промах', sym: '×', color: '#ff7769', big: false },
    blunder: { name: 'Зевок', short: 'Зевок', sym: '??', color: '#fa412d', big: false },
    forced: { name: 'Вынужденный ход', short: 'Вынужденный', color: '#9c9a97', big: false,
      svg: '<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12h13"/><path d="M12 5.5l6.5 6.5L12 18.5"/></svg>' }
  };

  // Дебютный справочник ПО ПОЗИЦИЯМ: «теория» только там, где действительно
  // известная линия, а не любой похожий ход. Ключ — расстановка + чей ход.
  var BOOK_LINES = [
    'e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4 c3d4 c5b4 b1c3',
    'e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8',
    'e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4 d2d4 e4d6 b5c6 d7c6 d4e5 d6f5',
    'e2e4 e7e5 g1f3 b8c6 b1c3 g8f6 f1b5 f8b4 e1g1 e8g8 d2d3 d7d6',
    'e2e4 e7e5 g1f3 b8c6 d2d4 e5d4 f3d4 g8f6 d4c6 b7c6 e4e5 d8e7',
    'e2e4 e7e5 g1f3 g8f6 f3e5 d7d6 e5f3 f6e4 d2d4 d6d5 f1d3 f8e7',
    'e2e4 e7e5 b1c3 g8f6 f2f4 d7d5 f4e5 f6e4 g1f3 f8e7',
    'e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e6 f2f4 f8e7',
    'e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6 f1e2 f8g7 e1g1 e8g8',
    'e2e4 c7c5 b1c3 b8c6 g2g3 g7g6 f1g2 f8g7 d2d3 d7d6',
    'e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e6',
    'e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7',
    'e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3',
    'e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6',
    'e2e4 d7d5 e4d5 d8d5 b1c3 d5a5 d2d4 g8f6 g1f3 c8g4',
    'e2e4 d7d6 d2d4 g8f6 b1c3 g7g6 f2f4 f8g7 g1f3 e8g8',
    'e2e4 g7g6 d2d4 f8g7 b1c3 d7d6 f2f4 g8f6 g1f3 e8g8',
    'd2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8 g1f3 b8d7',
    'd2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4 c7c5 e1g1 a7a6',
    'd2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5 e2e3 e7e6',
    'd2d4 d7d5 c2c4 e7e5 d4e5 d5d4 g1f3 b8c6',
    'd2d4 g8f6 c2c4 e7e6 b1c3 f8b4 e2e3 e8g8 f1d3 d7d5 g1f3 c7c5',
    'd2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 d7d6 g1f3 e8g8 f1e2 e7e5',
    'd2d4 g8f6 c2c4 g7g6 b1c3 d7d5 g1f3 f8g7 c4d5 f6d5 e2e4 d5c3 b2c3',
    'd2d4 g8f6 c2c4 e7e6 g1f3 d7d5 g2g3 f8e7 f1g2 e8g8 e1g1',
    'd2d4 g8f6 c2c4 c7c5 d4d5 e7e6 b1c3 e6d5 c4d5 d7d6',
    'd2d4 g8f6 g1f3 d7d5 c1f4 c7c5 e2e3 b8c6 c2c3 e7e6',
    'c2c4 e7e5 b1c3 g8f6 g2g3 d7d5 c4d5 f6d5 f1g2 d5b6 g1f3 b8c6',
    'c2c4 c7c5 g1f3 g8f6 b1c3 b8c6 g2g3 g7g6 f1g2 f8g7',
    'g1f3 g8f6 c2c4 e7e6 b1c3 d7d5 d2d4 f8e7',
    'g1f3 d7d5 g2g3 g8f6 f1g2 e7e6 e1g1 f8e7 d2d4',
    'g1f3 c7c5 c2c4 g8f6 b1c3 b8c6 g2g3 g7g6',
    'e2e3 e7e5 d2d4 e5d4 e3d4 d7d5',
    'b1c3 e7e5 d2d4 e5d4 d1d4 b8c6',
    'b2b3 e7e5 c1b2 g8f6 e2e3 f8e7',
    'g2g3 e7e5 f1g2 d7d5 g1f3 b8c6',
    'f2f4 d7d5 g1f3 g8f6 e2e3 c7c5',
    'd2d3 e7e5 g1f3 b8c6 g2g3 g8f6',
    'b2b4 e7e5 c1b2 f8b4',
    'e2e4 g8f6 e4e5 f6d5 d2d4 d7d6 g1f3',
    'e2e4 b8c6 d2d4 d7d5 b1c3',
    'e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5',
    'e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 d2d3 g8f6',
    'e2e4 e7e5 g1f3 b8c6 d2d4 e5d4 f3d4 f8c5',
    'e2e4 e7e5 g1f3 b8c6 b1c3 g8f6 d2d4 e5d4',
    'd2d4 d7d5 c2c4 e7e6 b1c3 f8b4 e2e3 g8f6',
    'd2d4 d7d5 c2c4 c7c6 b1c3 g8f6 g1f3 e7e6',
    'd2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 e8g8',
    'd2d4 g8f6 g1f3 e7e6 c2c4 d7d5 b1c3',
    'e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f8e7 f1e1 d7d6 c2c3 e8g8',
    'e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7 f1e1 b7b5 a4b3 d7d6 c2c3 e8g8',
    'e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5c6 d7c6 e1g1 f7f6 d2d4 e5d4',
    'e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 d2d3 f8c5 c2c3 d7d6 e1g1 e8g8',
    'e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5',
    'e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5 d4b5 d7d6',
    'e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7 e4e5 f6d7 g5e7 d8e7',
    'e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6 h2h4 h7h6',
    'd2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4 c8f5',
    'd2d4 g8f6 c2c4 e7e6 g1f3 b7b6 g2g3 c8b7 f1g2 f8e7'
  ];
  var BOOK = null;   // строится один раз: ключ позиции -> разрешённые ходы
  function bookKey(pos) {
    var f = root.Chess.toFen(pos).split(' ');
    return f[0] + ' ' + f[1];
  }
  function buildBook() {
    BOOK = {};
    var C = root.Chess;
    for (var i = 0; i < BOOK_LINES.length; i++) {
      var parts = BOOK_LINES[i].split(' ');
      var pos = C.parseFen(C.START_FEN);
      for (var j = 0; j < parts.length; j++) {
        var mv = C.uciToMove(pos, parts[j]);
        if (!mv) break;
        var k = bookKey(pos);
        if (!BOOK[k]) BOOK[k] = {};
        BOOK[k][parts[j]] = 1;
        pos = C.makeMove(pos, mv);
      }
    }
  }
  function isBook(posBefore, uci) {
    if (!BOOK) { try { buildBook(); } catch (e) { BOOK = {}; } }
    if (!posBefore || !uci) return false;
    var b;
    try { b = BOOK[bookKey(posBefore)]; } catch (e) { return false; }
    return !!(b && b[uci]);
  }

  // стандартные значения движков (пешка/конь/слон/ладья/ферзь/король) в пешках
  var VAL = { 1: 1, 2: 3.2, 3: 3.3, 4: 5, 5: 9, 6: 100 };

  // сколько материала отдаёт ход: фигура под боем минус взятый материал
  function materialGiven(posBefore, move, posAfter) {
    var C = root.Chess;
    var side = posBefore.turn;
    var captured = move.ep ? 1 : (posBefore.squares[move.to] ? Math.abs(posBefore.squares[move.to]) : 0);
    var gained = captured ? VAL[captured] : 0;
    // сколько соперник реально выигрывает, взяв на клетке, куда мы пришли:
    // ценность нашей фигуры минус ценность его бьющей (если мы отыграем)
    var target = Math.abs(posAfter.squares[move.to]) || 0;
    var loss = 0;
    if (target) {
      var ms = C.legalMoves(posAfter);
      for (var i = 0; i < ms.length; i++) {
        if (ms[i].to !== move.to) continue;
        var attacker = Math.abs(posAfter.squares[ms[i].from]) || 0;
        var defended = C.isAttacked(posAfter.squares, move.to, side);   // мы отобьём?
        var net = VAL[target] - (defended ? VAL[attacker] : 0);
        if (net > loss) loss = net;
      }
    }
    // плюс фигуры, оставленные под боем в другом месте
    var elsewhere = Math.max(0, threatGain(posAfter) - loss);
    return Math.max(0, Math.max(loss, elsewhere) - gained);
  }

  // порядок «серьёзности»: чем больше число, тем хуже ход
  var SEVERITY = {
    brilliant: 0, great: 1, best: 2, book: 3, excellent: 4, good: 5,
    interesting: 6, inaccuracy: 7, mistake: 8, miss: 9, blunder: 10, forced: 2
  };
  var REPLY_BIAS = 0.05;   // поправка: у соперника всегда есть «лучший ответ»

  function byLoss(loss, ctx) {
    if (loss <= 0.02) return 'excellent';
    if (loss <= 0.05) return 'good';
    if (loss <= 0.10) return 'inaccuracy';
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
  function posAfterOr(input) { return input.posAfter || null; }

  // похоже ли на нормальный дебютный ход: пешки в центр, кони и слоны с
  // исходных полей, рокировка. Рокировка, ходы крайних пешек и ранние выходы
  // ферзя теорией не считаются
  function looksLikeOpening(posBefore, move) {
    if (!move || !posBefore || !posBefore.squares) return false;
    var sq = posBefore.squares;
    var pc = Math.abs(sq[move.from]) || 0;
    var home = posBefore.turn > 0 ? 0 : 6;
    var rank = (move.from >> 3);
    if (move.castle) return true;
    if (pc === 2 || pc === 3) return rank === home;            // конь/слон с исходного поля
    if (pc === 1) {
      var file = move.from & 7;
      if (file === 0 || file === 7) return false;              // a3/h3/a4/h4 — не теория
      return rank === home;                                    // пешка пошла с исходной горизонтали
    }
    return false;                                              // ферзь, ладья, король — не теория
  }

  function classify(input) {
    var before = input.before, after = input.after;
    if (!before || !after) return null;
    if (input.forced || before.moves === 1) return 'forced';

    // deep=false — данные из статической оценки: сложные категории не выдаём
    var deep = !!input.deep;
    var afterEp = (after.ep === null || after.ep === undefined) ? 0.5 : after.ep;
    var played = 1 - afterEp;                                  // очки ходящего после его хода
    var bestEp = (before.epBest === undefined || before.epBest === null) ? before.ep : before.epBest;
    if (bestEp === undefined || bestEp === null) return null;
    var loss = Math.max(0, bestEp - played);

    var bestUci = before.best ? before.best.uci : null;
    // «лучший» — строго ход №1 движка; потеря ≤2% без первого места — «отличный»
    var isBest = !!(bestUci && bestUci === input.moveUci);

    // отрыв лучшего хода от второго по оценке — основа «замечательного»
    var second = -1;
    if (before.cands) {
      for (var i = 0; i < before.cands.length; i++) {
        var c = before.cands[i];
        if (!c || c.uci === bestUci || c.ep === undefined || c.ep === null) continue;
        if (c.ep > second) second = c.ep;
      }
    }
    var gap = second >= 0 ? Math.max(0, bestEp - second) : 0;

    var sacrifice = 0;
    if (input.move && input.posBefore && input.posAfter) {
      sacrifice = materialGiven(input.posBefore, input.move, input.posAfter);
    }
    var ctx = { sharp: sacrifice >= 1 || !!input.isCheck || !!input.isCapture, bestEp: bestEp, played: played };

    // 1. теория: ход из известной линии этой позиции и без раздачи материала,
    //    плюс первые ходы партии, где потерь ещё нет (у chess.com дебютная
    //    книга огромна, поэтому «дебют = теория»)
    var opener = (input.ply === undefined || input.ply === null) ? 99 : input.ply;
    if (sacrifice < 1 && (isBook(input.posBefore, input.moveUci) ||
        (opener < 10 && loss <= 0.02 && !input.isMate && input.posBefore &&
          looksLikeOpening(input.posBefore, input.move)))) return 'book';
    // 2. мат: матующий ход всегда «лучший» — бриллиант тут невозможен
    if (input.isMate) return 'best';
    // 3. бриллиант: жертва, которая всё равно остаётся лучшим ходом
    if (deep && sacrifice >= 1 && played >= 0.45 && (isBest || loss <= 0.06) &&
        bestEp <= 0.95) return 'brilliant';
    // 4. замечательный: единственный ход, который держит позицию
    if (deep && isBest && gap >= 0.35 && played >= 0.35) return 'great';
    // 5. лучший — ровно первый ход движка без потери
    if (isBest && loss <= 0.02) return 'best';

    var key = byLoss(loss, ctx);
    // материальный приговор: ход отдаёт фигуру, которую соперник просто забирает
    if (deep && bestEp >= 0.35 && !input.isMate) {
      var give = threatGain(posAfterOr(input));
      if (give >= 4 && loss >= 0.22 && SEVERITY.blunder > SEVERITY[key]) key = 'blunder';
      else if (give >= 2 && loss >= 0.12 && SEVERITY.mistake > SEVERITY[key]) key = 'mistake';
      else if (give >= 1.5 && loss >= 0.06 && SEVERITY.inaccuracy > SEVERITY[key]) key = 'inaccuracy';
    }

    // тактическая перепроверка по второму движку (только по глубоким данным)
    if (deep && after.epBest !== null && after.epBest !== undefined &&
        after.cands && after.cands.length > 1) {
      var tacticalLoss = Math.max(0, bestEp - (1 - after.epBest) - REPLY_BIAS);
      var keyT = byLoss(tacticalLoss, ctx);
      if (SEVERITY[keyT] > SEVERITY[key]) key = keyT;
    }
    if (deep) {
      var threat = after.threat || 0;
      var keyT2 = null;
      if (after.mate && bestEp >= 0.30) keyT2 = 'blunder';
      else if (threat >= 3 && bestEp >= 0.35) keyT2 = 'blunder';
      else if (threat >= 2 && bestEp >= 0.45) keyT2 = 'mistake';
      else if (threat >= 1.2 && bestEp >= 0.55) keyT2 = 'inaccuracy';
      if (keyT2 && SEVERITY[keyT2] > SEVERITY[key]) key = keyT2;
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
    var deep = S.search(pos, { depth: opts.depth || 4, timeMs: opts.timeMs || 160, qdepth: 3 });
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
      if (!known) list.push({ uci: deepUci, move: deep.best, prior: 0, fromEngine: true });
    }
    var best = null;
    for (i = 0; i < list.length; i++) {
      var it = list[i], r;
      try {
        r = S.searchMove(pos, it.move, { depth: opts.verifyDepth || 3, qdepth: 2, timeMs: opts.verifyMs || 90 });
      } catch (e) { continue; }
      // главное: ход не должен подставлять фигуру — считаем, что соперник
      // возьмёт прямым взятием, и штрафуем так же, как движок в своей оценке
      var risk = 0;
      try {
        risk = threatGain(C.makeMove(pos, it.move));
      } catch (e) { risk = 0; }
      var score = r.cp - (risk > 0.9 ? (risk - 0.9) * 140 : 0);
      score += (it.prior || 0) * 6;                     // «человечность» по Мае — слабый бонус
      if (eng.best && it.uci === eng.best) score += 12; // ход движка чуть предпочтительнее
      if (!best || score > best.score) {
        best = { score: score, uci: it.uci, ev: r.cp, risk: risk, mateIn: r.mateIn, prior: it.prior };
      }
    }
    // страховка: если выбор Маи заметно хуже хода движка — играем ход движка
    if (eng.best && (!best || best.ev < eng.cp - 130 || best.risk >= 2.5)) {
      best = { score: eng.cp, uci: eng.best, ev: eng.cp, risk: 0, mateIn: deep.mateIn, prior: 0, fallback: true };
    }
    return { move: best, eng: eng, checked: list.length, ms: Date.now() - t0 };
  }

  root.Analysis = {
    LABELS: LABELS,
    BOOK_LINES: BOOK_LINES,
    isBook: isBook,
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
