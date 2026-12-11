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
 * Слой 3 — руки и предметы от первого лица. Три отдельные настройки:
 *
 * <ul>
 *   <li><b>Предмет / главная рука</b> ({@code handX/handY});</li>
 *   <li><b>Вторая рука</b> ({@code offhandX/offhandY});</li>
 *   <li><b>Голая рука</b> ({@code bareHandX/bareHandY}) — главная рука без предмета.</li>
 * </ul>
 *
 * <h2>Как именно масштабируется</h2>
 * <p>Каждая точка отрисовки в {@code FirstPersonHandsAndItemsRenderer} вызывается
 * с уже подготовленным {@code PoseStack}. Мы подменяем <b>аргумент-позу</b> этого
 * вызова на копию, домноженную слева на {@code scale(sx, sy, 1)}:</p>
 * <pre>
 *   PoseStack scaled = new PoseStack();
 *   scaled.mulPose(original.last().pose());      // все ванильные трансформации
 *   scaled.last().pose().scale(sx, sy, 1.0f);    // растяжение картинки
 * </pre>
 * <p>Так оригинальный стек не меняется вообще (никаких push/pop, которые можно
 * перепутать), а ванильные {@code pushPose/popPose} внутри методов остаются
 * сбалансированными. Замах, еда, арбалет, карта и т.п. работают как обычно.</p>
 *
 * <p>Почему масштаб модели = растяжение картинки: экранная координата вершины —
 * это {@code NDC.xy = (P * V * M * v).xy / w}, линейная функция от координат
 * вершины. Домножение модели слева на {@code scale(sx, sy, 1)} умножает итоговые
 * экранные X/Y на sx/sy — то же преобразование, что применяется к миру и к
 * интерфейсу.</p>
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandRenderMixin {
	/** Предмет в руке: отличаем главную руку от второй по параметру {@code hand}. */
	@ModifyArg(
			method = "submitArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"),
			index = 0)
	private PoseStack projectioncontrol$stretchHeldItem(
			PoseStack poseStack,
			PlayerRenderState playerState,
			FirstPersonHandsAndItemsRenderState state,
			float partialTicks,
			float xRot,
			InteractionHand hand,
			float attack,
			ItemStack itemStack,
			float inverseArmHeight,
			PoseStack originalPose,
			SubmitNodeCollector submitNodeCollector,
			int lightCoords) {
		boolean mainHand = hand == InteractionHand.MAIN_HAND;
		return projectioncontrol$scaled(poseStack,
				mainHand ? StretchState.handX() : StretchState.offhandX(),
				mainHand ? StretchState.handY() : StretchState.offhandY());
	}

	/**
	 * Рука — {@code renderPlayerHand(...)} внутри {@code renderPlayerArm(...)}.
	 * Именно здесь поза содержит полный свайп/наклон, и именно этот вызов рисует
	 * кожу руки (голую руку — тоже, когда предмета в руке нет).
	 */
	@ModifyArg(
			method = "renderPlayerArm",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;renderPlayerHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"),
			index = 0)
	private PoseStack projectioncontrol$stretchArm(
			PoseStack poseStack,
			SubmitNodeCollector submitNodeCollector,
			int lightCoords,
			float inverseArmHeight,
			float attackValue,
			HumanoidArm arm,
			PlayerRenderState playerState) {
		FirstPersonHandsAndItemsRenderState hands = playerState.firstPersonHandsAndItems;
		boolean mainArm = playerState.avatarRenderState != null
				&& arm == playerState.avatarRenderState.mainArm;
		boolean mainHandEmpty = hands == null || hands.mainHandItem == null || hands.mainHandItem.isEmpty();

		if (mainArm && mainHandEmpty) {
			// голая рука: отдельная настройка
			return projectioncontrol$scaled(poseStack, StretchState.bareHandX(), StretchState.bareHandY());
		}
		if (mainArm) {
			return projectioncontrol$scaled(poseStack, StretchState.handX(), StretchState.handY());
		}
		return projectioncontrol$scaled(poseStack, StretchState.offhandX(), StretchState.offhandY());
	}

	/** Копия позы с растяжением; исходная поза не меняется. */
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
