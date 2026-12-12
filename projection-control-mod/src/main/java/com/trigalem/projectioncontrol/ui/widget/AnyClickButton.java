package com.trigalem.projectioncontrol.ui.widget;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Кнопка, которая срабатывает от любой кнопки мыши.
 *
 * <h2>Почему это отдельный класс, а не миксин</h2>
 * <p>Ванильная проверка объявлена в {@code AbstractWidget}, а не в
 * {@code AbstractButton}:</p>
 * <pre>
 *   // AbstractWidget
 *   protected boolean isValidClickButton(MouseButtonInfo info) {
 *       return info.button() == 1;
 *   }
 * </pre>
 * <p>Миксин, нацеленный на {@code AbstractButton}, цели <b>не находит</b> — в
 * этом классе такого метода нет. В Mixin 0.8.7 отсутствие цели при
 * {@code defaultRequire = 1} даёт {@code InvalidInjectionException} на этапе
 * подготовки, то есть игра закрывается с кодом 1 ещё <b>до создания окна</b>
 * (в логе видно {@code Window size: <not initialized>}). Ровно так и падала
 * версия 1.4.0.</p>
 *
 * <p>Наследование решает задачу без магии: переопределяем метод в своём классе,
 * и Mixin вообще не участвует. Ошибка невозможна в принципе.</p>
 *
 * <h2>Почему {@code Plain}, а не {@code Button} напрямую</h2>
 * <p>{@code Button} — абстрактный класс: внешний вид определяется в
 * {@code extractContents}, который реализован только во вложенном
 * {@link Button.Plain} (спрайт + текст с обрезкой по ширине). Наследуясь от
 * {@code Plain}, мы получаем ровно ту же отрисовку, что и у обычной кнопки, и
 * переопределяем только проверку кнопки мыши.</p>
 *
 * <h2>Зачем вообще принимать любую кнопку</h2>
 * <p>Единица в ванили — это {@code InputConstants.MOUSE_BUTTON_LEFT}. На
 * мобильных сборках (MJLauncher: SDL-эмуляция мыши на тач-вводе) номер кнопки
 * может прийти другим, и тогда кнопка визуально нажимается, но обработчик не
 * вызывается. Побочный эффект осознанный: правая кнопка по кнопке тоже её
 * нажмёт — в меню настроек это безопасно.</p>
 */
public class AnyClickButton extends Button.Plain {

	private AnyClickButton(int x, int y, int width, int height, Component message,
			OnPress onPress, CreateNarration narration) {
		super(x, y, width, height, message, onPress, narration);
	}

	/** Создаёт кнопку (замена {@code Button.builder(...).bounds(...).build()}). */
	public static AnyClickButton of(int x, int y, int width, int height, Component message,
			OnPress onPress) {
		return new AnyClickButton(x, y, width, height, message, onPress, DEFAULT_NARRATION);
	}

	@Override
	protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
		// Любой номер кнопки считается обычным кликом.
		return true;
	}

	/** Отрисовка наследуется от {@link Button.Plain} — обычный вид кнопки. */
	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		this.extractDefaultSprite(graphics);
		this.extractDefaultLabel(graphics.textRendererForWidget(this,
				GuiGraphicsExtractor.HoveredTextEffects.NONE));
	}
}
