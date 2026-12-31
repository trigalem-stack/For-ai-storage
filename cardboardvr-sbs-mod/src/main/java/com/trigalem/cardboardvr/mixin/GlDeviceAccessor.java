package com.trigalem.cardboardvr.mixin;

import com.mojang.renderpearl.backend.opengl.GlDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Доступ к пакетно-приватному {@code GlDevice.makeCurrent(long)}: контекст
 * окна должен быть текущим, иначе наши GL-вызовы уйдут не в то окно.
 * {@code @Invoker} генерирует метод внутри самого {@code GlDevice},
 * поэтому пакетная видимость оригиналу не мешает.
 */
@Mixin(GlDevice.class)
public interface GlDeviceAccessor {
	@Invoker("makeCurrent")
	void cardboardvr$makeCurrent(long windowHandle);
}
