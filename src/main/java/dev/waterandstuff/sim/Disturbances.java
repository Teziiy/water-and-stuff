package dev.waterandstuff.sim;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * Finds everything crossing the waterline: players, mobs, boats, dropped items, arrows, bobbers. Only reads positions
 * the client already has, so it works on any server and never changes gameplay.
 */
public final class Disturbances {
	public interface Listener {
		/** @param speed blocks per second at the moment of contact, @param size width in blocks */
		void impact(double x, double y, double z, float speed, float size);

		/** Something wide is ploughing along the surface. (dx, dz) is its unit direction. */
		void wake(double x, double y, double z, float dx, float dz, float speed, float width);
	}

	private static final int MAX = 96;
	private final double[] x0 = new double[MAX], z0 = new double[MAX], x1 = new double[MAX], z1 = new double[MAX];
	private final float[] radius = new float[MAX], push = new float[MAX], lift = new float[MAX];
	private int count;
	private float phase;

	/** After-shocks of splashes: the crater rebounds a few times, which is what makes several rings instead of one. */
	private static final int MAX_BOUNCE = 48;
	private final double[] bx = new double[MAX_BOUNCE], bz = new double[MAX_BOUNCE];
	private final float[] bAge = new float[MAX_BOUNCE], bPower = new float[MAX_BOUNCE], bRadius = new float[MAX_BOUNCE];
	private int bounces;

	public void tick(ClientLevel level, SurfaceMap map, Listener impacts) {
		count = 0;
		phase = 0;
		if (!map.hasWater()) {
			return;
		}
		for (Entity e : level.entitiesForRendering()) {
			if (e.isSpectator() || e.isPassenger()) {
				continue;
			}
			float surface = map.heightAt(e.getX(), e.getZ());
			if (Float.isNaN(surface)) {
				continue;
			}
			AABB box = e.getBoundingBox();
			double dx = e.getX() - e.xo, dy = e.getY() - e.yo, dz = e.getZ() - e.zo;
			if (dx * dx + dy * dy + dz * dz > 100) {
				continue; // teleport
			}
			float width = (float) Math.max(box.getXsize(), 0.2);
			float speedY = (float) dy * 20;
			boolean wasAbove = box.minY - dy > surface, isAbove = box.minY > surface;
			boolean fell = wasAbove && !isAbove && box.maxY + Math.max(-dy, 0) >= surface - 0.5;
			boolean leapt = !wasAbove && isAbove && dy > 0.15;
			if (fell && speedY < -1.2F || leapt) {
				double t = dy == 0 ? 0 : Math.clamp((box.minY - surface) / dy, 0.0, 1.0);
				impacts.impact(e.getX() - dx * t, surface, e.getZ() - dz * t, Math.abs(speedY) * (leapt ? 0.45F : 1), width);
			}
			if (isAbove || count >= MAX) {
				continue;
			}
			float depth = (float) (surface - box.maxY);
			float reach = depth <= 0 ? 1 : (float) Math.exp(-depth * 3);
			float speed = (float) Math.sqrt(dx * dx + dz * dz) * 20;
			if (reach < 0.05F || speed < 0.15F && Math.abs(speedY) < 0.25F) {
				continue;
			}
			x0[count] = e.xo;
			z0[count] = e.zo;
			x1[count] = e.getX();
			z1[count] = e.getZ();
			radius[count] = Math.clamp(width * 0.42F, 0.16F, 1.3F);
			float bulk = Math.clamp(width, 0.25F, 1.6F);
			push[count] = Math.min(speed * 0.75F * (float) Math.sqrt(bulk), 6.5F) * reach;
			lift[count] = Math.clamp(-speedY * 0.55F * bulk, -3.0F, 3.0F) * reach;
			count++;
			if (speed > 2.8F && width > 0.5F && depth < 0) {
				float len = speed / 20;
				impacts.wake(e.getX(), surface, e.getZ(), (float) dx / len, (float) dz / len, speed, width);
			}
		}
	}

	public void bounce(double x, double z, float power, float size) {
		int i = bounces < MAX_BOUNCE ? bounces++ : (int) (Math.random() * MAX_BOUNCE);
		bx[i] = x;
		bz[i] = z;
		bAge[i] = 0;
		bPower[i] = power;
		bRadius[i] = size;
	}

	/** Runs once per simulation step, moving each source smoothly between its last two tick positions. */
	void emit(RippleSim sim, float dt) {
		phase = Math.min(phase + dt * 20, 1);
		for (int i = 0; i < count; i++) {
			double x = x0[i] + (x1[i] - x0[i]) * phase, z = z0[i] + (z1[i] - z0[i]) * phase;
			float dx = (float) (x1[i] - x0[i]), dz = (float) (z1[i] - z0[i]);
			float len = (float) Math.sqrt(dx * dx + dz * dz);
			float k = len > 1e-4F ? push[i] * dt / len : 0;
			sim.splat(x, z, radius[i], -lift[i] * dt, 0, dx * k, dz * k);
		}
		for (int i = 0; i < bounces; i++) {
			float age = bAge[i];
			// A damped swing: down, up, down, each weaker than the last.
			float force = (float) (-Math.cos(age * 13.5) * Math.exp(-age * 2.6)) * bPower[i];
			sim.splat(bx[i], bz[i], bRadius[i], force * dt, 0, 0, 0);
			bAge[i] += dt;
			if (bAge[i] > 1.7F) {
				bounces--;
				bx[i] = bx[bounces];
				bz[i] = bz[bounces];
				bAge[i] = bAge[bounces];
				bPower[i] = bPower[bounces];
				bRadius[i] = bRadius[bounces];
				i--;
			}
		}
	}

	public int active() {
		return count + bounces;
	}

	public void clear() {
		count = 0;
		bounces = 0;
	}
}
