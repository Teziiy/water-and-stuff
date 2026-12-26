package dev.waterandstuff.mixin.sodium;

import dev.waterandstuff.compat.SodiumWater;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = ChunkBuildOutput.class, remap = false)
abstract class ChunkBuildOutputMixin implements SodiumWater.Carrier {
	@Unique
	private SodiumWater.Result waterandstuff$water = SodiumWater.Result.DRY;

	@Override
	public void waterandstuff$carry(SodiumWater.Result result) {
		waterandstuff$water = result;
	}

	@Override
	public SodiumWater.Result waterandstuff$result() {
		return waterandstuff$water;
	}
}
