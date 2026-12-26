package ru.maiaoverlay.chess;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** Все настройки приложения в SharedPreferences. */
public class Settings {

    private final SharedPreferences prefs;

    public Settings(Context context) {
        this.prefs = context.getSharedPreferences("maia_overlay", Context.MODE_PRIVATE);
    }

    public SharedPreferences prefs() {
        return prefs;
    }

    // --- Уровень Maia ---
    public int getMaiaRating() {
        return prefs.getInt("maia_rating", 1500);
    }

    public void setMaiaRating(int rating) {
        prefs.edit().putInt("maia_rating", rating).apply();
    }

    // --- Стрелка и подсветка ---
    public int getArrowColor() {
        return prefs.getInt("arrow_color", Color.argb(235, 46, 204, 64));
    }

    public void setArrowColor(int color) {
        prefs.edit().putInt("arrow_color", color).apply();
    }

    /** Толщина стрелки как доля клетки, 0.08..0.45. */
    public float getArrowThickness() {
        return prefs.getFloat("arrow_thickness", 0.20f);
    }

    public void setArrowThickness(float v) {
        prefs.edit().putFloat("arrow_thickness", v).apply();
    }

    public boolean isShowPieceCircle() {
        return prefs.getBoolean("show_piece_circle", true);
    }

    public void setShowPieceCircle(boolean v) {
        prefs.edit().putBoolean("show_piece_circle", v).apply();
    }

    public boolean isShowDestCircle() {
        return prefs.getBoolean("show_dest_circle", true);
    }

    public void setShowDestCircle(boolean v) {
        prefs.edit().putBoolean("show_dest_circle", v).apply();
    }

    public boolean isShowCoordinates() {
        return prefs.getBoolean("show_coordinates", false);
    }

    public void setShowCoordinates(boolean v) {
        prefs.edit().putBoolean("show_coordinates", v).apply();
    }

    /** Только финальная стрелка (по умолчанию) или также бледные стрелки ходов из топ-3. */
    public boolean isShowOnlyFinalArrow() {
        return prefs.getBoolean("only_final_arrow", true);
    }

    public void setShowOnlyFinalArrow(boolean v) {
        prefs.edit().putBoolean("only_final_arrow", v).apply();
    }

    public boolean isAnimateArrow() {
        return prefs.getBoolean("animate_arrow", false);
    }

    public void setAnimateArrow(boolean v) {
        prefs.edit().putBoolean("animate_arrow", v).apply();
    }

    public boolean isShowBoardOutline() {
        return prefs.getBoolean("show_board_outline", false);
    }

    public void setShowBoardOutline(boolean v) {
        prefs.edit().putBoolean("show_board_outline", v).apply();
    }

    /** Прятать стрелку и кружок при ходе соперника (ИИ): подсказка только на вашем ходе. */
    public boolean isHideArrowOnOpponentTurn() {
        return prefs.getBoolean("hide_arrow_on_opponent_turn", false);
    }

    public void setHideArrowOnOpponentTurn(boolean v) {
        prefs.edit().putBoolean("hide_arrow_on_opponent_turn", v).apply();
    }

    // --- Сканирование ---
    public boolean isAutoScan() {
        return prefs.getBoolean("auto_scan", true);
    }

    public void setAutoScan(boolean v) {
        prefs.edit().putBoolean("auto_scan", v).apply();
    }

    public int getScanIntervalMs() {
        return prefs.getInt("scan_interval_ms", 1400);
    }

    public void setScanIntervalMs(int v) {
        prefs.edit().putInt("scan_interval_ms", v).apply();
    }

    // 0 авто, 1 белые внизу, 2 чёрные внизу
    public int getOrientationMode() {
        return prefs.getInt("orientation_mode", 0);
    }

    public void setOrientationMode(int v) {
        prefs.edit().putInt("orientation_mode", v).apply();
    }

    // 0 авто, 1 белые, 2 чёрные (см. BoardScanner.SIDE_*)
    public int getSideMode() {
        return prefs.getInt("side_mode", 0);
    }

    public void setSideMode(int v) {
        prefs.edit().putInt("side_mode", v).apply();
    }

    // стиль фигур: 0 авто, 1 стандартный, 2 unicode (см. PieceClassifier.STYLE_*)
    public int getPieceStyle() {
        return prefs.getInt("piece_style", 0);
    }

    public void setPieceStyle(int v) {
        prefs.edit().putInt("piece_style", v).apply();
    }

    public boolean isVibrateOnFound() {
        return prefs.getBoolean("vibrate_on_found", false);
    }

    public void setVibrateOnFound(boolean v) {
        prefs.edit().putBoolean("vibrate_on_found", v).apply();
    }

    // --- Калибровка доски (доли экрана 0..1) ---
    public boolean hasCalibration() {
        return prefs.getBoolean("has_calibration", false);
    }

    public float getCalLeft() { return prefs.getFloat("cal_left", 0f); }
    public float getCalTop() { return prefs.getFloat("cal_top", 0.15f); }
    public float getCalRight() { return prefs.getFloat("cal_right", 1f); }
    public float getCalBottom() { return prefs.getFloat("cal_bottom", 0.55f); }

    public void setCalibration(float left, float top, float right, float bottom) {
        prefs.edit()
                .putBoolean("has_calibration", true)
                .putFloat("cal_left", left)
                .putFloat("cal_top", top)
                .putFloat("cal_right", right)
                .putFloat("cal_bottom", bottom)
                .apply();
    }

    public void clearCalibration() {
        prefs.edit().putBoolean("has_calibration", false).apply();
    }

    // --- Состояние последнего анализа (для экрана приложения) ---
    public void saveLastAnalysis(String fen, String moveSan, String moveUci, String lineText) {
        prefs.edit()
                .putString("last_fen", fen)
                .putString("last_move_san", moveSan)
                .putString("last_move_uci", moveUci)
                .putString("last_line", lineText)
                .putLong("last_analysis_time", System.currentTimeMillis())
                .apply();
    }

    public String getLastFen() { return prefs.getString("last_fen", ""); }
    public String getLastMoveSan() { return prefs.getString("last_move_san", ""); }
    public String getLastLine() { return prefs.getString("last_line", ""); }

    public void setServiceRunning(boolean running) {
        prefs.edit().putBoolean("service_running", running)
                .putLong("service_state_time", System.currentTimeMillis())
                .apply();
    }

    public boolean isServiceRunning() {
        return prefs.getBoolean("service_running", false);
    }

    public static final int[] ARROW_COLOR_CHOICES = new int[]{
            Color.argb(235, 46, 204, 64),    // зелёная (как в Chess.com)
            Color.argb(235, 250, 200, 40),   // жёлтая
            Color.argb(235, 230, 57, 70),    // красная
            Color.argb(235, 52, 152, 219),   // синяя
            Color.argb(235, 155, 89, 182),   // фиолетовая
            Color.argb(235, 255, 255, 255),  // белая
    };

    public static final String[] ARROW_COLOR_NAMES = {
            "Зелёная", "Жёлтая", "Красная", "Синяя", "Фиолетовая", "Белая"
    };
}
