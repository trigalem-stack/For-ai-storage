package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.ProjectionControlConfig;
import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.renderer.state.WindowRenderState;

/**
 * Снижение разрешения рендера для буста FPS.
 *
 * <h2>Почему так, а не «через Window»</h2>
 * <p>В 26.3 единица GUI-пространства считается как
 * {@code windowRenderState.width / windowRenderState.guiScale}
 * (см. {@code GuiRenderer}: {@code guiProjection.setupOrtho(...)}), а координаты
 * мыши — как {@code x * window.getGuiScaledWidth() / window.getScreenWidth()}.
 * Если уменьшать только размер таргета, эти две величины разойдутся и
 * интерфейс «поедет» относительно курсора.</p>
 *
 * <p>Поэтому уменьшаем <b>пару</b> согласованно:</p>
 * <ul>
 *   <li>{@code guiScale' = max(1, floor(guiScale * scale))}</li>
 *   <li>{@code width' = logicalWidth * guiScale'}, где
 *       {@code logicalWidth = width / guiScale} — неизменный логический размер
 *       интерфейса</li>
 * </ul>
 * <p>Тогда {@code width' / guiScale' == width / guiScale} с точностью до пикселя:
 * HUD, меню и курсор остаются в одном пространстве, а рендерится всё в меньшем
 * кадре, который затем растягивается на окно при {@code swapchainBlit}.</p>
 *
 * <p>При {@code guiScale == 1} уменьшать нечего (логическая единица совпадает с
 * пикселем кадра) — коэффициент в этом случае не применяется, о чём написано в
 * подсказке настройки.</p>
 */
public final class RenderResolution {
	private RenderResolution() {
	}

	/** Активно ли снижение разрешения. */
	public static boolean active() {
		return StretchState.isEnabled()
				&& ProjectionControlConfig.get().getRenderScale() < 0.999f;
	}

	/** Коэффициент разрешения рендера (0.50..1.00). */
	public static float scale() {
		return ProjectionControlConfig.get().getRenderScale();
	}

	/**
	 * Применяет уменьшенные размеры к состоянию кадра сразу после того, как
	 * {@code GameRenderer.extractWindow()} заполнил его настоящими значениями.
	 */
	public static void applyToWindowState(WindowRenderState state) {
		if (!active() || state.guiScale <= 1 || state.width <= 0 || state.height <= 0) {
			return;
		}

		int logicalWidth = Math.max(1, state.width / state.guiScale);
		int logicalHeight = Math.max(1, state.height / state.guiScale);

		int scaledGuiScale = Math.max(1, (int) Math.floor(state.guiScale * scale()));
		if (scaledGuiScale >= state.guiScale) {
			// Уже минимальный масштаб: снижать разрешение нельзя без разъезда GUI.
			return;
		}

		state.guiScale = scaledGuiScale;
		state.width = logicalWidth * scaledGuiScale;
		state.height = logicalHeight * scaledGuiScale;
	}
}
