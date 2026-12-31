package com.trigalem.cardboardvr;

import com.mojang.blaze3d.platform.Window;

/**
 * Геометрия линз в стиле Google Cardboard — одна и та же математика
 * для шейдера и для мыши.
 *
 * <p>Алгоритм взят из классической реализации «lens distortion»
 * (Dolphin Emulator, `dolphin-emu/dolphin#4209`, по подходу Google
 * Cardboard SDK): исходный кадр вписывается в прямоугольник глаза
 * с сохранением пропорций (по центру, без растяжения и без обрезки),
 * дальше радиус гнётся Брауном–Конради вокруг центра линзы.
 * Базовый масштаб {@link #fitSize()} подбирается так, чтобы углы
 * кадра после изгиба оставались внутри текстуры — картинка не
 * режется, а края плавно уходят в изгиб линзы.</p>
 *
 * <p>Мышь переводится ровно той же формулой, что и шейдер, поэтому
 * курсор (он рисуется игрой в исходный кадр) виден сразу в обоих
 * глазах и ровно под физической мышью. Итоговые координаты
 * зажимаются в экран, чтобы курсор не пропадал за пределами кадра
 * (например, в чёрных letterbox-полосах над/под картинкой он
 * прилипает к краю картинки, а не исчезает).</p>
 */
public final class VrMath {
	private VrMath() {
	}

	/**
	 * Базовый масштаб дисторсии в контентных NDC: наибольшее значение,
	 * при котором углы и края вписанной картинки после изгиба всё ещё
	 * попадают в текстуру. Считается по границам контентного
	 * прямоугольника для обоих знаков IPD.
	 */
	public static double fitSize() {
		VrConfig config = VrConfig.get();
		double k1 = config.k1();
		double k2 = config.k2();
		double size = Double.POSITIVE_INFINITY;

		for (double offSigned : new double[] {config.ipd(), -config.ipd()}) {
			double exLo = -1.0 - offSigned;
			double exHi = 1.0 - offSigned;
			double[][] points = {
				{exLo, -1.0}, {exHi, -1.0}, {exLo, 1.0}, {exHi, 1.0},
				{(exLo + exHi) / 2.0, -1.0}, {(exLo + exHi) / 2.0, 1.0},
				{exLo, 0.0}, {exHi, 0.0},
			};
			for (double[] pt : points) {
				double ex = pt[0];
				double ey = pt[1];
				double d2 = ex * ex + ey * ey;
				// radial.x = ex * F должен остаться в [-1-off, 1-off],
				// radial.y = ey * F — в [-1, 1].
				double bound = Double.POSITIVE_INFINITY;
				if (ex > 1e-9) {
					bound = Math.min(bound, (1.0 - offSigned) / ex);
				} else if (ex < -1e-9) {
					bound = Math.min(bound, (-1.0 - offSigned) / ex);
				}
				if (ey > 1e-9) {
					bound = Math.min(bound, 1.0 / ey);
				} else if (ey < -1e-9) {
					bound = Math.min(bound, -1.0 / ey);
				}
				double allowed = bound - k1 * d2 - k2 * d2 * d2;
				size = Math.min(size, allowed);
			}
		}
		if (!Double.isFinite(size)) {
			size = 1.0;
		}
		return Math.max(0.05, Math.min(3.0, size));
	}

	/**
	 * Размер вписанной картинки (контента) внутри одного глаза в пикселях
	 * кадра: исходный кадр с его пропорциями, вписанный в половину экрана.
	 *
	 * @return {@code [contentW, contentH, marginX, marginY]} — размер и
	 * 		отступы от левого-нижнего угла глаза (Y — вниз для удобства
	 * 		мыши; в шейдер отступ по Y симметричен, но передаётся тот же).
	 */
	public static double[] contentRect(int frameW, int frameH) {
		double eyeW = frameW / 2.0;
		double eyeH = frameH;
		double fit = Math.min(eyeW / frameW, eyeH / frameH);
		double cw = frameW * fit;
		double ch = frameH * fit;
		double mx = (eyeW - cw) / 2.0;
		double my = (eyeH - ch) / 2.0;
		return new double[] {cw, ch, mx, my};
	}

	/** Коэффициент радиального изгиба в точке контентных NDC (как в шейдере). */
	public static double distortionFactor(double ex, double ey) {
		VrConfig config = VrConfig.get();
		double d2 = ex * ex + ey * ey;
		double factor = fitSize() + config.k1() * d2 + config.k2() * d2 * d2;
		return Math.max(0.05, factor);
	}

	/**
	 * Переводит сырую позицию мыши (пиксели окна, Y — вниз от верхнего
	 * края) в GUI-координаты исходного кадра по формуле шейдера.
	 * Результат зажимается в пределы экрана: курсор всегда отрисован
	 * в кадре и потому виден в обоих глазах.
	 *
	 * @return {@code [guiX, guiY]} или {@code null}, если размеры окна
	 * 		ещё неизвестны (стартовые кадры) — тогда вызывающий
	 * 		оставляет ванильное значение.
	 */
	public static double[] screenToGui(double rawX, double rawY, Window window) {
		int fbW = window.getScreenWidth();
		int fbH = window.getScreenHeight();
		int guiW = window.getGuiScaledWidth();
		int guiH = window.getGuiScaledHeight();
		if (fbW <= 0 || fbH <= 0 || guiW <= 0 || guiH <= 0) {
			return null;
		}

		VrConfig config = VrConfig.get();
		double eyeW = fbW / 2.0;
		boolean left = rawX < fbW * 0.5;
		double eyeX0 = left ? 0.0 : eyeW;

		double[] rect = contentRect(fbW, fbH);
		double cw = rect[0];
		double ch = rect[1];
		double mx = rect[2];
		double myTop = rect[3];

		// Контентный uv: u — по ширине картинки, v — вверх от её низа.
		double cu = (rawX - eyeX0 - mx) / cw;
		double cvDown = (rawY - myTop) / ch;
		double v = 1.0 - cvDown;

		double off = (left ? -1.0 : 1.0) * config.ipd();
		double ex = (cu * 2.0 - 1.0) - off;
		double ey = v * 2.0 - 1.0;

		double factor = distortionFactor(ex, ey) / config.scale();
		double srcU = ex * factor * 0.5 + 0.5 + off * 0.5;
		double srcV = ey * factor * 0.5 + 0.5;

		double guiX = clamp01(srcU) * guiW;
		double guiY = (1.0 - clamp01(srcV)) * guiH;
		return new double[] {guiX, guiY};
	}

	private static double clamp01(double v) {
		return Math.max(0.0, Math.min(1.0, v));
	}
}
