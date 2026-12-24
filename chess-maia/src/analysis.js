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
    'e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3 d7d6 e1g1',
    'e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 f3g5',
    'e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3',
    'e2e4 e7e5 g1f3 g8f6 f3e5 d7d6 e5f3 f6e4',
    'e2e4 e7e5 b1c3 g8f6 f2f4 d7d5 f4e5 f6e4',
    'e2e4 e7e5 f2f4 e5f4 g1f3',
    'e2e4 e7e5 g1f3 b8c6 f1b5 f8b4 b1c3 g8f6 e1g1 e8g8',
    'e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6',
    'e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6',
    'e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 d7d6 c1g5',
    'e2e4 c7c5 g1f3 e7e6 d2d4 c5d4 f3d4 g8f6 b1c3 d7d6',
    'e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5',
    'e2e4 c7c5 c2c3',
    'e2e4 c7c5 g1f3 b8c6 f1b5',
    'e2e4 c7c5 g1f3 e7e6 d2d4 c5d4 f3d4 a7a6',
    'e2e4 e7e6 d2d4 d7d5 b1c3 g8f6',
    'e2e4 e7e6 d2d4 d7d5 b1c3 f8b4',
    'e2e4 e7e6 d2d4 d7d5 b1d2',
    'e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5',
    'e2e4 c7c6 d2d4 d7d5 e4e5',
    'e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 c2c4',
    'e2e4 d7d5 e4d5 d8d5 b1c3 d5a5',
    'e2e4 g8f6 e4e5 f6d5 d2d4 d7d6 g1f3',
    'e2e4 d7d6 d2d4 g8f6 b1c3 g7g6',
    'e2e4 g7g6 d2d4 f8g7',
    'd2d4 d7d5 c2c4 e7e6 b1c3 g8f6',
    'd2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c4d5 e6d5',
    'd2d4 d7d5 c2c4 c7c6 g1f3 g8f6',
    'd2d4 d7d5 c2c4 d5c4 g1f3',
    'd2d4 g8f6 c2c4 e7e6 b1c3 f8b4',
    'd2d4 g8f6 c2c4 e7e6 g1f3 b7b6',
    'd2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 d7d6',
    'd2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 d7d6 f2f3',
    'd2d4 g8f6 c2c4 g7g6 b1c3 d7d5',
    'd2d4 g8f6 c2c4 c7c5 d4d5 e7e6',
    'd2d4 g8f6 c2c4 c7c5 d4d5 b7b5',
    'd2d4 g8f6 c2c4 e7e5',
    'd2d4 f7f5',
    'd2d4 f7f5 g2g3 g8f6 f1g2',
    'd2d4 d7d5 c1f4 g8f6 e2e3 e7e6',
    'd2d4 g8f6 c1g5',
    'd2d4 g8f6 c2c4 e7e6 g2g3 d7d5',
    'c2c4 e7e5 b1c3 g8f6',
    'c2c4 c7c5 g1f3 g8f6',
    'g1f3 d7d5 c2c4',
    'g1f3 d7d5 g2g3 g8f6 f1g2',
    'f2f4 d7d5',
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
  // Ловушка с патом: сторона отдаёт фигуру, но ЛЮБОЕ взятие этой фигуры
  // ведёт к пату (ничьей). Движок такую «жертву» по оценке не видит, поэтому
  // проверяем правило напрямую по правилам шахмат.
  function stalemateTrap(posAfter, move) {
    var C = root.Chess;
    if (!C || !posAfter || !move) return false;
    try {
      var sq = move.to;
      if (!posAfter.squares[sq]) return false;         // брать уже нечего
      var ms = C.legalMoves(posAfter), tried = 0, stale = 0;
      for (var i = 0; i < ms.length; i++) {
        if (ms[i].to !== sq) continue;
        tried++;
        var nx = C.makeMove(posAfter, ms[i]);
        if (!C.legalMoves(nx).length && !C.inCheck(nx)) stale++;
      }
      return tried > 0 && stale === tried;
    } catch (e) { return false; }
  }

  // Ловушка с патом: сторона отдаёт фигуру, но ЛЮБОЕ взятие этой фигуры
  // ведёт к пату (ничьей). Движок такую «жертву» по оценке не видит, поэтому
  // проверяем правило напрямую по правилам шахмат.
  function stalemateTrap(posAfter, move) {
    var C = root.Chess;
    if (!C || !posAfter || !move) return false;
    try {
      var sq = move.to;
      if (!posAfter.squares[sq]) return false;         // брать уже нечего
      var ms = C.legalMoves(posAfter), tried = 0, stale = 0;
      for (var i = 0; i < ms.length; i++) {
        if (ms[i].to !== sq) continue;
        tried++;
        var nx = C.makeMove(posAfter, ms[i]);
        if (!C.legalMoves(nx).length && !C.inCheck(nx)) stale++;
      }
      return tried > 0 && stale === tried;
    } catch (e) { return false; }
  }

  // Форсированный мат нападающего: ходящий (attacker) может за n своих ходов
  // поставить мат при любой защите. Защита перебирается полностью, атака — только
  // шахами. При нехватке бюджета возвращаем false (не угадываем).
  // Кэш только ДОКАЗАННЫХ побед (мат за ≤ n ходов): ложного «да» не появится,
  // а «нет» из-за нехватки бюджета не кэшируем. Бюджет помечает исчерпание.
  // Учёт бюджета: по числу узлов и по времени (SAC_MS на одну проверку).
  // Исчерпан — ответ «неизвестно», значит бриллиант не выдаём (ложного не будет).
  function spend(b) {
    if (--b.left < 0) { b.out = true; return false; }
    if (b.deadline && (b.left & 1023) === 0 && Date.now() > b.deadline) {
      b.out = true; b.left = -1; return false;
    }
    return true;
  }

  function attackerWins(pos, n, budget) {
    var C = root.Chess;
    if (budget.memo) {
      var key = C.toFen(pos) + '|' + n;
      if (budget.memo[key]) return true;
    }
    var won = attackerWinsRaw(pos, n, budget);
    if (won && budget.memo) budget.memo[C.toFen(pos) + '|' + n] = true;
    return won;
  }

  function attackerWinsRaw(pos, n, budget) {
    var C = root.Chess;
    var ms = C.legalMoves(pos);
    for (var i = 0; i < ms.length; i++) {
      if (!spend(budget)) return false;
      var nx = C.makeMove(pos, ms[i]);
      // Мат всегда даётся шахом — перебираем только шахи (это ускоряет перебор
      // в десятки раз и не даёт ложных «матов»: доказательство остаётся честным).
      if (!C.inCheck(nx)) continue;
      var bl = C.legalMoves(nx);
      if (!bl.length) return true;                                     // мат
      if (n <= 1) continue;
      var all = true;
      for (var j = 0; j < bl.length; j++) {
        if (!spend(budget)) return false;
        var nn = C.makeMove(nx, bl[j]);
        if (!attackerWins(nn, n - 1, budget)) { all = false; break; }
      }
      if (all) return true;
    }
    return false;
  }

  // Мат за ≤ n ходов, поэтапно: сначала короткие маты (быстро и дёшево), затем глубже.
  function matesWithin(pos, n, budget) {
    for (var k = 1; k <= n; k++) {
      if (attackerWins(pos, k, budget)) return true;
      if (budget.out) return false;
    }
    return false;
  }

  // Жертва с матом: после хода (posAfter, соперник ходит) ЛЮБОЙ ответ
  // соперника проигрывает форсированным матом за ≤ n ходов.
  function forcedMateAfter(posAfter, n) {
    var C = root.Chess;
    if (!C || !posAfter) return false;
    try {
      var rs = C.legalMoves(posAfter);
      if (!rs.length) return false;
      var deadline = Date.now() + SAC_MS;
      for (var i = 0; i < rs.length; i++) {
        // отдельный бюджет на каждый ответ соперника (см. sacOutcomeVerified)
        var budget = { left: SAC_BUDGET, memo: {}, out: false, deadline: deadline };
        var nx = C.makeMove(posAfter, rs[i]);
        if (!matesWithin(nx, n, budget)) return false;
      }
      return true;
    } catch (e) { return false; }
  }

  // Материальный баланс белых минус чёрных (в пешках × 100), короли не считаются.
  function materialDiff(pos) {
    var d = 0, sq = pos.squares;
    for (var i = 0; i < 64; i++) {
      var pc = sq[i] || 0;
      if (!pc) continue;
      var v = SEEVAL[Math.abs(pc)] || 0;
      d += pc > 0 ? v : -v;
    }
    return d;
  }

  // Ходящий (pos) за ≤ 2 своих хода либо ставит мат, либо возвращает
  // материал с перевесом: баланс после его взятия должен быть на ≥ 300 лучше
  // баланса ДО хода жертвы (baseDiff). Так отданный ход сам по себе не «выигрыш».
  function winsMaterialOrMate(pos, budget, baseDiff) {
    var C = root.Chess;
    var side = pos.turn > 0 ? 1 : -1;
    var ms = C.legalMoves(pos);
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i];
      if (!(m.ep || pos.squares[m.to])) continue;
      var nx = C.makeMove(pos, m);
      if (side * (materialDiff(nx) - baseDiff) < 300) continue;
      // взятие засчитывается, только если соперник не забирает материал обратно:
      // Rxc7 Rxd1 — ферзь взят, но свой ферзь потерян, перевеса нет
      var back = false, rep = C.legalMoves(nx);
      for (var j = 0; j < rep.length && !back; j++) {
        var r = rep[j];
        if (!(r.ep || nx.squares[r.to])) continue;
        var nr = C.makeMove(nx, r);
        if (side * (materialDiff(nr) - baseDiff) < 300) back = true;
      }
      if (!back) return true;
    }
    return attackerWins(pos, WIN_DEPTH, budget);
  }

  // Жертва с выигрышем: после хода соперник может забрать фигуру (threatGain),
  // но при ЛЮБОМ его ответе ходящий возвращает материал с перевесом или ставит
  // мат. Пример: связка ферзя ладьёй — ферзь не уходит с линии, любое его
  // движение отдаёт короля или материал.
  function forcedGainAfter(posAfter, posBefore) {
    var C = root.Chess;
    if (!C || !posAfter || !posBefore) return false;
    try {
      var rs = C.legalMoves(posAfter);
      if (!rs.length || rs.length > 40) return false;
      var budget = { left: 250000, deadline: Date.now() + SAC_MS };
      var base = materialDiff(posBefore);
      for (var i = 0; i < rs.length; i++) {
        var nx = C.makeMove(posAfter, rs[i]);
        if (!winsMaterialOrMate(nx, budget, base)) return false;
      }
      return true;
    } catch (e) { return false; }
  }

  // Все ходы стороны, которая ходит в pos, ведут к форсированному мату соперника.
  function allMovesMated(pos) {
    var C = root.Chess;
    if (!C || !pos) return false;
    try {
      var ms = C.legalMoves(pos);
      if (!ms.length || ms.length > 40) return false;
      var budget = { left: 400000, deadline: Date.now() + SAC_MS };
      for (var i = 0; i < ms.length; i++) {
        var nx = C.makeMove(pos, ms[i]);
        if (!attackerWins(nx, 4, budget)) return false;
      }
      return true;
    } catch (e) { return false; }
  }

  // Жертва по правилу: после хода соперник может забрать НЕ пешку (и не короля)
  // так, что по SEE это выгодно ему (≥ 3 пешек). Равный размен (ферзь на ферзя,
  // ладья на ладью при защите) сюда не попадает. Пешки не считаются.
  function hangingNonPawnGain(pos) {
    var C = root.Chess, best = { gain: 0, move: null };
    var ms = C.legalMoves(pos);
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i];
      if (m.ep) continue;
      var victim = Math.abs(pos.squares[m.to] || 0);
      if (victim === 0 || victim === 1 || victim === 6) continue;   // пусто / пешка / король
      var g = seeGain(pos, m);
      if (g > best.gain) best = { gain: g, move: m };
    }
    return best;
  }

  // Проверка перебором: при ЛЮБОМ ответе соперника ходящий (мover) приходит
  // к одному из трёх исходов — мат в ≤ 4, пат (если он проигрывал до хода),
  // либо материал с перевесом ≥ 3 пешек относительно позиции ДО жертвы.
  // Форсированный пат: ходящий в pos (сторона side — та, что проигрывала и ищет пат)
  // может за plies полуходов довести до безходного положения (пат), при любой
  // защите соперника. Ходы side перебираются полностью «или», ответы соперника —
  // полностью «и»; бюджет общий, при нехватке — false (не угадываем).
  function stalemateForced(pos, plies, side, budget) {
    var C = root.Chess;
    if (!spend(budget)) return false;
    var ms = C.legalMoves(pos);
    if (!ms.length) return !C.inCheck(pos);                 // пат
    if (plies <= 0) return false;
    var mine = (pos.turn > 0) === (side > 0);
    if (mine) {
      for (var i = 0; i < ms.length; i++) {
        if (stalemateForced(C.makeMove(pos, ms[i]), plies - 1, side, budget)) return true;
      }
      return false;
    }
    for (var j = 0; j < ms.length; j++) {
      if (!stalemateForced(C.makeMove(pos, ms[j]), plies - 1, side, budget)) return false;
    }
    return true;
  }

  // Глубина перебора в ходах: мат/пат — 10 ходов, выигрышная позиция — 6.
  var MATE_DEPTH = 10, WIN_DEPTH = 6, SAC_BUDGET = 1500000, SAC_MS = 500;

  function sacOutcomeVerified(pa, pb, bestEp) {
    var C = root.Chess;
    var deadline = Date.now() + SAC_MS;
    var base = materialDiff(pb);
    var rs = C.legalMoves(pa);
    if (!rs.length || rs.length > 40) return false;
    for (var i = 0; i < rs.length; i++) {
      // отдельный бюджет на каждый ответ соперника: иначе глубокий поиск
      // на первых ответах съедает перебор для остальных
      var budget = { left: SAC_BUDGET, memo: {}, out: false, deadline: deadline };
      var nx = C.makeMove(pa, rs[i]);
      if (matesWithin(nx, MATE_DEPTH, budget)) continue;       // мат
      var ms = C.legalMoves(nx);
      if (!ms.length) {
        if (!C.inCheck(nx) && bestEp <= 0.5) continue;         // пат — только из проигрыша
        return false;
      }
      if (winsMaterialOrMate(nx, budget, base)) continue;      // материал с перевесом
      // пат, до которого нужно довести за MATE_DEPTH ходов — только из проигрыша
      if (bestEp <= 0.5 && stalemateForced(nx, MATE_DEPTH * 2, pb.turn, { left: 300000, deadline: deadline })) continue;
      return false;
    }
    return true;
  }

  // Бриллиант = жертва (не пешки, не равный размен), которая ведёт к победе,
  // пату (если проигрывали) или мату. Ход движка — первая линия или потеря ≤ 0.05.
  // Победа по оценке движка: ход после защиты соперника ≥ 0.70.
  // Иначе — проверка перебором по всем ответам соперника.
  function sacrificeBrilliant(input, bestEp, loss, played, isFirstLine) {
    var C = root.Chess;
    if (!C || !input.posAfter || !input.posBefore) return false;
    // как в прежней (стабильной) версии: ход — первая линия движка и потеря ≤ 0.05
    if (!(isFirstLine && loss <= 0.05)) return false;
    try {
      // жертва = соперник забирает не пешку и по SEE выгодно (≥ 1.5 пешки),
      // а ходящий после этого реально ТЕРЯЕТ материал. Взятие с перевесом
      // (съел ферзя, потом отдал ладью) и равный размен — не жертва.
      var hang = hangingNonPawnGain(input.posAfter);
      if (!hang.move || hang.gain < 150) return false;
      var side = input.posBefore.turn > 0 ? 1 : -1;
      var cost = side * (materialDiff(root.Chess.makeMove(input.posAfter, hang.move)) - materialDiff(input.posBefore));
      if (cost > -150) return false;
      // Победа по оценке движка засчитывается, только если жертва что-то меняет:
      // в почти выигранной позиции (≥ 0.98) любой ход тоже ведёт к победе.
      return sacOutcomeVerified(input.posAfter, input.posBefore, bestEp);
    } catch (e) { return false; }
  }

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

  /*
   * Правила категорий. Пороги и порядок проверок взяты из открытой
   * реализации разбора партий в стиле chess.com
   * (corentinjc/chess-game-review, src/lib/analysis/classify.ts, который
   * опирается на support.chess.com) — то есть «позаимствованы», а не выдуманы:
   *
   *   forced  — единственный законный ход
   *   book    — настоящая линия дебютной книги (только она, никаких «похоже на дебют»)
   *   best    — ход №1 движка (или потеря < 0.001 — ничья оценок)
   *   brilliant — потеря ≤ 0.02, жертва ≥ 2 пешек, второй вариант < 0.70,
   *               после хода ≥ 0.50, до хода < 0.90
   *   great   — ход №1, отрыв от второго ≥ 0.15, смена «полосы» (30/70),
   *             не отыгрыш и не размен
   *   miss    — не наказал ошибку соперника: его ход был ошибкой/зевком,
   *             позиция была выигрышной (≥ 0.70), а после нашего хода — уже нет
   *   иначе   — по потере ожидаемых очков (как WintrChess): <0.01 лучший,
   *             <0.045 отличный, <0.08 хороший, <0.12 неточность,
   *             <0.20 ошибка, дальше зевок
   */
  var CFG = {
    winning: 0.70,          // полоса «выигрыш»
    losing: 0.30,           // полоса «проигрыш»
    // пороги потери ожидаемых очков — как в WintrChess (shared/lib/reporter):
    // лучший <0.01, отличный <0.045, хороший <0.08, неточность <0.12;
    // ошибка <0.20 и зевок — прежние (их пороги по требованию не меняем)
    best: 0.01, excellent: 0.045, good: 0.08, inaccuracy: 0.12, mistake: 0.20,
    bestTie: 0.001,         // потеря, которая считается нулём
    greatGap: 0.20,         // отрыв хода №1 от второго для «замечательного»
    brill: { maxLoss: 0.02, minSacrifice: 2, minWinAfter: 0.45, maxWinBefore: 0.92 }
  };

  function bandOf(ep) { return ep >= CFG.winning ? 2 : (ep <= CFG.losing ? 0 : 1); }

  function baseCategory(loss) {
    if (loss < CFG.best) return 'best';
    if (loss < CFG.excellent) return 'excellent';
    if (loss < CFG.good) return 'good';
    if (loss < CFG.inaccuracy) return 'inaccuracy';
    if (loss < CFG.mistake) return 'mistake';
    return 'blunder';
  }

  /*
   * Категория хода. Числа — из открытой реализации разбора в стиле chess.com
   * (corentinjc/chess-game-review/classify.ts + правила support.chess.com):
   *
   *   forced     — единственный законный ход
   *   book       — ход есть в дебютной книге и партия ещё не вышла из теории
   *   brilliant  — настоящая жертва по SEE (≥ 1.5 пешки), ход №1 движка,
   *                соперник жертву принимает, позиция после — не хуже равной
   *   great      — ход №1, отрыв от второго ≥ 0.15 и смена полосы 30/70
   *   miss       — соперник ошибся (ошибка/зевок), а мы не наказали
   *   best       — ровно ход №1 движка
   *   остальное  — по потере ожидаемых очков: 0.02 / 0.05 / 0.10 / 0.20
   */
  function classify(input) {
    var before = input.before, after = input.after;
    if (!before || !after) return null;
    if (input.forced || before.moves === 1) return 'forced';

    var deep = !!input.deep;
    var afterEp = (after.ep === null || after.ep === undefined) ? 0.5 : after.ep;
    var q = function (x) { return Math.round(x * 1000) / 1000; };   // сетка 0.001
    var played = q(1 - afterEp);
    var bestEp = (before.epBest === undefined || before.epBest === null) ? before.ep : before.epBest;
    if (bestEp === undefined || bestEp === null) return null;
    var loss = Math.max(0, q(bestEp) - played);
    // Жертва — ход, который сам по себе материал НЕ выигрывает. Если ходящий
    // забрал фигуру (съел ладью или ферзя), это взятие, а не жертва: ни одно
    // правило «бриллианта» за жертву такой ход не получает.
    var moverSide = (input.posBefore && input.posBefore.turn > 0) ? 1 : -1;
    var movedGain = (deep && input.posAfter && input.posBefore) ?
      moverSide * (materialDiff(input.posAfter) - materialDiff(input.posBefore)) : 0;
    var notGaining = movedGain <= 0;

    if (input.isMate) return 'best';
    if (input.inBook !== false && isBook(input.posBefore, input.moveUci)) return 'book';
    if (after.mate1 && !input.isMate) return 'blunder';      // подставил мат в 1

    var bestUci = before.best ? before.best.uci : null;
    var isFirstLine = !!(bestUci && input.moveUci && bestUci === input.moveUci);

    // второй по силе вариант
    var second = null;
    if (before.cands) {
      for (var i = 0; i < before.cands.length; i++) {
        var c = before.cands[i];
        if (!c || c.uci === bestUci || c.ep === undefined || c.ep === null) continue;
        if (second === null || c.ep > second) second = c.ep;
      }
    }

    if (deep && input.prevCategory && (input.prevCategory === 'mistake' || input.prevCategory === 'blunder') &&
        bestEp >= CFG.winning && played < CFG.winning && !isFirstLine) return 'miss';

    // ── бриллиант: жертва, которая ведёт к победе, пату или мату ──
    // ── бриллиант за ловушку с патом ──
    // Пример: проигрывающая сторона ставит ладью под бой рядом с королём, и
    // любое взятие даёт пат. Оценка движка тут не меняется, поэтому смотрим
    // на правило шахмат, а не на сантипешки. До хода позиция должна быть не
    // лучше равной — у выигрывающей стороны такие «ловушки» смысла не имеют.
    if (deep && bestEp <= 0.5 && stalemateTrap(input.posAfter, input.move)) return 'brilliant';

    // ── бриллиант: решает движок (ход №1) + детерминированная жертва по SEE ──
    var seeSac = 0;
    if (input.posBefore && input.move) {
      try { seeSac = seeGain(input.posBefore, input.move); } catch (e) { seeSac = 0; }
    }
    // ── бриллиант за жертву с матом: отдал фигуру — и при ЛЮБОЙ защите мат ──
    // Оценка движка на коротком поиске это может не видеть (−5.6 при мате в 4),
    // поэтому проверяем мат перебором. Только для настоящей жертвы (SEE ≤ −3 пешек):
    // взятие чужой фигуры этим правилом не засчитывается.
    if (deep && seeSac <= -300 && input.posAfter && forcedMateAfter(input.posAfter, MATE_DEPTH)) {
      return 'brilliant';
    }

    // «Принимает ли соперник»: если ответ движка известен и идёт на клетку
    // жертвы — да. Если ответ неизвестен, но по SEE отдано ≥ 1.5 пешки —
    // тоже да: значит фигуру действительно можно забрать.
    var accepts = false;
    if (seeSac <= -150) {
      accepts = true;
      if (input.replyTo && input.move && root.Chess && root.Chess.sqName) {
        var toSq = root.Chess.sqName(input.move.to);
        var rep = String(input.replyTo);
        if (rep.length >= 4) accepts = rep.slice(2, 4) === toSq;
      }
    }
    // Жертва должна быть настоящей (SEE), позиция после — не хуже равной.
    // Раньше требовалось «ход №1 и потеря ≤ 0.02»: из-за этого жертва ладьи
    // в выигрышной позиции получала «неточность» (движок на телефоне шумит на
    // 1–2 десятых), хотя на chess.com это бриллиант. Допуск потери — 0.05,
    // выигрыш «до мата» не ограничиваем: жертва при +7 тоже ценна.
    // Верхний предел выигрыша не ограничиваем: жертва при +15 — тоже жертва
    // (chess.com в таких позициях ставит «!!», если материал реально отдан).
    // Ужесточено: жертва должна быть ходом №1 движка, потеря ≤ 0.05, отдано
    // ≥ 3 пешек, и ответ соперника на клетку жертвы ИЗВЕСТЕН (без догадок).
    var replyKnown = !!(input.replyTo && String(input.replyTo).length >= 4);
    if (deep && isFirstLine && replyKnown && loss <= 0.05 && seeSac <= -150 && accepts &&
        played >= CFG.brill.minWinAfter) {
      return 'brilliant';
    }

    // ── бриллиант за единственную защиту: взятие под шахом ──
    // chess.com в таких позициях ставит «!!», хотя жертвы по SEE нет: шах,
    // единственное взятие, и любой другой ход резко хуже. Условия жёсткие,
    // чтобы значок не появлялся на обычном размене под шахом.
    var inCheckBefore = false;
    try { inCheckBefore = !!(input.posBefore && root.Chess && root.Chess.inCheck(input.posBefore)); } catch (e) { inCheckBefore = false; }
    // Фейк (скрин Bxd8): свободное взятие шахующей фигуры — ничего не отдано.
    // Засчитываем только если взявшую фигуру после хода можно взять обратно.
    var capturerExposed = false;
    try {
      var afterCap = root.Chess.makeMove(input.posBefore, input.move);
      capturerExposed = seeRec(afterCap, input.move.to, 0) > 0;
    } catch (e) { capturerExposed = false; }
    if (deep && isFirstLine && loss <= 0.02 && inCheckBefore && input.isCapture && capturerExposed &&
        played >= 0.45 && bestEp < CFG.brill.maxWinBefore &&
        second !== null && (bestEp - second) >= 0.15) return 'brilliant';

    // ловушки по перебору (Re1 и т.п.): только первая линия движка и потеря ≤ 0.05
    if (deep && sacrificeBrilliant(input, bestEp, loss, played, isFirstLine)) return 'brilliant';

    // ── замечательный: единственный ход, который держит игру ──
    // chess.com выдаёт его, когда ход резко лучше всех остальных. Раньше
    // дополнительно требовалась смена полосы 30/70 — из-за этого значок почти
    // никогда не появлялся. Теперь: отрыв ≥ 0.15 при игре не хуже равной,
    // либо отрыв ≥ 0.10 в явно выигрышной позиции.
    if (deep && isFirstLine && second !== null) {
      var gap = bestEp - second;
      if ((gap >= CFG.greatGap && bestEp >= 0.50) ||
          (gap >= 0.10 && bestEp >= 0.75)) return 'great';
    }

    if (isFirstLine) return 'best';
    var cat = baseCategory(loss);
    // Спасения не было: при ЛЮБОМ ходе ходящего соперник ставит форсированный
    // мат. Тогда «зевка» нет — ход был единственным вариантом (пример: король
    // в углу, все клетки под боем). Проверяем перебором, а не по оценке.
    if (deep && (cat === 'blunder' || cat === 'mistake') && input.posBefore && allMovesMated(input.posBefore)) {
      return 'best';
    }
    // Фигура, которую можно забрать без компенсации, — не «отличный» и не «хороший»
    // ход (пример: конь без защиты, пешка его берёт). Пешки не считаем.
    if ((cat === 'best' || cat === 'excellent' || cat === 'good') && input.posBefore && input.move) {
      var hang = 0;
      try { hang = hangsMaterial(input.posBefore, input.move); } catch (e) { hang = 0; }
      if (hang >= 250) return 'mistake';
    }
    return cat;
  }


  /*
   * Ход выбирает нейросеть Маи. Раньше здесь был случайный сэмплинг из её
   * распределения — из-за него подсказка иногда показывала рокировку вместо
   * бесплатного взятия слона пешкой. Теперь:
   *
   *   1) берём самый вероятный ход сети (argmax политики, без рулетки);
   *   2) Stockfish только НАКЛАДЫВАЕТ ВЕТО: если у Маи есть ход того же класса
   *      (потеря ≤ 0.05 ожидаемых очков), берём её самый вероятный из таких —
   *      то есть подсказка никогда не отдаёт фигуру бесплатно;
   *   3) если оценок Stockfish нет, включается дешёвая защита: не упускай
   *      бесплатное взятие и не подставляйся под мат в один ход.
   */
  function pickMaia(pos, maia, opts) {
    var C = root.Chess;
    opts = opts || {};
    var cands = (maia && maia.cands ? maia.cands : []).slice(0, opts.cands === undefined ? 6 : opts.cands);
    var list = [], i;
    for (i = 0; i < cands.length; i++) {
      var c = cands[i];
      if (!c) continue;
      var mv = c.move || (c.uci && C ? C.uciToMove(pos, c.uci) : null);
      if (!mv || !c.uci) continue;
      list.push({ uci: c.uci, move: mv, prior: c.prior || 0, ep: null });
    }
    if (!list.length) return null;
    // порядок — по вероятности сети, как у Маи
    list.sort(function (a, b) { return b.prior - a.prior; });

    var evals = opts.evals || null;          // uci -> ожидаемые очки (Stockfish)
    var bestEp = (opts.bestEp === undefined) ? null : opts.bestEp;
    var fallback = opts.fallback || null;    // лучший ход Stockfish (для вето)
    if (fallback && !list.some(function (x) { return x.uci === fallback; })) {
      var fm = C && C.uciToMove(pos, fallback);
      if (fm) list.push({ uci: fallback, move: fm, prior: 0, ep: null, fromEngine: true });
    }

    // Отбрасываем ходы, которые просто подставляют фигуру (по SEE). Исключение —
    // случай, когда движок считает ход лучшим (тогда это настоящая жертва).
    var kept = [], dropped = 0;
    for (i = 0; i < list.length; i++) {
      var hang = hangsMaterial(pos, list[i].move);
      var ev = (opts.evals ? opts.evals[list[i].uci] : undefined);
      var isBestByEngine = (opts.fallback && list[i].uci === opts.fallback) ||
        (opts.bestEp !== null && opts.bestEp !== undefined && ev !== undefined && (opts.bestEp - ev) <= 0.02);
      if (hang >= 200 && !isBestByEngine) { dropped++; continue; }
      kept.push(list[i]);
    }
    if (kept.length) list = kept;

    var allowedLoss = (opts.allowedLoss === undefined) ? 0.05 : opts.allowedLoss;
    var chosen = null;
    if (evals && bestEp !== null) {
      for (i = 0; i < list.length; i++) {
        var e = (evals[list[i].uci] === undefined) ? null : evals[list[i].uci];
        list[i].ep = e;
        if (e === null) continue;
        if (bestEp - e <= allowedLoss && !chosen) chosen = list[i];   // первый по вероятности
      }
      if (!chosen) {                    // у Маи всё плохо — берём её же лучший по оценке
        for (i = 0; i < list.length; i++) {
          if (list[i].ep === null) continue;
          if (!chosen || list[i].ep > chosen.ep) chosen = list[i];
        }
      }
    }
    if (!chosen) chosen = list[0];      // нет оценок — самый вероятный ход сети

    // Страховка работает всегда: бесплатное взятие не упускаем и мат в 1 не
    // подставляем, даже если движок «уверен» в другом ходе.
    var guarded = cheapGuard(pos, list, chosen);
    if (guarded) chosen = guarded;

    return {
      move: { uci: chosen.uci, san: '' },
      eng: null,
      checked: list.length,
      human: true,
      prior: chosen.prior,
      candidates: list.map(function (x) { return x.uci; }),
      ms: 0
    };
  }

  // Страховка без движка: если в позиции есть бесплатное взятие фигуры, а выбор
  // сети его не делает — берём взятие; ход, разрешающий мат в 1, отбрасываем.
  // Простое SEE (static exchange evaluation): сколько реально приносит взятие,
  // с учётом ответных взятий на этой же клетке. Наивная формула «ценность
  // жертвы минус ценность атакующего» врала: защищённую ладью, которую бьёт
  // пешка, она считала бесплатной добычей.
  var SEEVAL = { 1: 100, 2: 320, 3: 330, 4: 500, 5: 900, 6: 20000 };

  function seeRec(pos, sq, depth) {
    var C = root.Chess;
    if (!C || depth > 8) return 0;
    var ms = C.legalMoves(pos), best = null, bestVal = 1e9;
    for (var i = 0; i < ms.length; i++) {
      if (ms[i].to !== sq) continue;
      var v = SEEVAL[Math.abs(pos.squares[ms[i].from] || 0)] || 100;
      if (v < bestVal) { bestVal = v; best = ms[i]; }
    }
    if (!best) return 0;
    var victim = SEEVAL[Math.abs(pos.squares[sq] || 0)] || 0;
    var next = C.makeMove(pos, best);
    return Math.max(0, victim - seeRec(next, sq, depth + 1));
  }

  // Сколько приносит ход по SEE (в сантипешках, может быть отрицательным)
  function seeGain(pos, move) {
    var C = root.Chess;
    if (!C || !move) return 0;
    try {
      var victim = move.ep ? 100 : (SEEVAL[Math.abs(pos.squares[move.to] || 0)] || 0);
      var next = C.makeMove(pos, move);
      return victim - seeRec(next, move.to, 0);
    } catch (e) { return 0; }
  }

  // Подставляет ли ход материал: после него соперник забирает фигуру по SEE.
  // Нужна, чтобы Мая не «зевала» даже там, где Stockfish не успел посчитать
  // (на телефоне поиск короткий). Настоящая жертва отличается тем, что движок
  // ставит такой ход в число лучших — её эта проверка не отбрасывает.
  function hangsMaterial(pos, move) {
    var C = root.Chess;
    if (!C || !move) return 0;
    try {
      var next = C.makeMove(pos, move);
      var ms = C.legalMoves(next), worst = 0;
      for (var i = 0; i < ms.length; i++) {
        var victim = ms[i].ep ? 100 : (SEEVAL[Math.abs(next.squares[ms[i].to] || 0)] || 0);
        if (victim < 200) continue;                 // пешку не считаем
        // взятие, после которого ходящий ставит мат в ≤ 2 хода, — ловушка, а не потеря
        // (пример: Rb7, Qxb7 Qd8+ Re8 Qxe8#). Такую фигуру «висящей» не считаем.
        var nx = C.makeMove(next, ms[i]);
        var refuted = matesWithin(nx, 2, { left: SAC_BUDGET, memo: {}, out: false, deadline: Date.now() + SAC_MS });
        if (refuted) continue;
        var gain = seeGain(next, ms[i]);            // чистый выигрыш соперника
        if (gain > worst) worst = gain;
      }
      return worst;
    } catch (e) { return 0; }
  }

  // Есть ли в позиции взятие, которое прямо сейчас приносит ≥ 3 пешек чистыми
  // (ферзь или ладья за так). Возвращает uci такого хода.
  function freeTake(pos) {
    var C = root.Chess;
    if (!C) return null;
    try {
      var ms = C.legalMoves(pos), best = null, bestGain = 0;
      for (var i = 0; i < ms.length; i++) {
        var m = ms[i];
        var victimCp = m.ep ? 100 : (SEEVAL[Math.abs(pos.squares[m.to] || 0)] || 0);
        if (victimCp < 300) continue;            // интересна только фигура, не пешка
        var gain = seeGain(pos, m);              // настоящая прибыль с учётом размена
        if (gain >= 300 && gain > bestGain) { bestGain = gain; best = m; }
      }
      return best ? C.moveToUci(best) : null;
    } catch (e) { return null; }
  }

  function cheapGuard(pos, list, chosen) {
    var C = root.Chess, EP = root.EP;
    if (!C) return null;
    try {
      if (EP && EP.mateIn1) {
        var safe = null;
        for (var i = 0; i < list.length; i++) {
          var after = C.makeMove(pos, list[i].move);
          var m = EP.mateIn1(after);
          if (!m) { safe = list[i]; break; }
        }
        if (safe && safe !== chosen) chosen = safe;
      }
      var gain = threatGain(pos);         // сколько можно взять прямо сейчас
      if (gain >= 2) {                    // фигура и больше — забираем
        var hits = [];
        var ms = C.legalMoves(pos);
        for (var k = 0; k < ms.length; k++) {
          var victimCp = ms[k].ep ? 100 : (SEEVAL[Math.abs(pos.squares[ms[k].to] || 0)] || 0);
          if (victimCp < 200) continue;
          if (seeGain(pos, ms[k]) >= 200) hits.push(ms[k]);   // ≥ 2 пешек по SEE
        }
        if (hits.length && !hits.some(function (m2) { return C.moveToUci(m2) === chosen.uci; })) {
          var uci = C.moveToUci(hits[0]);
          for (var j = 0; j < list.length; j++) if (list[j].uci === uci) return list[j];
          return { uci: uci, move: hits[0], prior: 0, ep: null, fromTactic: true };
        }
      }
    } catch (e) { return null; }
    return null;
  }


  // Значки по правилам kibitz (src/reporter.js). Для каждого хода нужны оценки
  // в сантипешках с точки зрения стороны, которая ходит в той позиции (cp), и
  // линии движка до хода. Возвращает ключ значка приложения или null.
  var WINTR_LABEL = {
    best: 'best', excellent: 'excellent', okay: 'good', inaccuracy: 'inaccuracy',
    mistake: 'mistake', blunder: 'blunder', critical: 'great', brilliant: 'brilliant',
    forced: 'forced', theory: 'book', miss: 'miss'
  };
  function classifyWintr(ctx) {
    var R = root.Reporter, C = root.Chess, EPm = root.EP;
    if (!R || !C || !EPm || !ctx || !ctx.posBefore || !ctx.posAfter || !ctx.moveUci) return null;
    var before = ctx.posBefore, after = ctx.posAfter;
    var move = C.uciToMove(before, ctx.moveUci);
    if (!move) return null;
    var mover = before.turn;
    // cp (сторона, которая ходит в позиции turn) -> оценка с точки зрения белых
    function white(cp, turn) {
      if (cp === undefined || cp === null || isNaN(cp)) return null;
      var mi = EPm.mateInfo(cp);
      if (mi) return { type: 'mate', value: mi.sign * turn * mi.moves };
      return { type: 'centipawn', value: cp * turn };
    }
    var evalBefore = white(ctx.cpBefore, mover);
    var evalAfter = white(ctx.cpAfter, after.turn);
    if (!evalBefore || !evalAfter) return null;
    var lines = [];
    (ctx.lines || []).forEach(function (l) {
      var e = white(l.cp, mover);
      if (e && l.uci) lines.push({ uci: l.uci, evaluation: e });
    });
    var opp = ctx.opponentPrevCp === undefined ? undefined : white(ctx.opponentPrevCp, -mover);
    var label = R.classify({
      before: before, after: after, move: move,
      topUci: lines.length ? lines[0].uci : null, playedUci: ctx.moveUci,
      evalBefore: evalBefore, evalAfter: evalAfter,
      secondEval: lines.length > 1 ? lines[1].evaluation : undefined,
      lines: lines, opponentPrevEval: opp || undefined,
      theory: !!ctx.theory
    });
    return WINTR_LABEL[label] || null;
  }

  root.Analysis = {
    classifyWintr: classifyWintr,
    WINTR_LABEL: WINTR_LABEL,
    LABELS: LABELS,
    BOOK_LINES: BOOK_LINES,
    isBook: isBook,
    // жертва-бриллиант для хода, который собирается сыграть бот: не пешка,
    // жертва фигуры и исход (мат/пат/победа) — тот же критерий, что у значка
    sacrificeFor: function (posBefore, move, bestEp) {
      var C = root.Chess;
      if (!C || !posBefore || !move || !posBefore.squares) return false;
      if (Math.abs(posBefore.squares[move.from]) === 1) return false;   // пешка не жертвует
      var after;
      try { after = C.makeMove(posBefore, move); } catch (e) { return false; }
      return sacrificeBrilliant({ posBefore: posBefore, posAfter: after }, bestEp, 0, move, true);
    },
    classify: classify,
    materialGiven: materialGiven,
    threatGain: threatGain,
    pickMaia: pickMaia,
    freeTake: freeTake,
    hangsMaterial: hangsMaterial,
    stalemateTrap: stalemateTrap,
    seeGain: seeGain,
    CFG: CFG,
    VAL: VAL,
    lossOf: function (before, after) {
      if (!before || !after) return null;
      var bestEp = (before.epBest === undefined || before.epBest === null) ? before.ep : before.epBest;
      var ep = (after.ep === null || after.ep === undefined) ? 0.5 : after.ep;
      return Math.max(0, bestEp - (1 - ep));
    }
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
