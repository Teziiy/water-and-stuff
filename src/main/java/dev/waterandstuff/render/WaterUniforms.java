package dev.waterandstuff.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.waterandstuff.Config;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** The "Water" uniform block: one small set of numbers, refreshed once per frame, shared by every water shader. */
public final class WaterUniforms {
	public static final int F_TRANSMISSION = 1, F_ABSORPTION = 1 << 1, F_REFRACTION = 1 << 2, F_REFLECTION = 1 << 3, F_FRESNEL = 1 << 4,
		F_SPECULAR = 1 << 5, F_WAVES = 1 << 6, F_RIPPLES = 1 << 7, F_NORMALS = 1 << 8, F_CAUSTICS = 1 << 9,
		F_FOAM = 1 << 10, F_MENISCUS = 1 << 11, F_UNDERWATER = 1 << 12, F_PLANAR = 1 << 13, F_IMPROVED_FOG = 1 << 14;

	public final Matrix4f viewProj = new Matrix4f(), invViewProj = new Matrix4f();
	public final Vector4f lightDir = new Vector4f(), lightColor = new Vector4f(), skyColor = new Vector4f(), sunset = new Vector4f(),
		sunDir = new Vector4f(), weather = new Vector4f(), sliders0 = new Vector4f(), sliders1 = new Vector4f(), simRect = new Vector4f(),
		surfRect = new Vector4f(), camera = new Vector4f(), screen = new Vector4f();
	public final Matrix4f prevViewProj = new Matrix4f();
	public final Vector4f planar = new Vector4f();
	public final Vector4f beach = new Vector4f(), beach2 = new Vector4f(), tone = new Vector4f(), soak = new Vector4f(), under = new Vector4f(), under2 = new Vector4f();
	public final Vector4f[] calm = new Vector4f[8];
	public int flags, inWater, hasMask, ssrSteps;

	private static final int SIZE;

	static {
		Std140SizeCalculator c = new Std140SizeCalculator().putMat4f().putMat4f();
		for (int i = 0; i < 12; i++) {
			c.putVec4();
		}
		c.putMat4f().putVec4();
		for (int i = 0; i < 14; i++) {
			c.putVec4();
		}
		SIZE = c.putIVec4().get();
	}

	private final ByteBuffer data = ByteBuffer.allocateDirect(SIZE).order(ByteOrder.nativeOrder());
	private GpuBuffer buffer;

	public WaterUniforms() {
		java.util.Arrays.setAll(calm, i -> new Vector4f());
	}

	/** Everything that comes straight from the settings. The settings menu's preview uses it too, so both always agree. */
	public void settings(Config c) {
		sliders0.set(c.clarity, c.biomeTint, c.waveHeight, c.reflectionStrength);
		sliders1.set(c.causticsStrength, c.foamAmount, c.sprayAmount, 0);
		c.tone(tone, soak);
		under.z = c.sunRays ? c.rayStrength : 0;
		under.w = c.underwaterLight;
		under2.x = c.raySteps;
		int f = 0;
		if (c.transmission) f |= F_TRANSMISSION;
		if (c.absorption) f |= F_ABSORPTION;
		if (c.refraction) f |= F_REFRACTION;
		if (c.reflections) f |= F_REFLECTION;
		if (c.fresnel) f |= F_FRESNEL;
		if (c.specular) f |= F_SPECULAR;
		if (c.wavy()) f |= F_WAVES;
		if (c.ripples) f |= F_RIPPLES;
		if (c.normals) f |= F_NORMALS;
		if (c.caustics) f |= F_CAUSTICS;
		if (c.foam && c.foamAmount > 0) f |= F_FOAM;
		if (c.meniscus) f |= F_MENISCUS;
		if (c.underwater) f |= F_UNDERWATER;
		flags = f;
		ssrSteps = c.ssrSteps;
	}

	public GpuBufferSlice upload() {
		if (buffer == null) {
			buffer = RenderSystem.getDevice().createBuffer(() -> "Water & Stuff uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
		}
		data.clear();
		Std140Builder b = Std140Builder.intoBuffer(data)
			.putMat4f(viewProj).putMat4f(invViewProj)
			.putVec4(lightDir).putVec4(lightColor).putVec4(skyColor).putVec4(sunset).putVec4(sunDir).putVec4(weather)
			.putVec4(sliders0).putVec4(sliders1).putVec4(simRect).putVec4(surfRect).putVec4(camera).putVec4(screen)
			.putMat4f(prevViewProj).putVec4(planar);
		for (Vector4f v : calm) {
			b.putVec4(v);
		}
		b.putVec4(beach).putVec4(beach2).putVec4(tone).putVec4(soak).putVec4(under).putVec4(under2).putIVec4(flags, inWater, hasMask, ssrSteps);
		data.flip();
		RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), data);
		return buffer.slice();
	}

	public void close() {
		if (buffer != null) {
			buffer.close();
			buffer = null;
		}
	}
}
