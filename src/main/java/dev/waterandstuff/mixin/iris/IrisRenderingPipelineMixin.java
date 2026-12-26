package dev.waterandstuff.mixin.iris;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.compat.Hooked;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The two moments in a shader pack's frame that our own water needs: before anything see-through, and once the pack is done. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
abstract class IrisRenderingPipelineMixin implements Hooked {
	@Inject(method = "beginTranslucents", at = @At("TAIL"))
	private void waterandstuff$solidDone(CallbackInfo ci) {
		WaterAndStuff.packSolidDone();
	}

	@Inject(method = "finalizeLevelRendering", at = @At("TAIL"))
	private void waterandstuff$packDone(CallbackInfo ci) {
		WaterAndStuff.packDone();
	}
}
