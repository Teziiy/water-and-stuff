package dev.waterandstuff.api;

import dev.waterandstuff.WaterAndStuff;

/**
 * For mods with moving water of their own, such as waves that roll up a beach. Instead of drawing it themselves they
 * describe its shape here, and Water & Stuff draws it as part of its own surface: same color, reflections and foam.
 * When the player switches the waves off, it leaves them out and all water lies calm.
 *
 * <p>Everything is client-side and called on the render thread. Only plain Java types are used.
 */
public final class WaterSurfaces {
	/** The mod with the extra water. */
	@FunctionalInterface
	public interface Guest {
		/** Called once per frame, just before the water is drawn. Leave {@code shore} alone when there is nothing to show. */
		void describe(Shore shore);
	}

	/** What a guest can hand over. The arrays are read during the call and never kept or changed. */
	public interface Shore {
		/**
		 * Lifts the game's own water. All grids have {@code corners} by {@code corners} points, half a block apart, row by row.
		 *
		 * @param originX world position of the first point; so is {@code originZ}
		 * @param top height of the moving surface, over land that is under water too; NaN where there is none
		 * @param rest height of the still sea; NaN away from the sea
		 * @param shore distance to the waterline in blocks. Close to it our own small waves make room
		 */
		void sea(int originX, int originZ, int corners, float[] top, float[] rest, float[] shore);

		/**
		 * Which 1/16-block pixels are wet or foamy: 0 is dry, 128 is water, up to 255 for thick foam.
		 *
		 * @param blocks size of the square in blocks, starting at the same origin as the sea
		 * @param pixels a direct buffer of (16 * blocks) squared bytes
		 * @param stamp any number that changes whenever the pixels do
		 */
		void pixels(int blocks, java.nio.ByteBuffer pixels, long stamp);

		/**
		 * One corner of a triangle of water lying on land, relative to the camera.
		 *
		 * @param normalX lean of the surface; so is {@code normalZ}
		 * @param tint biome water color, 0xRRGGBB
		 * @param light packed light, as for any vertex
		 * @param whole true to draw all of it, false to cut it out with the pixels
		 */
		void film(float x, float y, float z, float normalX, float normalZ, int tint, int light, boolean whole);
	}

	private static volatile Guest guest;

	private WaterSurfaces() {
	}

	/** Whether Water & Stuff draws the water at the moment. When false, guests should draw their own. */
	public static boolean active() {
		return WaterAndStuff.active();
	}

	/**
	 * The colour of water in a biome with this water color, for guests that draw their own. Only differs while a shader pack
	 * draws the water: that then has the colour picked in the settings.
	 */
	public static int tint(int biome) {
		if (!WaterAndStuff.packed()) {
			return biome;
		}
		int picked = WaterAndStuff.config().color, mixed = biome & 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			mixed |= Math.round(net.minecraft.util.Mth.lerp(WaterAndStuff.config().biomeTint, picked >> shift & 255, biome >> shift & 255)) << shift;
		}
		return mixed;
	}

	/** Sets the one mod that adds moving water. Call it when the game starts. */
	public static void register(Guest mod) {
		guest = mod;
	}

	/** Throws up one droplet, in blocks and blocks per second. It rings the water where it lands. */
	public static void droplet(double x, double y, double z, float speedX, float speedY, float speedZ) {
		if (active()) {
			WaterAndStuff.renderer().spray.guest(x, y, z, speedX, speedY, speedZ);
		}
	}

	/** For Water & Stuff itself. */
	public static Guest guest() {
		return guest;
	}
}
