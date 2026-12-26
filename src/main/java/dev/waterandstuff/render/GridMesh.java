package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Index buffer holding the shared grids: 1x1, 2x2, 4x4 and 8x8 quads. There is no vertex buffer; the vertex shader works
 * out its grid position from the vertex number (level * 1024 + row * 16 + column).
 */
final class GridMesh implements AutoCloseable {
	static final int LEVELS = 4;
	final GpuBuffer indices;
	final int[] first = new int[LEVELS];
	final int[] count = new int[LEVELS];

	GridMesh() {
		int total = 0;
		for (int l = 0; l < LEVELS; l++) {
			first[l] = total;
			count[l] = (1 << l) * (1 << l) * 6;
			total += count[l];
		}
		ByteBuffer data = ByteBuffer.allocateDirect(total * 2).order(ByteOrder.nativeOrder());
		for (int l = 0; l < LEVELS; l++) {
			int n = 1 << l;
			for (int j = 0; j < n; j++) {
				for (int i = 0; i < n; i++) {
					int a = j * 16 + i, b = a + 1, c = a + 16, d = c + 1;
					for (int v : new int[] {a, c, d, d, b, a}) {
						data.putShort((short) v);
					}
				}
			}
		}
		data.flip();
		indices = RenderSystem.getDevice().createBuffer(() -> "Water & Stuff grids", GpuBuffer.USAGE_INDEX, data);
	}

	@Override
	public void close() {
		indices.close();
	}
}
