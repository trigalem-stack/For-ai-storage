package com.trigalem.projectioncontrol.ui.widget;

import com.trigalem.projectioncontrol.CustomSizeConfig;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Ползунок с подписью настройки и точным значением.
 *
 * <h2>Почему подпись внутри ползунка</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.text(...)} первым делом проверяет альфу
 * цвета и <b>молча выходит</b>, если она нулевая:</p>
 * <pre>
 *   if (ARGB.alpha(color) == 0) return;
 * </pre>
 * <p>Поэтому отдельные подписи, нарисованные «сырым» {@code 0xFFFFFF} (24 бита,
 * альфа = 0), не появлялись на экране: были видны только кнопки, у которых цвет
 * задан с альфой. Здесь подпись — это {@code message} самого ползунка, то есть
 * её рисует ванильный {@code AbstractSliderButton} своим корректным цветом и с
 * обрезкой по ширине.</p>
 *
 * <h2>Значение и шаг</h2>
 * <p>Ползунок хранит {@code 0..1}, а наружу отдаёт реальные единицы:
 * {@code 0.50..2.00} шагом {@code 0.01} для растяжения и {@code 0.50..1.00}
 * шагом {@code 0.05} для разрешения рендера. Подпись показывает округлённое
 * значение, совпадающее с тем, что попадает в конфиг.</p>
 */
public class ValueSlider extends AbstractSliderButton {
	private final Component label;
	private final float min;
	private final float max;
	private final Supplier<Float> getter;
	private final Consumer<Float> onChange;

	public ValueSlider(int x, int y, int width, int height, Component label,
			float min, float max, Supplier<Float> getter, Consumer<Float> onChange) {
		super(x, y, width, height, Component.empty(), toSliderValue(getter.get(), min, max));
		this.label = label;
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

	/** Текущее значение в реальных единицах. */
	public float value() {
		float raw = this.min + (float) this.value * (this.max - this.min);
		return this.step(raw);
	}

	@Override
	protected void updateMessage() {
		this.setMessage(Component.translatable("custom-size.slider",
				this.label, this.format(this.value())));
	}

	private String format(float value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	/** Шаг округления: 0.01 для растяжения, 0.05 для разрешения рендера. */
	private float step(float raw) {
		if (this.max - this.min <= 0.5001f) {
			return CustomSizeConfig.clampRender(raw);
		}
		return CustomSizeConfig.clamp(raw);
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

	/** Скрыть/показать ползунок вместе с прокруткой. */
	public void setShown(boolean shown) {
		this.visible = shown;
		this.active = shown;
	}
}
