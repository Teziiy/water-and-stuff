package dev.waterandstuff.sim;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.waterandstuff.render.Pipelines;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;
import org.joml.Vector4f;

/**
 * The open sea, worked out once per frame for a 256-block square that repeats without a seam: height, slope and foam.
 * Every water pixel then just looks it up, which is far cheaper than adding up all the waves again for each of them.
 *
 * <p>Foam remembers: each frame starts from last frame's foam, a little more spread out and faded, and adds new foam where
 * waves peak. A crest therefore moves on and leaves its foam trailing behind. Smaller copies serve the distance.
 *
 * <p>The pattern of sunlight that falls through the surface ({@link #shafts}) is made the same way.
 */
public final class OceanMap implements AutoCloseable {
	private static final int USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
	private final ByteBuffer step = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
	private final int size, levels;
	private final float blocks;
	private final RenderPipeline pipeline;
	private Map front, back;

	public OceanMap() {
		this(512, 6, 256, Pipelines.OCEAN);
	}

	private OceanMap(int size, int levels, float blocks, RenderPipeline pipeline) {
		this.size = size;
		this.levels = levels;
		this.blocks = blocks;
		this.pipeline = pipeline;
	}

	/** How much light each spot of the surface lets through, for a 64-block square. */
	public static OceanMap shafts() {
		return new OceanMap(256, 4, 64, Pipelines.SHAFTS);
	}

	private final class Map {
		final GpuTexture texture = RenderSystem.getDevice().createTexture("Water & Stuff ocean", USAGE, Pipelines.HDR, size, size, 1, levels);
		final GpuTextureView all = RenderSystem.getDevice().createTextureView(texture);
		final GpuTextureView[] level = new GpuTextureView[levels];

		Map() {
			for (int i = 0; i < levels; i++) {
				level[i] = RenderSystem.getDevice().createTextureView(texture, i, 1);
			}
		}

		void close() {
			for (GpuTextureView v : level) {
				v.close();
			}
			all.close();
			texture.close();
		}
	}

	public GpuTextureView view() {
		return front == null ? null : front.all;
	}

	public void run(CommandEncoder enc, Consumer<RenderPass> common) {
		if (front == null) {
			front = new Map();
			back = new Map();
			enc.clearColorTexture(front.texture, new Vector4f(0, 0, 0, 0));
			enc.clearColorTexture(back.texture, new Vector4f(0, 0, 0, 0));
		}
		int align = RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment();
		for (int i = 0; i < levels; i++) {
			step.clear();
			Std140Builder.intoBuffer(step).putVec4(i, blocks / (size >> i), 1.0F / size, 0);
			step.flip();
			GpuBufferSlice ubo = enc.transientMemory().uploadGpu(step, align, GpuBuffer.USAGE_UNIFORM);
			try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff ocean", Pipelines.HDR_ONLY, back.level[i])) {
				common.accept(pass);
				pass.setUniform("OceanStep", ubo);
				pass.setUniform("OceanOld", front.all, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true));
				Pipelines.bind(pass, pipeline);
				pass.draw(3, 1, 0, 0);
			}
		}
		Map t = front;
		front = back;
		back = t;
	}

	@Override
	public void close() {
		if (front != null) {
			front.close();
			back.close();
			front = back = null;
		}
	}
}
