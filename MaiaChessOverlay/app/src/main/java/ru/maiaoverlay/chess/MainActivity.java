package ru.maiaoverlay.chess;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.chess.Move;
import ru.maiaoverlay.chess.ui.BoardEditorView;
import ru.maiaoverlay.chess.vision.BoardScanner;
import ru.maiaoverlay.chess.vision.PieceClassifier;

/**
 * Главный экран Maia Overlay: разрешения, запуск плавающего кружка, настройки,
 * веса Maia, ручной редактор позиции и анализ по FEN.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_PROJECTION = 1001;
    private static final int REQUEST_NOTIFICATIONS = 1003;

    private static final int BG = Color.rgb(18, 21, 26);
    private static final int CARD = Color.rgb(28, 33, 41);
    private static final int TEXT = Color.rgb(235, 238, 242);
    private static final int MUTED = Color.rgb(160, 170, 185);
    private static final int ACCENT = Color.rgb(46, 190, 80);
    private static final int ACCENT_DARK = Color.rgb(35, 140, 65);

    private Settings settings;
    private final ExecutorService bg = Executors.newCachedThreadPool();

    private TextView permStatusText;
    private TextView statusText;
    private TextView maiaDescText;
    private TextView lastAnalysisText;
    private TextView weightsText;
    private SeekBar thicknessSeek;
    private TextView thicknessValue;
    private BoardEditorView editor;
    private EditText fenInput;
    private Button sideButton;
    private boolean suppressFenListener;
    private boolean initialFenLoaded;
    private final List<Button> colorButtons = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new Settings(this);
        buildUi();
        maybeRequestNotificationPermission();
        refreshFromPrefs();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionStatus();
        if (!initialFenLoaded) {
            initialFenLoaded = true;
            String fen = settings.getLastFen();
            if (fen != null && !fen.isEmpty()) {
                suppressFenListener = true;
                fenInput.setText(fen);
                editor.setFen(fen);
                suppressFenListener = false;
            }
        }
        refreshLastAnalysisText();
        updateWeightsStatus();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PROJECTION) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                statusText.setText("Захват экрана разрешён. Запускаю плавающий кружок…\n"
                        + "Откройте Chess.com или Lichess и нажмите кружок ♞ — он найдёт доску.");
                Intent svc = new Intent(this, OverlayService.class);
                svc.putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode);
                svc.putExtra(OverlayService.EXTRA_PROJECTION_DATA, data);
                svc.putExtra(OverlayService.EXTRA_AUTO_SCAN, true);
                try {
                    if (Build.VERSION.SDK_INT >= 26) {
                        startForegroundService(svc);
                    } else {
                        startService(svc);
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Не удалось запустить оверлей: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            } else {
                statusText.setText("Захват экрана отклонён. Без него кружок не видит доску.");
            }
            refreshPermissionStatus();
        }
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------- UI построение

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(28));
        scroll.addView(root);

        TextView title = text("♞ Maia Overlay", 27, TEXT, true);
        root.addView(title);
        root.addView(text("Стрелка лучшего хода поверх Chess.com и Lichess.\n"
                + "Плавающий кружок сам находит доску, распознаёт фигуры и показывает "
                + "ТОЛЬКО финальный ход движка Maia.", 14, MUTED, false));
        root.addView(spacer(10));

        // --- Статус / разрешения ---
        LinearLayout card1 = card(root);
        card1.addView(sectionTitle("1 · Разрешения и запуск кружка"));
        permStatusText = text("", 14, TEXT, false);
        card1.addView(permStatusText);
        card1.addView(button("Разрешить всплывающие окна", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) { requestOverlayPermission(); }
        }));
        card1.addView(button("Захват экрана и запуск кружка ♞", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) { requestScreenCapture(); }
        }));
        card1.addView(button("Просканировать доску сейчас", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) { scanNowOrCapture(); }
        }));
        card1.addView(button("⌖ Калибровка доски (углы)", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (settings.isServiceRunning()) {
                    Intent i = new Intent(MainActivity.this, OverlayService.class);
                    i.setAction(OverlayService.ACTION_CALIBRATE);
                    startService(i);
                } else {
                    Toast.makeText(MainActivity.this,
                            "Сначала запустите кружок (захват экрана)", Toast.LENGTH_LONG).show();
                    requestScreenCapture();
                }
            }
        }));
        card1.addView(button("Сбросить калибровку (вернуть авто-границу)", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                settings.clearCalibration();
                Toast.makeText(MainActivity.this,
                        "Калибровка сброшена: доска будет искаться автоматически", Toast.LENGTH_LONG).show();
            }
        }));
        card1.addView(button("Остановить оверлей", Color.rgb(150, 55, 55), new View.OnClickListener() {
            @Override public void onClick(View v) {
                stopService(new Intent(MainActivity.this, OverlayService.class));
                settings.setServiceRunning(false);
                statusText.setText("Оверлей остановлен.");
                refreshPermissionStatus();
            }
        }));
        statusText = text("Нажмите «Захват экрана и запуск кружка». Android каждый раз спрашивает "
                + "разрешение на захват — это защита системы.", 13, MUTED, false);
        card1.addView(statusText);

        // --- Уровень Maia ---
        LinearLayout card2 = card(root);
        card2.addView(sectionTitle("2 · Уровень Maia (1100–1900)"));
        final Spinner maiaSpinner = spinner(MaiaLevels.displayNames());
        int currentRating = settings.getMaiaRating();
        int sel = 4;
        for (int i = 0; i < MaiaLevels.ALL.length; i++) {
            if (MaiaLevels.ALL[i].rating == MaiaLevels.byRating(currentRating).rating) sel = i;
        }
        maiaSpinner.setSelection(sel);
        maiaDescText = text(MaiaLevels.byRating(currentRating).description, 13, MUTED, false);
        maiaSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                MaiaLevels.Level level = MaiaLevels.ALL[position];
                settings.setMaiaRating(level.rating);
                maiaDescText.setText(level.description);
                statusText.setText(level.displayName() + ": " + level.description
                        + "\nСледующий тап по кружку будет считать уже этим уровнем.");
            }

            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        card2.addView(maiaSpinner);
        card2.addView(maiaDescText);

        // --- Настройки стрелки ---
        LinearLayout card3 = card(root);
        card3.addView(sectionTitle("3 · Стрелка поверх игры"));
        card3.addView(text("Цвет стрелки", 14, TEXT, true));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Settings.ARROW_COLOR_CHOICES.length; i++) {
            final int color = Settings.ARROW_COLOR_CHOICES[i];
            final String name = Settings.ARROW_COLOR_NAMES[i];
            Button b = new Button(this);
            b.setText("●");
            b.setTextSize(22);
            b.setTextColor(color);
            b.setBackgroundColor(CARD);
            b.setTag(name);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    settings.setArrowColor(color);
                    refreshColorButtons();
                    sendStyleRefreshToService();
                    Toast.makeText(MainActivity.this, "Цвет стрелки: " + name, Toast.LENGTH_SHORT).show();
                }
            });
            colorButtons.add(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            lp.setMargins(dp(2), dp(2), dp(2), dp(2));
            colorRow.addView(b, lp);
        }
        card3.addView(colorRow);
        card3.addView(text("Толщина стрелки", 14, TEXT, true));
        thicknessSeek = new SeekBar(this);
        thicknessSeek.setMax(40);
        thicknessSeek.setProgress(Math.round(settings.getArrowThickness() * 100));
        thicknessValue = text("Толщина: " + Math.round(settings.getArrowThickness() * 100) + "% клетки", 13, MUTED, false);
        thicknessSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float v = Math.max(8, Math.min(45, progress)) / 100f;
                settings.setArrowThickness(progress / 100f);
                thicknessValue.setText("Толщина: " + progress + "% клетки");
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { sendStyleRefreshToService(); }
        });
        card3.addView(thicknessSeek);
        card3.addView(thicknessValue);

        card3.addView(checkBox("Только финальная стрелка (движок перебирает варианты внутри, "
                + "показываем лишь лучший)", settings.isShowOnlyFinalArrow(), new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean c) {
                settings.setShowOnlyFinalArrow(c);
                if (settings.isServiceRunning()) startService(actionIntent(OverlayService.ACTION_SCAN, null));
            }
        }));
        card3.addView(checkBox("Обводить фигуру кружком (клетку, откуда ходим)", settings.isShowPieceCircle(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setShowPieceCircle(v); }
        })));
        card3.addView(checkBox("Подсвечивать клетку назначения", settings.isShowDestCircle(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setShowDestCircle(v); }
        })));
        card3.addView(checkBox("Показывать координаты a–h / 1–8 у доски", settings.isShowCoordinates(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setShowCoordinates(v); }
        })));
        card3.addView(checkBox("Показывать границу найденной доски", settings.isShowBoardOutline(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setShowBoardOutline(v); }
        })));
        card3.addView(checkBox("Пульсация стрелки", settings.isAnimateArrow(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setAnimateArrow(v); }
        })));
        card3.addView(checkBox("Прятать стрелку при ходе соперника (ИИ)", settings.isHideArrowOnOpponentTurn(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setHideArrowOnOpponentTurn(v); }
        })));

        // --- Сканирование ---
        LinearLayout card4 = card(root);
        card4.addView(sectionTitle("4 · Сканирование и распознавание"));
        card4.addView(checkBox("Автоскан: сам замечает ход соперника и показывает стрелку",
                settings.isAutoScan(), boolSetter(new BoolSetter() {
                    @Override public void set(boolean v) { settings.setAutoScan(v); }
                })));
        card4.addView(checkBox("Вибрировать, когда стрелка найдена", settings.isVibrateOnFound(), boolSetter(new BoolSetter() {
            @Override public void set(boolean v) { settings.setVibrateOnFound(v); }
        })));
        card4.addView(text("Ориентация доски", 14, TEXT, true));
        final Spinner orientSpinner = spinner(new String[]{"Авто (по фигурам внизу)", "Белые внизу", "Чёрные внизу"});
        orientSpinner.setSelection(settings.getOrientationMode());
        orientSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                settings.setOrientationMode(pos);
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        card4.addView(orientSpinner);
        card4.addView(text("Чья сторона ходит (если авто ошибся)", 14, TEXT, true));
        final Spinner sideSpinner = spinner(new String[]{
                "Авто: ход после фигуры соперника / заданная сторона",
                "Всегда белые", "Всегда чёрные"});
        sideSpinner.setSelection(settings.getSideMode());
        sideSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                settings.setSideMode(pos);
                rescanIfRunning();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        card4.addView(sideSpinner);
        card4.addView(text("Интервал автосканирования", 14, TEXT, true));
        final String[] intervalLabels = {"0,7 сек (быстро, жрёт батарею)", "1,4 сек", "2 сек", "3,5 сек"};
        final int[] intervalValues = {700, 1400, 2000, 3500};
        Spinner intervalSpinner = spinner(intervalLabels);
        int intervalSel = 1;
        for (int i = 0; i < intervalValues.length; i++) {
            if (intervalValues[i] == settings.getScanIntervalMs()) intervalSel = i;
        }
        intervalSpinner.setSelection(intervalSel);
        intervalSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                settings.setScanIntervalMs(intervalValues[pos]);
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        card4.addView(intervalSpinner);
        card4.addView(text("Стиль фигур на доске", 14, TEXT, true));
        final Spinner styleSpinner = spinner(new String[]{
                "Авто: стандарт + Unicode", "Стандартные (Chess.com / Lichess)", "Unicode ♟"});
        styleSpinner.setSelection(settings.getPieceStyle());
        styleSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                settings.setPieceStyle(pos);
                rescanIfRunning();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        card4.addView(styleSpinner);
        card4.addView(text("Если доска не находится: долгое нажатие на кружок → «Калибровка доски» "
                + "→ перетащите углы 1–4 точно на углы доски. Настройки сохранятся.", 13, MUTED, false));

        // --- Редактор / FEN ---
        LinearLayout card5 = card(root);
        card5.addView(sectionTitle("5 · Доска: распознавание, правка, FEN"));
        lastAnalysisText = text("", 14, TEXT, true);
        card5.addView(lastAnalysisText);
        card5.addView(text("Что с доски сейчас — из последнего сканирования. Касание по клетке "
                + "меняет фигуру выбранного цвета, долгое касание — цвет фигуры.", 13, MUTED, false));
        LinearLayout editColorRow = new LinearLayout(this);
        editColorRow.setOrientation(LinearLayout.HORIZONTAL);
        Button whiteBtn = button("♔ Белые", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) { editor.setEditColor(Board.WHITE); }
        });
        Button blackBtn = button("♚ Чёрные", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) { editor.setEditColor(Board.BLACK); }
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
        half.setMargins(dp(2), dp(2), dp(2), dp(2));
        editColorRow.addView(whiteBtn, half);
        editColorRow.addView(blackBtn, half);
        card5.addView(editColorRow);

        sideButton = button("Ход: белые ▾", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = editor.getSideToMove() == Board.WHITE ? Board.BLACK : Board.WHITE;
                editor.setSideToMove(next);
                updateSideButton();
                syncFenFromEditor();
            }
        });
        card5.addView(sideButton);

        editor = new BoardEditorView(this);
        editor.setListener(new BoardEditorView.Listener() {
            @Override
            public void onBoardChanged(String fen) {
                if (!suppressFenListener) {
                    suppressFenListener = true;
                    fenInput.setText(fen);
                    suppressFenListener = false;
                }
                updateSideButton();
            }
        });
        LinearLayout.LayoutParams editorLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(330));
        editorLp.setMargins(0, dp(6), 0, dp(6));
        editor.setLayoutParams(editorLp);
        card5.addView(editor);

        fenInput = new EditText(this);
        fenInput.setText("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1");
        fenInput.setTextColor(TEXT);
        fenInput.setTextSize(12);
        fenInput.setSingleLine(false);
        fenInput.setBackgroundColor(Color.rgb(15, 18, 22));
        fenInput.setPadding(dp(8), dp(8), dp(8), dp(8));
        card5.addView(fenInput);
        card5.addView(button("Применить FEN в редактор", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                editor.setFen(fenInput.getText().toString().trim());
                updateSideButton();
            }
        }));
        card5.addView(button("Стартовую позицию", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                editor.setBoard(Board.startPosition());
                editor.clearHighlight();
            }
        }));
        card5.addView(button("⟳ Перевернуть доску", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Board b = editor.getBoard();
                Board flipped = new Board();
                for (int i = 0; i < 64; i++) flipped.sq[63 - i] = b.sq[i];
                flipped.sideToMove = -b.sideToMove;
                editor.setBoard(flipped);
            }
        }));
        card5.addView(button("◎ Анализировать и показать стрелку поверх игры", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) { analyzeEditorAndMaybeDraw(); }
        }));
        card5.addView(button("Загрузить последнюю распознанную позицию", ACCENT_DARK, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String fen = settings.getLastFen();
                if (fen != null && !fen.isEmpty()) {
                    suppressFenListener = true;
                    fenInput.setText(fen);
                    editor.setFen(fen);
                    suppressFenListener = false;
                    updateSideButton();
                    refreshLastAnalysisText();
                } else {
                    Toast.makeText(MainActivity.this, "Сканирований ещё не было", Toast.LENGTH_SHORT).show();
                }
            }
        }));

        // --- Веса Maia ---
        LinearLayout card6 = card(root);
        card6.addView(sectionTitle("6 · Веса Maia всех уровней (1100–1900)"));
        weightsText = text("", 13, MUTED, false);
        card6.addView(weightsText);
        final Button weightsBtn = button("Скачать все веса Maia на телефон", ACCENT_DARK, null);
        weightsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                downloadAllWeights(weightsBtn);
            }
        });
        card6.addView(weightsBtn);
        card6.addView(text("Официальные нейросети Maia (CSSLab, релиз v1.0): файлы maia-1100…1900.pb.gz "
                + "скачиваются в APK при сборке и дублируются кнопкой выше. Это веса формата LC0 — "
                + "для настольного lc0. Внутри приложения стрелку считает локальный движок, "
                + "откалиброванный под рейтинги Maia (глубина перебора и человеческие ошибки).",
                13, MUTED, false));

        // --- Помощь ---
        LinearLayout card7 = card(root);
        card7.addView(sectionTitle("Как пользоваться"));
        card7.addView(text(
                "1) Разрешите всплывающие окна.\n"
                + "2) «Захват экрана и запуск кружка» → Android спросит разрешение — разрешите.\n"
                + "3) Появится кружок ♞ справа. Откройте Chess.com/Lichess, начните партию.\n"
                + "4) Тап по кружку: кружок найдёт доску, фигуры и нарисует ОДНУ финальную стрелку "
                + "(фигура обведена кружком, стрелка — куда идти). Двойной тап скрывает стрелку.\n"
                + "5) Долгое нажатие на кружок — меню: анализ, калибровка, редактор, стоп.\n"
                + "6) После хода соперника автоскан (если включён) сам покажет новый ход.\n\n"
                + "Как распознаёт: доску ищет по шахматному чередованию цветов клеток, фигуру — "
                + "по силуэту внутри клетки (годится для стандартных фигур Chess.com/Lichess и для Unicode ♟ "
                + "в любых темах). Если клетку понял неуверенно — поправьте её в редакторе выше, "
                + "сомнительные места подсвечены в уведомлении сервиса.\n\n"
                + "Плавающий кружок — это системное окно поверх игр: Android покажет значок захвата экрана. "
                + "Используйте для анализа своих партий и обучения; в рейтинг-играх проверяйте правила площадки.",
                13, MUTED, false));

        setContentView(scroll);
        refreshColorButtons();
    }

    // ------------------------------------------------------------- helpers UI

    private interface BoolSetter {
        void set(boolean v);
    }

    private CompoundButton.OnCheckedChangeListener boolSetter(final BoolSetter setter) {
        return new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean c) {
                setter.set(c);
                sendStyleRefreshToService();
            }
        };
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private View spacer(int hDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(hDp)));
        return v;
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setPadding(0, dp(3), 0, dp(3));
        if (bold) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        return tv;
    }

    private TextView sectionTitle(String s) {
        return text(s, 17, TEXT, true);
    }

    private Button button(String label, int bgColor, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(bgColor);
        b.setAllCaps(false);
        if (click != null) b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private CheckBox checkBox(String label, boolean checked, CompoundButton.OnCheckedChangeListener listener) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextColor(TEXT);
        cb.setTextSize(14);
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener(listener);
        cb.setPadding(0, dp(4), 0, dp(4));
        return cb;
    }

    private Spinner spinner(String[] items) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(adapter);
        sp.setBackgroundColor(Color.rgb(15, 18, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(6));
        sp.setLayoutParams(lp);
        return sp;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout cardLayout = new LinearLayout(this);
        cardLayout.setOrientation(LinearLayout.VERTICAL);
        cardLayout.setBackgroundColor(CARD);
        cardLayout.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        cardLayout.setLayoutParams(lp);
        parent.addView(cardLayout);
        return cardLayout;
    }

    // ------------------------------------------------------------- действия

    private void requestOverlayPermission() {
        if (android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Всплывающие окна уже разрешены", Toast.LENGTH_SHORT).show();
            refreshPermissionStatus();
            return;
        }
        Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private void requestScreenCapture() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Сначала разрешите всплывающие окна (кнопка выше)",
                    Toast.LENGTH_LONG).show();
            requestOverlayPermission();
            return;
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        Intent intent = mpm.createScreenCaptureIntent();
        startActivityForResult(intent, REQUEST_PROJECTION);
    }

    private void scanNowOrCapture() {
        if (settings.isServiceRunning()) {
            startService(actionIntent(OverlayService.ACTION_SCAN, null));
            Toast.makeText(this, "Сканирую доску…", Toast.LENGTH_SHORT).show();
        } else {
            requestScreenCapture();
        }
    }

    private Intent actionIntent(String action, String fen) {
        Intent i = new Intent(this, OverlayService.class);
        i.setAction(action);
        if (fen != null) i.putExtra(OverlayService.EXTRA_FEN, fen);
        return i;
    }

    private void rescanIfRunning() {
        if (settings.isServiceRunning()) {
            startService(actionIntent(OverlayService.ACTION_SCAN, null));
        }
    }

    private void sendStyleRefreshToService() {
        if (settings.isServiceRunning()) {
            // Сервис перечитает настройки при следующем скане/отрисовке; здесь просто триггерим скан.
            startService(actionIntent(OverlayService.ACTION_SCAN, null));
        }
    }

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            }
        }
    }

    private void refreshPermissionStatus() {
        boolean overlay = android.provider.Settings.canDrawOverlays(this);
        boolean running = settings.isServiceRunning();
        StringBuilder sb = new StringBuilder();
        sb.append("Всплывающие окна: ").append(overlay ? "✓ разрешены" : "✗ не разрешены");
        sb.append("\nПлавающий кружок: ").append(running ? "✓ работает (захват экрана активен)" : "— остановлен");
        sb.append("\nУровень: Maia ").append(settings.getMaiaRating());
        if (permStatusText != null) permStatusText.setText(sb.toString());
    }

    private void refreshFromPrefs() {
        refreshPermissionStatus();
        refreshLastAnalysisText();
        updateWeightsStatus();
        refreshColorButtons();
        if (thicknessSeek != null) {
            thicknessSeek.setProgress(Math.round(settings.getArrowThickness() * 100));
        }
    }

    private void refreshLastAnalysisText() {
        if (lastAnalysisText == null) return;
        String san = settings.getLastMoveSan();
        String line = settings.getLastLine();
        String fen = settings.getLastFen();
        if (san != null && !san.isEmpty()) {
            StringBuilder sb = new StringBuilder("Последний анализ: ");
            sb.append(san);
            if (line != null && !line.isEmpty() && !line.equals(san)) {
                sb.append("  •  линия: ").append(line);
            }
            if (fen != null && !fen.isEmpty()) {
                sb.append("\nFEN: ").append(fen);
            }
            lastAnalysisText.setText(sb.toString());
        } else if (fen != null && !fen.isEmpty()) {
            lastAnalysisText.setText("Последнее сканирование (без хода): " + fen
                    + (line != null && !line.isEmpty() ? "  •  " + line : ""));
        } else {
            lastAnalysisText.setText("Последний анализ: ещё не сканировали доску");
        }
    }

    private void refreshColorButtons() {
        for (Button b : colorButtons) {
            Object tag = b.getTag();
            String name = tag == null ? "" : tag.toString();
            boolean selected = name.equals(selectedColorName());
            b.setText(selected ? "◉" : "●");
            b.setTextSize(selected ? 26 : 22);
        }
    }

    private String selectedColorName() {
        int current = settings.getArrowColor();
        for (int i = 0; i < Settings.ARROW_COLOR_CHOICES.length; i++) {
            if (Settings.ARROW_COLOR_CHOICES[i] == current) return Settings.ARROW_COLOR_NAMES[i];
        }
        return "";
    }

    private void updateSideButton() {
        if (sideButton == null || editor == null) return;
        sideButton.setText(editor.getSideToMove() == Board.WHITE ? "Ход: белые ▾" : "Ход: чёрные ▾");
    }

    private void syncFenFromEditor() {
        if (fenInput == null) return;
        suppressFenListener = true;
        fenInput.setText(editor.getFen());
        suppressFenListener = false;
    }

    // ------------------------------------------------------------- анализ редактора

    private void analyzeEditorAndMaybeDraw() {
        final Board board = editor.getBoard();
        int whiteKings = 0;
        int blackKings = 0;
        for (int p : board.sq) {
            if (p == Board.KING) whiteKings++;
            if (p == -Board.KING) blackKings++;
        }
        if (whiteKings != 1 || blackKings != 1) {
            Toast.makeText(this, "Нужен ровно один белый и один чёрный король (♔/♚)",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final MaiaLevels.Level level = MaiaLevels.byRating(settings.getMaiaRating());
        statusText.setText("Считаю Maia " + level.rating + "…");
        bg.execute(new Runnable() {
            @Override
            public void run() {
                final ChessEngine.AnalysisResult result = new ChessEngine().analyze(board, level);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (result.bestMove == null) {
                            statusText.setText("Ходов нет: " + (result.checkmate ? "мат" : "пат"));
                            lastAnalysisText.setText("Анализ: ходов нет (" + (result.checkmate ? "мат" : "пат") + ")");
                            return;
                        }
                        editor.setHighlight(result.bestMove.from, result.bestMove.to);
                        StringBuilder line = new StringBuilder();
                        for (int i = 0; i < result.lineSan.size(); i++) {
                            if (i > 0) line.append(' ');
                            line.append(result.lineSan.get(i));
                        }
                        String text = "Maia " + level.rating + ": " + result.bestSan
                                + " (" + result.bestUci + ") • " + result.scoreText()
                                + "\nЛиния: " + line;
                        lastAnalysisText.setText(text);
                        statusText.setText(text);
                        settings.saveLastAnalysis(board.toFEN(), result.bestSan, result.bestUci, line.toString());
                        if (settings.isServiceRunning()) {
                            startService(actionIntent(OverlayService.ACTION_MANUAL_FEN, board.toFEN()));
                            Toast.makeText(MainActivity.this,
                                    "Стрелка по ручной позиции показана поверх игры", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(MainActivity.this,
                                    "Запустите кружок, чтобы стрелка появилась поверх игры",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------- веса Maia

    private void updateWeightsStatus() {
        if (weightsText == null) return;
        int inApk = 0;
        try {
            String[] assets = getAssets().list("maia");
            if (assets != null) {
                for (String a : assets) {
                    if (a.endsWith(".pb.gz")) inApk++;
                }
            }
        } catch (Exception ignored) { }
        int onPhone = 0;
        File dir = new File(getFilesDir(), "maia");
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().endsWith(".pb.gz")) onPhone++;
            }
        }
        weightsText.setText("В APK встроено весов: " + inApk + " из 9 (maia-1100…1900, официальные файлы CSSLab). "
                + "Скачано на телефон: " + onPhone + " из 9.");
    }

    private void downloadAllWeights(final Button button) {
        button.setEnabled(false);
        button.setText("Скачиваю веса Maia…");
        bg.execute(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                StringBuilder log = new StringBuilder();
                try {
                    File dir = new File(getFilesDir(), "maia");
                    if (!dir.exists()) dir.mkdirs();
                    for (MaiaLevels.Level level : MaiaLevels.ALL) {
                        String url = MaiaLevels.WEIGHTS_DOWNLOAD_BASE + level.weightsFileName();
                        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                        conn.setInstanceFollowRedirects(true);
                        conn.setConnectTimeout(20000);
                        conn.setReadTimeout(60000);
                        conn.connect();
                        if (conn.getResponseCode() != 200) {
                            log.append(level.weightsFileName()).append(": HTTP ")
                                    .append(conn.getResponseCode()).append('\n');
                            conn.disconnect();
                            continue;
                        }
                        File out = new File(dir, level.weightsFileName());
                        InputStream in = conn.getInputStream();
                        OutputStream os = new FileOutputStream(out);
                        byte[] buf = new byte[8192];
                        int read;
                        while ((read = in.read(buf)) != -1) {
                            os.write(buf, 0, read);
                        }
                        os.close();
                        in.close();
                        conn.disconnect();
                        ok++;
                        final int done = ok;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                weightsText.setText("Скачано весов Maia: " + done + " из 9…");
                            }
                        });
                    }
                } catch (Exception e) {
                    log.append("Ошибка: ").append(e.getMessage()).append('\n');
                }
                final String logText = log.toString();
                final int doneCount = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        button.setEnabled(true);
                        button.setText("Скачать все веса Maia на телефон");
                        updateWeightsStatus();
                        Toast.makeText(MainActivity.this,
                                "Веса Maia скачаны: " + doneCount + "/9" + (logText.isEmpty() ? "" : "\n" + logText),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }
}
