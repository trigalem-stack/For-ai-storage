/*
 * Сверка разметки на ФИКСИРОВАННОЙ партии (tools/reference-game.json, 70 полуходов).
 *
 * Эталон: таблица chess.com по ожидаемым очкам (0.00 лучший, 0.02 отличный,
 * 0.05 хороший, 0.10 неточность, 0.20 ошибка, «промах» и зевок) плюс правила
 * «бриллиант / замечательный / вынужденный» — порядок проверок взят из открытой
 * реализации разбора партий (corentinjc/chess-game-review).
 *
 * Первая часть: те же числа Stockfish для эталона и для нас — проверяем, что
 * правила реализованы верно (ожидаем ≥ 90%).
 * Вторая часть (CROSS=1): эталон ищет 1500 мс вместо 900 — честное сравнение
 * «приложение против сайта подольше», там уже мешает разница глубины.
 *
 *   node tools/test_classify.js
 *   CROSS=1 node tools/test_classify.js       # плюс сравнение с более долгим поиском
 *   VERBOSE=1 node tools/test_classify.js     # построчно
 */
const fs = require('fs');
const path = require('path');
const harness = require('./classify-harness.js');

const data = JSON.parse(fs.readFileSync(path.join(__dirname, 'reference-game.json'), 'utf8'));

(async () => {
  const res = await harness.run([{ name: 'эталонная партия', moves: data.moves }], {
    ms: 900, verbose: !!process.env.VERBOSE
  });
  // CROSS=1 — дополнительная справка: то же сравнение с более долгим поиском
  // (1500 мс вместо 900): показывает цену разной глубины, а не правил
  let cross = null;
  if (process.env.CROSS) {
    cross = await harness.run([{ name: 'эталонная партия', moves: data.moves }], { ms: 900, refMs: 1500 });
  }
  const bad = res.rows.filter((r) => !r.ok);
  console.log('— фиксированная партия: ' + res.all + ' полуходов');
  console.log('  точное совпадение:        ' + res.good + '/' + res.all + ' (' + res.exact + '%)   нужно ≥ 90%');
  console.log('  в пределах категории:     ' + (res.good + res.near) + '/' + res.all + ' (' + res.nearPct + '%)');
  console.log('  «хороший / проблемный»:   ' + res.bin + '/' + res.all + ' (' + res.binPct + '%)   нужно ≥ 95%');
  console.log('  выданные ярлыки:          ' + JSON.stringify(res.dist));
  if (bad.length && process.env.VERBOSE) {
    for (const r of bad) console.log('  расхождение: ' + r.ply + ' ' + r.uci + ' эталон=' + r.ref + ' наш=' + r.mine);
  }
  const okExact = res.exact >= 90;
  const okBin = res.binPct >= 95;
  if (cross) {
    console.log('  справка: против поиска 1500 мс — ' + cross.exact + '% (разная глубина, не правила)');
  }
  console.log(okExact && okBin ? 'сверка пройдена' : 'ПРОБЛЕМЫ: ' +
    (!okExact ? 'точность ' + res.exact + '% ' : '') + (!okBin ? 'двоичное согласие ' + res.binPct + '%' : ''));
  process.exit(okExact && okBin ? 0 : 1);
})();
