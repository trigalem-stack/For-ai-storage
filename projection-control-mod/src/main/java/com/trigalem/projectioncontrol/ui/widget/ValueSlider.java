package com.trigalem.projectioncontrol.ui.widget;

import com.trigalem.projectioncontrol.ProjectionControlConfig;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Ползунок коэффициента с точным выводом и шагом.
 *
 * <p>Ванильный {@code AbstractSliderButton} хранит значение как {@code 0..1},
 * мы отображаем его в {@code [min..max]} и округляем до {@code step} через
 * {@link ProjectionControlConfig#clamp(float)} — поэтому подпись всегда совпадает
 * с реально применяемым числом.</p>
 *
 * <p>Ширина подписи не раздувает кнопку: {@code getWidth()} ванильный, а важные
 * части интерфейса (хотбар, кнопки) не сдвигаются.</p>
 */
public class ValueSlider extends AbstractSliderButton {
	private final float min;
	private final float max;
	private final Supplier<Float> getter;
	private final Consumer<Float> onChange;

	public ValueSlider(int x, int y, int width, int height,
			float min, float max, Supplier<Float> getter, Consumer<Float> onChange) {
		super(x, y, width, height, Component.empty(), toSliderValue(getter.get(), min, max));
		this.min = min;
		this.max = max;
		this.getter = getter;
		this.onChange = onChange;
		this.updateMessage();
	}

	private static double toSliderValue(float value, float min, float max) {
		float clamped = Math.max(min, Math.min(max, value));
		return (clamped - min) / (max - min);
	}

	/** Текущее значение в реальных единицах (0.50..2.00 или 0.50..1.00). */
	public float value() {
		float raw = this.min + (float) this.value * (this.max - this.min);
		return this.step(raw);
	}

	@Override
	protected void updateMessage() {
		// Подпись строки рисует сам экран; в кнопке — только число, иначе
		// длинный русский текст не поместится в узкий ползунок.
		this.setMessage(Component.literal(this.format(this.value())));
	}

	private String format(float value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	/** Шаг округления: 0.01 для растяжения, 0.05 для разрешения рендера. */
	private float step(float raw) {
		if (this.max - this.min <= 0.5001f) {
			return ProjectionControlConfig.clampRender(raw);
		}
		return ProjectionControlConfig.clamp(raw);
	}

	@Override
	protected void applyValue() {
		this.onChange.accept(this.value());
	}

	/** Публичный доступ к setValue: нужен кнопкам −/+ в меню. */
	public void setValuePublic(double newValue) {
		this.setValue(newValue);
	}

	/** Кнопка «Сброс» у ползунка: ровно 1.00 (для разрешения — 1.00 = 100%). */
	public void reset() {
		this.setValue(toSliderValue(1.0f, this.min, this.max));
	}

	/** После пресета: подтянуть значение из конфига и обновить подпись. */
	public void syncFromConfig() {
		this.setValue(toSliderValue(this.getter.get(), this.min, this.max));
		this.updateMessage();
	}

	/** Удобно для переключателей: скрыть/показать ползунок. */
	public void setShown(boolean shown) {
		this.visible = shown;
		this.active = shown;
	}
}
