package com.trigalem.cardboardvr.mixin;

import com.mojang.blaze3d.platform.Window;
import com.trigalem.cardboardvr.VrConfig;
import com.trigalem.cardboardvr.VrMath;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Корректная мышь в VR-режиме.
 *
 * <p>Ванильные {@code getScaledXPos/getScaledYPos(Window)} переводят сырую
 * позицию GLFW в GUI-координаты линейно. В VR-режиме экран искажён:
 * шейдер отображает точку окуляра в точку исходного кадра по формуле
 * {@code src = центр + o·(1 + k1·d² + k2·d⁴)/scale} (см. {@link VrMath}).
 * Применяем ту же самую формулу к мыши на выходe геттеров: тогда курсор,
 * нарисованный игрой в исходный кадр, появляется в окуляре ровно под
 * физической мышью, а клик уходит в ту точку кадра, которую игрок видит
 * под курсором. Кнопки в инвентаре, ESC-меню и настройках нажимаются
 * точно.</p>
 *
 * <p>Цели указаны полными дескрипторами: у {@code MouseHandler} есть
 * статические {@code getScaledXPos(Window, double)} — без дескриптора
 * миксин зацепил бы оба метода и сломал расчёт дельт движения камеры.</p>
 *
 * <p>Радиальная дисторсия связывает X и Y, поэтому обе оси считаются из
 * сырых {@code xpos()/ypos()} целиком и сразу, а не по отдельности.</p>
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

	@Inject(
			method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;)D",
			at = @At("RETURN"),
			cancellable = true)
	private void cardboardvr$scaledX(Window window, CallbackInfoReturnable<Double> cir) {
		if (!VrConfig.get().isEnabled()) {
			return;
		}
		MouseHandler self = (MouseHandler) (Object) this;
		double[] gui = VrMath.screenToGui(self.xpos(), self.ypos(), window);
		if (gui != null) {
			cir.setReturnValue(gui[0]);
		}
	}

	@Inject(
			method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;)D",
			at = @At("RETURN"),
			cancellable = true)
	private void cardboardvr$scaledY(Window window, CallbackInfoReturnable<Double> cir) {
		if (!VrConfig.get().isEnabled()) {
			return;
		}
		MouseHandler self = (MouseHandler) (Object) this;
		double[] gui = VrMath.screenToGui(self.xpos(), self.ypos(), window);
		if (gui != null) {
			cir.setReturnValue(gui[1]);
		}
	}
}
