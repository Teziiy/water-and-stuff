package dev.waterandstuff.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.render.TerrainVariants;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets glass and ice behind the water be drawn once more, as ChunkSectionLayerMixin does without Sodium. */
@Mixin(value = ShaderChunkRenderer.class, remap = false)
abstract class ShaderChunkRendererMixin implements Hooked {
	@ModifyExpressionValue(method = "begin", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/shader/SodiumTerrainPipelines;compileProgram(Lnet/caffeinemc/mods/sodium/client/render/chunk/shader/ShaderCompilationParameters;)Lcom/mojang/blaze3d/pipeline/RenderPipeline;"))
	private RenderPipeline waterandstuff$variant(RenderPipeline original) {
		return TerrainVariants.swap(original);
	}
}
