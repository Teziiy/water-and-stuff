package dev.waterandstuff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.render.SplitRenderPass;
import dev.waterandstuff.render.WaterRenderer;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.OptionsRenderState;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@Shadow
	@Final
	private LevelTargetBundle targets;
	@Shadow
	@Final
	private GameRenderer gameRenderer;
	@Shadow
	@Final
	private OptionsRenderState optionsRenderState;

	@Inject(method = "render", at = @At("HEAD"))
	private void waterandstuff$frameStart(CallbackInfo ci) {
		WaterRenderer water = WaterAndStuff.renderer();
		water.hasWaterMask = false;
		water.waterMask = null;
		water.skyView = null;
		water.terrain = null;
	}

	/** The game's own drawable terrain; the event we draw from does not know the one Sodium puts in its place. */
	@Inject(method = "executeSolid", at = @At("HEAD"))
	private void waterandstuff$terrain(CallbackInfo ci, @Local(argsOnly = true) ChunkSectionsToRender terrain) {
		WaterAndStuff.renderer().terrain = terrain;
	}

	/** Vanilla only draws the boat mask when a boat is visible; remember that it did. */
	@Inject(method = "executeWaterMask", at = @At("HEAD"))
	private void waterandstuff$mask(FeatureRenderDispatcher.PreparedFrame frame, CallbackInfo ci) {
		WaterAndStuff.renderer().hasWaterMask = true;
		WaterAndStuff.renderer().waterMask = targets.waterMask.get().getColorTextureView();
	}

	@WrapOperation(method = "lambda$addMainPass$0", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
	private RenderPass waterandstuff$splittable(CommandEncoder encoder, Supplier<String> label, RenderPassLayout layout, GpuTextureView color, Optional<Vector4fc> clear,
			GpuTextureView depth, OptionalDouble clearDepth, Operation<RenderPass> original) {
		RenderPass pass = original.call(encoder, label, layout, color, clear, depth, clearDepth);
		if (!WaterAndStuff.active() || WaterAndStuff.overPack()) {
			return pass;
		}
		WaterRenderer water = WaterAndStuff.renderer();
		water.waterMask = targets.waterMask.get().getColorTextureView();
		water.skyView = optionsRenderState.improvedFog ? targets.sky.get().getColorTextureView() : null;
		return gameRenderer.useImprovedTransparency() ? pass : new SplitRenderPass(pass, label, layout, color, depth);
	}
}
