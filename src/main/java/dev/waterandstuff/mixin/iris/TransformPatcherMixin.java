package dev.waterandstuff.mixin.iris;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.waterandstuff.compat.IrisWaves;
import java.util.Map;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.TransformPatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TransformPatcher.class, remap = false)
abstract class TransformPatcherMixin {
	@ModifyReturnValue(method = "patchSodium", at = @At("RETURN"))
	private static Map<PatchShaderType, String> waterandstuff$waves(Map<PatchShaderType, String> shaders, @Local(argsOnly = true, ordinal = 0) boolean shadow, @Local(argsOnly = true, ordinal = 1) boolean translucent) {
		return shadow || translucent ? IrisWaves.patch(shaders, translucent && !shadow) : shaders;
	}
}
