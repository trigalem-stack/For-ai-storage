package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.platform.Window;
import com.trigalem.projectioncontrol.render.RenderResolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Разрешение рендера: согласование логического размера интерфейса.
 *
 * <p>Когда offscreen-таргет уменьшен (см. {@link GameRendererResolutionMixin}),
 * GUI-координаты должны считаться от уменьшенного кадра, иначе HUD и меню
 * «разъедутся». В 26.3 это три величины в {@link Window}:
 * {@code getGuiScaledWidth()}, {@code getGuiScaledHeight()} и {@code getGuiScale()}.
 * Умножаем первые две на коэффициент разрешения и соответственно уменьшаем
 * масштаб — интерфейс остаётся тех же пропорций, но рисуется в меньшем кадре
 * (и растягивается на окно на шаге {@code present}).</p>
 *
 * <p>Меню настроек при этом остаётся работоспособным: оно читает те же методы,
 * поэтому кнопки, слоты и мышь согласованы между собой.</p>
 */
@Mixin(Window.class)
public abstract class WindowResolutionMixin {
	@Inject(method = "getGuiScaledWidth", at = @At("RETURN"), cancellable = true)
	private void projectioncontrol$scaledGuiWidth(CallbackInfoReturnable<Integer> cir) {
		if (RenderResolution.active()) {
			cir.setReturnValue((int) Math.round(cir.getReturnValue() * RenderResolution.scale()));
		}
	}

	@Inject(method = "getGuiScaledHeight", at = @At("RETURN"), cancellable = true)
	private void projectioncontrol$scaledGuiHeight(CallbackInfoReturnable<Integer> cir) {
		if (RenderResolution.active()) {
			cir.setReturnValue((int) Math.round(cir.getReturnValue() * RenderResolution.scale()));
		}
	}

	@Inject(method = "getGuiScale", at = @At("RETURN"), cancellable = true)
	private void projectioncontrol$scaledGuiScale(CallbackInfoReturnable<Integer> cir) {
		if (RenderResolution.active()) {
			cir.setReturnValue(RenderResolution.scaledGuiScale(cir.getReturnValue()));
		}
	}
}
