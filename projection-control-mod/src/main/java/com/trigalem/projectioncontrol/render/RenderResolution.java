package com.trigalem.projectioncontrol.render;

import com.trigalem.projectioncontrol.CustomSizeConfig;
import com.trigalem.projectioncontrol.StretchState;

import net.minecraft.client.renderer.state.WindowRenderState;

/**
 * Снижение разрешения рендера.
 *
 * <h2>Почему прежняя схема давала «второй экран в экране»</h2>
 * <p>В 26.3 кадр на экран выводит {@code GlCommandEncoder.presentTexture}:</p>
 * <pre>
 *   int destY      = swapchainHeight - textureView.getHeight(0);
 *   int copyWidth  = min(swapchainWidth, textureView.getWidth(0));
 *   int copyHeight = min(swapchainHeight, textureView.getHeight(0));
 *   blitFrameBuffers(drawFbo, 0, 0, 0, copyWidth, copyHeight,
 *                    0, destY, copyWidth, copyHeight + destY, GL_NEAREST);
 * </pre>
 * <p>То есть кадр <b>не растягивается</b> на окно: он копируется один к одному
 * пиксель в пиксель и прижимается к <b>низу</b> окна ({@code NEAREST}, без
 * масштабирования). Как только мы делали кадр меньше окна, вокруг него
 * оставалась незаполненная область, а сам кадр висел полосой у нижнего края —
 * визуально это и есть «экран в экране».</p>
 *
 * <p>Уменьшать {@code windowRenderState.width/height} нельзя в принципе: размер
 * кадра обязан совпадать с размером поверхности окна. Поэтому здесь
 * <b>размеры кадра не меняются вообще</b>, ни на пиксель.</p>
 *
 * <h2>Что уменьшается вместо этого</h2>
 * <p>Дальность прорисовки — главный потребитель ресурсов GPU (и самая заметная
 * нагрузка на Adreno 610). Коэффициент КВАДРАТИЧНО меняет площадь: {@code 0.70}
 * — это примерно половина блоков в кадре и заметный рост FPS, при этом картинка
 * остаётся целой, без обрезков и «окна в окне».</p>
 *
 * <p>Значение применяется на копии, которую видит рендер кадра
 * ({@code gameRenderState.optionsRenderState.renderDistance}), поэтому:</p>
 * <ul>
 *   <li>ползунок действует сразу, без перезагрузки мира;</li>
 *   <li>реальная настройка графики в {@code options.txt} не портится;</li>
 *   <li>выключили мод — вернулась прежняя дальность.</li>
 * </ul>
 */
public final class RenderResolution {
	private RenderResolution() {
	}

	/** Активно ли снижение. */
	public static boolean active() {
		return StretchState.isEnabled()
				&& CustomSizeConfig.get().getRenderScale() < 0.999f;
	}

	/** Коэффициент (0.50..1.00), 1.00 — без изменений. */
	public static float scale() {
		return CustomSizeConfig.get().getRenderScale();
	}

	/**
	 * Основная точка: уменьшает дальность в копии состояния для текущего кадра.
	 *
	 * @param gameRenderState состояние кадра ({@code GameRenderer.gameRenderState()})
	 */
	public static void applyToFrameState(net.minecraft.client.renderer.state.GameRenderState gameRenderState) {
		if (!active() || gameRenderState == null) {
			return;
		}
		float factor = scale();
		if (factor >= 0.999f) {
			return;
		}

		int original = gameRenderState.optionsRenderState.renderDistance;
		if (original <= 2) {
			return;
		}

		// Клампим снизу: меньше 2 чанков — мир не прогружается и играть нельзя.
		int reduced = Math.max(2, Math.round(original * factor));
		if (reduced >= original) {
			return;
		}

		gameRenderState.optionsRenderState.renderDistance = reduced;
	}

	/**
	 * Прежняя точка входа: размеры кадра НЕ меняются.
	 *
	 * <p>Оставлена, чтобы миксин не ссылался на удалённый метод, но ничего не
	 * делает: именно изменение этих полей и давало «экран в экране», потому что
	 * {@code presentTexture} блитит кадр 1:1 к нижнему краю поверхности.</p>
	 */
	public static void applyToWindowState(WindowRenderState state) {
		// Намеренно пусто. См. javadoc класса.
	}
}
