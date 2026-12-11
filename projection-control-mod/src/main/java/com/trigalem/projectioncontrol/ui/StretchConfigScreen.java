package com.trigalem.projectioncontrol.ui;

import com.trigalem.projectioncontrol.ProjectionControlConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Экран настроек растяжения с живым предпросмотром.
 *
 * <p>Экран не ставит игру на паузу ({@link #isPauseScreen()} = false) и не
 * закрашивает фон: мир, интерфейс и руки продолжают рисоваться позади, поэтому
 * любой сдвиг ползунка сразу виден в игре.</p>
 *
 * <p>Состав: крупная кнопка вкл/выкл (синхронизирована с горячей клавишей),
 * шесть слайдеров 0.50..2.00 с шагом 0.01 (Мир X/Y, Интерфейс X/Y, Рука X/Y),
 * отдельная кнопка сброса у каждого ползунка, четыре кнопки-пресета и «Готово».
 * Все изменения сразу пишутся в config/projection-control.json.</p>
 */
public class StretchConfigScreen extends Screen {
	private static final int SLIDER_WIDTH = 150;
	private static final int RESET_WIDTH = 48;
	private static final int GAP = 4;
	private static final int ROW_HEIGHT = 20;

	private final @Nullable Screen parent;
	private final List<ValueSlider> sliders = new ArrayList<>();

	public StretchConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("projection-control.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.sliders.clear();
		ProjectionControlConfig config = ProjectionControlConfig.get();

		final int centerX = this.width / 2;
		final int fullWidth = SLIDER_WIDTH + GAP + RESET_WIDTH;
		final int left = centerX - fullWidth / 2;
		int y = Math.max(26, this.height / 2 - 78);

		// --- Крупная кнопка-переключатель (Вкл / Выкл) ---
		this.addRenderableWidget(Button.builder(toggleLabel(config.isEnabled()), button -> {
			boolean enabled = ProjectionControlConfig.get().toggleEnabled();
			button.setMessage(toggleLabel(enabled));
		}).bounds(left, y, fullWidth, ROW_HEIGHT).build());
		y += ROW_HEIGHT + 8;

		// --- Мир ---
		y = this.addRow(y, left, "projection-control.screen.world_x",
				() -> ProjectionControlConfig.get().getWorldX(),
				value -> ProjectionControlConfig.get().setWorldX(value));
		y = this.addRow(y, left, "projection-control.screen.world_y",
				() -> ProjectionControlConfig.get().getWorldY(),
				value -> ProjectionControlConfig.get().setWorldY(value));

		// --- Интерфейс ---
		y = this.addRow(y, left, "projection-control.screen.gui_x",
				() -> ProjectionControlConfig.get().getGuiX(),
				value -> ProjectionControlConfig.get().setGuiX(value));
		y = this.addRow(y, left, "projection-control.screen.gui_y",
				() -> ProjectionControlConfig.get().getGuiY(),
				value -> ProjectionControlConfig.get().setGuiY(value));

		// --- Рука и предметы ---
		y = this.addRow(y, left, "projection-control.screen.hand_x",
				() -> ProjectionControlConfig.get().getHandX(),
				value -> ProjectionControlConfig.get().setHandX(value));
		y = this.addRow(y, left, "projection-control.screen.hand_y",
				() -> ProjectionControlConfig.get().getHandY(),
				value -> ProjectionControlConfig.get().setHandY(value));

		// --- Пресеты: 2 колонки ---
		y += 6;
		int presetWidth = (fullWidth - GAP) / 2;
		int secondColumn = left + presetWidth + GAP;

		this.addPreset(left, y, presetWidth, "projection-control.screen.preset.16_9", 1.00f, 1.00f);
		this.addPreset(secondColumn, y, presetWidth, "projection-control.screen.preset.4_3", 4.0f / 3.0f, 1.00f);
		y += ROW_HEIGHT + 2;
		this.addPreset(left, y, presetWidth, "projection-control.screen.preset.5_4", 5.0f / 4.0f, 1.00f);
		this.addPreset(secondColumn, y, presetWidth, "projection-control.screen.preset.1_1", 0.50f, 2.00f);
		y += ROW_HEIGHT + 8;

		// --- Готово ---
		this.addRenderableWidget(Button.builder(Component.translatable("projection-control.screen.done"),
						button -> this.onClose())
				.bounds(centerX - 100, Math.min(y, this.height - 26), 200, ROW_HEIGHT).build());
	}

	/** Одна строка: ползунок + кнопка сброса именно этого ползунка в 1.00. */
	private int addRow(int y, int left, String translationKey,
			Supplier<Float> getter, Consumer<Float> setter) {
		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				left, y, SLIDER_WIDTH, ROW_HEIGHT, translationKey, getter,
				value -> {
					setter.accept(value);
					// Сохраняем сразу — настройки не должны теряться при вылете.
					ProjectionControlConfig.get().save();
				}));
		this.sliders.add(slider);

		this.addRenderableWidget(Button.builder(Component.translatable("projection-control.screen.reset"),
						button -> slider.resetToDefault())
				.bounds(left + SLIDER_WIDTH + GAP, y, RESET_WIDTH, ROW_HEIGHT).build());
		return y + ROW_HEIGHT + 4;
	}

	/**
	 * Пресет применяется ко всем трём слоям одновременно.
	 * «16:9 Сброс» (1.00 / 1.00) возвращает всё к ванильному виду.
	 */
	private void addPreset(int x, int y, int width, String translationKey, float targetX, float targetY) {
		this.addRenderableWidget(Button.builder(Component.translatable(translationKey), button -> {
			ProjectionControlConfig config = ProjectionControlConfig.get();
			config.setWorldX(targetX);
			config.setWorldY(targetY);
			config.setGuiX(targetX);
			config.setGuiY(targetY);
			config.setHandX(targetX);
			config.setHandY(targetY);
			config.save();
			this.syncSliders();
		}).bounds(x, y, width, ROW_HEIGHT).build());
	}

	/** Подтягивает все ползунки к текущим значениям конфига (после пресета). */
	private void syncSliders() {
		for (ValueSlider slider : this.sliders) {
			slider.syncFromConfig();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// Полупрозрачная панель, чтобы подписи читались на любом фоне.
		// Мир при этом остаётся виден — предпросмотр настоящий.
		int panelLeft = this.width / 2 - 116;
		int panelRight = this.width / 2 + 116;
		int panelTop = Math.max(16, this.height / 2 - 92);
		int panelBottom = Math.min(this.height - 12, this.height / 2 + 100);
		graphics.fill(panelLeft, panelTop, panelRight, panelBottom, 0xA0101018);

		super.extractRenderState(graphics, mouseX, mouseY, a);

		graphics.centeredText(this.font, this.title, this.width / 2,
				Math.max(8, this.height / 2 - 104), 0xFFFFFF);
		graphics.centeredText(this.font, Component.translatable("projection-control.screen.hint"),
				this.width / 2, Math.min(this.height - 22, this.height / 2 + 104), 0xA0A0A0);
	}

	@Override
	public void onClose() {
		ProjectionControlConfig.get().save();
		Minecraft minecraft = this.minecraft;
		if (minecraft != null) {
			minecraft.gui.setScreen(this.parent);
		}
	}

	/** Мир не ставим на паузу: предпросмотр должен быть живым. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static Component toggleLabel(boolean enabled) {
		return Component.translatable(enabled
				? "projection-control.screen.state.on"
				: "projection-control.screen.state.off");
	}

	/**
	 * Ползунок коэффициента 0.50..2.00 с шагом 0.01.
	 *
	 * <p>Ваниль хранит значение как 0..1, мы отображаем его в 0.50..2.00 и
	 * округляем до сотых через {@link ProjectionControlConfig#clamp(float)} —
	 * поэтому и ползунок, и точный ввод дают ровно те числа, что видны в
	 * подписи.</p>
	 */
	private static class ValueSlider extends AbstractSliderButton {
		private final String translationKey;
		private final Supplier<Float> getter;
		private final Consumer<Float> onChange;

		ValueSlider(int x, int y, int width, int height, String translationKey,
				Supplier<Float> getter, Consumer<Float> onChange) {
			super(x, y, width, height, Component.empty(), toSliderValue(getter.get()));
			this.translationKey = translationKey;
			this.getter = getter;
			this.onChange = onChange;
			this.updateMessage();
		}

		/** 0.50..2.00 -> 0.0..1.0 (внутреннее значение ванильного слайдера). */
		private static double toSliderValue(float configValue) {
			float clamped = ProjectionControlConfig.clamp(configValue);
			return (clamped - ProjectionControlConfig.MIN)
					/ (ProjectionControlConfig.MAX - ProjectionControlConfig.MIN);
		}

		/** 0.0..1.0 -> 0.50..2.00 с шагом 0.01. */
		private float toConfigValue() {
			float raw = (float) (ProjectionControlConfig.MIN
					+ this.value * (ProjectionControlConfig.MAX - ProjectionControlConfig.MIN));
			return ProjectionControlConfig.clamp(raw);
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Component.translatable("projection-control.screen.slider",
					Component.translatable(this.translationKey),
					String.format(Locale.ROOT, "%.2f", this.toConfigValue())));
		}

		@Override
		protected void applyValue() {
			this.onChange.accept(this.toConfigValue());
		}

		/** Кнопка «Reset» у ползунка: ровно 1.00 и сразу сохранить. */
		void resetToDefault() {
			// setValue() сам вызовет applyValue() -> onChange() -> save() и updateMessage()
			this.setValue(toSliderValue(1.0f));
		}

		/** После пресета: подтянуть значение из конфига и обновить подпись. */
		void syncFromConfig() {
			this.setValue(toSliderValue(this.getter.get()));
			this.updateMessage();
		}
	}
}
