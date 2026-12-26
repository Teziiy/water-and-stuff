package dev.waterandstuff.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.waterandstuff.compat.Hooked;
import dev.waterandstuff.compat.SodiumWater;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.FluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The same as SectionCompilerMixin, for Sodium: takes water (and only water) out of its chunk mesh. */
@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
abstract class ChunkBuilderMeshingTaskMixin implements Hooked {
	@Shadow
	@Final
	private ChunkRenderContext renderContext;

	@WrapOperation(method = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
		at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/FluidRenderer;render(Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector;Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;)V"))
	private void waterandstuff$water(FluidRenderer renderer, LevelSlice level, BlockState state, FluidState fluid, BlockPos pos, BlockPos offset, TranslucentGeometryCollector collector, ChunkBuildBuffers buffers,
			Operation<Void> original, @Share("water") LocalRef<SodiumWater.Building> water) {
		if (!fluid.is(Fluids.WATER)) {
			original.call(renderer, level, state, fluid, pos, offset, collector, buffers);
			return;
		}
		SodiumWater.Building b = water.get();
		if (b == null) {
			water.set(b = SodiumWater.begin(level, renderContext));
		}
		if (b.ours) {
			b.mesher.addWater(pos, state, fluid);
			return;
		}
		if (b.packed) {
			SodiumWater.PACKED.set(b);
		}
		try {
			original.call(renderer, level, state, fluid, pos, offset, collector, buffers);
		} finally {
			SodiumWater.PACKED.remove();
		}
	}

	@WrapOperation(method = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;", remap = true))
	private BlockStateModel waterandstuff$cauldron(BlockStateModelSet models, BlockState state, Operation<BlockStateModel> original, @Local(name = "slice") LevelSlice level, @Local(name = "blockPos") BlockPos.MutableBlockPos pos,
			@Share("water") LocalRef<SodiumWater.Building> water) {
		if (state.is(Blocks.WATER_CAULDRON)) {
			SodiumWater.Building b = water.get();
			if (b == null) {
				water.set(b = SodiumWater.begin(level, renderContext));
			}
			if (b.ours) {
				b.mesher.addCauldron(pos, state.getValue(LayeredCauldronBlock.LEVEL));
				return original.call(models, Blocks.CAULDRON.defaultBlockState());
			}
		}
		return original.call(models, state);
	}

	@Inject(method = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
		at = @At("RETURN"))
	private void waterandstuff$carry(CallbackInfoReturnable<ChunkBuildOutput> cir, @Share("water") LocalRef<SodiumWater.Building> water) {
		if (cir.getReturnValue() != null && water.get() != null) {
			((SodiumWater.Carrier) cir.getReturnValue()).waterandstuff$carry(water.get().finish());
		}
	}
}
