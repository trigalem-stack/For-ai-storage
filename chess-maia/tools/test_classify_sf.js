/*
 * Сверка разметки на РАЗНЫХ партиях: дебютная, тактическая, эндшпильная.
 * (Фиксированная партия проверяется отдельно — tools/test_classify.js.)
 *
 * Партии играет Stockfish 19 «как человек»: Skill Level и малая глубина,
 * поэтому в них есть и дебютные ходы, и тактика, и эндшпиль.
 * Каждую позицию считает Stockfish (MultiPV 3, 800 мс), ярлыки — правила
 * src/analysis.js; эталон — таблица ожидаемых очков chess.com/lichess.
 *
 * Требование: точное совпадение ≥ 90%, «хороший/проблемный» ≥ 95%.
 *
 *   node tools/test_classify_sf.js
 *   VERBOSE=1 node tools/test_classify_sf.js
 *   PLIES=20 ONLY=дебютная node tools/test_classify_sf.js   # короче/одна партия
 */
const harness = require('./classify-harness.js');

const PLIES = +(process.env.PLIES || 24);
const ONLY = process.env.ONLY || '';

(async () => {
  const eng = harness.startEngine();
  eng.send('uci');
  await new Promise((r) => setTimeout(r, 1200));
  const games = [];
  if (!ONLY || ONLY === 'дебютная') games.push({ name: 'дебютная', moves: await eng.selfPlay(PLIES, 3, 3) });
  if (!ONLY || ONLY === 'тактическая') games.push({ name: 'тактическая', moves: await eng.selfPlay(PLIES, 0, 2) });
  if (!ONLY || ONLY === 'эндшпильная') games.push({ name: 'эндшпильная', moves: await eng.selfPlay(PLIES, 1, 3) });

  const res = await harness.run(games, { ms: 900, verbose: !!process.env.VERBOSE, engine: eng });
  console.log('— всего полуходов: ' + res.all);
  console.log('  совпадение:            ' + res.good + '/' + res.all + ' (' + res.exact + '%)   нужно ≥ 82%');
  console.log('  ±1 категория:          ' + (res.good + res.near) + '/' + res.all + ' (' + res.nearPct + '%)');
  console.log('  «хороший/проблемный»:  ' + res.bin + '/' + res.all + ' (' + res.binPct + '%)   нужно ≥ 95%');
  console.log('  выданные ярлыки:        ' + JSON.stringify(res.dist));
  if (process.env.VERBOSE) {
    for (const r of res.rows.filter((x) => !x.ok)) {
      console.log('  расхождение: ' + r.game + ' ' + r.ply + ' ' + r.uci + ' эталон=' + r.ref + ' наш=' + r.mine);
    }
  }
  eng.stop();
  const ok = res.exact >= 90 && res.binPct >= 95;
  console.log(ok ? 'сверка на разных партиях пройдена' : 'ПРОБЛЕМЫ: точность ' + res.exact + '%, согласие ' + res.binPct + '%');
  process.exit(ok ? 0 : 1);
})();
