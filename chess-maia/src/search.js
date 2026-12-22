/*
 * «Второй движок» — быстрый альфа-бета поиск для оценки ходов и классификации
 * (материал + таблицы позиций, взятия в порядке MVV-LVA, форсированное добивание).
 * Служит опорой для разметки ходов: промах / зевок / неточность / бриллиант.
 */
(function (root) {
  'use strict';

  var VALUE = { 1: 100, 2: 320, 3: 330, 4: 500, 5: 900, 6: 0 };

  // таблицы «пешка/конь/слон/ладья/ферзь/король» для белых с точки зрения a1 = 0
  var PST_P = [
    0, 0, 0, 0, 0, 0, 0, 0,
    5, 10, 10, -20, -20, 10, 10, 5,
    5, -5, -10, 0, 0, -10, -5, 5,
    0, 0, 0, 20, 20, 0, 0, 0,
    5, 5, 10, 25, 25, 10, 5, 5,
    10, 10, 20, 30, 30, 20, 10, 10,
    50, 50, 50, 50, 50, 50, 50, 50,
    0, 0, 0, 0, 0, 0, 0, 0];
  var PST_N = [
    -50, -40, -30, -30, -30, -30, -40, -50,
    -40, -20, 0, 5, 5, 0, -20, -40,
    -30, 5, 10, 15, 15, 10, 5, -30,
    -30, 0, 15, 20, 20, 15, 0, -30,
    -30, 5, 15, 20, 20, 15, 5, -30,
    -30, 0, 10, 15, 15, 10, 0, -30,
    -40, -20, 0, 0, 0, 0, -20, -40,
    -50, -40, -30, -30, -30, -30, -40, -50];
  var PST_B = [
    -20, -10, -10, -10, -10, -10, -10, -20,
    -10, 5, 0, 0, 0, 0, 5, -10,
    -10, 10, 10, 10, 10, 10, 10, -10,
    -10, 0, 10, 10, 10, 10, 0, -10,
    -10, 5, 5, 10, 10, 5, 5, -10,
    -10, 0, 5, 10, 10, 5, 0, -10,
    -10, 0, 0, 0, 0, 0, 0, -10,
    -20, -10, -10, -10, -10, -10, -10, -20];
  var PST_R = [
    0, 0, 0, 5, 5, 0, 0, 0,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    -5, 0, 0, 0, 0, 0, 0, -5,
    5, 10, 10, 10, 10, 10, 10, 5,
    0, 0, 0, 0, 0, 0, 0, 0];
  var PST_Q = [
    -20, -10, -10, -5, -5, -10, -10, -20,
    -10, 0, 5, 0, 0, 0, 0, -10,
    -10, 5, 5, 5, 5, 5, 0, -10,
    -5, 0, 5, 5, 5, 5, 0, -5,
    0, 0, 5, 5, 5, 5, 0, -5,
    -10, 5, 5, 5, 5, 5, 0, -10,
    -10, 0, 5, 0, 0, 0, 0, -10,
    -20, -10, -10, -5, -5, -10, -10, -20];
  var PST_K = [
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -30, -40, -40, -50, -50, -40, -40, -30,
    -20, -30, -30, -40, -40, -30, -30, -20,
    -10, -20, -20, -20, -20, -20, -20, -10,
    20, 20, 0, 0, 0, 0, 20, 20,
    20, 30, 10, 0, 0, 10, 30, 20];
  var PST = { 1: PST_P, 2: PST_N, 3: PST_B, 4: PST_R, 5: PST_Q, 6: PST_K };

  // зеркало таблицы по вертикали (для чёрных)
  function mirror(sq) { return (7 - (sq >> 3)) * 8 + (sq & 7); }

  function evaluate(squares, turn) {
    var score = 0, bishops = { w: 0, b: 0 }, i;
    for (i = 0; i < 64; i++) {
      var p = squares[i];
      if (!p) continue;
      var role = Math.abs(p), sign = p > 0 ? 1 : -1;
      var pst = PST[role][p > 0 ? i : mirror(i)];
      score += sign * (VALUE[role] + pst);
      if (role === 3) bishops[p > 0 ? 'w' : 'b']++;
    }
    if (bishops.w >= 2) score += 25;
    if (bishops.b >= 2) score -= 25;
    return (turn > 0 ? score : -score);
  }

  function material(squares, side) {          // материал одной стороны в пешках
    var sum = 0;
    for (var i = 0; i < 64; i++) {
      var p = squares[i];
      if (!p || (p > 0) !== (side > 0)) continue;
      if (Math.abs(p) === 6) continue;
      sum += VALUE[Math.abs(p)] / 100;
    }
    return sum;
  }

  var MATE = 100000;

  function scoreMove(pos, m) {
    var pc = Math.abs(pos.squares[m.from]), target = pos.squares[m.to];
    var s = 0;
    if (target) s += 10 * VALUE[Math.abs(target)] - VALUE[pc];
    if (m.ep) s += 900;
    if (m.promo) s += VALUE[m.promo];
    return s;
  }

  var nodes = 0;

  function negamax(pos, depth, alpha, beta, qdepth) {
    nodes++;
    var squares = pos.squares;
    var side = pos.turn;
    if (depth <= 0 && qdepth <= 0) return evaluate(squares, side);
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) {
      return root.Chess.inCheck(pos) ? -MATE + (10 - depth) : 0;
    }
    if (depth <= 0) {
      // форсированное добивание: только взятия и превращения
      var caps = moves.filter(function (m) { return squares[m.to] || m.ep || m.promo; });
      if (!caps.length) return evaluate(squares, side);
      moves = caps;
    }
    moves.sort(function (a, b) { return scoreMove(pos, b) - scoreMove(pos, a); });
    var best = -Infinity;
    for (var i = 0; i < moves.length; i++) {
      var next = root.Chess.makeMove(pos, moves[i]);
      var sc = -negamax(next, depth - 1, -beta, -alpha, qdepth - 1);
      if (sc > best) best = sc;
      if (sc > alpha) alpha = sc;
      if (alpha >= beta) break;
    }
    return best;
  }

  /*
   * Оценка позиции поиском. Возвращает {cp (в сантипешках с точки зрения ходящего),
   * best (лучший ход), depth}.
   */
  function search(pos, depth, qdepth) {
    depth = depth === undefined ? 3 : depth;
    qdepth = qdepth === undefined ? 3 : qdepth;
    nodes = 0;
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) return { cp: root.Chess.inCheck(pos) ? -MATE : 0, best: null, nodes: 0 };
    moves.sort(function (a, b) { return scoreMove(pos, b) - scoreMove(pos, a); });
    var alpha = -Infinity, bestMove = moves[0], bestScore = -Infinity;
    for (var i = 0; i < moves.length; i++) {
      var next = root.Chess.makeMove(pos, moves[i]);
      var sc = -negamax(next, depth - 1, -Infinity, -alpha, qdepth);
      if (sc > bestScore) { bestScore = sc; bestMove = moves[i]; }
      if (sc > alpha) alpha = sc;
    }
    return { cp: bestScore, best: bestMove, nodes: nodes };
  }

  function winProb(cp) {                      // ожидаемые очки 0..1 по оценке движка
    if (cp >= MATE - 1000) return 1;
    if (cp <= -MATE + 1000) return 0;
    return 1 / (1 + Math.exp(-cp / 320));
  }

  root.Search = {
    evaluate: evaluate,
    search: search,
    material: material,
    winProb: winProb,
    MATE: MATE
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
