package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.platform.Window;
import com.trigalem.projectioncontrol.render.GuiStretch;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Слой 2 (часть 2): курсор попадает по кнопкам при растянутом интерфейсе.
 *
 * <p>В 26.3 абсолютное положение курсора переводится в координаты интерфейса
 * <b>экземплярными</b> методами, которые читают сохранённые {@code xpos/ypos}:</p>
 * <pre>
 *   public double getScaledXPos(Window window)      // абсолютная позиция
 *   public double getScaledYPos(Window window)
 * </pre>
 * <p>Ими пользуются {@code Gui.extractRenderState} (координаты для экрана и HUD),
 * клики и скролл.</p>
 *
 * <p><b>Важно:</b> рядом живут <b>статические</b> методы с теми же именами, но с
 * явным смещением: {@code getScaledXPos(window, accumulatedDX)}. Их используют
 * только для <b>дельт</b> перетаскивания. Дельту нельзя переводить тем же
 * преобразованием, что абсолютную координату (у неё нет «центра»), иначе
 * слайдеры и перетаскивание «убегают» от курсора. Поэтому перехватываем только
 * экземплярные методы — дельты остаются ванильными.</p>
 *
 * <p>Преобразование — обратное к применяемой позе интерфейса:
 * {@code logical = center + (mouse - center) / s}.</p>
 *
 * <p>Чувствительность мыши в игре идёт через {@code turnPlayer()} и этих методов
 * не касается — прицеливание при растянутом мире не меняется.</p>
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Inject(method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("RETURN"), cancellable = true)
	private void projectioncontrol$toLogicalX(Window window, CallbackInfoReturnable<Double> cir) {
		if (GuiStretch.active()) {
			cir.setReturnValue(GuiStretch.toLogicalX(cir.getReturnValue()));
		}
	}

	@Inject(method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;)D", at = @At("RETURN"), cancellable = true)
	private void projectioncontrol$toLogicalY(Window window, CallbackInfoReturnable<Double> cir) {
		if (GuiStretch.active()) {
			cir.setReturnValue(GuiStretch.toLogicalY(cir.getReturnValue()));
		}
	}
}
