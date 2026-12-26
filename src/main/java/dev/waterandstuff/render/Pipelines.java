package dev.waterandstuff.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import dev.waterandstuff.WaterAndStuff;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/** Every GPU pipeline the mod owns, all built with Minecraft's own pipeline API so they run on Vulkan and OpenGL. */
public final class Pipelines {
	/** One record per water face; see WaterMesher. Step rate 1 = advances once per instance. */
	public static final VertexFormat FACE_FORMAT = VertexFormat.builder(1)
		.addAttribute("CellPos", GpuFormat.RGB32_SINT)
		.addAttribute("CellInfo", GpuFormat.RGBA8_UINT)
		.addAttribute("Heights", GpuFormat.RGBA16_UNORM)
		.addAttribute("Tint0", GpuFormat.RGBA8_UNORM)
		.addAttribute("Tint1", GpuFormat.RGBA8_UNORM)
		.addAttribute("Tint2", GpuFormat.RGBA8_UNORM)
		.addAttribute("Tint3", GpuFormat.RGBA8_UNORM)
		.addAttribute("BlockLight", GpuFormat.RGBA8_UNORM)
		.addAttribute("FlowA", GpuFormat.RGBA8_SNORM)
		.addAttribute("FlowB", GpuFormat.RGBA8_SNORM)
		.addAttribute("Turbulence", GpuFormat.RGBA8_UNORM)
		.addAttribute("Ocean", GpuFormat.RGBA8_UNORM)
		.addAttribute("Openness", GpuFormat.RGBA8_UNORM)
		.build();

