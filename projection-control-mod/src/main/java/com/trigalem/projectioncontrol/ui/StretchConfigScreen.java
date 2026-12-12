package com.trigalem.projectioncontrol.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.trigalem.projectioncontrol.CustomSizeConfig;
import com.trigalem.projectioncontrol.WorldGate;
import com.trigalem.projectioncontrol.render.GuiStretch;
import com.trigalem.projectioncontrol.ui.widget.AnyClickButton;
import com.trigalem.projectioncontrol.ui.widget.ValueSlider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Экран настроек Custom Size.
 *
 * <h2>1. Почему экран рисуется без растяжения</h2>
 * <p>Слой «Интерфейс» подменяет 2D-позу всего кадра, то есть под него попадают и
 * меню. При {@code guiX/guiY > 1} кнопки уезжали за край экрана, а при
 * {@code < 1} сжимались в центр. Поэтому вокруг отрисовки всего экрана кладётся
 * <b>обратная</b> трансформация ({@link GuiStretch#pushInverse}): поза кадра
 * {@code T(c)·S·T(-c)} умножается на {@code T(c)·S⁻¹·T(-c)} и в сумме даёт
 * единицу. Экран настроек всегда 1:1 с окном — при любых значениях ползунков.</p>
 *
 * <p>Мышь приходит в экран уже переведённой в <b>логические</b> координаты
 * (см. {@code MouseHandlerMixin}), а рисуем мы в настоящих, поэтому входящие
 * координаты переводятся обратно ({@link GuiStretch#fromLogicalX}). Обратное
 * преобразование применяется только к позиции мыши, но не к дельтам
 * перетаскивания — дельты ванильные.</p>
 *
 * <h2>2. Почему подписи живут внутри виджетов</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.text(...)} первым делом проверяет
 * <b>альфу</b> цвета и молча выходит, если она нулевая:</p>
 * <pre>
 *   if (ARGB.alpha(color) == 0) return;
 * </pre>
 * <p>Классические {@code 0xFFFFFF} — это 24 бита <b>без альфы</b>, то есть
 * {@code alpha == 0}, и такой текст просто не рисуется. Именно поэтому раньше
 * были видны только кнопки, а подписи настроек отсутствовали. Решение: подпись —
 * это {@code message} самой кнопки/ползунка, её рисует ванильный код корректным
 * цветом с обрезкой по ширине. Собственные {@code text()} вызываются только с
 * явной альфой ({@code 0xFFFFFFFF}).</p>
 *
 * <h2>3. Почему перелистывание заработало</h2>
 * <p>Ванильный {@code ContainerEventHandler.mouseScrolled} отдаёт событие
 * <b>только виджету под курсором</b>, а виджеты занимают почти всю ширину — колесо
 * до экрана не доходило. Теперь колесо обрабатывает сам экран и не вызывает
 * {@code super}.</p>
 *
 * <p>С перетаскиванием было хуже: <b>палец почти всегда попадает на ползунок или
 * кнопку</b>, поэтому «тянуть мимо виджетов» не получалось. Теперь перетаскивание
 * списка разрешено начать <b>в любом месте</b>. Чтобы ползунок при этом не
 * сбивался, на время жеста у всех ползунков выключается захват
 * ({@link ValueSlider#setDraggable}); если палец сдвинулся меньше чем на
 * {@link #DRAG_DEADZONE}, жест считается обычным кликом и передаётся виджету.</p>
 *
 * <p>Клик, попавший в ползунок, обрабатывается <b>до</b> прокрутки: экран сам
 * зовёт {@link ValueSlider#beginDrag}/{@link ValueSlider#dragTo}, поэтому
 * протаскивание значения работает независимо от ванильных флагов
 * {@code dragging}/{@code focused}.</p>
 */
public class StretchConfigScreen extends Screen {
	// --- геометрия ---
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_STEP = 24;
	private static final int GAP = 4;
	private static final int SMALL_BUTTON = 18;
	private static final int RESET_WIDTH = 44;
	private static final int MIN_SLIDER_WIDTH = 52;
	private static final int MAX_CONTENT_WIDTH = 430;
	private static final int MARGIN = 8;
	private static final int HEADER_STEP = 26;
	private static final int TOP = 30;

	/** Отступ, после которого жест считается прокруткой, а не кликом. */
	private static final int DRAG_DEADZONE = 5;

	private final @Nullable Screen parent;
	private final List<Row> rows = new ArrayList<>();

	private int scrollOffset;
	private int contentHeight;

	// сетка (адаптивная)
	private int contentLeft;
	private int contentWidth;
	private final List<ValueSlider> sliders = new ArrayList<>();

	// перетаскивание содержимого
	private boolean dragging;
	private boolean dragMoved;
	private double dragStartY;
	private int dragStartScroll;
	private @Nullable AbstractWidget pressedWidget;

	public StretchConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("custom-size.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.rows.clear();
		this.scrollOffset = 0;
		this.dragging = false;
		this.dragMoved = false;
		this.pressedWidget = null;

		CustomSizeConfig config = CustomSizeConfig.get();

		this.contentWidth = Math.min(MAX_CONTENT_WIDTH, this.width - MARGIN * 2);
		this.contentLeft = (this.width - this.contentWidth) / 2;

		// Ползунки собираем в отдельный список: экран управляет их
		// перетаскиванием напрямую, не полагаясь на ванильные флаги.
		this.sliders.clear();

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

		// 6. Руки
		y = this.addHeader(y, "custom-size.section.hands");
		y = this.addPair(y, "hand", config::getHandX, config::setHandX,
				config::getHandY, config::setHandY);
		y = this.addPair(y, "offhand", config::getOffhandX, config::setOffhandX,
				config::getOffhandY, config::setOffhandY);
		y = this.addPair(y, "bare_hand", config::getBareHandX, config::setBareHandX,
				config::getBareHandY, config::setBareHandY);

		// 7. Производительность
		y = this.addHeader(y, "custom-size.section.performance");
		y = this.addSliderRow(y, "custom-size.row.render_scale", "render",
				CustomSizeConfig.RENDER_MIN, CustomSizeConfig.RENDER_MAX,
				config::getRenderScale, config::setRenderScale);

		this.contentHeight = y + 6;

		// «Готово» — вне прокрутки, всегда внизу экрана.
		this.addRenderableWidget(AnyClickButton.of(
				this.width / 2 - 70, this.height - 24, 140, ROW_HEIGHT,
				Component.translatable("custom-size.screen.done"),
				button -> this.onClose()));

		this.applyScroll();
	}

	// ------------------------------------------------------------------
	// Строки
	// ------------------------------------------------------------------

	private int addToggle(int y, String labelKey,
			Supplier<Boolean> getter, Consumer<Boolean> setter) {
		boolean inWorld = WorldGate.inWorld();
		AnyClickButton button = this.addRenderableWidget(AnyClickButton.of(
				this.contentLeft, TOP + y, this.contentWidth, ROW_HEIGHT,
				Component.empty(),
				b -> {
					setter.accept(!getter.get());
					b.setMessage(this.toggleMessage(labelKey, getter.get()));
					CustomSizeConfig.get().save();
				}));
		button.setMessage(this.toggleMessage(labelKey, getter.get()));

		if (!inWorld) {
			// В главном меню включить мод нельзя: растягивать нечего.
			button.active = false;
			button.setMessage(Component.translatable("custom-size.toggle.noworld",
					Component.translatable(labelKey)));
		}

		this.rows.add(new Row(y, List.of(button)));
		return y + ROW_STEP;
	}

	private Component toggleMessage(String labelKey, boolean state) {
		return Component.translatable("custom-size.toggle",
				Component.translatable(labelKey), toggleText(state));
	}

	private int addHeader(int y, String labelKey) {
		AnyClickButton header = this.addRenderableWidget(AnyClickButton.of(
				this.contentLeft, TOP + y, this.contentWidth, ROW_HEIGHT,
				Component.translatable(labelKey), b -> {
				}));
		header.active = false; // только подпись, не нажимается
		this.rows.add(new Row(y, List.of(header)));
		return y + HEADER_STEP;
	}

	private int addPresets(int y) {
		// Оставлен только «обычный 16:9»: любые другие значения пользователь
		// выставляет ползунками. Кнопка стоит на всю ширину, чтобы на телефоне
		// по ней было легко попасть.
		List<AbstractWidget> widgets = new ArrayList<>();
		widgets.add(this.presetButton(this.contentLeft, y, this.contentWidth,
				"custom-size.preset.reset", 16.0f, 9.0f, true));
		this.rows.add(new Row(y, List.copyOf(widgets)));
		y += ROW_STEP;

		AnyClickButton hint = this.addRenderableWidget(AnyClickButton.of(
				this.contentLeft, TOP + y, this.contentWidth, ROW_HEIGHT,
				Component.translatable("custom-size.preset.hint"), b -> {
				}));
		hint.active = false;
		this.rows.add(new Row(y, List.of(hint)));

		return y + ROW_STEP + GAP;
	}

	private Button presetButton(int x, int y, int width, String labelKey,
			float aspectX, float aspectY, boolean reset) {
		return this.addRenderableWidget(AnyClickButton.of(x, TOP + y, width, ROW_HEIGHT,
				Component.translatable(labelKey),
				b -> this.applyPreset(aspectX, aspectY, reset)));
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
	 * <p>Ширина блока считается адаптивно в {@link #init()}, поэтому на узком
	 * экране ничего не выходит за край: сначала ужимается ползунок, и только
	 * после этого кнопки.</p>
	 */
	private int addSliderRow(int y, String labelKey, @Nullable String resetLayer,
			float min, float max, Supplier<Float> getter, Consumer<Float> setter) {
		int rowY = TOP + y;
		boolean withReset = resetLayer != null;

		// [−] [ ползунок ] [+] [Сброс] — ползунок занимает ВСЁ оставшееся место,
		// поэтому на телефоне по нему легко попасть пальцем.
		int fixed = SMALL_BUTTON * 2 + GAP * 2 + (withReset ? RESET_WIDTH + GAP : 0);
		int sliderW = Math.max(MIN_SLIDER_WIDTH, this.contentWidth - fixed);
		int total = fixed + sliderW;
		int blockLeft = this.contentLeft + Math.max(0, this.contentWidth - total);

		Component label = Component.translatable(labelKey);

		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				blockLeft + SMALL_BUTTON + GAP, rowY, sliderW, ROW_HEIGHT,
				label, min, max, getter,
				value -> {
					setter.accept(value);
					CustomSizeConfig.get().save();
				}));
		this.sliders.add(slider);

		AnyClickButton minus = this.addRenderableWidget(AnyClickButton.of(
				blockLeft, rowY, SMALL_BUTTON, ROW_HEIGHT,
				Component.literal("−"), b -> slider.nudge(-1)));

		int plusX = blockLeft + SMALL_BUTTON + GAP + sliderW + GAP;
		AnyClickButton plus = this.addRenderableWidget(AnyClickButton.of(
				plusX, rowY, SMALL_BUTTON, ROW_HEIGHT,
				Component.literal("+"), b -> slider.nudge(1)));

		List<AbstractWidget> widgets = new ArrayList<>(List.of(minus, slider, plus));

		if (withReset) {
			widgets.add(this.addRenderableWidget(AnyClickButton.of(
					plusX + SMALL_BUTTON + GAP, rowY, RESET_WIDTH, ROW_HEIGHT,
					Component.translatable("custom-size.screen.reset"),
					b -> {
						CustomSizeConfig.get().resetLayer(resetLayer);
						this.syncSliders();
					})));
		}

		this.rows.add(new Row(y, List.copyOf(widgets)));
		return y + ROW_STEP;
	}

	private void applyPreset(float aspectX, float aspectY, boolean reset) {
		CustomSizeConfig config = CustomSizeConfig.get();
		config.applyPreset(aspectX, aspectY, reset);
		config.save();
		this.syncSliders();
	}

	/** Подтягивает все ползунки из конфига (после пресета или сброса слоя). */
	private void syncSliders() {
		for (ValueSlider slider : this.sliders) {
			slider.syncFromConfig();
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
		return 24;
	}

	private int visibleBottom() {
		return this.height - 30;
	}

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
				// Декоративные «плашки» (заголовки секций, подсказка) должны
				// оставаться неактивными — это их штатное состояние, а не
				// следствие прокрутки.
				if (!row.isDecorative(widget)) {
					widget.active = visible;
				}
			}
		}
	}

	private void scrollBy(int delta) {
		int before = this.scrollOffset;
		this.scrollOffset += delta;
		this.applyScroll();
		if (this.scrollOffset != before) {
			this.dragMoved = true;
		}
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
		double delta = Math.abs(scrollY) >= Math.abs(scrollX) ? scrollY : scrollX;
		if (this.maxScroll() > 0 && delta != 0.0) {
			this.scrollBy((int) Math.round(-delta * ROW_STEP * 2));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/**
	 * Клик по экрану. Сначала ищем ползунок под курсором — если попали в него,
	 * начинаем <b>протаскивание значения</b>. Иначе начинаем жест прокрутки
	 * списка, который можно тянуть с любого места.
	 */
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double x = GuiStretch.fromLogicalX(event.x());
		double y = GuiStretch.fromLogicalY(event.y());
		MouseButtonEvent local = new MouseButtonEvent(x, y, event.buttonInfo());

		// 1. Ползунок под курсором -> тянем значение.
		ValueSlider hit = this.sliderAt(x, y);
		if (hit != null) {
			this.dragging = false;
			this.pressedWidget = null;
			hit.beginDrag(local);
			return true;
		}

		// 2. Всё остальное -> жест прокрутки списка, начиная с любого места.
		//    Ползункам на время жеста запрещаем менять значение, иначе палец,
		//    проехавший над ползунком, крутил бы его вместо списка.
		this.dragging = true;
		this.dragMoved = false;
		this.dragStartY = y;
		this.dragStartScroll = this.scrollOffset;
		this.pressedWidget = this.widgetAt(x, y);
		this.setSlidersDraggable(false);
		return super.mouseClicked(local, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		double x = GuiStretch.fromLogicalX(event.x());
		double y = GuiStretch.fromLogicalY(event.y());
		MouseButtonEvent local = new MouseButtonEvent(x, y, event.buttonInfo());

		// Протаскивание значения: ползунок сам считает новое значение по позиции.
		for (ValueSlider slider : this.sliders) {
			if (slider.isDraggingValue()) {
				slider.dragTo(local);
				return true;
			}
		}

		if (!this.dragging) {
			return super.mouseDragged(local, dx, dy);
		}

		int delta = (int) (this.dragStartY - y);
		if (!this.dragMoved && Math.abs(delta) <= DRAG_DEADZONE) {
			// Ещё не ясно: клик это или жест — ничего не двигаем.
			return true;
		}
		this.dragMoved = true;
		this.scrollOffset = this.dragStartScroll + delta;
		this.applyScroll();
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		double x = GuiStretch.fromLogicalX(event.x());
		double y = GuiStretch.fromLogicalY(event.y());
		MouseButtonEvent local = new MouseButtonEvent(x, y, event.buttonInfo());

		// Завершаем любое активное протаскивание значения.
		for (ValueSlider slider : this.sliders) {
			slider.endDrag();
		}

		if (!this.dragging) {
			// Короткий клик по кнопке: переигрываем его виджету, потому что
			// в mouseClicked мы не вызывали super (иначе кнопки срабатывали бы
			// дважды).
			AbstractWidget pressed = this.pressedWidget;
			this.pressedWidget = null;
			if (pressed != null && pressed.visible && pressed.isActive()) {
				pressed.mouseReleased(local);
				return true;
			}
			return super.mouseReleased(local);
		}

		this.dragging = false;
		this.setSlidersDraggable(true);

		AbstractWidget pressed = this.pressedWidget;
		this.pressedWidget = null;

		if (!this.dragMoved && pressed != null && pressed.visible) {
			pressed.mouseReleased(local);
		}
		return true;
	}

	private @Nullable ValueSlider sliderAt(double x, double y) {
		for (ValueSlider slider : this.sliders) {
			if (slider.visible && slider.isMouseOver(x, y)) {
				return slider;
			}
		}
		return null;
	}

	private void setSlidersDraggable(boolean enabled) {
		for (ValueSlider slider : this.sliders) {
			slider.setDraggable(enabled);
		}
	}

	private @Nullable AbstractWidget widgetAt(double x, double y) {
		for (Row row : this.rows) {
			for (AbstractWidget widget : row.widgets) {
				if (widget.visible && widget.isActive() && widget.isMouseOver(x, y)) {
					return widget;
				}
			}
		}
		return null;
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
			delta = -(this.visibleBottom() - this.visibleTop()) / 2;
		} else if (key == InputConstants.KEY_PAGEDOWN) {
			delta = (this.visibleBottom() - this.visibleTop()) / 2;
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
		// Снимаем растяжение интерфейса: экран настроек всегда 1:1 с окном.
		// Если экран уже открыт как оверлей, это снятие ничего не меняет
		// (S⁻¹·S⁻¹ при S == 1 = единица) — вреда от двойного вызова нет.
		GuiStretch.pushInverse(graphics.pose());
		try {
			int top = this.visibleTop();
			int bottom = this.visibleBottom();

			// Подложка (цвет с альфой — иначе fill() тоже ничего не нарисует).
			graphics.fill(this.contentLeft - 4, top,
					this.contentLeft + this.contentWidth + 4, bottom, 0xC8101018);

			// Заголовок: текст только с ЯВНОЙ альфой (0xFFFFFFFF).
			graphics.centeredText(this.font, this.title, this.width / 2, 6, 0xFFFFFFFF);

			// Обрезка по видимой области: строки не выезжают на заголовок и
			// «Готово». Парность держим через finally — иначе исключение внутри
			// отрисовки оставило бы стек обрезки разбалансированным.
			graphics.enableScissor(this.contentLeft - 4, top,
					this.contentLeft + this.contentWidth + 4, bottom);
			try {
				double localX = GuiStretch.fromLogicalX(mouseX);
				double localY = GuiStretch.fromLogicalY(mouseY);
				super.extractRenderState(graphics,
						(int) Math.round(localX), (int) Math.round(localY), a);
			} finally {
				graphics.disableScissor();
			}

			this.renderScrollBar(graphics);
		} finally {
			GuiStretch.popInverse(graphics.pose());
		}
	}

	private void renderScrollBar(GuiGraphicsExtractor graphics) {
		int max = this.maxScroll();
		int top = this.visibleTop();
		int bottom = this.visibleBottom();
		int trackHeight = bottom - top;
		if (max <= 0 || trackHeight <= 0) {
			return;
		}

		// Полоса пошире: на телефоне по 3 пикселям не попасть.
		int barWidth = 6;
		int barX = Math.max(1, Math.min(this.width - barWidth - 1,
				this.contentLeft + this.contentWidth + 3));

		graphics.fill(barX, top, barX + barWidth, bottom, 0x40FFFFFF);

		int thumbHeight = Math.max(14, trackHeight * trackHeight / (trackHeight + max));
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
		final List<Boolean> decorative = new ArrayList<>();

		Row(int y, List<AbstractWidget> widgets) {
			this.y = y;
			this.widgets = List.copyOf(widgets);
			for (AbstractWidget widget : widgets) {
				this.homeY.add(widget.getY());
				this.decorative.add(!widget.isActive());
			}
		}

		boolean isDecorative(AbstractWidget widget) {
			int index = this.widgets.indexOf(widget);
			return index >= 0 && this.decorative.get(index);
		}
	}
}
