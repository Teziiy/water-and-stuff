package dev.waterandstuff.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.Config;
import dev.waterandstuff.mixin.LevelRendererAccess;
import dev.waterandstuff.compat.IrisWaves;
import dev.waterandstuff.compat.SodiumWater;
import dev.waterandstuff.mesh.WaterMeshStore;
import dev.waterandstuff.mesh.WaterMeshStore.SectionWater;
import dev.waterandstuff.mesh.WaterMesher;
import dev.waterandstuff.sim.Disturbances;
import dev.waterandstuff.sim.Dive;
import dev.waterandstuff.sim.RippleSim;
import dev.waterandstuff.sim.SurfaceMap;
import dev.waterandstuff.spray.Spray;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/** Draws all water, once per frame, between the solid world and everything see-through. */
public final class WaterRenderer implements Disturbances.Listener {
	private static final Vector4f ZERO = new Vector4f(0, 0, 0, 0);

	public final WaterMeshStore meshes = new WaterMeshStore();
	public final WaterUniforms uniforms = new WaterUniforms();
	private final Matrix4f projection = new Matrix4f();
	private final org.joml.FrustumIntersection frustum = new org.joml.FrustumIntersection();

	private @Nullable GridMesh grid;
	private @Nullable GpuTimers timers;
	private @Nullable Tex sceneColor, sceneDepth, g0, g1, g2, ssr, ssrOld, solid, exit, rays, black;
	private final Matrix4f lastViewProj = new Matrix4f();
	private Vec3 lastCam = Vec3.ZERO;
	/** Whether last frame's reflections can be reused. */
	private boolean history;
	private boolean glassVisible;
	/** Depth the water is drawn into: the game's own, or with a shader pack a copy without anything see-through. */
	private GpuTextureView depth;
	private @Nullable Tex kept, keptMask, front;
	private @Nullable GpuBufferSlice keptFog;
	private boolean solidKept;

	private final ObjectArrayList<SectionWater> drawList = new ObjectArrayList<>();
	public final SurfaceMap surfaceMap = new SurfaceMap();
	public final RippleSim ripples = new RippleSim();
	private final dev.waterandstuff.sim.OceanMap ocean = new dev.waterandstuff.sim.OceanMap();
	private final dev.waterandstuff.sim.OceanMap shafts = dev.waterandstuff.sim.OceanMap.shafts();
	public final Dive dive = new Dive();
	private boolean lifted, beaming;
	private boolean seaVisible;
	public final Disturbances disturbances = new Disturbances();
	public final Spray spray = new Spray();
	private final Beach beach = new Beach();
	private boolean filmVisible;
	private final PlanarReflection planar = new PlanarReflection();
	private boolean mirrored;
	private double clock;
	private float frameTime;
	private boolean rippling, exitUsed;

	private int[] drawLevel = new int[256];
	public int drawnSections, drawnFaces;

	/** Frame inputs captured by the mixins. */
	public @Nullable GpuTextureView waterMask, skyView;
	public boolean hasWaterMask;
	public @Nullable ChunkSectionsToRender terrain;

	public void captureProjection(Matrix4f m) {
		projection.set(m);
	}

	public @Nullable GpuTimers timers() {
		return timers;
	}

	private static Config cfg() {
		return WaterAndStuff.config();
	}

	/** Game-side bookkeeping, 20 times a second. */
	public void tick(Minecraft mc) {
		if (mc.level == null) {
			surfaceMap.reset();
			disturbances.clear();
			ripples.reset();
			spray.clear();
			if (meshes.size() > 0) {
				meshes.clear(); // left the world
			}
			return;
		}
		meshes.drain();
		if (!mc.isPaused() && WaterAndStuff.active()) {
			net.minecraft.client.Camera eye = mc.gameRenderer.mainCamera();
			dive.tick(mc.level, eye.position(), cfg().underwater && eye.getFogType() == FogType.WATER);
		}
		if (mc.isPaused() || !WaterAndStuff.active() || !cfg().ripples && !cfg().spray && !cfg().planarReflections) {
			return;
		}
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		surfaceMap.tick(mc.level, cam.x, cam.y, cam.z);
		disturbances.tick(mc.level, surfaceMap, this);
		spray.falls(mc.level, surfaceMap, ripples, drawList, cam);
	}

	@Override
	public void impact(double x, double y, double z, float speed, float size) {
		impacts++;
		float power = Math.clamp(speed * 6.0F * (float) Math.sqrt(size), 1.5F, 75.0F);
		spray.impact(Minecraft.getInstance().level, x, y, z, speed, size);
		disturbances.bounce(x, z, power, Math.clamp(size * 0.45F, 0.16F, 1.2F));
	}

