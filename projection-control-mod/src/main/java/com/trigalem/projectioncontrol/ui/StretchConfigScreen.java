package com.trigalem.projectioncontrol.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.trigalem.projectioncontrol.CustomSizeConfig;
import com.trigalem.projectioncontrol.ui.widget.ValueSlider;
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
 * Экран настроек растяжения.
 *
 * <h2>Раскладка (не пересекается при любом размере окна)</h2>
 * <pre>
 *   [✓] Мод включён                                  (переключатель)
 *   ── Пресеты соотношения сторон ──
 *   [ Сброс ] [ 4:3 ] [ 5:4 ] [ 1:1 ]
 *   ── Мир (3D-сцена) ──
 *   Мир: ширина (X)                  [−] [1.00] [+]
 *   Мир: высота (Y)                  [−] [1.00] [+]
 *   ...
 * </pre>
 * <p>Подписи всегда слева, ползунок и кнопки — справа в фиксированном блоке,
 * поэтому текст не наезжает на элементы управления. Ширина колонки адаптивная:
 * {@code min(ширина экрана - 20, 420)}, высота строки фиксирована.</p>
 *
 * <h2>Прокрутка</h2>
 * <p>Колесо мыши, ↑/↓ (шаг строки) и PageUp/PageDown (экран). Все виджеты
 * сдвигаются на {@code -scrollOffset}; ушедшие за границы области скрываются,
 * поэтому «невидимые» кнопки нельзя нажать.</p>
 *
 * <h2>Живой предпросмотр</h2>
 * <p>Экран не ставит игру на паузу и не рисует сплошной фон: мир, HUD и руки
 * остаются видны вокруг колонки настроек, и любое изменение ползунка сразу
 * отражается на картинке.</p>
 */
public class StretchConfigScreen extends Screen {
	// --- сетка ---
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_STEP = 24;
	private static final int GAP = 4;
	private static final int SMALL_BUTTON = 18;
	private static final int RESET_WIDTH = 52;
	private static final int SLIDER_WIDTH = 76;
	private static final int MAX_CONTENT_WIDTH = 420;
	private static final int TOP = 40;
	private static final int HEADER_EXTRA = 6;

	/** Доля ширины колонки под подпись слева. */
	private static final float LABEL_SHARE = 0.52f;

	private final @Nullable Screen parent;
	private final List<Row> rows = new ArrayList<>();

	private int scrollOffset;
	private int contentHeight;

	// сетка
	private int contentLeft;
	private int contentWidth;
	private int labelWidth;
	private int controlLeft;
	private int controlWidth;

	public StretchConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("custom-size.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.rows.clear();
		this.scrollOffset = 0;

		CustomSizeConfig config = CustomSizeConfig.get();

		this.contentWidth = Math.min(MAX_CONTENT_WIDTH, this.width - 20);
		this.contentLeft = (this.width - this.contentWidth) / 2;
		this.labelWidth = (int) (this.contentWidth * LABEL_SHARE);
		this.controlLeft = this.contentLeft + this.labelWidth;
		this.controlWidth = this.contentWidth - this.labelWidth;

		int y = 0;

		// 1. Переключатель мода
		y = this.addToggle(y, "custom-size.row.enabled",
				config::isEnabled, config::setEnabled);

		// 2. Пресеты
		y = this.addHeader(y, "custom-size.section.presets");
		y = this.addPresets(y);

		// 3. Мир
		y = this.addHeader(y, "custom-size.section.world");
		y = this.addPair(y, "world", config::getWorldX, config::setWorldX,
				config::getWorldY, config::setWorldY);

		// 4. Интерфейс
		y = this.addHeader(y, "custom-size.section.gui");
		y = this.addPair(y, "gui", config::getGuiX, config::setGuiX,
				config::getGuiY, config::setGuiY);

		// 5. Прицел
		y = this.addHeader(y, "custom-size.section.crosshair");
		y = this.addPair(y, "crosshair", config::getCrosshairX, config::setCrosshairX,
				config::getCrosshairY, config::setCrosshairY);

		// 6. Руки: предмет в главной руке, вторая рука, голая рука
		y = this.addHeader(y, "custom-size.section.hands");
		y = this.addPair(y, "hand", config::getHandX, config::setHandX,
				config::getHandY, config::setHandY);
		y = this.addPair(y, "offhand", config::getOffhandX, config::setOffhandX,
				config::getOffhandY, config::setOffhandY);
		y = this.addPair(y, "bare_hand", config::getBareHandX, config::setBareHandX,
				config::getBareHandY, config::setBareHandY);

		// 7. Производительность
		y = this.addHeader(y, "custom-size.section.performance");
		y = this.addSliderRow(y, "custom-size.row.render_scale", null,
				CustomSizeConfig.RENDER_MIN, CustomSizeConfig.RENDER_MAX,
				config::getRenderScale, config::setRenderScale);

		this.contentHeight = y + 6;

		// «Готово» — вне прокрутки, всегда внизу.
		this.addRenderableWidget(Button.builder(
						Component.translatable("custom-size.screen.done"),
						button -> this.onClose())
				.bounds(this.width / 2 - 80, this.height - 26, 160, ROW_HEIGHT)
				.build());

		this.applyScroll();
	}

