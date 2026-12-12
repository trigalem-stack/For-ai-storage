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
 * <p>В 26.3 перекрестие рисуется в {@code Hud.extractCrosshair(...)}: спрайт
 * {@code 15x15} в центре экрана и, при включённом индикаторе, полоска силы атаки
 * под ним. Растягиваем позу <b>вокруг центра экрана</b>, поэтому при любом
 * коэффициенте прицел остаётся точно в центре и только вытягивается по осям.
 * Настройка независима от растяжения всего интерфейса.</p>
 *
 * <h2>Почему пара push/pop здесь безопасна</h2>
 * <p>В методе есть ранние {@code return} (не первое лицо, наблюдатель), и это
 * обычная причина «протёкшего» масштаба. Но {@code @At("RETURN")} в Mixin
 * срабатывает <b>на каждом</b> {@code RETURN} метода, включая ранние, поэтому
 * {@code popMatrix()} выполняется всегда, когда был {@code pushMatrix()}.
 * Дополнительно стоит флаг {@code projectioncontrol$pushed}: если растяжение не
 * применялось, снимать нечего.</p>
 */
@Mixin(Hud.class)
public abstract class CrosshairMixin {
	@Unique
	private boolean projectioncontrol$crosshairPushed;

	@Inject(method = "extractCrosshair", at = @At("HEAD"))
	private void projectioncontrol$pushCrosshairStretch(GuiGraphicsExtractor graphics,
			DeltaTracker deltaTracker, CallbackInfo ci) {
		this.projectioncontrol$crosshairPushed = false;
		if (!StretchState.isCrosshairActive()) {
			return;
		}
		float centerX = graphics.guiWidth() / 2.0f;
		float centerY = graphics.guiHeight() / 2.0f;
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(centerX, centerY);
		pose.scale(StretchState.crosshairX(), StretchState.crosshairY());
		pose.translate(-centerX, -centerY);
		this.projectioncontrol$crosshairPushed = true;
	}

	@Inject(method = "extractCrosshair", at = @At("RETURN"))
	private void projectioncontrol$popCrosshairStretch(GuiGraphicsExtractor graphics,
			DeltaTracker deltaTracker, CallbackInfo ci) {
		if (this.projectioncontrol$crosshairPushed) {
			graphics.pose().popMatrix();
			this.projectioncontrol$crosshairPushed = false;
		}
	}
}
