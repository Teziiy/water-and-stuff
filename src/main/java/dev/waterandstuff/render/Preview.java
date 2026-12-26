package dev.waterandstuff.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.waterandstuff.Config;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.sim.OceanMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Draws the live picture in the settings menu: a little world of its own whose water uses the same shader code and the
 * same settings as the game's. It needs no world, and exists only while the menu is open.
 */
public final class Preview implements AutoCloseable {
	public enum View { SEA, POOL, UNDERWATER }

	private static final String[] TILES = {"sand", "stone", "oak_log", "oak_leaves", "grass_block_top", "grass_block_side", "oak_planks", "water_still", "oak_log_top"};
	private static final int SCENE_SIZE = (6 + TILES.length) * 16;
	/** Seconds between two pebbles, and how long one takes to come down. */
	private static final double EVERY = 3.6, FALL = 0.75;

	private final WaterUniforms uniforms = new WaterUniforms();
	private final OceanMap ocean = new OceanMap(), shafts = OceanMap.shafts();
	private final ByteBuffer scene = ByteBuffer.allocateDirect(SCENE_SIZE).order(ByteOrder.nativeOrder());
	private final Vector4f[] tiles = new Vector4f[TILES.length];
	private @Nullable Tex picture, black;
	private long last = System.nanoTime();
	private double clock = 40, poolClock;
	private boolean checked, broken;

	/** Draws the next picture. Returns null when that is not possible on this computer. */
	public @Nullable GpuTextureView draw(View view, int width, int height, boolean normalWater) {
		if (broken || RenderSystem.getShaderFog() == null || RenderSystem.getGlobalSettingsUniform() == null || width < 8 || height < 8) {
			return null;
		}
		try {
			if (!checked) {
				checked = true;
				broken = !Pipelines.previewWorks();
				if (broken) {
					return null;
				}
			}
			return paint(view, width, height, normalWater);
		} catch (RuntimeException | LinkageError e) {
			WaterAndStuff.LOG.error("The settings preview failed", e);
			broken = true;
			return null;
		}
	}

