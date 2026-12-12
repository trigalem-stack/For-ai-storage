package com.trigalem.projectioncontrol.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.trigalem.projectioncontrol.StretchState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Слой 4 — руки и предметы от первого лица. Три независимые настройки:
 *
 * <ul>
 *   <li><b>Предмет в главной руке</b> — {@code handX/handY};</li>
 *   <li><b>Вторая рука</b> (offhand) — {@code offhandX/offhandY};</li>
 *   <li><b>Голая рука</b> (главная рука без предмета) — {@code bareHandX/bareHandY}.</li>
 * </ul>
 *
 * <h2>Как масштабируется</h2>
 * <p>Экранная координата вершины — это {@code NDC.xy = (P·V·M·v).xy / w}, линейная
 * функция координат вершины. Домножение матрицы модели слева на
 * {@code scale(sx, sy, 1)} умножает итоговые экранные X/Y на {@code sx/sy} — то же
 * преобразование, что применяется к миру и к интерфейсу. Замах, еда, арбалет, лук,
 * трезубец и карта остаются ванильными.</p>
 *
 * <h2>Контракт {@code @ModifyArg} (главная причина прошлого падения)</h2>
 * <p>Обработчик {@code @ModifyArg} получает аргументы <b>целевого вызова</b> (того,
 * на который указывает {@code target}), а не внешнего метода. Первые параметры
 * обработчика должны совпадать с аргументами цели по типам, и только затем можно
 * добавлять захват аргументов внешнего метода. Если перепутать — Mixin падает с
 * {@code InvalidInjectionException: targets a method with an invalid signature}.</p>
 *
 * <p>Обратите внимание: {@code PoseStack.scale(float,float,float)} существует как
 * удобный метод, но здесь он не годится — он обновляет нормали вершины, а нам нужно
 * чистое домножение матрицы в конце стека.</p>
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandRenderMixin {
	/**
	 * Предмет в руке.
	 *
	 * <p>Цель — {@code ItemStackRenderState.submit(PoseStack, SubmitNodeCollector, int,
	 * int, int)}; поэтому первые пять параметров обработчика — ровно эти, далее идут
	 * аргументы внешнего {@code submitArmWithItem}.</p>
	 */
	@ModifyArg(
			method = "submitArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"),
			index = 0)
	private PoseStack projectioncontrol$stretchHeldItem(PoseStack originalPose,
			SubmitNodeCollector submitNodeCollector, int lightCoords, int overlayCoords, int outlineColor,
			PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState state,
			float partialTicks,
			float xRot,
			InteractionHand hand,
			float attack,
			ItemStack itemStack,
			float inverseArmHeight,
			PoseStack methodPose,
			SubmitNodeCollector methodCollector,
			int methodLightCoords) {
		boolean mainHand = hand == InteractionHand.MAIN_HAND;
		return projectioncontrol$scaled(originalPose,
				mainHand ? StretchState.handX() : StretchState.offhandX(),
				mainHand ? StretchState.handY() : StretchState.offhandY());
	}

	/**
	 * Рука (голая или держащая карту).
	 *
	 * <p>Цель — {@code renderPlayerHand(PoseStack, SubmitNodeCollector, int,
	 * HumanoidArm, PlayerRenderState)}, вызываемый из {@code renderPlayerArm}
	 * последней строкой метода: поза уже содержит весь свайп и наклон, а сам метод
	 * рисует кожу руки. Ограничение {@code method = "renderPlayerArm"} отсекает
	 * второй вызов {@code renderPlayerHand} (из {@code renderMapHand}), поэтому
	 * карта в руке не растягивается дважды.</p>
	 */
	@ModifyArg(
			method = "renderPlayerArm",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;renderPlayerHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"),
			index = 0)
	private PoseStack projectioncontrol$stretchArm(PoseStack originalPose,
			SubmitNodeCollector submitNodeCollector, int lightCoords,
			HumanoidArm arm, PlayerRenderState playerState,
			PoseStack methodPose,
			SubmitNodeCollector methodCollector,
			int methodLightCoords,
			float inverseArmHeight,
			float attackValue,
			HumanoidArm methodArm,
			PlayerRenderState methodPlayerState) {
		FirstPersonHandsAndItemsRenderState hands = methodPlayerState.firstPersonHandsAndItems;
		boolean mainArm = methodPlayerState.avatarRenderState != null
				&& methodArm == methodPlayerState.avatarRenderState.mainArm;
		boolean mainHandEmpty = hands.mainHandItem.isEmpty();

		if (mainArm && mainHandEmpty) {
			// голая рука — своя настройка
			return projectioncontrol$scaled(originalPose,
					StretchState.bareHandX(), StretchState.bareHandY());
		}
		if (mainArm) {
			return projectioncontrol$scaled(originalPose,
					StretchState.handX(), StretchState.handY());
		}
		return projectioncontrol$scaled(originalPose,
				StretchState.offhandX(), StretchState.offhandY());
	}

	/**
	 * Копия позы с растяжением: все ванильные трансформации сохраняются, сверху
	 * домножается {@code scale(sx, sy, 1)}. Если растяжение не нужно — возвращается
	 * исходный объект без лишних выделений памяти.
	 */
	@Unique
	private static PoseStack projectioncontrol$scaled(PoseStack source, float scaleX, float scaleY) {
		if (source == null || (scaleX == 1.0f && scaleY == 1.0f)) {
			return source;
		}
		PoseStack copy = new PoseStack();
		copy.mulPose(source.last().pose());
		copy.last().pose().scale(scaleX, scaleY, 1.0f);
		return copy;
	}
}
