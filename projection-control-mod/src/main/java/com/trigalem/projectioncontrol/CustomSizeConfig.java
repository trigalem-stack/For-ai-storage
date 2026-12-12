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
 * Состояние мода и все коэффициенты растяжения.
 *
 * <p>Слои и настройки:</p>
 * <ul>
 *   <li><b>Мир</b> — X/Y проекции камеры;</li>
 *   <li><b>Интерфейс</b> — X/Y всего HUD и меню;</li>
 *   <li><b>Прицел (перекрестие)</b> — X/Y, отдельная настройка;</li>
 *   <li><b>Предмет / главная рука</b> — X/Y;</li>
 *   <li><b>Вторая рука (offhand)</b> — X/Y, отдельная настройка;</li>
 *   <li><b>Голая рука</b> — X/Y: рука без предмета в главной руке;</li>
 *   <li><b>Разрешение рендера</b> — 0.50..1.00 для поднятия FPS.</li>
 * </ul>
 *
 * <p>Всё автоматически пишется в {@code config/custom-size.json}.</p>
 */
public final class CustomSizeConfig {
	/** Диапазон коэффициентов растяжения. */
	public static final float MIN = 0.50f;
	public static final float MAX = 2.00f;
	/** Шаг ползунка. */
	public static final float STEP = 0.01f;

	/** Диапазон разрешения рендера. */
	public static final float RENDER_MIN = 0.50f;
	public static final float RENDER_MAX = 1.00f;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static CustomSizeConfig instance;

	// ------------------------------------------------------------------
	// Состояние
	// ------------------------------------------------------------------

	private boolean enabled = true;

	/** Слой 1: игровой мир (проекция камеры). */
	private float worldX = 1.00f;
	private float worldY = 1.00f;

	/** Слой 2: весь интерфейс. */
	private float guiX = 1.00f;
	private float guiY = 1.00f;

	/** Слой 2b: прицел (перекрестие) отдельно от остального интерфейса. */
	private float crosshairX = 1.00f;
	private float crosshairY = 1.00f;

	/** Слой 3a: предмет в главной руке и сама главная рука с предметом. */
	private float handX = 1.00f;
	private float handY = 1.00f;

	/** Слой 3b: предмет в второй руке (offhand). */
	private float offhandX = 1.00f;
	private float offhandY = 1.00f;

	/** Слой 3c: голая рука (пустая главная рука). */
	private float bareHandX = 1.00f;
	private float bareHandY = 1.00f;

	/** Разрешение рендера: 1.00 — нативное, меньше — больше FPS. */
	private float renderScale = 1.00f;

	// ------------------------------------------------------------------
	// Загрузка/сохранение
	// ------------------------------------------------------------------

