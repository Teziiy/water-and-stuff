package dev.waterandstuff.ui;

import dev.waterandstuff.WaterAndStuff;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.waterandstuff.Config;
import dev.waterandstuff.render.Preview;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** The parts the settings menu is made of. Each knows what it is for and where in the preview its effect shows best. */
final class Controls {
	static final int ACCENT = 0xFF25C4CC, TEXT = 0xFFFFFFFF, SOFT = 0xFFB4C6CE, FAINT = 0xFF75868F, ROW = 0x38FFFFFF, ROW_HOVER = 0x60FFFFFF, TRACK = 0xFF26343C;

	private Controls() {
	}

	/** Name, explanation and best view of a control. */
	/** What only our own water can do. While a shader pack draws the water, these settings have nothing to work on. */
	private static final java.util.Set<String> OURS = java.util.Set.of("transmission", "absorption", "refraction", "reflections", "planarReflections", "fresnel", "specular", "ripples", "normals", "caustics", "meniscus",
		"spray", "underwater", "sunRays", "specks", "clarity", "rippleDamping", "reflectionStrength", "causticsStrength", "sprayAmount", "underwaterLight", "rayStrength",
		"preset.low", "preset.medium", "preset.high", "preset.ultra");

	record About(Component name, Component tip, Preview.@Nullable View view, @Nullable BooleanSupplier usable) {
		static About of(String key, Preview.@Nullable View view, @Nullable BooleanSupplier usable) {
			if (OURS.contains(key)) {
				BooleanSupplier also = usable;
				boolean mirror = key.equals("planarReflections") && WaterAndStuff.SODIUM; // needs the game's own chunk code
				usable = () -> !mirror && !WaterAndStuff.packed() && (also == null || also.getAsBoolean());
			}
			return new About(Component.translatable("water-and-stuff." + key), Component.translatable("water-and-stuff." + key + ".tip"), view, usable);
		}
	}

	interface Explained {
		About about();
	}

	static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Text on one line, shortened with dots when it does not fit. */
	static void text(GuiGraphicsExtractor g, Component text, int x, int y, int room, int color) {
		String s = text.getString();
		if (font().width(s) > room) {
			s = font().plainSubstrByWidth(s, Math.max(0, room - font().width("..."))).stripTrailing() + "...";
		}
		g.text(font(), s, x, y, color);
	}

	static void centered(GuiGraphicsExtractor g, Component text, int x, int y, int width, int color) {
		int w = Math.min(font().width(text) - 1, width - 2); // the last pixel of a text is empty
		text(g, text, x + (width - w) / 2, y, width - 1, color);
	}

	private static void focusRing(GuiGraphicsExtractor g, AbstractWidget w) {
		if (w.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
			g.outline(w.getX(), w.getY(), w.getWidth(), w.getHeight(), TEXT);
		}
	}

	/** A line with a name on the left and an on/off switch on the right. */
	static final class Switch extends AbstractButton implements Explained {
		private final About about;
		private final BooleanSupplier get;
		private final Consumer<Boolean> set;

		Switch(int width, About about, BooleanSupplier get, Consumer<Boolean> set) {
			super(0, 0, width, 17, about.name());
			this.about = about;
			this.get = get;
			this.set = set;
		}

		@Override
		public About about() {
			return about;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			set.accept(!get.getAsBoolean());
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g) {
			boolean on = get.getAsBoolean();
			int x = getX(), y = getY(), r = getRight();
			g.fill(x, y, r, getBottom(), active && isHovered() ? ROW_HOVER : ROW);
			Component state = Component.translatable(on ? "options.on" : "options.off");
			int sw = font().width(state);
			text(g, about.name(), x + 5, y + 5, width - 40 - sw, active ? TEXT : FAINT);
			g.text(font(), state, r - 32 - sw, y + 5, !active ? FAINT : on ? ACCENT : SOFT);
			int px = r - 27;
			g.fill(px, y + 4, px + 22, y + 13, !active ? TRACK : on ? ACCENT : 0xFF4A5860);
			int knob = on ? px + 13 : px + 1;
			g.fill(knob, y + 5, knob + 8, y + 12, active ? TEXT : FAINT);
			focusRing(g, this);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
			out.add(NarratedElementType.HINT, Component.translatable(get.getAsBoolean() ? "options.on" : "options.off"), about.tip());
		}
	}

	/** A percentage with its name, its value and a filled bar. A small mark shows the standard value; a double click returns to it. */
	static final class Slider extends AbstractSliderButton implements Explained {
		private final About about;
		private final int min, max, standard;
		private final DoubleSupplier get;
		private final DoubleConsumer set;

