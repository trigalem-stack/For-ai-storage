package com.trigalem.projectioncontrol.mixin;

import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.Projection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Слой 1 — игровой мир (3D-сцена / камера).
 *
 * <p>В 26.3 камера держит один объект {@link Projection}, из которого выводится
 * всё, что зависит от соотношения сторон:</p>
 * <ul>
 *   <li>{@code cameraState.projectionMatrix} — проекция, с которой рисуется весь
 *       3D-мир (её забирает {@code GameRenderer.renderLevel()});</li>
 *   <li>{@code createProjectionMatrixForCulling()} — фрустум отсечения чанков;</li>
 *   <li>{@code getNearPlane()} — невидимый луч прицела (блок/моб под курсором).</li>
 * </ul>
 *
 * <p>Подменяем только размеры проекции: {@code width = w * sx},
 * {@code height = h * sy}. Матрица становится
 * {@code perspective(fov, (w*sx)/(h*sy), near, far)} — это и есть растяжение
 * (xfov = 2·atan(tan(vfov/2) · aspect)).</p>
 *
 * <h2>Почему два хука</h2>
 * <p>Порядок внутри {@code Camera.update()}:</p>
 * <pre>
 *   ... fov = ...; hudFov = ...;
 *   prepareCullFrustum(viewRot, createProjectionMatrixForCulling(), pos);  // (1) отсечение
 *   setupPerspective(0.05f, depthFar, fov, windowWidth, windowHeight);     // (2) реальные размеры
 * </pre>
 * <p>(1) читает проекцию <i>до</i> (2), поэтому растянуть её надо дважды за кадр:
 * до {@code prepareCullFrustum} (тогда чанки, видимые в растянутом кадре, не
 * отсекаются) и после {@code setupPerspective} (тогда мир и прицел рисуются по
 * растянутой матрице). Следующий кадр начинается с ванильных значений —
 * ничего не накапливается.</p>
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	/** Проекция камеры: {@code private final Projection projection = new Projection()}. */
	@Shadow
	@Final
	private Projection projection;

	/** Перед расчётом фрустума отсечения — чтобы не терять чанки по краям. */
	@Inject(
			method = "update",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/Camera;prepareCullFrustum(Lorg/joml/Matrix4fc;Lorg/joml/Matrix4f;Lnet/minecraft/world/phys/Vec3;)V",
					shift = At.Shift.BEFORE))
	private void projectioncontrol$stretchBeforeCulling(CallbackInfo ci) {
		this.projectioncontrol$applyStretch();
	}

	/** После setupPerspective — чтобы растянутой была матрица, которой рисуется мир. */
	@Inject(method = "update", at = @At("RETURN"))
	private void projectioncontrol$stretchForRendering(CallbackInfo ci) {
		this.projectioncontrol$applyStretch();
	}

	@Unique
	private void projectioncontrol$applyStretch() {
		if (!StretchState.isWorldActive()) {
			return;
		}
		float width = this.projection.width();
		float height = this.projection.height();
		if (width <= 0.0f || height <= 0.0f) {
			return;
		}
		this.projection.setSize(
				width * StretchState.worldX(),
				height * StretchState.worldY());
	}
}
