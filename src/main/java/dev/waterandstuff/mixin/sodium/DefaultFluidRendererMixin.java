package dev.waterandstuff.mixin.sodium;

import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.compat.IrisWaves;
import dev.waterandstuff.compat.SodiumWater;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.ChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With a shader pack the water stays in Sodium's mesh; each corner then also remembers how high the sea may roll there. */
@Mixin(value = DefaultFluidRenderer.class, remap = false)
abstract class DefaultFluidRendererMixin implements Hooked {
	@Shadow
	@Final
	private ChunkVertexEncoder.Vertex[] vertices;

	@Inject(method = "writeQuad", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/model/quad/ModelQuadView;sodium$getSprite()Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;"))
	private void waterandstuff$sea(ChunkModelBuilder builder, TranslucentGeometryCollector collector, Material material, BlockPos offset, ModelQuadView quad, ModelQuadFacing facing, boolean flip, CallbackInfo ci) {
		SodiumWater.Building b = SodiumWater.PACKED.get();
		if (b != null) {
			for (ChunkVertexEncoder.Vertex v : vertices) {
				float height = v.y - offset.getY();
				if (height > 0.01F && height < 0.999F) {
					int x = Math.round(v.x), z = Math.round(v.z);
					float t = Math.clamp((height - 0.92F) / 0.079F, 0, 1), sea = b.mesher.seaInSection(x, offset.getY(), z) * (1 - t * t * (3 - 2 * t));
					b.sea |= IrisWaves.mark(v, sea);
				}
			}
		}
	}
}
