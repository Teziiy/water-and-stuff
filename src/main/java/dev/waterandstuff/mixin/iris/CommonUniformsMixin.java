package dev.waterandstuff.mixin.iris;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.render.WaterRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.compat.IrisWaves;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.uniforms.CommonUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.sugar.Local;

/** Our few numbers for the waves join those Iris gives to every shader pack. */
@Mixin(value = CommonUniforms.class, remap = false)
abstract class CommonUniformsMixin implements Hooked {
	@Inject(method = "addNonDynamicUniforms", at = @At("TAIL"))
	private static void waterandstuff$uniforms(CallbackInfo ci, @Local(argsOnly = true) UniformHolder uniforms) {
		IrisWaves.addUniforms(uniforms);
	}

	/** While we draw what it is like under water, the pack must not add its own murk to it. */
	@Inject(method = "isEyeInWater", at = @At("RETURN"), cancellable = true)
	private static void waterandstuff$clear(CallbackInfoReturnable<Integer> cir) {
		if (cir.getReturnValue() == 1 && WaterAndStuff.active() && WaterAndStuff.config().underwater && WaterRenderer.clearSighted(Minecraft.getInstance().gameRenderer.mainCamera().entity())) {
			cir.setReturnValue(0);
		}
	}
}
