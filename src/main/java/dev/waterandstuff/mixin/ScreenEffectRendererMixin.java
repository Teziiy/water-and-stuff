package dev.waterandstuff.mixin;

import dev.waterandstuff.WaterAndStuff;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Removes the pixelated blue overlay vanilla puts on the screen under water. */
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
	@Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
	private static void waterandstuff$noOverlay(CallbackInfo ci) {
		if (WaterAndStuff.active() && WaterAndStuff.config().underwater) {
			ci.cancel();
		}
	}
}
