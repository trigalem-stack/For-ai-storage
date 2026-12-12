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
 * <h2>1. Почему подпись внутри ползунка</h2>
 * <p>В 26.3 {@code GuiGraphicsExtractor.text(...)} первым делом проверяет альфу
 * цвета и <b>молча выходит</b>, если она нулевая ({@code 0xFFFFFF} — 24 бита,
 * альфа 0). Поэтому подпись — это {@code message} самого ползунка: её рисует
 * ванильный код корректным цветом и сам обрезает по ширине.</p>
 *
 * <h2>2. Почему значение «не двигалось»</h2>
 * <p>Ванильный {@code AbstractSliderButton} включает перетаскивание только
 * внутри {@code onClick} и выключает в {@code onRelease}, а сам «шарик» двигает
 * из {@code onDrag}. У нас экран перехватывает жест для прокрутки списка, и
 * достаточно одной несостыковки, чтобы протаскивание осталось без эффекта.</p>
 *
 * <p>Здесь поведение сделано <b>полностью явным</b>: экран говорит ползунку
 * {@link #beginDrag} и {@link #dragTo}, и мы сами меняем значение в обе стороны
 * от центра, не полагаясь на ванильные флаги. Пока {@code draggable == false},
 * ползунок вообще не реагирует — это то, что нужно при прокрутке списка.</p>
 *
 * <h2>3. Почему «−/+» не было альтернативой</h2>
 * <p>Кнопки прибавляли {@code 0.01}, а {@link CustomSizeConfig#clampRender}
 * округляет к шагу {@code 0.05}: {@code 0.99 -> 1.00} попадало точно, а
 * {@code 0.95 + 0.01 = 0.96 -> 0.95} (округление вниз) — значение стояло на
 * месте. Для разрешения рендера шаг теперь считается функцией
 * ({@link #stepSize()}), и «−/+» двигают на настоящий шаг.</p>
 */
public class ValueSlider extends AbstractSliderButton {
	/** Шаг для слоёв растяжения (совпадает с {@link CustomSizeConfig#STEP}). */
	private static final float STRETCH_STEP = 0.01f;
	/** Шаг для разрешения рендера: 5%. */
	private static final float RENDER_STEP = 0.05f;

	private final Component label;
	private final float min;
	private final float max;
	private final Supplier<Float> getter;
	private final Consumer<Float> onChange;

	/** Разрешено ли менять значение (экран выключает на время прокрутки). */
	private boolean draggable = true;

	/** Идёт протаскивание «шарика» — значение следует за курсором. */
	private boolean draggingValue;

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

	// ------------------------------------------------------------------
	// Значение
	// ------------------------------------------------------------------

	/** Шаг изменения: 0.05 у разрешения рендера, 0.01 у растяжения. */
	public float stepSize() {
		return this.isRenderScale() ? RENDER_STEP : STRETCH_STEP;
	}

	private boolean isRenderScale() {
		return Math.abs(this.max - CustomSizeConfig.RENDER_MAX) < 0.0001f
				&& Math.abs(this.min - CustomSizeConfig.RENDER_MIN) < 0.0001f;
	}

	/** Текущее значение в реальных единицах. */
	public float value() {
		float raw = this.min + (float) this.value * (this.max - this.min);
		return this.snap(raw);
	}

	private float snap(float raw) {
		return this.isRenderScale()
				? CustomSizeConfig.clampRender(raw)
				: CustomSizeConfig.clamp(raw);
	}

	/**
	 * Сдвиг на один шаг. Работает и от кнопок «−/+», и от стрелок клавиатуры.
	 *
	 * <p>Считаем от <b>текущего</b> значения в реальных единицах, а не от сырого
	 * {@code value}, поэтому округление не «съедает» шаг.</p>
	 */
	public void nudge(int direction) {
		float next = this.value() + direction * this.stepSize();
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
		this.setMessage(Component.translatable("custom-size.slider",
				this.label, this.format(this.value())));
	}

	private String format(float value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	@Override
	protected void applyValue() {
		this.onChange.accept(this.value());
	}

	/** Любой номер кнопки — обычный клик (у ванили только {@code 1}). */
	@Override
	protected boolean isValidClickButton(MouseButtonInfo buttonInfo) {
		return this.draggable;
	}

	/**
	 * Клик по дорожке: значение не прыгает в точку курсора, а <b>сдвигается
	 * относительно центра</b> (см. {@link #setValueFromEvent}). Иначе на телефоне
	 * случайное касание уводило ползунок в край.
	 */
	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		this.beginDrag(event);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean wasDragging = this.draggingValue;
		this.endDrag();
		// super нужен ради звука отпускания, но он также вызывает
		// setIsHovered(false) — это нормально.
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

	/** После пресета/сброса: подтянуть значение из конфига и обновить подпись. */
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
