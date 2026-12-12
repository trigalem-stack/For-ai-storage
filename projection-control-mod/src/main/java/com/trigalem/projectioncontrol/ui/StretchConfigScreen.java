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
 * Экран настроек Custom Size.
 *
 * <h2>Почему подписи живут внутри виджетов</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.text(...)} первым делом проверяет
 * <b>альфу</b> цвета и молча выходит, если она нулевая:</p>
 * <pre>
 *   if (ARGB.alpha(color) == 0) return;
 * </pre>
 * <p>Классические {@code 0xFFFFFF} — это 24-битное значение <b>без альфы</em>, то
 * есть {@code alpha == 0}, и такой текст просто не рисуется. Именно поэтому на
 * экране были видны только кнопки (у них свои цвета с альфой), а все подписи
 * настроек отсутствовали.</p>
 *
 * <p>Решение: подпись настройки — это <b>сама кнопка-ползунок</b>
 * ({@code "Интерфейс: ширина (X)   1.00"}), нарисованная ванильным кодом с
 * корректным цветом. Никаких отдельных вызовов {@code text()} в теле экрана,
 * поэтому «невидимых» элементов больше не бывает.</p>
 *
 * <h2>Прокрутка</h2>
 * <p>В 26.3 {@code ContainerEventHandler.mouseScrolled} передаёт событие
 * <b>только виджету под курсором</b> и возвращает его результат. Виджеты у нас
 * занимают почти всю ширину, поэтому переопределяем {@code mouseScrolled} в самом
 * экране и не вызываем {@code super} — колесо работает в любом месте, независимо
 * от того, что под курсором.</p>
 *
 * <p>Кроме колеса: ↑/↓ (шаг строки), PageUp/PageDown (страница), а также
 * перетаскивание левой кнопкой мыши по свободному месту — на телефоне колеса нет,
 * поэтому перетаскивание особенно важно.</p>
 */
public class StretchConfigScreen extends Screen {
	// --- геометрия ---
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_STEP = 24;
	private static final int GAP = 4;
	private static final int SMALL_BUTTON = 18;
	private static final int RESET_WIDTH = 50;
	private static final int SLIDER_WIDTH = 96;
	private static final int MAX_CONTENT_WIDTH = 430;
	private static final int TOP = 42;
	private static final int HEADER_STEP = 26;

	/** Отступ, после которого можно тянуть содержимое пальцем/мышью. */
	private static final int DRAG_DEADZONE = 6;

	private final @Nullable Screen parent;
	private final List<Row> rows = new ArrayList<>();

	private int scrollOffset;
	private int contentHeight;

	// сетка
	private int contentLeft;
	private int contentWidth;

	// перетаскивание содержимого
	private boolean dragging;
	private double dragStartY;
	private int dragStartScroll;

