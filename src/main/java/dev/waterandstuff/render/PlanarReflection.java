package dev.waterandstuff.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.waterandstuff.mixin.LevelRendererAccess;
import dev.waterandstuff.sim.SurfaceMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Ultra only: draws the nearby terrain a second time from a camera mirrored in the main water level, as in the video.
 * It fills in what screen-space reflections cannot know, such as things above the top of the screen.
 */
final class PlanarReflection implements AutoCloseable {
	private static final int RANGE = 4; // sections, so 64 blocks
	private final Matrix4f view = new Matrix4f(), full = new Matrix4f(), mirror = new Matrix4f();
	private final FrustumIntersection frustum = new FrustumIntersection();
	private final ObjectArrayList<RenderSection> saved = new ObjectArrayList<>();
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private @Nullable Tex color, depth;
	private float plane;

	/** Picks the water level nearest the camera and stores it for the shaders. Returns false when there is none. */
	boolean findPlane(SurfaceMap map, Vec3 cam, WaterUniforms u) {
		plane = Float.NaN;
		for (int r = 0; r <= 24 && Float.isNaN(plane); r += 3) {
			for (int a = 0; a < 8; a++) {
				double angle = a * Math.PI / 4;
				float h = map.heightAt(cam.x + Math.cos(angle) * r, cam.z + Math.sin(angle) * r);
				if (!Float.isNaN(h) && h < cam.y) {
					plane = (float) (h - cam.y);
					break;
				}
			}
		}
		boolean ok = !Float.isNaN(plane);
		u.planar.set(ok ? plane : 0, ok ? 1 : 0, u.planar.z, 0);
		return ok;
	}

	void render(CommandEncoder enc, LevelRenderer renderer, Vec3 cam, Matrix4f projection, Matrix4f viewRotation, GpuBufferSlice ubo, int w, int h, Minecraft mc) {
		ViewArea area = renderer.viewArea();
		GpuSampler sampler = ((LevelRendererAccess) renderer).waterandstuff$chunkLayerSampler();
		if (area == null || sampler == null) {
			return;
		}
		if (color == null || color.width != w || color.height != h) {
			close();
			color = new Tex("mirror", GpuFormat.RGBA8_UNORM, w, h);
			depth = new Tex("mirror depth", GpuFormat.D32_FLOAT, w, h);
		}
		// y' = 2 * plane - y, relative to the camera.
		mirror.identity().m11(-1).m31(2 * plane);
		view.set(viewRotation).mul(mirror);
		full.set(projection).mul(view);
		frustum.set(full);

		ObjectArrayList<RenderSection> visible = renderer.visibleSections();
		saved.clear();
		saved.addAll(visible);
		visible.clear();
		ChunkSectionsToRender terrain;
		try {
			int cx = (int) Math.floor(cam.x) >> 4, cz = (int) Math.floor(cam.z) >> 4, y0 = (int) Math.floor(plane + cam.y) >> 4;
			for (int dx = -RANGE; dx <= RANGE; dx++) {
				for (int dz = -RANGE; dz <= RANGE; dz++) {
					for (int dy = 0; dy < 4; dy++) {
						RenderSection s = area.getRenderSectionAt(pos.set((cx + dx) << 4, (y0 + dy) << 4, (cz + dz) << 4));
						if (s == null || !s.getSectionMesh().hasRenderableLayers()) {
							continue;
						}
						BlockPos o = s.getRenderOrigin();
						float x = (float) (o.getX() - cam.x), y = (float) (o.getY() - cam.y), z = (float) (o.getZ() - cam.z);
						if (frustum.testAab(x, y, z, x + 16, y + 16, z + 16)) {
							visible.add(s);
						}
					}
				}
			}
			// Must match the mode vanilla used this frame: both share one buffer, and switching kinds would close it.
			terrain = renderer.isChunkRenderingUsingMultiDrawIndirect() ? renderer.prepareChunkRendersIndirect(view, false) : renderer.prepareChunkRenders(view, false);
		} finally {
			visible.clear();
			visible.addAll(saved);
			saved.clear();
		}

		RenderPassDescriptor.Builder b = RenderPassDescriptor.builder(() -> "Water & Stuff mirror", RenderPassLayouts.COLOR_DEPTH);
		b.withAttachment(color.view, new Vector4f(0, 0, 0, 0));
		b.withAttachment(depth.view, 0.0F);
		TerrainVariants.mode = TerrainVariants.Mode.MIRROR;
		try (RenderPass pass = enc.createRenderPass(b.build())) {
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("Water", ubo);
			terrain.renderGroup(ChunkSectionLayerGroup.OPAQUE, pass, sampler, mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView(), null, false, false);
		} finally {
			TerrainVariants.mode = TerrainVariants.Mode.NONE;
		}
	}

	@Nullable Tex texture() {
		return color;
	}

	@Override
	public void close() {
		if (color != null) {
			color.close();
			depth.close();
			color = depth = null;
		}
	}
}
