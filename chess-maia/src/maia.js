/*
 * Maia 1900 (CSSLab, GPL-3.0) — прямой инференс сети Lc0 64x6-SE на чистом JS.
 * Без ONNX, без WebAssembly, без сетевых запросов: 880 тыс. весов int16 (~2,3 МБ base64).
 *
 * Вход: 112 плоскостей CLASSICAL_112 (как в lc0 0.32.1), история до 8 позиций.
 * Выход: вероятности 1858 ходов политики (с температурой 1.359) + WDL.
 */
(function (root) {
  'use strict';

  var MODEL = root.MAIA1900;
  var PLANES = 112, POL = 1858, TEMP = 1.359;

  // ---------- base64 -> typed array ----------
  function b64bytes(str) {
    var i, out, o, buf, bits, c, v;
    if (typeof atob === 'function') {
      var bin = atob(str);
      out = new Uint8Array(bin.length);
      for (i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
      return out;
    }
    // свой декодер base64: работает и там, где atob недоступен (старые WebView, тесты)
    out = new Uint8Array((str.length * 3) >> 2);
    o = 0; buf = 0; bits = 0;
    for (i = 0; i < str.length; i++) {
      c = str.charCodeAt(i);
      if (c === 61) break;                       // '='
      if (c >= 65 && c <= 90) v = c - 65;        // A-Z
      else if (c >= 97 && c <= 122) v = c - 71;  // a-z
      else if (c >= 48 && c <= 57) v = c + 4;    // 0-9
      else if (c === 43) v = 62;                 // +
      else if (c === 47) v = 63;                 // /
      else continue;                             // переводы строк и мусор
      buf = (buf << 6) | v;
      bits += 6;
      if (bits >= 8) { bits -= 8; out[o++] = (buf >> bits) & 0xff; }
    }
    if (o === out.length) return out;
    var exact = new Uint8Array(o);
    exact.set(out.subarray(0, o));
    return exact;
  }
  function b64i16(str) { return new Int16Array(b64bytes(str).buffer); }
  function b64f32(str) {
    var b = b64bytes(str);
    return new Float32Array(b.buffer, 0, b.length / 4);
  }

  var W = null, policyIndex = null, B = null;

  function init() {
    if (W) return;
    if (!MODEL) throw new Error('нет весов Maia (model.js)');
    W = {};
    for (var i = 0; i < MODEL.layers.length; i++) {
      var L = MODEL.layers[i];
      var q = b64i16(L.q), sc = b64f32(L.s);
      var wf = new Float32Array(q.length);
      var per = q.length / sc.length, o, j;
      for (o = 0; o < sc.length; o++) {
        var s0 = sc[o], base = o * per;
        for (j = 0; j < per; j++) wf[base + j] = q[base + j] * s0;
      }
      W[L.name] = { w: wf, b: b64f32(L.b), oc: L.oc, ic: L.ic, nout: L.nout };
    }
    policyIndex = new Map();
    for (var p = 0; p < MODEL.policyMoves.length; p++) policyIndex.set(MODEL.policyMoves[p], p);
    B = {
      xp: new Float32Array(PLANES * 100),   // плоскости + рамка нулей
      ap: new Float32Array(64 * 100),
      bp: new Float32Array(64 * 100),
      a: new Float32Array(64 * 64),
      b: new Float32Array(64 * 64),
      c: new Float32Array(80 * 64),
      se: new Float32Array(64),
      seH: new Float32Array(128),
      seO: new Float32Array(128),
      val: new Float32Array(32 * 64),
      fc: new Float32Array(128),
      wdl: new Float32Array(3)
    };
  }

  // растянуть каналы 8x8 в поле 10x10 с нулевой рамкой
  function pad(src, dst, chans) {
    dst.fill(0);
    for (var c = 0; c < chans; c++) {
      var s = c * 64, d = c * 100 + 11;
      for (var r = 0; r < 8; r++) {
        dst[d] = src[s]; dst[d + 1] = src[s + 1]; dst[d + 2] = src[s + 2]; dst[d + 3] = src[s + 3];
        dst[d + 4] = src[s + 4]; dst[d + 5] = src[s + 5]; dst[d + 6] = src[s + 6]; dst[d + 7] = src[s + 7];
        s += 8; d += 10;
      }
    }
  }

  // свёртка 3x3 по подготовленному полю с рамкой
  function conv(px, nin, L, out, traceKey, trace) {
    var w = L.w, bias = L.b, oc = L.oc;
    for (var o = 0; o < oc; o++) {
      var woc = o * nin * 9, bb = bias[o], ob = o * 64;
      for (var r = 0; r < 8; r++) {
        var rowBase = r * 10;
        for (var col = 0; col < 8; col++) {
          var pBase = rowBase + col;
          var acc = bb;
          for (var i = 0; i < nin; i++) {
            var wb = woc + i * 9, pb = i * 100 + pBase;
            acc += w[wb] * px[pb] + w[wb + 1] * px[pb + 1] + w[wb + 2] * px[pb + 2] +
              w[wb + 3] * px[pb + 10] + w[wb + 4] * px[pb + 11] + w[wb + 5] * px[pb + 12] +
              w[wb + 6] * px[pb + 20] + w[wb + 7] * px[pb + 21] + w[wb + 8] * px[pb + 22];
          }
          out[ob + r * 8 + col] = acc;
        }
      }
    }
    if (trace) trace[traceKey] = out.slice(0, oc * 64);
  }

  function relu(a, n) {
    for (var i = 0; i < n; i++) if (a[i] < 0) a[i] = 0;
  }

  function fc(input, nIn, L, out) {
    var w = L.w, b = L.b;
    for (var o = 0; o < L.nout; o++) {
      var off = o * nIn, acc = 0;
      for (var i = 0; i < nIn; i++) acc += w[off + i] * input[i];
      out[o] = acc + b[o];
    }
  }

  // ---------- кодирование позиции (CLASSICAL_112) ----------
  var ROLE_OFF = { p: 0, n: 1, b: 2, r: 3, q: 4, k: 5 };

  function parsePlacement(fen) {
    var sq = new Int8Array(64);           // 0 пусто, 1..6 = P..K, минус = чёрные
    var rows = fen.split(/\s+/)[0].split('/');
    for (var r = 0; r < 8; r++) {
      var f = 0, row = rows[7 - r];
      for (var i = 0; i < row.length; i++) {
        var ch = row[i];
        if (ch >= '1' && ch <= '8') { f += Number(ch); continue; }
        var role = ROLE_OFF[ch.toLowerCase()] + 1;
        sq[f + r * 8] = ch === ch.toUpperCase() ? role : -role;
        f++;
      }
    }
    return sq;
  }

  function isStart(fen) {
    var p = fen.split(/\s+/);
    return p[0] === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR' && p[1] === 'w' &&
      p[2] === 'KQkq' && p[3] === '-' && Number(p[4]) === 0 && Number(p[5]) === 1;
  }

  // позиция до двойного хода пешки (так же, как lc0 дозаполняет историю по FEN)
  function beforeEp(fen) {
    var p = fen.split(/\s+/);
    if (p[3] === '-') return fen;
    var epFile = p[3].charCodeAt(0) - 97, epRank = Number(p[3][1]) - 1;
    var movedWhite = p[1] === 'b';
    var pawnRank = movedWhite ? epRank + 1 : epRank - 1;
    var prevRank = movedWhite ? pawnRank - 2 : pawnRank + 2;
    var cur = epFile + pawnRank * 8, prev = epFile + prevRank * 8;
    if (cur < 0 || cur > 63 || prev < 0 || prev > 63) return fen;
    var sq = parsePlacement(fen);
    if (sq[cur] !== (movedWhite ? 1 : -1)) return fen;
    sq[cur] = 0;
    sq[prev] = movedWhite ? 1 : -1;
    var out = '';
    for (var rr = 7; rr >= 0; rr--) {
      var empty = 0;
      for (var ff = 0; ff < 8; ff++) {
        var pc = sq[ff + rr * 8];
        if (!pc) { empty++; continue; }
        if (empty) { out += empty; empty = 0; }
        var name = ['p', 'n', 'b', 'r', 'q', 'k'][Math.abs(pc) - 1];
        out += pc > 0 ? name.toUpperCase() : name;
      }
      if (empty) out += empty;
      if (rr) out += '/';
    }
    return out + ' ' + p[1] + ' ' + p[2] + ' - ' + p[4] + ' ' + p[5];
  }

  function repKey(fen) {
    if (root.Chess && root.Chess.repetitionKey) {
      try { return root.Chess.repetitionKey(root.Chess.parseFen(fen)); } catch (e) { /* ignore */ }
    }
    return fen.split(/\s+/).slice(0, 4).join(' ');
  }

  /*
   * history — FEN по хронологии, последний = текущая позиция (не больше 8).
   * Возвращает Float32Array(112*64) в раскладке lc0 (плоскость * 64 + поле, a1 = 0).
   */
  function encode(history) {
    var n = Math.min(history.length, 8);
    var boards = [], keys = [], i, s;
    for (i = 0; i < n; i++) {
      var f = history[history.length - 1 - i];
      boards.push(parsePlacement(f));
      keys.push(repKey(f));
    }
    var cur = history[history.length - 1].split(/\s+/);
    var turnWhite = cur[1] === 'w';
    var oldestFen = history[Math.max(0, history.length - 8)];
    if (boards.length < 8 && !isStart(oldestFen)) {
      var padBoard = parsePlacement(beforeEp(oldestFen));
      while (boards.length < 8) { boards.push(padBoard); keys.push(null); }
    }
    var x = B.xp, out = new Float32Array(PLANES * 64);
    for (var slot = 0; slot < boards.length && slot < 8; slot++) {
      var b = boards[slot], base = slot * 13;
      var repeated = false;
      if (keys[slot] !== null) {
        for (var j = slot + 1; j < keys.length; j++) if (keys[j] === keys[slot]) { repeated = true; break; }
      }
      for (s = 0; s < 64; s++) {
        var pc = b[s];
        if (!pc) continue;
        var role = Math.abs(pc) - 1;
        var mine = (pc > 0) === turnWhite;
        var plane = base + (mine ? 0 : 6) + role;
        var target = turnWhite ? s : ((7 - (s >> 3)) * 8 + (s & 7));
        out[plane * 64 + target] = 1;
      }
      if (repeated) for (s = 0; s < 64; s++) out[(base + 12) * 64 + s] = 1;
    }
    var A = 104;
    var cast = cur[2] === '-' ? '' : cur[2];
    var usQ = turnWhite ? 'Q' : 'q', usK = turnWhite ? 'K' : 'k';
    var themQ = turnWhite ? 'q' : 'Q', themK = turnWhite ? 'k' : 'K';
    function fillPlane(idx, value) { for (var k = 0; k < 64; k++) out[idx * 64 + k] = value; }
    if (cast.indexOf(usQ) >= 0) fillPlane(A + 0, 1);
    if (cast.indexOf(usK) >= 0) fillPlane(A + 1, 1);
    if (cast.indexOf(themQ) >= 0) fillPlane(A + 2, 1);
    if (cast.indexOf(themK) >= 0) fillPlane(A + 3, 1);
    if (!turnWhite) fillPlane(A + 4, 1);
    fillPlane(A + 5, Number(cur[4]) || 0);
    fillPlane(A + 7, 1);
    void x;
    return out;
  }

  // индекс хода в политике lc0: рокировка = «король берёт ладью», превращение буквой
  var FILES = 'abcdefgh', PROMO_CH = ['', 'p', 'n', 'b', 'r', 'q', 'k'];
  function sqName(sq) { return FILES[sq & 7] + ((sq >> 3) + 1); }

  function policyIndexOf(move, black) {
    var from = move.from, to = move.to;
    if (move.castle === 1) to = from + 3;
    else if (move.castle === 2) to = from - 4;
    var key = sqName(from) + sqName(to) + (move.promo && move.promo !== 2 ? PROMO_CH[move.promo] : '');
    if (black) key = key[0] + (9 - Number(key[1])) + key[2] + (9 - Number(key[3])) + key.slice(4);
    var idx = policyIndex.get(key);
    return idx === undefined ? -1 : idx;
  }

  function softmax3(x) {
    var m = Math.max(x[0], x[1], x[2]), s = 0, i;
    for (i = 0; i < 3; i++) { x[i] = Math.exp(x[i] - m); s += x[i]; }
    for (i = 0; i < 3; i++) x[i] /= s;
    return x;
  }

  // один прямой проход; planes — Float32Array(112*64) из encode()
  // Нативная сеть (Rust в APK). Если её нет — считаем как раньше, на JS.
  // Плоскости в Maia бинарные, поэтому передаём их строкой '0'/'1'.
  function nativeForward(planes) {
    try {
      var N = root.NativeMaia;
      if (!N || !N.ready || !N.ready()) return null;
      var s = '';
      for (var i = 0; i < planes.length; i++) s += planes[i] > 0.5 ? '1' : '0';
      var res = N.eval(s);
      if (!res) return null;
      var parts = res.split('|');
      var w = parts[0].split(';');
      var logits = new Float32Array(5120);
      for (var q = 0; q < logits.length; q++) logits[q] = -1e9;
      var seg = parts[1] ? parts[1].split(',') : [];
      for (var j = 0; j < seg.length; j++) {
        var kv = seg[j].split(':');
        if (kv.length === 2) logits[+kv[0]] = +kv[1];
      }
      return { logits: logits, wdl: new Float32Array([+w[0], +w[1], +w[2]]), native: true };
    } catch (e) { return null; }
  }

  // Пакетная нативная оценка: несколько позиций за один вызов, внутри 4 потока.
  // Возвращает массив {logits, wdl} или null, если нативной части нет.
  function nativeBatch(planesList) {
    try {
      var N = root.NativeMaia;
      if (!N || !N.evalBatch || !N.ready || !N.ready()) return null;
      var blocks = [];
      for (var b = 0; b < planesList.length; b++) {
        var pl = planesList[b], s = '';
        for (var i = 0; i < pl.length; i++) s += pl[i] > 0.5 ? '1' : '0';
        blocks.push(s);
      }
      var arr = N.evalBatch(blocks.join('\n'));
      if (!arr || !arr.length) return null;
      var out = [];
      for (var a = 0; a < arr.length; a++) {
        var parts = String(arr[a]).split('|');
        var w = parts[0].split(';');
        var logits = new Float32Array(5120);
        for (var q = 0; q < logits.length; q++) logits[q] = -1e9;
        var seg = parts[1] ? parts[1].split(',') : [];
        for (var j = 0; j < seg.length; j++) {
          var kv = seg[j].split(':');
          if (kv.length === 2) logits[+kv[0]] = +kv[1];
        }
        out.push({ logits: logits, wdl: new Float32Array([+w[0], +w[1], +w[2]]), native: true });
      }
      return out;
    } catch (e) { return null; }
  }

  function forward(planes, trace) {
    var nat = nativeForward(planes);
    if (nat) return nat;
    var xp = B.xp, ap = B.ap, bp = B.bp, a = B.a, b = B.b, c = B.c;
    pad(planes, xp, PLANES);
    conv(xp, PLANES, W['inputconv'], a, 'inputconv', trace);
    relu(a, 64 * 64);
    if (trace) trace.inputconv_relu = a.slice(0, 64 * 64);
    pad(a, ap, 64);
    for (var blk = 0; blk < MODEL.blocks; blk++) {
      conv(ap, 64, W['block' + blk + '/conv1'], b, 'b' + blk + '_conv1', trace);
      relu(b, 64 * 64);
      pad(b, bp, 64);
      conv(bp, 64, W['block' + blk + '/conv2'], c, 'b' + blk + '_conv2', trace);
      for (var ch = 0; ch < 64; ch++) {
        var s = 0;
        for (var q = 0; q < 64; q++) s += c[ch * 64 + q];
        B.se[ch] = s / 64;
      }
      fc(B.se, 64, W['block' + blk + '/se1'], B.seH);
      for (var h = 0; h < 8; h++) if (B.seH[h] < 0) B.seH[h] = 0;
      fc(B.seH, 8, W['block' + blk + '/se2'], B.seO);
      for (var cc = 0; cc < 64; cc++) {
        var g = 1 / (1 + Math.exp(-B.seO[cc]));
        var add = B.seO[64 + cc];
        var base = cc * 64;
        for (var sq = 0; sq < 64; sq++) {
          var v = c[base + sq] * g + add + a[base + sq];
          a[base + sq] = v > 0 ? v : 0;
        }
      }
      if (trace) trace['b' + blk + '_out'] = a.slice(0, 64 * 64);
      pad(a, ap, 64);
    }
    conv(ap, 64, W['policy/conv1'], b, 'policy_conv1', trace);
    relu(b, 64 * 64);
    pad(b, bp, 64);
    conv(bp, 64, W['policy/conv2'], c, 'policy', trace);
    conv(ap, 64, W['value/conv'], B.val, 'value_conv', trace);
    relu(B.val, 32 * 64);
    fc(B.val, 2048, W['value/fc1'], B.fc);
    relu(B.fc, 128);
    if (trace) trace.value_fc1 = B.fc.slice(0, 128);
    fc(B.fc, 128, W['value/fc2'], B.wdl);
    if (trace) trace.wdl_logits = B.wdl.slice();
    var res = { logits: c, wdl: new Float32Array(B.wdl) };
    softmax3(res.wdl);
    return res;
  }

  /*
   * Оценка позиции.
   *   history — FEN по хронологии (последний = текущий)
   *   moves   — легальные ходы из Chess.legalMoves
   * Возвращает {wdl:[победа, ничья, поражение] с точки зрения того, кто ходит,
   *             priors:[{move, prior, idx, logit}] по убыванию, best}
   */
  function evaluate(history, moves) {
    init();
    var last = history[history.length - 1].split(/\s+/);
    var black = last[1] === 'b';
    var planes = encode(history);
    var out = forward(planes);
    var flat = out.logits, mapping = MODEL.mapping;
    var list = [], i, idx;
    for (i = 0; i < moves.length; i++) {
      idx = policyIndexOf(moves[i], black);
      if (idx < 0) continue;
      list.push({ move: moves[i], idx: idx, logit: flat[mapping[idx]] });
    }
    if (!list.length) return { wdl: Array.from(out.wdl), priors: [], best: null };
    var max = -Infinity;
    for (i = 0; i < list.length; i++) { list[i].x = list[i].logit / TEMP; if (list[i].x > max) max = list[i].x; }
    var sum = 0;
    for (i = 0; i < list.length; i++) { list[i].prior = Math.exp(list[i].x - max); sum += list[i].prior; }
    for (i = 0; i < list.length; i++) list[i].prior /= sum;
    list.sort(function (a, b) { return b.prior - a.prior; });
    return { wdl: Array.from(out.wdl), priors: list, best: list[0] };
  }

  // ---------- анализ позиции с бюджетом времени (поиск по кандидатам) ----------
  var now = (typeof performance !== 'undefined' && performance.now)
    ? function () { return performance.now(); }
    : function () { return Date.now(); };

  /*
   * Пошаговый анализ: один шаг = один проход сети.
   *   history — FEN по хронологии (последний = текущий), opts: {budgetMs, candidates}
   * job.step() -> true, когда готово; job.result — итог.
   */
  function beginAnalysis(history, opts) {
    init();
    opts = opts || {};
    var budgetMs = opts.budgetMs || 1000;
    var maxCand = opts.candidates || 7;
    var t0 = now();
    var pos = root.Chess.parseFen(history[history.length - 1]);
    var moves = root.Chess.legalMoves(pos);
    var black = pos.turn < 0;
    var st = {
      phase: 0, i: 0, cands: [], priors: [], wdl: null, done: false, result: null, ms: 0
    };

    function finalize() {
      st.done = true;
      var best = null, bestScore = -Infinity;
      for (var k = 0; k < st.cands.length; k++) {
        var c = st.cands[k];
        if (c.ep === undefined) continue;
        var score = c.ep + 0.08 * c.prior;
        if (score > bestScore) { bestScore = score; best = c; }
      }
      var epBest = -1;
      for (var j = 0; j < st.cands.length; j++) if (st.cands[j].ep !== undefined && st.cands[j].ep > epBest) epBest = st.cands[j].ep;
      if (epBest < 0 && st.priors.length) epBest = st.wdl ? st.wdl[0] + st.wdl[1] / 2 : 0.5;
      st.ms = Math.round(now() - t0);
      st.result = {
        wdl: st.wdl,
        ep: st.wdl ? st.wdl[0] + st.wdl[1] / 2 : 0.5,
        epBest: epBest,
        priors: st.priors,
        cands: st.cands,
        best: best,
        ms: st.ms,
        moves: moves.length
      };
    }

    function step() {
      if (st.done) return true;
      var over = now() - t0 > budgetMs;
      if (st.phase === 0) {
        var out = forward(encode(history));
        st.wdl = Array.from(out.wdl);
        var flat = out.logits, mapping = MODEL.mapping, list = [], idx, i;
        for (i = 0; i < moves.length; i++) {
          idx = policyIndexOf(moves[i], black);
          if (idx < 0) continue;
          list.push({ move: moves[i], idx: idx, logit: flat[mapping[idx]] });
        }
        var max = -Infinity;
        for (i = 0; i < list.length; i++) { list[i].x = list[i].logit / TEMP; if (list[i].x > max) max = list[i].x; }
        var sum = 0;
        for (i = 0; i < list.length; i++) { list[i].prior = Math.exp(list[i].x - max); sum += list[i].prior; }
        for (i = 0; i < list.length; i++) { list[i].prior /= sum; delete list[i].x; }
        list.sort(function (a, b) { return b.prior - a.prior; });
        st.priors = list;
        st.cands = list.slice(0, Math.min(maxCand, list.length)).map(function (m) {
          return { move: m.move, uci: root.Chess.moveToUci(m.move), prior: m.prior, idx: m.idx };
        });
        // Все позиции-кандидаты считаем одним нативным вызовом: внутри Rust
        // они делятся на 4 потока, и весь разбор идёт в разы быстрее.
        st.batch = null;
        if (!over && st.cands.length && st.cands.length <= 48) {
          var planesList = [], batchOk = true;
          for (i = 0; i < st.cands.length; i++) {
            try {
              var nn = root.Chess.makeMove(pos, st.cands[i].move);
              var hh = history.length >= 8 ? history.slice(-7) : history.slice();
              hh.push(root.Chess.toFen(nn));
              planesList.push(encode(hh));
            } catch (e) { batchOk = false; break; }
          }
          if (batchOk && planesList.length === st.cands.length) {
            st.batch = nativeBatch(planesList);
          }
        }
        st.phase = 1;
        if (over || !st.cands.length) finalize();
        return st.done;
      }
      if (st.phase === 1) {
        if (st.i >= st.cands.length || over) { finalize(); return true; }
        var c = st.cands[st.i++];
        var ob = st.batch ? st.batch[st.i - 1] : null;
        if (ob && ob.wdl) {
          // Готовый результат из пакетного прохода (4 потока в нативной части).
          c.wdl = Array.from(ob.wdl);
          c.ep = 1 - (ob.wdl[0] + ob.wdl[1] / 2);
        } else {
          var next = root.Chess.makeMove(pos, c.move);
          var hist = history.length >= 8 ? history.slice(-7) : history.slice();
          hist.push(root.Chess.toFen(next));
          var o = forward(encode(hist));
          c.wdl = Array.from(o.wdl);
          c.ep = 1 - (o.wdl[0] + o.wdl[1] / 2);
        }
        if (st.i >= st.cands.length) finalize();
        return st.done;
      }
      finalize();
      return true;
    }

    return {
      step: step,
      isDone: function () { return st.done; },
      get result() { return st.result; },
      // промежуточный снимок: нужен интерфейсу, чтобы показать оценку и значок
      // хода сразу после первого прохода сети, не дожидаясь полного анализа
      get partial() {
        return {
          wdl: st.wdl,
          ep: st.wdl ? st.wdl[0] + st.wdl[1] / 2 : null,
          cands: st.cands,
          priors: st.priors,
          i: st.i,
          total: st.cands.length,
          phase: st.phase,
          moves: moves.length
        };
      }
    };
  }

  function analyzeSync(history, opts) {
    var job = beginAnalysis(history, opts);
    while (!job.step()) { /* шаг за шагом */ }
    return job.result;
  }

  root.Maia = {
    init: init,
    encode: encode,
    forward: forward,
    nativeBatch: nativeBatch,
    evaluate: evaluate,
    beginAnalysis: beginAnalysis,
    analyzeSync: analyzeSync,
    policyIndexOf: policyIndexOf,
    POL: POL,
    TEMP: TEMP,
    isReady: function () { return !!W; }
  };
})(typeof globalThis !== 'undefined' ? globalThis : this);
