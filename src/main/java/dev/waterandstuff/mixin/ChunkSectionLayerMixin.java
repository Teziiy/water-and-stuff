package dev.waterandstuff.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.waterandstuff.render.TerrainVariants;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkSectionLayer.class)
abstract class ChunkSectionLayerMixin {
	@ModifyReturnValue(method = "pipeline", at = @At("RETURN"))
	private RenderPipeline waterandstuff$variant(RenderPipeline original) {
		return TerrainVariants.swap(original);
	}
}
