/*
 * Простые, но полные правила шахмат для офлайн-приложения (JS, без зависимостей).
 * Квадраты: 0 = a1 ... 63 = h8.  Фигуры: 1 P, 2 N, 3 B, 4 R, 5 Q, 6 K; чёрные — со знаком минус.
 * Позиция — неизменяемый объект (все ходы возвращают новую позицию).
 */
(function (root) {
  'use strict';

  var START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
  var ROLE_OF_CHAR = { p: 1, n: 2, b: 3, r: 4, q: 5, k: 6 };
  var CHAR_OF_ROLE = ['', 'p', 'n', 'b', 'r', 'q', 'k'];
  var KNIGHT_D = [[1, 2], [2, 1], [2, -1], [1, -2], [-1, -2], [-2, -1], [-2, 1], [-1, 2]];
  var KING_D = [[1, 0], [1, 1], [0, 1], [-1, 1], [-1, 0], [-1, -1], [0, -1], [1, -1]];
  var BISHOP_D = [[1, 1], [1, -1], [-1, 1], [-1, -1]];
  var ROOK_D = [[1, 0], [-1, 0], [0, 1], [0, -1]];

  function file(sq) { return sq & 7; }
  function rank(sq) { return sq >> 3; }
  function onBoard(f, r) { return f >= 0 && f < 8 && r >= 0 && r < 8; }
  function sqName(sq) { return String.fromCharCode(97 + file(sq)) + (rank(sq) + 1); }
  function nameToSq(name) {
    return (name.charCodeAt(0) - 97) + (Number(name[1]) - 1) * 8;
  }

  function parseFen(fen) {
    fen = (fen || START_FEN).trim();
    var parts = fen.split(/\s+/);
    var squares = new Int8Array(64);
    var rows = parts[0].split('/');
    for (var r = 0; r < 8; r++) {
      var f = 0, row = rows[7 - r];
      for (var i = 0; i < row.length; i++) {
        var ch = row[i];
        if (ch >= '1' && ch <= '8') { f += Number(ch); continue; }
        var role = ROLE_OF_CHAR[ch.toLowerCase()];
        squares[f + r * 8] = (ch === ch.toUpperCase()) ? role : -role;
        f++;
      }
    }
    var castling = parts[2] && parts[2] !== '-' ? parts[2] : '';
    return {
      squares: squares,
      turn: (parts[1] || 'w') === 'w' ? 1 : -1,
      castling: {
        K: castling.indexOf('K') >= 0, Q: castling.indexOf('Q') >= 0,
        k: castling.indexOf('k') >= 0, q: castling.indexOf('q') >= 0
      },
      ep: parts[3] && parts[3] !== '-' ? nameToSq(parts[3]) : -1,
      halfmove: parts[4] ? Number(parts[4]) : 0,
      fullmove: parts[5] ? Number(parts[5]) : 1
    };
  }

  function toFen(pos) {
    var out = '';
    for (var r = 7; r >= 0; r--) {
      var empty = 0;
      for (var f = 0; f < 8; f++) {
        var p = pos.squares[f + r * 8];
        if (!p) { empty++; continue; }
        if (empty) { out += empty; empty = 0; }
        var ch = CHAR_OF_ROLE[Math.abs(p)];
        out += p > 0 ? ch.toUpperCase() : ch;
      }
      if (empty) out += empty;
      if (r) out += '/';
    }
    var cast = '';
    if (pos.castling.K) cast += 'K';
    if (pos.castling.Q) cast += 'Q';
    if (pos.castling.k) cast += 'k';
    if (pos.castling.q) cast += 'q';
    return out + ' ' + (pos.turn > 0 ? 'w' : 'b') + ' ' + (cast || '-') + ' ' +
      (pos.ep >= 0 ? sqName(pos.ep) : '-') + ' ' + pos.halfmove + ' ' + pos.fullmove;
  }

  function kingSquare(squares, side) {
    var k = 6 * side;
    for (var i = 0; i < 64; i++) if (squares[i] === k) return i;
    return -1;
  }

  function isAttacked(squares, sq, bySide) {
    var f = file(sq), r = rank(sq), i, d, ff, rr, pc;
    // пешки
    var pr = r - bySide;                       // откуда могла прийти пешка
    if (pr >= 0 && pr < 8) {
      for (i = -1; i <= 1; i += 2) {
        ff = f + i;
        if (ff < 0 || ff > 7) continue;
        if (squares[ff + pr * 8] === 1 * bySide) return true;
      }
    }
    // кони
    for (i = 0; i < 8; i++) {
      ff = f + KNIGHT_D[i][0]; rr = r + KNIGHT_D[i][1];
      if (!onBoard(ff, rr)) continue;
      if (squares[ff + rr * 8] === 2 * bySide) return true;
    }
    // король
    for (i = 0; i < 8; i++) {
      ff = f + KING_D[i][0]; rr = r + KING_D[i][1];
      if (!onBoard(ff, rr)) continue;
      if (squares[ff + rr * 8] === 6 * bySide) return true;
    }
    // слон/ферзь
    for (i = 0; i < 4; i++) {
      d = BISHOP_D[i]; ff = f + d[0]; rr = r + d[1];
      while (onBoard(ff, rr)) {
        pc = squares[ff + rr * 8];
        if (pc) {
          if (pc === 3 * bySide || pc === 5 * bySide) return true;
          break;
        }
        ff += d[0]; rr += d[1];
      }
    }
    // ладья/ферзь
    for (i = 0; i < 4; i++) {
      d = ROOK_D[i]; ff = f + d[0]; rr = r + d[1];
      while (onBoard(ff, rr)) {
        pc = squares[ff + rr * 8];
        if (pc) {
          if (pc === 4 * bySide || pc === 5 * bySide) return true;
          break;
        }
        ff += d[0]; rr += d[1];
      }
    }
    return false;
  }

  function inCheck(pos, side) {
    side = side || pos.turn;
    var k = kingSquare(pos.squares, side);
    return k >= 0 && isAttacked(pos.squares, k, -side);
  }

  // Псевдолегальные ходы (без проверки на шах).
  function pseudoMoves(pos) {
    var res = [], sq, pc, side = pos.turn, i, d, ff, rr, t;
    var squares = pos.squares;
    for (sq = 0; sq < 64; sq++) {
      pc = squares[sq];
      if (!pc || (pc > 0) !== (side > 0)) continue;
      var role = Math.abs(pc), f = file(sq), r = rank(sq);
      if (role === 1) {
        var dir = side, startRank = side > 0 ? 1 : 6, promoRank = side > 0 ? 7 : 0;
        var one = sq + dir * 8;
        if (one >= 0 && one < 64 && !squares[one]) {
          if (rank(one) === promoRank) {
            res.push({ from: sq, to: one, promo: 5 }, { from: sq, to: one, promo: 4 },
              { from: sq, to: one, promo: 3 }, { from: sq, to: one, promo: 2 });
          } else {
            res.push({ from: sq, to: one });
            if (r === startRank) {
              var two = sq + dir * 16;
              if (!squares[two]) res.push({ from: sq, to: two, double: true });
            }
          }
        }
        for (i = -1; i <= 1; i += 2) {
          ff = f + i;
          if (ff < 0 || ff > 7) continue;
          t = sq + dir * 8 + i;
          if (t < 0 || t > 63) continue;
          if (t === pos.ep) {
            res.push({ from: sq, to: t, ep: true });
          } else if (squares[t] && (squares[t] > 0) !== (side > 0)) {
            if (rank(t) === promoRank) {
              res.push({ from: sq, to: t, promo: 5 }, { from: sq, to: t, promo: 4 },
                { from: sq, to: t, promo: 3 }, { from: sq, to: t, promo: 2 });
            } else {
              res.push({ from: sq, to: t });
            }
          }
        }
      } else if (role === 2 || role === 6) {
        var offs = role === 2 ? KNIGHT_D : KING_D;
        for (i = 0; i < 8; i++) {
          ff = f + offs[i][0]; rr = r + offs[i][1];
          if (!onBoard(ff, rr)) continue;
          t = ff + rr * 8;
          if (!squares[t] || (squares[t] > 0) !== (side > 0)) res.push({ from: sq, to: t });
        }
      } else {
        var dirs = role === 3 ? BISHOP_D : role === 4 ? ROOK_D : BISHOP_D.concat(ROOK_D);
        for (i = 0; i < dirs.length; i++) {
          d = dirs[i]; ff = f + d[0]; rr = r + d[1];
          while (onBoard(ff, rr)) {
            t = ff + rr * 8;
            if (!squares[t]) {
              res.push({ from: sq, to: t });
            } else {
              if ((squares[t] > 0) !== (side > 0)) res.push({ from: sq, to: t });
              break;
            }
            ff += d[0]; rr += d[1];
          }
        }
      }
    }
    // рокировки
    var kSq = kingSquare(squares, side);
    if (kSq >= 0) {
      var homeRank = side > 0 ? 0 : 7;
      if (rank(kSq) === homeRank && file(kSq) === 4) {
        var canK = side > 0 ? pos.castling.K : pos.castling.k;
        var canQ = side > 0 ? pos.castling.Q : pos.castling.q;
        if (canK && !squares[kSq + 1] && !squares[kSq + 2] &&
          squares[kSq + 3] === 4 * side &&
          !isAttacked(squares, kSq, -side) && !isAttacked(squares, kSq + 1, -side) &&
          !isAttacked(squares, kSq + 2, -side)) {
          res.push({ from: kSq, to: kSq + 2, castle: 1 });
        }
        if (canQ && !squares[kSq - 1] && !squares[kSq - 2] && !squares[kSq - 3] &&
          squares[kSq - 4] === 4 * side &&
          !isAttacked(squares, kSq, -side) && !isAttacked(squares, kSq - 1, -side) &&
          !isAttacked(squares, kSq - 2, -side)) {
          res.push({ from: kSq, to: kSq - 2, castle: 2 });
        }
      }
    }
    return res;
  }

  function makeMove(pos, m) {
    var squares = new Int8Array(pos.squares);
    var pc = squares[m.from], side = pos.turn;
    var cast = { K: pos.castling.K, Q: pos.castling.Q, k: pos.castling.k, q: pos.castling.q };
    squares[m.from] = 0;
    if (m.ep) squares[m.to - 8 * side] = 0;
    squares[m.to] = m.promo ? m.promo * side : pc;
    if (m.castle === 1) {
      squares[m.from + 1] = squares[m.from + 3];
      squares[m.from + 3] = 0;
    } else if (m.castle === 2) {
      squares[m.from - 1] = squares[m.from - 4];
      squares[m.from - 4] = 0;
    }
    if (pc === 6) { if (side > 0) { cast.K = cast.Q = false; } else { cast.k = cast.q = false; } }
    if (pc === 4) {
      if (m.from === 0) cast.Q = false;
      if (m.from === 7) cast.K = false;
      if (m.from === 56) cast.q = false;
      if (m.from === 63) cast.k = false;
    }
    if (m.to === 0) cast.Q = false;
    if (m.to === 7) cast.K = false;
    if (m.to === 56) cast.q = false;
    if (m.to === 63) cast.k = false;
    var capture = pos.squares[m.to] !== 0 || m.ep;
    return {
      squares: squares,
      turn: -side,
      castling: cast,
      ep: m.double ? (m.from + m.to) / 2 : -1,
      halfmove: (Math.abs(pc) === 1 || capture) ? 0 : pos.halfmove + 1,
      fullmove: pos.fullmove + (side > 0 ? 0 : 1)
    };
  }

  function legalMoves(pos) {
    var pseudo = pseudoMoves(pos), res = [];
    for (var i = 0; i < pseudo.length; i++) {
      var m = pseudo[i];
      var next = makeMove(pos, m);
      if (!isAttacked(next.squares, kingSquare(next.squares, pos.turn), -pos.turn)) res.push(m);
    }
    return res;
  }

  function moveToUci(m) {
    return sqName(m.from) + sqName(m.to) + (m.promo ? CHAR_OF_ROLE[m.promo] : '');
  }

  function uciToMove(pos, uci) {
    var ms = legalMoves(pos);
    for (var i = 0; i < ms.length; i++) if (moveToUci(ms[i]) === uci) return ms[i];
    return null;
  }

  function insufficientMaterial(pos) {
    var minors = { w: 0, b: 0 }, bishops = [];
    for (var i = 0; i < 64; i++) {
      var p = pos.squares[i];
      if (!p) continue;
      var role = Math.abs(p);
      if (role === 1 || role === 4 || role === 5) return false;
      if (role === 2) minors[p > 0 ? 'w' : 'b']++;
      else if (role === 3) {
        minors[p > 0 ? 'w' : 'b']++;
        bishops.push(((i & 7) + (i >> 3)) & 1);
      }
    }
    if (minors.w === 0 && minors.b === 0) return true;
    if (minors.w <= 1 && minors.b === 0) return true;
    if (minors.w === 0 && minors.b <= 1) return true;
    if (bishops.length >= 2) {
      var c = bishops[0], same = true;
      for (var j = 1; j < bishops.length; j++) if (bishops[j] !== c) same = false;
      return same;
    }
    return false;
  }

  // Ключ повторения: 4 поля FEN, поле взятия на проходе учитывается только
  // если такое взятие действительно возможно (как в lc0).
  function repetitionKey(pos) {
    var fen = toFen(pos);
    var parts = fen.split(' ');
    if (parts[3] !== '-') {
      var has = false;
      var ms = legalMoves(pos);
      for (var i = 0; i < ms.length; i++) if (ms[i].ep) { has = true; break; }
      if (!has) parts[3] = '-';
    }
    return parts.slice(0, 4).join(' ');
  }

  function moveNumber(pos, move) {
    var piece = pos.squares[move.from];
    var san;
    var target = pos.squares[move.to];
    if (move.castle === 1) san = 'O-O';
    else if (move.castle === 2) san = 'O-O-O';
    else {
      var role = Math.abs(piece);
      var name = { 1: '', 2: 'N', 3: 'B', 4: 'R', 5: 'Q', 6: 'K' }[role];
      var cap = !!(target || move.ep);
      // у пешки перед «x» ставится буква вертикали: exd5
      if (role === 1) name = cap ? 'abcdefgh'[move.from & 7] : '';
      san = name + (cap ? 'x' : '') + sqName(move.to);
      if (move.promo) san += '=' + CHAR_OF_ROLE[move.promo].toUpperCase();
      var same = legalMoves(pos).filter(function (m) {
        return m.to === move.to && m.from !== move.from && pos.squares[m.from] === piece;
      });
      if (same.length && role !== 1) {
        // уточнение как в шахматной записи: Nbd7 / N1d2, а не Nb8d7
        var fileCh = 'abcdefgh'[move.from & 7];
        var rankCh = sqName(move.from).charAt(1);
        var sameFile = false;
        for (var si = 0; si < same.length; si++) if ((same[si].from & 7) === (move.from & 7)) sameFile = true;
        san = CHAR_OF_ROLE[role].toUpperCase() + (sameFile ? rankCh : fileCh) +
          (cap ? 'x' : '') + sqName(move.to);
        if (move.promo) san += '=' + CHAR_OF_ROLE[move.promo].toUpperCase();
      }
    }
    var next = makeMove(pos, move);
    if (inCheck(next, -next.turn)) san += legalMoves(next).length ? '+' : '#';
    return san;
  }

  root.Chess = {
    START_FEN: START_FEN,
    parseFen: parseFen,
    toFen: toFen,
    legalMoves: legalMoves,
    pseudoMoves: pseudoMoves,
    makeMove: makeMove,
    inCheck: inCheck,
    isAttacked: isAttacked,
    kingSquare: kingSquare,
    insufficientMaterial: insufficientMaterial,
    repetitionKey: repetitionKey,
    moveToUci: moveToUci,
    uciToMove: uciToMove,
    moveNumber: moveNumber,
    sqName: sqName,
    nameToSq: nameToSq,
    file: file,
    rank: rank
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
