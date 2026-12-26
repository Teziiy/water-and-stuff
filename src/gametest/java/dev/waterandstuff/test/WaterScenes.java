package dev.waterandstuff.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.Config;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Builds the test world, then runs a small text script of camera moves, settings and screenshots (-Pscene=file). */
public class WaterScenes implements FabricClientGameTest {
	private static final Map<String, String> SHOTS = new HashMap<>();

	static {
		// name -> eye x y z yaw pitch
		SHOTS.put("pool", "0 -45.5 21 180 24");
		SHOTS.put("low", "3 -48.4 19 176 6");
		SHOTS.put("down", "2 -43 6 180 74");
		SHOTS.put("shore", "11 -47.2 15 150 34");
		SHOTS.put("fall", "5 -46.5 -8 158 6");
		SHOTS.put("under", "0 -52.6 9 180 4");
		SHOTS.put("up", "0 -53.5 4 180 -52");
		SHOTS.put("rig", "72 -55 14 180 26");
		SHOTS.put("rig2", "88 -55 12 180 28");
		SHOTS.put("tank", "64 -58.2 6.5 180 4");
		SHOTS.put("sea", "10 -39 120 -25 9");
		SHOTS.put("seahigh", "0 -26 100 0 32");
		SHOTS.put("beach", "0 -41.4 63 0 14");
		SHOTS.put("crest", "10 -42.6 130 60 6");
		SHOTS.put("west", "80 -40 150 90 3");
		SHOTS.put("deep", "0 -52 120 20 -6");
		SHOTS.put("land", "0 -45 40 0 -10");
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		String tag = System.getProperty("water-and-stuff.tag", "run");
		boolean oit = Boolean.getBoolean("water-and-stuff.oit");
		ctx.runOnClient(mc -> {
			mc.options.improvedTransparency().set(oit);
			mc.options.renderDistance().set(12);
			mc.options.simulationDistance().set(8);
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
			System.out.println("[scene] backend=" + RenderSystem.getDevice().getDeviceInfo().backendName() + " oit=" + oit);
		});
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.START_MAIN.register(c -> FRAMES.incrementAndGet());
		String script;
		try {
			script = Files.readString(Path.of(System.getProperty("water-and-stuff.scene")));
		} catch (Exception e) {
			throw new RuntimeException("No scene script", e);
		}
		boolean natural = Boolean.getBoolean("water-and-stuff.natural");
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(!natural).adjustSettings(c -> {
			if (natural && System.getProperty("water-and-stuff.seed") != null) c.setSeed(System.getProperty("water-and-stuff.seed"));
		}).create()) {
			var server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("time set 4500");
			server.runCommand("weather clear");
			server.runCommand("gamerule max_block_modifications 10000000");
			if (natural) {
				// A real generated world: go to the nearest ocean, then "at ocean dx y dz yaw pitch" moves relative to it.
				server.runOnServer(s -> {
					var found = s.overworld().findClosestBiome3d(h -> h.is(Boolean.getBoolean("water-and-stuff.beach") ? net.minecraft.tags.BiomeTags.IS_BEACH : net.minecraft.tags.BiomeTags.IS_OCEAN), new net.minecraft.core.BlockPos(0, 62, 0), 6400, 32, 64);
					OCEAN[0] = found == null ? 0 : found.getFirst().getX();
					OCEAN[1] = found == null ? 0 : found.getFirst().getZ();
					System.out.println("[scene] ocean at " + OCEAN[0] + " " + OCEAN[1] + " seed " + s.overworld().getSeed());
				});
			} else {
			server.runOnServer(s -> SceneBuilder.build(s.overworld()));
			server.runCommand("fillbiome -96 -63 72 96 -40 239 " + System.getProperty("water-and-stuff.sea", "minecraft:ocean"));
			}
			ctx.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
			server.runCommand("tp @a 0 -44 21 180 24");
			ctx.waitTicks(160);
			for (String line : script.split("\\R")) {
				line = line.strip();
				if (line.isEmpty() || line.startsWith("#")) {
					continue;
				}
				String[] a = line.split("\\s+", 2);
				String arg = a.length > 1 ? a[1] : "";
				if (Film.prepare(a[0], arg)) {
					continue;
				}
				switch (a[0]) {
					case "film" -> Film.shoot(ctx, server, arg);
					case "fov" -> ctx.runOnClient(mc -> mc.options.fov().set(Integer.parseInt(arg)));
					case "view" -> ctx.runOnClient(mc -> mc.options.renderDistance().set(Integer.parseInt(arg)));
					// scout BIOME [x z], then "look NAME" takes a picture from each side
					case "scout" -> {
						String[] p = arg.split(" ");
						server.runOnServer(s -> Film.scout(s.overworld(), p[0], p.length > 1 ? Integer.parseInt(p[1]) : 0, p.length > 1 ? Integer.parseInt(p[2]) : 0));
						server.runCommand("tp @a " + Film.BASE[0] + " " + (Film.BASE[1] + 9) + " " + Film.BASE[2]);
						ctx.waitTicks(150);
					}
					case "map" -> {
						String[] p = arg.split(" ");
						server.runOnServer(s -> Film.map(s.overworld(), Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
					}
					case "look" -> {
						for (int i = 0; i < 4; i++) {
							server.runCommand("tp @a " + Film.BASE[0] + " " + (Film.BASE[1] + 9) + " " + Film.BASE[2] + " " + (i * 90 + 45) + " 16");
							ctx.waitTicks(14);
							ctx.takeScreenshot(tag + "_" + arg + i);
						}
					}
					case "at" -> {
						String[] p = SHOTS.getOrDefault(arg, arg).split(" ");
						if (p[0].equals("ocean")) {
							p = new String[] {"" + (OCEAN[0] + Integer.parseInt(p[1])), p[2], "" + (OCEAN[1] + Integer.parseInt(p[3])), p[4], p[5]};
						}
						server.runCommand("tp @a " + p[0] + " " + (Double.parseDouble(p[1]) - 1.62) + " " + p[2] + " " + p[3] + " " + p[4]);
						ctx.waitTicks(12);
					}
					case "wait" -> ctx.waitTicks(Integer.parseInt(arg));
					case "shot" -> ctx.takeScreenshot(tag + "_" + arg);
					case "cmd" -> server.runCommand(arg);
					case "on", "off" -> {
						ctx.runOnClient(mc -> WaterAndStuff.setEnabled(a[0].equals("on")));
						ctx.waitTicks(20);
					}
					case "screen" -> {
						ctx.runOnClient(mc -> mc.gui.setScreen(arg.equals("close") ? null : new dev.waterandstuff.ui.SettingsScreen(null)));
						ctx.waitTicks(5);
					}
					// Mouse input in menu coordinates: click x y, double x y, drag x y x2 y2, hover x y; and the window size.
					case "click", "double", "drag", "hover", "press" -> {
						String[] p = arg.split(" ");
						double scale = ctx.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
						ctx.getInput().setCursorPos(Double.parseDouble(p[0]) * scale, Double.parseDouble(p[1]) * scale);
						ctx.waitTicks(1);
						if (a[0].equals("hover")) break;
						if (a[0].equals("drag") || a[0].equals("press")) {
							ctx.getInput().holdMouse(1);
							ctx.waitTicks(1);
							if (a[0].equals("press")) break;
							ctx.getInput().setCursorPos(Double.parseDouble(p[2]) * scale, Double.parseDouble(p[3]) * scale);
							ctx.waitTicks(1);
							ctx.getInput().releaseMouse(1);
						} else {
							ctx.getInput().pressMouse(1);
							if (a[0].equals("double")) ctx.getInput().pressMouse(1);
						}
						ctx.waitTicks(2);
					}
					case "lift" -> ctx.getInput().releaseMouse(1);
					case "type" -> ctx.getInput().typeChars(arg);
					case "key" -> { ctx.getInput().pressKey(Integer.parseInt(arg)); ctx.waitTicks(2); }
					case "wheel" -> { ctx.getInput().scroll(Double.parseDouble(arg)); ctx.waitTicks(2); }
					case "window" -> { ctx.getInput().resizeWindow(Integer.parseInt(arg.split(" ")[0]), Integer.parseInt(arg.split(" ")[1])); ctx.waitTicks(5); }
					case "gui" -> { ctx.runOnClient(mc -> { mc.options.guiScale().set(Integer.parseInt(arg)); mc.resizeGui(); }); ctx.waitTicks(3); }
					case "print" -> ctx.runOnClient(mc -> {
						StringBuilder s = new StringBuilder("[scene] cfg");
						for (String n : arg.split(" ")) {
							try {
								Object v = Config.class.getField(n).get(WaterAndStuff.config());
								s.append(' ').append(n).append('=').append(n.equals("color") ? String.format("#%06X", (Integer) v) : v);
							} catch (ReflectiveOperationException e) {
								throw new RuntimeException(e);
							}
						}
						System.out.println(s + " screen=" + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()) + " gui=" + mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight());
					});
					// One number for every block, block entity and other entity around the player, as the server and as the client knows them.
					case "world" -> {
						var at = ctx.computeOnClient(mc -> mc.player.chunkPosition());
						String s = server.computeOnServer(sv -> fingerprint(sv.overworld(), at, sv.overworld().getAllEntities()));
						String c = ctx.computeOnClient(mc -> fingerprint(mc.level, at, mc.level.entitiesForRendering()));
						System.out.println("[scene] world " + arg + " server " + s + " client " + c);
						System.out.println("[scene] world " + arg + " changed since last time: " + server.computeOnServer(sv -> changes(sv.overworld(), at)));
					}
					// Shader pack on or off while playing, through Iris itself.
					case "pack" -> {
						ctx.runOnClient(mc -> {
							try {
								Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
								Object config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
								Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, arg.equals("on"));
							} catch (ReflectiveOperationException e) {
								throw new RuntimeException(e);
							}
						});
						ctx.waitTicks(60);
					}
					// Types into the real chat box and presses Enter, then says which screen that led to.
					case "say" -> {
						ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen(arg, false)));
						ctx.waitTicks(3);
						ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
						ctx.waitTicks(5);
						ctx.runOnClient(mc -> System.out.println("[scene] after " + arg + ": " + mc.gui.screen()));
					}
					// Mod Menu's list, or our settings the way its button opens them.
					case "modmenu" -> {
						ctx.runOnClient(mc -> {
							try {
								var list = (net.minecraft.client.gui.screens.Screen) Class.forName("com.terraformersmc.modmenu.api.ModMenuApi").getMethod("createModsScreen", net.minecraft.client.gui.screens.Screen.class).invoke(null, (Object) null);
								mc.gui.setScreen(arg.equals("list") ? list : (net.minecraft.client.gui.screens.Screen) Class.forName("com.terraformersmc.modmenu.ModMenu").getMethod("getConfigScreen", String.class, net.minecraft.client.gui.screens.Screen.class).invoke(null, WaterAndStuff.ID, list));
							} catch (ReflectiveOperationException e) {
								throw new RuntimeException(e);
							}
							System.out.println("[scene] modmenu " + arg + ": " + mc.gui.screen());
						});
						ctx.waitTicks(10);
					}
					case "where" -> ctx.runOnClient(mc -> System.out.println("[scene] " + arg + ": " + mc.gui.screen()));
					case "state" -> ctx.runOnClient(mc -> System.out.println("[scene] state active=" + WaterAndStuff.active() + " packed=" + WaterAndStuff.packed() + " sections=" + WaterAndStuff.renderer().meshes.size()
						+ " wet=" + WaterAndStuff.renderer().meshes.waterSections().size() + " sea=" + WaterAndStuff.renderer().meshes.anyPackedSea()));
					case "hud" -> ctx.runOnClient(mc -> mc.gui.hud.toggle());
					case "bench" -> bench(ctx, tag, arg);
					case "info" -> ctx.runOnClient(mc -> System.out.println("[scene] " + WaterAndStuff.renderer().debugInfo()));
					case "biomes" -> {
						// Compares the biome the server knows with the one the client sees, along the four directions.
						server.runOnServer(s -> biomes("server", s.overworld()));
						ctx.runOnClient(mc -> biomes("client", mc.level));
					}
					case "hold" -> ctx.getInput().holdKey(o -> o.keyJump);
					case "release" -> ctx.getInput().releaseKey(o -> o.keyJump);
					// How calm the sea is made around the player, tick by tick, next to whether the game says they are in water.
					case "calm" -> {
						StringBuilder s = new StringBuilder("[scene] calm");
						for (int i = 0; i < Integer.parseInt(arg); i++) {
							ctx.waitTicks(1);
							ctx.runOnClient(mc -> s.append(String.format(" %s%.2f", mc.player.isInWater() ? "w" : "a", WaterAndStuff.renderer().calmest())));
						}
						System.out.println(s);
					}
					case "cfg" -> ctx.runOnClient(mc -> set(arg));
					default -> throw new IllegalArgumentException(line);
				}
				ctx.runOnClient(mc -> {
					if (WaterAndStuff.blockedReason() != null && !Boolean.getBoolean("water-and-stuff.expectBlocked")) {
						throw new AssertionError("Water & Stuff fell back: " + WaterAndStuff.blockedReason());
					}
				});
			}
			ctx.runOnClient(mc -> System.out.println("[scene] sections=" + WaterAndStuff.renderer().meshes.size() + " drawn=" + WaterAndStuff.renderer().drawnSections + " faces=" + WaterAndStuff.renderer().drawnFaces));
		}
	}

	/** Averages over five seconds after a one-second warm-up. Prints whole-frame time and our own GPU timers. */
	private static void bench(ClientGameTestContext ctx, String tag, String name) {
		ctx.waitTicks(20);
		long[] start = new long[2];
		ctx.runOnClient(mc -> {
			start[0] = System.nanoTime();
			start[1] = FRAMES.get();
			if (WaterAndStuff.renderer().timers() != null) {
				WaterAndStuff.renderer().timers().resetAverage();
			}
		});
		ctx.waitTicks(100);
		ctx.runOnClient(mc -> {
			double ms = (System.nanoTime() - start[0]) / 1e6 / Math.max(1, FRAMES.get() - start[1]);
			StringBuilder s = new StringBuilder(String.format("[bench] %s %s frame=%.3fms (%.0f fps)", tag, name, ms, 1000 / ms));
			var t = WaterAndStuff.renderer().timers();
			if (WaterAndStuff.active() && t != null) {
				for (var p : dev.waterandstuff.render.GpuTimers.Pass.values()) {
					s.append(String.format(" %s=%.3f", p.name().toLowerCase(), t.averageMs(p)));
				}
				s.append(" samples=").append(t.samples());
			}
			System.out.println(s);
		});
	}

	private static String fingerprint(net.minecraft.world.level.Level level, net.minecraft.world.level.ChunkPos at, Iterable<net.minecraft.world.entity.Entity> all) {
		long hash = 0;
		int blocks = 0, extras = 0, entities = 0;
		var p = new net.minecraft.core.BlockPos.MutableBlockPos();
		for (int cx = at.x() - 5; cx <= at.x() + 5; cx++) {
			for (int cz = at.z() - 5; cz <= at.z() + 5; cz++) {
				var chunk = level.getChunk(cx, cz);
				extras += chunk.getBlockEntities().size();
				for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
					for (int i = 0; i < 256; i++) {
						var b = chunk.getBlockState(p.set((cx << 4) + (i & 15), y, (cz << 4) + (i >> 4)));
						hash = hash * 1000003 + net.minecraft.world.level.block.Block.getId(b);
						if (!b.isAir()) blocks++;
					}
				}
			}
		}
		for (var e : all) {
			if (!(e instanceof net.minecraft.world.entity.player.Player)) entities++;
		}
		return String.format("%016x blocks=%d blockentities=%d entities=%d", hash, blocks, extras, entities);
	}

	private static final Map<Long, Integer> SEEN = new HashMap<>();

	/** Which blocks differ from the last call, by kind, with one place each. */
	private static String changes(net.minecraft.world.level.Level level, net.minecraft.world.level.ChunkPos at) {
		var kinds = new java.util.TreeMap<String, Integer>();
		boolean first = SEEN.isEmpty();
		var p = new net.minecraft.core.BlockPos.MutableBlockPos();
		for (int x = (at.x() - 5) << 4; x < (at.x() + 6) << 4; x++) {
			for (int z = (at.z() - 5) << 4; z < (at.z() + 6) << 4; z++) {
				var chunk = level.getChunk(x >> 4, z >> 4);
				for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
					int now = net.minecraft.world.level.block.Block.getId(chunk.getBlockState(p.set(x, y, z)));
					Integer old = now == 0 && first ? null : SEEN.put(p.asLong(), now);
					if (!first && (old == null ? 0 : old) != now) {
						kinds.merge(name(old == null ? 0 : old) + " -> " + name(now), 1, Integer::sum);
					}
				}
			}
		}
		return first ? "first look" : kinds.isEmpty() ? "nothing" : kinds.toString();
	}

	private static String name(int id) {
		return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(net.minecraft.world.level.block.Block.stateById(id).getBlock()).getPath();
	}

	private static void biomes(String who, net.minecraft.world.level.Level level) {
		for (int d = 0; d < 4; d++) {
			StringBuilder s = new StringBuilder("[scene] " + who + " dir" + d);
			for (int r = 0; r <= 160; r += 32) {
				var p = new net.minecraft.core.BlockPos(OCEAN[0] + (d == 1 ? -r : d == 3 ? r : 0), 62, OCEAN[1] + (d == 0 ? r : d == 2 ? -r : 0));
				var b = level.getBiome(p);
				s.append(' ').append(b.unwrapKey().map(k -> k.identifier().getPath()).orElse("?")).append(b.is(net.minecraft.tags.BiomeTags.IS_OCEAN) ? "+" : "-");
			}
			System.out.println(s);
		}
	}

	private static final int[] OCEAN = new int[2];
	private static final java.util.concurrent.atomic.AtomicLong FRAMES = new java.util.concurrent.atomic.AtomicLong();

	static void set(String arg) {
		String[] kv = arg.split("\\s+");
		Config c = WaterAndStuff.config();
		try {
			if (kv[0].equals("preset")) {
				c.apply(Config.Preset.valueOf(kv[1]));
				return;
			}
			if (kv[0].equals("effects")) {
				for (String n : new String[] {"transmission", "absorption", "refraction", "reflections", "fresnel", "specular", "waves", "ripples", "normals", "caustics", "meniscus", "spray", "underwater"}) {
					Config.class.getField(n).setBoolean(c, Boolean.parseBoolean(kv[1]));
				}
				return;
			}
			Field f = Config.class.getField(kv[0]);
			if (f.getType() == boolean.class) f.setBoolean(c, Boolean.parseBoolean(kv[1]));
			else if (f.getType() == int.class) f.setInt(c, Integer.parseInt(kv[1]));
			else f.setFloat(c, Float.parseFloat(kv[1]));
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}
}
