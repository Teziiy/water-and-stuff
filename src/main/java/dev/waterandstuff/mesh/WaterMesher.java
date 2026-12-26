package dev.waterandstuff.mesh;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Turns the water in one chunk section into compact face records.
 *
 * <p>Every visible water face becomes ONE record. The GPU then draws a small shared grid once per record, so how finely
 * water is subdivided can change with distance without ever rebuilding this data. Colour, light and flow are stored per
 * corner and averaged with the neighbouring blocks, so nothing steps at block or chunk borders.
 *
 * <p>The surface heights follow vanilla's FluidRenderer exactly, so water still lines up with the game's own rules.
 */
public final class WaterMesher {
	public static final int STRIDE = 64;
	public static final int FACE_UP = 0, FACE_DOWN = 1, FACE_NORTH = 2, FACE_SOUTH = 3, FACE_WEST = 4, FACE_EAST = 5;
	public static final int KIND_CAULDRON = 1, KIND_FALLING = 2, KIND_STILL = 4;

	private static final float FULL = 0.8888889F;
	/** Cells cached around the section: one extra on each side. */
	private static final int N = 18;

	/** Fluids up to 16 blocks outside the section, for games whose own view of the level ends sooner. */
	public interface Far {
		FluidState fluid(BlockPos pos);
	}

	private final BlockAndTintGetter level;
	private final Far far;
	private final int ox, oy, oz;
	private final Cell[] cells = new Cell[N * N * N];
	private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
	private ByteBuffer out = ByteBuffer.allocateDirect(STRIDE * 64).order(ByteOrder.nativeOrder());
	private ByteBuffer sides = ByteBuffer.allocateDirect(STRIDE * 16).order(ByteOrder.nativeOrder());
	private int faces, sideFaces;
	private float[] bases = new float[0];
	private int baseCount;

	private static final class Cell {
		boolean water, falling, blocked;
		int tint, sky, block;
		float flowX, flowZ, turbulence, openness, ocean;
	}

	/** Averages for one corner of a block, shared by the up-to-four blocks that touch it. */
	private static final class Corner {
		int r, g, b, sky, block;
		float flowX, flowZ, turbulence, openness, ocean;
	}

	private final Corner nw = new Corner(), ne = new Corner(), sw = new Corner(), se = new Corner();

	public WaterMesher(BlockAndTintGetter level, SectionPos section) {
		this(level, section, level::getFluidState);
	}

	public WaterMesher(BlockAndTintGetter level, SectionPos section, Far far) {
		this.level = level;
		this.far = far;
		this.ox = section.minBlockX();
		this.oy = section.minBlockY();
		this.oz = section.minBlockZ();
	}

	public @Nullable WaterMeshData finish() {
		if (faces + sideFaces == 0) {
			return null;
		}
		// Surface faces first, sides and undersides after them, so passes that only need sides can skip the rest.
		sides.flip();
		out = reserve(out, sides.remaining());
		out.put(sides);
		out.flip();
		return new WaterMeshData(out, faces + sideFaces, sideFaces, baseCount == 0 ? null : Arrays.copyOf(bases, baseCount));
	}

	// ---- per block -------------------------------------------------------------------------------------------------

