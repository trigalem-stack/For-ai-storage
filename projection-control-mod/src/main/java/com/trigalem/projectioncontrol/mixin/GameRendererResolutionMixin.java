package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.RenderResolution;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Разрешение рендера (буст FPS) — точка входа.
 *
 * <p>В 26.3 {@code GameRenderer.extractWindow()} переписывает
 * {@code gameRenderState.windowRenderState} настоящими размерами окна и
 * масштабом GUI, а {@code GameRenderer.render()} создаёт таргеты ровно этого
 * размера. Правим состояние сразу после извлечения: дальше весь кадр
 * (main target, hud3D, постобработка и GUI-проекция) строится уже уменьшенным,
 * а {@code Minecraft.swapchainBlit} растягивает результат на всё окно.</p>
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererResolutionMixin {
	@Inject(method = "extractWindow", at = @At("RETURN"))
	private void projectioncontrol$applyRenderResolution(CallbackInfo ci) {
		GameRenderer self = (GameRenderer) (Object) this;
		RenderResolution.applyToWindowState(self.gameRenderState().windowRenderState);
	}
}
