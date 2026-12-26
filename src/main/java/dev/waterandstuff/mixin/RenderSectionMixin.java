package dev.waterandstuff.mixin;

import dev.waterandstuff.WaterAndStuff;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Frees our mesh when the game drops or moves a chunk section. */
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class RenderSectionMixin {
	@Shadow
	private volatile long sectionNode;

	@Inject(method = "reset", at = @At("HEAD"))
	private void waterandstuff$unload(CallbackInfo ci) {
		WaterAndStuff.renderer().meshes.unload(sectionNode);
	}
}
