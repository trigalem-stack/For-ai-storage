package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.ProjectionControlConfig;
import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.renderer.state.WindowRenderState;

/**
 * Снижение разрешения рендера для буста FPS.
 *
 * <h2>Как это работает в 26.3</h2>
 * <p>Игра рисует кадр в {@code GameRenderer.mainRenderTarget}, а затем
 * {@code Minecraft} на шаге {@code swapchainBlit} растягивает его на окно и
 * делает {@code present}. Значит, чтобы уменьшить разрешение рендера, достаточно
 * уменьшить размер offscreen-таргета: картинка всё равно заполнит окно.</p>
 *
 * <h2>Что делает мод</h2>
 * <ol>
 *   <li>подменяет {@code GameRenderState.windowRenderState.width/height} на
 *       {@code window * renderScale} <b>до</b> проверки размеров в
 *       {@code GameRenderer.render()} — таргеты создаются меньшего размера;</li>
 *   <li>тем же коэффициентом подменяет {@code Window.getGuiScaledWidth/Height}
 *       и {@code guiScale}, чтобы интерфейс остался прежним по размеру:
 *       GUI-координаты считаются от логического размера кадра, и без этой
 *       поправки HUD «разъехался» бы при пониженном разрешении;</li>
 *   <li>в конце кадра возвращает настоящие значения окна, поэтому ввод,
 *       скриншоты и меню настроек продолжают считать от реального размера.</li>
 * </ol>
 *
 * <p>При {@code renderScale = 1.00} не подменяется ничего — поведение ванильное.</p>
 */
public final class RenderResolution {
	private RenderResolution() {
	}

	/** Активно ли снижение разрешения (мод включён и значение меньше 1.00). */
	public static boolean active() {
		return StretchState.isEnabled()
				&& ProjectionControlConfig.get().getRenderScale() < 0.999f;
	}

	/** Коэффициент разрешения рендера. */
	public static float scale() {
		return ProjectionControlConfig.get().getRenderScale();
	}

	/**
	 * Уменьшенный размер offscreen-таргета (в пикселях кадра).
	 * Вызывается из {@code GameRenderer.render()} перед проверкой размеров.
	 */
	public static void applyTargetSize(WindowRenderState window) {
		if (!active()) {
			return;
		}
		float scale = scale();
		window.width = Math.max(1, Math.round(window.width * scale));
		window.height = Math.max(1, Math.round(window.height * scale));
	}

	/** Логический размер интерфейса: пропорционально уменьшенному таргету. */
	public static double scaledDimension(double realValue) {
		return active() ? realValue * scale() : realValue;
	}

	/** GUI-масштаб, соответствующий уменьшенному таргету. */
	public static int scaledGuiScale(int realGuiScale) {
		if (!active()) {
			return realGuiScale;
		}
		return Math.max(1, Math.round(realGuiScale * scale()));
	}

	/**
	 * Возвращает {@code windowRenderState} настоящие размеры окна.
	 * Нужно, чтобы после выключения настройки таргет вернулся к полному размеру,
	 * и чтобы интерфейс кадра строился в том же пространстве.
	 */
	public static void restoreTargetSize(WindowRenderState window, int realWidth, int realHeight) {
		window.width = realWidth;
		window.height = realHeight;
	}
}
