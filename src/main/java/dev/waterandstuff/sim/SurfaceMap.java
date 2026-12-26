package dev.waterandstuff.sim;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import dev.waterandstuff.render.Tex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/**
 * A 64x64-block map around the player: where is water, how high is its surface, which way does it flow, can rain reach
 * it. The simulation uses it to bounce waves off shores and to keep waves from jumping between different water levels.
 *
 * <p>It is stored by world position modulo 64, so walking never moves existing entries; only the columns that enter the
 * area are read, plus a rolling refresh that picks up block changes within half a second.
 */
public final class SurfaceMap {
	public static final int SIZE = 64;
	private static final int UP = 10, DOWN = 18, PER_TICK = 420;

	private final float[] height = new float[SIZE * SIZE];
	private final byte[] flowX = new byte[SIZE * SIZE], flowZ = new byte[SIZE * SIZE], sky = new byte[SIZE * SIZE];
	private final ByteBuffer pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder());
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private Tex texture;
	private int cx, cz, eyeY, cursor, wet;
	private int baseY;
	private boolean ready, dirty = true;
	private ClientLevel level;

	public SurfaceMap() {
		Arrays.fill(height, Float.NaN);
	}

	/** Called once per client tick. */
	public void tick(ClientLevel level, double x, double y, double z) {
		int nx = (int) Math.floor(x), nz = (int) Math.floor(z);
		eyeY = (int) Math.floor(y);
		if (this.level != level || !ready || Math.abs(nx - cx) >= SIZE || Math.abs(nz - cz) >= SIZE) {
			this.level = level;
			Arrays.fill(height, Float.NaN);
			cx = nx;
			cz = nz;
			ready = true;
			for (int i = 0; i < SIZE * SIZE; i++) {
				scan(i);
			}
		} else {
			while (cx != nx) {
				cx += Integer.signum(nx - cx);
				for (int k = -SIZE / 2; k < SIZE / 2; k++) {
					scan(index(cx + SIZE / 2 - 1, cz + k));
					scan(index(cx - SIZE / 2, cz + k));
				}
			}
			while (cz != nz) {
				cz += Integer.signum(nz - cz);
				for (int k = -SIZE / 2; k < SIZE / 2; k++) {
					scan(index(cx + k, cz + SIZE / 2 - 1));
					scan(index(cx + k, cz - SIZE / 2));
				}
			}
			for (int i = 0; i < PER_TICK; i++) {
				scan(cursor);
				cursor = (cursor + 1) % (SIZE * SIZE);
			}
		}
		// One byte covers 31 blocks in 1/8 steps, from 20 below the base to 11 above it.
		if (Math.abs(eyeY - baseY) > 1) {
			baseY = eyeY;
			dirty = true;
		}
	}

	private static int index(int x, int z) {
		return (z & SIZE - 1) * SIZE + (x & SIZE - 1);
	}

	/** World coordinate inside the current window for a wrapped one. */
	private static int unwrap(int wrapped, int centre) {
		int lo = centre - SIZE / 2;
		return lo + (wrapped - lo & SIZE - 1);
	}

	private void scan(int i) {
		int x = unwrap(i & SIZE - 1, cx), z = unwrap(i / SIZE, cz);
		float h = Float.NaN;
		byte fx = 0, fz = 0, light = 0;
		LevelChunk chunk = level.getChunkSource().getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z), ChunkStatus.FULL, false);
		if (chunk != null) {
			int top = Math.min(eyeY + UP, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15));
			boolean wasFall = false;
			for (int y = top; y >= Math.max(eyeY - DOWN, level.getMinY()); y--) {
				FluidState fluid = chunk.getBlockState(pos.set(x, y, z)).getFluidState();
				// Falling water has no surface of its own: keep going down to the pool it lands in.
				if (fluid.is(Fluids.WATER) && !fluid.isSource() && (fluid.isFalling() || level.getFluidState(pos.set(x, y + 1, z)).is(Fluids.WATER))) {
					wasFall = true;
					continue;
				}
				if (fluid.is(Fluids.WATER)) {
					if (wasFall || !level.getFluidState(pos.set(x, y + 1, z)).is(Fluids.WATER)) {
						pos.set(x, y, z);
						h = y + fluid.getOwnHeight();
						if (!fluid.isSource()) {
							Vec3 flow = fluid.getFlow(level, pos);
							fx = (byte) Math.round(flow.x * 127);
							fz = (byte) Math.round(flow.z * 127);
						}
						light = (byte) (level.getBrightness(LightLayer.SKY, pos.set(x, y + 1, z)) * 17);
					}
					break;
				}
				if (wasFall) {
					break;
				}
			}
		}
		if (Float.isNaN(h) != Float.isNaN(height[i])) {
			wet += Float.isNaN(h) ? -1 : 1;
		}
		if (Float.floatToIntBits(h) != Float.floatToIntBits(height[i]) || fx != flowX[i] || fz != flowZ[i] || light != sky[i]) {
			height[i] = h;
			flowX[i] = fx;
			flowZ[i] = fz;
			sky[i] = light;
			dirty = true;
		}
	}

	/** Water surface height at a world position, or NaN over land or outside the area. */
	public float heightAt(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!ready || Math.abs(bx - cx) >= SIZE / 2 || Math.abs(bz - cz) >= SIZE / 2) {
			return Float.NaN;
		}
		return height[index(bx, bz)];
	}

	public boolean hasWater() {
		return ready && wet > 0;
	}

	public int centerX() {
		return cx;
	}

	public int centerZ() {
		return cz;
	}

	public int baseY() {
		return baseY;
	}

	/** Uploads if anything changed. R = height (0 = land, 1/8 block steps), GB = flow, A = sky light. */
	public Tex upload() {
		if (texture == null) {
			texture = new Tex("surface map", GpuFormat.RGBA8_UNORM, SIZE, SIZE);
			dirty = true;
		}
		if (dirty) {
			dirty = false;
			pixels.clear();
			for (int i = 0; i < SIZE * SIZE; i++) {
				float h = height[i];
				int code = 0;
				if (!Float.isNaN(h)) {
					int c = Math.round((h - baseY + 20) * 8) + 1;
					code = c < 1 || c > 255 ? 0 : c;
				}
				pixels.put((byte) code).put((byte) (flowX[i] + 128)).put((byte) (flowZ[i] + 128)).put(sky[i]);
			}
			pixels.flip();
			RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.texture, pixels, 0, 0, 0, 0, SIZE, SIZE);
		}
		return texture;
	}

	public void reset() {
		ready = false;
		level = null;
		wet = 0;
		Arrays.fill(height, Float.NaN);
	}
}
