package com.trigalem.projectioncontrol.ui;

import com.trigalem.projectioncontrol.ProjectionControlConfig;
import com.trigalem.projectioncontrol.ui.widget.ValueSlider;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Экран настроек растяжения: прокрутка, ровная сетка, русские названия,
 * живые пресеты и живой предпросмотр на фоне игры.
 *
 * <h2>Сетка</h2>
 * <p>Каждая строка имеет одинаковую ширину и одинаковый вертикальный шаг
 * ({@link #ROW_STEP}), поэтому кнопки не наезжают друг на друга при любом
 * размере окна:</p>
 * <pre>
 *   Название                    [−] [1.00] [+] [Сброс]
 *   ▶ Заголовок секции
 *   [ Пресет 1              ] [ Пресет 2            ]
 * </pre>
 *
 * <h2>Прокрутка</h2>
 * <p>Содержимое рисуется «в едином холсте»: у каждого виджета запоминается
 * домашняя позиция {@code homeY}, а при прокрутке все они сдвигаются на
 * {@code -scrollOffset}. Колесо мыши, ↑/↓, PageUp/PageDown. Виджеты, ушедшие за
 * границы области, скрываются — так нельзя нажать «невидимую» кнопку.</p>
 */
public class StretchConfigScreen extends Screen {
	// --- геометрия сетки ---
	private static final int ROW_STEP = 24;
	private static final int ROW_HEIGHT = 20;
	private static final int GAP = 4;
	private static final int MINUS_WIDTH = 18;
	private static final int VALUE_WIDTH = 44;
	private static final int PLUS_WIDTH = 18;
	private static final int RESET_WIDTH = 50;
	private static final int CONTENT_MAX_WIDTH = 330;
	private static final int CONTENT_TOP = 40;
	private static final int HEADER_EXTRA = 6;

	private final @Nullable Screen parent;
	private final List<Row> rows = new ArrayList<>();

	private int scrollOffset;

	// сетка
	private int layoutLeft;
	private int layoutWidth;
	private int sliderLeft;
	private int buttonBlockWidth;
	private int contentHeight;

	public StretchConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("projection-control.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.rows.clear();
		this.scrollOffset = 0;

		ProjectionControlConfig config = ProjectionControlConfig.get();

		this.layoutWidth = Math.min(CONTENT_MAX_WIDTH, this.width - 20);
		this.layoutLeft = (this.width - this.layoutWidth) / 2;
		this.buttonBlockWidth = MINUS_WIDTH + GAP + VALUE_WIDTH + GAP + PLUS_WIDTH
				+ GAP + RESET_WIDTH;
		this.sliderLeft = this.layoutLeft + this.layoutWidth - this.buttonBlockWidth;

		int y = 0;

		// 1. Главный переключатель
		y = this.addToggle(y, "projection-control.row.enabled",
				config::isEnabled, config::setEnabled);

		// 2. Пресеты
		y = this.addHeader(y, "projection-control.section.presets");
		y = this.addPresets(y);

		// 3. Мир
		y = this.addHeader(y, "projection-control.section.world");
		y = this.addSlider(y, "projection-control.row.world_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getWorldX, config::setWorldX);
		y = this.addSlider(y, "projection-control.row.world_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getWorldY, config::setWorldY);

		// 4. Интерфейс
		y = this.addHeader(y, "projection-control.section.gui");
		y = this.addSlider(y, "projection-control.row.gui_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getGuiX, config::setGuiX);
		y = this.addSlider(y, "projection-control.row.gui_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getGuiY, config::setGuiY);

		// 5. Прицел
		y = this.addHeader(y, "projection-control.section.crosshair");
		y = this.addSlider(y, "projection-control.row.crosshair_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getCrosshairX, config::setCrosshairX);
		y = this.addSlider(y, "projection-control.row.crosshair_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getCrosshairY, config::setCrosshairY);

		// 6. Руки и предметы
		y = this.addHeader(y, "projection-control.section.hands");
		y = this.addSlider(y, "projection-control.row.hand_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getHandX, config::setHandX);
		y = this.addSlider(y, "projection-control.row.hand_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getHandY, config::setHandY);
		y = this.addSlider(y, "projection-control.row.offhand_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getOffhandX, config::setOffhandX);
		y = this.addSlider(y, "projection-control.row.offhand_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getOffhandY, config::setOffhandY);
		y = this.addSlider(y, "projection-control.row.bare_hand_x",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getBareHandX, config::setBareHandX);
		y = this.addSlider(y, "projection-control.row.bare_hand_y",
				ProjectionControlConfig.MIN, ProjectionControlConfig.MAX,
				config::getBareHandY, config::setBareHandY);

		// 7. Производительность
		y = this.addHeader(y, "projection-control.section.performance");
		y = this.addSlider(y, "projection-control.row.render_scale",
				ProjectionControlConfig.RENDER_MIN, ProjectionControlConfig.RENDER_MAX,
				config::getRenderScale, config::setRenderScale);

		this.contentHeight = y;

		// «Готово» — всегда внизу экрана
		this.addRenderableWidget(Button.builder(
						Component.translatable("projection-control.screen.done"),
						button -> this.onClose())
				.bounds(this.layoutLeft + this.layoutWidth / 2 - 80,
						this.height - 26, 160, ROW_HEIGHT).build());

		this.applyScroll();
	}

	// ------------------------------------------------------------------
	// Построение строк
	// ------------------------------------------------------------------

	private int addToggle(int y, String labelKey,
			Supplier<Boolean> getter, Consumer<Boolean> setter) {
		Button button = this.addRenderableWidget(Button.builder(
						toggleText(labelKey, getter.get()),
						b -> {
							setter.accept(!getter.get());
							b.setMessage(toggleText(labelKey, getter.get()));
							ProjectionControlConfig.get().save();
						})
				.bounds(this.sliderLeft, CONTENT_TOP + y, this.buttonBlockWidth, ROW_HEIGHT)
				.build());
		this.addRow(y, List.of(button));
		return y + ROW_STEP;
	}

	private int addHeader(int y, String labelKey) {
		this.addRow(y, List.of(), labelKey);
		return y + ROW_STEP + HEADER_EXTRA;
	}

	private int addPresets(int y) {
		int presetWidth = (this.layoutWidth - GAP) / 2;
		int col1 = this.layoutLeft;
		int col2 = this.layoutLeft + presetWidth + GAP;

		Button reset = this.button(col1, y, presetWidth,
				"projection-control.preset.reset", () -> this.applyPreset(1.00f, 1.00f, true));
		Button a43 = this.button(col2, y, presetWidth,
				"projection-control.preset.4_3", () -> this.applyPreset(4.0f / 3.0f, 1.00f, false));
		Button a54 = this.button(col1, y + ROW_STEP, presetWidth,
				"projection-control.preset.5_4", () -> this.applyPreset(5.0f / 4.0f, 1.00f, false));
		Button a11 = this.button(col2, y + ROW_STEP, presetWidth,
				"projection-control.preset.1_1", () -> this.applyPreset(0.50f, 2.00f, false));

		this.addRow(y, List.of(reset, a43));
		this.addRow(y + ROW_STEP, List.of(a54, a11));
		return y + ROW_STEP * 2 + GAP;
	}

	private int addSlider(int y, String labelKey, float min, float max,
			Supplier<Float> getter, Consumer<Float> setter) {
		int rowY = CONTENT_TOP + y;

		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				this.sliderLeft + MINUS_WIDTH + GAP, rowY,
				VALUE_WIDTH, ROW_HEIGHT,
				Component.translatable(labelKey), min, max, getter,
				value -> {
					setter.accept(value);
					ProjectionControlConfig.get().save();
				}));

		Button minus = this.addRenderableWidget(Button.builder(Component.literal("−"),
						b -> this.step(slider, -0.01f, min, max))
				.bounds(this.sliderLeft, rowY, MINUS_WIDTH, ROW_HEIGHT).build());

		Button plus = this.addRenderableWidget(Button.builder(Component.literal("+"),
						b -> this.step(slider, 0.01f, min, max))
				.bounds(this.sliderLeft + MINUS_WIDTH + GAP + VALUE_WIDTH + GAP, rowY,
						PLUS_WIDTH, ROW_HEIGHT).build());

		Button reset = this.addRenderableWidget(Button.builder(
						Component.translatable("projection-control.screen.reset"),
						b -> slider.reset())
				.bounds(this.sliderLeft + MINUS_WIDTH + GAP + VALUE_WIDTH + GAP
						+ PLUS_WIDTH + GAP, rowY, RESET_WIDTH, ROW_HEIGHT).build());

		this.addRow(y, List.of(minus, slider, plus, reset), labelKey);
		return y + ROW_STEP;
	}

	private Button button(int x, int y, int width, String labelKey, Runnable action) {
		return this.addRenderableWidget(Button.builder(Component.translatable(labelKey),
						b -> action.run())
				.bounds(x, CONTENT_TOP + y, width, ROW_HEIGHT).build());
	}

	private void step(ValueSlider slider, float delta, float min, float max) {
		float next = Math.max(min, Math.min(max, slider.value() + delta));
		slider.setValuePublic((next - min) / (max - min));
	}

	private void applyPreset(float x, float y, boolean reset) {
		ProjectionControlConfig config = ProjectionControlConfig.get();
		config.applyPreset(x, y, reset);
		config.save();
		for (Row row : this.rows) {
			for (AbstractWidget widget : row.widgets) {
				if (widget instanceof ValueSlider slider) {
					slider.syncFromConfig();
				}
			}
		}
	}

	private void addRow(int localY, List<AbstractWidget> widgets) {
		this.addRow(localY, widgets, null);
	}

	private void addRow(int localY, List<AbstractWidget> widgets, @Nullable String labelKey) {
		this.rows.add(new Row(localY, widgets, labelKey));
	}

	private static Component toggleText(String labelKey, boolean state) {
		return Component.translatable("projection-control.toggle",
				Component.translatable(labelKey),
				Component.translatable(state
						? "projection-control.toggle.on"
						: "projection-control.toggle.off"));
	}

	// ------------------------------------------------------------------
	// Прокрутка
	// ------------------------------------------------------------------

	private int visibleTop() {
		return 28;
	}

	private int visibleBottom() {
		return this.height - 32;
	}

	private int maxScroll() {
		int visible = this.visibleBottom() - this.visibleTop();
		return Math.max(0, this.contentHeight - visible);
	}

	private void applyScroll() {
		this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.maxScroll()));

		int top = this.visibleTop();
		int bottom = this.visibleBottom();
		for (Row row : this.rows) {
			for (AbstractWidget widget : row.widgets) {
				int homeY = CONTENT_TOP + row.localY;
				int y = homeY - this.scrollOffset;
				widget.setY(y);
				boolean visible = y + widget.getHeight() >= top && y <= bottom;
				widget.visible = visible;
				widget.active = visible;
			}
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		this.scrollOffset -= (int) Math.round(scrollY * ROW_STEP * 2);
		this.applyScroll();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.input();
		int delta = 0;
		if (event.isUp()) {
			delta = -ROW_STEP;
		} else if (event.isDown()) {
			delta = ROW_STEP;
		} else if (key == InputConstants.KEY_PAGEUP) {
			delta = -ROW_STEP * 5;
		} else if (key == InputConstants.KEY_PAGEDOWN) {
			delta = ROW_STEP * 5;
		}
		if (delta != 0) {
			this.scrollOffset += delta;
			this.applyScroll();
			return true;
		}
		return super.keyPressed(event);
	}

	// ------------------------------------------------------------------
	// Отрисовка
	// ------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// Колонка-подложка, чтобы текст читался, но мир оставался виден.
		graphics.fill(this.layoutLeft - 8, 14,
				this.layoutLeft + this.layoutWidth + 8, this.height - 10, 0xB0101018);
		graphics.centeredText(this.font, this.title, this.width / 2, 18, 0xFFFFFF);

		int top = this.visibleTop();
		int bottom = this.visibleBottom();
		for (Row row : this.rows) {
			if (row.labelKey == null) {
				continue;
			}
			int y = CONTENT_TOP + row.localY - this.scrollOffset;
			if (y + ROW_HEIGHT < top || y > bottom) {
				continue;
			}
			Component label = Component.translatable(row.labelKey);
			if (row.widgets.isEmpty()) {
				// заголовок секции
				graphics.text(this.font, label, this.layoutLeft, y + 4, 0xFFCF6A);
				graphics.fill(this.layoutLeft, y + 16,
						this.layoutLeft + this.layoutWidth, y + 17, 0x35FFFFFF);
			} else {
				graphics.text(this.font, label, this.layoutLeft, y + 6, 0xE8E8E8);
			}
		}

		super.extractRenderState(graphics, mouseX, mouseY, a);

		if (this.maxScroll() > 0) {
			graphics.centeredText(this.font,
					Component.translatable("projection-control.screen.scroll_hint"),
					this.width / 2, this.height - 38, 0x9A9A9A);
		}
	}

	@Override
	public void onClose() {
		ProjectionControlConfig.get().save();
		Minecraft minecraft = this.minecraft;
		if (minecraft != null) {
			minecraft.gui.setScreen(this.parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Строка меню: смещение внутри содержимого, виджеты и подпись. */
	private record Row(int localY, List<AbstractWidget> widgets, @Nullable String labelKey) {
	}
}
