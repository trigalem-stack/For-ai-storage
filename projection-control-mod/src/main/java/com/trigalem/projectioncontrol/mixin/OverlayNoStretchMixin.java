package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.render.GuiStretch;
import com.trigalem.projectioncontrol.render.OverlayFlag;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Меню-оверлеи не растягиваются никогда — даже при растянутом интерфейсе.
 *
 * <h2>Что это за экраны</h2>
 * <p>{@code Gui.extractRenderState} ветвится так:</p>
 * <pre>
 *   if (this.overlay != null) {
 *       this.overlay.extractRenderState(graphics, ...);   // пауза, меню модов
 *   } else if (resourcesLoaded &amp;&amp; this.screen != null) {
 *       this.screen.extractRenderStateWithTooltipAndSubtitles(graphics, ...);
 *   }
 * </pre>
 * <p>При открытом оверлее обычный экран <b>не рисуется вообще</b>. В оверлей
 * попадают пауза (ESC), Mod Menu и меню других модов, экран смерти,
 * подтверждения — всё, где важна пиксельная точность. Раньше они наследовали
 * растяжение интерфейса и уезжали за край.</p>
 *
 * <h2>Что делает миксин</h2>
 * <p>Для оверлея ставит обратную трансформацию ({@link GuiStretch#pushInverse})
 * вокруг всей отрисовки: поза кадра {@code T(c)·S·T(-c)} умножается на
 * {@code T(c)·S⁻¹·T(-c)} и в сумме даёт единицу. Такой экран всегда 1:1 с окном
 * при любых значениях ползунков.</p>
 *
 * <h2>Почему цель точно существует</h2>
 * <p>{@code extractRenderStateWithTooltipAndSubtitles} объявлен в самом
 * {@code Screen} (как {@code public final}) и вызывается из {@code Gui}.
 * После падения версии 1.4.0 на несуществующем методе цели проверяются по
 * исходникам: строка 119 файла {@code Screen.java}.</p>
 *
 * <h2>Почему не бывает двойного снятия</h2>
 * <p>Если экран снимет растяжение ещё раз (наш {@code StretchConfigScreen}
 * делает это сам), масштаб останется единичным: {@code S⁻¹·S⁻¹} при
 * {@code S == 1} тоже единица. Вреда нет.</p>
 */
@Mixin(Screen.class)
public abstract class OverlayNoStretchMixin {

	/** Признак «трансформация поставлена именно этим миксином». */
	@Unique
	private boolean customsize$overlayPushed;

	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
	private void customsize$pushOverlayNoStretch(GuiGraphicsExtractor graphics,
			int mouseX, int mouseY, float a, CallbackInfo ci) {
		this.customsize$overlayPushed = false;
		if (!OverlayFlag.isOverlay((Screen) (Object) this)) {
			return;
		}
		GuiStretch.pushInverse(graphics.pose());
		this.customsize$overlayPushed = true;
	}

	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
	private void customsize$popOverlayNoStretch(GuiGraphicsExtractor graphics,
			int mouseX, int mouseY, float a, CallbackInfo ci) {
		if (!this.customsize$overlayPushed) {
			return;
		}
		GuiStretch.popInverse(graphics.pose());
		this.customsize$overlayPushed = false;
	}
}
