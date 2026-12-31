package com.trigalem.cardboardvr;

import com.mojang.blaze3d.platform.InputConstants;
import com.trigalem.cardboardvr.ui.VrConfigScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Клиентская точка входа: клавиша F8 включает/выключает VR-режим,
 * экран калибровки открывается клавишей из настроек управления
 * (по умолчанию не назначена — её можно повесить на любую клавишу)
 * или кнопкой «Настроить» в Mod Menu.
 */
public class CardboardVrSbsClient implements ClientModInitializer {
	/** Категория в настройках управления (ключ перевода key.categories.cardboardvr-sbs.main). */
	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(
					Identifier.fromNamespaceAndPath(CardboardVrSbs.MOD_ID, "main"));

	/**
	 * F8 — мгновенное включение/выключение VR в любом месте: в мире, в меню,
	 * в инвентаре. Значение — {@code InputConstants.KEY_F8} из 26.3.
	 */
	public static final KeyMapping TOGGLE_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.cardboardvr-sbs.toggle", InputConstants.KEY_F8, CATEGORY));

	/**
	 * Открытие экрана калибровки. По умолчанию не назначена (0 = unknown),
	 * чтобы не конфликтовать с чужими настройками; назначается в меню
	 * управления или открывается через Mod Menu.
	 */
	public static final KeyMapping OPEN_MENU_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.cardboardvr-sbs.open_menu", 0, CATEGORY));

	@Override
	public void onInitializeClient() {
		CardboardVrSbs.LOGGER.info("CardboardVR-SBS (MC 26.3, Fabric) загружается");

		// Загрузка конфига сразу, чтобы F8 работал с первого тика.
		VrConfig.get();

		ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
	}

	private void onEndClientTick(Minecraft minecraft) {
		// consumeClick() срабатывает ровно один раз на нажатие, в том числе при удержании.
		while (TOGGLE_KEY.consumeClick()) {
			boolean enabled = VrConfig.get().toggleEnabled();
			CardboardVrSbs.LOGGER.info("CardboardVR-SBS: {}", enabled ? "ON" : "OFF");
			notifyStatus(minecraft, enabled);
		}

		while (OPEN_MENU_KEY.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				minecraft.gui.setScreen(new VrConfigScreen(null));
			}
		}
	}

	/**
	 * Краткое уведомление в Action Bar над хотбаром: зелёное ВКЛ / красное ВЫКЛ.
	 * Работает в любом экране, потому что HUD существует всегда.
	 */
	private static void notifyStatus(Minecraft minecraft, boolean enabled) {
		if (minecraft.gui == null) {
			return;
		}
		MutableComponent message = Component.translatable(enabled
				? "cardboardvr-sbs.toast.on"
				: "cardboardvr-sbs.toast.off")
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		minecraft.gui.hud.setOverlayMessage(message, false);
	}
}
