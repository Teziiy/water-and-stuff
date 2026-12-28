package dev.waterandstuff.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.mixin.TextureManagerAccess;
import java.io.InputStream;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Lets our icon move in Mod Menu's list, as it does on the mod's page. Mod Menu itself only shows still pictures, so while its screen
 * is open the next picture is written over the one it loaded. Closed, this costs one comparison per tick and holds no memory.
 */
public final class MovingIcon {
	private static final String FILE = "/assets/" + WaterAndStuff.ID + "/icon_moving.png";
	private static final int FRAME_MS = 60;
	private static @Nullable NativeImage strip;
	private static boolean broken;

	private MovingIcon() { }

	public static void tick(Minecraft mc) {
		if (broken) {
			return;
		}
		if (mc.gui.screen() == null || !mc.gui.screen().getClass().getName().startsWith("com.terraformersmc.modmenu.")) {
			close();
			return;
		}
		try {
			Identifier icon = find(mc);
			if (icon != null) {
				show(mc.getTextureManager().getTexture(icon).textureView().texture());
			}
		} catch (Exception e) {
			WaterAndStuff.LOG.warn("The icon in Mod Menu stays still", e);
			broken = true;
			close();
		}
	}

	private static @Nullable Identifier find(Minecraft mc) {
		for (Identifier id : ((TextureManagerAccess) mc.getTextureManager()).waterandstuff$byPath().keySet()) {
			if (id.getNamespace().equals("modmenu") && id.getPath().startsWith(WaterAndStuff.ID + "/")) {
				return id;
			}
		}
		return null;
	}

	private static void show(GpuTexture texture) throws java.io.IOException {
		if (strip == null) {
			try (InputStream in = MovingIcon.class.getResourceAsStream(FILE)) {
				strip = NativeImage.read(in);
			}
		}
		// The pictures lie one below the other, so each is one piece of the strip's memory.
		int size = strip.getWidth(), count = strip.getHeight() / size, bytes = size * size * 4;
		if (texture.getWidth(0) != size || texture.getHeight(0) != size) {
			throw new IllegalStateException("Icon is " + texture.getWidth(0) + " wide, not " + size);
		}
		int frame = (int) (System.currentTimeMillis() / FRAME_MS % count);
		ByteBuffer pixels = strip.getPixelBytes().slice(frame * bytes, bytes);
		RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, pixels, 0, 0, 0, 0, size, size);
	}

	private static void close() {
		if (strip != null) {
			strip.close();
			strip = null;
		}
	}
}
