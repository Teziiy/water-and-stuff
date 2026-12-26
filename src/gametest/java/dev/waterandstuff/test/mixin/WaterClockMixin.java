package dev.waterandstuff.test.mixin;

import dev.waterandstuff.render.WaterRenderer;
import dev.waterandstuff.test.Film;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While filming, the water moves on by one step per picture instead of with real time. */
@Mixin(value = WaterRenderer.class, remap = false)
abstract class WaterClockMixin {
	@Shadow
	private double clock;
	@Shadow
	private float frameTime;

	@Inject(method = "advanceClock", at = @At("HEAD"), cancellable = true)
	private void film(Minecraft mc, CallbackInfo ci) {
		if (Film.rolling) {
			frameTime = Film.takeWater();
			clock = (clock + frameTime) % 3600.0;
			ci.cancel();
		}
	}
}
