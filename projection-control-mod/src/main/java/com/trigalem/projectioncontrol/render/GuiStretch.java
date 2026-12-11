package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3x2fStack;

/**
 * Вся математика слоя «Интерфейс» в одном месте.
 *
 * <h2>Модель</h2>
 * <p>Интерфейс Minecraft живёт в координатах {@code [0..W] x [0..H]}
 * ({@code W,H = window.getGuiScaledWidth/Height()}). Каждый элемент
 * (хотбар, прицел, кнопка, слот, текст) — это вершины в этих координатах,
 * которые проходят через 2D-позу кадра, а затем через ортопроекцию GUI.</p>
 *
 * <p>Растяжение интерфейса = домножить позу на масштаб {@code (sx, sy)}
 * <b>вокруг центра экрана</b>:</p>
 * <pre>
 *   pose ·= translate(W/2, H/2) · scale(sx, sy) · translate(-W/2, -H/2)
 * </pre>
 *
 * <p>Почему вокруг центра: прицел и хотбар остаются точно по центру, меню
 * растягиваются симметрично и не уезжают за край, а «растяжка» выглядит как
 * классическое растянутое изображение, а не как сдвиг вправо.</p>
 *
 * <h2>Почему мышь попадает точно</h2>
 * <p>Клик приходит в экранных координатах. Мы переводим его <b>обратным</b>
 * преобразованием в пространство, где реально лежат кнопки:</p>
 * <pre>
 *   logical = center + (mouse - center) / s
 * </pre>
 * <p>Это ровно обратная функция к той, которой элементы были пересобраны в позе,
 * поэтому {@code isMouseOver(mouseX, mouseY)} попадает по кнопке при любом
 * значении ползунков (см. {@code MouseHandlerMixin}).</p>
 *
 * <h2>Почему обрезка (scissor) корректна</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.enableScissor(...)} сразу применяет позу
 * к прямоугольнику обрезки ({@code transformAxisAligned(this.pose)}) и кладёт его
 * в render-state рядом с вершинами. Значит поза действует на геометрию и на
 * обрезку одинаково — отдельный пересчёт не нужен, обрезка «следует» за
 * растяжением автоматически.</p>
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

	/** Активен ли слой интерфейса. */
	public static boolean active() {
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

	/** Применяет растяжение вокруг центра к 2D-позе. Парный {@link #popPose}. */
	public static void pushPose(Matrix3x2fStack pose, float width, float height) {
		float cx = width / 2.0f;
		float cy = height / 2.0f;
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.scale(scaleX(), scaleY());
		pose.translate(-cx, -cy);
	}

	/** Снимает позу, добавленную в {@link #pushPose}. */
	public static void popPose(Matrix3x2fStack pose) {
		pose.popMatrix();
	}

	/**
	 * Экранная X-координата (в единицах GUI) -> логическая координата кнопок.
	 * Обратное преобразование к {@link #pushPose}.
	 */
	public static double toLogicalX(double guiX) {
		if (!active()) {
			return guiX;
		}
		float center = guiWidth() / 2.0f;
		return center + (guiX - center) / scaleX();
	}

	/**
	 * Экранная Y-координата (в единицах GUI) -> логическая координата кнопок.
	 */
	public static double toLogicalY(double guiY) {
		if (!active()) {
			return guiY;
		}
		float center = guiHeight() / 2.0f;
		return center + (guiY - center) / scaleY();
	}
}
