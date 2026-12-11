package com.trigalem.projectioncontrol.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.trigalem.projectioncontrol.ui.StretchConfigScreen;

/**
 * Точка входа Mod Menu: кнопка «Настроить» у мода открывает тот же экран, что и
 * клавиша R.
 *
 * <p>Mod Menu подключён как {@code compileOnly} и указан в {@code suggests},
 * поэтому мод отлично работает и без него: Fabric Loader просто не вызовет этот
 * entrypoint, если Mod Menu не установлен.</p>
 */
public class ProjectionControlModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return StretchConfigScreen::new;
	}
}
