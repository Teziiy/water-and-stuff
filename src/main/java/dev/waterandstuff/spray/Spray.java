package dev.waterandstuff.spray;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.Config;
import dev.waterandstuff.mesh.WaterMeshStore.SectionWater;
import dev.waterandstuff.render.Pipelines;
import dev.waterandstuff.sim.RippleSim;
import dev.waterandstuff.sim.SurfaceMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.SplittableRandom;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Splashes. An impact first throws up a crown: one connected sheet of water, drawn by the GPU from a handful of numbers.
 * As it stretches it tears from the rim down, and the torn parts carry on as droplets. Each droplet that falls back on
 * water pokes the ripple simulation. Everything lives in fixed-size arrays, so nothing is allocated while playing.
 */
public final class Spray {
	private static final int MAX = 3000, MAX_CROWNS = 24, DROP_BYTES = 36, CROWN_BYTES = 48;
	/** Must match crown.vsh. */
	private static final float GRAVITY = 13.0F;
	public static final int CROWN_VERTICES = 96 * 9 * 6;

	private final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
	private final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX], size = new float[MAX], age = new float[MAX], life = new float[MAX];
	private final byte[] sky = new byte[MAX], block = new byte[MAX];
	private int count;

	private final double[] cx = new double[MAX_CROWNS], cy = new double[MAX_CROWNS], cz = new double[MAX_CROWNS];
	private final float[] cAge = new float[MAX_CROWNS], cUp = new float[MAX_CROWNS], cSize = new float[MAX_CROWNS], cSeed = new float[MAX_CROWNS], cLife = new float[MAX_CROWNS], cDue = new float[MAX_CROWNS], cTotal = new float[MAX_CROWNS];
	private final byte[] cSky = new byte[MAX_CROWNS], cBlock = new byte[MAX_CROWNS];
	private final boolean[] cSheet = new boolean[MAX_CROWNS];
	private int crowns;

	private final SplittableRandom random = new SplittableRandom(12345);
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private final ByteBuffer dropData = ByteBuffer.allocateDirect(MAX * DROP_BYTES).order(ByteOrder.nativeOrder());
	private final ByteBuffer crownData = ByteBuffer.allocateDirect(MAX_CROWNS * CROWN_BYTES).order(ByteOrder.nativeOrder());

	private float rnd() {
		return (float) random.nextDouble();
	}

	private float rnd(float a, float b) {
		return a + (b - a) * rnd();
	}

	public int droplets() {
		return count;
	}

	public void clear() {
		count = crowns = 0;
	}

	// ---- sources ---------------------------------------------------------------------------------------------------

	public void impact(ClientLevel level, double px, double py, double pz, float speed, float width) {
		Config c = WaterAndStuff.config();
		if (!c.spray || crowns == MAX_CROWNS) {
			return;
		}
		int i = crowns++;
		cx[i] = px;
		cy[i] = py;
		cz[i] = pz;
		cAge[i] = 0;
		cUp[i] = Math.clamp(1.0F + speed * 0.38F, 1.3F, 6.0F) * (0.55F + 0.45F * Math.min(width, 1.8F));
		cSize[i] = Math.clamp(width, 0.2F, 3.0F);
		cSeed[i] = rnd() * 100;
		cLife[i] = Math.clamp(2 * cUp[i] / GRAVITY * 0.85F, 0.22F, 0.8F);
		cTotal[i] = Math.clamp(speed * width * 14, 5, 260) * c.sprayAmount;
		cDue[i] = 0;
		cSheet[i] = c.spraySheets() && speed * width > 1.5F;
		pos.set(px, py + 0.5, pz);
		cSky[i] = (byte) (level.getBrightness(LightLayer.SKY, pos) * 17);
		cBlock[i] = (byte) (level.getBrightness(LightLayer.BLOCK, pos) * 17);
	}

	/** A few drops thrown up by something moving fast through the surface. */
	public void wake(ClientLevel level, double px, double py, double pz, float dx, float dz, float speed, float width) {
		Config c = WaterAndStuff.config();
		if (!c.spray) {
			return;
		}
		pos.set(px, py + 0.5, pz);
		byte s = (byte) (level.getBrightness(LightLayer.SKY, pos) * 17), b = (byte) (level.getBrightness(LightLayer.BLOCK, pos) * 17);
		float n = Math.min((speed - 2.5F) * width * 0.9F, 9) * c.sprayAmount;
		for (int i = 0; i < n || rnd() < n - i; i++) {
			float side = rnd() < 0.5F ? -1 : 1;
			float out = rnd(0.5F, 1.6F) * side;
			drop(px + dx * width * 0.45F - dz * side * width * 0.35F, py + 0.05, pz + dz * width * 0.45F + dx * side * width * 0.35F,
				dx * speed * 0.45F - dz * out, rnd(0.8F, 1.0F + speed * 0.22F), dz * speed * 0.45F + dx * out, rnd(0.018F, 0.042F), s, b);
		}
	}

	/** Ripples where falling water lands. */
	public void falls(ClientLevel level, SurfaceMap map, RippleSim ripples, ObjectArrayList<SectionWater> visible, Vec3 cam) {
		Config c = WaterAndStuff.config();
		int budget = 48;
		for (int i = 0; i < visible.size() && budget > 0; i++) {
			float[] bases = visible.get(i).fallBases;
			if (bases == null) {
				continue;
			}
			for (int k = 0; k < bases.length && budget > 0; k += 3) {
				double bx = bases[k], by = bases[k + 1], bz = bases[k + 2];
				double d2 = cam.distanceToSqr(bx, by, bz);
				if (d2 > 44 * 44) {
					continue;
				}
				budget--;
				if (c.ripples && !Float.isNaN(map.heightAt(bx, bz))) {
					ripples.splat(bx + rnd(-0.6F, 0.6F), bz + rnd(-0.6F, 0.6F), rnd(0.16F, 0.28F), rnd(-0.45F, 0.2F), 0, 0, 0);
				}
			}
		}
	}

	private int slot() {
		return count < Math.min(MAX, WaterAndStuff.config().maxDroplets) ? count++ : -1;
	}

	/** A droplet thrown up by another mod's waves. */
	public void guest(double px, double py, double pz, float dx, float dy, float dz) {
		ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		if (level != null && WaterAndStuff.config().spray && random.nextFloat() < WaterAndStuff.config().sprayAmount) {
			pos.set(px, py, pz);
			drop(px, py, pz, dx, dy, dz, rnd(0.018F, 0.045F), (byte) (level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos) * 17), (byte) (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos) * 17));
		}
	}

	private void drop(double px, double py, double pz, float dx, float dy, float dz, float radius, byte s, byte b) {
		int i = slot();
		if (i < 0) {
			return;
		}
		x[i] = px;
		y[i] = py;
		z[i] = pz;
		vx[i] = dx;
		vy[i] = dy;
		vz[i] = dz;
		size[i] = radius;
		age[i] = 0;
		life[i] = 3;
		sky[i] = s;
		block[i] = b;
	}

	// ---- motion ----------------------------------------------------------------------------------------------------

	/** Same ragged rim the shader draws, so droplets really do leave from the edge of the sheet. */
	private static float rim(float angle, float seed) {
		return 0.80F + 0.13F * (float) Math.sin(angle * 5 + seed) + 0.10F * (float) Math.sin(angle * 11 + seed * 2.3F) + 0.07F * (float) Math.sin(angle * 19 + seed * 4.1F);
	}

	public void advance(ClientLevel level, SurfaceMap map, RippleSim ripples, float dt) {
		if (dt <= 0) {
			return;
		}
		for (int i = 0; i < crowns; i++) {
			cAge[i] += dt;
			float t = cAge[i], u = t / cLife[i];
			if (u > 1) {
				crowns--;
				cx[i] = cx[crowns]; cy[i] = cy[crowns]; cz[i] = cz[crowns];
				cAge[i] = cAge[crowns]; cUp[i] = cUp[crowns]; cSize[i] = cSize[crowns]; cSeed[i] = cSeed[crowns]; cLife[i] = cLife[crowns];
				cDue[i] = cDue[crowns]; cTotal[i] = cTotal[crowns]; cSky[i] = cSky[crowns]; cBlock[i] = cBlock[crowns]; cSheet[i] = cSheet[crowns];
				i--;
				continue;
			}
			// Droplets come off mostly while the sheet is tearing.
			if (u < 0.8F) {
				cDue[i] += cTotal[i] * dt / (cLife[i] * 0.8F) * (u < 0.12F ? 1.6F : 0.9F);
			}
			while (cDue[i] >= 1) {
				cDue[i]--;
				float a = rnd(0, 6.2832F), rag = rim(a, cSeed[i]) * rnd(0.72F, 1.12F);
				float out = cUp[i] * 0.40F * rnd(0.8F, 1.5F), r = cSize[i] * 0.42F + cUp[i] * 0.40F * t;
				float h = Math.max(0.02F, cUp[i] * rag * t - 0.5F * GRAVITY * t * t);
				float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
				drop(cx[i] + ca * r, cy[i] + h, cz[i] + sa * r, ca * out, cUp[i] * rag - GRAVITY * t * 0.7F + rnd(0, 0.8F), sa * out, rnd(0.014F, 0.036F) * (0.7F + 0.3F * Math.min(cSize[i], 2)), cSky[i], cBlock[i]);
			}
		}
		float drag = (float) Math.exp(-0.5F * dt);
		for (int i = 0; i < count; i++) {
			age[i] += dt;
			boolean gone = age[i] > life[i];
			double oldY = y[i];
			vy[i] -= GRAVITY * dt;
			vx[i] *= drag;
			vz[i] *= drag;
			x[i] += vx[i] * dt;
			y[i] += vy[i] * dt;
			z[i] += vz[i] * dt;
			if (!gone && vy[i] < 0) {
				float surface = map.heightAt(x[i], z[i]);
				if (!Float.isNaN(surface) && y[i] <= surface && oldY > surface - 0.3) {
					if (size[i] > 0.017F && WaterAndStuff.config().ripples) {
						ripples.splat(x[i], z[i], 0.14F, vy[i] * size[i] * 7.0F, 0, 0, 0);
					}
					gone = true;
				} else if (Math.floor(oldY) != Math.floor(y[i]) || age[i] < dt * 1.5F) {
					BlockState state = level.getBlockState(pos.set(x[i], y[i], z[i]));
					gone = state.isSolidRender() || !state.getFluidState().isEmpty() && Float.isNaN(surface);
				}
			}
			if (gone) {
				count--;
				x[i] = x[count]; y[i] = y[count]; z[i] = z[count];
				vx[i] = vx[count]; vy[i] = vy[count]; vz[i] = vz[count];
				size[i] = size[count]; age[i] = age[count]; life[i] = life[count]; sky[i] = sky[count]; block[i] = block[count];
				i--;
			}
		}
	}

	// ---- drawing ---------------------------------------------------------------------------------------------------

	public boolean isEmpty() {
		return count == 0 && crowns == 0;
	}

	private GpuBufferSlice dropSlice, crownSlice;
	private int sheets;

	private void write(int i, Vec3 cam) {
		dropData.putFloat((float) (x[i] - cam.x)).putFloat((float) (y[i] - cam.y)).putFloat((float) (z[i] - cam.z)).putFloat(size[i]);
		dropData.putFloat(vx[i]).putFloat(vy[i]).putFloat(vz[i]).putFloat(age[i]);
		dropData.put(block[i]).put(sky[i]).put((byte) -1).put((byte) 0);
	}

	/** Copies the live particles to the GPU; must run before the render pass opens. */
	public void upload(CommandEncoder enc, Vec3 cam) {
		dropData.clear();
		for (int i = 0; i < count; i++) {
			write(i, cam);
		}
		dropData.flip();
		dropSlice = count > 0 ? enc.transientMemory().uploadGpu(dropData, 16, GpuBuffer.USAGE_VERTEX) : null;
		crownData.clear();
		sheets = 0;
		for (int i = 0; i < crowns; i++) {
			if (!cSheet[i]) {
				continue;
			}
			sheets++;
			crownData.putFloat((float) (cx[i] - cam.x)).putFloat((float) (cy[i] - cam.y)).putFloat((float) (cz[i] - cam.z)).putFloat(cAge[i]);
			crownData.putFloat(cUp[i]).putFloat(cSize[i]).putFloat(cSeed[i]).putFloat(cLife[i]);
			crownData.putFloat((cBlock[i] & 255) / 255.0F).putFloat((cSky[i] & 255) / 255.0F).putFloat(0).putFloat(0);
		}
		crownData.flip();
		crownSlice = sheets > 0 ? enc.transientMemory().uploadGpu(crownData, 16, GpuBuffer.USAGE_VERTEX) : null;
	}

	public void draw(RenderPass pass) {
		if (crownSlice != null) {
			Pipelines.bind(pass, Pipelines.CROWN);
			pass.setVertexBuffer(0, crownSlice);
			pass.draw(CROWN_VERTICES, sheets, 0, 0);
		}
		if (count > 0) {
			Pipelines.bind(pass, Pipelines.DROPLET);
			pass.setVertexBuffer(0, dropSlice);
			pass.draw(6, count, 0, 0);
		}
	}
}