	// ------------------------------------------------------------------
	// Строки
	// ------------------------------------------------------------------

	private int addToggle(int y, String labelKey,
			Supplier<Boolean> getter, Consumer<Boolean> setter) {
		Button button = this.addRenderableWidget(Button.builder(
						toggleText(getter.get()),
						b -> {
							setter.accept(!getter.get());
							b.setMessage(toggleText(getter.get()));
							CustomSizeConfig.get().save();
						})
				// кнопка целиком в колонке управления: подпись слева не перекрывается
				.bounds(this.controlLeft, TOP + y, this.controlWidth, ROW_HEIGHT)
				.build());
		this.rows.add(new Row(y, List.of(button), labelKey));
		return y + ROW_STEP;
	}

	private int addHeader(int y, String labelKey) {
		this.rows.add(new Row(y, List.of(), labelKey));
		return y + ROW_STEP + HEADER_EXTRA;
	}

	private int addPresets(int y) {
		// Два ряда по три кнопки: подписи «16:9 / 4:3 / 5:4» и «1:1 / 21:9 / 9:16»
		// полностью помещаются даже на узком экране телефона.
		int presetWidth = (this.contentWidth - GAP * 2) / 3;
		int step = presetWidth + GAP;

		List<Button> firstRow = new ArrayList<>();
		firstRow.add(this.presetButton(this.contentLeft, y, presetWidth,
				"custom-size.preset.reset", 16.0f, 9.0f, true));
		firstRow.add(this.presetButton(this.contentLeft + step, y, presetWidth,
				"custom-size.preset.4_3", 4.0f, 3.0f, false));
		firstRow.add(this.presetButton(this.contentLeft + step * 2, y, presetWidth,
				"custom-size.preset.5_4", 5.0f, 4.0f, false));

		List<Button> secondRow = new ArrayList<>();
		secondRow.add(this.presetButton(this.contentLeft, y + ROW_STEP, presetWidth,
				"custom-size.preset.1_1", 1.0f, 1.0f, false));
		secondRow.add(this.presetButton(this.contentLeft + step, y + ROW_STEP, presetWidth,
				"custom-size.preset.21_9", 21.0f, 9.0f, false));
		secondRow.add(this.presetButton(this.contentLeft + step * 2, y + ROW_STEP, presetWidth,
				"custom-size.preset.9_16", 9.0f, 16.0f, false));

		this.rows.add(new Row(y, List.copyOf(firstRow), null));
		this.rows.add(new Row(y + ROW_STEP, List.copyOf(secondRow), null));
		return y + ROW_STEP * 2 + GAP;
	}

