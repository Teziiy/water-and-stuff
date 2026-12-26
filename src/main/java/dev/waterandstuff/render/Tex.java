package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/** A texture and its view. */
public final class Tex implements AutoCloseable {
	private static final int USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
	public final GpuTexture texture;
	public final GpuTextureView view;
	public final int width, height;

	public Tex(String name, GpuFormat format, int width, int height) {
		this.width = width;
		this.height = height;
		this.texture = RenderSystem.getDevice().createTexture("Water & Stuff " + name, USAGE, format, width, height, 1, 1);
		this.view = RenderSystem.getDevice().createTextureView(texture);
	}

	@Override
	public void close() {
		view.close();
		texture.close();
	}
}
