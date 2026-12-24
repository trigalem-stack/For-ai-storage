/*
 * Разметка ходов и точность — правила из форка kibitz (Central3465/kibitz,
 * shared/src/lib/reporter, GPL-3.0; основа — WintrCat/wintrchess). Промах — из kibitz.
 *
 * Работает поверх нашего движка (root.Chess из engine.js). Позиция — объект
 * движка {squares, turn, castling, ep, ...}; цвета: белые +1, чёрные −1.
 * Оценка — {type: 'centipawn'|'mate', value}, значение с точки зрения белых
 * (для мата — число ходов со знаком: + белые ставят мат).
 *
 * Вход разметки:
 *   before      — позиция до хода (ходит игрок, которому принадлежит ход)
 *   after       — позиция после хода
 *   move        — ход движка (из before)
 *   topUci      — первый ход лучшей линии движка в before
 *   evalBefore  — оценка лучшей линии в before
 *   evalAfter   — оценка позиции after
 *   secondEval  — оценка второй линии в before (если есть)
 *   opponentPrevEval — оценка до последнего хода соперника (для промаха)
 *   lines       — линии движка в before по порядку [{uci, evaluation}] (для оценки сыгранного хода)
 *   playedUci   — сыгранный ход в UCI
 *   theory      — ход из теории (true/false, решает вызывающий код)
 */