	private Button presetButton(int x, int y, int width, String labelKey,
			float aspectX, float aspectY, boolean reset) {
		return this.addRenderableWidget(Button.builder(Component.translatable(labelKey),
						b -> this.applyPreset(aspectX, aspectY, reset))
				.bounds(x, TOP + y, width, ROW_HEIGHT)
				.build());
	}

	/** Пара ползунков X и Y одного слоя + своя кнопка сброса у слоя. */
	private int addPair(int y, String layer,
			Supplier<Float> getX, Consumer<Float> setX,
			Supplier<Float> getY, Consumer<Float> setY) {
		y = this.addSliderRow(y, "custom-size.row." + layer + "_x",
				null, CustomSizeConfig.MIN, CustomSizeConfig.MAX, getX, setX);
		y = this.addSliderRow(y, "custom-size.row." + layer + "_y",
				layer, CustomSizeConfig.MIN, CustomSizeConfig.MAX, getY, setY);
		return y;
	}

	/**
	 * Строка настройки: подпись слева, справа {@code [−] [значение] [+]} и,
	 * если задан {@code resetLayer}, кнопка сброса всего слоя.
	 */
	private int addSliderRow(int y, String labelKey, @Nullable String resetLayer,
			float min, float max, Supplier<Float> getter, Consumer<Float> setter) {
		int rowY = TOP + y;
		boolean withReset = resetLayer != null;

		int blockWidth = SMALL_BUTTON + GAP + SLIDER_WIDTH + GAP + SMALL_BUTTON
				+ (withReset ? GAP + RESET_WIDTH : 0);
		int blockLeft = this.contentLeft + this.contentWidth - blockWidth;

		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				blockLeft + SMALL_BUTTON + GAP, rowY, SLIDER_WIDTH, ROW_HEIGHT,
				min, max, getter,
				value -> {
					setter.accept(value);
					CustomSizeConfig.get().save();
				}));

		Button minus = this.addRenderableWidget(Button.builder(Component.literal("−"),
						b -> this.step(slider, -0.01f, min, max))
				.bounds(blockLeft, rowY, SMALL_BUTTON, ROW_HEIGHT).build());

		Button plus = this.addRenderableWidget(Button.builder(Component.literal("+"),
						b -> this.step(slider, 0.01f, min, max))
				.bounds(blockLeft + SMALL_BUTTON + GAP + SLIDER_WIDTH + GAP, rowY,
						SMALL_BUTTON, ROW_HEIGHT).build());

		List<AbstractWidget> widgets = new ArrayList<>(List.of(minus, slider, plus));

		if (withReset) {
			widgets.add(this.addRenderableWidget(Button.builder(
							Component.translatable("custom-size.screen.reset"),
							b -> {
								CustomSizeConfig.get().resetLayer(resetLayer);
								this.syncSliders();
							})
					.bounds(blockLeft + blockWidth - RESET_WIDTH, rowY,
							RESET_WIDTH, ROW_HEIGHT).build()));
		}

		this.rows.add(new Row(y, List.copyOf(widgets), labelKey));
		return y + ROW_STEP;
	}

	private void step(ValueSlider slider, float delta, float min, float max) {
		float next = Math.max(min, Math.min(max, slider.value() + delta));
		slider.setValuePublic((next - min) / (double) (max - min));
	}

	private void applyPreset(float aspectX, float aspectY, boolean reset) {
		CustomSizeConfig config = CustomSizeConfig.get();
		config.applyPreset(aspectX, aspectY, reset);
		config.save();
		this.syncSliders();
	}

	/** Подтягивает все ползунки из конфига (после пресета или сброса слоя). */
	private void syncSliders() {
		for (Row row : this.rows) {
			for (AbstractWidget widget : row.widgets) {
				if (widget instanceof ValueSlider slider) {
					slider.syncFromConfig();
				}
			}
		}
	}

	private static Component toggleText(boolean state) {
		return Component.translatable(state
				? "custom-size.toggle.on"
				: "custom-size.toggle.off");
	}

	// ------------------------------------------------------------------
	// Прокрутка
	// ------------------------------------------------------------------

	private int visibleTop() {
		return 30;
	}

	private int visibleBottom() {
		return this.height - 32;
	}

	/**
	 * Максимальная прокрутка в пикселях.
	 *
	 * <p>Содержимое начинается в {@link #TOP}, поэтому его нижняя граница —
	 * {@code TOP + contentHeight}; прокручивать можно ровно на разницу между этой
	 * границей и низом видимой области (в пределах видимой высоты).</p>
	 */
	private int maxScroll() {
		int contentBottom = TOP + this.contentHeight;
		return Math.max(0, contentBottom - this.visibleBottom() + 6);
	}

	private void applyScroll() {
		this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.maxScroll()));

		int top = this.visibleTop();
		int bottom = this.visibleBottom();
		for (Row row : this.rows) {
			for (int i = 0; i < row.widgets.size(); i++) {
				AbstractWidget widget = row.widgets.get(i);
				int homeY = i < row.homeY.size() ? row.homeY.get(i) : TOP + row.y;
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
			delta = -(this.visibleBottom() - this.visibleTop());
		} else if (key == InputConstants.KEY_PAGEDOWN) {
			delta = this.visibleBottom() - this.visibleTop();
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
		graphics.fill(this.contentLeft - 8, 12,
				this.contentLeft + this.contentWidth + 8, this.height - 10, 0xB0101018);
		graphics.centeredText(this.font, this.title, this.width / 2, 18, 0xFFFFFF);

		int top = this.visibleTop();
		int bottom = this.visibleBottom();

		for (Row row : this.rows) {
			if (row.labelKey == null) {
				continue;
			}
			int y = TOP + row.y - this.scrollOffset;
			if (y + ROW_HEIGHT < top || y > bottom) {
				continue;
			}
			Component label = Component.translatable(row.labelKey);

			if (row.widgets.isEmpty()) {
				// заголовок секции
				graphics.text(this.font, label, this.contentLeft, y + 4, 0xFFCF6A);
				graphics.fill(this.contentLeft, y + 16,
						this.contentLeft + this.contentWidth, y + 17, 0x35FFFFFF);
			} else {
				int maxLabelWidth = this.labelWidth - 8;
				int textWidth = this.font.width(label);
				Component shown = label;
				if (textWidth > maxLabelWidth) {
					String ellipsis = this.font.plainSubstrByWidth(
							label.getString(), maxLabelWidth - 6) + "…";
					shown = Component.literal(ellipsis);
				}
				graphics.text(this.font, shown, this.contentLeft + 2, y + 6, 0xE8E8E8);
			}
		}

		super.extractRenderState(graphics, mouseX, mouseY, a);

		if (this.maxScroll() > 0) {
			graphics.centeredText(this.font,
					Component.translatable("custom-size.screen.scroll_hint"),
					this.width / 2, this.height - 38, 0x9A9A9A);
		}
	}

	@Override
	public void onClose() {
		CustomSizeConfig.get().save();
		Minecraft minecraft = this.minecraft;
		if (minecraft != null) {
			minecraft.gui.setScreen(this.parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/**
	 * Строка меню. {@code y} — смещение внутри содержимого;
	 * {@code homeY} — домашняя вертикальная позиция каждого виджета (до прокрутки).
	 */
	private static final class Row {
		final int y;
		final List<AbstractWidget> widgets;
		final @Nullable String labelKey;
		final List<Integer> homeY = new ArrayList<>();

		Row(int y, List<AbstractWidget> widgets, @Nullable String labelKey) {
			this.y = y;
			this.widgets = widgets;
			this.labelKey = labelKey;
			for (AbstractWidget widget : widgets) {
				this.homeY.add(widget.getY());
			}
		}
	}
}
