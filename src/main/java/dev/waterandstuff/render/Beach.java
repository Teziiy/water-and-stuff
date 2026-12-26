package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.api.WaterSurfaces;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * Moving water that another mod adds along the shore. Its heights go into a small map that lifts our own surface, its
 * foam into another, and only the thin film that runs up the land needs triangles of its own.
 */
public final class Beach implements WaterSurfaces.Shore {
	static final int FILM_BYTES = 28;
	private static final int MOST_FILM = 1 << 17;
	private ByteBuffer map = buffer(64), film = buffer(FILM_BYTES * 6144);
	private int corners, blocks, vertices;
	private long stamp;
	private boolean lifted, painted, mapDirty, inkDirty;
	private double originX, originZ;
	private Vec3 cam = Vec3.ZERO;
	private int baseY;
	private float seaLevel;
	private ByteBuffer ink;
	private Tex mapTex, inkTex;
	private GpuBufferSlice filmSlice;
	/** Highest lift this frame, in blocks. */
	private float highest;
	private float last;

	private static ByteBuffer buffer(int size) {
		return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
	}

	/** Asks the guest for this frame's water. Returns whether it has any film to draw. */
	boolean collect(Vec3 cam) {
		this.cam = cam;
		lifted = false;
		mapDirty = false;
		vertices = 0;
		highest = 0;
		film.clear();
		WaterSurfaces.Guest guest = WaterSurfaces.guest();
		if (guest != null) {
			try {
				guest.describe(this);
			} catch (RuntimeException | LinkageError e) {
				WaterAndStuff.LOG.error("Another mod's water failed; leaving it out from now on", e);
				WaterSurfaces.register(null);
				lifted = false;
				vertices = 0;
			}
		}
		if (!lifted) {
			vertices = 0;
		}
		last = highest;
		return vertices > 0;
	}

	/** Whether a wave is higher than the camera right now, over water. */
	boolean overhead() {
		double x = (cam.x - originX) * 2, z = (cam.z - originZ) * 2;
		int i = (int) Math.floor(x), k = (int) Math.floor(z);
		if (!lifted || i < 0 || k < 0 || i >= corners - 1 || k >= corners - 1) {
			return false;
		}
		double lift = 0, still = 0;
		for (int c = 0; c < 4; c++) {
			int at = (i + (c & 1) + (k + (c >> 1)) * corners) * 8;
			double w = ((c & 1) == 1 ? x - i : 1 - x + i) * (c > 1 ? z - k : 1 - z + k);
			lift += Float.float16ToFloat(map.getShort(at)) * w;
			still = Math.max(still, Math.abs(Float.float16ToFloat(map.getShort(at + 4)) + baseY - cam.y));
			if (Float.float16ToFloat(map.getShort(at + 4)) < -20) {
				return false;
			}
		}
		double rest = Float.float16ToFloat(map.getShort((i + k * corners) * 8 + 4)) + baseY;
		return still < 2 && cam.y > rest - 0.3 && cam.y < rest + lift - 0.01;
	}

	/** How much higher than still water the surface may be, for culling. One frame old, which is fine for something this slow. */
	float rise() {
		return last;
	}

