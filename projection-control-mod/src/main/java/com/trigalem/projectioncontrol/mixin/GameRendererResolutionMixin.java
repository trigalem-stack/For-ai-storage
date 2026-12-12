package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.RenderResolution;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Снижение нагрузки на GPU — точка входа.
 *
 * <h2>Почему цель сменилась с {@code extractWindow} на {@code extractOptions}</h2>
 * <p>Раньше здесь уменьшался {@code windowRenderState.width/height}. Это давало
 * «второй экран в экране»: {@code GlCommandEncoder.presentTexture} копирует кадр
 * на поверхность <b>без масштабирования</b> и прижимает к нижнему краю
 * ({@code destY = swapchainHeight - textureHeight}), поэтому всё, что меньше
 * окна, висит полосой внизу, а остальное остаётся пустым. Подробности — в
 * javadoc {@link RenderResolution}.</p>
 *
 * <p>Теперь размеры кадра не трогаются вообще. После {@code extractOptions}
 * (там заполняется {@code optionsRenderState.renderDistance}) мы уменьшаем
 * дальность прорисовки в копии состояния для кадра — это и есть реальный рычаг
 * FPS на слабом GPU. Настройка в {@code options.txt} не меняется, эффект
 * действует сразу, без перезагрузки мира.</p>
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererResolutionMixin {

	@Inject(method = "extractOptions", at = @At("RETURN"))
	private void customsize$applyRenderLoad(CallbackInfo ci) {
		GameRenderer self = (GameRenderer) (Object) this;
		RenderResolution.applyToFrameState(self.gameRenderState());
	}
}
