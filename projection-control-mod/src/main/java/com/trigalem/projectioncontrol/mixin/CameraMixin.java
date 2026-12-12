package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Слой 1 — игровой мир (3D-сцена).
 *
 * <p>Растяжение мира делается на уровне <b>размеров проекции</b>:
 * {@code width' = w · sx}, {@code height' = h · sy}. Матрица становится
 * {@code perspective(fov, (w·sx)/(h·sy), near, far)} — это и есть растяжение
 * (xfov = 2·atan(tan(vfov/2)·aspect)).</p>
 *
 * <h2>Почему подменяются аргументы, а не готовый {@code Projection}</h2>
 * <p>В прошлой версии масштаб применялся к уже посчитанному
 * {@code Projection.setSize(...)} дважды за кадр (до фрустума и в конце
 * {@code update()}). Так как {@code setSize} пишет значения в те же поля, из
 * которых читает, второй вызов умножал уже растянутые числа — мир получал
 * {@code sx²} вместо {@code sx}.</p>
 *
 * <p>Теперь подменяются <b>аргументы</b> вызова
 * {@code setupPerspective(zNear, zFar, fov, width, height)}: сколько бы раз метод
 * ни вызвался, в него каждый раз попадают одни и те же ванильные
 * {@code w, h} из окна, умноженные на коэффициент. Накопления нет по построению.</p>
 *
 * <h2>Отсечение чанков</h2>
 * <p>{@code createProjectionMatrixForCulling()} строит <b>свою</b> матрицу из
 * {@code window.getWidth()/getHeight()}, поэтому растянутый {@code Projection} на
 * неё не влияет. Чтобы чанки по краям растянутого кадра не пропадали, те же
 * множители применяются к ширине и высоте окна именно в этом методе.</p>
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	/** Ширина проекции: {@code setupPerspective(..., width, height)}, индекс 3. */
	@ModifyArg(
			method = "update",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"),
			index = 3)
	private float projectioncontrol$stretchProjectionWidth(float width) {
		return StretchState.isWorldActive() ? width * StretchState.worldX() : width;
	}

	/** Высота проекции: тот же вызов, индекс 4. */
	@ModifyArg(
			method = "update",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"),
			index = 4)
	private float projectioncontrol$stretchProjectionHeight(float height) {
		return StretchState.isWorldActive() ? height * StretchState.worldY() : height;
	}

	/**
	 * Фрустум отсечения: подменяем размеры окна внутри
	 * {@code createProjectionMatrixForCulling()}, чтобы соотношение сторон в
	 * отсечении совпадало с нарисованным кадром.
	 */
	@Redirect(
			method = "createProjectionMatrixForCulling",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I"))
	private int projectioncontrol$cullWidth(com.mojang.blaze3d.platform.Window window) {
		return projectioncontrol$scaledDimension(window.getWidth(), StretchState.worldX());
	}

	@Redirect(
			method = "createProjectionMatrixForCulling",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/platform/Window;getHeight()I"))
	private int projectioncontrol$cullHeight(com.mojang.blaze3d.platform.Window window) {
		return projectioncontrol$scaledDimension(window.getHeight(), StretchState.worldY());
	}

	@Unique
	private static int projectioncontrol$scaledDimension(int value, float scale) {
		if (!StretchState.isWorldActive()) {
			return value;
		}
		int scaled = Math.round(value * scale);
		return Math.max(1, scaled);
	}
}