	public StretchConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("custom-size.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.rows.clear();
		this.scrollOffset = 0;
		this.dragging = false;

		CustomSizeConfig config = CustomSizeConfig.get();

		this.contentWidth = Math.min(MAX_CONTENT_WIDTH, this.width - 16);
		this.contentLeft = (this.width - this.contentWidth) / 2;

		int y = 0;

		// 1. Главный переключатель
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

		this.contentHeight = y + 8;

		// «Готово» — вне прокрутки, всегда внизу экрана.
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
				.bounds(this.contentLeft, TOP + y, this.contentWidth, ROW_HEIGHT)
				.build());
		// Подпись переключателя — часть его собственного текста.
		button.setMessage(Component.translatable("custom-size.toggle",
				Component.translatable(labelKey), toggleText(getter.get())));
		this.rows.add(new Row(y, List.of(button), null));
		return y + ROW_STEP;
	}

	private int addHeader(int y, String labelKey) {
		// Заголовок секции — тоже кнопка-«плашка»: текст рисуется ванилью с альфой.
		Button header = this.addRenderableWidget(Button.builder(
						Component.translatable(labelKey), b -> {
						})
				.bounds(this.contentLeft, TOP + y, this.contentWidth, ROW_HEIGHT)
				.build());
		header.active = false; // только подпись, не нажимается
		this.rows.add(new Row(y, List.of(header), null));
		return y + HEADER_STEP;
	}

	private int addPresets(int y) {
		int presetWidth = (this.contentWidth - GAP * 2) / 3;
		int step = presetWidth + GAP;

		List<AbstractWidget> firstRow = new ArrayList<>();
		firstRow.add(this.presetButton(this.contentLeft, y, presetWidth,
				"custom-size.preset.reset", 16.0f, 9.0f, true));
		firstRow.add(this.presetButton(this.contentLeft + step, y, presetWidth,
				"custom-size.preset.21_9", 21.0f, 9.0f, false));
		firstRow.add(this.presetButton(this.contentLeft + step * 2, y, presetWidth,
				"custom-size.preset.32_9", 32.0f, 9.0f, false));

		List<AbstractWidget> secondRow = new ArrayList<>();
		secondRow.add(this.presetButton(this.contentLeft, y + ROW_STEP, presetWidth,
				"custom-size.preset.4_3", 4.0f, 3.0f, false));
		secondRow.add(this.presetButton(this.contentLeft + step, y + ROW_STEP, presetWidth,
				"custom-size.preset.1_1", 1.0f, 1.0f, false));
		secondRow.add(this.presetButton(this.contentLeft + step * 2, y + ROW_STEP, presetWidth,
				"custom-size.preset.9_16", 9.0f, 16.0f, false));

		this.rows.add(new Row(y, List.copyOf(firstRow), null));
		this.rows.add(new Row(y + ROW_STEP, List.copyOf(secondRow), null));

		Button hint = this.addRenderableWidget(Button.builder(
						Component.translatable("custom-size.preset.hint"), b -> { })
				.bounds(this.contentLeft, TOP + y + ROW_STEP * 2, this.contentWidth, ROW_HEIGHT)
				.build());
		hint.active = false;
		this.rows.add(new Row(y + ROW_STEP * 2, List.of(hint), null));

		return y + ROW_STEP * 3 + GAP;
	}

	private Button presetButton(int x, int y, int width, String labelKey,
			float aspectX, float aspectY, boolean reset) {
		return this.addRenderableWidget(Button.builder(Component.translatable(labelKey),
						b -> this.applyPreset(aspectX, aspectY, reset))
				.bounds(x, TOP + y, width, ROW_HEIGHT)
				.build());
	}

	/** Пара ползунков X и Y одного слоя; «Сброс» — у второго ползунка пары. */
	private int addPair(int y, String layer,
			Supplier<Float> getX, Consumer<Float> setX,
			Supplier<Float> getY, Consumer<Float> setY) {
		y = this.addSliderRow(y, "custom-size.row." + layer + "_x", null,
				CustomSizeConfig.MIN, CustomSizeConfig.MAX, getX, setX);
		y = this.addSliderRow(y, "custom-size.row." + layer + "_y", layer,
				CustomSizeConfig.MIN, CustomSizeConfig.MAX, getY, setY);
		return y;
	}

	/**
	 * Ползунок: {@code [−] [ Подпись   1.00 ] [+] [Сброс]}.
	 *
	 * <p>Подпись передаётся в сам {@link ValueSlider}, поэтому рисуется ванильным
	 * кодом кнопки — с корректной альфой и обрезкой по ширине.</p>
	 */
	private int addSliderRow(int y, String labelKey, @Nullable String resetLayer,
			float min, float max, Supplier<Float> getter, Consumer<Float> setter) {
		int rowY = TOP + y;
		boolean withReset = resetLayer != null;

		int blockWidth = SMALL_BUTTON + GAP + SLIDER_WIDTH + GAP + SMALL_BUTTON
				+ (withReset ? GAP + RESET_WIDTH : 0);
		int blockLeft = this.contentLeft + this.contentWidth - blockWidth;

		Component label = Component.translatable(labelKey);

		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				blockLeft + SMALL_BUTTON + GAP, rowY, SLIDER_WIDTH, ROW_HEIGHT,
				label, min, max, getter,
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

		this.rows.add(new Row(y, List.copyOf(widgets), null));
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
		return 26;
	}

	private int visibleBottom() {
		return this.height - 32;
	}

	private int maxScroll() {
		int contentBottom = TOP + this.contentHeight;
		return Math.max(0, contentBottom - this.visibleBottom() + 8);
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
		// «Готово» и полосу прокрутки не трогаем — они живут вне содержимого.
	}

	private void scrollBy(int delta) {
		this.scrollOffset += delta;
		this.applyScroll();
	}

	/**
	 * Колесо мыши работает в любой точке экрана.
	 *
	 * <p>Ванильный {@code ContainerEventHandler.mouseScrolled} отдаёт событие
	 * только виджету под курсором, а виджеты занимают почти всю ширину — поэтому
	 * обработку перехватываем здесь и не вызываем {@code super}.</p>
	 */
	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (this.maxScroll() > 0) {
			this.scrollBy((int) Math.round(-scrollY * ROW_STEP * 2));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		// Левая кнопка мимо виджетов — начало «перетаскивания» содержимого
		// (на телефоне колеса нет, это основной способ листать).
		if (event.button() == 0 && !this.overWidget(event.x(), event.y())) {
			this.dragging = true;
			this.dragStartY = event.y();
			this.dragStartScroll = this.scrollOffset;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
		if (this.dragging) {
			int delta = (int) (this.dragStartY - event.y());
			if (Math.abs(delta) > DRAG_DEADZONE) {
				this.scrollOffset = this.dragStartScroll + delta;
				this.applyScroll();
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		if (this.dragging) {
			this.dragging = false;
			return true;
		}
		return super.mouseReleased(event);
	}

	private boolean overWidget(double x, double y) {
		for (Row row : this.rows) {
			for (AbstractWidget widget : row.widgets) {
				if (widget.visible && widget.isMouseOver(x, y)) {
					return true;
				}
			}
		}
		return false;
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
		if (delta != 0 && this.maxScroll() > 0) {
			this.scrollBy(delta);
			return true;
		}
		return super.keyPressed(event);
	}

	// ------------------------------------------------------------------
	// Отрисовка
	// ------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// Подложка (цвет с альфой — иначе fill() тоже ничего не нарисует).
		graphics.fill(this.contentLeft - 6, this.visibleTop(),
				this.contentLeft + this.contentWidth + 6, this.visibleBottom(), 0xC8101018);

		// Заголовок рисуем ванильной кнопкой нельзя (вне списка), поэтому текст
		// даём с ЯВНОЙ альфой — это обязательное условие text() в 26.3.
		graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);

		super.extractRenderState(graphics, mouseX, mouseY, a);

		// Полоса прокрутки справа: показывает, что список длиннее экрана.
		this.renderScrollBar(graphics);
	}

	private void renderScrollBar(GuiGraphicsExtractor graphics) {
		int max = this.maxScroll();
		int top = this.visibleTop();
		int bottom = this.visibleBottom();
		int trackHeight = bottom - top;
		if (max <= 0 || trackHeight <= 0) {
			return;
		}

		int barX = this.contentLeft + this.contentWidth + 1;
		int barWidth = 3;

		// фон дорожки
		graphics.fill(barX, top, barX + barWidth, bottom, 0x40FFFFFF);

		// ползунок
		int visibleRatio = Math.max(1, trackHeight - max);
		int thumbHeight = Math.max(12, trackHeight * visibleRatio / (visibleRatio + max));
		int travel = trackHeight - thumbHeight;
		int thumbY = top + (max == 0 ? 0 : travel * this.scrollOffset / max);
		graphics.fill(barX, thumbY, barX + barWidth, thumbY + thumbHeight, 0xFFFFFFFF);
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

	/** Строка меню: смещение внутри содержимого + виджеты и их «домашние» Y. */
	private static final class Row {
		final int y;
		final List<AbstractWidget> widgets;
		final List<Integer> homeY = new ArrayList<>();

		Row(int y, List<AbstractWidget> widgets, @Nullable String labelKey) {
			this.y = y;
			this.widgets = widgets;
			for (AbstractWidget widget : widgets) {
				this.homeY.add(widget.getY());
			}
		}
	}
}
