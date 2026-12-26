package dev.waterandstuff.test.mixin;

import dev.waterandstuff.test.Film;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same for a shader pack's clouds and leaves. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
abstract class PackClockMixin {
	@Shadow
	private float frameTimeCounter;
	@Shadow
	private float lastFrameTime;

	@Inject(method = "beginFrame", at = @At("HEAD"), cancellable = true)
	private void film(long now, CallbackInfo ci) {
		if (Film.rolling) {
			lastFrameTime = Math.max(Film.takePack(), 0.0001F);
			frameTimeCounter = (frameTimeCounter + lastFrameTime) % 3600.0F;
			ci.cancel();
		}
	}
}