	public void addWater(BlockPos pos, BlockState state, FluidState fluid) {
		BlockState down = level.getBlockState(pos.below());
		BlockState up = level.getBlockState(pos.above());
		BlockState north = level.getBlockState(pos.north());
		BlockState south = level.getBlockState(pos.south());
		BlockState west = level.getBlockState(pos.west());
		BlockState east = level.getBlockState(pos.east());

		boolean drawUp = !isWater(up);
		boolean drawDown = faceVisible(state, Direction.DOWN, down) && !occludes(Direction.DOWN, FULL, down);
		boolean drawNorth = faceVisible(state, Direction.NORTH, north);
		boolean drawSouth = faceVisible(state, Direction.SOUTH, south);
		boolean drawWest = faceVisible(state, Direction.WEST, west);
		boolean drawEast = faceVisible(state, Direction.EAST, east);
		if (!(drawUp || drawDown || drawNorth || drawSouth || drawWest || drawEast)) {
			return;
		}

		float self = height(pos, state);
		float hNE, hNW, hSE, hSW;
		if (self >= 1.0F) {
			hNE = hNW = hSE = hSW = 1.0F;
		} else {
			float hn = height(pos.north(), north), hs = height(pos.south(), south);
			float he = height(pos.east(), east), hw = height(pos.west(), west);
			hNE = cornerHeight(self, hn, he, pos.north().east());
			hNW = cornerHeight(self, hn, hw, pos.north().west());
			hSE = cornerHeight(self, hs, he, pos.south().east());
			hSW = cornerHeight(self, hs, hw, pos.south().west());
		}

		int x = pos.getX(), y = pos.getY(), z = pos.getZ();
		corner(nw, x, y, z);
		corner(ne, x + 1, y, z);
		corner(sw, x, y, z + 1);
		corner(se, x + 1, y, z + 1);

		boolean falling = fluid.isFalling() || (self >= 1.0F && !fluid.isSource());
		int kind = (falling ? KIND_FALLING : 0) | (fluid.isSource() ? KIND_STILL : 0);
		int edges = edgeFlags(pos, north, south, west, east, Math.min(Math.min(hNE, hNW), Math.min(hSE, hSW)));

		if (drawUp && !occludes(Direction.UP, Math.min(Math.min(hNW, hSW), Math.min(hSE, hNE)), up)) {
			face(x, y, z, FACE_UP, edges, kind, hNW, hNE, hSW, hSE, nw, ne, sw, se);
		}
		if (drawDown) {
			face(x, y, z, FACE_DOWN, 0, kind, 0.001F, 0.001F, 0.001F, 0.001F, nw, ne, sw, se);
		}
		float bottom = drawDown ? 0.001F : 0.0F;
		if (drawNorth && !occludes(Direction.NORTH, Math.max(hNW, hNE), north)) {
			face(x, y, z, FACE_NORTH, edges, kind, hNW, hNE, bottom, bottom, nw, ne, nw, ne);
		}
		if (drawSouth && !occludes(Direction.SOUTH, Math.max(hSE, hSW), south)) {
			face(x, y, z, FACE_SOUTH, edges, kind, hSW, hSE, bottom, bottom, sw, se, sw, se);
		}
		if (drawWest && !occludes(Direction.WEST, Math.max(hSW, hNW), west)) {
			face(x, y, z, FACE_WEST, edges, kind, hNW, hSW, bottom, bottom, nw, sw, nw, sw);
		}
		if (drawEast && !occludes(Direction.EAST, Math.max(hNE, hSE), east)) {
			face(x, y, z, FACE_EAST, edges, kind, hNE, hSE, bottom, bottom, ne, se, ne, se);
		}

		// Remember where falling water lands, for ripples.
		if (falling && self >= 1.0F && !isFallingColumn(pos.below(), down)) {
			boolean lands = isWater(down) || !down.getCollisionShape(level, pos.below()).isEmpty();
			if (lands) {
				addBase(x + 0.5F, isWater(down) ? y - 1 + FULL : y, z + 0.5F);
			}
		}
	}

	/** A water cauldron: its model is swapped for the empty cauldron and the surface is drawn here instead. */
	public void addCauldron(BlockPos pos, int fillLevel) {
		int x = pos.getX(), y = pos.getY(), z = pos.getZ();
		float h = (6.0F + 3.0F * fillLevel) / 16.0F;
		int light = LightCoordsUtil.max(LightCoordsUtil.getLightCoords(level, pos), LightCoordsUtil.getLightCoords(level, pos.above()));
		int tint = BiomeColors.getAverageWaterColor(level, pos);
		for (Corner c : new Corner[] {nw, ne, sw, se}) {
			c.r = tint >> 16 & 255;
			c.g = tint >> 8 & 255;
			c.b = tint & 255;
			c.sky = LightCoordsUtil.sky(light) * 17;
			c.block = LightCoordsUtil.block(light) * 17;
			c.flowX = c.flowZ = c.turbulence = c.openness = c.ocean = 0;
		}
		face(x, y, z, FACE_UP, 0x0F, KIND_CAULDRON | KIND_STILL, h, h, h, h, nw, ne, sw, se);
	}

	// ---- records ---------------------------------------------------------------------------------------------------

