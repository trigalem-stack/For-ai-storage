package com.trigalem.projectioncontrol.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Решает, растягивать ли интерфейс на конкретном экране.
 *
 * <h2>Правило</h2>
 * <p>Растяжение нужно <b>в игре</b> — когда виден мир и HUD. Меню, через которые
 * игрок ходит по настройкам, должны быть пиксельно точными, иначе кнопки
 * уезжают за край. Поэтому:</p>
 *
 * <table border="1">
 *   <caption>Что растягивается</caption>
 *   <tr><th>Экран</th><th>Растяжение</th></tr>
 *   <tr><td>Игра без меню (HUD, мир, чат)</td><td>да</td></tr>
 *   <tr><td>Сундук, инвентарь, верстак, печка (любой контейнер)</td><td>да</td></tr>
 *   <tr><td>Экран смерти</td><td>да</td></tr>
 *   <tr><td>ESC-пауза</td><td>нет</td></tr>
 *   <tr><td>Настройки (обычные, графика, звук, управление)</td><td>нет</td></tr>
 *   <tr><td>Mod Menu и настройки других модов</td><td>нет</td></tr>
 *   <tr><td>Sodium (настройки видео)</td><td>нет</td></tr>
 *   <tr><td>Наш экран настроек</td><td>нет</td></tr>
 * </table>
 *
 * <h2>Почему «по умолчанию нет»</h2>
 * <p>Список модов с меню (Mod Menu, Sodium, Iris, EMI, REI…) открытый: любой
 * новый мод добавит свой экран. Перечислять их по именам классов — гарантированно
 * отставать. Поэтому выбран обратный принцип: растягиваем только <b>явно
 * известные</b> случаи (мир, контейнеры, смерть), а всё неизвестное — не
 * растягиваем. Так любое меню любого мода по умолчанию читаемо.</p>
 *
 * <h2>Почему проверка по {@code instanceof}, а не по имени класса</h2>
 * <p>{@code InventoryScreen} не наследуется напрямую от
 * {@code AbstractContainerScreen} — он идёт через
 * {@code AbstractRecipeBookScreen}. То же с верстаком и печкой. Проверка по
 * базовому классу ловит всю ветку контейнеров сразу, включая модовые
 * (например моды инвентаря), и не ломается при добавлении новых.</p>
 *
 * <h2>Почему ничего не нужно «возвращать»</h2>
 * <p>Решение вычисляется <b>заново на каждый кадр</b> от текущего экрана и не
 * хранит состояния. Закрыли меню — {@code Minecraft.gui.screen()} снова
 * {@code null}, и растяжение вступает в силу со следующего кадра. Никаких флагов,
 * которые можно забыть сбросить.</p>
 */
public final class ScreenStretchPolicy {
	private ScreenStretchPolicy() {
	}

	/**
	 * Растягивать ли интерфейс прямо сейчас.
	 *
	 * @param screen текущий экран ({@code Minecraft.gui.screen()}), может быть {@code null}
	 */
	public static boolean shouldStretch(Screen screen) {
		// Экрана нет — это обычная игра с HUD. Растягиваем.
		if (screen == null) {
			return true;
		}

		// Контейнеры: сундук, инвентарь, верстак, печка, шалкер, эндер-сундук…
		// Вся ветка наследуется от AbstractContainerScreen.
		if (screen instanceof AbstractContainerScreen<?>) {
			return true;
		}

		// Экран смерти: игрок смотрит на мир, интерфейс — часть игровой сцены.
		if (screen instanceof DeathScreen) {
			return true;
		}

		// Всё остальное — меню: ESC, настройки, графика, Mod Menu, Sodium,
		// настройки модов, наш экран. Растяжение снимаем.
		return false;
	}

	/**
	 * То же, но от текущего состояния клиента.
	 *
	 * <p>Берём {@code Minecraft.gui.screen()}. Именно он определяет, что
	 * рисуется в кадре: и ESC-пауза, и настройки графики, и Mod Menu, и
	 * Sodium, и наш экран — всё это {@link Screen}-ы, а не {@code Overlay}.
	 * Класс {@code net.minecraft.client.gui.screens.Overlay} — отдельная
	 * абстракция (загрузка, panorama), к меню настроек отношения не имеет.</p>
	 */
	public static boolean shouldStretchNow() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.gui == null) {
			return false;
		}
		return shouldStretch(minecraft.gui.screen());
	}
}
