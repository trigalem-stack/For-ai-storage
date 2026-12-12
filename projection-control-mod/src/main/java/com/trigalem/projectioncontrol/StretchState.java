package com.trigalem.projectioncontrol;

/**
 * «Эффективные» коэффициенты: когда мод выключен, все слои возвращаются к
 * {@code 1.00} мгновенно, а сохранённые значения остаются в конфиге и
 * восстанавливаются при включении.
 */
public final class StretchState {
	private StretchState() {
	}

	/**
	 * Включён ли мод <b>и</b> есть ли мир.
	 *
	 * <p>Вне мира (главное меню, экран создания мира) растяжение не применяется
	 * никогда, даже если настройка включена: не к чему применять и легко
	 * получить артефакты. См. {@link WorldGate}.</p>
	 */
	public static boolean isEnabled() {
		return WorldGate.active();
	}

	public static float worldX() {
		return isEnabled() ? CustomSizeConfig.get().getWorldX() : 1.0f;
	}

	public static float worldY() {
		return isEnabled() ? CustomSizeConfig.get().getWorldY() : 1.0f;
	}

	public static float guiX() {
		return isEnabled() ? CustomSizeConfig.get().getGuiX() : 1.0f;
	}

	public static float guiY() {
		return isEnabled() ? CustomSizeConfig.get().getGuiY() : 1.0f;
	}

	public static float crosshairX() {
		return isEnabled() ? CustomSizeConfig.get().getCrosshairX() : 1.0f;
	}

	public static float crosshairY() {
		return isEnabled() ? CustomSizeConfig.get().getCrosshairY() : 1.0f;
	}

	/** Предмет в главной руке (и главная рука с предметом). */
	public static float handX() {
		return isEnabled() ? CustomSizeConfig.get().getHandX() : 1.0f;
	}

	public static float handY() {
		return isEnabled() ? CustomSizeConfig.get().getHandY() : 1.0f;
	}

	/** Вторая рука (offhand). */
	public static float offhandX() {
		return isEnabled() ? CustomSizeConfig.get().getOffhandX() : 1.0f;
	}

	public static float offhandY() {
		return isEnabled() ? CustomSizeConfig.get().getOffhandY() : 1.0f;
	}

	/** Голая рука (главная рука без предмета). */
	public static float bareHandX() {
		return isEnabled() ? CustomSizeConfig.get().getBareHandX() : 1.0f;
	}

	public static float bareHandY() {
		return isEnabled() ? CustomSizeConfig.get().getBareHandY() : 1.0f;
	}

	public static boolean isWorldActive() {
		return isEnabled() && (worldX() != 1.0f || worldY() != 1.0f);
	}

	public static boolean isGuiActive() {
		return isEnabled() && (guiX() != 1.0f || guiY() != 1.0f);
	}

	public static boolean isCrosshairActive() {
		return isEnabled() && (crosshairX() != 1.0f || crosshairY() != 1.0f);
	}

	public static boolean isHandActive() {
		return isEnabled() && (handX() != 1.0f || handY() != 1.0f);
	}

	public static boolean isOffhandActive() {
		return isEnabled() && (offhandX() != 1.0f || offhandY() != 1.0f);
	}

	public static boolean isBareHandActive() {
		return isEnabled() && (bareHandX() != 1.0f || bareHandY() != 1.0f);
	}
}