	private void face(int x, int y, int z, int face, int edges, int kind, float h0, float h1, float h2, float h3, Corner c0, Corner c1, Corner c2, Corner c3) {
		ByteBuffer out;
		if (face == FACE_UP) {
			out = this.out = reserve(this.out, STRIDE);
			faces++;
		} else {
			out = sides = reserve(sides, STRIDE);
			sideFaces++;
		}
		out.putInt(x).putInt(y).putInt(z);
		out.put((byte) face).put((byte) edges).put((byte) kind).put((byte) 0);
		out.putShort(unorm16(h0)).putShort(unorm16(h1)).putShort(unorm16(h2)).putShort(unorm16(h3));
		tint(out, c0);
		tint(out, c1);
		tint(out, c2);
		tint(out, c3);
		out.put((byte) c0.block).put((byte) c1.block).put((byte) c2.block).put((byte) c3.block);
		out.put(snorm(c0.flowX)).put(snorm(c0.flowZ)).put(snorm(c1.flowX)).put(snorm(c1.flowZ));
		out.put(snorm(c2.flowX)).put(snorm(c2.flowZ)).put(snorm(c3.flowX)).put(snorm(c3.flowZ));
		out.put(unorm(c0.turbulence)).put(unorm(c1.turbulence)).put(unorm(c2.turbulence)).put(unorm(c3.turbulence));
		out.put(unorm(c0.ocean)).put(unorm(c1.ocean)).put(unorm(c2.ocean)).put(unorm(c3.ocean));
		out.put(unorm(c0.openness)).put(unorm(c1.openness)).put(unorm(c2.openness)).put(unorm(c3.openness));
	}

	private static ByteBuffer reserve(ByteBuffer b, int bytes) {
		if (b.remaining() >= bytes) {
			return b;
		}
		ByteBuffer bigger = ByteBuffer.allocateDirect(Math.max(b.capacity() * 2, b.position() + bytes)).order(ByteOrder.nativeOrder());
		b.flip();
		return bigger.put(b);
	}

	private static void tint(ByteBuffer out, Corner c) {
		out.put((byte) c.r).put((byte) c.g).put((byte) c.b).put((byte) c.sky);
	}

	private static short unorm16(float v) {
		return (short) Math.round(Math.clamp(v, 0.0F, 1.0F) * 65535.0F);
	}

	private static byte unorm(float v) {
		return (byte) Math.round(Math.clamp(v, 0.0F, 1.0F) * 255.0F);
	}

	private static byte snorm(float v) {
		return (byte) Math.round(Math.clamp(v, -1.0F, 1.0F) * 127.0F);
	}

	private void addBase(float x, float y, float z) {
		if (baseCount + 3 > bases.length) {
			bases = Arrays.copyOf(bases, Math.max(24, bases.length * 2));
		}
		bases[baseCount++] = x;
		bases[baseCount++] = y;
		bases[baseCount++] = z;
	}

	// ---- smooth per-corner values ----------------------------------------------------------------------------------

	private void corner(Corner c, int x, int y, int z) {
		int r = 0, g = 0, b = 0, sky = 0, block = 0, lit = 0, wet = 0;
		float fx = 0, fz = 0, turb = 0, open = 0, ocean = 0;
		for (int i = 0; i < 4; i++) {
			Cell cell = cell(x - (i & 1), y, z - (i >> 1));
			r += cell.tint >> 16 & 255;
			g += cell.tint >> 8 & 255;
			b += cell.tint & 255;
			open += cell.openness;
			if (!cell.blocked) {
				sky += cell.sky;
				block += cell.block;
				lit++;
			}
			if (cell.water) {
				fx += cell.flowX;
				fz += cell.flowZ;
				ocean += cell.ocean;
				turb = Math.max(turb, cell.turbulence);
				wet++;
			}
		}
		c.r = r >> 2;
		c.g = g >> 2;
		c.b = b >> 2;
		c.openness = open * 0.25F;
		c.ocean = wet == 0 ? 0 : ocean / wet;
		c.sky = lit == 0 ? 0 : sky * 17 / lit;
		c.block = lit == 0 ? 0 : block * 17 / lit;
		c.flowX = wet == 0 ? 0 : fx / wet;
		c.flowZ = wet == 0 ? 0 : fz / wet;
		c.turbulence = turb;
	}

	private float[] seas;

	/** As {@link #sea}, for a block position counted from the corner of the section. */
	public float seaInSection(int x, int y, int z) {
		return sea(ox + x, oy + y, oz + z);
	}

