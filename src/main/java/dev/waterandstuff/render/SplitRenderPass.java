package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;

/**
 * A render pass that can be paused. With order-independent transparency off, vanilla draws solid and see-through things
 * in one single pass, and a GPU may not read a picture while drawing into it. This wrapper closes the real pass, lets
 * the water code copy the picture and draw, then reopens the pass (keeping its contents) and restores its bindings.
 */
public final class SplitRenderPass implements RenderPass {
	private final Supplier<String> label;
	private final RenderPassLayout layout;
	private final GpuTextureView color, depth;
	private final Map<String, Consumer<RenderPass>> bindings = new LinkedHashMap<>();
	private RenderPass inner;

	public SplitRenderPass(RenderPass inner, Supplier<String> label, RenderPassLayout layout, GpuTextureView color, GpuTextureView depth) {
		this.inner = inner;
		this.label = label;
		this.layout = layout;
		this.color = color;
		this.depth = depth;
	}

	public void interrupt(Runnable between) {
		inner.close();
		try {
			between.run();
		} finally {
			inner = RenderSystem.getDevice().createCommandEncoder().createRenderPass(label, layout, color, depth);
			bindings.values().forEach(b -> b.accept(inner));
		}
	}

	private void bind(String name, Consumer<RenderPass> binding) {
		bindings.put(name, binding);
		binding.accept(inner);
	}

	@Override public void setUniform(String name, @Nullable GpuTextureView view) { bind(name, p -> p.setUniform(name, view)); }
	@Override public void setUniform(String name, @Nullable GpuTextureView view, @Nullable GpuSampler sampler) { bind(name, p -> p.setUniform(name, view, sampler)); }
	@Override public void setUniform(String name, GpuBuffer value) { bind(name, p -> p.setUniform(name, value)); }
	@Override public void setUniform(String name, GpuBufferSlice value) { bind(name, p -> p.setUniform(name, value)); }

	@Override public RenderPassLayout layout() { return inner.layout(); }
	@Override public RenderPassLayout.Subpass activeSubpass() { return inner.activeSubpass(); }
	@Override public void nextSubpass() { inner.nextSubpass(); }
	@Override public void pushDebugGroup(Supplier<String> name) { inner.pushDebugGroup(name); }
	@Override public void popDebugGroup() { inner.popDebugGroup(); }
	@Override public void writeTimestamp(GpuQueryPool pool, int index) { inner.writeTimestamp(pool, index); }
	@Override public void setPipeline(CompiledRenderPipeline pipeline) { inner.setPipeline(pipeline); }
	@Override public void pushConstants(ByteBuffer value) { inner.pushConstants(value); }
	@Override public void setViewport(int x, int y, int w, int h) { inner.setViewport(x, y, w, h); }
	@Override public void enableScissor(int x, int y, int w, int h) { inner.enableScissor(x, y, w, h); }
	@Override public void disableScissor() { inner.disableScissor(); }
	@Override public void setVertexBuffer(int slot, @Nullable GpuBufferSlice buffer) { inner.setVertexBuffer(slot, buffer); }
	@Override public void setIndexBuffer(GpuBuffer buffer, IndexType type) { inner.setIndexBuffer(buffer, type); }
	@Override public void drawIndexed(int count, int instances, int first, int offset, int firstInstance) { inner.drawIndexed(count, instances, first, offset, firstInstance); }
	@Override public void multiDrawIndexed(IntBuffer params, int instances, int firstInstance, int draws) { inner.multiDrawIndexed(params, instances, firstInstance, draws); }
	@Override public void multiDrawIndexed(PointerBuffer first, IntBuffer counts, IntBuffer offsets, int draws) { inner.multiDrawIndexed(first, counts, offsets, draws); }
	@Override public void drawIndexedIndirect(GpuBufferSlice commands, int draws) { inner.drawIndexedIndirect(commands, draws); }
	@Override public <T> void drawMultipleIndexed(Collection<Draw<T>> draws, Collection<String> dynamic, T arg) { inner.drawMultipleIndexed(draws, dynamic, arg); }
	@Override public void draw(int count, int instances, int first, int firstInstance) { inner.draw(count, instances, first, firstInstance); }
	@Override public void multiDraw(IntBuffer params, int instances, int firstInstance, int draws) { inner.multiDraw(params, instances, firstInstance, draws); }
	@Override public void multiDraw(IntBuffer first, IntBuffer counts, int draws) { inner.multiDraw(first, counts, draws); }
	@Override public void drawIndirect(GpuBufferSlice commands, int draws) { inner.drawIndirect(commands, draws); }
	@Override public void close() { inner.close(); }
}
