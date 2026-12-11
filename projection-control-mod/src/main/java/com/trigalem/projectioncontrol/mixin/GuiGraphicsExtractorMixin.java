package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.GuiStretch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Слой 2 (часть 1): растяжение всей геометрии интерфейса.
 *
 * <p>В 26.3 «рисование» разбито на два шага: {@code GuiGraphicsExtractor}
 * собирает render-state (вершины + 2D-поза + прямоугольники обрезки), а
 * {@code GuiRenderer} затем отрисовывает его с GUI-ортопроекцией. Поэтому
 * единственное, что нужно для растяжения <b>всего</b> интерфейса — домножить
 * позу кадра на масштаб вокруг центра. Под это автоматически попадают: HUD,
 * хотбар, прицел, инвентарь, меню, текст, тултипы, тосты, чат и обрезка
 * (ваниль применяет позу к scissor-прямоугольникам сама).</p>
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
	@Shadow
	@Final
	private Matrix3x2fStack pose;

	@Shadow
	@Final
	private GuiRenderState guiRenderState;

	@Inject(
			method = "<init>(Lnet/minecraft/client/Minecraft;Lorg/joml/Matrix3x2fStack;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V",
			at = @At("RETURN"))
	private void projectioncontrol$applyStretch(Minecraft minecraft, Matrix3x2fStack pose,
			GuiRenderState guiRenderState, int mouseX, int mouseY, CallbackInfo ci) {
		if (!GuiStretch.active()) {
			return;
		}
		GuiStretch.pushPose(this.pose, GuiStretch.guiWidth(), GuiStretch.guiHeight());
	}
}
