package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3x2fStack;

/**
 * Вся математика слоя «Интерфейс» в одном месте.
 *
 * <h2>Модель</h2>
 * <p>Интерфейс Minecraft живёт в координатах {@code [0..W] x [0..H]}
 * ({@code W,H = window.getGuiScaledWidth/Height()}). Каждый элемент (хотбар,
 * прицел, кнопка, слот, текст) — вершины в этих координатах, которые проходят
 * через 2D-позу кадра, а затем через ортопроекцию GUI.</p>
 *
 * <p>Растяжение = домножить позу на масштаб {@code (sx, sy)} <b>вокруг центра
 * экрана</b>:</p>
 * <pre>
 *   pose ·= translate(W/2, H/2) · scale(sx, sy) · translate(-W/2, -H/2)
 * </pre>
 * <p>Прицел и хотбар остаются точно по центру, меню растягиваются симметрично и
 * не уезжают за край.</p>
 *
 * <h2>Где именно применяется (и почему не накапливается)</h2>
 * <p>{@code GuiGraphicsExtractor} — объект, в который Hud и экраны «рисуют» кадр
 * интерфейса. За кадр он создаётся несколько раз на одном и том же
 * {@link Matrix3x2fStack}: фон/мир, HUD, экран, оверлеи. Если делать
 * {@code pushMatrix()} в конструкторе и {@code popMatrix()} в чужом методе,
 * баланс теряется и глубина стека растёт с каждым кадром.</p>
 *
 * <p>Поэтому стек заменяется на <b>свою копию</b> ({@link GuiStretchPose}) с уже
 * применённым растяжением: копия живёт один кадр, восстанавливать нечего, и любое
 * количество проходов рисует ровно один и тот же масштаб.</p>
 *
 * <h2>Почему мышь попадает точно</h2>
 * <pre>
 *   logical = center + (mouse - center) / s
 * </pre>
 * <p>Это ровно обратная функция к применяемой позе, поэтому
 * {@code isMouseOver(mouseX, mouseY)} попадает по кнопке при любом значении
 * ползунков.</p>
 *
 * <h2>Почему обрезка (scissor) корректна</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.enableScissor(...)} сразу применяет позу
 * к прямоугольнику обрезки и кладёт его в render-state рядом с вершинами, значит
 * обрезка «следует» за растяжением автоматически.</p>
 */
public final class GuiStretch {
	private GuiStretch() {
	}

	/** Коэффициент растяжения интерфейса по X (1.00, если слой выключен). */
	public static float scaleX() {
		return StretchState.guiX();
	}

	/** Коэффициент растяжения интерфейса по Y (1.00, если слой выключен). */
	public static float scaleY() {
		return StretchState.guiY();
	}

	/**
	 * Активен ли слой интерфейса <b>на текущем экране</b>.
	 *
	 * <p>Помимо самих коэффициентов учитывается тип экрана
	 * ({@link ScreenStretchPolicy}): в меню (ESC, настройки, графика, Mod Menu,
	 * Sodium, меню модов) растяжение снимается, а в игре, в контейнерах и на
	 * экране смерти — работает.</p>
	 *
	 * <p>Значение вычисляется на каждый вызов, состояние не хранится, поэтому
	 * закрытие меню само по себе возвращает растяжение.</p>
	 */
	public static boolean active() {
		return StretchState.isGuiActive() && ScreenStretchPolicy.shouldStretchNow();
	}

	/**
	 * Активен ли слой интерфейса без учёта типа экрана.
	 *
	 * <p>Нужен там, где важно только «включён ли мод и заданы ли
	 * коэффициенты», например при решении, создавать ли копию стека позы.</p>
	 */
	public static boolean stretchEnabled() {
		return StretchState.isGuiActive();
	}

	/** Логическая ширина интерфейса (в единицах GUI). */
	public static float guiWidth() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.getWindow().getGuiScaledWidth();
	}

	/** Логическая высота интерфейса (в единицах GUI). */
	public static float guiHeight() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.getWindow().getGuiScaledHeight();
	}

	/**
	 * Применяет растяжение вокруг центра к начальной позе кадра.
	 *
	 * <p>Вызывается из {@link GuiStretchPose} один раз на копию стека: копия живёт
	 * ровно один кадр, поэтому парный {@code popMatrix()} не нужен.</p>
	 */
	public static void applyToSeed(Matrix3x2fStack seed) {
		float cx = guiWidth() / 2.0f;
		float cy = guiHeight() / 2.0f;
		seed.pushMatrix();
		seed.translate(cx, cy);
		seed.scale(scaleX(), scaleY());
		seed.translate(-cx, -cy);
	}

	/**
	 * Экранная X-координата (в единицах GUI) -> логическая координата кнопок.
	 * Обратное преобразование к применённой позе.
	 */
	public static double toLogicalX(double guiX) {
		if (!active()) {
			return guiX;
		}
		float center = guiWidth() / 2.0f;
		return center + (guiX - center) / scaleX();
	}

	/**
	 * Компенсация позы: снимает растяжение внутри блока.
	 *
	 * <p>Поза кадра уже содержит {@code T(c)·S·T(-c)}. Если поверх неё положить
	 * {@code T(c)·S⁻¹·T(-c)}, произведение даёт единичную матрицу — блок
	 * рисуется 1:1 в настоящих координатах экрана. Это нужно там, где кадр
	 * обязан совпадать с окном: экран настроек (иначе кнопки уезжают за край)
	 * и отладочный экран F3 (текст справа и снизу обрезался).</p>
	 *
	 * <p>Вызовы парные, и {@code popInverse} безопасен при выключенном слое.</p>
	 */
	public static void pushInverse(Matrix3x2fStack pose) {
		pose.pushMatrix();
		if (!active()) {
			return;
		}
		float cx = guiWidth() / 2.0f;
		float cy = guiHeight() / 2.0f;
		pose.translate(cx, cy);
		pose.scale(1.0f / scaleX(), 1.0f / scaleY());
		pose.translate(-cx, -cy);
	}

	/** Снимает {@link #pushInverse(Matrix3x2fStack)}. */
	public static void popInverse(Matrix3x2fStack pose) {
		pose.popMatrix();
	}

	/**
	 * Логическая координата -> координата экрана (прямое преобразование).
	 *
	 * <p>Мышь приходит в экран уже переведённой в логические координаты
	 * ({@code MouseHandlerMixin}). Экран, который рисуется с
	 * {@link #pushInverse(Matrix3x2fStack)}, раскладывает виджеты в настоящих
	 * координатах, поэтому входящую позицию курсора нужно перевести обратно.</p>
	 */
	public static double fromLogicalX(double logicalX) {
		if (!active()) {
			return logicalX;
		}
		float center = guiWidth() / 2.0f;
		return center + (logicalX - center) * scaleX();
	}

	/** Логическая координата -> координата экрана по Y. */
	public static double fromLogicalY(double logicalY) {
		if (!active()) {
			return logicalY;
		}
		float center = guiHeight() / 2.0f;
		return center + (logicalY - center) * scaleY();
	}

	/** Экранная Y-координата -> логическая координата кнопок. */
	public static double toLogicalY(double guiY) {
		if (!active()) {
			return guiY;
		}
		float center = guiHeight() / 2.0f;
		return center + (guiY - center) / scaleY();
	}
}
