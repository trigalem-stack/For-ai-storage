package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.RenderResolution;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.WindowRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Разрешение рендера (буст FPS) — подмена размеров кадра до проверки
 * {@code resize} в {@code GameRenderer.render()}.
 *
 * <p>В 26.3 там стоит:</p>
 * <pre>
 *   if (windowRenderState.width != this.mainRenderTarget.width || ...) {
 *       this.resize(windowRenderState.width, windowRenderState.height);
 *   }
 * </pre>
 * <p>Перехватываем чтение {@code WindowRenderState.width/height} и, если
 * включено понижение разрешения, отдаём {@code window * renderScale}. Таргеты
 * (main, hud3D, постобработка) создаются меньше — ровно то, что нужно для FPS.</p>
 *
 * <p>Вне этого места все системы читают настоящий размер окна, поэтому ввод,
 * скриншоты и меню работают как обычно.</p>
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererResolutionMixin {
	@Redirect(
			method = "render",
			at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/WindowRenderState;width:I", ordinal = 0))
	private int projectioncontrol$scaledTargetWidth(WindowRenderState window) {
		if (!RenderResolution.active()) {
			return window.width;
		}
		return Math.max(1, Math.round(window.width * RenderResolution.scale()));
	}

	@Redirect(
			method = "render",
			at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/WindowRenderState;height:I", ordinal = 0))
	private int projectioncontrol$scaledTargetHeight(WindowRenderState window) {
		if (!RenderResolution.active()) {
			return window.height;
		}
		return Math.max(1, Math.round(window.height * RenderResolution.scale()));
	}
}