	/**
	 * How much the big waves may lift the corner at the north-west of this block, 0 to 1: the same as swell() in the
	 * shaders. Used when a shader pack draws the water and only the waves are ours.
	 */
	public float sea(int x, int y, int z) {
		if (seas == null) {
			seas = new float[N * N * N];
			Arrays.fill(seas, -1);
		}
		float open = 0;
		for (int i = 0; i < 4; i++) {
			int cx = x - (i & 1), cz = z - (i >> 1), index = (cx - ox + 1) + ((y - oy + 1) * N + (cz - oz + 1)) * N;
			if (seas[index] < 0) {
				seas[index] = far.fluid(scratch.set(cx, y, cz)).is(Fluids.WATER) ? openness(new Cell(), cx, y, cz) : 0;
			}
			open += seas[index] * 0.25F;
		}
		float t = Math.clamp((open - 0.61F) / 0.37F, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private Cell cell(int x, int y, int z) {
		int index = (x - ox + 1) + ((y - oy + 1) * N + (z - oz + 1)) * N;
		Cell cell = cells[index];
		if (cell != null) {
			return cell;
		}
		cell = new Cell();
		cells[index] = cell;
		BlockPos pos = new BlockPos(x, y, z);
		BlockState state = level.getBlockState(pos);
		FluidState fluid = state.getFluidState();
		cell.water = fluid.is(Fluids.WATER);
		cell.tint = BiomeColors.getAverageWaterColor(level, pos);
		BlockState above = level.getBlockState(pos.above());
		cell.blocked = state.isSolidRender() && above.isSolidRender();
		int light = LightCoordsUtil.max(LightCoordsUtil.getLightCoords(level, pos), LightCoordsUtil.getLightCoords(level, pos.above()));
		cell.sky = LightCoordsUtil.sky(light);
		cell.block = LightCoordsUtil.block(light);
		if (cell.water) {
			Vec3 flow = fluid.getFlow(level, pos);
			cell.flowX = (float) flow.x;
			cell.flowZ = (float) flow.z;
			cell.falling = isFallingColumn(pos, state);
			float turb = (cell.flowX != 0 || cell.flowZ != 0) ? 0.15F : 0.0F;
			if (state.is(Blocks.BUBBLE_COLUMN)) {
				turb = 0.75F;
			}
			// Churned where water pours in from above, easing off over two blocks.
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					FluidState above2 = far.fluid(scratch.set(x + dx, y + 1, z + dz));
					if (above2.is(Fluids.WATER) && !above2.isSource() && far.fluid(scratch.set(x + dx, y, z + dz)).is(Fluids.WATER)) {
						turb = Math.max(turb, 1.0F - 0.30F * (float) Math.sqrt(dx * dx + dz * dz));
					}
				}
			}
			cell.turbulence = turb;
			cell.openness = openness(cell, x, y, z);
		}
		return cell;
	}

	/**
	 * 0 in ponds, up to 0.6 on wide lakes and rivers, 1 only on open ocean. Looks a few blocks out in eight directions, so
	 * it changes gradually towards shores and biome borders.
	 */
	private float openness(Cell cell, int x, int y, int z) {
		net.minecraft.client.multiplayer.ClientLevel world = net.minecraft.client.Minecraft.getInstance().level;
		// Minecraft calls many wide straits and bays "river" or "shore". At sea level, water this open is sea all the same.
		boolean seaLevel = world != null && y == world.getSeaLevel() - 1;
		int open = 0, ocean = 0, oceanDeep = 0, deep = 0;
		for (int i = 0; i < 8; i++) {
			int dx = (i < 3 ? 1 : i < 5 ? 0 : -1), dz = (i == 0 || i == 3 || i == 5 ? 1 : i == 1 || i == 6 ? 0 : -1);
			for (int step = 5; step <= 15; step += 5) {
				scratch.set(x + dx * step, y, z + dz * step);
				if (!far.fluid(scratch).is(Fluids.WATER)) {
					break;
				}
				open++;
				boolean isOcean = world != null && world.getBiome(scratch).is(net.minecraft.tags.BiomeTags.IS_OCEAN);
				if (isOcean) {
					ocean++;
				}
				// Tall waves need room below them, so shallows do not count.
				if ((isOcean || seaLevel) && far.fluid(scratch.setY(y - 4)).is(Fluids.WATER)) {
					deep++;
					if (isOcean) {
						oceanDeep++;
					}
				}
			}
		}
		boolean here = world != null && world.getBiome(scratch.set(x, y, z)).is(net.minecraft.tags.BiomeTags.IS_OCEAN);
		float wide = seaLevel ? Math.clamp((open - 14) / 9.0F, 0.0F, 1.0F) : 0.0F;
		cell.ocean = Math.max((ocean + (here ? 4 : 0)) / (open + 4.0F), wide);
		return (open * 0.6F + Math.max(oceanDeep, deep * wide) * 0.4F) / 24.0F;
	}

