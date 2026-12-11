package com.trigalem.projectioncontrol;

import com.trigalem.projectioncontrol.ui.StretchConfigScreen;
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
 * Клиентская точка входа: регистрирует две горячие клавиши и обрабатывает их
 * каждый тик. Никаких серверных зависимостей — мод чисто клиентский.
 */
public class ProjectionControlClient implements ClientModInitializer {
	/** Категория в настройках управления (ключ перевода key.categories.projection-control). */
	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(
					Identifier.fromNamespaceAndPath(ProjectionControl.MOD_ID, "main"));

	/**
	 * V — мгновенное вкл/выкл прямо в игре, без меню.
	 * В 26.3 API переехало в {@code fabric-key-mapping-api-v1}
	 * ({@code net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper}).
	 * Значение 25 = {@code InputConstants.KEY_V} (LWJGL GLFW больше не доступен).
	 */
	public static final KeyMapping TOGGLE_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.projection-control.toggle", 25, CATEGORY));

	/**
	 * R — открыть экран настроек с живым предпросмотром. Значение 21 = {@code InputConstants.KEY_R}.
	 */
	public static final KeyMapping OPEN_MENU_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.projection-control.open_menu", 21, CATEGORY));

	@Override
	public void onInitializeClient() {
		ProjectionControl.LOGGER.info("Projection Control (MC 26.3, Fabric) загружается");

		// Загрузка конфига сразу, чтобы эффект применился до первого кадра.
		ProjectionControlConfig.get();

		ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
	}

	private void onEndClientTick(Minecraft minecraft) {
		// consumeClick() срабатывает ровно один раз на нажатие, в том числе при удержании.
		while (TOGGLE_KEY.consumeClick()) {
			boolean enabled = ProjectionControlConfig.get().toggleEnabled();
			ProjectionControl.LOGGER.info("Projection Control: {}", enabled ? "ON" : "OFF");
			notifyStatus(minecraft, enabled);
		}

		while (OPEN_MENU_KEY.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				minecraft.gui.setScreen(new StretchConfigScreen(null));
			}
		}
	}

	/**
	 * Короткое уведомление в Action Bar над хотбаром: зелёное ВКЛ / красное ВЫКЛ.
	 *
	 * <p>В 26.3 action bar — это {@code Hud.setOverlayMessage(Component, boolean)}.
	 * Ключ перевода даёт текст, стиль задаёт цвет (GREEN/RED).</p>
	 */
	private static void notifyStatus(Minecraft minecraft, boolean enabled) {
		if (minecraft.gui == null) {
			return;
		}
		MutableComponent message = Component.translatable(enabled
						? "projection-control.toast.on"
						: "projection-control.toast.off")
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		// animate = false: при быстром переключении текст не переливается радугой
		minecraft.gui.hud.setOverlayMessage(message, false);
	}
}
