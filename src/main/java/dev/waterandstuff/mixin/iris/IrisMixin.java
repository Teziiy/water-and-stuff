package dev.waterandstuff.mixin.iris;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.waterandstuff.compat.IrisWaves;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.buffer.ShaderStorageBufferHolder;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Should a shader pack ever fail to load because of our waves, it is loaded once more without them. */
@Mixin(value = Iris.class, remap = false)
abstract class IrisMixin {
	@WrapOperation(method = "createPipeline", at = @At(value = "NEW", target = "(Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;)Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;"))
	private static IrisRenderingPipeline waterandstuff$load(ProgramSet programs, Operation<IrisRenderingPipeline> original) {
		IrisWaves.loading();
		try {
			return original.call(programs);
		} catch (RuntimeException e) {
			if (!IrisWaves.failed(e)) {
				throw e;
			}
			ShaderStorageBufferHolder.forceDeleteBuffers();
			return original.call(programs);
		}
	}
}
