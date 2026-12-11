package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Слой 3 — руки и предметы от первого лица.
 *
 * <p>В 26.3 руки рисует {@code FirstPersonHandsAndItemsRenderer.submitHandsWithItems(...)}.
 * Метод получает {@code PoseStack}, в котором уже учтён поворот камеры, один раз
 * правит его под кивок/покачивание и затем внутри собственных
 * {@code pushPose()/popPose()} строит все элементы руки. Мы добавляем строго
 * парный push/scale/pop вокруг всего тела метода — поэтому ванильные позы рук
 * остаются сбалансированными и все анимации (замах, еда, арбалет, карта) не
 * ломаются, а масштабируется ровно итоговая картинка руки.</p>
 *
 * <p>Почему масштаб модели = растяжение картинки: экранная координата вершины —
 * это {@code NDC.xy = (P * V * M * v).xy / w}, линейная функция от координат
 * вершины. Домножение модели слева на {@code scale(sx, sy, 1)} умножает итоговые
 * экранные X/Y на sx/sy — то же самое преобразование, что применяется к миру и
 * к интерфейсу. Все три слоя согласованы, рука растягивается вместе с миром.</p>
 *
 * <p>Корректно наследуются: поворот (рука ходит за камерой, т.к. поворот в позе
 * стоит до нашего масштаба), замах/использование предмета (внутренние
 * {@code pushPose/popPose} методов остаются сбалансированными), а также
 * отсечение — {@code Frustum.isVisible(AABB)} трансформирует бокс тем же
 * {@code PoseStack}, поэтому рука не «исчезает» на краях кадра.</p>
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandRenderMixin {
	/** Признак того, что наш pushPose выполнен и его надо снять. */
	@Unique
	private boolean projectioncontrol$posePushed;

	@Inject(method = "submitHandsWithItems", at = @At("HEAD"))
	private void projectioncontrol$pushHandStretch(float partialTicks, PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector, PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		// Ничего не оставляем от прошлого кадра, даже если он завершился исключением.
		this.projectioncontrol$posePushed = false;
		if (poseStack == null || !StretchState.isHandActive()) {
			return;
		}
		poseStack.pushPose();
		poseStack.last().pose().scale(StretchState.handX(), StretchState.handY(), 1.0f);
		this.projectioncontrol$posePushed = true;
	}

	@Inject(method = "submitHandsWithItems", at = @At("RETURN"))
	private void projectioncontrol$popHandStretch(float partialTicks, PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector, PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		if (this.projectioncontrol$posePushed && poseStack != null) {
			poseStack.popPose();
		}
		this.projectioncontrol$posePushed = false;
	}
}
