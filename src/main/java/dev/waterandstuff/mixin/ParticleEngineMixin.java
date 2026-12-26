package dev.waterandstuff.mixin;

import dev.waterandstuff.WaterAndStuff;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our specks replace the dark squares vanilla floats in water. Our spray stands in for vanilla's blue splash sprites, and simulated rings for its raindrop sprites on water. */
@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void waterandstuff$splash(ParticleOptions options, double x, double y, double z, double xa, double ya, double za, CallbackInfoReturnable<Particle> cir) {
		if (options.getType() == ParticleTypes.UNDERWATER && WaterAndStuff.active() && WaterAndStuff.config().underwater && WaterAndStuff.config().specks) {
			cir.setReturnValue(null);
			return;
		}
		if ((options.getType() == ParticleTypes.SPLASH && WaterAndStuff.config().spray || options.getType() == ParticleTypes.RAIN && WaterAndStuff.config().ripples) && WaterAndStuff.active() && WaterAndStuff.renderer().coversSplashAt(x, y, z)) {
			cir.setReturnValue(null);
		}
	}
}
