package dev.waterandstuff.mixin.sodium;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.compat.SodiumWater;
import java.util.List;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our mesh goes into use at the very moment Sodium's does. */
@Mixin(value = RenderSectionManager.class, remap = false)
abstract class RenderSectionManagerMixin implements Hooked {
	@Inject(method = "updateWithResult", at = @At("HEAD"))
	private void waterandstuff$publish(Viewport viewport, RenderSection section, ChunkBuildOutput output, List<RenderSection> pending, CallbackInfoReturnable<Integer> cir) {
		SodiumWater.Result r = ((SodiumWater.Carrier) output).waterandstuff$result();
		WaterAndStuff.renderer().meshes.publish(SectionPos.asLong(section.getChunkX(), section.getChunkY(), section.getChunkZ()), r.mesh(), r.wet(), r.ours(), r.sea());
	}
}
