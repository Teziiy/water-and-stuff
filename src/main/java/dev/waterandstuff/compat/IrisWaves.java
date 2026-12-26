package dev.waterandstuff.compat;

import dev.waterandstuff.Config;
import dev.waterandstuff.WaterAndStuff;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.gl.sampler.GlSampler;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.samplers.IrisSamplers;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * With a shader pack, the pack draws the water: its light, reflections and what lies below. What it lacks is our sea, so
 * that goes in at the one place all packs share, right after Iris has unpacked a corner of the terrain. The corner is
 * lifted, turned and tinted there, and the pack then works with it as if the water had been built that way.
 *
 * <p>Only loaded when Iris and Sodium are there.
 */
public final class IrisWaves {
	/** Values of a corner's fourth colour byte that mean "open sea"; real shading is never this dark. */
	private static final int STEPS = 38;
	private static final Pattern START = Pattern.compile("(?<!void )\\b_vert_init\\s*\\(\\s*\\)\\s*;"), FUNCTION = Pattern.compile("(?m)^\\s*void\\s+\\w+\\s*\\(\\s*\\)\\s*\\{");
	private static final GlSampler SAMPLER = new GlSampler(new GlSampler.Description(true, true, true, false, false));

	private static final Vector4f place = new Vector4f(), look = new Vector4f(), tint = new Vector4f();
	private static final Vector4f[] calm = new Vector4f[8];
	private static volatile boolean patched;
	private static String failedPack;

	static {
		java.util.Arrays.setAll(calm, i -> new Vector4f());
	}

	private IrisWaves() {
	}

	public static boolean packInUse() {
		return IrisApi.getInstance().isShaderPackInUse();
	}

	/** Whether Iris has the two moments we draw our own water at. */
	public static boolean letsUsDraw() {
		return Hooked.all(net.irisshaders.iris.pipeline.IrisRenderingPipeline.class);
	}

	/** Whether the pack in use got our waves. */
	public static boolean working() {
		return patched;
	}

	// ---- while chunks are built ------------------------------------------------------------------------------------

	/** Notes on a corner how much the sea may lift it. Returns whether it may at all. */
	public static boolean mark(ChunkVertexEncoder.Vertex v, float sea) {
		int step = patched ? Math.round(sea * STEPS) : 0;
		if (step == 0) {
			return false;
		}
		if (WorldRenderingSettings.INSTANCE.shouldUseSeparateAo()) {
			v.ao = (step + 0.25F) / 255;
		} else {
			v.color = v.color & 0xFFFFFF | step << 24;
		}
		return true;
	}

	// ---- while a pack is loaded ------------------------------------------------------------------------------------

	/** Called once per pack and dimension, before its shaders are made. */
	public static void loading() {
		patched = false;
	}

	/** The pack would not load with our waves in it. Returns whether they were in it, so that it is worth another try. */
	public static boolean failed(Throwable why) {
		if (!patched) {
			return false;
		}
		WaterAndStuff.LOG.error("The shader pack does not load with our waves in it; loading it without them", why);
		failedPack = Iris.getCurrentPackName();
		patched = false;
		return true;
	}

	public static Map<PatchShaderType, String> patch(Map<PatchShaderType, String> shaders, boolean water) {
		String vertex = shaders.get(PatchShaderType.VERTEX);
		if (vertex == null || Iris.getCurrentPackName().equals(failedPack) || !Hooked.all(CommonUniforms.class, IrisSamplers.class, DefaultFluidRenderer.class)) {
			return shaders;
		}
		// Iris has the pack's own main call _vert_init first. Whatever that main is called by now, our code goes right before it.
		Matcher start = START.matcher(vertex), function = FUNCTION.matcher(vertex);
		int at = -1;
		if (start.find()) {
			while (function.find() && function.start() < start.start()) {
				at = function.start();
			}
		}
		if (at < 0) {
			WaterAndStuff.LOG.warn("Could not find where this shader pack starts drawing water, so it gets no waves");
			return shaders;
		}
		vertex = start.replaceFirst("_vert_init(); was_waves();");
		StringBuilder add = new StringBuilder("uniform sampler2D was_Ocean;\nuniform vec4 was_Place;\nuniform vec4 was_Look;\nuniform vec4 was_Tint;\n");
		StringBuilder settle = new StringBuilder();
		for (int i = 0; i < calm.length; i++) {
			add.append("uniform vec4 was_Calm").append(i).append(";\n");
			settle.append("    free = min(free, was_settle(was_Calm").append(i).append(", pos.xz));\n");
		}
		if (!Pattern.compile("\\bin\\s+uint\\s+mc_Entity\\s*;").matcher(vertex).find()) {
			add.append("in uint mc_Entity;\n");
		}
		add.append(WAVES.replace("//SETTLE", settle).replace("//TINT", water ? TINT : ""));
		vertex = vertex.substring(0, at) + "\n" + add + vertex.substring(at);
		Map<PatchShaderType, String> result = new EnumMap<>(PatchShaderType.class);
		result.putAll(shaders);
		result.put(PatchShaderType.VERTEX, vertex);
		patched |= water;
		return result;
	}

