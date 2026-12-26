package dev.waterandstuff.mesh;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.waterandstuff.WaterAndStuff;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.jspecify.annotations.Nullable;

/**
 * Holds the uploaded water mesh of every section. Chunk worker threads publish results into a queue; the render thread
 * drains it once per frame, so GPU objects are only ever touched from one thread.
 */
public final class WaterMeshStore {
	/** @param mesh null means "this section no longer has water" */
	private record Update(long node, @Nullable WaterMeshData mesh, boolean water, boolean ours) {
	}

	public static final class SectionWater implements AutoCloseable {
		public final GpuBuffer buffer;
		public final int faceCount, sideCount;
		public final float @Nullable [] fallBases;
		public final int[] min, max;
		/** True when part of it is open ocean, with tall waves. */
		public final boolean sea;
		/** Top of the section relative to the camera, refreshed each frame. */
		public float top;

		SectionWater(WaterMeshData data) {
			this.buffer = RenderSystem.getDevice().createBuffer(() -> "Water & Stuff section", GpuBuffer.USAGE_VERTEX, data.faces());
			this.faceCount = data.faceCount();
			this.sideCount = data.sideCount();
			this.fallBases = data.fallBases();
			// Tight box around the water itself: each face record starts with its block position.
			java.nio.ByteBuffer f = data.faces().duplicate().order(java.nio.ByteOrder.nativeOrder());
			int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
			boolean open = false;
			for (int i = 0; i < faceCount; i++) {
				for (int k = 0; k < 3; k++) {
					int v = f.getInt(f.position() + i * WaterMesher.STRIDE + k * 4);
					lo[k] = Math.min(lo[k], v);
					hi[k] = Math.max(hi[k], v + 1);
				}
				// The last four bytes say how open the water is at each corner.
				int end = f.position() + (i + 1) * WaterMesher.STRIDE;
				for (int k = 1; k <= 4; k++) {
					open |= (f.get(end - k) & 255) > 155;
				}
			}
			this.sea = open;
			this.min = lo;
			this.max = hi;
		}

		@Override
		public void close() {
			buffer.close();
		}
	}

	private final ConcurrentLinkedQueue<Update> updates = new ConcurrentLinkedQueue<>();
	private final Long2ObjectOpenHashMap<SectionWater> sections = new Long2ObjectOpenHashMap<>();
	/** Sections known to contain water, tracked even while vanilla water is active so switching only rebuilds those. */
	private final Set<Long> waterSections = ConcurrentHashMap.newKeySet();
	/** Sections of open sea that a shader pack draws. */
	private final Set<Long> packedSea = ConcurrentHashMap.newKeySet();

	/** @param ours whether the water was collected for us; if that no longer fits, the section is built once more */
	public void publish(long node, @Nullable WaterMeshData mesh, boolean hasWater, boolean ours) {
		publish(node, mesh, hasWater, ours, false);
	}

	/** @param sea whether a shader pack draws open sea here, which needs our waves */
	public void publish(long node, @Nullable WaterMeshData mesh, boolean hasWater, boolean ours, boolean sea) {
		if (sea) {
			packedSea.add(node);
		} else {
			packedSea.remove(node);
		}
		if (hasWater) {
			waterSections.add(node);
		} else {
			waterSections.remove(node);
		}
		updates.add(new Update(node, mesh, hasWater, ours));
	}

	public void unload(long node) {
		waterSections.remove(node);
		packedSea.remove(node);
		updates.add(new Update(node, null, false, false));
	}

	public void drain() {
		Update update;
		while ((update = updates.poll()) != null) {
			SectionWater old = update.mesh == null ? sections.remove(update.node) : sections.put(update.node, new SectionWater(update.mesh));
			if (old != null) {
				old.close();
			}
			if (update.water && update.ours != WaterAndStuff.active()) {
				WaterAndStuff.rebuild(update.node);
			}
		}
	}

	public it.unimi.dsi.fastutil.objects.ObjectIterable<it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry<SectionWater>> all() {
		return sections.long2ObjectEntrySet();
	}

	public @Nullable SectionWater get(long node) {
		return sections.get(node);
	}

	public Set<Long> waterSections() {
		return waterSections;
	}

	public boolean anyPackedSea() {
		return !packedSea.isEmpty();
	}

	public int size() {
		return sections.size();
	}

	public void clear() {
		updates.clear();
		waterSections.clear();
		packedSea.clear();
		sections.values().forEach(SectionWater::close);
		sections.clear();
	}
}
