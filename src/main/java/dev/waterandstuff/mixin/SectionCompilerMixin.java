package dev.waterandstuff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.mesh.WaterMesher;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Takes water (and only water) out of the vanilla chunk mesh and hands it to our own mesher. */
@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/FluidRenderer;tesselate(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V"))
	private void waterandstuff$water(FluidRenderer renderer, BlockAndTintGetter level, BlockPos pos, FluidRenderer.Output output, BlockState state, FluidState fluid, Operation<Void> original,
			@Local(argsOnly = true) SectionPos section, @Share("mesher") LocalRef<WaterMesher> mesher, @Share("wet") LocalBooleanRef wet) {
		if (!fluid.is(Fluids.WATER)) {
			original.call(renderer, level, pos, output, state, fluid);
			return;
		}
		wet.set(true);
		if (!WaterAndStuff.active()) {
			original.call(renderer, level, pos, output, state, fluid);
			return;
		}
		if (mesher.get() == null) {
			mesher.set(new WaterMesher(level, section));
		}
		mesher.get().addWater(pos, state, fluid);
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"))
	private BlockStateModel waterandstuff$cauldron(BlockStateModelSet models, BlockState state, Operation<BlockStateModel> original,
			@Local(argsOnly = true) SectionPos section, @Local(argsOnly = true) RenderSectionRegion region, @Local(name = "pos") BlockPos pos,
			@Share("mesher") LocalRef<WaterMesher> mesher, @Share("wet") LocalBooleanRef wet) {
		if (state.is(Blocks.WATER_CAULDRON)) {
			wet.set(true);
			if (WaterAndStuff.active()) {
				if (mesher.get() == null) {
					mesher.set(new WaterMesher(region, section));
				}
				mesher.get().addCauldron(pos, state.getValue(LayeredCauldronBlock.LEVEL));
				return original.call(models, Blocks.CAULDRON.defaultBlockState());
			}
		}
		return original.call(models, state);
	}

	@Inject(method = "compile", at = @At("RETURN"))
	private void waterandstuff$publish(SectionPos section, RenderSectionRegion region, VertexSorting sorting, SectionBufferBuilderPack builders, CallbackInfoReturnable<SectionCompiler.Results> cir,
			@Share("mesher") LocalRef<WaterMesher> mesher, @Share("wet") LocalBooleanRef wet) {
		WaterAndStuff.renderer().meshes.publish(section.asLong(), mesher.get() == null ? null : mesher.get().finish(), wet.get(), mesher.get() != null);
	}
}
