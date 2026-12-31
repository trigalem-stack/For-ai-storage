package com.trigalem.cardboardvr.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.trigalem.cardboardvr.VrConfig;
import com.trigalem.cardboardvr.render.VrPostProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Перехват финального показа кадра.
 *
 * <p>{@code GlCommandEncoder.presentTexture} — последняя операция кадра:
 * к этому моменту в главную текстуру уже отрисованы 3D-мир, все
 * пост-эффекты и весь GUI (мир, HUD, меню, инвентарь, курсор). Ванильная
 * реализация блитит эту текстуру в swapchain (FBO 0) один в один через
 * {@code glBlitFramebuffer}.</p>
 *
 * <p>Когда VR включён, мы отменяем этот блит и рисуем на его месте один
 * полноэкранный треугольник шейдером {@code sbs_vr.fsh}, сэмплирующим ту
 * же самую текстуру. Сцена при этом рендерится ровно один раз — потери
 * FPS нет, только один проход по уже готовому кадру. Если проход не
 * удался, блит не отменяется и игра показывает обычную картинку.</p>
 *
 * <p>Класс {@code GlCommandEncoder} пакетно-приватный, поэтому цель задана
 * строкой через {@code targets}, а не классом. Точка перехвата — вызов
 * {@code GlStateManager._disableScissorTest()}: это ровно та строка, где
 * оригинальный метод уже сделал {@code makeCurrent(windowHandle)} (контекст
 * текущего окна активен) и ещё не тронул GL-состояние, — то есть идеальное
 * место, чтобы подменить блит своим проходом и при отмене ничего не
 * ломать.</p>
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public abstract class GlCommandEncoderPostMixin {

	@Inject(
			method = "presentTexture",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_disableScissorTest()V"),
			cancellable = true,
			require = 0)
	private void cardboardvr$presentTexture(long windowHandle, GpuTextureView textureView,
			int swapchainWidth, int swapchainHeight, CallbackInfo ci) {
		if (!VrConfig.get().isEnabled()) {
			return;
		}
		int texId = ((GlTexture) textureView.texture()).glId();
		boolean drawn = VrPostProcessor.tryPresent(texId,
				textureView.getWidth(0), textureView.getHeight(0),
				swapchainWidth, swapchainHeight);
		if (drawn) {
			ci.cancel();
		}
	}
}
