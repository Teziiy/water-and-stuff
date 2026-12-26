package dev.waterandstuff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.waterandstuff.WaterAndStuff;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.GameRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the exact projection used this frame, including view bobbing, so depth can be turned back into positions. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Shadow
	@Final
	private Lightmap lightmap;
	@Shadow
	@Final
	private GameRenderState gameRenderState;

	/** Daylight reaches deeper while you dive: see {@link dev.waterandstuff.render.WaterRenderer#liftLight}. */
	@WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Lightmap;render(Lnet/minecraft/client/renderer/state/LightmapRenderState;)V"))
	private void waterandstuff$light(Lightmap table, LightmapRenderState state, Operation<Void> original) {
		if (WaterAndStuff.renderer().lightChanged()) {
			state.needsUpdate = true;
		}
		original.call(table, state);
		try {
			WaterAndStuff.renderer().liftLight(state, lightmap.getTextureView());
		} catch (RuntimeException | LinkageError e) {
			WaterAndStuff.LOG.error("Raising the light under water failed", e);
			WaterAndStuff.block("water rendering failed, see the log");
		}
	}

	/** A shader pack needs this frame's sea before it starts, because it draws shadows first. */
	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Z)V"))
	private void waterandstuff$sea(CallbackInfo ci) {
		WaterAndStuff.refresh();
		if (WaterAndStuff.IRIS) {
			try {
				WaterAndStuff.renderer().preparePack(gameRenderState.levelRenderState);
			} catch (RuntimeException | LinkageError e) {
				WaterAndStuff.LOG.error("Making waves for the shader pack failed", e);
				WaterAndStuff.block("water rendering failed, see the log");
			}
		}
	}

	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
	private Matrix4f waterandstuff$projection(Matrix4f projection) {
		WaterAndStuff.renderer().captureProjection(projection);
		return projection;
	}
}
