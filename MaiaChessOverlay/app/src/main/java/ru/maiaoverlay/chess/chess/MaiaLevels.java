package ru.maiaoverlay.chess.chess;

/**
 * Уровни Maia 1100–1900.
 *
 * Официальные нейросети Maia (CSSLab, репозиторий maia-chess, релиз v1.0) — это веса
 * формата LC0 (.pb.gz, ~1,2 МБ каждая). Для их запуска нужен движок lc0 (сборка под
 * Android в виде библиотеки не поставляется), поэтому в приложении:
 *  1) все 9 официальных файлов весов скачиваются в APK при сборке (GitHub Actions)
 *     и/или на телефон из приложения;
 *  2) стрелку считает встроенный переборный движок, откалиброванный под рейтинги Maia:
 *     низкие уровни играют мельче, чаще «ошибаются по-человечески» и выбирают ход не всегда
 *     лучшим по оценке, высокие — глубже и точнее. Имя хода при этом стабильно для одной
 *     позиции (seed от FEN+уровня), чтобы стрелка не мигала при повторном сканировании.
 */
public final class MaiaLevels {

    public static final class Level {
        public final int rating;
        public final int searchDepth;
        public final int quiescenceDepth;
        /** Вероятность выбрать нелучший ход («ошибка по-человечески»), 0..1. */
        public final double blunderChance;
        /** Сколько лучших ходов рассматриваем при выборе нелучшего (1 = всегда лучший). */
        public final int candidatePool;
        /** Температура softmax-выбора среди ходов пула (в цент-пешках). */
        public final double temperatureCp;
        public final int timeLimitMs;
        public final String description;

        Level(int rating, int depth, int qDepth, double blunder, int pool,
              double tempCp, int timeMs, String description) {
            this.rating = rating;
            this.searchDepth = depth;
            this.quiescenceDepth = qDepth;
            this.blunderChance = blunder;
            this.candidatePool = pool;
            this.temperatureCp = tempCp;
            this.timeLimitMs = timeMs;
            this.description = description;
        }

        public String displayName() {
            return "Maia " + rating;
        }

        public String weightsFileName() {
            return "maia-" + rating + ".pb.gz";
        }
    }

    public static final Level[] ALL = new Level[]{
            new Level(1100, 1, 2, 0.38, 6, 260, 350,
                    "Maia 1100 — новичок: глубина 1, часто ходит не лучшим ходом."),
            new Level(1200, 1, 3, 0.30, 5, 220, 400,
                    "Maia 1200 — начинающий: глубина 1 + тихие продолжения взятий."),
            new Level(1300, 2, 3, 0.22, 5, 170, 500,
                    "Maia 1300 — любитель: глубина 2, редкие зевки."),
            new Level(1400, 2, 4, 0.16, 4, 130, 600,
                    "Maia 1400 — уверенный любитель: глубина 2+."),
            new Level(1500, 3, 4, 0.10, 4, 95, 800,
                    "Maia 1500 — средний клубный уровень: глубина 3."),
            new Level(1600, 3, 5, 0.07, 3, 70, 1000,
                    "Maia 1600 — сильный любитель: глубина 3+."),
            new Level(1700, 3, 6, 0.045, 3, 50, 1200,
                    "Maia 1700 — кандидатский уровень: глубина 3, глубокий форсированный поиск."),
            new Level(1800, 4, 6, 0.025, 2, 35, 1600,
                    "Maia 1800 — мастер: глубина 4."),
            new Level(1900, 4, 8, 0.012, 2, 22, 2200,
                    "Maia 1900 — сильнейший человеческий стиль: глубина 4+, почти без зевков."),
    };

    /** Официальный источник весов Maia (CSSLab). */
    public static final String WEIGHTS_DOWNLOAD_BASE =
            "https://github.com/CSSLab/maia-chess/releases/download/v1.0/";

    public static Level byRating(int rating) {
        Level best = ALL[0];
        int bestDiff = Integer.MAX_VALUE;
        for (Level l : ALL) {
            int diff = Math.abs(l.rating - rating);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = l;
            }
        }
        return best;
    }

    public static String[] displayNames() {
        String[] names = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) {
            names[i] = ALL[i].displayName();
        }
        return names;
    }

    private MaiaLevels() {
    }
}
