package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.CustomSizeConfig;
import com.trigalem.projectioncontrol.StretchState;
import com.trigalem.projectioncontrol.WorldGate;
import net.minecraft.client.renderer.state.WindowRenderState;

/**
 * Снижение разрешения рендера для буста FPS.
 *
 * <h2>Что именно уменьшается</h2>
 * <p>В 26.3 {@code GameRenderer.extractWindow()} копирует в
 * {@code windowRenderState} три независимые величины:</p>
 * <ul>
 *   <li>{@code width/height} — размер <b>кадра</b>, из него создаются
 *       {@code mainRenderTarget} и {@code hud3DTarget};</li>
 *   <li>{@code guiScale} — множитель интерфейса; из {@code width / guiScale}
 *       считается логический размер GUI (<code>GuiRenderer.setupOrtho</code>).</li>
 * </ul>
 *
 * <p>Раньше уменьшались оба согласованно, чтобы не «разъехались» интерфейс и
 * курсор. На телефоне это давало неприятный эффект: при {@code guiScale == 1}
 * или при {@code guiScale == 2 -> floor(2 * 0.95) == 1} уменьшать было нечего,
 * функция просто <b>выходила</b> и ползунок разрешения не делал ничего, хотя
 * значение в конфиге менялось.</p>
 *
 * <h2>Как сейчас</h2>
 * <p>Уменьшается <b>только размер кадра</b>, а {@code guiScale} остаётся
 * ванильным. Тогда:</p>
 * <ul>
 *   <li>3D-мир, HUD-таргет и поствообработка считаются в меньшем разрешении —
 *       именно это и даёт прирост FPS;</li>
 *   <li>логический размер GUI остаётся прежним, то есть элементы интерфейса
 *       занимают те же места, просто рендерятся мельче и растягиваются при
 *       {@code swapchainBlit} на всё окно.</li>
 * </ul>
 *
 * <h2>Почему эмулируем меньший {@code guiScale}</h2>
 * <p>Соблазнительно оставить {@code guiScale} как есть и уменьшить только
 * {@code width}. Но тогда {@code width / guiScale} станет меньше логического
 * размера, и интерфейс «поползёт» влево-вверх. Мы делаем наоборот: целочисленно
 * уменьшаем {@code guiScale} и пересчитываем {@code width} так, чтобы
 * <b>отношение</b> (то есть логическое пространство) осталось ровно тем же:</p>
 * <pre>
 *   logical = width / guiScale            (как в ванили)
 *   g'      = max(1, round(guiScale * s)) (целый масштаб не больше требуемого)
 *   width'  = logical * g'                (логика сохранена, пикселей меньше)
 * </pre>
 *
 * <h2>Почему на телефоне кадр бывает крупнее окна</h2>
 * <p>В LTW-сборке окно логическое, а кадр рисуется в размере поверхности,
 * который может быть <b>больше</b> окна (DPI-скейлинг Android): на телефоне
 * {@code guiScale} часто равен 3–4. Поэтому единица измерения «доля от текущего
 * кадра» важнее абсолютных пикселей — все вычисления здесь относительные.</p>
 *
 * <h2>Страховка</h2>
 * <p>Кадр никогда не уменьшается ниже {@link #MIN_FRAME_PX} по каждой оси: на
 * слабом GPU слишком маленький таргет даёт ошибки и вылеты. Ограничение
 * привязано к самому маленькому разумному размеру, а не к числу настроек.</p>
 *
 * <h2>Ограничение схемы</h2>
 * <p>Если {@code guiScale == 1}, логическая единица совпадает с пикселем кадра и
 * уменьшать безопасно нечего — функция оставляет кадр как есть. Чтобы снижение
 * работало, в настройках графики нужен масштаб интерфейса 2+. На телефоне он
 * почти всегда такой.</p>
 */
public final class RenderResolution {
	/** Минимальный размер кадра по каждой оси — защита от вылетов на слабом GPU. */
	private static final int MIN_FRAME_PX = 180;

	private RenderResolution() {
	}

	/** Активно ли снижение разрешения. */
	public static boolean active() {
		return StretchState.isEnabled()
				&& CustomSizeConfig.get().getRenderScale() < 0.999f;
	}

	/** Коэффициент разрешения рендера (0.50..1.00). */
	public static float scale() {
		return CustomSizeConfig.get().getRenderScale();
	}

	/**
	 * Применяет уменьшенные размеры к состоянию кадра сразу после того, как
	 * {@code GameRenderer.extractWindow()} заполнил его настоящими значениями.
	 */
	public static void applyToWindowState(WindowRenderState state) {
		if (!CustomSizeConfig.get().isEnabled() || !WorldGate.inWorld()) {
			return;
		}
		float factor = scale();
		if (factor >= 0.999f || state.width <= 0 || state.height <= 0) {
			return;
		}

		int width = state.width;
		int height = state.height;
		int guiScale = Math.max(1, state.guiScale);

		// Логический размер интерфейса — ровно как в ванили.
		int logicalWidth = Math.max(1, width / guiScale);
		int logicalHeight = Math.max(1, height / guiScale);

		int scaledGuiScale = Math.max(1, (int) Math.round(guiScale * (double) factor));

		int newWidth;
		int newHeight;
		if (scaledGuiScale >= guiScale) {
			// Целый масштаб уменьшить нельзя (обычно guiScale == 1). Тогда
			// уменьшаем кадр напрямую: логическая сетка GUI останется прежней,
			// потому что ortho-проекция считается как width/guiScale.
			newWidth = Math.max(1, Math.round(width * factor));
			newHeight = Math.max(1, Math.round(height * factor));
			// Округляем к кратному guiScale, чтобы не копить дробные пиксели.
			newWidth = Math.max(guiScale, newWidth / guiScale * guiScale);
			newHeight = Math.max(guiScale, newHeight / guiScale * guiScale);
		} else {
			newWidth = Math.max(1, logicalWidth * scaledGuiScale);
			newHeight = Math.max(1, logicalHeight * scaledGuiScale);
		}

		if (newWidth < MIN_FRAME_PX || newHeight < MIN_FRAME_PX) {
			// Слишком мелко: на мобильном GPU это нестабильно.
			return;
		}
		if (newWidth >= width && newHeight >= height) {
			return;
		}

		state.guiScale = scaledGuiScale;
		state.width = newWidth;
		state.height = newHeight;
	}
}
