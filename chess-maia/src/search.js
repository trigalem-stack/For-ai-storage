/*
 * «Второй движок»: альфа-бета поиск с итеративным углублением и форсированным
 * добиванием взятий. Оценка — классическая упрощённая функция (материал +
 * таблицы позиций Т. Миxневского с chessprogramming.org) плюс структура пешек,
 * пара слонов и ладьи на открытых линиях.
 *
 * Используется для трёх вещей:
 *   1) числовая оценка позиции вверху экрана (+1.4 / 0.0 / -3.0 / #4);
 *   2) перебор ходов-кандидатов Маи — интерфейс показывает ровно один готовый ход;
 *   3) тактическая перепроверка разметки (мат в один ход, зевок фигуры).
 *
 *   Search.search(pos, {depth, timeMs, qdepth}) -> {cp, best, depth, nodes, ms, mateIn}
 *   Search.searchMove(pos, move, {depth, qdepth}) -> {cp, mateIn}   (с точки зрения ходящего)
 */
(function (root) {
  'use strict';

  var VALUE = { 1: 100, 2: 325, 3: 335, 4: 500, 5: 950, 6: 0 };
  var MATE = 100000;

  // Таблицы позиций: строка 0 — 8-я горизонталь (как принято публиковать).
  var PST = {};
  PST[1] = [   // пешка
    0, 0, 0, 0, 0, 0, 0, 0,
    50, 50, 50, 50, 50, 50, 50, 50,
    10, 10, 20, 30, 30, 20, 10, 10,
    5, 5, 10, 25, 25, 10, 5, 5,
    0, 0, 0, 20, 20, 0, 0, 0,
    5, -5, -10, 0, 0, -10, -5, 5,
    5, 10, 10, -20, -20, 10, 10, 5,
    0, 0, 0, 0, 0, 0, 0, 0];
  PST[2] = [   // конь
    -50, -40, -30, -30, -30, -30, -40, -50,
    -40, -20, 0, 0, 0, 0, -20, -40,
    -30, 0, 10, 15, 15, 10, 0, -30,
    -30, 5, 15, 20, 20, 15, 5, -30,
    -30, 0, 15, 20, 20, 15, 0, -30,
    -30, 5, 10, 15, 15, 10, 5, -30,
    -40, -20, 0, 5, 5, 0, -20, -40,
    -50, -40, -30, -30, -30, -30, -40, -50];
  PST[3] = [   // слон
    -20, -10, -10, -10, -10, -10, -10, -20,
    -10, 0, 0, 0, 0, 0, 0, -10,
    -10, 0, 5, 10, 10, 5, 0, -10,
    -10, 5, 5, 10, 10, 5, 5, -10,
    -10, 0, 10, 10, 10, 10, 0, -10,
    -10, 10, 10, 10, 10, 10, 10, -10,
    -10, 5, 0, 0, 0, 0, 5, -10,
    -20, -10, -10, -10, -10, -10, -10, -20];
  PST[4] = [   // ладья
    0, 0, 0, 0, 0, 0, 0, 0,
    5, 10, 10, 10, 10, 10, 10, 5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    0, 0, 0, 5, 5, 0, 0, 0];
  PST[5] = [   // ферзь
    -20, -10, -10, -5, -5, -10, -10, -20,
    -10, 0, 0, 0, 0, 0, 0, -10,
    -10, 0, 5, 5, 5, 5, 0, -10,
    -5, 0, 5, 5, 5, 5, 0, -5,
    0, 0, 5, 5, 5, 5, 0, -5,
    -10, 5, 5, 5, 5, 5, 0, -10,
    -10, 0, 5, 0, 0, 0, 0, -10,
    -20, -10, -10, -5, -5, -10, -10, -20];
  PST[60] = [  // король в миттельшпиле
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -20, -30, -30, -40, -40, -30, -30, -20,
    -10, -20, -20, -20, -20, -20, -20, -10,
    20, 20, 0, 0, 0, 0, 20, 20,
    20, 30, 10, 0, 0, 10, 30, 20];
  PST[61] = [  // король в эндшпиле
    -50, -40, -30, -20, -20, -30, -40, -50,
    -30, -20, -10, 0, 0, -10, -20, -30,
    -30, -10, 20, 30, 30, 20, -10, -30,
    -30, -10, 30, 40, 40, 30, -10, -30,
    -30, -10, 30, 40, 40, 30, -10, -30,
    -30, -10, 20, 30, 30, 20, -10, -30,
    -30, -30, 0, 0, 0, 0, -30, -30,
    -50, -30, -30, -30, -30, -30, -30, -50];

  function pstIndex(i, white) { return white ? (i ^ 56) : i; }

  var WPAWNS = [0, 0, 0, 0, 0, 0, 0, 0];
  var BPAWNS = [0, 0, 0, 0, 0, 0, 0, 0];
  var nodes = 0;
  var WMIN = new Int32Array(8), WMAX = new Int32Array(8), BMIN = new Int32Array(8), BMAX = new Int32Array(8);

  // Оценка в сантипешках с точки зрения ходящего.
  function evaluate(pos) {
    var squares = pos.squares, i, p;
    var score = 0, wB = 0, bB = 0, phase = 0;
    var wPawns = WPAWNS, bPawns = BPAWNS;
    var wMin = WMIN, wMax = WMAX, bMin = BMIN, bMax = BMAX;
    for (i = 0; i < 8; i++) { wPawns[i] = 0; bPawns[i] = 0; wMin[i] = 8; wMax[i] = -1; bMin[i] = 8; bMax[i] = -1; }
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p) continue;
      var role = p > 0 ? p : -p;
      if (role === 1) {
        var pf = i & 7, pr = i >> 3;
        if (p > 0) {
          wPawns[pf]++;
          if (pr < wMin[pf]) wMin[pf] = pr;
          if (pr > wMax[pf]) wMax[pf] = pr;
        } else {
          bPawns[pf]++;
          if (pr < bMin[pf]) bMin[pf] = pr;
          if (pr > bMax[pf]) bMax[pf] = pr;
        }
      }
      if (role === 3) { if (p > 0) wB++; else bB++; }
      if (role === 2 || role === 3 || role === 4 || role === 5) phase += 1;
    }
    var endgame = phase <= 4;                     // ферзи/ладьи почти разменяны
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p) continue;
      var white = p > 0;
      var r = white ? p : -p;
      var table = r === 6 ? (endgame ? PST[61] : PST[60]) : PST[r];
      var val = VALUE[r] + table[pstIndex(i, white)];
      score += white ? val : -val;
    }
    // пара слонов
    if (wB >= 2) score += 30;
    if (bB >= 2) score -= 30;
    // структура пешек: сдвоенные и изолированные
    for (var f = 0; f < 8; f++) {
      if (wPawns[f] > 1) score -= 12 * (wPawns[f] - 1);
      if (bPawns[f] > 1) score += 12 * (bPawns[f] - 1);
      var wNb = (f > 0 ? wPawns[f - 1] : 0) + (f < 7 ? wPawns[f + 1] : 0);
      var bNb = (f > 0 ? bPawns[f - 1] : 0) + (f < 7 ? bPawns[f + 1] : 0);
      if (wPawns[f] && !wNb) score -= 14;
      if (bPawns[f] && !bNb) score += 14;
    }
    // проходные пешки: нет пешек соперника впереди на своей и соседних линиях
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p || (p !== 1 && p !== -1)) continue;
      var f2 = i & 7, r2 = i >> 3, passed = true;
      for (var df = -1; df <= 1; df++) {
        var ff = f2 + df;
        if (ff < 0 || ff > 7) continue;
        if (p > 0 ? (bMax[ff] > r2) : (wMin[ff] < r2)) { passed = false; break; }
      }
      if (passed) {
        var adv = p > 0 ? r2 : 7 - r2;               // 0..7 — насколько пешка продвинута
        var bonus = 8 + adv * 7;
        score += p > 0 ? bonus : -bonus;
      }
    }
    // прикрытие короля собственными пешками
    var wK = -1, bK = -1;
    for (i = 0; i < 64; i++) {
      if (squares[i] === 6) wK = i;
      else if (squares[i] === -6) bK = i;
    }
    if (wK >= 0) {
      var kf = wK & 7, kr = wK >> 3;
      for (var sf = kf - 1; sf <= kf + 1; sf++) {
        if (sf < 0 || sf > 7) continue;
        if (wMin[sf] === kr + 1 || wMin[sf] === kr + 2) score += 10;
        else if (wMin[sf] > kr + 2) score -= 12;      // король вскрыт
      }
    }
    if (bK >= 0) {
      var bkf = bK & 7, bkr = bK >> 3;
      for (var sf2 = bkf - 1; sf2 <= bkf + 1; sf2++) {
        if (sf2 < 0 || sf2 > 7) continue;
        if (bMax[sf2] === bkr - 1 || bMax[sf2] === bkr - 2) score -= 10;
        else if (bMax[sf2] < bkr - 2) score += 12;
      }
    }
    // ладьи на открытых и полуоткрытых линиях
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p || (p !== 4 && p !== -4)) continue;
      var file = i & 7, own = p > 0 ? wPawns : bPawns, opp = p > 0 ? bPawns : wPawns;
      var bonus = 0;
      if (!own[file] && !opp[file]) bonus = 16;
      else if (!own[file]) bonus = 8;
      score += p > 0 ? bonus : -bonus;
    }
    return pos.turn > 0 ? score : -score;
  }

  function scoreMove(pos, m) {
    var pc = Math.abs(pos.squares[m.from]), target = pos.squares[m.to];
    var s = 0;
    if (target) s += 10 * VALUE[Math.abs(target)] - VALUE[pc];
    if (m.ep) s += 900;
    if (m.promo) s += VALUE[m.promo];
    return s;
  }

  function sortMoves(pos, moves) {
    for (var i = 0; i < moves.length; i++) moves[i]._s = scoreMove(pos, moves[i]);
    moves.sort(function (a, b) { return b._s - a._s; });
    return moves;
  }

  function quiesce(pos, alpha, beta, ply, q) {
    nodes++;
    var stand = evaluate(pos);
    if (q <= 0) return stand;
    if (stand >= beta) return stand;
    if (stand > alpha) alpha = stand;
    var all = root.Chess.legalMoves(pos);
    if (!all.length) return root.Chess.inCheck(pos) ? -MATE + ply : 0;
    var squares = pos.squares;
    var caps = all.filter(function (m) { return squares[m.to] || m.ep || m.promo; });
    if (!caps.length) return alpha;
    sortMoves(pos, caps);
    for (var i = 0; i < caps.length; i++) {
      var next = root.Chess.makeMove(pos, caps[i]);
      var sc = -quiesce(next, -beta, -alpha, ply + 1, q - 1);
      if (sc >= beta) return sc;
      if (sc > alpha) alpha = sc;
    }
    return alpha;
  }

  function negamax(pos, depth, alpha, beta, ply, qdepth, deadline) {
    nodes++;
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) return root.Chess.inCheck(pos) ? -MATE + ply : 0;
    if (depth <= 0) return quiesce(pos, alpha, beta, ply, qdepth);
    if ((nodes & 1023) === 0 && Date.now() > deadline) return evaluate(pos);
    sortMoves(pos, moves);
    var squares = pos.squares;
    var best = -Infinity;
    for (var i = 0; i < moves.length; i++) {
      var m = moves[i];
      var next = root.Chess.makeMove(pos, m);
      var sc;
      // сокращение поздних тихих ходов: глубже за то же время
      var quiet = !squares[m.to] && !m.ep && !m.promo;
      var red = (depth >= 3 && i >= 3 && quiet && !root.Chess.inCheck(pos)) ? (depth >= 6 && i >= 6 ? 2 : 1) : 0;
      if (red) {
        sc = -negamax(next, depth - 1 - red, -beta, -alpha, ply + 1, qdepth, deadline);
        if (sc <= alpha) { if (sc > best) best = sc; continue; }   // не претендует — не пересчитываем
      }
      sc = -negamax(next, depth - 1, -beta, -alpha, ply + 1, qdepth, deadline);
      if (sc > best) best = sc;
      if (sc > alpha) alpha = sc;
      if (alpha >= beta) break;
    }
    return best;
  }

  function mateInfo(cp) {
    if (cp >= MATE - 1000) return { moves: Math.ceil((MATE - cp) / 2), sign: 1 };
    if (cp <= -MATE + 1000) return { moves: Math.ceil((MATE + cp) / 2), sign: -1 };
    return null;
  }

  /*
   * Поиск лучшего хода с итеративным углублением.
   * opts: {depth (макс. глубина, по умолчанию 5), timeMs (по умолчанию 200), qdepth}
   */
  function search(pos, opts) {
    if (typeof pos === 'string') pos = root.Chess.parseFen(pos);
    if (typeof opts === 'number') opts = { depth: opts, timeMs: 1000, qdepth: arguments[2] };
    opts = opts || {};
    var maxDepth = opts.depth || 5;
    var timeMs = opts.timeMs || 200;
    var qdepth = opts.qdepth === undefined ? 4 : opts.qdepth;
    var deadline = Date.now() + timeMs;
    nodes = 0;
    var t0 = Date.now();
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) {
      return { cp: root.Chess.inCheck(pos) ? -MATE : 0, best: null, depth: 0, nodes: 0,
        ms: 0, mateIn: root.Chess.inCheck(pos) ? { moves: 0, sign: -1 } : null };
    }
    sortMoves(pos, moves);
    var best = moves[0], bestScore = 0, reached = 0;
    for (var depth = 1; depth <= maxDepth; depth++) {
      var alpha = -Infinity, localBest = moves[0], localScore = -Infinity;
      for (var i = 0; i < moves.length; i++) {
        var next = root.Chess.makeMove(pos, moves[i]);
        var sc = -negamax(next, depth - 1, -Infinity, -alpha, 1, qdepth, deadline);
        if (sc > localScore) { localScore = sc; localBest = moves[i]; }
        if (sc > alpha) alpha = sc;
        if (Date.now() > deadline && depth > 2) break;
      }
      if (Date.now() > deadline && depth > 2) break;
      best = localBest;
      bestScore = localScore;
      reached = depth;
      // лучший ход — первым на следующей итерации
      moves.sort(function (a, b) {
        if (a === best) return -1;
        if (b === best) return 1;
        return 0;
      });
      if (Math.abs(bestScore) > MATE - 1000) break;    // мат уже найден
    }
    return {
      cp: bestScore, best: best, depth: reached, nodes: nodes,
      ms: Date.now() - t0, mateIn: mateInfo(bestScore)
    };
  }

  // Оценка конкретного хода: поиск в позиции после него, с точки зрения ходящего.
  function searchMove(pos, move, opts) {
    opts = opts || {};
    var depth = opts.depth || 2;
    var qdepth = opts.qdepth === undefined ? 4 : opts.qdepth;
    var next = root.Chess.makeMove(pos, move);
    var r = search(next, { depth: depth, timeMs: opts.timeMs || 120, qdepth: qdepth });
    return { cp: -r.cp, mateIn: mateInfo(-r.cp), depth: r.depth };
  }

  function winProb(cp) {                      // ожидаемые очки 0..1 по оценке движка
    if (cp >= MATE - 1000) return 1;
    if (cp <= -MATE + 1000) return 0;
    return 1 / (1 + Math.exp(-cp / 320));
  }

  function material(pos) {
    var s = 0, sq = pos.squares;
    for (var i = 0; i < 64; i++) if (sq[i] && Math.abs(sq[i]) !== 6) s += sq[i] > 0 ? VALUE[sq[i]] : -VALUE[-sq[i]];
    return s;
  }

  root.Search = {
    evaluate: evaluate,
    search: search,
    searchMove: searchMove,
    material: material,
    winProb: winProb,
    mateInfo: mateInfo,
    MATE: MATE
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
