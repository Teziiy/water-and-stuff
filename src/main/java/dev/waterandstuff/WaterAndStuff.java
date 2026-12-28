package dev.waterandstuff;

import dev.waterandstuff.compat.IrisWaves;
import dev.waterandstuff.compat.MovingIcon;
import dev.waterandstuff.compat.SodiumWater;
import dev.waterandstuff.render.Pipelines;
import dev.waterandstuff.render.SplitRenderPass;
import dev.waterandstuff.render.WaterRenderer;
import dev.waterandstuff.ui.DebugOverlay;
import dev.waterandstuff.ui.WaterCommand;
import java.util.Optional;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WaterAndStuff implements ClientModInitializer {
	public static final String ID = "water-and-stuff";
	public static final Logger LOG = LoggerFactory.getLogger("Water & Stuff");

	/** Installed next to us. Sodium builds the chunks then, and Iris may hand the water to a shader pack. */
	public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium"), IRIS = SODIUM && FabricLoader.getInstance().isModLoaded("iris");

	private static Config config;
	private static final WaterRenderer RENDERER = new WaterRenderer();
	/** Why the new water is switched off, or null when it may run. */
	private static volatile @Nullable String blockedReason;
	private static boolean pipelinesChecked, checked, told;
	/** Read by chunk worker threads: true means "collect water for us", false means "leave it to vanilla". */
	private static volatile boolean active;
	/** A shader pack draws the water and we give it our waves and colour. */
	private static boolean packed;
	/** A shader pack draws everything but the water, and we lay ours over its picture. */
	private static boolean overPack;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	public static Config config() {
		return config;
	}

	public static WaterRenderer renderer() {
		return RENDERER;
	}

	public static boolean active() {
		return active;
	}

	/** Whether a shader pack draws the water, with our waves in it. {@link #active} is false then. */
	public static boolean packed() {
		return packed;
	}

	/** Whether we draw our own water over the finished picture of a shader pack. */
	public static boolean overPack() {
		return overPack;
	}

	public static boolean packInUse() {
		return IRIS && IrisWaves.packInUse();
	}

	/** True once all shaders have proved to work. */
	public static boolean ready() {
		return active && pipelinesChecked;
	}

	public static @Nullable String blockedReason() {
		return blockedReason;
	}

	@Override
	public void onInitializeClient() {
		config = Config.load();
		active = config.enabled;
		WaterCommand.register();
		HudElementRegistry.addLast(id("debug"), DebugOverlay::draw);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (blockedReason != null && !told && mc.player != null) {
				told = true;
				mc.player.sendSystemMessage(Component.translatable("water-and-stuff.blocked", blockedReason));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			refresh();
			RENDERER.tick(mc);
		});
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			ClientTickEvents.END_CLIENT_TICK.register(MovingIcon::tick);
		}
		// OIT off: pause vanilla's single pass just before see-through terrain. OIT on: its solid pass has already closed.
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(ctx -> {
			if (active && !overPack && ctx.oitStage() == null && ctx.renderPass() instanceof SplitRenderPass split) {
				split.interrupt(() -> draw(ctx.levelRenderer(), ctx.levelState()));
			}
		});
		LevelRenderEvents.AFTER_RENDER_PASS.register(ctx -> {
			if (active && !overPack && ctx.gameRenderer().useImprovedTransparency()) {
				draw(ctx.levelRenderer(), ctx.levelState());
			}
		});
	}

	private static void draw(net.minecraft.client.renderer.LevelRenderer renderer, net.minecraft.client.renderer.state.level.LevelRenderState state) {
		try {
			if (!pipelinesChecked) {
				pipelinesChecked = true;
				Optional<String> failed = Pipelines.compileAll();
				if (failed.isPresent()) {
					block("shader " + failed.get() + " failed to compile, see the log");
					return;
				}
			}
			RENDERER.render(renderer, state);
		} catch (RuntimeException | LinkageError e) {
			LOG.error("Water rendering failed", e);
			block("water rendering failed, see the log");
		}
	}

	/** The pack has drawn everything solid; the rest of its frame follows. */
	public static void packSolidDone() {
		if (active && overPack) {
			try {
				RENDERER.keepSolid();
			} catch (RuntimeException | LinkageError e) {
				LOG.error("Water rendering failed", e);
				block("water rendering failed, see the log");
			}
		}
	}

	/** The pack's picture is finished. */
	public static void packDone() {
		if (active && overPack && RENDERER.solidKept()) {
			Minecraft mc = Minecraft.getInstance();
			draw(mc.levelRenderer, mc.gameRenderer.gameRenderState().levelRenderState);
		}
	}

	/** Permanently (until restart) falls back to vanilla water and says why. */
	public static void block(String reason) {
		blockedReason = reason;
		LOG.error("Falling back to vanilla water: {}", reason);
		packed = overPack = false;
		setActive(false);
	}

	public static void setEnabled(boolean on) {
		config.enabled = on;
		refresh();
	}

	/** Works out who draws the water right now: we do, a shader pack does, or it is plain vanilla water. */
	public static void refresh() {
		if (!checked && Minecraft.getInstance().level != null) {
			checked = true;
			if (SODIUM && !SodiumWater.fits()) {
				block("this version of Sodium works differently from the ones it knows");
			}
		}
		boolean on = config.enabled && blockedReason == null, pack = packInUse(), theirs = pack && (config.packStyle || !IrisWaves.letsUsDraw());
		packed = on && theirs;
		overPack = pack && on && !theirs;
		setActive(on && !theirs);
	}

	/** Has one chunk section built again. */
	public static void rebuild(long node) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			mc.levelExtractor.setSectionDirty(SectionPos.x(node), SectionPos.y(node), SectionPos.z(node));
		}
	}

	private static void setActive(boolean on) {
		if (active == on) {
			return;
		}
		active = on;
		RENDERER.meshes.waterSections().forEach(WaterAndStuff::rebuild);
	}

}
