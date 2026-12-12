package com.trigalem.projectioncontrol.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Определяет, рисуется ли экран как <b>модальный оверлей</b>.
 *
 * <h2>Зачем это нужно</h2>
 * <p>{@code Gui.extractRenderState} ветвится так:</p>
 * <pre>
 *   if (this.overlay != null) {
 *       this.overlay.extractRenderState(graphics, ...);        // пауза, меню модов
 *   } else if (resourcesLoaded &amp;&amp; this.screen != null) {
 *       this.screen.extractRenderStateWithTooltipAndSubtitles(graphics, ...);
 *   }
 * </pre>
 * <p>При открытом оверлее обычный экран не рисуется вообще. Нам важно отличить
 * эти два случая, чтобы снимать растяжение именно с оверлеев.</p>
 *
 * <h2>Почему проверка через {@code screen() != this}</h2>
 * <p>Оверлей — это экран, который открыт <b>поверх</b> другого: {@code Gui.screen}
 * указывает на нижний экран, а {@code Gui.overlay} — на верхний. Значит для
 * оверлея выполняется {@code gui.screen() != this}, а для обычного экрана —
 * {@code gui.screen() == this}. Дополнительно: если оверлей открыт из игры
 * (пауза), {@code gui.screen()} равен {@code null}.</p>
 *
 * <p>Обращаться к приватному полю {@code overlay} не нужно — сравнение с
 * {@code screen()} даёт тот же ответ без рефлексии и без миксина.</p>
 */
public final class OverlayFlag {
	private OverlayFlag() {
	}

	/** Рисуется ли экран как оверлей поверх другого экрана/игры. */
	public static boolean isOverlay(Screen screen) {
		if (screen == null) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.gui == null) {
			return false;
		}
		return minecraft.gui.screen() != screen;
	}
}
