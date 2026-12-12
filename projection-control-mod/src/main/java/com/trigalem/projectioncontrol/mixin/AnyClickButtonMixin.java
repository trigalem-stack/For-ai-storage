package com.trigalem.projectioncontrol.mixin;

import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Кнопка срабатывает от любой кнопки мыши, а не только от «средней по номеру».
 *
 * <h2>В чём подвох</h2>
 * <p>Ванильная проверка выглядит так:</p>
 * <pre>
 *   protected boolean isValidClickButton(MouseButtonInfo info) {
 *       return info.button() == 1;
 *   }
 * </pre>
 * <p>Единица здесь — {@code InputConstants.MOUSE_BUTTON_LEFT}, то есть обычный
 * левый клик. Но на мобильных сборках совместимости (MJLauncher: Java 25, LTW,
 * SDL-эмуляция мыши на тач-вводе) номер кнопки может прийти другим — тогда
 * кнопки в меню визуально нажимаются, а обработчик не вызывается.</p>
 *
 * <h2>Почему миксин, а не переопределение</h2>
 * <p>{@code isValidClickButton} объявлена в {@code AbstractWidget}, а не в
 * {@code AbstractButton}, и переопределять её в каждом создаваемом виджете
 * пришлось бы вручную. Здесь одна точка: всё, что наследует
 * {@link AbstractButton} (то есть все кнопки игры и наши), принимает любой номер
 * кнопки.</p>
 *
 * <p>Побочный эффект осознанный: правая кнопка по кнопке тоже нажмёт её. В
 * меню настроек это безопасно и скорее удобно на телефоне.</p>
 */
@Mixin(AbstractButton.class)
public abstract class AnyClickButtonMixin {

	@Inject(method = "isValidClickButton", at = @At("HEAD"), cancellable = true)
	private void customsize$acceptAnyButton(MouseButtonInfo buttonInfo,
			CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(true);
	}
}
