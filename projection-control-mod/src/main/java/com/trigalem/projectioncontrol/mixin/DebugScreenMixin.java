package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.GuiStretch;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Отладочный экран (F3) не уезжает за край и не обрезается.
 *
 * <h2>В чём была проблема</h2>
 * <p>Растяжение интерфейса реализовано подменой 2D-позы всего кадра
 * ({@code GuiGraphicsExtractorMixin}), поэтому под него попадает и HUD, и
 * отладочный экран. При {@code guiX > 1} колонка текста справа считалась от
 * растянутой ширины и уходила за границу кадра; при {@code guiY > 1} нижние
 * строки обрезались снизу.</p>
 *
 * <h2>Решение</h2>
 * <p>Вокруг всего {@code DebugScreenOverlay.extractRenderState} кладём
 * <b>обратную</b> трансформацию ({@link GuiStretch#pushInverse}). Поза кадра уже
 * содержит {@code T(c)·S·T(-c)}, мы добавляем {@code T(c)·S⁻¹·T(-c)} —
 * произведение даёт единичную матрицу, и F3 рисуется 1:1 в настоящих координатах
 * окна. Текст остаётся читаемым (без искажения букв), а края совпадают с
 * экраном.</p>
 *
 * <p>Пара {@code push/pop} безопасна: {@code extractRenderState} не имеет ранних
 * {@code return}, а если бы появились — {@code @At("RETURN")} в Mixin
 * срабатывает на каждом из них.</p>
 */
@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenMixin {

	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void customsize$pushNoStretch(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		GuiStretch.pushInverse(graphics.pose());
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void customsize$popNoStretch(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		GuiStretch.popInverse(graphics.pose());
	}
}
