package com.trigalem.projectioncontrol;

/**
 * «Эффективные» коэффициенты: когда мод выключен, все слои возвращаются к
 * {@code 1.00} мгновенно, а сохранённые значения остаются в конфиге и
 * восстанавливаются при включении.
 */
public final class StretchState {
	private StretchState() {
	}

	public static boolean isEnabled() {
		return ProjectionControlConfig.get().isEnabled();
	}

	public static float worldX() {
		return isEnabled() ? ProjectionControlConfig.get().getWorldX() : 1.0f;
	}

	public static float worldY() {
		return isEnabled() ? ProjectionControlConfig.get().getWorldY() : 1.0f;
	}

	public static float guiX() {
		return isEnabled() ? ProjectionControlConfig.get().getGuiX() : 1.0f;
	}

	public static float guiY() {
		return isEnabled() ? ProjectionControlConfig.get().getGuiY() : 1.0f;
	}

	public static float crosshairX() {
		return isEnabled() ? ProjectionControlConfig.get().getCrosshairX() : 1.0f;
	}

	public static float crosshairY() {
		return isEnabled() ? ProjectionControlConfig.get().getCrosshairY() : 1.0f;
	}

	/** Предмет в главной руке (и главная рука с предметом). */
	public static float handX() {
		return isEnabled() ? ProjectionControlConfig.get().getHandX() : 1.0f;
	}

	public static float handY() {
		return isEnabled() ? ProjectionControlConfig.get().getHandY() : 1.0f;
	}

	/** Вторая рука (offhand). */
	public static float offhandX() {
		return isEnabled() ? ProjectionControlConfig.get().getOffhandX() : 1.0f;
	}

	public static float offhandY() {
		return isEnabled() ? ProjectionControlConfig.get().getOffhandY() : 1.0f;
	}

	/** Голая рука (главная рука без предмета). */
	public static float bareHandX() {
		return isEnabled() ? ProjectionControlConfig.get().getBareHandX() : 1.0f;
	}

	public static float bareHandY() {
		return isEnabled() ? ProjectionControlConfig.get().getBareHandY() : 1.0f;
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
