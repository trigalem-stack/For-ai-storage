package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Слой 4 — руки и предметы от первого лица. Отдельные настройки:
 *
 * <ul>
 *   <li><b>Предмет в главной руке</b> — {@code handX/handY};</li>
 *   <li><b>Вторая рука</b> (и её предмет) — {@code offhandX/offhandY};</li>
 *   <li><b>Голая рука</b> (главная рука без предмета) — {@code bareHandX/bareHandY}.</li>
 * </ul>
 *
 * <h2>Почему НЕ {@code @ModifyArg}</h2>
 * <p>В Mixin 0.8.7 (он же в Fabric Loader 0.20.1) {@code @ModifyArg} работает в
 * двух режимах, и <b>ни один не допускает лишних параметров</b>:</p>
 * <pre>
 *   singleArgMode = methodArgs.length == 1;              // ровно один параметр
 *   if (!Arrays.equals(originalArgs, methodArgs)) throw; // или ТОЧНОЕ совпадение
 * </pre>
 * <p>Поэтому нельзя «взять пять аргументов цели и добавить ещё аргументы внешнего
 * метода» — это падает на старте с {@code invalid signature}, и игра закрывается
 * с кодом 1 ещё до меню. Именно так ломалось дважды.</p>
 *
 * <h2>Что используется вместо него</h2>
 * <p>Хук на <b>вход</b> в {@code submitArmWithItem}. В этот момент на стеке позы
 * уже стоит ванильная трансформация для конкретной руки (её сделал вызывающий
 * код), а предмет и рука рисуются <b>ниже по методу</b>. Значит достаточно
 * один раз домножить вершину стека на {@code scale(sx, sy, 1)} — и растянется
 * всё содержимое этого вызова: и 3D-модель предмета, и 2D-иконка (она
 * отрисовывается с той же позой), и сама рука.</p>
 *
 * <p>Так как метод сам начинается с {@code poseStack.pushPose()} и заканчивается
 * {@code poseStack.popPose()}, наше изменение живёт ровно внутри вызова: следующий
 * вызов (вторая рука) получает чистый стек и свои коэффициенты. Восстанавливать
 * ничего не нужно, и состояния между кадрами не остаётся.</p>
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandRenderMixin {
	/**
	 * Вход в {@code submitArmWithItem}: растягиваем позу под нужную настройку.
	 *
	 * <p>Сигнатура хендлера для {@code @Inject} — это <b>аргументы целевого
	 * метода</b> плюс {@link CallbackInfo}, что и записано в параметрах.</p>
	 */
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void customsize$stretchHandContents(PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState state,
			float partialTicks,
			float xRot,
			InteractionHand hand,
			float attack,
			ItemStack itemStack,
			float inverseArmHeight,
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			int lightCoords,
			CallbackInfo ci) {
		if (poseStack == null || poseStack.isEmpty()) {
			return;
		}

		float scaleX = 1.0f;
		float scaleY = 1.0f;

		if (hand == InteractionHand.MAIN_HAND) {
			if (itemStack != null && itemStack.isEmpty()) {
				// главная рука без предмета — голая рука
				scaleX = StretchState.bareHandX();
				scaleY = StretchState.bareHandY();
			} else {
				scaleX = StretchState.handX();
				scaleY = StretchState.handY();
			}
		} else {
			// вторая рука: и предмет в ней, и сама рука
			scaleX = StretchState.offhandX();
			scaleY = StretchState.offhandY();
		}

		if (scaleX == 1.0f && scaleY == 1.0f) {
			return;
		}
		customsize$scaleTop(poseStack, scaleX, scaleY);
	}

	/**
	 * Домножает верхнюю матрицу стека на масштаб.
	 *
	 * <p>Работает через {@code PoseStack.scale}, который есть в 26.3 и обновляет
	 * и матрицу, и нормали вершин — поэтому освещение растянутой модели остаётся
	 * корректным.</p>
	 */
	@Unique
	private static void customsize$scaleTop(PoseStack poseStack, float scaleX, float scaleY) {
		poseStack.scale(scaleX, scaleY, 1.0f);
	}
}