	public String debugInfo() {
		return String.format("map wet=%b base=%d centre=%d,%d | sources=%d | rippling=%b steps=%d frame=%.1f ms clock=%.2f | impacts=%d", surfaceMap.hasWater(), surfaceMap.baseY(),
			surfaceMap.centerX(), surfaceMap.centerZ(), disturbances.active(), rippling, ripples.stepsThisFrame, frameTime * 1000, clock, impacts);
	}

	@Override
	public void wake(double x, double y, double z, float dx, float dz, float speed, float width) {
		spray.wake(Minecraft.getInstance().level, x, y, z, dx, dz, speed, width);
	}

	/** Vanilla splash sprites are only hidden where our own spray takes over. */
	public boolean coversSplashAt(double x, double y, double z) {
		return Math.abs(surfaceMap.heightAt(x, z) - y) < 1.5; // false when there is no water (NaN)
	}

	private int impacts;

	/** Water time runs on game time: it stops in the pause menu and under /tick freeze. The settings menu keeps it moving, so changes can be seen. */
	private void advanceClock(Minecraft mc) {
		boolean menu = mc.gui.screen() instanceof dev.waterandstuff.ui.SettingsScreen;
		boolean running = !mc.isPaused() && mc.level.tickRateManager().runsNormally();
		frameTime = menu ? Math.min(mc.getDeltaTracker().getRealtimeDeltaTicks() / 20.0F, 0.25F) : running ? Math.min(mc.getDeltaTracker().getGameTimeDeltaTicks() / 20.0F, 0.25F) : 0;
		clock = (clock + frameTime) % 3600.0;
	}

	private void rippleStep(CommandEncoder enc, Minecraft mc, float partial, boolean visible) {
		rippling = cfg().ripples && surfaceMap.hasWater();
		if (!rippling) {
			ripples.reset();
			return;
		}
		if (visible || ripples.lively()) {
			timers.begin(enc, GpuTimers.Pass.RIPPLES);
			ripples.run(enc, surfaceMap, disturbances, frameTime, cfg().simSize, mc.level.getRainLevel(partial));
			timers.end(enc, GpuTimers.Pass.RIPPLES);
		}
	}

	/** Collects visible water. Returns false when there is nothing to do, which makes the whole mod cost nothing. */
	private boolean collect(LevelRenderer renderer, Vec3 cam, org.joml.Matrix4fc viewRotation) {
		frustum.set(uniforms.viewProj.set(projection).mul(viewRotation));
		meshes.drain();
		drawList.clear();
		drawnFaces = 0;
		int maxLevel = Integer.numberOfTrailingZeros(cfg().gridDetail);
		glassVisible = false;
		seaVisible = false;
		float swell = 0.2F + 3.4F * cfg().waveHeight;
		if (WaterAndStuff.SODIUM) {
			// Sodium keeps its own list of sections, so ours are checked one by one.
			for (var e : meshes.all()) {
				SectionWater w = e.getValue();
				long node = e.getLongKey();
				collect(w, SectionPos.sectionToBlockCoord(SectionPos.x(node)), SectionPos.sectionToBlockCoord(SectionPos.y(node)), SectionPos.sectionToBlockCoord(SectionPos.z(node)), cam, swell, maxLevel);
			}
			glassVisible = !drawList.isEmpty();
		} else {
			for (SectionRenderDispatcher.RenderSection section : renderer.visibleSections()) {
				glassVisible |= !section.getSectionMesh().isEmpty(ChunkSectionLayer.TRANSLUCENT);
				SectionWater water = meshes.get(section.getSectionNode());
				if (water != null) {
					BlockPos o = section.getRenderOrigin();
					collect(water, o.getX(), o.getY(), o.getZ(), cam, swell, maxLevel);
				}
			}
		}
		drawnSections = drawList.size();
		return !drawList.isEmpty();
	}

	private void collect(SectionWater water, int ox, int oy, int oz, Vec3 cam, float swell, int maxLevel) {
		float rise = (water.sea ? swell : 0.2F) + beach.rise();
		if (!frustum.testAab((float) (water.min[0] - cam.x), (float) (water.min[1] - cam.y) - rise, (float) (water.min[2] - cam.z),
			(float) (water.max[0] - cam.x), (float) (water.max[1] - cam.y) + rise, (float) (water.max[2] - cam.z))) {
			return;
		}
		if (WaterAndStuff.SODIUM && !SodiumWater.visible(water.min[0], water.min[1] - rise, water.min[2], water.max[0], water.max[1] + rise, water.max[2])) {
			return;
		}
		seaVisible |= water.sea;
		double dx = Math.max(0, Math.max(ox - cam.x, cam.x - ox - 16));
		double dy = Math.max(0, Math.max(oy - cam.y, cam.y - oy - 16));
		double dz = Math.max(0, Math.max(oz - cam.z, cam.z - oz - 16));
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		int level = d < 10 ? 3 : d < 28 ? 2 : d < 64 ? 1 : 0;
		if (drawList.size() == drawLevel.length) {
			drawLevel = java.util.Arrays.copyOf(drawLevel, drawLevel.length * 2);
		}
		drawLevel[drawList.size()] = Math.min(level, maxLevel);
		drawList.add(water);
		water.top = (float) (oy + 16 - cam.y);
		drawnFaces += water.faceCount;
	}