(function (root) {
  'use strict';

  var PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
  var VALUE = { 1: 1, 2: 3, 3: 3, 4: 5, 5: 9, 6: Infinity };
  var WHITE = 1, BLACK = -1;
  var GRADIENT = 0.00368208;           // как в kibitz (defaultCentipawnGradient)

  var CL = {
    BRILLIANT: 'brilliant', CRITICAL: 'critical', BEST: 'best', EXCELLENT: 'excellent',
    OKAY: 'okay', INACCURACY: 'inaccuracy', MISS: 'miss', MISTAKE: 'mistake',
    BLUNDER: 'blunder', THEORY: 'theory', FORCED: 'forced'
  };
  var CLASS_VALUE = {
    blunder: 0, mistake: 1, miss: 1, inaccuracy: 2, okay: 3, excellent: 4,
    best: 5, critical: 5, brilliant: 5, forced: 5, theory: 5
  };

  function C() { return root.Chess; }
  function file(sq) { return sq & 7; }
  function rank(sq) { return sq >> 3; }

  // ---------- позиция ----------
  function clone(pos) {
    return {
      squares: new Int8Array(pos.squares), turn: pos.turn, castling: pos.castling,
      ep: pos.ep, halfmove: pos.halfmove, fullmove: pos.fullmove
    };
  }
  // смена хода очищает взятие в проходе (как setFenTurn в WintrChess)
  function withTurn(pos, side) {
    var c = clone(pos);
    if (c.turn !== side) c.ep = -1;
    c.turn = side;
    return c;
  }
  function removeAt(pos, sq) { var c = clone(pos); c.squares[sq] = 0; return c; }
  function putAt(pos, type, color, sq) { var c = clone(pos); c.squares[sq] = type * color; return c; }
  function pieceAt(pos, sq) {
    var v = pos.squares[sq];
    return v ? { type: Math.abs(v), color: v > 0 ? WHITE : BLACK, square: sq } : null;
  }
  function piecesOf(pos) {
    var out = [];
    for (var s = 0; s < 64; s++) { var p = pieceAt(pos, s); if (p) out.push(p); }
    return out;
  }
  function captureSq(pos, m) { return m.ep ? m.to - 8 * pos.turn : m.to; }
  // ход в виде «сырого» (как RawMove в WintrChess)
  function rawMove(pos, m) {
    var r = { piece: Math.abs(pos.squares[m.from]), color: pos.turn, from: m.from, to: m.to };
    if (m.promo) r.promotion = m.promo;
    return r;
  }
  // полный ход с взятием (как chess.js Move: captured, promotion)
  function viewMove(pos, m) {
    var cs = captureSq(pos, m);
    return {
      piece: Math.abs(pos.squares[m.from]), color: pos.turn, from: m.from, to: m.to,
      captured: Math.abs(pos.squares[cs]), promotion: m.promo || 0, engine: m
    };
  }
  function legal(pos) { return C().legalMoves(pos); }
  // ход по клеткам (как chess.js move({from, to, promotion}))
  function findLegal(pos, from, to, promotion) {
    var ms = legal(pos), any = null;
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i];
      if (m.from !== from || m.to !== to) continue;
      if (promotion && m.promo === promotion) return m;
      if (!any) any = m;
    }
    return promotion ? null : any;
  }
  function inCheck(pos) { return C().inCheck(pos, pos.turn); }
  function isCheckmate(pos) { return legal(pos).length === 0 && inCheck(pos); }
  function hasMateMove(pos) {
    return legal(pos).some(function (m) {
      var n = C().makeMove(pos, m);
      return C().inCheck(n, n.turn) && legal(n).length === 0;
    });
  }
  function moveKey(r) { return [r.piece, r.color, r.from, r.to, r.promotion || 0].join(','); }
  function symDiff(a, b) {
    var seen = {}, out = [];
    function add(x) { var k = moveKey(x); if (!seen[k]) { seen[k] = 1; out.push(x); } }
    a.forEach(function (x) { if (!b.some(function (y) { return moveKey(y) === moveKey(x); })) add(x); });
    b.forEach(function (x) { if (!a.some(function (y) { return moveKey(y) === moveKey(x); })) add(x); });
    return out;
  }

  // ---------- атаки и защита (attackers.ts / defenders.ts) ----------
  function directAttacks(pos, piece) {
    var aSide = -piece.color;
    var b = withTurn(pos, aSide);
    var out = [];
    legal(b).forEach(function (m) {
      if (captureSq(b, m) === piece.square) out.push(rawMove(b, m));
    });
    // король, стоящий рядом, тоже атакует (как kingAttackerSquare в WintrChess)
    var kingSq = -1;
    for (var df = -1; df <= 1 && kingSq < 0; df++) {
      for (var dr = -1; dr <= 1 && kingSq < 0; dr++) {
        if (!df && !dr) continue;
        var f = file(piece.square) + df, r = rank(piece.square) + dr;
        if (f < 0 || f > 7 || r < 0 || r > 7) continue;
        var s = r * 8 + f;
        if (Math.abs(b.squares[s]) === KING) kingSq = s;
      }
    }
    if (kingSq >= 0 && !out.some(function (a) { return a.piece === KING; })) {
      out.push({ piece: KING, color: aSide, from: kingSq, to: piece.square });
    }
    return out;
  }

  function attackersOf(pos, piece, transitive) {
    if (transitive === undefined) transitive = true;
    var list = directAttacks(pos, piece);
    if (!transitive) return list;
    var frontier = list.map(function (a) { return { pos: pos, square: a.from, type: a.piece }; });
    while (frontier.length > 0) {
      var t = frontier.pop();
      if (t.type === KING) continue;      // король не бывает в начале батареи
      var oldA = directAttacks(t.pos, piece);
      var nb = removeAt(t.pos, t.square);
      var newA = directAttacks(nb, piece);
      var revealed = symDiff(oldA.filter(function (a) { return a.from !== t.square; }), newA);
      revealed.forEach(function (a) {
        list.push(a);
        frontier.push({ pos: nb, square: a.from, type: a.piece });
      });
    }
    return list;
  }

  function defendersOf(pos, piece, transitive) {
    if (transitive === undefined) transitive = true;
    var direct = attackersOf(pos, piece, false);
    var best = null;
    direct.forEach(function (a) {
      var cb = withTurn(pos, -piece.color);
      var m = findLegal(cb, a.from, a.to, a.promotion);
      if (!m) return;
      var after = C().makeMove(cb, m);
      var recap = attackersOf(after, { type: a.piece, color: a.color, square: a.to }, transitive);
      if (!best || recap.length < best.length) best = recap;   // minBy: первый минимум
    });
    if (!best) {
      // защитников нет: смотрим, кто атаковал бы фигуру другого цвета
      var flipped = { type: piece.type, color: -piece.color, square: piece.square };
      return attackersOf(putAt(pos, piece.type, -piece.color, piece.square), flipped, transitive);
    }
    return best;
  }

  // ---------- безопасность фигуры (pieceSafety.ts) ----------
  function asPiece(move) { return { type: move.piece, color: move.color, square: move.from }; }

  function isPieceSafe(pos, piece, played) {
    var direct = attackersOf(pos, piece, false).map(asPiece);
    var attackers = attackersOf(pos, piece, true).map(asPiece);
    var defenders = defendersOf(pos, piece, true).map(asPiece);

    // выгодные «десятичные» жертвы (ладья за две лёгкие) — безопасны
    if (played && played.captured && piece.type === ROOK
        && VALUE[played.captured] === VALUE[KNIGHT]
        && attackers.length === 1 && defenders.length > 0
        && VALUE[attackers[0].type] === VALUE[KNIGHT]) return true;

    if (direct.some(function (a) { return VALUE[a.type] < VALUE[piece.type]; })) return false;
    if (attackers.length <= defenders.length) return true;

    var lowest = null;
    direct.forEach(function (a) { if (!lowest || VALUE[a.type] < VALUE[lowest.type]) lowest = a; });
    if (!lowest) return true;
    if (VALUE[piece.type] < VALUE[lowest.type]
        && defenders.some(function (d) { return VALUE[d.type] < VALUE[lowest.type]; })) return true;
    if (defenders.some(function (d) { return d.type === PAWN; })) return true;
    return false;
  }

  function unsafePieces(pos, colour, played) {
    var capVal = played && played.captured ? VALUE[played.captured] : 0;
    return piecesOf(pos).filter(function (p) {
      return p.color === colour && p.type !== PAWN && p.type !== KING
        && VALUE[p.type] > capVal && !isPieceSafe(pos, p, played);
    });
  }

  // ---------- угрозы (dangerLevels.ts) ----------
  function relativeAttacks(pos, threatened, colour, played) {
    var out = [];
    unsafePieces(pos, colour, played).forEach(function (u) {
      if (u.square !== threatened.square && VALUE[u.type] >= VALUE[threatened.type]) {
        out.push.apply(out, attackersOf(pos, u, false));
      }
    });
    return out;
  }

  function moveCreatesGreaterThreat(pos, threatened, acting) {
    var ab = clone(pos);
    var prev = relativeAttacks(ab, threatened, acting.color);
    var m = findLegal(ab, acting.from, acting.to, acting.promotion);
    if (!m) return false;
    var baked = viewMove(ab, m);
    var after = C().makeMove(ab, m);
    var rel = relativeAttacks(after, threatened, acting.color, baked);
    var fresh = rel.filter(function (x) {
      return !prev.some(function (y) { return moveKey(y) === moveKey(x); });
    });
    if (fresh.length > 0) return true;
    return VALUE[threatened.type] < VALUE[QUEEN] && hasMateMove(after);
  }

  function moveLeavesGreaterThreat(pos, threatened, acting) {
    var ab = clone(pos);
    var m = findLegal(ab, acting.from, acting.to, acting.promotion);
    if (!m) return false;
    var after = C().makeMove(ab, m);
    if (relativeAttacks(after, threatened, acting.color).length > 0) return true;
    return VALUE[threatened.type] < VALUE[QUEEN] && hasMateMove(after);
  }

  function hasDangerLevels(pos, threatened, actingMoves, strategy) {
    var fn = strategy === 'creates' ? moveCreatesGreaterThreat : moveLeavesGreaterThreat;
    return actingMoves.every(function (a) { return fn(pos, threatened, a); });
  }

  // ---------- запертая фигура (pieceTrapped.ts) ----------
  function isPieceTrapped(pos, piece, dangerLevels) {
    if (dangerLevels === undefined) dangerLevels = true;
    var cal = withTurn(pos, piece.color);
    var standing = isPieceSafe(cal, piece);
    var moves = legal(cal).filter(function (m) { return m.from === piece.square; });
    var allUnsafe = moves.every(function (m) {
      var view = viewMove(cal, m);
      if (view.captured === KING) return false;
      var raw = rawMove(cal, m);
      if (dangerLevels && moveCreatesGreaterThreat(cal, piece, raw)) return true;
      var esc = C().makeMove(cal, m);
      var safe = isPieceSafe(esc, { type: piece.type, color: piece.color, square: m.to }, view);
      return !safe;
    });
    return !standing && allUnsafe;
  }

  // ---------- ожидаемые очки (expectedPoints.ts) ----------
  function expectedPoints(ev, moveColour) {
    if (ev.type === 'mate') {
      if (ev.value === 0) return moveColour === WHITE ? 1 : 0;
      return ev.value > 0 ? 1 : 0;
    }
    return 1 / (1 + Math.exp(-GRADIENT * ev.value));
  }
  function pointLoss(prev, cur, moveColour) {
    var p = expectedPoints(prev, -moveColour);
    var c = expectedPoints(cur, moveColour);
    return Math.max(0, (p - c) * (moveColour === WHITE ? 1 : -1));
  }
  function subjectiveEval(ev, colour) {
    return { type: ev.type, value: ev.value * (colour === WHITE ? 1 : -1) };
  }
  function subjectiveEP(ev, colour, moveColour) {
    var p = expectedPoints(ev, moveColour);
    return colour === WHITE ? p : 1 - p;
  }

  // ---------- точность (kibitz: accuracy.ts) ----------
  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }
  function moveAccuracy(prev, cur, moveColour) {
    var loss = pointLoss(prev, cur, moveColour);
    return clamp(103.1668 * Math.exp(-4.354 * loss) - 3.1669, 0, 100);
  }
  // итог партии: среднее арифметическое и гармоническое (с полом 1%)
  function harmonicMean(values) {
    var sum = 0;
    for (var i = 0; i < values.length; i++) sum += 1 / Math.max(values[i], 1);
    return values.length / sum;
  }
  function moveAccuracyLoss(loss) {
    return clamp(103.1668 * Math.exp(-4.354 * loss) - 3.1669, 0, 100);
  }
  function gameAccuracy(values) {
    if (!values.length) return null;
    var mean = values.reduce(function (a, b) { return a + b; }, 0) / values.length;
    return clamp((mean + harmonicMean(values)) / 2, 0, 100);
  }

  // ---------- по потере очков (kibitz: pointLoss.ts) ----------
  function classifyPointLoss(loss) {
    if (loss < 0.01) return CL.BEST;
    if (loss < 0.035) return CL.EXCELLENT;
    if (loss < 0.07) return CL.OKAY;
    if (loss < 0.11) return CL.INACCURACY;
    if (loss < 0.2) return CL.MISTAKE;
    return CL.BLUNDER;
  }
  // currentEval — оценка после хода (можно подменить оценкой сыгранной линии)
  function pointLossClassify(prev, cur, currentEval) {
    var ev = currentEval || cur.evaluation;
    var mover = cur.moveColor;
    var mult = mover === WHITE ? 1 : -1;
    var prevSubj = prev.evaluation.value * mult;
    var subj = ev.value * mult;

    if (prev.evaluation.type === 'mate' && ev.type === 'mate') {
      if (prevSubj > 0 && subj < 0) return subj < -3 ? CL.MISTAKE : CL.BLUNDER;
      if (prevSubj < 0 && subj > 0) return CL.BEST;     // соперник дал ход назад
      var mateLoss = (ev.value - prev.evaluation.value) * mult;
      if (mateLoss < 0 || (mateLoss === 0 && subj < 0)) return CL.BEST;
      if (mateLoss < 2) return CL.EXCELLENT;
      if (mateLoss < 7) return CL.OKAY;
      return CL.INACCURACY;
    }
    if (prev.evaluation.type === 'mate' && ev.type === 'centipawn') {
      if (prevSubj < 0) return CL.BEST;                 // выбрались из мата
      if (subj >= 800) return CL.EXCELLENT;
      if (subj >= 400) return CL.OKAY;
      if (subj >= 200) return CL.INACCURACY;
      if (subj >= 0) return CL.MISTAKE;
      return CL.BLUNDER;
    }
    if (prev.evaluation.type === 'centipawn' && ev.type === 'mate') {
      if (subj > 0) return CL.BEST;
      if (prevSubj <= -700) return subj >= -3 ? CL.MISTAKE : CL.INACCURACY;
      if (subj >= -2) return CL.BLUNDER;
      if (subj >= -5) return CL.MISTAKE;
      return CL.INACCURACY;
    }
    return classifyPointLoss(pointLoss(prev.evaluation, ev, mover));
  }

  // ---------- критическая позиция (criticalMove.ts) ----------
  function isCriticalCandidate(prev, cur) {
    var s = prev.secondSubjectiveEvaluation;
    if (s) {
      if (s.type === 'centipawn' && s.value >= 700) return false;
    } else if (cur.evaluation.type === 'centipawn' && cur.subjectiveEvaluation.value >= 700) {
      return false;
    }
    if (cur.subjectiveEvaluation.value < 0) return false;
    if (cur.playedMove.promotion === QUEEN) return false;
    if (inCheck(prev.board)) return false;
    return true;
  }

  // ---------- критический ход («замечательный») (critical.ts) ----------
  function considerCritical(prev, cur) {
    if (!isCriticalCandidate(prev, cur)) return false;
    if (cur.subjectiveEvaluation.type === 'mate' && cur.subjectiveEvaluation.value > 0) return false;
    if (cur.playedMove.captured) {
      var safe = isPieceSafe(prev.board, {
        type: cur.playedMove.captured,
        color: -cur.moveColor,
        square: captureSq(prev.board, cur.playedMove.engine)
      });
      if (!safe) return false;
    }
    if (!prev.secondEvaluation) return false;
    return pointLoss(prev.evaluation, prev.secondEvaluation, cur.moveColor) >= 0.1;
  }

  // ---------- бриллиант (brilliant.ts) ----------
  function considerBrilliant(prev, cur) {
    if (!isCriticalCandidate(prev, cur)) return false;
    if (cur.playedMove.promotion) return false;
    var mover = cur.moveColor;
    var prevUnsafe = unsafePieces(prev.board, mover);
    var unsafe = unsafePieces(cur.board, mover, cur.playedMove);

    // спасение фигуры (меньше висящих) — не бриллиант
    if (!inCheck(cur.board) && unsafe.length < prevUnsafe.length) return false;

    var protectedByThreat = unsafe.every(function (u) {
      return hasDangerLevels(cur.board, u, attackersOf(cur.board, u, false), 'leaves');
    });
    if (protectedByThreat) return false;

    var prevTrapped = prevUnsafe.filter(function (u) { return isPieceTrapped(prev.board, u); });
    var trapped = unsafe.filter(function (u) { return isPieceTrapped(cur.board, u); });
    var movedTrapped = prevTrapped.some(function (t) { return t.square === cur.playedMove.from; });

    if (trapped.length === unsafe.length || movedTrapped || trapped.length < prevTrapped.length) return false;
    return unsafe.length > 0;
  }

  // ---------- промах (kibitz: miss.ts) ----------
  // соперник дал заметный подарок, позиция была выигрышной, и мы его не использовали
  function considerMiss(prev, cur, curEval, classification, oppPrevEval) {
    if (!oppPrevEval) return false;
    if (classification !== CL.INACCURACY && classification !== CL.MISTAKE && classification !== CL.BLUNDER) return false;
    var colour = cur.moveColor, opp = -colour;
    var beforeOppMove = subjectiveEP(oppPrevEval, colour, colour);
    var opportunity = subjectiveEP(prev.evaluation, colour, opp);
    var result = subjectiveEP(curEval, colour, colour);
    var gift = opportunity - beforeOppMove;
    if (gift < 0.1) return false;
    if (opportunity < 0.65) return false;
    if (opportunity - result < gift / 2) return false;
    return result >= 0.4;
  }

  // оценка сыгранного хода из того же мультипв-расчёта (kibitz: getPlayedLineEvaluation)
  // lines — линии в позиции до хода по порядку: [{uci, evaluation}, ...]
  function playedLineEvaluation(lines, playedUci) {
    if (!lines) return undefined;
    for (var index = 1; index < lines.length && index < 5; index++) {
      var line = lines[index];
      if (!line) return undefined;
      if (line.uci !== playedUci) continue;
      return line.evaluation;
    }
    return undefined;
  }

  /*
   * Главная функция разметки. Порядок: форсированный → теория → мат → промах (наш) →
   * по потере очков → замечательный → бриллиант (как в WintrChess classify.ts).
   */
  function classifyMove(input) {
    var before = input.before, after = input.after, m = input.move;
    var mover = before.turn;
    var played = viewMove(before, m);
    var topMovePlayed = input.topUci === input.playedUci;

    if (legal(before).length <= 1) return CL.FORCED;
    if (input.theory) return CL.THEORY;
    if (isCheckmate(after)) return CL.BEST;

    var prev = {
      board: before,
      evaluation: input.evalBefore,
      secondEvaluation: input.secondEval,
      secondSubjectiveEvaluation: input.secondEval ? subjectiveEval(input.secondEval, mover) : undefined
    };
    var cur = {
      board: after,
      playedMove: played,
      moveColor: mover,
      evaluation: input.evalAfter,
      subjectiveEvaluation: subjectiveEval(input.evalAfter, mover)
    };

    // оценка сыгранного хода: из того же расчёта, что и лучший ход, если она есть
    var lineEval = playedLineEvaluation(input.lines, input.playedUci);
    var curEval = (lineEval && lineEval.type === 'centipawn' && input.evalAfter.type === 'centipawn'
      && input.evalBefore.type === 'centipawn') ? lineEval : input.evalAfter;
    cur.subjectiveEvaluation = subjectiveEval(curEval, mover);

    var cls = topMovePlayed ? CL.BEST : pointLossClassify(prev, cur, curEval);

    if (considerMiss(prev, cur, curEval, cls, input.opponentPrevEval)) return CL.MISS;
    if (topMovePlayed && considerCritical(prev, cur)) cls = CL.CRITICAL;
    if (CLASS_VALUE[cls] >= CLASS_VALUE[CL.BEST] && considerBrilliant(prev, cur)) cls = CL.BRILLIANT;
    return cls;
  }

  root.Reporter = {
    CL: CL,
    classify: classifyMove,
    expectedPoints: expectedPoints,
    pointLoss: pointLoss,
    moveAccuracy: moveAccuracy,
    moveAccuracyLoss: moveAccuracyLoss,
    gameAccuracy: gameAccuracy,
    pointLossClassify: pointLossClassify,
    classifyPointLoss: classifyPointLoss,
    isPieceSafe: isPieceSafe,
    unsafePieces: unsafePieces,
    attackersOf: attackersOf,
    defendersOf: defendersOf,
    isPieceTrapped: isPieceTrapped,
    hasDangerLevels: hasDangerLevels
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = root.Reporter;
})(typeof globalThis !== 'undefined' ? globalThis : this);
