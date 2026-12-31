package com.trigalem.cardboardvr;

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
 * Состояние CardboardVR-SBS и калибровка линз.
 *
 * <ul>
 *   <li>{@code ipd} — сдвиг центров глаз относительно половин экрана
 *       (по-глазные NDC единицы; 0 — центры по умолчанию);</li>
 *   <li>{@code k1}, {@code k2} — коэффициенты Брауна–Конради
 *       {@code r' = r·(1 + k1·r² + k2·r⁴)};</li>
 *   <li>{@code scale} — масштаб картинки внутри глаза: 1.00 — весь кадр
 *       целиком; больше — крупнее (края обрезаются), меньше — мельче
 *       (по краям может появиться чёрное).</li>
 * </ul>
 *
 * <p>Всё автоматически пишется в {@code config/cardboardvr-sbs.json}.</p>
 */
public final class VrConfig {
	// --- диапазоны ползунков ---
	public static final double IPD_MIN = -0.80;
	public static final double IPD_MAX = 0.80;
	public static final double K_MIN = -0.90;
	public static final double K_MAX = 1.50;
	public static final double SCALE_MIN = 0.40;
	public static final double SCALE_MAX = 2.00;

	// --- значения по умолчанию ---
	public static final boolean DEFAULT_ENABLED = false;
	public static final double DEFAULT_IPD = 0.0;
	public static final double DEFAULT_K1 = 0.05;
	public static final double DEFAULT_K2 = 0.01;
	public static final double DEFAULT_SCALE = 1.00;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static VrConfig instance;

	private boolean enabled = DEFAULT_ENABLED;
	private double ipd = DEFAULT_IPD;
	private double k1 = DEFAULT_K1;
	private double k2 = DEFAULT_K2;
	private double scale = DEFAULT_SCALE;

	private VrConfig() {
	}

	// ------------------------------------------------------------------
	// Загрузка/сохранение
	// ------------------------------------------------------------------

	public static VrConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(CardboardVrSbs.CONFIG_FILE_NAME);
	}

	public static VrConfig load() {
		Path path = configPath();
		VrConfig config = new VrConfig();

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
			CardboardVrSbs.LOGGER.warn("Не удалось прочитать {} — используются настройки по умолчанию", path, e);
		}

		config.normalize();
		return config;
	}

	public void save() {
		Path path = configPath();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this.toJson(), writer);
			}
		} catch (IOException e) {
			CardboardVrSbs.LOGGER.error("Не удалось сохранить {}", path, e);
		}
	}

	private void readJson(JsonObject root) {
		// Формат конфига младше 3 (версии до 1.3.0): другие единицы IPD
		// и масштаба, старые значения ломают картинку — сбрасываем всё
		// к значениям по умолчанию и переписываем файл в новом формате.
		JsonElement versionElement = root.get("configVersion");
		if (versionElement == null || !versionElement.isJsonPrimitive()
				|| !versionElement.getAsJsonPrimitive().isNumber()
				|| versionElement.getAsInt() < 3) {
			CardboardVrSbs.LOGGER.warn("Старый формат конфига — настройки сброшены к значениям по умолчанию");
			this.resetToDefaults();
			return;
		}
		this.enabled = readBoolean(root, "enabled", this.enabled);
		this.ipd = readDouble(root, "ipd", this.ipd);
		this.k1 = readDouble(root, "k1", this.k1);
		this.k2 = readDouble(root, "k2", this.k2);
		this.scale = readDouble(root, "scale", this.scale);
	}

	private JsonObject toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("configVersion", 3);
		root.addProperty("enabled", this.enabled);
		root.addProperty("ipd", this.ipd);
		root.addProperty("k1", this.k1);
		root.addProperty("k2", this.k2);
		root.addProperty("scale", this.scale);
		return root;
	}

	private static boolean readBoolean(JsonObject root, String key, boolean fallback) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			return fallback;
		}
		return element.getAsBoolean();
	}

	private static double readDouble(JsonObject root, String key, double fallback) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			return fallback;
		}
		return element.getAsDouble();
	}

	private void normalize() {
		this.ipd = clamp(this.ipd, IPD_MIN, IPD_MAX);
		this.k1 = clamp(this.k1, K_MIN, K_MAX);
		this.k2 = clamp(this.k2, K_MIN, K_MAX);
		this.scale = clamp(this.scale, SCALE_MIN, SCALE_MAX);
	}

	public static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}

	/** Сброс всех настроек к значениям по умолчанию (включая включение). */
	public void resetToDefaults() {
		this.enabled = DEFAULT_ENABLED;
		this.ipd = DEFAULT_IPD;
		this.k1 = DEFAULT_K1;
		this.k2 = DEFAULT_K2;
		this.scale = DEFAULT_SCALE;
		this.save();
	}

	// ------------------------------------------------------------------
	// Вкл/выкл
	// ------------------------------------------------------------------

	public boolean isEnabled() {
		return this.enabled;
	}

	public boolean toggleEnabled() {
		this.enabled = !this.enabled;
		this.save();
		return this.enabled;
	}

	// ------------------------------------------------------------------
	// Параметры линз
	// ------------------------------------------------------------------

	/** Сдвиг центров глаз, по-глазные NDC единицы (−0.8..0.8). */
	public double ipd() {
		return this.ipd;
	}

	public double k1() {
		return this.k1;
	}

	public double k2() {
		return this.k2;
	}

	public double scale() {
		return this.scale;
	}

	public void setIpd(double value) {
		this.ipd = clamp(value, IPD_MIN, IPD_MAX);
		this.save();
	}

	public void setK1(double value) {
		this.k1 = clamp(value, K_MIN, K_MAX);
		this.save();
	}

	public void setK2(double value) {
		this.k2 = clamp(value, K_MIN, K_MAX);
		this.save();
	}

	public void setScale(double value) {
		this.scale = clamp(value, SCALE_MIN, SCALE_MAX);
		this.save();
	}
}
