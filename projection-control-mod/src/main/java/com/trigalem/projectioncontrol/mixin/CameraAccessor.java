package com.trigalem.projectioncontrol.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Доступ к приватному {@code Camera.setupPerspective(...)}.
 *
 * <p>Метод в 26.3 приватный, а после {@code @Redirect} нужно вызвать именно его
 * (там рядом живёт {@code setupOrtho}, и повторять логику вручную не хочется).
 * {@code @Invoker} генерирует публичный мостик с тем же телом, поэтому ванильная
 * логика остаётся единственным источником правды.</p>
 */
@Mixin(Camera.class)
public interface CameraAccessor {
	@Invoker("setupPerspective")
	void customsize$setupPerspective(float zNear, float zFar, float fov, float width, float height);
}