	public static CustomSizeConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(CustomSize.CONFIG_FILE_NAME);
	}

	public static CustomSizeConfig load() {
		Path path = configPath();
		CustomSizeConfig config = new CustomSizeConfig();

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
			CustomSize.LOGGER.warn("Не удалось прочитать {} — используются настройки по умолчанию", path, e);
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
			CustomSize.LOGGER.error("Не удалось сохранить {}", path, e);
		}
	}

	private void readJson(JsonObject root) {
		this.enabled = readBoolean(root, "enabled", this.enabled);
		this.worldX = readFloat(root, "worldX", this.worldX);
		this.worldY = readFloat(root, "worldY", this.worldY);
		this.guiX = readFloat(root, "guiX", this.guiX);
		this.guiY = readFloat(root, "guiY", this.guiY);
		this.crosshairX = readFloat(root, "crosshairX", this.crosshairX);
		this.crosshairY = readFloat(root, "crosshairY", this.crosshairY);
		this.handX = readFloat(root, "handX", this.handX);
		this.handY = readFloat(root, "handY", this.handY);
		this.offhandX = readFloat(root, "offhandX", this.offhandX);
		this.offhandY = readFloat(root, "offhandY", this.offhandY);
		this.bareHandX = readFloat(root, "bareHandX", this.bareHandX);
		this.bareHandY = readFloat(root, "bareHandY", this.bareHandY);
		this.renderScale = readFloat(root, "renderScale", this.renderScale);
	}

	private JsonObject toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("enabled", this.enabled);
		root.addProperty("worldX", this.worldX);
		root.addProperty("worldY", this.worldY);
		root.addProperty("guiX", this.guiX);
		root.addProperty("guiY", this.guiY);
		root.addProperty("crosshairX", this.crosshairX);
		root.addProperty("crosshairY", this.crosshairY);
		root.addProperty("handX", this.handX);
		root.addProperty("handY", this.handY);
		root.addProperty("offhandX", this.offhandX);
		root.addProperty("offhandY", this.offhandY);
		root.addProperty("bareHandX", this.bareHandX);
		root.addProperty("bareHandY", this.bareHandY);
		root.addProperty("renderScale", this.renderScale);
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
	// Вкл/выкл
	// ------------------------------------------------------------------

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public boolean toggleEnabled() {
		this.enabled = !this.enabled;
		this.save();
		return this.enabled;
	}

	// ------------------------------------------------------------------
	// Мир
	// ------------------------------------------------------------------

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

	// ------------------------------------------------------------------
	// Интерфейс
	// ------------------------------------------------------------------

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

	// ------------------------------------------------------------------
	// Прицел
	// ------------------------------------------------------------------

	public float getCrosshairX() {
		return this.crosshairX;
	}

	public void setCrosshairX(float value) {
		this.crosshairX = clamp(value);
	}

	public float getCrosshairY() {
		return this.crosshairY;
	}

	public void setCrosshairY(float value) {
		this.crosshairY = clamp(value);
	}

	// ------------------------------------------------------------------
	// Главная рука / предмет
	// ------------------------------------------------------------------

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

	// ------------------------------------------------------------------
	// Вторая рука
	// ------------------------------------------------------------------

	public float getOffhandX() {
		return this.offhandX;
	}

	public void setOffhandX(float value) {
		this.offhandX = clamp(value);
	}

	public float getOffhandY() {
		return this.offhandY;
	}

	public void setOffhandY(float value) {
		this.offhandY = clamp(value);
	}

	// ------------------------------------------------------------------
	// Голая рука
	// ------------------------------------------------------------------

	public float getBareHandX() {
		return this.bareHandX;
	}

	public void setBareHandX(float value) {
		this.bareHandX = clamp(value);
	}

	public float getBareHandY() {
		return this.bareHandY;
	}

	public void setBareHandY(float value) {
		this.bareHandY = clamp(value);
	}

	// ------------------------------------------------------------------
	// Разрешение рендера
	// ------------------------------------------------------------------

	public float getRenderScale() {
		return this.renderScale;
	}

	public void setRenderScale(float value) {
		this.renderScale = clampRender(value);
	}

	/** Стабильная версия без округления до шага 0.01 — для сравнения и расчёта. */
	public static float clampRender(float value) {
		// Округляем к шагу 0.05 и приводим к сетке с допуском (0.1e-4), иначе
		// float-погрешность даёт 0.9500001 и сравнение с 1.00 ведёт себя странно.
		float stepped = Math.round(value / 0.05f) * 0.05f;
		stepped = Math.round(stepped * 100.0f) / 100.0f;
		if (stepped < RENDER_MIN) {
			return RENDER_MIN;
		}
		if (stepped > RENDER_MAX) {
			return RENDER_MAX;
		}
		return stepped;
	}

	// ------------------------------------------------------------------
	// Пресеты
	// ------------------------------------------------------------------

	/**
	 * Пресет соотношения сторон.
	 *
	 * <h2>Как считается</h2>
	 * <p>Пресет задаётся парой чисел {@code (aspectX, aspectY)} — это и есть
	 * желаемое соотношение сторон кадра, например {@code 4:3} = {@code (4, 3)}.
	 * Ванильное соотношение — {@code 16:9}. Растяжение по осям получается
	 * отношением:</p>
	 * <pre>
	 *   sx = (aspectX / aspectY) / (16 / 9)
	 *   sy = 1.0
	 * </pre>
	 * <p>То есть «4:3 растянутый» — это {@code sx = (4/3)/(16/9) = 0.75}:
	 * картинка сжимается по ширине ровно настолько, чтобы кадр 16:9 выглядел как
	 * 4:3. Прежняя версия вместо этого подставляла «сырые» числа и давала
	 * неверные значения (например {@code 1.33} вместо {@code 0.75}).</p>
	 *
	 * <p>Для «1:1» ({@code (1, 1)}) получается {@code sx = (1/1)/(16/9) = 0.5625}
	 * — именно это и делает кадр квадратным.</p>
	 *
	 * @param aspectX ширина желаемого соотношения (например 4)
	 * @param aspectY высота желаемого соотношения (например 3)
	 * @param reset   {@code true} — «Сброс» (всё в 1.00, то есть ванильные 16:9)
	 */
	public void applyPreset(float aspectX, float aspectY, boolean reset) {
		if (reset) {
			this.setWorldX(1.0f);
			this.setWorldY(1.0f);
			this.setGuiX(1.0f);
			this.setGuiY(1.0f);
			this.setCrosshairX(1.0f);
			this.setCrosshairY(1.0f);
			this.setHandX(1.0f);
			this.setHandY(1.0f);
			this.setOffhandX(1.0f);
			this.setOffhandY(1.0f);
			this.setBareHandX(1.0f);
			this.setBareHandY(1.0f);
			return;
		}

		float[] scale = aspectToScales(aspectX, aspectY);
		this.applyScale(scale[0], scale[1]);
	}

	/**
	 * Коэффициенты {@code (sx, sy)} для желаемого соотношения сторон.
	 *
	 * <p>Ванильное соотношение — 16:9, поэтому «идеальные» коэффициенты это
	 * {@code sx = (ax/ay)/(16/9)}, {@code sy = 1}. Но ползунки ограничены
	 * {@code 0.50..2.00}, а для узких соотношений (например 9:16) нужный
	 * {@code sx} выходит за границу. Тогда остаток переносится в {@code sy}:
	 * {@code sy = 0.50 / sx_raw} — итоговое соотношение остаётся тем же
	 * (произведение масштабов не меняется), а значения остаются в допустимом
	 * диапазоне.</p>
	 */
	public static float[] aspectToScales(float aspectX, float aspectY) {
		float vanilla = 16.0f / 9.0f;
		float wanted = aspectY > 0.0f ? aspectX / aspectY : vanilla;

		// Идеальные коэффициенты: масштабируем только X.
		float sx = wanted / vanilla;
		float sy = 1.0f;

		// Если вышли за диапазон ползунков — переносим остаток в другую ось так,
		// чтобы произведение (а значит и соотношение сторон) не изменилось.
		if (sx < MIN) {
			float needed = sx / MIN;   // < 1: не хватило по X
			sx = MIN;
			sy = Math.min(MAX, 1.0f / needed);
		} else if (sx > MAX) {
			sy = Math.max(MIN, MAX / sx);
			sx = MAX;
		}

		return new float[] {clamp(sx), clamp(sy)};
	}

	private void applyScale(float sx, float sy) {
		this.setWorldX(sx);
		this.setWorldY(sy);
		this.setGuiX(sx);
		this.setGuiY(sy);
		this.setHandX(sx);
		this.setHandY(sy);
		this.setOffhandX(sx);
		this.setOffhandY(sy);
		this.setBareHandX(sx);
		this.setBareHandY(sy);
		// Прицел не искажаем: перекрестие должно оставаться ровным.
		this.setCrosshairX(1.0f);
		this.setCrosshairY(1.0f);
	}

	/**
	 * Коэффициент растяжения по X для желаемого соотношения сторон.
	 * Ванильное соотношение — 16:9.
	 */
	public static float aspectToScaleX(float aspectX, float aspectY) {
		if (aspectY <= 0.0f) {
			return 1.0f;
		}
		float wanted = aspectX / aspectY;
		float vanilla = 16.0f / 9.0f;
		return clamp(wanted / vanilla);
	}

	/** Сбрасывает все коэффициенты растяжения (состояние вкл/выкл не трогает). */
	public void resetAll() {
		this.worldX = 1.0f;
		this.worldY = 1.0f;
		this.guiX = 1.0f;
		this.guiY = 1.0f;
		this.crosshairX = 1.0f;
		this.crosshairY = 1.0f;
		this.handX = 1.0f;
		this.handY = 1.0f;
		this.offhandX = 1.0f;
		this.offhandY = 1.0f;
		this.bareHandX = 1.0f;
		this.bareHandY = 1.0f;
	}

	/** Сброс одного слоя в 1.00 (для кнопки «Сброс» в строке настройки). */
	public void resetLayer(String key) {
		switch (key) {
			case "world" -> {
				this.worldX = 1.0f;
				this.worldY = 1.0f;
			}
			case "gui" -> {
				this.guiX = 1.0f;
				this.guiY = 1.0f;
			}
			case "crosshair" -> {
				this.crosshairX = 1.0f;
				this.crosshairY = 1.0f;
			}
			case "hand" -> {
				this.handX = 1.0f;
				this.handY = 1.0f;
			}
			case "offhand" -> {
				this.offhandX = 1.0f;
				this.offhandY = 1.0f;
			}
			case "bare_hand" -> {
				this.bareHandX = 1.0f;
				this.bareHandY = 1.0f;
			}
			case "render" -> this.renderScale = RENDER_MAX;
			default -> {
				// неизвестный слой — ничего не сбрасываем
			}
		}
		this.save();
	}

	/** Округление до 0.01 и зажим в 0.50..2.00. */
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
		this.crosshairX = clamp(this.crosshairX);
		this.crosshairY = clamp(this.crosshairY);
		this.handX = clamp(this.handX);
		this.handY = clamp(this.handY);
		this.offhandX = clamp(this.offhandX);
		this.offhandY = clamp(this.offhandY);
		this.bareHandX = clamp(this.bareHandX);
		this.bareHandY = clamp(this.bareHandY);
		this.renderScale = clampRender(this.renderScale);
	}
}
