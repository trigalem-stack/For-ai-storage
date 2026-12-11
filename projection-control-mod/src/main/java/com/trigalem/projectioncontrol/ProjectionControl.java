package com.trigalem.projectioncontrol;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Общие константы мода.
 *
 * <p>Мод клиентский: {@code "environment": "client"} в fabric.mod.json, поэтому
 * точка входа {@link ProjectionControlClient} вызывается только на клиенте.</p>
 */
public final class ProjectionControl {
	/** Идентификатор мода (должен совпадать с fabric.mod.json и именем mixin-конфига). */
	public static final String MOD_ID = "projection-control";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** Имя JSON-файла настроек внутри папки {@code config/}. */
	public static final String CONFIG_FILE_NAME = MOD_ID + ".json";

	private ProjectionControl() {
	}
}
