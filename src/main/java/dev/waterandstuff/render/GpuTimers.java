package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import java.util.OptionalLong;

/** Per-pass GPU timing with timestamp queries. Results are read a few frames later so the CPU never waits for the GPU. */
public final class GpuTimers implements AutoCloseable {
	public enum Pass { FRAME, COPY, RIPPLES, OCEAN, SURFACE, BEHIND, PLANAR, SSR, COMPOSITE, RAYS, SPRAY }

	private static final int RING = 6, PASSES = Pass.values().length;
	private final GpuQueryPool pool = RenderSystem.getDevice().createTimestampQueryPool(RING * PASSES * 2);
	private final boolean[][] used = new boolean[RING][PASSES];
	private final double[] smoothed = new double[PASSES];
	private final double[] sum = new double[PASSES];
	private int samples, slot;
	private final float period = RenderSystem.getDevice().getDeviceInfo().timestampPeriod();

	public void beginFrame() {
		slot = (slot + 1) % RING;
		// This slot was written RING frames ago; collect it before reuse.
		boolean any = false;
		for (int p = 0; p < PASSES; p++) {
			double ms = 0;
			if (used[slot][p]) {
				int i = (slot * PASSES + p) * 2;
				OptionalLong a = pool.getValue(i), b = pool.getValue(i + 1);
				if (a.isPresent() && b.isPresent()) {
					ms = Math.max(0, (b.getAsLong() - a.getAsLong()) * (double) period / 1.0e6);
					any = true;
				}
			}
			smoothed[p] += (ms - smoothed[p]) * 0.05;
			sum[p] += ms;
			used[slot][p] = false;
		}
		if (any) {
			samples++;
		}
	}

	public void begin(CommandEncoder enc, Pass p) {
		enc.writeTimestamp(pool, (slot * PASSES + p.ordinal()) * 2);
	}

	public void end(CommandEncoder enc, Pass p) {
		enc.writeTimestamp(pool, (slot * PASSES + p.ordinal()) * 2 + 1);
		used[slot][p.ordinal()] = true;
	}

	/** Starts a fresh average, used by benchmarks. */
	public void resetAverage() {
		java.util.Arrays.fill(sum, 0);
		samples = 0;
	}

	public double averageMs(Pass p) {
		return samples == 0 ? 0 : sum[p.ordinal()] / samples;
	}

	public int samples() {
		return samples;
	}

	/** Smoothed milliseconds for the overlay. */
	public double ms(Pass p) {
		return smoothed[p.ordinal()];
	}

	@Override
	public void close() {
		pool.close();
	}
}
