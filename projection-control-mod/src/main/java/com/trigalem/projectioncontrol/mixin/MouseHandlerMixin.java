package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.platform.Window;
import com.trigalem.projectioncontrol.render.GuiStretch;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Слой 2 (часть 2): курсор в координатах кнопок.
 *
 * <p>Единственное место в 26.3, где физические пиксели превращаются в
 * координаты интерфейса — эти два статических метода. Их используют клики
 * ({@code onButton}), скролл ({@code onScroll}), ховер-эффекты и перемещение,
 * поэтому пересчёт здесь покрывает разом все меню: инвентарь, сундуки,
 * настройки, списки серверов, кнопки мода.</p>
 *
 * <p>Преобразование — обратное к тому, что применяется к позе интерфейса
 * (см. {@link GuiStretch#toLogicalX(double)}), поэтому курсор сходится с кнопкой
 * при любом коэффициенте растяжения.</p>
 *
 * <p>ВАЖНО: чувствительность мыши в игре идёт через
 * {@code accumulatedDX/accumulatedDY} в {@code turnPlayer()}, который этих
 * методов не касается — прицеливание при растянутом мире не меняется.</p>
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Inject(method = "getScaledXPos(Lcom/mojang/blaze3d/platform/Window;D)D", at = @At("RETURN"), cancellable = true)
	private static void projectioncontrol$toLogicalX(Window window, double x, CallbackInfoReturnable<Double> cir) {
		if (GuiStretch.active()) {
			cir.setReturnValue(GuiStretch.toLogicalX(cir.getReturnValue()));
		}
	}

	@Inject(method = "getScaledYPos(Lcom/mojang/blaze3d/platform/Window;D)D", at = @At("RETURN"), cancellable = true)
	private static void projectioncontrol$toLogicalY(Window window, double y, CallbackInfoReturnable<Double> cir) {
		if (GuiStretch.active()) {
			cir.setReturnValue(GuiStretch.toLogicalY(cir.getReturnValue()));
		}
	}
}
