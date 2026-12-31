package com.trigalem.cardboardvr;

import com.mojang.blaze3d.platform.Window;

/**
 * Геометрия окуляров — одна и та же математика для шейдера и для мыши.
 *
 * <p>Шейдер ({@code sbs_vr.fsh}) отображает точку экрана в точку исходного
 * кадра так:</p>
 * <pre>
 *   o   = точка экрана − центр ближайшего окуляра      (пиксели кадра)
 *   src = центр кадра + o · (1 + k1·d² + k2·d⁴) / scale,  d = |o| / radius
 * </pre>
 *
 * <p>Мышь нужно перевести ровно так же: курсор рисуется в исходный кадр по
 * тем координатам, которые отдаёт {@code MouseHandler}, шейдер потом
 * «разворачивает» его обратно в окуляр. Если отдать шейдерную формулу
 * мыши, нарисованный курсор окажется ровно там, где физическая мышь, а
 * клик попадёт в ту же точку исходного кадра, которую игрок видит под
 * курсором. Попадание по кнопкам в инвентаре и настройках при этом
 * точное, а не «примерно».</p>
 */
public final class VrMath {
	private VrMath() {
	}

	/** IPD в пикселях кадра. */
	public static double ipdPx(int frameWidth) {
		return VrConfig.get().ipd() * frameWidth;
	}

	/** Радиус окуляра в пикселях кадра. */
	public static double radiusPx(int frameHeight) {
		return Math.max(1.0, VrConfig.get().radius() * frameHeight);
	}

	/**
	 * Коэффициент Брауна–Конради для нормализованного расстояния от центра
	 * окуляра: {@code 1 + k1·d² + k2·d⁴}, снизу ограничено 0.05, чтобы
	 * экстремальные настройки ползунков не выворачивали картинку наизнанку.
	 */
	public static double distortionFactor(double dNorm) {
		VrConfig config = VrConfig.get();
		double d2 = dNorm * dNorm;
		double factor = 1.0 + config.k1() * d2 + config.k2() * d2 * d2;
		return Math.max(0.05, factor);
	}

	/**
	 * Переводит сырую позицию мыши (пиксели окна, Y — вниз от верхнего края,
	 * как в GLFW) в GUI-координаты исходного кадра по формуле шейдера.
	 *
	 * @return {@code [guiX, guiY]} или {@code null}, если размеры окна ещё
	 * 		неизвестны (стартовые кадры) — тогда вызывающий оставляет
	 * 		ванильное значение.
	 */
	public static double[] screenToGui(double rawX, double rawY, Window window) {
		int fbW = window.getScreenWidth();
		int fbH = window.getScreenHeight();
		int guiW = window.getGuiScaledWidth();
		int guiH = window.getGuiScaledHeight();
		if (fbW <= 0 || fbH <= 0 || guiW <= 0 || guiH <= 0) {
			return null;
		}

		double ipd = ipdPx(fbW);
		double radius = radiusPx(fbH);
		double scale = VrConfig.get().scale();

		// Экранные пиксели: X — вправо, Y — вверх от нижнего края
		// (так считает шейдер через gl_FragCoord).
		double outX = rawX;
		double outY = fbH - rawY;

		// Ближайший окуляр — по половине экрана, как в шейдере.
		double eyeCx = fbW * 0.5 + (outX < fbW * 0.5 ? -ipd * 0.5 : ipd * 0.5);
		double eyeCy = fbH * 0.5;

		double ox = outX - eyeCx;
		double oy = outY - eyeCy;

		// За пределами круга картинка чёрная и кликать не по чему; фактор
		// дисторсии там замораживаем на краю, чтобы курсор не прыгал.
		double d = Math.hypot(ox, oy) / radius;
		double factor = distortionFactor(Math.min(d, 1.0));
		double s = factor / scale;

		double srcX = fbW * 0.5 + ox * s;
		double srcY = fbH * 0.5 + oy * s; // всё ещё Y вверх

		// Обратно в GUI-координаты: Y снова вниз от верхнего края.
		double guiX = srcX * (double) guiW / (double) fbW;
		double guiY = (fbH - srcY) * (double) guiH / (double) fbH;
		return new double[] {guiX, guiY};
	}
}
