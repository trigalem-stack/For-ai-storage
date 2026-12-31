package com.trigalem.cardboardvr;

import com.mojang.blaze3d.platform.Window;

/**
 * Геометрия линз — одна и та же математика для шейдера и для мыши.
 *
 * <p>Алгоритм взят из классической реализации «lens distortion» для
 * мобильного VR (Dolphin Emulator, `dolphin-emu/dolphin#4209`, по
 * подходу Google Cardboard SDK): каждый глаз — прямоугольная половина
 * экрана, координаты переводятся в по-глазные NDC, радиус гнётся
 * Брауном–Конради, потом обратно в UV исходного кадра. Никакой
 * нарисованной круглой маски: круглый вьюпорт дают сами линзы шлема,
 * а кадр целиком влезает в каждый глаз (базовый масштаб
 * {@link #fitSize()} подбирается так, чтобы даже углы кадра после
 * дисторсии оставались внутри текстуры).</p>
 *
 * <p>Мышь переводится ровно той же формулой, что и шейдер: курсор,
 * нарисованный игрой в исходный кадр, появляется в окуляре ровно под
 * физической мышью, и клик уходит в ту точку кадра, которую игрок
 * видит под курсором, — в любом месте прямоугольного глаза, без
 * «мёртвых зон».</p>
 */
public final class VrMath {
	private VrMath() {
	}

	/**
	 * Базовый масштаб дисторсии: наибольшее значение, при котором углы
	 * и края кадра после изгиба всё ещё попадают в текстуру. Считается
	 * по границам по-глазного прямоугольника для обоих знаков IPD.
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

	/** Коэффициент радиального изгиба в точке по-глазного NDC (как в шейдере). */
	public static double distortionFactor(double ex, double ey) {
		VrConfig config = VrConfig.get();
		double d2 = ex * ex + ey * ey;
		double factor = fitSize() + config.k1() * d2 + config.k2() * d2 * d2;
		return Math.max(0.05, factor);
	}

	/**
	 * Переводит сырую позицию мыши (пиксели окна, Y — вниз от верхнего
	 * края, как её отдаёт GLFW/SDL) в GUI-координаты исходного кадра по
	 * формуле шейдера.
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

		// По-глазной uv: u — по ширине половины, v — вверх от низа (GL).
		double u = (rawX - eyeX0) / eyeW;
		double v = 1.0 - rawY / fbH;

		double off = (left ? -1.0 : 1.0) * config.ipd();
		double ex = (u * 2.0 - 1.0) - off;
		double ey = v * 2.0 - 1.0;

		double factor = distortionFactor(ex, ey) / config.scale();
		double srcU = ex * factor * 0.5 + 0.5 + off * 0.5;
		double srcV = ey * factor * 0.5 + 0.5;

		double guiX = srcU * guiW;
		double guiY = (1.0 - srcV) * guiH;
		return new double[] {guiX, guiY};
	}
}
