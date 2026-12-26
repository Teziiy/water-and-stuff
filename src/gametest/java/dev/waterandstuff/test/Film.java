package dev.waterandstuff.test;

import dev.waterandstuff.WaterAndStuff;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Records real footage: camera and actors follow smooth paths, and the game, the water and the shader pack all move on by
 * exactly one step per picture, however long that picture takes to draw. So a clip plays back at its true speed.
 */
public final class Film {
	/** Whether the clocks below replace the normal ones, and what they hand out next, in seconds. */
	public static volatile boolean rolling;
	private static float water, pack;

	private record Move(String tag, int from, int to, List<double[]> path) {
	}

	private record Cue(int tick, String command) {
	}

	private static final List<Move> MOVES = new ArrayList<>();
	private static final List<Cue> CUES = new ArrayList<>();
	/** "sweep FIELD V1 V2 ..." slides a setting through these values during the clip. */
	private static final List<String[]> SWEEPS = new ArrayList<>();
	private static double[] sun;
	static final double[] BASE = new double[3];

	private Film() {
	}

	public static float takeWater() {
		float t = water;
		water = 0;
		return t;
	}

	public static float takePack() {
		float t = pack;
		pack = 0;
		return t;
	}

	/** Numbers may start with ~ to count from the scouted place. */
	private static List<double[]> path(String s) {
		List<double[]> all = new ArrayList<>();
		for (String point : s.split("\\|")) {
			String[] n = point.strip().split("\\s+");
			double[] p = new double[n.length];
			for (int i = 0; i < n.length; i++) {
				p[i] = n[i].startsWith("~") ? BASE[i] + (n[i].length() > 1 ? Double.parseDouble(n[i].substring(1)) : 0) : Double.parseDouble(n[i]);
			}
			all.add(p);
		}
		return all;
	}

	/** A smooth curve through all points; t runs from 0 to 1. */
	private static double[] at(List<double[]> p, double t) {
		if (p.size() == 1) return p.getFirst();
		double x = Math.clamp(t, 0, 1) * (p.size() - 1);
		int i = Math.min((int) x, p.size() - 2);
		double f = x - i;
		double[] a = p.get(Math.max(i - 1, 0)), b = p.get(i), c = p.get(i + 1), d = p.get(Math.min(i + 2, p.size() - 1)), r = new double[b.length];
		for (int k = 0; k < r.length; k++) {
			r[k] = 0.5 * (2 * b[k] + (c[k] - a[k]) * f + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * f * f + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * f * f * f);
		}
		return r;
	}

