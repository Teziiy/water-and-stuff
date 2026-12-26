package dev.waterandstuff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** User settings, saved as config/water-and-stuff.json. Everything here is read every frame, so changes apply at once. */
public final class Config {
	public enum Preset { LOW, MEDIUM, HIGH, ULTRA, CUSTOM }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("water-and-stuff.json");
	/** Settings from when the mod was called Clearwater. */
	private static final Path OLD_FILE = FILE.resolveSibling("clearwater.json");

	public boolean enabled = true;
	public Preset preset = Preset.HIGH;

	public boolean transmission = true;
	public boolean absorption = true;
	public boolean refraction = true;
	public boolean reflections = true;
	public boolean planarReflections = false;
	public boolean fresnel = true;
	public boolean specular = true;
	public boolean waves = true;
	public boolean ripples = true;
	public boolean normals = true;
	public boolean caustics = true;
	public boolean meniscus = true;
	public boolean foam = true;
	public boolean spray = true;
	public boolean underwater = true;
	public boolean sunRays = true;
	public boolean specks = true;

	/** The turquoise the water comes with, matched to Sea of Thieves. optics.glsl holds the sum of its parts. */
	public static final int STANDARD_COLOR = 0x10A0A8;
	/** The colour of the open sea, 0xRRGGBB. Shallow and deep water follow from it. */
	public int color = STANDARD_COLOR;

	/** All sliders are multipliers around 1 unless noted. */
	public float clarity = 1.0F;
	public float biomeTint = 0.35F; // 0 = always video teal, 1 = biome colour only
	public float waveHeight = 1.0F;
	public float rippleDamping = 1.0F;
	public float reflectionStrength = 1.0F;
	public float causticsStrength = 1.0F;
	public float foamAmount = 1.0F;
	public float sprayAmount = 1.0F;
	public float underwaterLight = 1.0F;
	public float rayStrength = 1.0F;

	/** Quality numbers, set by presets. */
	public int gridDetail = 8;
	public int ssrSteps = 24;
	public int simSize = 512;
	public int maxDroplets = 1500;
	public int raySteps = 20;

	/** With a shader pack: false keeps our own water on top of the pack's picture, true lets the pack draw the water with our waves in it. */
	public boolean packStyle = false;

	public boolean debugOverlay = false;
	/** Developer aid: shows one internal buffer instead of the water. Never saved. */
	public transient int debugView;

	/** Sets how much work the graphics card does. How the water looks otherwise (colour, waves, foam ...) stays as chosen. */
	public void apply(Preset p) {
		preset = p;
		if (p == Preset.CUSTOM) {
			return;
		}
		reflections = p != Preset.LOW;
		planarReflections = p == Preset.ULTRA;
		ripples = p != Preset.LOW;
		gridDetail = switch (p) { case LOW -> 1; case MEDIUM -> 4; default -> 8; };
		ssrSteps = switch (p) { case MEDIUM -> 14; case ULTRA -> 40; default -> 24; };
		simSize = p == Preset.MEDIUM ? 256 : 512;
		maxDroplets = switch (p) { case LOW -> 200; case MEDIUM -> 700; case ULTRA -> 3000; default -> 1500; };
		raySteps = switch (p) { case LOW -> 10; case MEDIUM -> 14; case ULTRA -> 32; default -> 20; };
	}

	/** With the waves off, or turned all the way down, all water lies flat and mirrors its surroundings. */
	public boolean wavy() {
		return waves && waveHeight > 0;
	}

	/** Works out how the picked colour behaves: its light, how far it is from the standard one, and what the water swallows per block. */
	public void tone(org.joml.Vector4f tone, org.joml.Vector4f soak) {
		float[] own = new float[3];
		float far = 0;
		for (int i = 0; i < 3; i++) {
			int shift = 16 - 8 * i;
			float c = (color >> shift & 255) / 255.0F;
			far += Math.abs(c - (STANDARD_COLOR >> shift & 255) / 255.0F);
			own[i] = c * c; // the shaders add up light, not screen colours
		}
		float far01 = Math.clamp(far / 0.12F, 0, 1);
		tone.set(own[0], own[1], own[2], far01);
		// Water has the colour of the light it lets through, so what is missing from the picked colour is what it swallows.
		float top = Math.max(0.004F, Math.max(own[0], Math.max(own[1], own[2])));
		float dark = 0.5F * Math.max(0, 0.434F - top); // a dull colour lets less light through altogether
		float[] standard = {0.45F, 0.100F, 0.064F};
		for (int i = 0; i < 3; i++) {
			float take = dark + 0.064F + 0.386F * (float) Math.pow(1 - own[i] / top, 1.2);
			own[i] = standard[i] + (take - standard[i]) * far01;
		}
		soak.set(own[0], own[1], own[2], 0);
	}

	/** Back to how the mod comes out of the box. */
	public void reset() {
		Config c = new Config();
		c.enabled = enabled;
		for (java.lang.reflect.Field f : Config.class.getFields()) {
			int m = f.getModifiers();
			if (!java.lang.reflect.Modifier.isStatic(m) && !java.lang.reflect.Modifier.isTransient(m)) {
				try {
					f.set(this, f.get(c));
				} catch (IllegalAccessException e) {
					throw new IllegalStateException(e);
				}
			}
		}
	}

	/** Low keeps droplets but drops the connected sheets. */
	public boolean spraySheets() {
		return spray && preset != Preset.LOW;
	}

	public static Config load() {
		try {
			if (!Files.exists(FILE) && Files.exists(OLD_FILE)) {
				Files.copy(OLD_FILE, FILE);
			}
		} catch (java.io.IOException e) {
			WaterAndStuff.LOG.warn("Could not carry over the old settings", e);
		}
		if (Files.exists(FILE)) {
			try {
				Config c = GSON.fromJson(Files.readString(FILE), Config.class);
				if (c != null) {
					if (c.preset == null) {
						c.preset = Preset.CUSTOM;
					}
					c.color &= 0xFFFFFF;
					c.simSize = c.simSize == 256 ? 256 : 512;
					c.gridDetail = c.gridDetail >= 8 ? 8 : c.gridDetail >= 4 ? 4 : c.gridDetail >= 2 ? 2 : 1;
					return c;
				}
			} catch (Exception e) {
				WaterAndStuff.LOG.warn("Could not read {}, using defaults", FILE, e);
			}
		}
		return new Config();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (Exception e) {
			WaterAndStuff.LOG.warn("Could not save {}", FILE, e);
		}
	}
}