	/** True for water that has more water pouring onto it from above and is not a still source. */
	private boolean isFallingColumn(BlockPos pos, BlockState state) {
		FluidState fluid = state.getFluidState();
		return fluid.is(Fluids.WATER) && !fluid.isSource() && level.getFluidState(pos.above()).is(Fluids.WATER);
	}

	/** Bits for which of the 4 edges and 4 corners of this block touch something solid at the waterline. */
	private int edgeFlags(BlockPos pos, BlockState n, BlockState s, BlockState w, BlockState e, float h) {
		int f = 0;
		boolean bn = wall(pos.north(), n, h), bs = wall(pos.south(), s, h), bw = wall(pos.west(), w, h), be = wall(pos.east(), e, h);
		if (bn) f |= 1;
		if (bs) f |= 2;
		if (bw) f |= 4;
		if (be) f |= 8;
		if (!bn && !bw && wall(pos.north().west(), h)) f |= 16;
		if (!bn && !be && wall(pos.north().east(), h)) f |= 32;
		if (!bs && !bw && wall(pos.south().west(), h)) f |= 64;
		if (!bs && !be && wall(pos.south().east(), h)) f |= 128;
		return f;
	}

	private boolean wall(BlockPos pos, float h) {
		return wall(pos, level.getBlockState(pos), h);
	}

	private boolean wall(BlockPos pos, BlockState state, float h) {
		if (state.isAir() || isWater(state)) {
			return false;
		}
		return state.isSolidRender() || state.getCollisionShape(level, pos).max(Direction.Axis.Y) >= Math.min(h, FULL);
	}

	// ---- vanilla's surface rules -----------------------------------------------------------------------------------

	private static boolean isWater(BlockState state) {
		return state.getFluidState().is(Fluids.WATER);
	}

	private static boolean faceVisible(BlockState self, Direction dir, BlockState neighbour) {
		return !isWater(neighbour) && !occludedBy(dir.getOpposite(), 1.0F, self);
	}

	private static boolean occludes(Direction dir, float height, BlockState neighbour) {
		return occludedBy(dir, height, neighbour);
	}

	private static boolean occludedBy(Direction dir, float height, BlockState state) {
		VoxelShape occluder = state.getFaceOcclusionShape(dir.getOpposite());
		if (occluder == Shapes.empty()) {
			return false;
		}
		if (occluder == Shapes.block()) {
			return dir != Direction.UP || height == 1.0F;
		}
		return Shapes.blockOccludes(Shapes.box(0.0, 0.0, 0.0, 1.0, height, 1.0), occluder, dir);
	}

	private float height(BlockPos pos, BlockState state) {
		FluidState fluid = state.getFluidState();
		if (fluid.is(Fluids.WATER)) {
			return isWater(level.getBlockState(pos.above())) ? 1.0F : fluid.getOwnHeight();
		}
		return state.isSolid() ? -1.0F : 0.0F;
	}

	private float cornerHeight(float self, float a, float b, BlockPos diagonal) {
		if (a >= 1.0F || b >= 1.0F) {
			return 1.0F;
		}
		float sum = 0, weight = 0;
		if (a > 0.0F || b > 0.0F) {
			float d = height(diagonal, level.getBlockState(diagonal));
			if (d >= 1.0F) {
				return 1.0F;
			}
			if (d >= 0.8F) {
				sum += d * 10;
				weight += 10;
			} else if (d >= 0) {
				sum += d;
				weight++;
			}
		}
		for (int i = 0; i < 3; i++) {
			float h = i == 0 ? self : i == 1 ? a : b;
			if (h >= 0.8F) {
				sum += h * 10;
				weight += 10;
			} else if (h >= 0) {
				sum += h;
				weight++;
			}
		}
		return sum / weight;
	}
}