	/** Script commands that only prepare the next clip. Returns false for anything else. */
	static boolean prepare(String command, String arg) {
		String[] a = arg.split("\\s+", command.equals("walk") ? 4 : 2);
		switch (command) {
			case "walk" -> MOVES.add(new Move(a[0], Integer.parseInt(a[1]), Integer.parseInt(a[2]), path(a[3])));
			case "cue" -> CUES.add(new Cue(Integer.parseInt(a[0]), a[1]));
			case "sweep" -> SWEEPS.add(arg.split("\\s+"));
			case "sun" -> sun = new double[] {Double.parseDouble(a[0]), Double.parseDouble(a[1])};
			case "base" -> {
				double[] p = path(arg).getFirst();
				System.arraycopy(p, 0, BASE, 0, 3);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/**
	 * Where the moving entities are at the start and the end of this tick. The game sends other entities' places only every few
	 * ticks, so on screen they would start and stop; a real player's own steps are smooth, and these are made smooth the same way.
	 */
	private static final java.util.Map<Integer, double[]> STEPS = new java.util.concurrent.ConcurrentHashMap<>();
	private static boolean hooked;

	private static void hook() {
		if (hooked) return;
		hooked = true;
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_LEVEL_TICK.register(level -> STEPS.forEach((id, p) -> {
			Entity e = level.getEntity(id);
			if (e == null) return;
			e.setPos(p[3], p[4], p[5]);
			e.xo = e.xOld = p[0];
			e.yo = e.yOld = p[1];
			e.zo = e.zOld = p[2];
			for (Entity rider : e.getPassengers()) {
				e.positionRider(rider);
				rider.xo = rider.xOld = rider.getX() - p[3] + p[0];
				rider.yo = rider.yOld = rider.getY() - p[4] + p[1];
				rider.zo = rider.zOld = rider.getZ() - p[5] + p[2];
			}
		}));
	}

	/** film NAME TICKS PICTURES_PER_TICK x y z yaw pitch | x y z yaw pitch ... */
	static void shoot(ClientGameTestContext ctx, TestServerContext server, String arg) {
		String[] a = arg.split("\\s+", 4);
		int ticks = Integer.parseInt(a[1]), parts = Integer.parseInt(a[2]);
		List<double[]> camera = path(a[3]);
		place(ctx, camera, 0, 0);
		ctx.waitTicks(30);
		hook();
		rolling = true;
		for (int t = -12; t < ticks; t++) { // a short run-up, so nothing starts from a standstill
			final int now = t;
			STEPS.clear();
			server.runOnServer(s -> {
				for (Move m : MOVES) {
					if (now < m.from || now > m.to) continue;
					double[] p = at(m.path, (now - m.from) / (double) Math.max(1, m.to - m.from)), q = at(m.path, (now + 1 - m.from) / (double) Math.max(1, m.to - m.from));
					for (Entity e : s.overworld().getAllEntities()) {
						if (!e.entityTags().contains(m.tag)) continue;
						double dx = q[0] - p[0], dz = q[2] - p[2];
						if (dx * dx + dz * dz > 1e-6) {
							float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
							e.setYRot(yaw);
							e.setYHeadRot(yaw);
							e.setYBodyRot(yaw);
						}
						e.setPos(p[0], p[1], p[2]);
						e.setDeltaMovement(Vec3.ZERO);
						e.needsSync = true;
						STEPS.put(e.getId(), new double[] {p[0], p[1], p[2], q[0], q[1], q[2]});
					}
				}
			});
			for (Cue c : CUES) {
				if (c.tick != t) continue;
				String[] w = c.command.split(" ");
				switch (w[0]) { // the mouse and settings, or else a game command
					case "@mouse" -> {
						double scale = ctx.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
						ctx.getInput().setCursorPos(Double.parseDouble(w[1]) * scale, Double.parseDouble(w[2]) * scale);
					}
					case "@hold" -> ctx.getInput().holdMouse(1);
					case "@lift" -> ctx.getInput().releaseMouse(1);
					case "@cfg" -> ctx.runOnClient(mc -> WaterScenes.set(w[1] + " " + w[2]));
					default -> server.runCommand(c.command);
				}
			}
			for (String[] w : SWEEPS) {
				double f = Math.clamp(t / (ticks - 1.0), 0, 1) * (w.length - 2);
				int i = Math.min((int) f, w.length - 3);
				String v = blend(w[0], w[1 + i], w[2 + i], f - i);
				ctx.runOnClient(mc -> WaterScenes.set(w[0] + " " + v));
			}
			if (sun != null) server.runCommand("time set " + Math.round(sun[0] + (sun[1] - sun[0]) * Math.max(t, 0) / ticks));
			place(ctx, camera, Math.max(t, 0) / (double) ticks, Math.max(t + 1, 0) / (double) ticks);
			ctx.waitTick();
			place(ctx, camera, Math.max(t, 0) / (double) ticks, Math.max(t + 1, 0) / (double) ticks);
			if (t % 20 == 0) ctx.runOnClient(mc -> System.out.println("[film] " + dev.waterandstuff.WaterAndStuff.renderer().debugInfo()));
			for (int k = 0; k < parts; k++) {
				water = pack = 0.05F / parts;
				if (t >= 0) {
					ctx.takeScreenshot(TestScreenshotOptions.of(String.format("film_%s_%04d", a[0], t * parts + k)).disableCounterPrefix().withDeltaTicks((float) k / parts));
				} else {
					ctx.takeScreenshot(TestScreenshotOptions.of("warmup").disableCounterPrefix().withDeltaTicks((float) k / parts));
				}
			}
		}
		rolling = false;
		MOVES.clear();
		STEPS.clear();
		CUES.clear();
		SWEEPS.clear();
		sun = null;
		System.out.println("[scene] filmed " + a[0]);
	}

	/** A setting part-way between two values; colours (RRGGBB) are blended by channel. */
	private static String blend(String field, String from, String to, double f) {
		if (!field.equals("color")) return "" + (Double.parseDouble(from) + (Double.parseDouble(to) - Double.parseDouble(from)) * f);
		int a = Integer.parseInt(from, 16), b = Integer.parseInt(to, 16), c = 0;
		for (int s = 16; s >= 0; s -= 8) {
			c |= (int) Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * f) << s;
		}
		return "" + c;
	}

	private static void place(ClientGameTestContext ctx, List<double[]> camera, double t0, double t1) {
		ctx.runOnClient((Minecraft mc) -> {
			double[] p = at(camera, t0), q = at(camera, t1);
			var player = mc.player;
			double eye = player.getEyeHeight();
			player.setPos(q[0], q[1] - eye, q[2]);
			player.setDeltaMovement(Vec3.ZERO);
			player.xo = player.xOld = p[0];
			player.yo = player.yOld = p[1] - eye;
			player.zo = player.zOld = p[2];
			player.setYRot((float) q[3]);
			player.setXRot((float) q[4]);
			player.yRotO = (float) p[3];
			player.xRotO = (float) p[4];
			player.setYHeadRot((float) q[3]);
			player.yHeadRotO = (float) p[3];
		});
	}

	/** Finds a biome, then the nearest shore at sea level in it, and makes that the base for ~ numbers. */
	static void scout(ServerLevel level, String biome, int fromX, int fromZ) {
		var key = ResourceKey.create(Registries.BIOME, Identifier.parse(biome));
		var found = level.findClosestBiome3d(h -> h.is(key), new BlockPos(fromX, 62, fromZ), 6400, 32, 64);
		if (found == null) {
			System.out.println("[scene] scout " + biome + ": none");
			return;
		}
		BlockPos at = found.getFirst(), best = null;
		double near = 1e9;
		for (int x = -80; x <= 80; x += 2) {
			for (int z = -80; z <= 80; z += 2) {
				int wx = at.getX() + x, wz = at.getZ() + z;
				level.getChunk(wx >> 4, wz >> 4);
				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
				if (!level.getBlockState(new BlockPos(wx, top, wz)).is(Blocks.WATER) || x * x + z * z > near) continue;
				if (level.getHeight(Heightmap.Types.WORLD_SURFACE, wx + 2, wz) - 1 != top || level.getHeight(Heightmap.Types.OCEAN_FLOOR, wx, wz) > top - 1) {
					near = x * x + z * z;
					best = new BlockPos(wx, top + 1, wz);
				}
			}
		}
		if (best == null) best = at.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()));
		BASE[0] = best.getX();
		BASE[1] = best.getY();
		BASE[2] = best.getZ();
		System.out.println("[scene] scout " + biome + ": " + best.toShortString() + (near < 1e9 ? " by water" : " no water"));
	}

	/** Prints heights around a place: number = blocks above the sea, letters = water of that depth (a = 1), T = under trees. */
	static void map(ServerLevel level, int cx, int cz, int half, int step) {
		for (int z = cz - half; z <= cz + half; z += step) {
			StringBuilder line = new StringBuilder(String.format("[map] %6d ", z));
			for (int x = cx - half; x <= cx + half; x += step) {
				level.getChunk(x >> 4, z >> 4);
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
				boolean tree = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1 > top;
				line.append(level.getBlockState(new BlockPos(x, top, z)).is(Blocks.WATER) ? (char) ('a' + Math.clamp(top - floor - 1, 0, 25)) : tree ? 'T' : (char) ('0' + Math.clamp(top - 62, 0, 9)));
			}
			System.out.println(line);
		}
	}
}
