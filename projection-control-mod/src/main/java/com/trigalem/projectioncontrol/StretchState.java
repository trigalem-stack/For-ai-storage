package com.trigalem.projectioncontrol;

/**
 * Центральная точка, где считается «эффективный» коэффициент.
 *
 * <p>Когда мод выключен, все слои возвращаются к 1.00 мгновенно и полностью —
 * сохранённые значения при этом не теряются и восстанавливаются при включении.</p>
 */
public final class StretchState {
	private StretchState() {
	}

	/** Главный выключатель. */
	public static boolean isEnabled() {
		return ProjectionControlConfig.get().isEnabled();
	}

	/** Коэффициент растяжения мира по X (1.00, если мод выключен). */
	public static float worldX() {
		return isEnabled() ? ProjectionControlConfig.get().getWorldX() : 1.0f;
	}

	/** Коэффициент растяжения мира по Y (1.00, если мод выключен). */
	public static float worldY() {
		return isEnabled() ? ProjectionControlConfig.get().getWorldY() : 1.0f;
	}

	/** Коэффициент растяжения интерфейса по X (1.00, если мод выключен). */
	public static float guiX() {
		return isEnabled() ? ProjectionControlConfig.get().getGuiX() : 1.0f;
	}

	/** Коэффициент растяжения интерфейса по Y (1.00, если мод выключен). */
	public static float guiY() {
		return isEnabled() ? ProjectionControlConfig.get().getGuiY() : 1.0f;
	}

	/** Коэффициент растяжения рук по X (1.00, если мод выключен). */
	public static float handX() {
		return isEnabled() ? ProjectionControlConfig.get().getHandX() : 1.0f;
	}

	/** Коэффициент растяжения рук по Y (1.00, если мод выключен). */
	public static float handY() {
		return isEnabled() ? ProjectionControlConfig.get().getHandY() : 1.0f;
	}

	/** True, если слой мира реально искажается. */
	public static boolean isWorldActive() {
		return isEnabled() && (worldX() != 1.0f || worldY() != 1.0f);
	}

	/** True, если слой интерфейса реально искажается. */
	public static boolean isGuiActive() {
		return isEnabled() && (guiX() != 1.0f || guiY() != 1.0f);
	}

	/** True, если слой рук реально искажается. */
	public static boolean isHandActive() {
		return isEnabled() && (handX() != 1.0f || handY() != 1.0f);
	}
}
