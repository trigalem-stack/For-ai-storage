package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Отдельная настройка прицела (перекрестия).
 *
 * <p>В 26.3 прицел рисуется в {@code Hud.extractCrosshair(...)} как спрайт
 * {@code 15x15} с центром экрана. Своя настройка прицела независима от
 * настройки всего интерфейса: растягиваем позу <b>вокруг центра экрана</b>,
 * поэтому при любом коэффициенте прицел остаётся точно в центре и просто
 * вытягивается по X/Y. Индикатор силы атаки рядом с прицелом масштабируется
 * вместе с ним (он рисуется в том же вызове).</p>
 */
@Mixin(Hud.class)
public abstract class CrosshairMixin {
	@Unique
	private boolean projectioncontrol$pushed;

	@Inject(method = "extractCrosshair", at = @At("HEAD"))
	private void projectioncontrol$pushCrosshairStretch(GuiGraphicsExtractor graphics,
			DeltaTracker deltaTracker, CallbackInfo ci) {
		this.projectioncontrol$pushed = false;
		if (!StretchState.isCrosshairActive()) {
			return;
		}
		Matrix3x2fStack pose = graphics.pose();
		float centerX = graphics.guiWidth() / 2.0f;
		float centerY = graphics.guiHeight() / 2.0f;
		pose.pushMatrix();
		pose.translate(centerX, centerY);
		pose.scale(StretchState.crosshairX(), StretchState.crosshairY());
		pose.translate(-centerX, -centerY);
		this.projectioncontrol$pushed = true;
	}

	@Inject(method = "extractCrosshair", at = @At("RETURN"))
	private void projectioncontrol$popCrosshairStretch(GuiGraphicsExtractor graphics,
			DeltaTracker deltaTracker, CallbackInfo ci) {
		if (this.projectioncontrol$pushed) {
			graphics.pose().popMatrix();
			this.projectioncontrol$pushed = false;
		}
	}
}
