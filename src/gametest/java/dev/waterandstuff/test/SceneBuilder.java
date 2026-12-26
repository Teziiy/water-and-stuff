package dev.waterandstuff.test;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** A forest pool with a waterfall (like the video), a rig of awkward cases, and a patch of open sea. */
final class SceneBuilder {
	private static final int TOP = -50;
	private static final Block[] BED = {Blocks.GRAVEL, Blocks.STONE, Blocks.ANDESITE, Blocks.COBBLESTONE, Blocks.GRAVEL, Blocks.TUFF, Blocks.MOSSY_COBBLESTONE, Blocks.DIORITE};
	private final ServerLevel level;
	private final Random random = new Random(7);

	private SceneBuilder(ServerLevel level) {
		this.level = level;
	}

	static void build(ServerLevel level) {
		SceneBuilder b = new SceneBuilder(level);
		b.pool();
		b.rig();
		b.sea();
	}

	private void set(int x, int y, int z, BlockState s) {
		level.setBlock(new BlockPos(x, y, z), s, 2);
	}

	private void set(int x, int y, int z, Block b) {
		set(x, y, z, b.defaultBlockState());
	}

	private void box(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
		for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, b);
	}

	private Block bed() {
		return BED[random.nextInt(BED.length)];
	}

	private void pool() {
		for (int x = -36; x <= 36; x++) {
			for (int z = -36; z <= 36; z++) {
				double a = Math.atan2(z, x), r = Math.sqrt(x * x + z * z) / (22 + 1.6 * Math.sin(a * 3) + 1.1 * Math.sin(a * 7 + 1));
				int depth = r < 1 ? Math.max(1, (int) Math.round(7.5 * Math.pow(1 - r, 0.75))) : 0;
				for (int y = -60; y <= TOP; y++) {
					boolean wet = y > TOP - depth;
					set(x, y, z, wet ? Blocks.WATER : r > 1.05 && y == TOP ? Blocks.GRASS_BLOCK : r > 1.05 && y > TOP - 3 ? Blocks.DIRT : bed());
				}
				if (r > 1.08 && r < 1.6 && z > -20 && random.nextInt(4) == 0) {
					set(x, TOP + 1, z, random.nextInt(3) == 0 ? Blocks.FERN : Blocks.SHORT_GRASS);
				}
			}
		}
		// Boulders breaking the surface.
		for (int[] p : new int[][] {{-9, 6}, {-10, 6}, {-9, 7}, {8, -4}, {13, 3}}) {
			box(p[0], TOP - 7, p[1], p[0], TOP + (p[0] == 13 ? 1 : 0), p[1], Blocks.ANDESITE);
		}
		for (int[] p : new int[][] {{-14, 4}, {-13, 6}, {-15, 7}, {-12, 9}}) set(p[0], TOP + 1, p[1], Blocks.LILY_PAD);
		// Cliff and waterfall.
		for (int x = -11; x <= 11; x++) for (int z = -33; z <= -20; z++) {
			int h = 10 - Math.max(0, Math.abs(x) - 6) - random.nextInt(2);
			for (int y = TOP - 8; y <= TOP + h; y++) set(x, y, z, random.nextInt(4) == 0 ? Blocks.MOSSY_COBBLESTONE : bed());
		}
		box(-2, TOP + 9, -30, 2, TOP + 11, -20, Blocks.STONE);
		box(-1, TOP + 10, -29, 1, TOP + 11, -20, Blocks.AIR);
		// Trees.
		for (int i = 0; i < 26; i++) {
			double a = i * Math.PI * 2 / 26;
			int x = (int) Math.round(Math.cos(a) * (28 + i % 3 * 2)), z = (int) Math.round(Math.sin(a) * (28 + i % 3 * 2));
			if (z < -16 && Math.abs(x) < 14 || z > 22 && Math.abs(x) < 6) continue;
			tree(x, z, 7 + i % 4);
		}
		for (int x = -1; x <= 1; x++) level.setBlock(new BlockPos(x, TOP + 10, -22), Blocks.WATER.defaultBlockState(), 3);
	}

	private void tree(int x, int z, int h) {
		for (int y = 3; y <= h + 1; y++) {
			int r = Math.max(0, (h + 2 - y) / 2 - (y & 1) + (y > h - 1 ? 0 : 1));
			for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
				if (Math.abs(dx) + Math.abs(dz) <= r + 1) {
					set(x + dx, TOP + y, z + dz, Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
				}
			}
		}
		for (int y = 1; y <= h; y++) set(x, TOP + y, z, Blocks.SPRUCE_LOG);
	}

	private void rig() {
		int g = -60;
		// Glass tank, half full, with an ice lid on one side.
		box(61, g, -2, 67, g + 4, 2, Blocks.GLASS);
		box(62, g, -1, 66, g + 4, 1, Blocks.AIR);
		box(62, g, -1, 66, g, 1, Blocks.SAND);
		box(62, g + 1, -1, 66, g + 3, 1, Blocks.WATER);
		box(66, g + 3, -1, 66, g + 3, 1, Blocks.ICE);
		set(63, g + 1, 0, Blocks.SEA_LANTERN);
		// Cauldrons at three levels.
		for (int i = 1; i <= 3; i++) set(68 + i * 2, g, 4, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, i));
		set(76, g, 4, Blocks.CAULDRON);
		// Pool with waterlogged blocks.
		box(70, g, -6, 80, g + 1, 1, Blocks.STONE_BRICKS);
		box(71, g + 1, -5, 79, g + 1, 0, Blocks.WATER);
		var wl = BlockStateProperties.WATERLOGGED;
		set(72, g + 1, -3, Blocks.STONE_STAIRS.defaultBlockState().setValue(wl, true));
		set(74, g + 1, -3, Blocks.OAK_FENCE.defaultBlockState().setValue(wl, true));
		set(76, g + 1, -3, Blocks.STONE_SLAB.defaultBlockState().setValue(wl, true));
		set(78, g + 1, -3, Blocks.IRON_BARS.defaultBlockState().setValue(wl, true));
		// Bubble columns.
		box(83, g, -6, 93, g + 5, 0, Blocks.STONE_BRICKS);
		box(84, g + 1, -5, 92, g + 5, -1, Blocks.WATER);
		level.setBlock(new BlockPos(86, g, -3), Blocks.SOUL_SAND.defaultBlockState(), 3);
		level.setBlock(new BlockPos(90, g, -3), Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
		// Water running down steps.
		for (int i = 0; i < 6; i++) box(84, g, 2 + i, 87, g + 5 - i, 2 + i, Blocks.SMOOTH_STONE);
		for (int x = 84; x <= 87; x++) level.setBlock(new BlockPos(x, g + 6, 2), Blocks.WATER.defaultBlockState(), 3);
		// Lava next to it must stay vanilla.
		box(90, g, 4, 94, g, 8, Blocks.STONE_BRICKS);
		box(91, g, 5, 93, g, 7, Blocks.LAVA);
	}

	/** A deep ocean behind a sloping beach. The biome is set by WaterScenes. */
	private void sea() {
		for (int x = -96; x <= 96; x++) for (int z = 60; z <= 240; z++) {
			boolean wall = Math.abs(x) == 96 || z == 240;
			int floor = wall ? -44 : Math.max(-63, -45 - (int) ((z - 64) * 0.45 + 1.5 * Math.sin(x * 0.13)));
			if (z < 66) floor = -44;
			for (int y = -63; y <= -45; y++) {
				set(x, y, z, y <= floor ? Blocks.SAND : Blocks.WATER);
			}
			if (floor == -44) set(x, -44, z, Blocks.SAND);
		}
	}
}