	public static final GpuFormat HDR = GpuFormat.RGBA16_FLOAT;
	public static final RenderPassLayout GBUFFER = RenderPassLayout.simple("Water & Stuff G-buffer", HDR, GpuFormat.RGBA8_UNORM, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
	public static final RenderPassLayout HDR_ONLY = RenderPassLayout.simple("Water & Stuff HDR", HDR);

	public static final RenderPassLayout EXIT_LAYOUT = RenderPassLayout.simple("Water & Stuff exit", GpuFormat.R32_FLOAT);

	private static final BindGroupLayout UNIFORMS = BindGroupLayout.builder()
		.withUniform("Water", UniformType.UNIFORM_BUFFER)
		.withUniform("Globals", UniformType.UNIFORM_BUFFER)
		.withUniform("Fog", UniformType.UNIFORM_BUFFER)
		.build();

	private static BindGroupLayout samplers(String... names) {
		BindGroupLayout.Builder b = BindGroupLayout.builder();
		for (String n : names) {
			b.withUniform(n, UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return b.build();
	}

	private static RenderPipeline.Builder base(String name, String vsh, String fsh, String... samplers) {
		return RenderPipeline.builder()
			.withLocation(WaterAndStuff.id("pipeline/" + name))
			.withVertexShader(vsh.contains(":") ? net.minecraft.resources.Identifier.parse(vsh) : WaterAndStuff.id("core/" + vsh))
			.withFragmentShader(WaterAndStuff.id("core/" + fsh))
			.withBindGroupLayout(UNIFORMS)
			.withBindGroupLayout(samplers(samplers))
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withCull(false);
	}

	private static final String SCREEN = "minecraft:core/screentriangle";

	public static final RenderPipeline SURFACE = base("surface", "surface", "surface", "RippleTex", "SurfaceTex", "WaterMaskSampler", "OceanTex", "BeachTex", "BeachInk")
		.withVertexBinding(0, FACE_FORMAT)
		.withColorTargetStates(0, 2, () -> ColorTargetState.DEFAULT)
		.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN, true))
		.build();

	private static final VertexFormat FILM_FORMAT = VertexFormat.builder(0)
		.addAttribute("FilmPos", GpuFormat.RGB32_FLOAT)
		.addAttribute("FilmLean", GpuFormat.RG32_FLOAT)
		.addAttribute("FilmTint", GpuFormat.RGBA8_UNORM)
		.addAttribute("FilmLight", GpuFormat.RGBA8_UNORM)
		.build();
	public static final RenderPipeline FILM = base("film", "film", "film", "BeachTex", "BeachInk")
		.withVertexBinding(0, FILM_FORMAT)
		.withColorTargetStates(0, 2, () -> ColorTargetState.DEFAULT)
		.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN, true))
		.build();

	public static final RenderPipeline COMPOSITE = base("composite", SCREEN, "composite",
		"SceneColor", "SceneDepth", "WaterDepth", "G0", "G1", "G2", "ReflectionTex", "ExitTex", "RippleTex", "SurfaceTex", "LightmapTex", "SkyTex")
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	/** Brings back a shader pack's glass and particles in front of the water. */
	public static final RenderPipeline FRONT = base("front", SCREEN, "front", "SceneColor", "AllDepth", "WaterDepth", "G2", "FrontTex")
		.withColorTargetState(blend(BlendFunction.TRANSLUCENT))
		.build();

	public static final RenderPipeline SSR = base("ssr", SCREEN, "ssr", "SceneColor", "SceneDepth", "WaterDepth", "G0", "G2", "MirrorTex", "SolidTex", "SolidColor", "HistoryTex")
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	public static final RenderPipeline SOLID = base("solid", SCREEN, "solid", "SceneColor", "SceneDepth", "WaterDepth", "G0")
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	public static final RenderPipeline EXIT = base("exit", "surface", "exit", "RippleTex", "SurfaceTex", "OceanTex", "BeachTex", "BeachInk")
		.withVertexBinding(0, FACE_FORMAT)
		.withColorTargetState(blend(BlendFunction.MAX))
		.build();

	public static final RenderPipeline OCEAN = base("ocean", SCREEN, "ocean", "OceanOld")
		.withBindGroupLayout(BindGroupLayout.builder().withUniform("OceanStep", UniformType.UNIFORM_BUFFER).build())
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	/** The pattern of light the surface lets through, and the beams it makes under water. */
	public static final RenderPipeline SHAFTS = base("shafts", SCREEN, "shafts", "OceanOld")
		.withBindGroupLayout(BindGroupLayout.builder().withUniform("OceanStep", UniformType.UNIFORM_BUFFER).build())
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();
	public static final RenderPipeline RAYS = base("rays", SCREEN, "rays", "SceneDepth", "SurfaceTex", "ShaftTex")
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	private static RenderPipeline.Builder motes(String name) {
		return base(name, "motes", "motes", "ShaftTex", "SurfaceTex").withColorTargetState(blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
	}

	/** Drifting specks and bubbles, in the game and in the settings preview. */
	public static final RenderPipeline MOTES = motes("motes").withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)).build();
	public static final RenderPipeline PREVIEW_MOTES = motes("preview_motes").build();

	/** Raises the game's table of light levels while the camera is under water. */
	public static final RenderPipeline LIFT = RenderPipeline.builder()
		.withLocation(WaterAndStuff.id("pipeline/lift"))
		.withVertexShader("core/screentriangle")
		.withFragmentShader(WaterAndStuff.id("core/lift"))
		.withBindGroupLayout(BindGroupLayout.builder().withUniform("Lift", UniformType.UNIFORM_BUFFER).build())
		.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
		.withCull(false)
		.withColorTargetState(blend(BlendFunction.MAX))
		.build();

	/** The picture in the settings menu. Compiled when that menu first opens, so a fault here can never switch the water off. */
	public static final RenderPipeline PREVIEW = base("preview", SCREEN, "preview", "OceanTex", "BlockTex", "ShaftTex")
		.withBindGroupLayout(BindGroupLayout.builder().withUniform("Scene", UniformType.UNIFORM_BUFFER).build())
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();
	public static final RenderPassLayout PICTURE = RenderPassLayout.simple("Water & Stuff picture", GpuFormat.RGBA8_UNORM);

	public static boolean previewWorks() {
		try {
			return RenderSystem.getCompiledPipelineNullable(PREVIEW, PICTURE.subpass(0)) != null && RenderSystem.getCompiledPipelineNullable(PREVIEW_MOTES, PICTURE.subpass(0)) != null
				&& RenderSystem.getCompiledPipelineNullable(SHAFTS, HDR_ONLY.subpass(0)) != null;
		} catch (RuntimeException e) {
			WaterAndStuff.LOG.error("The settings preview could not be compiled", e);
			return false;
		}
	}

	private static final BindGroupLayout SIM_STEP = BindGroupLayout.builder().withUniform("SimStep", UniformType.UNIFORM_BUFFER).build();
	public static final RenderPipeline SIM = RenderPipeline.builder()
		.withLocation(WaterAndStuff.id("pipeline/sim"))
		.withVertexShader("core/screentriangle")
		.withFragmentShader(WaterAndStuff.id("core/sim"))
		.withBindGroupLayout(SIM_STEP)
		.withBindGroupLayout(samplers("RippleTex", "SurfaceTex"))
		.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
		.withCull(false)
		.withColorTargetState(ColorTargetState.DEFAULT)
		.build();

	private static final VertexFormat SPLAT_FORMAT = VertexFormat.builder(1)
		.addAttribute("SplatA", GpuFormat.RGBA32_FLOAT)
		.addAttribute("SplatB", GpuFormat.RGBA32_FLOAT)
		.build();
	public static final RenderPipeline SPLAT = RenderPipeline.builder()
		.withLocation(WaterAndStuff.id("pipeline/splat"))
		.withVertexShader(WaterAndStuff.id("core/splat"))
		.withFragmentShader(WaterAndStuff.id("core/splat"))
		.withVertexBinding(0, SPLAT_FORMAT)
		.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
		.withCull(false)
		.withColorTargetState(blend(BlendFunction.ADDITIVE))
		.build();

	private static final VertexFormat CROWN_FORMAT = VertexFormat.builder(1)
		.addAttribute("CrownA", GpuFormat.RGBA32_FLOAT)
		.addAttribute("CrownB", GpuFormat.RGBA32_FLOAT)
		.addAttribute("CrownC", GpuFormat.RGBA32_FLOAT)
		.build();
	private static final VertexFormat DROP_FORMAT = VertexFormat.builder(1)
		.addAttribute("DropA", GpuFormat.RGBA32_FLOAT)
		.addAttribute("DropB", GpuFormat.RGBA32_FLOAT)
		.addAttribute("DropC", GpuFormat.RGBA8_UNORM)
		.build();
	public static final RenderPipeline CROWN = base("crown", "crown", "crown", "LightmapTex")
		.withVertexBinding(0, CROWN_FORMAT)
		.withColorTargetState(blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
		.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
		.build();
	public static final RenderPipeline DROPLET = base("droplet", "droplet", "droplet", "LightmapTex")
		.withVertexBinding(0, DROP_FORMAT)
		.withColorTargetState(blend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
		.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
		.build();

	private record Use(RenderPipeline pipeline, RenderPassLayout layout) {
	}

	private static final List<Use> ALL = List.of(
		new Use(SURFACE, GBUFFER),
		new Use(FILM, GBUFFER),
		new Use(EXIT, EXIT_LAYOUT),
		new Use(OCEAN, HDR_ONLY),
		new Use(SHAFTS, HDR_ONLY),
		new Use(RAYS, HDR_ONLY),
		new Use(MOTES, RenderPassLayouts.COLOR_DEPTH),
		new Use(LIFT, RenderPassLayouts.COLOR_ONLY),
		new Use(SIM, HDR_ONLY),
		new Use(SPLAT, HDR_ONLY),
		new Use(SSR, HDR_ONLY),
		new Use(SOLID, HDR_ONLY),
		new Use(FRONT, RenderPassLayouts.COLOR_ONLY),
		new Use(CROWN, RenderPassLayouts.COLOR_DEPTH),
		new Use(DROPLET, RenderPassLayouts.COLOR_DEPTH),
		new Use(COMPOSITE, RenderPassLayouts.COLOR_ONLY)
	);

	private Pipelines() {
	}

	/** Compiles everything up front. Returns the name of the first pipeline that failed, or empty if all are good. */
	public static Optional<String> compileAll() {
		for (Use use : ALL) {
			CompiledRenderPipeline compiled;
			try {
				compiled = RenderSystem.getCompiledPipelineNullable(use.pipeline, use.layout.subpass(0));
			} catch (RuntimeException e) {
				WaterAndStuff.LOG.error("Pipeline {} threw while compiling", use.pipeline.getLocation(), e);
				return Optional.of(use.pipeline.getLocation().toString());
			}
			if (compiled == null) {
				return Optional.of(use.pipeline.getLocation().toString());
			}
		}
		return Optional.empty();
	}

	public static void bind(RenderPass pass, RenderPipeline pipeline) {
		pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
	}

	static ColorTargetState blend(BlendFunction f) {
		return new ColorTargetState(f);
	}
}
