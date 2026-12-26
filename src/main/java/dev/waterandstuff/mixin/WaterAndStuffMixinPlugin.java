package dev.waterandstuff.mixin;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Sodium builds and draws chunks its own way, so with it our hooks go into Sodium instead of into the game's chunk code. */
public final class WaterAndStuffMixinPlugin implements IMixinConfigPlugin {
	private static final Set<String> VANILLA_CHUNKS = Set.of("SectionCompilerMixin", "RenderSectionMixin", "ChunkSectionLayerMixin");
	private final boolean sodium = FabricLoader.getInstance().isModLoaded("sodium"), iris = FabricLoader.getInstance().isModLoaded("iris");

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		String name = mixinClassName.substring("dev.waterandstuff.mixin.".length());
		if (name.startsWith("sodium.")) {
			return sodium;
		}
		if (name.startsWith("iris.")) {
			return iris && sodium;
		}
		return !sodium || !VANILLA_CHUNKS.contains(name);
	}

	@Override public void onLoad(String mixinPackage) { }
	@Override public String getRefMapperConfig() { return null; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	@Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
}
