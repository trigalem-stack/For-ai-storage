package com.trigalem.projectioncontrol;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Разрешение на работу мода: только когда загружен мир.
 *
 * <h2>Зачем</h2>
 * <p>В главном меню и на экране создания мира игровой сцены нет, и растяжение
 * применять не к чему — зато легко получить артефакты или падение при
 * инициализации рендера. Поэтому мод активен <b>только</b> в одиночном мире или
 * на сервере: признак — у клиента есть {@link ClientLevel}.</p>
 *
 * <h2>Почему проверяем поле {@code level}, а не соединение</h2>
 * <p>{@code level != null} выполняется и в одиночной игре (там поднимается
 * встроенный сервер), и на внешнем сервере, и становится {@code null} при
 * выходе в меню или во время разрыва соединения. Это ровно то условие, которое
 * нужно: «есть куда применять растяжение».</p>
 *
 * <p>Сохранённая настройка {@code enabled} при этом не сбрасывается — она просто
 * не действует вне мира, а после возвращения в игру применяется снова.</p>
 */
public final class WorldGate {
	private WorldGate() {
	}

	/** Есть ли загруженный мир (одиночный или сервер). */
	public static boolean inWorld() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null) {
			return false;
		}
		return minecraft.level != null && minecraft.player != null;
	}

	/**
	 * Активен ли мод прямо сейчас: включён в конфиге <b>и</b> мы в мире.
	 *
	 * <p>Именно это условие используют все слои растяжения.</p>
	 */
	public static boolean active() {
		return CustomSizeConfig.get().isEnabled() && inWorld();
	}
}