	/** The sea for a shader pack: only its heights are worked out here, the pack does the rest. Runs before the pack's frame begins. */
	public void preparePack(LevelRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		CameraRenderState cam = state.cameraRenderState;
		boolean waves = WaterAndStuff.packed() && cfg().wavy() && meshes.anyPackedSea();
		if (waves) {
			advanceClock(mc);
			history = mirrored = rippling = false;
			fillUniforms(mc, state, cam, cam.fogType == FogType.WATER, mc.gameRenderer.mainRenderTarget());
			calmSpots(mc, cam.pos, state.worldPartialTicks);
			GpuBufferSlice ubo = uniforms.upload();
			runOcean(RenderSystem.getDevice().createCommandEncoder(), ubo);
		}
		oceanView(); // Iris asks for it in the middle of drawing, when it is too late to make one
		IrisWaves.frame(cam.pos, waves, uniforms.calm);
	}

	private void runOcean(CommandEncoder enc, GpuBufferSlice ubo) {
		ocean.run(enc, pass -> {
			pass.setUniform("Water", ubo);
			pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
			pass.setUniform("Fog", fog());
		});
	}

	/** Never null: flat until the sea has been worked out for the first time. */
	public GpuTextureView oceanView() {
		if (ocean.view() != null) {
			return ocean.view();
		}
		if (black == null) {
			black = new Tex("black", GpuFormat.RGBA16_FLOAT, 1, 1);
			RenderSystem.getDevice().createCommandEncoder().clearColorTexture(black.texture, ZERO);
		}
		return black.view;
	}

	/** With a shader pack: remembers the solid world's depth, the boats' mask and the fog, which are gone by the time the pack is done. */
	public void keepSolid() {
		RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		ensureTargets(main.width, main.height);
		if (kept == null) {
			kept = new Tex("solid depth", GpuFormat.D32_FLOAT, main.width, main.height);
			front = new Tex("in front", GpuFormat.RGBA8_UNORM, main.width, main.height);
		}
		CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
		enc.copyTextureToTexture(main.getDepthTexture(), kept.texture, 0, 0, 0, 0, 0, main.width, main.height);
		if (hasWaterMask && waterMask != null) {
			if (keptMask == null) {
				keptMask = new Tex("boat mask", GpuFormat.R32_FLOAT, main.width, main.height);
			}
			enc.copyTextureToTexture(waterMask.texture(), keptMask.texture, 0, 0, 0, 0, 0, main.width, main.height);
			waterMask = keptMask.view;
		}
		keptFog = RenderSystem.getShaderFog();
		solidKept = true;
	}

	/** True once per frame, if {@link #keepSolid} ran in it. */
	public boolean solidKept() {
		boolean was = solidKept;
		solidKept = false;
		return was;
	}

	private GpuBufferSlice fog() {
		return WaterAndStuff.overPack() && keptFog != null ? keptFog : RenderSystem.getShaderFog();
	}