	@Override
	public void sea(int originX, int originZ, int corners, float[] top, float[] rest, float[] shore) {
		int m = corners;
		if (map.capacity() < m * m * 8) {
			map = buffer(m * m * 8);
		}
		this.corners = m;
		this.originX = originX;
		this.originZ = originZ;
		baseY = (int) Math.floor(cam.y);
		map.clear();
		short far = Float.floatToFloat16(-30);
		for (int i = 0; i < m * m; i++) {
			float still = rest[i], h = top[i];
			if (Float.isNaN(still) && Float.isNaN(h)) {
				map.putLong(i * 8, (long) (far & 0xFFFF) << 32);
				continue;
			}
			if (Float.isNaN(h)) {
				// Inside a wall: carry on at the height next to it, or the water would seem to slope down into the wall.
				float sum = 0;
				int n = 0;
				for (int k = 0; k < 4; k++) {
					int j = i + (k == 0 ? 1 : k == 1 ? -1 : k == 2 ? m : -m);
					if (j >= 0 && j < m * m && !Float.isNaN(top[j])) {
						sum += top[j];
						n++;
					}
				}
				h = n > 0 ? sum / n : still;
			}
			float lift = Float.isNaN(still) || Float.isNaN(h) ? 0 : h - still;
			highest = Math.max(highest, lift);
			float calm = Math.clamp(1.6F - Math.abs(shore[i]) * 0.4F, 0, 1);
			map.putLong(i * 8, Float.floatToFloat16(lift) & 0xFFFFL | (Float.floatToFloat16(calm) & 0xFFFFL) << 16
				| (Float.isNaN(still) ? far & 0xFFFFL : Float.floatToFloat16(still - baseY) & 0xFFFFL) << 32);
		}
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i < m * m; i++) {
			double dx = originX + i % m * 0.5 - cam.x, dz = originZ + i / m * 0.5 - cam.z, d = dx * dx + dz * dz;
			if (d < nearest && !Float.isNaN(rest[i])) {
				nearest = d;
				seaLevel = rest[i];
			}
		}
		lifted = mapDirty = true;
	}

	@Override
	public void pixels(int blocks, ByteBuffer pixels, long stamp) {
		if (stamp != this.stamp || blocks != this.blocks || !painted) {
			this.stamp = stamp;
			this.blocks = blocks;
			ink = pixels;
			painted = inkDirty = true;
		}
	}

	@Override
	public void film(float x, float y, float z, float normalX, float normalZ, int tint, int light, boolean whole) {
		if (vertices >= MOST_FILM) {
			return;
		}
		if (film.remaining() < FILM_BYTES) {
			ByteBuffer more = buffer(film.capacity() * 2);
			more.put(film.flip());
			film = more;
		}
		vertices++;
		film.putFloat(x).putFloat(y).putFloat(z).putFloat(normalX).putFloat(normalZ);
		film.put((byte) (tint >> 16)).put((byte) (tint >> 8)).put((byte) tint).put((byte) (whole ? 255 : 0));
		film.put((byte) Math.min(255, (light & 0xFFFF) * 255 / 240)).put((byte) Math.min(255, (light >>> 16) * 255 / 240)).put((byte) 0).put((byte) 0);
	}

	/** Copies this frame's water to the GPU; must run before the surface pass opens. */
	void upload(CommandEncoder enc, Vector4f where, Vector4f extra) {
		filmSlice = null;
		where.set(0);
		if (!lifted) {
			return;
		}
		if (mapTex == null || mapTex.width != corners) {
			if (mapTex != null) {
				mapTex.close();
			}
			mapTex = new Tex("beach heights", GpuFormat.RGBA16_FLOAT, corners, corners);
		}
		if (mapDirty) {
			enc.writeToTexture(mapTex.texture, map.clear().limit(corners * corners * 8), 0, 0, 0, 0, corners, corners);
		}
		if (painted && inkDirty) {
			int size = blocks * 16;
			if (inkTex == null || inkTex.width != size) {
				if (inkTex != null) {
					inkTex.close();
				}
				inkTex = new Tex("beach foam", GpuFormat.R8_UNORM, size, size);
			}
			enc.writeToTexture(inkTex.texture, ink.clear().limit(size * size), 0, 0, 0, 0, size, size);
			inkDirty = false;
			ink = null;
		}
		where.set((float) (originX - cam.x), (float) (originZ - cam.z), (corners - 1) / 2, inkTex != null ? 1 : 0);
		extra.set((float) (baseY - cam.y), (float) (seaLevel - cam.y), 0, 0);
		if (vertices > 0 && inkTex != null) {
			filmSlice = enc.transientMemory().uploadGpu(film.flip(), 16, GpuBuffer.USAGE_VERTEX);
		}
	}

	Tex heights() {
		return lifted ? mapTex : null;
	}

	Tex foam() {
		return lifted ? inkTex : null;
	}

	/** Draws the film into the same buffers as the rest of the water. */
	void draw(RenderPass pass) {
		if (filmSlice != null) {
			Pipelines.bind(pass, Pipelines.FILM);
			pass.setVertexBuffer(0, filmSlice);
			pass.draw(vertices, 1, 0, 0);
		}
	}
}
