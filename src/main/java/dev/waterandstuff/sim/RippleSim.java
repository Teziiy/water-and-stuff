package dev.waterandstuff.sim;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.render.Pipelines;
import dev.waterandstuff.render.Tex;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Vector4f;

/**
 * The ripple heightfield: a square of water around the player simulated on the GPU. Each texel stores height and
 * speed. One step reads last step's texture and writes the other one, then the two swap.
 *
 * <p>Texels are addressed by world position modulo 64 blocks, so ripples are pinned to the world by construction and
 * nothing has to be scrolled; only texels that newly enter the area are cleared.
 */
public final class RippleSim {
	public static final float DT = 1.0F / 60.0F;
	private static final int MAX_STEPS = 2, MAX_SPLATS = 512, SPLAT_BYTES = 32;
	private static final int STEP_SIZE = new Std140SizeCalculator().putVec4().putVec4().putVec4().get();

	private final ByteBuffer splats = ByteBuffer.allocateDirect(MAX_SPLATS * SPLAT_BYTES).order(ByteOrder.nativeOrder());
	private final ByteBuffer stepData = ByteBuffer.allocateDirect(STEP_SIZE).order(ByteOrder.nativeOrder());
	private Tex front, back;
	private float accumulator;
	private int prevX, prevZ, stepIndex;
	private boolean fresh = true;
	private float quiet = 999;
	public int stepsThisFrame;

	/** Adds a disturbance to the next step. {@code hat*} shapes are zero-sum (they never raise the overall level). */
	public void splat(double x, double z, float radius, float hatVelocity, float hatHeight, float dirX, float dirZ) {
		quiet = 0;
		float wx = (float) (x - Math.floor(x / 64) * 64), wz = (float) (z - Math.floor(z / 64) * 64);
		float r = radius * 3;
		for (int ox = wx < r ? 1 : 0; ox >= (wx > 64 - r ? -1 : 0); ox--) {
			for (int oz = wz < r ? 1 : 0; oz >= (wz > 64 - r ? -1 : 0); oz--) {
				if (splats.remaining() < SPLAT_BYTES) {
					return;
				}
				splats.putFloat(wx + ox * 64).putFloat(wz + oz * 64).putFloat(radius).putFloat(0);
				splats.putFloat(hatVelocity).putFloat(hatHeight).putFloat(dirX).putFloat(dirZ);
			}
		}
	}

	/** True while something moved recently, so ripples keep running even if the camera looks away for a moment. */
	public boolean lively() {
		return quiet < 8;
	}

	public float lag() {
		return DT - accumulator;
	}

	public Tex texture() {
		return front;
	}

	public void reset() {
		fresh = true;
	}

	public void run(CommandEncoder enc, SurfaceMap map, Disturbances sources, float dt, int size, float rain) {
		stepsThisFrame = 0;
		if (front == null || front.width != size) {
			close();
			front = new Tex("ripples A", Pipelines.HDR, size, size);
			back = new Tex("ripples B", Pipelines.HDR, size, size);
			fresh = true;
		}
		if (fresh) {
			fresh = false;
			enc.clearColorTexture(front.texture, new Vector4f(0, 0, 0, 0));
			prevX = map.centerX();
			prevZ = map.centerZ();
			accumulator = 0;
			splats.clear();
		}
		quiet += dt;
		accumulator += dt;
		int steps = Math.min(MAX_STEPS, (int) (accumulator / DT));
		accumulator -= steps * DT;
		if (accumulator > DT) {
			accumulator = 0; // too slow to keep up: drop time instead of spiralling
		}
		Tex surface = map.upload();
		for (int i = 0; i < steps; i++) {
			sources.emit(this, DT);
			step(enc, map, surface, rain);
		}
		stepsThisFrame = steps;
	}

	private void step(CommandEncoder enc, SurfaceMap map, Tex surface, float rain) {
		int cx = map.centerX(), cz = map.centerZ();
		stepData.clear();
		stepIndex = (stepIndex + 1) % 3600;
		Std140Builder.intoBuffer(stepData)
			.putVec4(cx & 63, cz & 63, Math.clamp(cx - prevX, -64, 64), Math.clamp(cz - prevZ, -64, 64))
			.putVec4(DT, 0.38F * WaterAndStuff.config().rippleDamping, rain, stepIndex * DT)
			.putVec4(front.width, 64.0F / front.width, 0, 0);
		stepData.flip();
		prevX = cx;
		prevZ = cz;
		int align = RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment();
		GpuBufferSlice ubo = enc.transientMemory().uploadGpu(stepData, align, GpuBuffer.USAGE_UNIFORM);
		int count = splats.position() / SPLAT_BYTES;
		GpuBufferSlice instances = null;
		if (count > 0) {
			splats.flip();
			instances = enc.transientMemory().uploadGpu(splats, 16, GpuBuffer.USAGE_VERTEX);
		}
		try (RenderPass pass = enc.createRenderPass(() -> "Water & Stuff ripples", Pipelines.HDR_ONLY, back.view)) {
			pass.setUniform("SimStep", ubo);
			pass.setUniform("RippleTex", front.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
			pass.setUniform("SurfaceTex", surface.view, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
			Pipelines.bind(pass, Pipelines.SIM);
			pass.draw(3, 1, 0, 0);
			if (instances != null) {
				Pipelines.bind(pass, Pipelines.SPLAT);
				pass.setVertexBuffer(0, instances);
				pass.draw(6, count, 0, 0);
			}
		}
		splats.clear();
		Tex t = front;
		front = back;
		back = t;
	}

	public void close() {
		if (front != null) {
			front.close();
			back.close();
			front = back = null;
		}
	}
}
