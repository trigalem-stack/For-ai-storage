package com.trigalem.projectioncontrol.ui.widget;

import com.trigalem.projectioncontrol.CustomSizeConfig;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Ползунок с подписью настройки и её текущим значением.
 *
 * <h2>Почему подпись внутри ползунка</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.text(...)} первым делом проверяет альфу
 * цвета и <b>молча выходит</b>, если она нулевая:</p>
 * <pre>
 *   if (ARGB.alpha(color) == 0) return;
 * </pre>
 * <p>Поэтому подписи, нарисованные «сырым» {@code 0xFFFFFF} (24 бита, альфа 0),
 * не появлялись: были видны только кнопки, у которых цвет задан с альфой.
 * Здесь подпись — это {@code message} самого ползунка: её рисует ванильный
 * {@code AbstractSliderButton} корректным цветом и сам обрезает по ширине.</p>
 *
 * <h2>Почему переопределён {@code mouseClicked}</h2>
 * <p>Ваниль считает клик валидным только для <b>правой</b> кнопки
 * ({@code AbstractWidget.isValidClickButton}: {@code buttonInfo.button() == 1},
 * а {@code 1} в {@code InputConstants} — это {@code MOUSE_BUTTON_LEFT}).
 * Но {@code MouseHandler} шлёт в {@code mouseClicked} событие с учётом настроек
 * игры, и на части сборок левая кнопка до ползунка не доходит — «шарик» не
 * захватывался. Поэтому здесь любой номер кнопки считается обычным кликом, а
 * валидность проверяется по флагу {@code allowDrag}, который экран выставляет
 * только когда рядом с этим ползунком началось перетаскивание списка.</p>
 */
public class ValueSlider extends AbstractSliderButton {
	private final Component label;
	private final float min;
	private final float max;
	private final Supplier<Float> getter;
	private final Consumer<Float> onChange;

	/**
	 * Разрешено ли захватывать «шарик». Пока {@code false} — любой клик по
	 * ползунку только сообщает о касании и не меняет значение. Это нужно
	 * прокрутке списка: при перетаскивании содержимого палец не должен крутить
	 * ползунок, который оказался под ним.
	 */
	private boolean allowDrag = true;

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

	/** Разрешить или запретить захват «шарика» (управляется экраном). */
	public void setAllowDrag(boolean allowDrag) {
		this.allowDrag = allowDrag;
	}

	/** Начать перетаскивание «шарика» программно (из {@code onDrag} экрана). */
	public void beginDragFromEvent(MouseButtonEvent event) {
		this.setValueFromEvent(event);
	}

	private void setValueFromEvent(MouseButtonEvent event) {
		this.setValue((event.x() - (double) (this.getX() + 4)) / (double) (this.width - 8));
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

	/** Любой номер кнопки — обычный клик (см. javadoc класса). */
	@Override
	protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
		return true;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (!this.allowDrag) {
			return;
		}
		this.setValueFromEvent(event);
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		// Ванильный onRelease выставляет dragging=false и играет звук.
		super.onRelease(event);
	}

	/** Вызывается из экрана при перетаскивании (см. {@code StretchConfigScreen}). */
	public void dragTo(MouseButtonEvent event) {
		if (this.allowDrag) {
			this.setValueFromEvent(event);
		}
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