	public void render(LevelRenderer renderer, LevelRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		CameraRenderState cam = state.cameraRenderState;
		filmVisible = beach.collect(cam.pos);
		// The game only knows still water; a wave rolling over your head counts too.
		boolean inWater = cam.fogType == FogType.WATER || beach.overhead();
		boolean any = collect(renderer, cam.pos, cam.viewRotationMatrix) || filmVisible;
		if (timers == null) {
			timers = new GpuTimers();
		}
		timers.beginFrame();
		advanceClock(mc);
		CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
		boolean visible = any || inWater && cfg().underwater;
		spray.advance(mc.level, surfaceMap, ripples, frameTime);
		if (!visible) {
			rippleStep(enc, mc, state.worldPartialTicks, false);
			history = false;
			return;
		}
		RenderTarget main = mc.gameRenderer.mainRenderTarget();
		ensureTargets(main.width, main.height);
		boolean pack = WaterAndStuff.overPack();
		depth = pack ? kept.view : main.getDepthTextureView();
		timers.begin(enc, GpuTimers.Pass.FRAME);
		rippleStep(enc, mc, state.worldPartialTicks, true);

		mirrored = cfg().planarReflections && !WaterAndStuff.SODIUM && any && !inWater && planar.findPlane(surfaceMap, cam.pos, uniforms);
		fillUniforms(mc, state, cam, inWater, main);
		calmSpots(mc, cam.pos, state.worldPartialTicks);
		beach.upload(enc, uniforms.beach, uniforms.beach2);
		GpuBufferSlice ubo = uniforms.upload();
		boolean diving = inWater && (uniforms.flags & WaterUniforms.F_UNDERWATER) != 0;
		if (diving) {
			shafts.run(enc, pass -> {
				pass.setUniform("Water", ubo);
				pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
				pass.setUniform("Fog", fog());
			});
		}
		if (seaVisible && cfg().wavy()) {
			timers.begin(enc, GpuTimers.Pass.OCEAN);
			runOcean(enc, ubo);
			timers.end(enc, GpuTimers.Pass.OCEAN);
		}

		timers.begin(enc, GpuTimers.Pass.COPY);
		enc.copyTextureToTexture(main.getColorTexture(), sceneColor.texture, 0, 0, 0, 0, 0, main.width, main.height);
		enc.copyTextureToTexture(depth.texture(), sceneDepth.texture, 0, 0, 0, 0, 0, main.width, main.height);
		timers.end(enc, GpuTimers.Pass.COPY);

		timers.begin(enc, GpuTimers.Pass.SURFACE);
		surfacePass(enc, main, ubo);
		exitPass(enc, ubo);
		timers.end(enc, GpuTimers.Pass.SURFACE);

		if (glassVisible && any && terrain != null && !pack) { // a pack has drawn it already
			timers.begin(enc, GpuTimers.Pass.BEHIND);
			behindPass(enc, main, renderer, mc);
			timers.end(enc, GpuTimers.Pass.BEHIND);
		}
		if (mirrored) {
			timers.begin(enc, GpuTimers.Pass.PLANAR);
			planar.render(enc, renderer, cam.pos, projection, cam.viewRotationMatrix, ubo, Math.max(1, main.width / 2), Math.max(1, main.height / 2), mc);
			timers.end(enc, GpuTimers.Pass.PLANAR);
			mirrored = planar.texture() != null;
		}
		if (any && (cfg().reflections || mirrored)) {
			timers.begin(enc, GpuTimers.Pass.SSR);
			solidPass(enc, main, ubo);
			reflectionPass(enc, main, ubo);
			timers.end(enc, GpuTimers.Pass.SSR);
			history = true;
		} else {
			history = false;
		}
		lastViewProj.set(uniforms.viewProj);
		lastCam = cam.pos;

		if (diving) {
			timers.begin(enc, GpuTimers.Pass.RAYS);
			beamsPass(enc, main, ubo);
			timers.end(enc, GpuTimers.Pass.RAYS);
		}
		timers.begin(enc, GpuTimers.Pass.COMPOSITE);
		compositePass(enc, main, ubo, mc, diving);
		timers.end(enc, GpuTimers.Pass.COMPOSITE);
		if (pack && any) {
			timers.begin(enc, GpuTimers.Pass.BEHIND);
			frontPass(enc, main, ubo, renderer, mc);
			timers.end(enc, GpuTimers.Pass.BEHIND);
		}
		if (diving) {
			specksPass(enc, main, ubo);
		}
		if (!spray.isEmpty()) {
			timers.begin(enc, GpuTimers.Pass.SPRAY);
			sprayPass(enc, main, ubo, mc, cam.pos);
			timers.end(enc, GpuTimers.Pass.SPRAY);
		}
		timers.end(enc, GpuTimers.Pass.FRAME);
	}

	/** How much the waves are settled around the nearest swimmer or boat, 0 to 1; negative while the camera counts as under water. For tests. */
	public float calmest() {
		return uniforms.inWater == 1 ? -uniforms.calm[0].w : uniforms.calm[0].w;
	}

	private final double[] calmDistance = new double[8];

	/** How far the sea has settled around one swimmer or boat. */
	private static final class Settled {
		float amount, dry;
		int seen;
	}

	private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Settled> settled = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
	private int calmFrame;

	/**
	 * Eases the waves down around someone in the water and back up once they have really left it. Swimmers bob out of the
	 * water several times a second, so a moment in the air does not count.
	 */
	private float settle(net.minecraft.world.entity.Entity e) {
		boolean wet = e.isInWater() || e instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat;
		Settled s = settled.get(e.getId());
		if (s == null) {
			if (!wet) {
				return 0;
			}
			settled.put(e.getId(), s = new Settled());
		}
		s.seen = calmFrame;
		s.dry = wet ? 0 : s.dry + frameTime;
		s.amount = Math.clamp(s.amount + (s.dry < 1.5F ? frameTime / 1.0F : -frameTime / 2.0F), 0, 1);
		if (s.amount == 0 && !wet) {
			settled.remove(e.getId());
		}
		return s.amount * s.amount * (3 - 2 * s.amount);
	}

