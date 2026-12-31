package com.trigalem.cardboardvr;

import com.mojang.blaze3d.platform.Window;

/**
 * Геометрия окна глаза и линз — одна и та же математика для шейдера
 * и для мыши.
 *
 * <p>Каждый глаз — округлённый прямоугольник окна (как в просмотрщике
 * мобильного VR: картинка заполняет окно целиком, углы срезаны под
 * линзы шлема). Кадр «накрывает» окно с сохранением пропорций:
 * растяжения нет, по бокам может срезаться часть широкого кадра —
 * ползунок масштаба отодвигает картинку назад, если нужно видеть
 * больше. Дальше радиус гнётся полиномом Google Cardboard вокруг
 * центра линзы (сдвиг — IPD). Базовый коэффициент {@link #fitSize()}
 * подбирается так, чтобы изогнутая картинка не уезжала за текстуру.</p>
 *
 * <p>Мышь переводится ровно той же формулой, что и шейдер, а результат
 * зажимается в экран: курсор отрисован в исходном кадре и потому
 * виден в <b>обоих</b> глазах сразу, ровно под физической мышью.
 * Раньше курсор мог уехать за пределы видимой области одного глаза
 * (сильный IPD/дисторсия от старого конфига) и там пропадать —
 * теперь он прилипает к краю видимого, а не исчезает.</p>
 */
public final class VrMath {
	/** Отступ окна глаза от краёв половины экрана, доля стороны глаза. */
	public static final double WINDOW_MARGIN_FRAC = 0.035;
	/** Радиус закругления углов окна, доля меньшей стороны окна. */
	public static final double CORNER_RADIUS_FRAC = 0.16;

	private VrMath() {
	}

	/**
	 * Раскладка окна и картинки внутри одного глаза.
	 *
	 * @return {@code [winMarginX, winMarginY, winW, winH, contentOriginX,
	 * 		contentOriginY, contentW, contentH, cornerRadius]} в пикселях;
	 * 		origin — от левого-нижнего угла глаза (Y вверх), может быть
	 * 		отрицательным по X, когда картинка шире окна и срезана по бокам.
	 */
	public static double[] contentLayout(int destW, int destH, int srcW, int srcH) {
		double eyeW = destW / 2.0;
		double eyeH = destH;
		double mx = eyeW * WINDOW_MARGIN_FRAC;
		double my = eyeH * WINDOW_MARGIN_FRAC;
		double winW = eyeW - 2.0 * mx;
		double winH = eyeH - 2.0 * my;

		// Картинка накрывает окно целиком с сохранением пропорций.
		double fit = Math.max(winW / srcW, winH / srcH);
		double cw = srcW * fit;
		double ch = srcH * fit;
		double ox = mx + (winW - cw) / 2.0;
		double oy = my + (winH - ch) / 2.0;

		double corner = CORNER_RADIUS_FRAC * Math.min(winW, winH);
		return new double[] {mx, my, winW, winH, ox, oy, cw, ch, corner};
	}

	/**
	 * Базовый масштаб дисторсии (K[0]) в контентных NDC: наибольшее
	 * значение, при котором углы и края картинки после изгиба всё ещё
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

	/** Значение полинома дисторсии в точке контентных NDC (как в шейдере). */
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

		double[] layout = contentLayout(fbW, fbH, fbW, fbH);
		double contentOx = layout[4];
		double contentOyBottom = layout[5];
		double cw = layout[6];
		double ch = layout[7];

		// Контентный uv: u — по ширине картинки, v — вверх от её низа.
		double cu = (rawX - eyeX0 - contentOx) / cw;
		double topDown = fbH - contentOyBottom - ch;
		double cvDown = (rawY - topDown) / ch;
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
