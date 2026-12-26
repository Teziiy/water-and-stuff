package dev.waterandstuff.ui;

import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.render.GpuTimers;
import dev.waterandstuff.render.WaterRenderer;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Measured GPU time of every water pass, straight from timestamp queries. */
public final class DebugOverlay {
	private DebugOverlay() {
	}

	public static void draw(GuiGraphicsExtractor g) {
		if (!WaterAndStuff.config().debugOverlay) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		WaterRenderer r = WaterAndStuff.renderer();
		GpuTimers t = r.timers();
		int y = 6;
		if (WaterAndStuff.packed()) {
			line(g, mc.font, "Water & Stuff: a shader pack draws the water, with our waves and colour   " + mc.getFps() + " fps", y, 0xFF7FFFE0);
			return;
		}
		if (!WaterAndStuff.active() || t == null) {
			line(g, mc.font, "Water & Stuff: off" + (WaterAndStuff.blockedReason() == null ? "" : " (" + WaterAndStuff.blockedReason() + ")"), y, 0xFFFFAA55);
			return;
		}
		line(g, mc.font, String.format(Locale.ROOT, "Water & Stuff %s   GPU %.2f ms   %d fps", WaterAndStuff.config().preset, t.ms(GpuTimers.Pass.FRAME), mc.getFps()), y, 0xFF7FFFE0);
		for (GpuTimers.Pass p : GpuTimers.Pass.values()) {
			if (p != GpuTimers.Pass.FRAME && t.ms(p) > 0.0005) {
				line(g, mc.font, String.format(Locale.ROOT, "%-10s %.3f ms", p.name().toLowerCase(Locale.ROOT), t.ms(p)), y += 10, 0xFFE0E0E0);
			}
		}
		line(g, mc.font, String.format(Locale.ROOT, "sections %d   faces %d   droplets %d", r.drawnSections, r.drawnFaces, r.spray.droplets()), y + 10, 0xFFA0A0A0);
	}

	private static void line(GuiGraphicsExtractor g, Font font, String s, int y, int color) {
		g.fill(4, y - 1, 8 + font.width(s), y + 9, 0x90000000);
		g.text(font, s, 6, y, color);
	}
}
