package dev.waterandstuff.mixin.sodium;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.compat.Hooked;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Frees our mesh when Sodium drops a chunk section. */
@Mixin(value = RenderSection.class, remap = false)
abstract class RenderSectionMixin implements Hooked {
	@Inject(method = "delete", at = @At("HEAD"))
	private void waterandstuff$unload(CallbackInfo ci) {
		RenderSection me = (RenderSection) (Object) this;
		WaterAndStuff.renderer().meshes.unload(SectionPos.asLong(me.getChunkX(), me.getChunkY(), me.getChunkZ()));
	}
}
