package com.trigalem.cardboardvr.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.trigalem.cardboardvr.ui.VrConfigScreen;

/**
 * Точка входа Mod Menu: кнопка «Настроить» у мода открывает экран калибровки.
 *
 * <p>Mod Menu подключён как {@code compileOnly} и указан в {@code suggests},
 * поэтому мод отлично работает и без него: Fabric Loader просто не вызовет
 * этот entrypoint, если Mod Menu не установлен.</p>
 */
public class CardboardVrModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return VrConfigScreen::new;
	}
}
