package dev.waterandstuff.sim;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Where the camera is under water: how high the surface is above it and how much of the sky that surface sees. The game's
 * own light level cannot tell the deep sea from a flooded cave, because both are 0; this can.
 */
public final class Dive {
	private static final int REACH = 96;
	private static final int[][] AROUND = {{0, 0}, {5, 0}, {-5, 0}, {0, 5}, {0, -5}};
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private double wantedSurface, surface;
	private float wantedOpen, open;
	private boolean known, fresh = true;

	/** Looks straight up from the eye and from a few spots around it. 20 times a second. */
	public void tick(ClientLevel level, Vec3 eye, boolean wet) {
		known = false;
		if (!wet) {
			fresh = true;
			return;
		}
		int x = (int) Math.floor(eye.x), y = (int) Math.floor(eye.y), z = (int) Math.floor(eye.z), n = 0;
		float sum = 0;
		double own = eye.y + 0.3, lit = Double.NaN;
		for (int[] a : AROUND) {
			pos.set(x + a[0], y, z + a[1]);
			FluidState fluid = level.getFluidState(pos);
			if (!fluid.is(FluidTags.WATER)) {
				continue; // a wall, or the air beside a tank
			}
			double top = y;
			for (int up = 0; up < REACH && fluid.is(FluidTags.WATER); up++) {
				top = pos.getY() + fluid.getOwnHeight();
				fluid = level.getFluidState(pos.move(0, 1, 0));
			}
			float sky = level.getBrightness(LightLayer.SKY, pos) / 15.0F;
			if (n++ == 0) {
				own = top;
			}
			if (sky > 0.3F && Double.isNaN(lit)) {
				lit = top;
			}
			sum += sky;
		}
		wantedOpen = n == 0 ? 0 : sum / n;
		wantedSurface = Math.max(Double.isNaN(lit) ? own : lit, eye.y + 0.05);
		known = true;
	}

	/** Eases towards what the last tick found, so swimming under a ledge dims the light softly. */
	public void advance(float seconds) {
		if (!known) {
			return;
		}
		float k = fresh ? 1 : 1 - (float) Math.exp(-seconds * 3);
		fresh = false;
		open += (wantedOpen - open) * k;
		surface += (wantedSurface - surface) * k;
	}

	/** Height of the surface above the camera. */
	public float above(double eyeY) {
		return known ? (float) Math.max(surface - eyeY, 0.05) : 1;
	}

	/** 0 in a flooded cave, 1 under open sky. */
	public float open() {
		return known ? open : 1;
	}
}
