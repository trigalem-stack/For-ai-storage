package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Слой 1 — игровой мир (3D-сцена).
 *
 * <h2>Что растягивается</h2>
 * <p>Проекция камеры строится в {@code setupPerspective(zNear, zFar, fov, width,
 * height)}. Растяжение мира — это {@code width' = w·sx}, {@code height' = h·sy}:
 * матрица становится {@code perspective(fov, (w·sx)/(h·sy), near, far)}, то есть
 * картинка растягивается точно так же, как при смене соотношения сторон.</p>
 *
 * <h2>Почему {@code @Redirect}, а не {@code @ModifyArg}</h2>
 * <p>В Mixin 0.8.7 (в нём работает Fabric Loader 0.20.1) {@code @ModifyArg}
 * принимает обработчик только двух видов: <b>ровно с одним параметром</b> или с
 * <b>точно такими же</b> параметрами, как у целевого вызова. Обработчик с двумя
 * параметрами на вызов с пятью аргументами падает на старте с
 * {@code InvalidInjectionException: invalid signature} — игра закрывается с кодом 1.</p>
 *
 * <p>{@code @Redirect} в этом смысле удобнее: он перехватывает <b>вызов целиком</b>,
 * и обработчик обязан повторять аргументы этого вызова. Ровно это и нужно: взять
 * ванильные {@code w, h} из {@code Window} и умножить на коэффициенты.</p>
 *
 * <h2>Отсечение чанков</h2>
 * <p>{@code createProjectionMatrixForCulling()} строит <b>свою</b> матрицу из
 * {@code window.getWidth()/getHeight()}, поэтому растянутый {@code Projection} на
 * неё не влияет. Чтобы чанки по краям растянутого кадра не пропадали, те же
 * множители применяются к размерам окна именно в этом методе.</p>
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	/**
	 * Проекция мира.
	 *
	 * <p>{@code Camera.update()} вызывает приватный {@code Camera.setupPerspective(...)},
	 * а тот — {@code Projection.setupPerspective(...)}. {@code @Redirect} ищет вызов
	 * <b>внутри указанного метода</b>, поэтому цель — именно {@code Camera.setupPerspective}:
	 * её аргументы и подменяем.</p>
	 *
	 * <p>Почему {@code @Redirect}, а не {@code @ModifyArg}: в Mixin 0.8.7
	 * {@code @ModifyArg} принимает обработчик только с <b>одним</b> параметром или с
	 * <b>точно теми же</b>, что у вызова. Обработчик с двумя параметрами на вызов с
	 * пятью аргументами падает на старте ({@code invalid signature}), и игра
	 * закрывается с кодом 1.</p>
	 */
	@Redirect(
			method = "update",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/Camera;setupPerspective"))
	private void customsize$stretchPerspective(Camera camera, float zNear, float zFar,
			float fov, float width, float height) {
		if (StretchState.isWorldActive()) {
			width *= StretchState.worldX();
			height *= StretchState.worldY();
		}
		((CameraAccessor) camera).customsize$setupPerspective(zNear, zFar, fov, width, height);
	}

	/** Ширина окна для фрустума отсечения — с тем же коэффициентом. */
	@Redirect(
			method = "createProjectionMatrixForCulling",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/platform/Window;getWidth"))
	private int customsize$cullWidth(com.mojang.blaze3d.platform.Window window) {
		return customsize$scaledDimension(window.getWidth(), StretchState.worldX());
	}

	/** Высота окна для фрустума отсечения. */
	@Redirect(
			method = "createProjectionMatrixForCulling",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/platform/Window;getHeight"))
	private int customsize$cullHeight(com.mojang.blaze3d.platform.Window window) {
		return customsize$scaledDimension(window.getHeight(), StretchState.worldY());
	}

	private static int customsize$scaledDimension(int value, float scale) {
		if (!StretchState.isWorldActive()) {
			return value;
		}
		return Math.max(1, Math.round(value * scale));
	}
}
