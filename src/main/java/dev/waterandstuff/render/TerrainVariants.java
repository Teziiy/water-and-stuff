package dev.waterandstuff.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.UniformType;
import dev.waterandstuff.WaterAndStuff;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * Lets us redraw vanilla's own terrain with a small twist: only the parts behind water (glass and ice under the
 * surface), or only the parts above the water plane (the mirrored camera). Vanilla builds its draw list as usual; while
 * {@link #mode} is set, the pipeline it asks for is swapped for a copy that uses our fragment shader.
 */
public final class TerrainVariants {
	public enum Mode { NONE, BEHIND, FRONT, MIRROR }

	/** Render thread only. */
	public static Mode mode = Mode.NONE;

	private static final BindGroupLayout BEHIND_LAYOUT = BindGroupLayout.builder().withUniform("WaterDepth", UniformType.COMBINED_IMAGE_SAMPLER).build();
	private static final BindGroupLayout MIRROR_LAYOUT = BindGroupLayout.builder().withUniform("Water", UniformType.UNIFORM_BUFFER).build();
	private static final Map<RenderPipeline, RenderPipeline> BEHIND = new IdentityHashMap<>(), FRONT = new IdentityHashMap<>(), MIRROR = new IdentityHashMap<>();

	private TerrainVariants() {
	}

	public static RenderPipeline swap(RenderPipeline vanilla) {
		return switch (mode) {
			case NONE -> vanilla;
			case BEHIND -> BEHIND.computeIfAbsent(vanilla, p -> copy(p, "behind", BEHIND_LAYOUT));
			case FRONT -> FRONT.computeIfAbsent(vanilla, p -> copy(p, "front", BEHIND_LAYOUT));
			case MIRROR -> MIRROR.computeIfAbsent(vanilla, p -> copy(p, "mirror", MIRROR_LAYOUT));
		};
	}

	private static RenderPipeline copy(RenderPipeline p, String name, BindGroupLayout extra) {
		boolean sodium = p.getLocation().getNamespace().equals("sodium");
		RenderPipeline.Builder b = RenderPipeline.builder()
			.withLocation(WaterAndStuff.id("pipeline/terrain_" + name + "/" + p.getLocation().getPath()))
			.withVertexShader(sodium ? Identifier.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque") : Identifier.withDefaultNamespace("core/terrain"))
			.withFragmentShader(WaterAndStuff.id(sodium ? "core/sodium_terrain" : "core/terrain"))
			.withPrimitiveTopology(p.getPrimitiveTopology())
			.withDepthStencilState(java.util.Optional.ofNullable(p.getDepthStencilState()))
			.withCull(!name.equals("mirror") && p.isCull()) // a mirror flips which way faces wind
			.withPolygonMode(p.getPolygonMode())
			.withBindGroupLayout(extra)
			.withShaderDefine("WATER_AND_STUFF_" + name.toUpperCase(java.util.Locale.ROOT));
		if (sodium) {
			b.withPushConstantSize(p.pushConstantSize());
		}
		p.getBindGroupLayouts().forEach(b::withBindGroupLayout);
		p.getShaderDefines().values().forEach((k, v) -> {
			try {
				b.withShaderDefine(k, Integer.parseInt(v));
			} catch (NumberFormatException e) {
				b.withShaderDefine(k, Float.parseFloat(v));
			}
		});
		p.getShaderDefines().flags().forEach(b::withShaderDefine);
		List<VertexFormat> formats = p.getVertexFormatBindings();
		for (int i = 0; i < formats.size(); i++) {
			if (formats.get(i) != null) {
				b.withVertexBinding(i, formats.get(i));
			}
		}
		List<ColorTargetState> colors = p.getColorTargetStates();
		for (int i = 0; i < colors.size(); i++) {
			b.withColorTargetState(i, colors.get(i));
		}
		return b.build();
	}
}
