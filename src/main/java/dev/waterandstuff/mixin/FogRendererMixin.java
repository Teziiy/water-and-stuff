package dev.waterandstuff.mixin;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.render.WaterRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Under water our own absorption replaces vanilla's flat blue fog, so that fog is moved out of sight. */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
	// Early (order 500), because Sodium copies the fog at this same point: after it, blocks would keep the blue fog under our own light.
	@Inject(method = "setupFog", at = @At("RETURN"), order = 500)
	private void waterandstuff$clearWaterFog(Camera camera, int renderDistance, DeltaTracker delta, float darken, ClientLevel level, boolean bossFog, CallbackInfoReturnable<FogData> cir) {
		if (!WaterAndStuff.active() || !WaterAndStuff.config().underwater || camera.getFogType() != FogType.WATER) {
			return;
		}
		if (!WaterRenderer.clearSighted(camera.entity())) {
			return;
		}
		FogData fog = cir.getReturnValue();
		fog.environmentalStart = 100000.0F;
		fog.environmentalEnd = 100001.0F;
		fog.skyEnd = renderDistance * 16;
		fog.cloudEnd = 2048.0F;
		// The colour of the sky's horizon, seen through the surface from below.
		Vector3fc sky = camera.attributeProbe().getValue(EnvironmentAttributes.FOG_COLOR, delta.getGameTimeDeltaPartialTick(false));
		fog.color.set(sky.x(), sky.y(), sky.z(), 1.0F);
	}
}
