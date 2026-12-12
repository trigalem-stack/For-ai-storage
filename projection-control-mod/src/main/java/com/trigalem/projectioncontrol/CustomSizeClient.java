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
public class CustomSizeClient implements ClientModInitializer {
	/** Категория в настройках управления (ключ перевода key.categories.custom-size). */
	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(
					Identifier.fromNamespaceAndPath(CustomSize.MOD_ID, "main"));

	/**
	 * V — мгновенное вкл/выкл прямо в игре, без меню.
	 * В 26.3 API переехало в {@code fabric-key-mapping-api-v1}
	 * ({@code net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper}).
	 * Значение 25 = {@code InputConstants.KEY_V} (LWJGL GLFW больше не доступен).
	 */
	public static final KeyMapping TOGGLE_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.custom-size.toggle", 25, CATEGORY));

	/**
	 * R — открыть экран настроек с живым предпросмотром. Значение 21 = {@code InputConstants.KEY_R}.
	 */
	public static final KeyMapping OPEN_MENU_KEY = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.custom-size.open_menu", 21, CATEGORY));

	@Override
	public void onInitializeClient() {
		CustomSize.LOGGER.info("Projection Control (MC 26.3, Fabric) загружается");

		// Загрузка конфига сразу, чтобы эффект применился до первого кадра.
		CustomSizeConfig.get();

		ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
	}

	private void onEndClientTick(Minecraft minecraft) {
		// consumeClick() срабатывает ровно один раз на нажатие, в том числе при удержании.
		while (TOGGLE_KEY.consumeClick()) {
			// В главном меню переключать нечего: сцены нет, растягивать не к чему.
			// Клавиша «съедается» в любом случае, чтобы не срабатывала в игре,
			// если нажали её на титульном экране.
			if (!WorldGate.inWorld()) {
				continue;
			}
			boolean enabled = CustomSizeConfig.get().toggleEnabled();
			CustomSize.LOGGER.info("Projection Control: {}", enabled ? "ON" : "OFF");
			notifyStatus(minecraft, enabled);
		}

		while (OPEN_MENU_KEY.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				// Вне мира экран тоже открывается — но с заблокированным
				// переключателем, чтобы мод нельзя было включить в меню.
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
						? "custom-size.toast.on"
						: "custom-size.toast.off")
				.withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);
		// animate = false: при быстром переключении текст не переливается радугой
		minecraft.gui.hud.setOverlayMessage(message, false);
	}
}
