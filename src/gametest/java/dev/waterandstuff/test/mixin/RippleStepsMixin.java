package dev.waterandstuff.test.mixin;

import dev.waterandstuff.sim.RippleSim;
import dev.waterandstuff.test.Film;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Ripples advance 60 times a second, at most two steps per picture. Footage has 20 pictures a second, so without this a third
 * of the time would be dropped and the ripples would look weaker than they do in play.
 */
@Mixin(value = RippleSim.class, remap = false)
abstract class RippleStepsMixin {
	@ModifyConstant(method = "run", constant = @Constant(intValue = 2))
	private int film(int steps) {
		return Film.rolling ? 4 : steps;
	}
}
