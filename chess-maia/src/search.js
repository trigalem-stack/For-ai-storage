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

  var VALUE = { 1: 100, 2: 320, 3: 330, 4: 500, 5: 900, 6: 0 };
  var PHASE = { 1: 0, 2: 1, 3: 1, 4: 2, 5: 4, 6: 0 };
  var MATE = 100000;
  var INF = 100001;        // конечная граница вместо Infinity: -Inf+1 = -Inf ломает окна

  // Позиционные таблицы PeSTO (Ronald Friederich, свободно публикуемая
  // оценочная функция, используется во многих движках): отдельные наборы для
  // миттельшпиля и эндшпиля, между ними — плавная интерполяция по фазе игры.
  // Строки записаны от 8-й горизонтали к 1-й (как принято публиковать).
  var PSTMG = {}, PSTEG = {};
  PSTMG[1] = [
    0, 0, 0, 0, 0, 0, 0, 0,
    98, 134, 61, 95, 68, 126, 34, -11,
    -6, 7, 26, 31, 65, 56, 25, -20,
    -14, 13, 6, 21, 23, 12, 17, -23,
    -27, -2, -5, 12, 17, 6, 10, -25,
    -26, -4, -4, -10, 3, 3, 33, -12,
    -35, -1, -20, -23, -15, 24, 38, -22,
    0, 0, 0, 0, 0, 0, 0, 0];
  PSTEG[1] = [
    0, 0, 0, 0, 0, 0, 0, 0,
    178, 173, 158, 134, 147, 132, 165, 187,
    94, 100, 85, 67, 56, 53, 82, 84,
    32, 24, 13, 5, -2, 4, 17, 17,
    13, 9, -3, -7, -7, -8, 3, -1,
    4, 7, -6, 1, 0, -5, -1, -8,
    13, 8, 8, 10, 13, 0, 2, -7,
    0, 0, 0, 0, 0, 0, 0, 0];
  PSTMG[2] = [
    -167, -89, -34, -49, 61, -97, -15, -107,
    -73, -41, 72, 36, 23, 62, 7, -17,
    -47, 60, 37, 65, 84, 129, 73, 44,
    -9, 17, 19, 53, 37, 69, 18, 22,
    -13, 4, 16, 13, 28, 19, 21, -8,
    -23, -9, 12, 10, 19, 17, 25, -16,
    -29, -53, -12, -3, -1, 18, -14, -19,
    -105, -21, -58, -33, -17, -28, -19, -23];
  PSTEG[2] = [
    -58, -38, -13, -28, -31, -27, -63, -99,
    -25, -8, -25, -2, -9, -25, -24, -52,
    -24, -20, 10, 9, -1, -9, -19, -41,
    -17, 3, 22, 22, 22, 11, 8, -18,
    -18, -6, 16, 25, 16, 17, 4, -18,
    -23, -3, -1, 15, 10, -3, -20, -22,
    -42, -20, -10, -5, -2, -20, -23, -44,
    -29, -51, -23, -15, -22, -18, -50, -64];
  PSTMG[3] = [
    -29, 4, -82, -37, -25, -42, 7, -8,
    -26, 16, -18, -13, 30, 59, 18, -47,
    -16, 37, 43, 40, 35, 50, 37, -2,
    -4, 5, 19, 50, 37, 37, 7, -2,
    -6, 13, 13, 26, 34, 12, 10, 4,
    0, 15, 15, 15, 14, 27, 18, 10,
    4, 15, 16, 0, 7, 21, 33, 1,
    -33, -3, -14, -21, -13, -12, -39, -21];
  PSTEG[3] = [
    -14, -21, -11, -8, -7, -9, -17, -24,
    -8, -4, 7, -12, -3, -13, -4, -14,
    2, -8, 0, -1, -2, 6, 0, 4,
    -3, 9, 12, 9, 14, 10, 3, 2,
    -6, 3, 13, 19, 7, 10, -3, -9,
    -12, -3, 8, 10, 13, 3, -7, -15,
    -14, -18, -7, -1, 4, -9, -15, -27,
    -23, -9, -23, -5, -9, -16, -5, -17];
  PSTMG[4] = [
    32, 42, 32, 51, 63, 9, 31, 43,
    27, 32, 58, 62, 80, 67, 26, 44,
    -5, 19, 26, 36, 17, 45, 61, 16,
    -24, -11, 7, 26, 24, 35, -8, -20,
    -36, -26, -12, -1, 9, -7, 6, -23,
    -45, -25, -16, -17, 3, 0, -5, -33,
    -44, -16, -20, -9, -1, 11, -6, -71,
    -19, -13, 1, 17, 16, 7, -37, -26];
  PSTEG[4] = [
    13, 10, 18, 15, 12, 12, 8, 5,
    11, 13, 13, 11, -3, 3, 8, 3,
    7, 7, 7, 5, 4, -3, -5, -3,
    4, 3, 13, 1, 2, 1, -1, 2,
    3, 5, 8, 4, -5, -6, -8, -11,
    -4, 0, -5, -1, -7, -12, -8, -16,
    -6, -6, 0, 2, -9, -9, -11, -3,
    -9, 2, 3, -1, -5, -13, 4, -20];
  PSTMG[5] = [
    -28, 0, 29, 12, 59, 44, 43, 45,
    -24, -39, -5, 1, -16, 57, 28, 54,
    -13, -17, 7, 8, 29, 56, 47, 57,
    -27, -27, -16, -16, -1, 17, -2, 1,
    -9, -26, -9, -10, -2, -4, 3, -3,
    -14, 2, -11, -2, -5, 2, 14, 5,
    -35, -8, 11, 2, 8, 15, -3, 1,
    -1, -18, -9, 10, -15, -25, -31, -50];
  PSTEG[5] = [
    -9, 22, 22, 27, 27, 19, 10, 20,
    -17, 20, 32, 41, 58, 25, 30, 0,
    -20, 6, 9, 49, 47, 35, 19, 9,
    3, 22, 24, 45, 57, 40, 57, 36,
    -18, 28, 19, 47, 31, 34, 39, 23,
    -16, -27, 15, 6, 9, 17, 10, 5,
    -22, -23, -30, -16, -16, -23, -36, -32,
    -33, -28, -22, -43, -5, -32, -20, -41];
  PSTMG[6] = [
    -65, 23, 16, -15, -56, -34, 2, 13,
    29, -1, -20, -7, -8, -4, -38, -29,
    -9, 24, 2, -16, -20, 6, 22, -22,
    -17, -20, -12, -27, -30, -25, -14, -36,
    -49, -1, -27, -39, -46, -44, -33, -51,
    -14, -14, -22, -46, -44, -30, -15, -27,
    1, 7, -8, -64, -43, -16, 9, 8,
    -15, 36, 12, -54, 8, -28, 24, 14];
  PSTEG[6] = [
    -74, -35, -18, -18, -11, 15, 4, -17,
    -12, 17, 14, 17, 17, 38, 23, 11,
    10, 17, 23, 15, 20, 45, 44, 13,
    -8, 22, 24, 27, 26, 33, 26, 3,
    -18, -4, 21, 24, 27, 23, 9, -11,
    -19, -3, 11, 21, 23, 16, 7, -9,
    -27, -11, 4, 13, 14, 4, -5, -17,
    -53, -34, -21, -11, -28, -14, -24, -43];

  function pstIndex(i, white) { return white ? (i ^ 56) : i; }

  var WPAWNS = [0, 0, 0, 0, 0, 0, 0, 0];
  var BPAWNS = [0, 0, 0, 0, 0, 0, 0, 0];
  var nodes = 0;
  var WMIN = new Int32Array(8), WMAX = new Int32Array(8), BMIN = new Int32Array(8), BMAX = new Int32Array(8);

  // Оценка в сантипешках с точки зрения ходящего: материал + таблицы PeSTO,
  // плавно между миттельшпилем и эндшпилем (24 единицы фазы), плюс структура
  // пешек, проходные пешки, пара слонов и ладьи на открытых линиях.
  function evaluate(pos) {
    var squares = pos.squares, i, p;
    var wB = 0, bB = 0;
    var wPawns = WPAWNS, bPawns = BPAWNS;
    var wMin = WMIN, wMax = WMAX, bMin = BMIN, bMax = BMAX;
    for (i = 0; i < 8; i++) { wPawns[i] = 0; bPawns[i] = 0; wMin[i] = 8; wMax[i] = -1; bMin[i] = 8; bMax[i] = -1; }
    var mg = 0, eg = 0, phase = 0;
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p) continue;
      var white = p > 0;
      var r = white ? p : -p;
      var idx = pstIndex(i, white);
      var m = VALUE[r] + PSTMG[r][idx];
      var e = VALUE[r] + PSTEG[r][idx];
      if (white) { mg += m; eg += e; } else { mg -= m; eg -= e; }
      phase += PHASE[r];
      if (r === 1) {
        var pf = i & 7, pr = i >> 3;
        if (white) {
          wPawns[pf]++;
          if (pr < wMin[pf]) wMin[pf] = pr;
          if (pr > wMax[pf]) wMax[pf] = pr;
        } else {
          bPawns[pf]++;
          if (pr < bMin[pf]) bMin[pf] = pr;
          if (pr > bMax[pf]) bMax[pf] = pr;
        }
      } else if (r === 3) {
        if (white) wB++; else bB++;
      }
    }
    if (phase > 24) phase = 24;
    var extra = 0;
    if (wB >= 2) extra += 30;
    if (bB >= 2) extra -= 30;
    for (var f = 0; f < 8; f++) {
      if (wPawns[f] > 1) extra -= 12 * (wPawns[f] - 1);
      if (bPawns[f] > 1) extra += 12 * (bPawns[f] - 1);
      var wNb = (f > 0 ? wPawns[f - 1] : 0) + (f < 7 ? wPawns[f + 1] : 0);
      var bNb = (f > 0 ? bPawns[f - 1] : 0) + (f < 7 ? bPawns[f + 1] : 0);
      if (wPawns[f] && !wNb) extra -= 14;
      if (bPawns[f] && !bNb) extra += 14;
    }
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
        var adv = p > 0 ? r2 : 7 - r2;
        var bonus = 6 + adv * 6;
        extra += p > 0 ? bonus : -bonus;
      }
    }
    for (i = 0; i < 64; i++) {
      p = squares[i];
      if (!p || (p !== 4 && p !== -4)) continue;
      var file = i & 7, own = p > 0 ? wPawns : bPawns, opp = p > 0 ? bPawns : wPawns;
      var rb = 0;
      if (!own[file] && !opp[file]) rb = 16;
      else if (!own[file]) rb = 8;
      extra += p > 0 ? rb : -rb;
    }
    var score = (mg * phase + eg * (24 - phase)) / 24 + extra;
    score = Math.round(score);
    return pos.turn > 0 ? score : -score;
  }

  // ---------- Zobrist-хеши и таблица транспозиций ----------
  var ZP = null, ZSIDE = 0, ZCAST = null, ZEP = null;
  var TT_BITS = 17, TT_SIZE = 1 << TT_BITS, TT_MASK = TT_SIZE - 1;
  var T_KEY = new Int32Array(TT_SIZE), T_VAL = new Int32Array(TT_SIZE);
  var T_META = new Int32Array(TT_SIZE), T_MOVE = new Int32Array(TT_SIZE);
  var T_GEN = new Int16Array(TT_SIZE), GEN = 1;
  var KILL1 = new Int32Array(64), KILL2 = new Int32Array(64), HIST = new Int32Array(4096);

  function zinit() {
    if (ZP) return;
    var s0 = 0x1f2e3d4c;
    function rnd() { s0 ^= s0 << 13; s0 ^= s0 >>> 17; s0 ^= s0 << 5; return s0 | 0; }
    ZP = {};
    for (var pc = -6; pc <= 6; pc++) {
      if (!pc) continue;
      var arr = ZP[pc] = new Int32Array(64);
      for (var i = 0; i < 64; i++) arr[i] = rnd();
    }
    ZSIDE = rnd();
    ZCAST = new Int32Array(16);
    for (i = 0; i < 16; i++) ZCAST[i] = rnd();
    ZEP = new Int32Array(9);
    for (i = 0; i < 9; i++) ZEP[i] = rnd();
  }
  function castIdx(pos) {
    return (pos.castling.K ? 1 : 0) | (pos.castling.Q ? 2 : 0) |
      (pos.castling.k ? 4 : 0) | (pos.castling.q ? 8 : 0);
  }
  function epIdx(pos) { return pos.ep >= 0 ? (pos.ep & 7) + 1 : 0; }
  function hashPos(pos) {
    zinit();
    var h = 0, sq = pos.squares;
    for (var i = 0; i < 64; i++) if (sq[i]) h ^= ZP[sq[i]][i];
    if (pos.turn < 0) h ^= ZSIDE;
    h ^= ZCAST[castIdx(pos)];
    h ^= ZEP[epIdx(pos)];
    return h | 0;
  }
  function childHash(pos, m, next) {
    var h = pos.hash ^ ZSIDE ^ ZCAST[castIdx(pos)] ^ ZCAST[castIdx(next)] ^ ZEP[epIdx(pos)] ^ ZEP[epIdx(next)];
    var pc = pos.squares[m.from];
    h ^= ZP[pc][m.from] ^ ZP[pc][m.to];
    var capSq = m.ep ? (m.to - 8 * pos.turn) : m.to;
    var cap = pos.squares[capSq];
    if (cap) h ^= ZP[cap][capSq];
    if (m.promo) h ^= ZP[pc][m.to] ^ ZP[m.promo * pos.turn][m.to];
    if (m.castle === 1) { h ^= ZP[4][m.from + 3] ^ ZP[4][m.from + 1]; }
    else if (m.castle === 2) { h ^= ZP[4][m.from - 4] ^ ZP[4][m.from - 1]; }
    return h | 0;
  }
  function encMove(m) { return (m.from & 63) | ((m.to & 63) << 6) | (((m.promo || 0) & 7) << 12); }
  function decMove(e) { return { from: e & 63, to: (e >> 6) & 63, promo: (e >> 12) & 7 }; }
  function hasNonPawn(pos) {
    var sq = pos.squares, side = pos.turn;
    for (var i = 0; i < 64; i++) {
      var p = sq[i];
      if (!p || (p > 0) !== (side > 0)) continue;
      var r = p > 0 ? p : -p;
      if (r !== 1 && r !== 6) return true;
    }
    return false;
  }

  function scoreMove(pos, m) {
    var pc = Math.abs(pos.squares[m.from]), target = pos.squares[m.to];
    var s = 0;
    if (target) s += 10 * VALUE[Math.abs(target)] - VALUE[pc];
    if (m.ep) s += 900;
    if (m.promo) s += VALUE[m.promo];
    return s;
  }

  function sortMoves(pos, moves, ply, ttMove) {
    for (var i = 0; i < moves.length; i++) {
      var m = moves[i];
      var s = scoreMove(pos, m);
      var e = encMove(m);
      if (ttMove && e === ttMove) s += 1e7;
      else if (ply !== undefined) {
        if (e === KILL1[ply]) s += 5e6;
        else if (e === KILL2[ply]) s += 4e6;
        else s += HIST[(m.from << 6) | m.to] >> 6;
      }
      m._s = s;
    }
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
    var inCheck = root.Chess.inCheck(pos);
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) return inCheck ? -MATE + ply : 0;
    if (depth <= 0) return quiesce(pos, alpha, beta, ply, qdepth);
    if ((nodes & 511) === 0 && Date.now() > deadline) return evaluate(pos);

    zinit();
    if (pos.hash === undefined) pos.hash = hashPos(pos);
    var h = pos.hash, slot = h & TT_MASK, ttMove = 0;
    if (T_GEN[slot] === GEN && T_KEY[slot] === h) {
      ttMove = T_MOVE[slot];
      var td = T_META[slot] >> 8, tf = T_META[slot] & 15, tv = T_VAL[slot];
      if (tv > MATE - 1000) tv -= ply; else if (tv < -MATE + 1000) tv += ply;
      if (td >= depth) {
        if (tf === 0) return tv;
        if (tf === 1 && tv >= beta) return tv;
        if (tf === 2 && tv <= alpha) return tv;
      }
    }
    var alphaOrig = alpha;

    // отсечение «пустым ходом»: у соперника всегда есть ответ
    if (depth >= 3 && !inCheck && hasNonPawn(pos)) {
      var nullPos = {
        squares: pos.squares, turn: -pos.turn, castling: pos.castling, ep: -1,
        hash: (h ^ ZSIDE ^ ZEP[epIdx(pos)] ^ ZEP[0]) | 0
      };
      var R = depth >= 6 ? 3 : 2;
      var nullScore = -negamax(nullPos, depth - 1 - R, -beta, -beta + 1, ply + 1, qdepth, deadline);
      if (nullScore >= beta) return beta;
    }

    sortMoves(pos, moves, ply, ttMove);
    var squares = pos.squares;
    var best = -INF, bestMoveEnc = 0;
    for (var i = 0; i < moves.length; i++) {
      var m = moves[i];
      var next = root.Chess.makeMove(pos, m);
      next.hash = childHash(pos, m, next);
      var sc;
      var quiet = !squares[m.to] && !m.ep && !m.promo;
      var red = (depth >= 3 && i >= 3 && quiet && !inCheck) ? (depth >= 6 && i >= 6 ? 2 : 1) : 0;
      if (red) {
        sc = -negamax(next, depth - 1 - red, -beta, -alpha, ply + 1, qdepth, deadline);
        if (sc <= alpha) { if (sc > best) best = sc; continue; }
      } else if (i > 0) {
        sc = -negamax(next, depth - 1, -alpha - 1, -alpha, ply + 1, qdepth, deadline);
        if (sc <= alpha) { if (sc > best) best = sc; continue; }
      }
      sc = -negamax(next, depth - 1, -beta, -alpha, ply + 1, qdepth, deadline);
      if (sc > best) { best = sc; bestMoveEnc = encMove(m); }
      if (sc > alpha) alpha = sc;
      if (alpha >= beta) {
        if (quiet) {
          var e2 = encMove(m);
          if (KILL1[ply] !== e2) { KILL2[ply] = KILL1[ply]; KILL1[ply] = e2; }
          HIST[(m.from << 6) | m.to] += depth * depth;
        }
        break;
      }
    }
    // сохранение в таблицу
    var flag = best <= alphaOrig ? 2 : (best >= beta ? 1 : 0);
    var sv = best;
    if (sv > MATE - 1000) sv += ply; else if (sv < -MATE + 1000) sv -= ply;
    T_GEN[slot] = GEN; T_KEY[slot] = h; T_VAL[slot] = sv;
    T_META[slot] = (depth << 8) | flag; T_MOVE[slot] = bestMoveEnc;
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
    zinit();
    GEN = (GEN + 1) & 0x7fff;
    if (!GEN) GEN = 1;
    for (var kk = 0; kk < 64; kk++) { KILL1[kk] = 0; KILL2[kk] = 0; }
    pos.hash = hashPos(pos);
    var moves = root.Chess.legalMoves(pos);
    if (!moves.length) {
      return { cp: root.Chess.inCheck(pos) ? -MATE : 0, best: null, depth: 0, nodes: 0,
        ms: 0, mateIn: root.Chess.inCheck(pos) ? { moves: 0, sign: -1 } : null };
    }
    sortMoves(pos, moves);
    var best = moves[0], bestScore = 0, reached = 0;
    for (var depth = 1; depth <= maxDepth; depth++) {
      var alpha = -INF, localBest = moves[0], localScore = -INF;
      for (var i = 0; i < moves.length; i++) {
        var next = root.Chess.makeMove(pos, moves[i]);
        next.hash = childHash(pos, moves[i], next);
        var sc = -negamax(next, depth - 1, -INF, -alpha, 1, qdepth, deadline);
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