		Slider(int width, About about, int min, int max, double standard, DoubleSupplier get, DoubleConsumer set) {
			super(0, 0, width, 25, about.name(), 0);
			this.about = about;
			this.min = min;
			this.max = max;
			this.standard = (int) Math.round(standard * 100);
			this.get = get;
			this.set = set;
			sync();
		}

		@Override
		public About about() {
			return about;
		}

		private int percent() {
			return (int) Math.round(min + value * (max - min));
		}

		private void sync() {
			value = Math.clamp((get.getAsDouble() * 100 - min) / (max - min), 0.0, 1.0);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("options.percent_value", about.name(), percent()));
		}

		@Override
		protected void applyValue() {
			int p = percent();
			// Easy to land on the standard value again.
			if (Math.abs(p - standard) * (double) (width - 10) / (max - min) < 2) {
				p = standard;
			}
			set.accept(p / 100.0);
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			if (doubleClick) {
				set.accept(standard / 100.0);
				sync();
			} else {
				super.onClick(event, false);
			}
		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor g) {
			sync();
			int x = getX(), y = getY(), r = getRight();
			g.fill(x, y, r, getBottom(), active && isHovered() ? ROW_HOVER : ROW);
			String v = percent() + "%";
			int vw = font().width(v);
			text(g, about.name(), x + 5, y + 4, width - 16 - vw, active ? TEXT : FAINT);
			g.text(font(), v, r - 5 - vw, y + 4, active ? ACCENT : FAINT);
			int a = x + 5, b = r - 5, at = a + (int) Math.round(value * (b - a - 5));
			g.fill(a, y + 17, b, y + 20, TRACK);
			g.fill(a, y + 17, at, y + 20, active ? ACCENT : FAINT);
			int mark = a + 2 + (int) Math.round((standard - min) / (double) (max - min) * (b - a - 5));
			g.fill(mark, y + 21, mark + 1, y + 23, SOFT);
			g.fill(at, y + 14, at + 5, y + 23, active ? TEXT : FAINT);
			handleCursor(g);
			focusRing(g, this);
		}
	}

	interface Icon {
		void draw(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean chosen);
	}

	/** A choice with a small picture and a name. */
	static final class Card extends AbstractButton implements Explained {
		private final About about;
		private final @Nullable Icon icon;
		private final BooleanSupplier chosen;
		private final Runnable choose;

		Card(int width, int height, About about, @Nullable Icon icon, BooleanSupplier chosen, Runnable choose) {
			super(0, 0, width, height, about.name());
			this.about = about;
			this.icon = icon;
			this.chosen = chosen;
			this.choose = choose;
		}

		@Override
		public About about() {
			return about;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			choose.run();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g) {
			boolean on = chosen.getAsBoolean();
			int x = getX(), y = getY();
			g.fill(x, y, getRight(), getBottom(), on ? 0xFF14636B : isHovered() ? ROW_HOVER : ROW);
			if (icon != null) {
				icon.draw(g, x + 3, y + 3, width - 6, height - 16, on);
			}
			centered(g, about.name(), x, icon == null ? y + (height - 8) / 2 : getBottom() - 11, width, on ? TEXT : SOFT);
			if (on) {
				g.outline(x, y, width, height, ACCENT);
			}
			focusRing(g, this);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
			out.add(NarratedElementType.HINT, about.tip());
		}
	}

	/** One ready-made water colour. */
	static final class Swatch extends AbstractButton implements Explained {
		private final About about;
		private final int color;
		private final IntSupplier get;
		private final IntConsumer set;

		Swatch(int width, String key, int color, IntSupplier get, IntConsumer set) {
			super(0, 0, width, 17, Component.translatable("water-and-stuff.color." + key));
			this.about = new About(getMessage(), Component.translatable("water-and-stuff.color.pick.tip"), Preview.View.SEA, null);
			this.color = color;
			this.get = get;
			this.set = set;
		}

		@Override
		public About about() {
			return about;
		}

		@Override
		public void onPress(InputWithModifiers input) {
			set.accept(color);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g) {
			boolean on = get.getAsInt() == color;
			g.fill(getX(), getY(), getRight(), getBottom(), on ? TEXT : isHovered() ? SOFT : 0xFF0A1014);
			int in = on ? 2 : 1;
			g.fill(getX() + in, getY() + in, getRight() - in, getBottom() - in, 0xFF000000 | color);
			focusRing(g, this);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	/** The colour being mixed, kept as hue, strength and brightness so that the hue is not lost in greys. */
	static final class Mix {
		private final Config config;
		float hue, strength, bright;
		private int last = -1;

		Mix(Config config) {
			this.config = config;
			follow();
		}

		/** Takes over a colour that was set some other way. */
		void follow() {
			if (config.color == last) {
				return;
			}
			last = config.color;
			float r = (last >> 16 & 255) / 255.0F, g = (last >> 8 & 255) / 255.0F, b = (last & 255) / 255.0F;
			float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
			bright = max;
			if (max > 0) {
				strength = d / max;
			}
			if (d > 0) {
				float h = max == r ? (g - b) / d : max == g ? 2 + (b - r) / d : 4 + (r - g) / d;
				hue = Mth.positiveModulo(h / 6, 1);
			}
		}

		void set(float h, float s, float b) {
			hue = Math.clamp(h, 0, 0.9999F);
			strength = Math.clamp(s, 0, 1);
			bright = Math.clamp(b, 0, 1);
			config.color = last = rgb(hue, strength, bright);
		}

		static int rgb(float h, float s, float v) {
			return Mth.hsvToRgb(Math.clamp(h, 0, 0.9999F), s, v) & 0xFFFFFF;
		}
	}

	/** Strength from left to right and brightness from bottom to top, or the row of all hues. */
	static final class Picker extends AbstractWidget implements Explained {
		private final About about;
		private final Mix mix;
		private final boolean hues;
		private final Runnable changed;

		Picker(int width, int height, String key, Mix mix, boolean hues, Runnable changed) {
			super(0, 0, width, height, Component.translatable("water-and-stuff." + key));
			this.about = About.of(key, Preview.View.SEA, null);
			this.mix = mix;
			this.hues = hues;
			this.changed = changed;
		}

		@Override
		public About about() {
			return about;
		}

		private void pick(double mx, double my) {
			float u = (float) ((mx - getX()) / (width - 1)), v = 1 - (float) ((my - getY()) / (height - 1));
			move(u, v);
		}

		private void move(float u, float v) {
			if (hues) {
				// A grey has no hue to change, so give it some colour first.
				mix.set(u, mix.strength < 0.05F ? 0.8F : mix.strength, mix.bright < 0.05F ? 0.6F : mix.bright);
			} else {
				mix.set(mix.hue, u, v);
			}
			changed.run();
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			pick(event.x(), event.y());
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double dx, double dy) {
			pick(event.x(), event.y());
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			float du = event.isLeft() ? -0.02F : event.isRight() ? 0.02F : 0, dv = event.isUp() ? 0.03F : event.isDown() ? -0.03F : 0;
			if (du == 0 && (dv == 0 || hues)) {
				return false;
			}
			move((hues ? mix.hue : mix.strength) + du, mix.bright + dv);
			return true;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
			mix.follow();
			int x = getX(), y = getY();
			for (int i = 0; i < width; i += 2) {
				float u = i / (float) (width - 1);
				int x1 = Math.min(x + i + 2, getRight());
				if (hues) {
					g.fill(x + i, y, x1, getBottom(), 0xFF000000 | Mix.rgb(u, 0.85F, 0.95F));
				} else {
					g.fillGradient(x + i, y, x1, getBottom(), 0xFF000000 | Mix.rgb(mix.hue, u, 1), 0xFF000000);
				}
			}
			int cx = x + Math.round((hues ? mix.hue : mix.strength) * (width - 1));
			if (hues) {
				g.fill(cx - 2, y - 1, cx + 3, getBottom() + 1, 0xFF000000);
				g.fill(cx - 1, y, cx + 2, getBottom(), TEXT);
			} else {
				int cy = y + Math.round((1 - mix.bright) * (height - 1));
				cx = Math.clamp(cx, x + 3, getRight() - 4);
				cy = Math.clamp(cy, y + 3, getBottom() - 4);
				g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000);
				g.fill(cx - 2, cy - 2, cx + 3, cy + 3, TEXT);
				g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000 | mix.last);
			}
			if (isHovered()) {
				g.requestCursor(CursorTypes.CROSSHAIR);
			}
			focusRing(g, this);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			out.add(NarratedElementType.TITLE, getMessage());
			out.add(NarratedElementType.HINT, about.tip());
		}
	}

	/** A small heading. */
	static final class Heading extends AbstractWidget {
		Heading(int width, String key) {
			super(0, 0, width, 11, Component.translatable("water-and-stuff." + key));
			active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
			text(g, getMessage(), getX() + 1, getY() + 2, width, SOFT);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			out.add(NarratedElementType.TITLE, getMessage());
		}
	}
}