	/** Finds the nearest boats and swimmers at sea. Waves settle around them, because the game keeps them at a flat level. */
	private void calmSpots(Minecraft mc, Vec3 cam, float partial) {
		int n = 0;
		if (cfg().wavy()) {
			calmFrame++;
			for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
				if (e.isPassenger() || e.isSpectator()) {
					continue;
				}
				float amount = settle(e);
				if (amount == 0) {
					continue;
				}
				double d = e.distanceToSqr(cam);
				if (d > 128 * 128 || e.isUnderWater() && e != mc.getCameraEntity() || n == 8 && d >= calmDistance[7]) {
					continue;
				}
				int i = Math.min(n, 7);
				Vector4f slot = uniforms.calm[i];
				for (; i > 0 && calmDistance[i - 1] > d; i--) {
					calmDistance[i] = calmDistance[i - 1];
					uniforms.calm[i] = uniforms.calm[i - 1];
				}
				calmDistance[i] = d;
				uniforms.calm[i] = slot;
				Vec3 at = e.getPosition(partial);
				slot.set((float) (at.x - cam.x), (float) (at.z - cam.z), 0.6F + e.getBbWidth() * 0.6F, amount);
				n = Math.min(n + 1, 8);
			}
			settled.values().removeIf(s -> s.seen != calmFrame);
		}
		for (int i = n; i < 8; i++) {
			uniforms.calm[i].set(0);
		}
	}

	private void surfacePass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo) {
		RenderPassDescriptor.Builder b = RenderPassDescriptor.builder(() -> "Water & Stuff surface", Pipelines.GBUFFER);
		b.withAttachment(g0.view, ZERO);
		b.withAttachment(g1.view, ZERO);
		b.withAttachment(g2.view, ZERO);
		b.withAttachment(depth);
		try (RenderPass pass = enc.createRenderPass(b.build())) {
			if (drawList.isEmpty() && !filmVisible) {
				return;
			}
			common(pass, ubo);
			beach.draw(pass);
			Pipelines.bind(pass, Pipelines.SURFACE);
			pass.setIndexBuffer(grid.indices, IndexType.SHORT);
			for (int i = 0; i < drawList.size(); i++) {
				SectionWater water = drawList.get(i);
				int level = drawLevel[i];
				pass.setVertexBuffer(0, water.buffer.slice());
				pass.drawIndexed(grid.count[level], water.faceCount, grid.first[level], level * 1024, 0);
			}
		}
	}

	/** Records where lines of sight leave free-standing water (tanks, falls). Skipped when no such faces are in view. */
	private void exitPass(CommandEncoder enc, GpuBufferSlice ubo) {
		exitUsed = false;
		for (int i = 0; i < drawList.size() && !exitUsed; i++) {
			exitUsed = drawList.get(i).sideCount > 0;
		}
		if (!exitUsed) {
			return;
		}
		RenderPassDescriptor.Builder b = RenderPassDescriptor.builder(() -> "Water & Stuff exit", Pipelines.EXIT_LAYOUT);
		b.withAttachment(exit.view, ZERO);
		try (RenderPass pass = enc.createRenderPass(b.build())) {
			common(pass, ubo);
			Pipelines.bind(pass, Pipelines.EXIT);
			pass.setIndexBuffer(grid.indices, IndexType.SHORT);
			for (int i = 0; i < drawList.size(); i++) {
				SectionWater water = drawList.get(i);
				if (water.sideCount > 0) {
					// Upward faces come first in the buffer; they only matter as an exit when seen from below.
					int skip = water.top < 0 ? water.faceCount - water.sideCount : 0, n = water.faceCount - skip;
					pass.setVertexBuffer(0, water.buffer.slice((long) skip * WaterMesher.STRIDE, (long) n * WaterMesher.STRIDE));
					pass.drawIndexed(grid.count[0], n, grid.first[0], 0, 0);
				}
			}
		}
	}

	/** Glass and ice that sit behind the surface go into the scene copy, so they show through the water. */
	private void behindPass(CommandEncoder enc, RenderTarget main, LevelRenderer renderer, Minecraft mc) {
		GpuSampler sampler = ((LevelRendererAccess) renderer).waterandstuff$chunkLayerSampler();
		if (sampler == null) {
			if (!WaterAndStuff.SODIUM) {
				return;
			}
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); // Sodium binds its own
		}
		TerrainVariants.mode = TerrainVariants.Mode.BEHIND;
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff behind water", RenderPassLayouts.COLOR_DEPTH, sceneColor.view, sceneDepth.view)) {
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("WaterDepth", depth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			terrain.renderGroup(ChunkSectionLayerGroup.TRANSLUCENT, pass, sampler, mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView(), null, false, false);
		} finally {
			TerrainVariants.mode = TerrainVariants.Mode.NONE;
		}
	}

	/** Puts back what a shader pack drew in front of the water and that is not solid: glass, particles, the thing in your hand. */
	private void frontPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo, LevelRenderer renderer, Minecraft mc) {
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		enc.clearColorTexture(front.texture, ZERO);
		if (glassVisible && terrain != null) {
			// Only how much each pane covers is wanted here; its looks come from the pack.
			TerrainVariants.mode = TerrainVariants.Mode.FRONT;
			try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff glass", RenderPassLayouts.COLOR_DEPTH, front.view, sceneDepth.view)) {
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("WaterDepth", depth, nearest);
				terrain.renderGroup(ChunkSectionLayerGroup.TRANSLUCENT, pass, nearest, mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView(), null, false, false);
			} finally {
				TerrainVariants.mode = TerrainVariants.Mode.NONE;
			}
		}
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff in front", RenderPassLayouts.COLOR_ONLY, main.getColorTextureView())) {
			common(pass, ubo);
			pass.setUniform("SceneColor", sceneColor.view, nearest);
			pass.setUniform("AllDepth", main.getDepthTextureView(), nearest);
			pass.setUniform("WaterDepth", depth, nearest);
			pass.setUniform("G2", g2.view, nearest);
			pass.setUniform("FrontTex", front.view, nearest);
			Pipelines.bind(pass, Pipelines.FRONT);
			pass.draw(3, 1, 0, 0);
		}
	}

	private void solidPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo) {
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff solid scene", Pipelines.HDR_ONLY, solid.view)) {
			common(pass, ubo);
			pass.setUniform("SceneColor", sceneColor.view, nearest);
			pass.setUniform("SceneDepth", sceneDepth.view, nearest);
			pass.setUniform("WaterDepth", depth, nearest);
			pass.setUniform("G0", g0.view, nearest);
			Pipelines.bind(pass, Pipelines.SOLID);
			pass.draw(3, 1, 0, 0);
		}
	}

	private void reflectionPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo) {
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		Tex t = ssr;
		ssr = ssrOld;
		ssrOld = t;
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff reflections", Pipelines.HDR_ONLY, ssr.view)) {
			common(pass, ubo);
			pass.setUniform("SceneColor", sceneColor.view, linear);
			pass.setUniform("SceneDepth", sceneDepth.view, nearest);
			pass.setUniform("WaterDepth", depth, nearest);
			pass.setUniform("G0", g0.view, nearest);
			pass.setUniform("G2", g2.view, nearest);
			pass.setUniform("MirrorTex", mirrored ? planar.texture().view : black.view, linear);
			pass.setUniform("SolidTex", solid.view, nearest);
			pass.setUniform("SolidColor", solid.view, linear);
			pass.setUniform("HistoryTex", ssrOld.view, nearest);
			Pipelines.bind(pass, Pipelines.SSR);
			pass.draw(3, 1, 0, 0);
		}
	}

	private void compositePass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo, Minecraft mc, boolean diving) {
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff composite", RenderPassLayouts.COLOR_ONLY, main.getColorTextureView())) {
			common(pass, ubo);
			pass.setUniform("SceneColor", sceneColor.view, linear);
			pass.setUniform("SceneDepth", sceneDepth.view, nearest);
			pass.setUniform("WaterDepth", depth, nearest);
			pass.setUniform("G0", g0.view, nearest);
			pass.setUniform("G1", g1.view, nearest);
			pass.setUniform("G2", g2.view, nearest);
			pass.setUniform("ReflectionTex", (cfg().reflections || mirrored) && (!drawList.isEmpty() || filmVisible) ? ssr.view : black.view, linear);
			pass.setUniform("ExitTex", diving ? beaming ? rays.view : black.view : exitUsed ? exit.view : black.view, nearest);
			pass.setUniform("LightmapTex", mc.gameRenderer.levelLightmap(), linear);
			if (diving) { // the sky behind fog is not needed down here, and textures per draw are limited
				pass.setUniform("SkyTex", shafts.view(), RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true));
			} else {
				pass.setUniform("SkyTex", skyView != null ? skyView : black.view, nearest);
			}
			Pipelines.bind(pass, Pipelines.COMPOSITE);
			pass.draw(3, 1, 0, 0);
		}
	}

	/** Sun beams at half size; the composite lays them over the picture. */
	private void beamsPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo) {
		GpuSampler wrap = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true);
		beaming = uniforms.under.z * uniforms.lightDir.w * uniforms.under.y > 0.002F;
		if (beaming) {
			try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff sun beams", Pipelines.HDR_ONLY, rays.view)) {
				common(pass, ubo);
				pass.setUniform("SceneDepth", depth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
				pass.setUniform("SurfaceTex", rippling ? surfaceMap.upload().view : black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
				pass.setUniform("ShaftTex", shafts.view(), wrap);
				Pipelines.bind(pass, Pipelines.RAYS);
				pass.draw(3, 1, 0, 0);
			}
		}
	}

	/** Specks and bubbles floating in the finished picture. */
	private void specksPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo) {
		GpuSampler wrap = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true);
		if (cfg().specks) {
			try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff specks", RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), depth)) {
				common(pass, ubo);
				pass.setUniform("ShaftTex", shafts.view(), wrap);
				Pipelines.bind(pass, Pipelines.MOTES);
				pass.draw(6 * SPECKS, 1, 0, 0);
			}
		}
	}

	/** Darkness and blindness are meant to take your sight away, so those keep the game's own fog. */
	public static boolean clearSighted(net.minecraft.world.entity.@Nullable Entity e) {
		return !(e instanceof net.minecraft.world.entity.LivingEntity living && (living.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) || living.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)));
	}

	/** True while the light table has to be made afresh each frame, because it is raised or just was. */
	public boolean lightChanged() {
		return lifted;
	}

	/**
	 * The game loses a whole step of daylight per block of water, so 15 blocks down all is black. While you dive under open
	 * sky this gives its light table a gentler slope. Called right after the game has filled it in.
	 */
	public void liftLight(net.minecraft.client.renderer.state.LightmapRenderState light, GpuTextureView table) {
		net.minecraft.client.Camera eye = Minecraft.getInstance().gameRenderer.mainCamera();
		lifted = WaterAndStuff.ready() && cfg().underwater && eye.getFogType() == FogType.WATER && clearSighted(eye.entity()) && dive.open() > 0.01F;
		if (!lifted) {
			return;
		}
		float share = Math.min(0.92F * dive.open() * (float) Math.sqrt(cfg().underwaterLight), 1) * light.skyFactor;
		liftData.clear();
		Std140Builder.intoBuffer(liftData).putVec4(light.skyLightColor.x(), light.skyLightColor.y(), light.skyLightColor.z(), light.brightness).putVec4(0.085F, share, 0, 0);
		liftData.flip();
		CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
		GpuBufferSlice ubo = enc.transientMemory().uploadGpu(liftData, RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment(), com.mojang.renderpearl.api.buffers.GpuBuffer.USAGE_UNIFORM);
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff light under water", RenderPassLayouts.COLOR_ONLY, table)) {
			pass.setUniform("Lift", ubo);
			Pipelines.bind(pass, Pipelines.LIFT);
			pass.draw(3, 1, 0, 0);
		}
	}

	private final java.nio.ByteBuffer liftData = java.nio.ByteBuffer.allocateDirect(32).order(java.nio.ByteOrder.nativeOrder());
	static final int SPECKS = 1100;

	private void sprayPass(CommandEncoder enc, RenderTarget main, GpuBufferSlice ubo, Minecraft mc, Vec3 cam) {
		spray.upload(enc, cam);
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff spray", RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), depth)) {
			common(pass, ubo);
			pass.setUniform("LightmapTex", mc.gameRenderer.levelLightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			spray.draw(pass);
		}
	}

	/** Bindings every water pass shares. */
	private void common(RenderPass pass, GpuBufferSlice ubo) {
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		pass.setUniform("Water", ubo);
		pass.setUniform("Globals", RenderSystem.getGlobalSettingsUniform());
		pass.setUniform("Fog", fog());
		pass.setUniform("RippleTex", rippling ? ripples.texture().view : black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
		pass.setUniform("SurfaceTex", rippling ? surfaceMap.upload().view : black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
		pass.setUniform("OceanTex", ocean.view() != null ? ocean.view() : black.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR, true));
		pass.setUniform("BeachTex", beach.heights() != null ? beach.heights().view : black.view, linear);
		pass.setUniform("BeachInk", beach.foam() != null ? beach.foam().view : black.view, linear);
		pass.setUniform("WaterMaskSampler", waterMask != null && hasWaterMask ? waterMask : black.view, nearest);
	}

	private void fillUniforms(Minecraft mc, LevelRenderState state, CameraRenderState cam, boolean inWater, RenderTarget main) {
		Config c = cfg();
		WaterUniforms u = uniforms;
		u.viewProj.set(projection).mul(cam.viewRotationMatrix);
		u.viewProj.invert(u.invViewProj);

		Vec3 moved = cam.pos.subtract(lastCam);
		// Reflections settle over about a seventh of a second, at any frame rate.
		boolean keep = history && moved.lengthSqr() < 16;
		u.prevViewProj.set(lastViewProj).translate((float) moved.x, (float) moved.y, (float) moved.z);
		u.planar.z = keep ? (float) Math.exp(-Math.max(mc.getDeltaTracker().getRealtimeDeltaTicks(), 0.01F) / 20 / 0.14) : 0;

		SkyRenderState sky = state.skyRenderState;
		// Same rotations the sky renderer applies to the sun and moon quads.
		float sx = -Mth.sin(sky.sunAngle), sy = Mth.cos(sky.sunAngle);
		float mx = -Mth.sin(sky.moonAngle), my = Mth.cos(sky.moonAngle);
		float clear = sky.rainBrightness;
		float sun = Math.clamp((sy + 0.05F) / 0.13F, 0, 1) * clear;
		float moon = Math.clamp((my + 0.02F) / 0.18F, 0, 1) * clear * 0.22F;
		boolean hasSky = sky.skybox == net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD;
		if (!hasSky) {
			sun = moon = 0;
		}
		u.sunDir.set(sx, sy, 0, hasSky ? 1 : 0);
		if (sun >= moon) {
			float warm = 1 - (float) Math.pow(Math.clamp(sy / 0.5F, 0, 1), 1.5);
			u.lightDir.set(sx, sy, 0, sun);
			u.lightColor.set(1.0F, Mth.lerp(warm, 0.96F, 0.52F), Mth.lerp(warm, 0.86F, 0.20F), 0);
		} else {
			u.lightDir.set(mx, my, 0, moon);
			u.lightColor.set(0.62F, 0.74F, 1.0F, 1);
		}
		if (sky.skyColor != null) {
			u.skyColor.set(sky.skyColor.x(), sky.skyColor.y(), sky.skyColor.z(), Math.clamp(sy * 3 + 0.4F, 0, 1));
		}
		if (sky.sunriseAndSunsetColor != null) {
			u.sunset.set(sky.sunriseAndSunsetColor);
		} else {
			u.sunset.set(0);
		}
		// Wraps every hour; all wave speeds are whole cycles per hour, so nobody can see the wrap.
		float time = (float) clock;
		u.simRect.set((float) (surfaceMap.centerX() + 0.5 - cam.pos.x), (float) (surfaceMap.centerZ() + 0.5 - cam.pos.z), 64.0F / c.simSize, rippling ? 1 : 0);
		u.surfRect.set((float) (surfaceMap.baseY() - cam.pos.y), rippling ? ripples.lag() : 0, frameTime, 0);
		float rain = mc.level.getRainLevel(state.worldPartialTicks), thunder = mc.level.getThunderLevel(state.worldPartialTicks);
		u.weather.set(time, rain, thunder, 0);
		u.settings(c);
		dive.advance(frameTime);
		u.under.x = dive.above(cam.pos.y);
		u.under.y = dive.open();
		if (!clearSighted(mc.gameRenderer.mainCamera().entity())) u.flags &= ~WaterUniforms.F_UNDERWATER;
		u.sliders1.w = c.debugView;
		BlockPos eye = cam.blockPos;
		u.camera.set(mc.level.getBrightness(LightLayer.SKY, eye) / 15.0F, mc.level.getBrightness(LightLayer.BLOCK, eye) / 15.0F,
			net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(mc.level, eye) & 0xFFFFFF, 0);
		u.screen.set(main.width, main.height, 1.0F / main.width, 1.0F / main.height);
		if (skyView != null) u.flags |= WaterUniforms.F_IMPROVED_FOG;
		if (mirrored) u.flags |= WaterUniforms.F_PLANAR;
		u.inWater = inWater ? 1 : 0;
		u.hasMask = hasWaterMask && waterMask != null ? 1 : 0;
	}

	private void ensureTargets(int w, int h) {
		if (grid == null) {
			grid = new GridMesh();
			if (black == null) {
				black = new Tex("black", GpuFormat.RGBA16_FLOAT, 1, 1);
				RenderSystem.getDevice().createCommandEncoder().clearColorTexture(black.texture, ZERO);
			}
		}
		if (sceneColor != null && sceneColor.width == w && sceneColor.height == h) {
			return;
		}
		closeTargets();
		sceneColor = new Tex("scene color", GpuFormat.RGBA8_UNORM, w, h);
		sceneDepth = new Tex("scene depth", GpuFormat.D32_FLOAT, w, h);
		g0 = new Tex("G0", Pipelines.HDR, w, h);
		g1 = new Tex("G1", GpuFormat.RGBA8_UNORM, w, h);
		g2 = new Tex("G2", GpuFormat.RGBA8_UNORM, w, h);
		exit = new Tex("exit", GpuFormat.R32_FLOAT, w, h);
		ssr = new Tex("reflections A", Pipelines.HDR, Math.max(1, w / 2), Math.max(1, h / 2));
		ssrOld = new Tex("reflections B", Pipelines.HDR, Math.max(1, w / 2), Math.max(1, h / 2));
		rays = new Tex("sun beams", Pipelines.HDR, Math.max(1, w / 2), Math.max(1, h / 2));
		solid = new Tex("solid scene", Pipelines.HDR, (w + 3) / 4, (h + 3) / 4);
		history = false;
	}

	private void closeTargets() {
		for (Tex t : new Tex[] {sceneColor, sceneDepth, g0, g1, g2, ssr, ssrOld, solid, exit, rays, kept, keptMask, front}) {
			if (t != null) {
				t.close();
			}
		}
		sceneColor = kept = keptMask = front = null;
	}
}
