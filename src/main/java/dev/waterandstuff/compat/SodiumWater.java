package dev.waterandstuff.compat;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.mesh.WaterMeshData;
import dev.waterandstuff.mesh.WaterMesher;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/** What the hooks in Sodium share. Only loaded when Sodium is there. */
public final class SodiumWater {
	/** The water of one finished chunk section, carried along with Sodium's own result until that is taken into use. */
	public record Result(@Nullable WaterMeshData mesh, boolean wet, boolean ours, boolean sea) {
		public static final Result DRY = new Result(null, false, false, false);
	}

	public interface Carrier extends Hooked {
		void waterandstuff$carry(Result result);

		Result waterandstuff$result();
	}

	/** Water met so far in the section a worker thread is building. */
	public static final class Building {
		public final WaterMesher mesher;
		public final boolean ours, packed;
		public boolean sea;

		Building(WaterMesher mesher) {
			this.mesher = mesher;
			this.ours = WaterAndStuff.active();
			this.packed = !ours && WaterAndStuff.IRIS && IrisWaves.packInUse();
		}

		public Result finish() {
			return new Result(ours ? mesher.finish() : null, true, ours, sea);
		}
	}

	/** Set while Sodium itself builds a block of water for a shader pack, so the big waves can be written into its corners. */
	public static final ThreadLocal<Building> PACKED = new ThreadLocal<>();

	private SodiumWater() {
	}

	public static Building begin(LevelSlice level, ChunkRenderContext context) {
		SectionPos origin = context.getOrigin();
		ClonedChunkSection[] sections = context.getSections();
		int x0 = origin.getX() - 1, y0 = origin.getY() - 1, z0 = origin.getZ() - 1;
		// Sodium's view of the level ends two blocks outside the section, but it does have the neighbours' blocks.
		return new Building(new WaterMesher(level, origin, pos -> {
			int x = (pos.getX() >> 4) - x0, y = (pos.getY() >> 4) - y0, z = (pos.getZ() >> 4) - z0;
			if (x < 0 || y < 0 || z < 0 || x > 2 || y > 2 || z > 2) {
				return Fluids.EMPTY.defaultFluidState();
			}
			ClonedChunkSection section = sections[LevelSlice.getLocalSectionIndex(x, y, z)];
			PalettedContainerRO<BlockState> blocks = section == null ? null : section.getBlockData();
			return blocks == null ? Fluids.EMPTY.defaultFluidState() : blocks.get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15).getFluidState();
		}));
	}

	/** False when this Sodium is built differently from the one we know. */
	public static boolean fits() {
		return Hooked.all(ChunkBuilderMeshingTask.class, ChunkBuildOutput.class, RenderSectionManager.class, RenderSection.class, ShaderChunkRenderer.class);
	}

	/** Sodium also knows which boxes are hidden behind hills or underground. */
	public static boolean visible(double x1, double y1, double z1, double x2, double y2, double z2) {
		SodiumWorldRenderer renderer = SodiumWorldRenderer.instanceNullable();
		return renderer == null || renderer.isBoxVisible(x1, y1, z1, x2, y2, z2);
	}
}
