package com.trigalem.cardboardvr.ui.widget;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Ползунок с подписью настройки и текущим значением; значение работает
 * перетаскиванием, а не только кнопками «−/+».
 *
 * <p>Подпись живёт внутри самого ползунка (его {@code message}): в 26.3
 * собственный {@code text()} молча не рисуется при нулевой альфе цвета,
 * а ванильный рендер подписи ползунка это обходит и сам обрезает текст
 * по ширине.</p>
 *
 * <p>Поведение перетаскивания сделано явным: экран говорит ползунку
 * {@link #beginDrag} / {@link #dragTo}, и значение следует за курсором
 * независимо от ванильных флагов {@code dragging/focused}.</p>
 */
public class ValueSlider extends AbstractSliderButton {
	private final Component label;
	private final double min;
	private final double max;
	private final double step;
	private final Supplier<Double> getter;
	private final Consumer<Double> onChange;
	private final Function<Double, String> formatter;

	/** Разрешено ли менять значение. */
	private boolean draggable = true;

	/** Идёт протаскивание «шарика» — значение следует за курсором. */
	private boolean draggingValue;

	public ValueSlider(int x, int y, int width, int height, Component label,
			double min, double max, double step,
			Supplier<Double> getter, Consumer<Double> onChange,
			Function<Double, String> formatter) {
		super(x, y, width, height, Component.empty(), toSliderValue(getter.get(), min, max));
		this.label = label;
		this.min = min;
		this.max = max;
		this.step = step;
		this.getter = getter;
		this.onChange = onChange;
		this.formatter = formatter;
		this.updateMessage();
	}

	private static double toSliderValue(double value, double min, double max) {
		double clamped = Math.max(min, Math.min(max, value));
		return (clamped - min) / (max - min);
	}

	/** Текущее значение в реальных единицах, округлённое к шагу. */
	public double value() {
		double raw = this.min + this.value * (this.max - this.min);
		return this.snap(raw);
	}

	private double snap(double raw) {
		double snapped = this.min + Math.round((raw - this.min) / this.step) * this.step;
		return Math.max(this.min, Math.min(this.max, snapped));
	}

	/** Шаг изменения. */
	public double stepSize() {
		return this.step;
	}

	/**
	 * Сдвиг на один шаг. Считаем от текущего значения в реальных единицах,
	 * а не от сырого {@code value}, поэтому округление к шагу не съедает шаг.
	 */
	public void nudge(int direction) {
		double next = this.value() + direction * this.step;
		this.setValuePublic(toSliderValue(this.snap(next), this.min, this.max));
	}

	public void setDraggable(boolean draggable) {
		this.draggable = draggable;
		if (!draggable) {
			this.draggingValue = false;
		}
	}

	// ------------------------------------------------------------------
	// Перетаскивание (управляется из экрана)
	// ------------------------------------------------------------------

	/** Начать протаскивание «шарика» от события (клик по дорожке). */
	public void beginDrag(MouseButtonEvent event) {
		if (!this.draggable) {
			return;
		}
		this.draggingValue = true;
		this.setValueFromEvent(event);
	}

	/** Продолжить протаскивание. */
	public void dragTo(MouseButtonEvent event) {
		if (!this.draggable || !this.draggingValue) {
			return;
		}
		this.setValueFromEvent(event);
	}

	/** Закончить протаскивание (отпускание кнопки). */
	public void endDrag() {
		this.draggingValue = false;
	}

	public boolean isDraggingValue() {
		return this.draggingValue;
	}

	private void setValueFromEvent(MouseButtonEvent event) {
		double half = (double) (this.width - 8) / 2.0;
		double center = this.getX() + 4 + half;
		// Абсолютная позиция: клик слева/справа даёт отрицательный/положительный
		// сдвиг в половину дорожки.
		double delta = (event.x() - center) / half;
		this.setValuePublic(this.value + delta);
	}

	// ------------------------------------------------------------------
	// Ванильные хуки
	// ------------------------------------------------------------------

	@Override
	protected void updateMessage() {
		this.setMessage(Component.translatable("cardboardvr-sbs.slider",
				this.label, this.formatter.apply(this.value())));
	}

	@Override
	protected void applyValue() {
		this.onChange.accept(this.value());
	}

	/** Любой номер кнопки — обычный клик, пока ползунок разрешён. */
	@Override
	protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
		return this.draggable;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		this.beginDrag(event);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean wasDragging = this.draggingValue;
		this.endDrag();
		boolean handled = super.mouseReleased(event);
		return handled || wasDragging;
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		this.endDrag();
		super.onRelease(event);
	}

	// ------------------------------------------------------------------
	// Публичные операции
	// ------------------------------------------------------------------

	/** Прямая установка нормированного значения (0..1). */
	public void setValuePublic(double newValue) {
		this.setValue(newValue);
	}

	/** После сброса: подтянуть значение из конфига и обновить подпись. */
	public void syncFromConfig() {
		this.setValue(toSliderValue(this.getter.get(), this.min, this.max));
		this.updateMessage();
	}

	/** Скрыть/показать ползунок. */
	public void setShown(boolean shown) {
		this.visible = shown;
		this.active = shown;
	}
}
