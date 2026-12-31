package com.trigalem.cardboardvr.ui;

import com.trigalem.cardboardvr.VrConfig;
import com.trigalem.cardboardvr.ui.widget.AnyClickButton;
import com.trigalem.cardboardvr.ui.widget.ValueSlider;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Экран калибровки линз.
 *
 * <p>Калибровка живая: при включённом VR экран сам виден через окуляры
 * (мышь при этом уже пересчитана миксином под сдвиг и масштаб), поэтому
 * IPD, радиус, дисторсию и масштаб можно крутить прямо по картинке и
 * сразу видеть результат в игре, инвентаре и меню.</p>
 *
 * <p>Раскладка адаптивная: ширина колонки ограничена шириной окна, шаг
 * строк уменьшается на маленьких экранах, кнопки не налезают друг на
 * друга и не выезжают за края.</p>
 */
public class VrConfigScreen extends Screen {
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_STEP = 24;
	private static final int TOP = 36;
	private static final int MAX_CONTENT_WIDTH = 380;
	private static final int RESET_WIDTH = 72;
	private static final int BUTTON_GAP = 4;

	private final @Nullable Screen parent;
	private final List<ValueSlider> sliders = new ArrayList<>();

	private int contentLeft;
	private int contentWidth;
	private int panelBottom;
	@Nullable
	private AnyClickButton toggleButton;

	public VrConfigScreen(@Nullable Screen parent) {
		super(Component.translatable("cardboardvr-sbs.screen.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.sliders.clear();
		this.toggleButton = null;

		this.contentWidth = Math.min(MAX_CONTENT_WIDTH, Math.max(120, this.width - 32));
		this.contentLeft = (this.width - this.contentWidth) / 2;

		// 5 ползунков + ряд кнопок; на низком экране шаг строк сжимается.
		int rows = 6;
		int avail = Math.max(ROW_HEIGHT, this.height - TOP - 30);
		int step = Math.max(ROW_HEIGHT, Math.min(ROW_STEP, avail / rows));

		int y = TOP;
		this.addSliderRow(y, "cardboardvr-sbs.setting.ipd",
				VrConfig.IPD_MIN, VrConfig.IPD_MAX,
				() -> VrConfig.get().ipd(),
				v -> VrConfig.get().setIpd(v),
				VrConfigScreen::formatPercent);
		y += step;
		this.addSliderRow(y, "cardboardvr-sbs.setting.radius",
				VrConfig.RADIUS_MIN, VrConfig.RADIUS_MAX,
				() -> VrConfig.get().radius(),
				v -> VrConfig.get().setRadius(v),
				VrConfigScreen::formatPercent);
		y += step;
		this.addSliderRow(y, "cardboardvr-sbs.setting.k1",
				VrConfig.K_MIN, VrConfig.K_MAX,
				() -> VrConfig.get().k1(),
				v -> VrConfig.get().setK1(v),
				VrConfigScreen::formatPlain);
		y += step;
		this.addSliderRow(y, "cardboardvr-sbs.setting.k2",
				VrConfig.K_MIN, VrConfig.K_MAX,
				() -> VrConfig.get().k2(),
				v -> VrConfig.get().setK2(v),
				VrConfigScreen::formatPlain);
		y += step;
		this.addSliderRow(y, "cardboardvr-sbs.setting.scale",
				VrConfig.SCALE_MIN, VrConfig.SCALE_MAX,
				() -> VrConfig.get().scale(),
				v -> VrConfig.get().setScale(v),
				VrConfigScreen::formatPlain);
		y += step;

		// Ряд кнопок: переключатель VR + сброс.
		int toggleWidth = this.contentWidth - RESET_WIDTH - BUTTON_GAP;
		this.toggleButton = this.addRenderableWidget(AnyClickButton.of(
				this.contentLeft, y, toggleWidth, ROW_HEIGHT,
				vrStateMessage(),
				button -> {
					VrConfig.get().toggleEnabled();
					button.setMessage(vrStateMessage());
				}));
		this.addRenderableWidget(AnyClickButton.of(
				this.contentLeft + toggleWidth + BUTTON_GAP, y, RESET_WIDTH, ROW_HEIGHT,
				Component.translatable("cardboardvr-sbs.reset"),
				button -> {
					VrConfig.get().resetToDefaults();
					for (ValueSlider slider : this.sliders) {
						slider.syncFromConfig();
					}
					if (this.toggleButton != null) {
						this.toggleButton.setMessage(vrStateMessage());
					}
				}));

		this.panelBottom = y + ROW_HEIGHT;

		this.addRenderableWidget(AnyClickButton.of(
				this.width / 2 - 70, this.height - 24, 140, ROW_HEIGHT,
				Component.translatable("gui.done"),
				button -> this.onClose()));
	}

	private void addSliderRow(int y, String labelKey, double min, double max,
			Supplier<Double> getter, Consumer<Double> onChange,
			Function<Double, String> formatter) {
		ValueSlider slider = this.addRenderableWidget(new ValueSlider(
				this.contentLeft, y, this.contentWidth, ROW_HEIGHT,
				Component.translatable(labelKey),
				min, max, 0.01, getter, onChange, formatter));
		this.sliders.add(slider);
	}

	private static Component vrStateMessage() {
		return Component.translatable(VrConfig.get().isEnabled()
				? "cardboardvr-sbs.vr_state_on"
				: "cardboardvr-sbs.vr_state_off");
	}

	private static String formatPercent(double value) {
		return String.format(java.util.Locale.ROOT, "%.0f%%", value * 100.0);
	}

	private static String formatPlain(double value) {
		return String.format(java.util.Locale.ROOT, "%.2f", value);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}

	@Override
	public void removed() {
		// Значения уже сохранялись каждым ползунком; страхуемся ещё раз.
		VrConfig.get().save();
	}

	// ------------------------------------------------------------------
	// Мышь: ползунки обрабатываем до ванильной цепочки, чтобы
	// перетаскивание значения работало независимо от фокуса виджета.
	// ------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (ValueSlider slider : this.sliders) {
			if (slider.visible && slider.isMouseOver(event.x(), event.y())) {
				slider.beginDrag(event);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		for (ValueSlider slider : this.sliders) {
			if (slider.isDraggingValue()) {
				slider.dragTo(event);
				return true;
			}
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean wasDragging = false;
		for (ValueSlider slider : this.sliders) {
			if (slider.isDraggingValue()) {
				wasDragging = true;
			}
			slider.endDrag();
		}
		return wasDragging || super.mouseReleased(event);
	}

	// ------------------------------------------------------------------
	// Отрисовка
	// ------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// Подложка (цвет с явной альфой — иначе fill() ничего не нарисует).
		graphics.fill(this.contentLeft - 6, 22,
				this.contentLeft + this.contentWidth + 6, this.panelBottom + 6,
				0xC8101018);
		// Заголовок: текст только с ЯВНОЙ альфой (0xFFFFFFFF).
		graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);

		super.extractRenderState(graphics, mouseX, mouseY, a);

		graphics.centeredText(this.font,
				Component.translatable("cardboardvr-sbs.hint"),
				this.width / 2, this.height - 38, 0xFFAAAAAA);
	}
}
