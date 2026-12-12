package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.GuiStretchPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Слой 2 (часть 1): растяжение всей геометрии интерфейса.
 *
 * <p>В 26.3 «рисование» разбито на два шага: {@code GuiGraphicsExtractor}
 * собирает render-state (вершины + 2D-поза + прямоугольники обрезки), а
 * {@code GuiRenderer} отрисовывает его с GUI-ортопроекцией. Поэтому достаточно
 * подменить стек позы на копию с растяжением вокруг центра — под это попадают
 * HUD, хотбар, инвентарь, меню, текст, тултипы, тосты, чат и обрезка (ваниль
 * применяет позу к scissor-прямоугольникам сама).</p>
 *
 * <h2>Почему подмена поля, а не push/pop</h2>
 * <p>Стек позы принадлежит кадру, а не объекту: {@code GuiGraphicsExtractor}
 * создаётся один раз за кадр, но сам кадр рисуется несколькими проходами. Если
 * в конструкторе делать {@code pushMatrix()}, то {@code popMatrix()} пришлось бы
 * делать в другом классе — при любом рассогласовании масштаб накапливался бы с
 * каждым кадром и интерфейс «уползал». Копия ({@link GuiStretchPose}) живёт
 * ровно один кадр: восстанавливать нечего.</p>
 *
 * <p>При выключенном слое возвращается исходный ванильный стек — нулевые
 * накладные расходы.</p>
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
	/**
	 * Поле {@code pose} финальное, поэтому без {@code @Mutable} Mixin не даст его
	 * переприсвоить (он снимает FINAL в момент применения миксина).
	 */
	@Shadow
	@Final
	@Mutable
	private Matrix3x2fStack pose;

	@Inject(
			method = "<init>(Lnet/minecraft/client/Minecraft;Lorg/joml/Matrix3x2fStack;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V",
			at = @At("RETURN"))
	private void customsize$applyStretch(Minecraft minecraft, Matrix3x2fStack seedPose,
			GuiRenderState guiRenderState, int mouseX, int mouseY, CallbackInfo ci) {
		Matrix3x2fStack stretched = GuiStretchPose.of(seedPose);
		if (stretched != seedPose) {
			this.pose = stretched;
		}
	}
}
