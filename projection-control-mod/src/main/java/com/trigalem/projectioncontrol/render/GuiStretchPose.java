package com.trigalem.projectioncontrol.render;

import org.joml.Matrix3x2fStack;

/**
 * Стек 2D-позы интерфейса с уже применённым растяжением.
 *
 * <p>{@link Matrix3x2fStack} наследует {@code Matrix3x2f} и всегда представляет
 * <b>верхнюю</b> матрицу стека, поэтому копирование сводится к {@code set(...)}
 * (переносит текущую матрицу) и одному {@code pushMatrix()} на все элементы
 * кадра.
 *
 * <p>Уровней стека должно хватить с запасом: глубина ограничена размером,
 * заданным в конструкторе, а ванильный код активно пользуется push/pop
 * (тултипы, обрезка, предметы, текст). Поэтому берём {@link #STACK_SIZE} —
 * заметно больше ванильных 16.</p>
 *
 * <p>При выключенном слое копия не создаётся вовсе — используется ванильный
 * стек.</p>
 */
public final class GuiStretchPose {
	/** Размер стека копии: с запасом под ванильные push/pop внутри кадра. */
	private static final int STACK_SIZE = 64;

	private GuiStretchPose() {
	}

	/**
	 * Возвращает стек для кадра: ванильный, если растяжение не нужно, иначе
	 * копию с применённым масштабом.
	 */
	public static Matrix3x2fStack of(Matrix3x2fStack seed) {
		if (!GuiStretch.active()) {
			return seed;
		}
		Matrix3x2fStack stretched = new Matrix3x2fStack(STACK_SIZE);
		stretched.set(seed);
		GuiStretch.applyToSeed(stretched);
		return stretched;
	}
}
