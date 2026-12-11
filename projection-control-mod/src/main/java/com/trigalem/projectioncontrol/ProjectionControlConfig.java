package com.trigalem.projectioncontrol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Состояние мода: включён/выключен + шесть коэффициентов растяжения
 * (Мир X/Y, Интерфейс X/Y, Рука X/Y).
 *
 * <p>Всё автоматически сохраняется в {@code config/projection-control.json}.</p>
 */
public final class ProjectionControlConfig {
	/** Допустимый диапазон одного коэффициента. */
	public static final float MIN = 0.50f;
	public static final float MAX = 2.00f;
	/** Шаг ползунка / точного значения. */
	public static final float STEP = 0.01f;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ProjectionControlConfig instance;

	// ------------------------------------------------------------------
	// Состояние
	// ------------------------------------------------------------------

	/** Главный выключатель (синхронизирован с горячей клавишей и кнопкой в меню). */
	private boolean enabled = true;

	// Слой 1: игровой мир (матрица проекции камеры)
	private float worldX = 1.00f;
	private float worldY = 1.00f;

	// Слой 2: весь интерфейс (HUD, инвентарь, меню, текст) + попадание мыши
	private float guiX = 1.00f;
	private float guiY = 1.00f;

	// Слой 3: руки и предметы от первого лица
	private float handX = 1.00f;
	private float handY = 1.00f;

	// ------------------------------------------------------------------
	// Синглтон + загрузка/сохранение
	// ------------------------------------------------------------------

	public static ProjectionControlConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(ProjectionControl.CONFIG_FILE_NAME);
	}

	/** Читает JSON из config/, при любой ошибке отдаёт значения по умолчанию. */
	public static ProjectionControlConfig load() {
		Path path = configPath();
		ProjectionControlConfig config = new ProjectionControlConfig();

		if (!Files.exists(path)) {
			config.save();
			return config;
		}

		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			JsonElement rootElement = JsonParser.parseReader(reader);
			if (rootElement != null && rootElement.isJsonObject()) {
				config.readJson(rootElement.getAsJsonObject());
			}
		} catch (Exception e) {
			ProjectionControl.LOGGER.warn("Не удалось прочитать {} — используются настройки по умолчанию", path, e);
		}

		config.normalize();
		return config;
	}

	/** Пишет состояние в config/projection-control.json. */
	public void save() {
		Path path = configPath();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this.toJson(), writer);
			}
		} catch (IOException e) {
			ProjectionControl.LOGGER.error("Не удалось сохранить {}", path, e);
		}
	}

	private void readJson(JsonObject root) {
		this.enabled = readBoolean(root, "enabled", this.enabled);
		this.worldX = readFloat(root, "worldX", this.worldX);
		this.worldY = readFloat(root, "worldY", this.worldY);
		this.guiX = readFloat(root, "guiX", this.guiX);
		this.guiY = readFloat(root, "guiY", this.guiY);
		this.handX = readFloat(root, "handX", this.handX);
		this.handY = readFloat(root, "handY", this.handY);
	}

	private JsonObject toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("enabled", this.enabled);
		root.addProperty("worldX", this.worldX);
		root.addProperty("worldY", this.worldY);
		root.addProperty("guiX", this.guiX);
		root.addProperty("guiY", this.guiY);
		root.addProperty("handX", this.handX);
		root.addProperty("handY", this.handY);
		return root;
	}

	private static boolean readBoolean(JsonObject root, String key, boolean fallback) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			return fallback;
		}
		return element.getAsBoolean();
	}

	private static float readFloat(JsonObject root, String key, float fallback) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			return fallback;
		}
		return element.getAsFloat();
	}

	// ------------------------------------------------------------------
	// Аксессоры
	// ------------------------------------------------------------------

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	/** Переключает состояние и сразу сохраняет его. */
	public boolean toggleEnabled() {
		this.enabled = !this.enabled;
		this.save();
		return this.enabled;
	}

	public float getWorldX() {
		return this.worldX;
	}

	public void setWorldX(float value) {
		this.worldX = clamp(value);
	}

	public float getWorldY() {
		return this.worldY;
	}

	public void setWorldY(float value) {
		this.worldY = clamp(value);
	}

	public float getGuiX() {
		return this.guiX;
	}

	public void setGuiX(float value) {
		this.guiX = clamp(value);
	}

	public float getGuiY() {
		return this.guiY;
	}

	public void setGuiY(float value) {
		this.guiY = clamp(value);
	}

	public float getHandX() {
		return this.handX;
	}

	public void setHandX(float value) {
		this.handX = clamp(value);
	}

	public float getHandY() {
		return this.handY;
	}

	public void setHandY(float value) {
		this.handY = clamp(value);
	}

	/** Сбрасывает все шесть коэффициентов в 1.00 (состояние вкл/выкл не трогает). */
	public void resetAll() {
		this.worldX = 1.0f;
		this.worldY = 1.0f;
		this.guiX = 1.0f;
		this.guiY = 1.0f;
		this.handX = 1.0f;
		this.handY = 1.0f;
	}

	/** Округляет до шага 0.01 и зажимает в диапазон 0.50..2.00. */
	public static float clamp(float value) {
		float stepped = Math.round(value / STEP) * STEP;
		if (stepped < MIN) {
			return MIN;
		}
		if (stepped > MAX) {
			return MAX;
		}
		return stepped;
	}

	private void normalize() {
		this.worldX = clamp(this.worldX);
		this.worldY = clamp(this.worldY);
		this.guiX = clamp(this.guiX);
		this.guiY = clamp(this.guiY);
		this.handX = clamp(this.handX);
		this.handY = clamp(this.handY);
	}
}