	private GpuTextureView paint(View view, int width, int height, boolean normalWater) {
		// Sharp enough at any window size, without costing more on a huge screen.
		double shrink = Math.min(1, Math.sqrt(1_100_000.0 / ((double) width * height)));
		int w = Math.max(8, (int) (width * shrink)), h = Math.max(8, (int) (height * shrink));
		if (picture == null || picture.width != w || picture.height != h) {
			if (picture != null) {
				picture.close();
			}
			picture = new Tex("settings preview", GpuFormat.RGBA8_UNORM, w, h);
		}
		CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
		if (black == null) {
			black = new Tex("preview black", Pipelines.HDR, 1, 1);
			enc.clearColorTexture(black.texture, new Vector4f(0, 0, 0, 0));
		}
		long now = System.nanoTime();
		float step = (float) Math.min((now - last) / 1e9, 0.1);
		last = now;
		clock = (clock + step) % 3600.0;
		poolClock = view == View.POOL ? poolClock + step : 0;

		Config c = WaterAndStuff.config();
		aim(view, (float) w / h);
		GpuBufferSlice ubo = water(c, step, w, h);
		boolean diving = view == View.UNDERWATER && c.underwater && !normalWater;
		if (diving) {
			shafts.run(enc, pass -> common(pass, ubo));
		}
		if (view == View.SEA && c.wavy() && !normalWater) {
			ocean.run(enc, pass -> common(pass, ubo));
		}
		GpuBufferSlice block = scene(enc, c, view, normalWater);
		GpuTextureView sea = ocean.view() != null ? ocean.view() : black.view;
		GpuTextureView blocks = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView();
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff settings preview", Pipelines.PICTURE, picture.view)) {
			common(pass, ubo);
			pass.setUniform("Scene", block);
			pass.setUniform("OceanTex", sea, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true));
			pass.setUniform("BlockTex", blocks, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true));
			pass.setUniform("ShaftTex", shafts.view() != null ? shafts.view() : black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true));
			Pipelines.bind(pass, Pipelines.PREVIEW);
			pass.draw(3, 1, 0, 0);
			if (diving && c.specks) {
				pass.setUniform("SurfaceTex", black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
				Pipelines.bind(pass, Pipelines.PREVIEW_MOTES);
				pass.draw(6 * WaterRenderer.SPECKS, 1, 0, 0);
			}
		}
		return picture.view;
	}

	private static void common(RenderPass pass, GpuBufferSlice ubo) {
		pass.setUniform("Water", ubo);
		pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
		pass.setUniform("Fog", RenderSystem.getShaderFog());
	}

	/** A bright, clear late morning. */
	private GpuBufferSlice water(Config c, float step, int w, int h) {
		WaterUniforms u = uniforms;
		u.settings(c);
		if (!c.spray) {
			u.sliders1.z = 0;
		}
		Vector3f sun = new Vector3f(-0.52F, 0.62F, -0.60F).normalize();
		u.sunDir.set(sun, 1);
		u.lightDir.set(sun, 1);
		u.lightColor.set(1.0F, 0.95F, 0.84F, 0);
		u.skyColor.set(0.46F, 0.67F, 1.0F, 1);
		u.sunset.set(0);
		u.weather.set((float) clock, 0, 0, 0);
		u.surfRect.set(0, 0, step, 0);
		u.camera.set(1, 0, 0x3F76E4, 0);
		u.screen.set(w, h, 1.0F / w, 1.0F / h);
		u.under.x = -0.11F - eye.y;
		u.under.y = 1;
		// The specks are drawn as real shapes and need the view as a matrix. Their depth plays no part.
		u.viewProj.set(right.x / (zoom * wide), up.x / zoom, forward.x * 0.5F, forward.x,
			right.y / (zoom * wide), up.y / zoom, forward.y * 0.5F, forward.y,
			right.z / (zoom * wide), up.z / zoom, forward.z * 0.5F, forward.z, 0, 0, 0, 0);
		return u.upload();
	}

	private Vector3f eye = new Vector3f(), forward = new Vector3f(), right = new Vector3f(), up = new Vector3f();
	private float zoom, wide;

	/** Points the preview's camera. */
	private void aim(View view, float wide) {
		this.wide = wide;
		Vector3f at;
		switch (view) {
			case SEA -> {
				eye = new Vector3f(0, 4.6F, 2);
				at = new Vector3f(0.6F, 1.4F, -12);
				zoom = 0.62F;
			}
			case POOL -> {
				eye = new Vector3f(0.4F, 2.7F, 7.4F);
				at = new Vector3f(0.5F, 0.35F, -3.2F);
				zoom = 0.60F;
			}
			default -> {
				eye = new Vector3f(0, -4.4F, 5);
				at = new Vector3f(-2.4F, -3.4F, -8);
				zoom = 0.72F;
			}
		}
		// In a tall, narrow frame step back a little so the scene still fits.
		zoom *= Math.max(1, 1.35F / wide);
		double sway = clock * 0.18;
		eye.add((float) Math.sin(sway) * 0.35F, (float) Math.sin(sway * 1.3) * 0.08F, 0);
		forward = at.sub(eye).normalize();
		right = new Vector3f(forward).cross(0, 1, 0).normalize();
		up = new Vector3f(right).cross(forward);
	}

	private GpuBufferSlice scene(CommandEncoder enc, Config c, View view, boolean normalWater) {
		scene.clear();
		Std140Builder b = Std140Builder.intoBuffer(scene)
			.putVec4(new Vector4f(eye, zoom)).putVec4(new Vector4f(right, wide)).putVec4(new Vector4f(up, view.ordinal())).putVec4(new Vector4f(forward, normalWater ? 1 : 0));
		long n = (long) (poolClock / EVERY);
		b.putVec4(drop(n, c)).putVec4(drop(n - 1, c));
		for (int i = 0; i < TILES.length; i++) {
			TextureAtlasSprite s = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, Identifier.withDefaultNamespace("block/" + TILES[i])));
			if (tiles[i] == null) {
				tiles[i] = new Vector4f();
			}
			b.putVec4(tiles[i].set(s.getU0(), s.getV0(), s.getU1(), s.getV1()));
		}
		scene.flip();
		return enc.transientMemory().uploadGpu(scene, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM);
	}

	/** Pebble number n: where it lands, and how long ago (negative while it still falls). */
	private Vector4f drop(long n, Config c) {
		float x = 0.5F + 1.6F * (float) Math.sin(n * 2.4), z = 0.4F + 1.3F * (float) Math.cos(n * 3.7);
		return new Vector4f(x, z, n < 0 ? 100 : (float) (poolClock - n * EVERY - FALL), c.rippleDamping);
	}

	@Override
	public void close() {
		uniforms.close();
		ocean.close();
		shafts.close();
		if (picture != null) {
			picture.close();
			picture = null;
		}
		if (black != null) {
			black.close();
			black = null;
		}
	}
}