	private static final String TINT = """
		    _vert_color.rgb = mix(_vert_color.rgb, was_Tint.rgb, was_Tint.w);
		""";

	private static final String WAVES = """
		float was_settle(vec4 spot, vec2 at) {
		    return mix(1.0, mix(0.06, 1.0, smoothstep(spot.z, spot.z + 9.0, length(at - spot.xy))), spot.w);
		}
		void was_waves() {
		    if ((mc_Entity & 1u) == 0u) return;
		    float mark = _vert_color.a * 255.0;
		    float sea = mark > 0.5 && mark < 38.5 ? mark / 38.0 : 0.0;
		    if (sea > 0.0) _vert_color.a = 1.0;
		//TINT
		    if (sea * was_Look.x <= 0.0) return;
		    vec3 pos = _vert_position + iris_RegionOffset + _get_draw_translation(_draw_id) - u_CameraOffset;
		    float far = length(pos), free = clamp(far * 0.17, 0.05, 1.0);
		//SETTLE
		    vec4 wave = textureLod(was_Ocean, (pos.xz + was_Place.xy) / 256.0, 0.8 + 1.7 * smoothstep(40.0, 110.0, far));
		    float amount = sea * free * was_Look.x;
		    _vert_position.y += wave.x * amount * (1.0 - smoothstep(160.0, 280.0, far));
		    vec2 slope = wave.yz * amount * was_Look.y;
		    if (abs(irs_Normal.y) > 0.5) {
		        irs_Normal = normalize(vec3(-slope.x, 1.0, -slope.y)) * sign(irs_Normal.y);
		        // Packs draw black where a surface seems to face away, so the backs of crests keep turned towards the eye.
		        float facing = dot(irs_Normal, -pos) / max(far, 0.001);
		        if (abs(facing) < 0.6) irs_Normal = normalize(irs_Normal - pos / max(far, 0.001) * max(0.12 - facing, 0.0));
		        irs_Tangent.xyz = normalize(irs_Tangent.xyz - irs_Normal * dot(irs_Normal, irs_Tangent.xyz));
		    }
		    _vert_color.rgb = mix(_vert_color.rgb, min(mix(_vert_color.rgb, vec3(1.0), 0.3) * 1.3, vec3(1.0)), clamp(wave.w * was_Look.z * sea, 0.0, 1.0));
		}
		""";

	public static void addUniforms(UniformHolder uniforms) {
		uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "was_Place", () -> place);
		uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "was_Look", () -> look);
		uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "was_Tint", () -> tint);
		for (int i = 0; i < calm.length; i++) {
			Vector4f spot = calm[i];
			uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "was_Calm" + i, () -> spot);
		}
	}

	public static void addSamplers(SamplerHolder samplers) {
		samplers.addTextureSampler(new SamplerHolder.TextureBinding("water-and-stuff sea", () -> WaterAndStuff.renderer().oceanView(), () -> SAMPLER), false, "was_Ocean");
	}

	// ---- every frame -----------------------------------------------------------------------------------------------

	/** Hands this frame's sea to the pack; must run before Iris starts its frame. */
	public static void frame(Vec3 cam, boolean waves, Vector4f[] calm) {
		Config c = WaterAndStuff.config();
		boolean on = WaterAndStuff.packed();
		place.set((float) (cam.x - Math.floor(cam.x / 256) * 256), (float) (cam.z - Math.floor(cam.z / 256) * 256), 0, 0);
		look.set(on && waves ? 1 : 0, 0.55F, c.foam ? 0.6F * Math.min(c.foamAmount, 1.5F) : 0, 0);
		tint.set((c.color >> 16 & 255) / 255.0F, (c.color >> 8 & 255) / 255.0F, (c.color & 255) / 255.0F, on ? 1 - c.biomeTint : 0);
		for (int i = 0; i < calm.length; i++) {
			IrisWaves.calm[i].set(calm[i]);
		}
	}
}
