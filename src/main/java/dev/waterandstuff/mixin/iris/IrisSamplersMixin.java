package dev.waterandstuff.mixin.iris;

import com.llamalad7.mixinextras.sugar.Local;
import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.compat.IrisWaves;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import net.irisshaders.iris.samplers.IrisSamplers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The map of the sea joins the pictures a shader pack can look things up in. */
@Mixin(value = IrisSamplers.class, remap = false)
abstract class IrisSamplersMixin implements Hooked {
	@Inject(method = "addLevelSamplers", at = @At("TAIL"))
	private static void waterandstuff$sea(CallbackInfo ci, @Local(argsOnly = true) SamplerHolder samplers) {
		IrisWaves.addSamplers(samplers);
	}
}
