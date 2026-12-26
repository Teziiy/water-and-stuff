package dev.waterandstuff.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.waterandstuff.Config;
import dev.waterandstuff.WaterAndStuff;
import dev.waterandstuff.compat.IrisWaves;
import dev.waterandstuff.render.Preview;
import dev.waterandstuff.ui.Controls.About;
import dev.waterandstuff.ui.Controls.Card;
import dev.waterandstuff.ui.Controls.Explained;
import dev.waterandstuff.ui.Controls.Heading;
import dev.waterandstuff.ui.Controls.Mix;
import dev.waterandstuff.ui.Controls.Picker;
import dev.waterandstuff.ui.Controls.Slider;
import dev.waterandstuff.ui.Controls.Swatch;
import dev.waterandstuff.ui.Controls.Switch;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** All settings on the left, a live picture of the water they make on the right. Every change shows at once, here and in the game. */
public final class SettingsScreen extends Screen {
	private enum Tab {
		COLOR(Preview.View.SEA), WAVES(Preview.View.SEA), MIRROR(Preview.View.POOL), DEPTH(Preview.View.POOL), DIVE(Preview.View.UNDERWATER), SPLASH(Preview.View.POOL), SPEED(Preview.View.SEA);

		final Preview.View view;

		Tab(Preview.View view) {
			this.view = view;
		}

		String key() {
			return "tab." + name().toLowerCase(Locale.ROOT);
		}
	}

	private static final Config STANDARD = new Config();
	private static final String[] COLOR_NAMES = {"standard", "lagoon", "ocean", "minecraft", "ice", "emerald", "swamp", "sunset", "violet", "crimson"};
	private static final int[] COLORS = {Config.STANDARD_COLOR, 0x2CD6C4, 0x0B55A8, 0x3F76E4, 0xA6DCE8, 0x12925A, 0x66753A, 0xE0708A, 0x7A48D0, 0xB02A20};
	private static final int GAP = 6, HEADER = 20;

	// Remembered while the game runs, so the menu opens where you left it.
	private static Tab tab = Tab.COLOR;
	private static Preview.View view = Preview.View.SEA;
	private static boolean world;

	private final Config config = WaterAndStuff.config();
	private final @Nullable Screen parent;
	private final Preview preview = new Preview();
	private final Mix mix = new Mix(config);
	private final List<AbstractWidget> controls = new ArrayList<>();
	private @Nullable ScrollableLayout scroll;
	private @Nullable EditBox hex;
	private @Nullable Button reset;
	private @Nullable Card compare;
	private boolean sure, comparing;
	private int panel, frameX, frameY, frameW, frameH, tipY;

	public SettingsScreen(@Nullable Screen parent) {
		super(Component.translatable("water-and-stuff.settings"));
		this.parent = parent;
	}

	// ---- layout ------------------------------------------------------------------------------------------------------

	@Override
	protected void init() {
		controls.clear();
		hex = null;
		sure = false;
		world &= minecraft.level != null;
		panel = Math.clamp(width * 42L / 100, 150, 236);

		place(new Switch(panel, About.of("enabled", null, null), () -> config.enabled, WaterAndStuff::setEnabled), GAP, HEADER);
		int y = HEADER + 20;
		for (Tab t : Tab.values()) {
			// Four short names, then three longer ones.
			int row = t.ordinal() / 4, i = t.ordinal() % 4, n = row == 0 ? 4 : 3, each = (panel - 2 * (n - 1)) / n;
			Card c = new Card(i == n - 1 ? panel - i * (each + 2) : each, 15, About.of(t.key(), null, null), null, () -> tab == t, () -> {
				tab = t;
				view = t.view;
				rebuildWidgets();
			});
			place(c, GAP + i * (each + 2), y + row * 17);
		}
		y += 38;

		LinearLayout list = LinearLayout.vertical().spacing(2);
		fill(list, panel - 10);
		int foot = height - GAP - 20;
		scroll = new ScrollableLayout(minecraft, list, foot - GAP - y, AbstractScrollArea.defaultSettings(12), 4, ScrollableLayout.ReserveStrategy.RIGHT, null);
		scroll.arrangeElements();
		scroll.setMaxHeight(foot - GAP - y);
		scroll.setX(GAP);
		scroll.setY(y);
		scroll.visitWidgets(this::addRenderableWidget);
		list.visitWidgets(controls::add);

		int half = (panel - 4) / 2;
		reset = addRenderableWidget(Button.builder(Component.translatable("water-and-stuff.reset"), b -> {
			if (sure) {
				config.reset();
				rebuildWidgets();
			} else {
				sure = true;
				b.setMessage(Component.translatable("water-and-stuff.reset.sure"));
			}
		}).bounds(GAP, foot, half, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(GAP + half + 4, foot, panel - half - 4, 20).build());

		frameX = GAP * 2 + panel;
		frameW = width - GAP - frameX;
		frameY = GAP + 18;
		int lines = frameW < 220 ? 6 : frameW < 330 ? 4 : 3;
		tipY = height - GAP - lines * 10 - 6;
		frameH = tipY - 4 - frameY;

		boolean inWorld = minecraft.level != null;
		int n = inWorld ? 4 : 3, w = (frameW - (n - 1) * 2) / n;
		for (int i = 0; i < n; i++) {
			int which = i;
			String key = i == 3 ? "view.world" : "view." + Preview.View.values()[i].name().toLowerCase(Locale.ROOT);
			place(new Card(i == n - 1 ? frameW - i * (w + 2) : w, 15, About.of(key, null, null), null, () -> which == 3 ? world : !world && view.ordinal() == which, () -> {
				world = which == 3;
				if (!world) {
					view = Preview.View.values()[which];
				}
			}), frameX + i * (w + 2), GAP);
		}
		int cw = Math.min(frameW - 8, font.width(Component.translatable("water-and-stuff.compare")) + 12);
		compare = place(new Card(cw, 15, About.of("compare", null, () -> !world), null, this::comparing, () -> comparing = !comparing), frameX + frameW - cw - 4, frameY + frameH - 19);
	}

	private <T extends AbstractWidget> T place(T widget, int x, int y) {
		widget.setX(x);
		widget.setY(y);
		controls.add(widget);
		return addRenderableWidget(widget);
	}

	private void fill(LinearLayout list, int w) {
		switch (tab) {
			case COLOR -> {
				if (WaterAndStuff.IRIS) {
					toggle(list, w, "packStyle", null, null, c -> c.packStyle, (c, v) -> c.packStyle = v);
				}
				list.addChild(new Heading(w, "color.ready"));
				int each = (w - 8) / 5;
				for (int row = 0; row < 2; row++) {
					LinearLayout line = LinearLayout.horizontal().spacing(2);
					for (int i = row * 5; i < row * 5 + 5; i++) {
						line.addChild(new Swatch(i % 5 == 4 ? w - 4 * (each + 2) : each, COLOR_NAMES[i], COLORS[i], () -> config.color, c -> {
							config.color = c;
							colorChanged();
						}));
					}
					list.addChild(line);
				}
				list.addChild(new Heading(w, "color.own"));
				list.addChild(new Picker(w, 46, "color.field", mix, false, this::colorChanged));
				list.addChild(new Picker(w, 10, "color.hue", mix, true, this::colorChanged), s -> s.paddingVertical(1));
				hex = new EditBox(font, w, 16, Component.translatable("water-and-stuff.color.code"));
				hex.setMaxLength(7);
				hex.setValue(code());
				hex.setResponder(this::typed);
				list.addChild(hex);
				list.addChild(new Heading(w, "color.more"));
				slider(list, w, "clarity", 25, 300, Preview.View.POOL, null, c -> c.clarity, (c, v) -> c.clarity = v);
				slider(list, w, "biomeTint", 0, 100, null, null, c -> c.biomeTint, (c, v) -> c.biomeTint = v);
			}
			case WAVES -> {
				toggle(list, w, "waves", Preview.View.SEA, null, c -> c.waves, (c, v) -> {
					c.waves = v;
					if (v && c.waveHeight <= 0) {
						c.waveHeight = 1;
					}
				});
				LinearLayout line = LinearLayout.horizontal().spacing(2);
				int each = (w - 6) / 4;
				wave(line, each, "calm", 0);
				wave(line, each, "gentle", 0.45F);
				wave(line, each, "normal", 1);
				wave(line, w - 3 * (each + 2), "big", 1.8F);
				list.addChild(line);
				slider(list, w, "waveHeight", 0, 200, Preview.View.SEA, null, c -> c.wavy() ? c.waveHeight : 0F, (c, v) -> {
					c.waves = v > 0;
					if (v > 0) {
						c.waveHeight = v;
					}
				});
				toggle(list, w, "foam", Preview.View.SEA, config::wavy, c -> c.foam, (c, v) -> c.foam = v);
				slider(list, w, "foamAmount", 0, 200, Preview.View.SEA, () -> config.wavy() && config.foam, c -> c.foamAmount, (c, v) -> c.foamAmount = v);
				toggle(list, w, "normals", null, null, c -> c.normals, (c, v) -> c.normals = v);
			}
			case MIRROR -> {
				quality(list, w, "reflections", Preview.View.POOL, c -> c.reflections, (c, v) -> c.reflections = v);
				slider(list, w, "reflectionStrength", 0, 200, Preview.View.POOL, null, c -> c.reflectionStrength, (c, v) -> c.reflectionStrength = v);
				toggle(list, w, "fresnel", Preview.View.POOL, null, c -> c.fresnel, (c, v) -> c.fresnel = v);
				toggle(list, w, "specular", Preview.View.SEA, null, c -> c.specular, (c, v) -> c.specular = v);
				quality(list, w, "planarReflections", Preview.View.POOL, c -> c.planarReflections, (c, v) -> c.planarReflections = v);
			}
			case DEPTH -> {
				toggle(list, w, "transmission", Preview.View.POOL, null, c -> c.transmission, (c, v) -> c.transmission = v);
				toggle(list, w, "absorption", Preview.View.POOL, null, c -> c.absorption, (c, v) -> c.absorption = v);
				toggle(list, w, "refraction", Preview.View.POOL, null, c -> c.refraction, (c, v) -> c.refraction = v);
				toggle(list, w, "caustics", Preview.View.POOL, null, c -> c.caustics, (c, v) -> c.caustics = v);
				slider(list, w, "causticsStrength", 0, 200, Preview.View.POOL, () -> config.caustics, c -> c.causticsStrength, (c, v) -> c.causticsStrength = v);
			}
			case DIVE -> {
				BooleanSupplier on = () -> config.underwater;
				toggle(list, w, "underwater", Preview.View.UNDERWATER, null, c -> c.underwater, (c, v) -> c.underwater = v);
				slider(list, w, "underwaterLight", 40, 200, Preview.View.UNDERWATER, on, c -> c.underwaterLight, (c, v) -> c.underwaterLight = v);
				toggle(list, w, "sunRays", Preview.View.UNDERWATER, on, c -> c.sunRays, (c, v) -> c.sunRays = v);
				slider(list, w, "rayStrength", 0, 250, Preview.View.UNDERWATER, () -> config.underwater && config.sunRays, c -> c.rayStrength, (c, v) -> c.rayStrength = v);
				toggle(list, w, "specks", Preview.View.UNDERWATER, on, c -> c.specks, (c, v) -> c.specks = v);
				slider(list, w, "clarity", 25, 300, Preview.View.UNDERWATER, null, c -> c.clarity, (c, v) -> c.clarity = v);
			}
			case SPLASH -> {
				quality(list, w, "ripples", Preview.View.POOL, c -> c.ripples, (c, v) -> c.ripples = v);
				slider(list, w, "rippleDamping", 25, 400, Preview.View.POOL, () -> config.ripples, c -> c.rippleDamping, (c, v) -> c.rippleDamping = v);
				toggle(list, w, "spray", Preview.View.POOL, null, c -> c.spray, (c, v) -> c.spray = v);
				slider(list, w, "sprayAmount", 0, 200, Preview.View.POOL, () -> config.spray, c -> c.sprayAmount, (c, v) -> c.sprayAmount = v);
				toggle(list, w, "meniscus", Preview.View.POOL, null, c -> c.meniscus, (c, v) -> c.meniscus = v);
			}
			case SPEED -> {
				list.addChild(new Heading(w, "preset"));
				LinearLayout line = LinearLayout.horizontal().spacing(2);
				int each = (w - 6) / 4;
				for (int i = 0; i < 4; i++) {
					Config.Preset p = Config.Preset.values()[i];
					int bars = i + 1;
					line.addChild(new Card(i == 3 ? w - 3 * (each + 2) : each, 34, About.of("preset." + p.name().toLowerCase(Locale.ROOT), null, null), (g, x, y, iw, ih, on) -> {
						int left = x + iw / 2 - 11;
						for (int b = 0; b < 4; b++) {
							g.fill(left + b * 6, y + ih - 3 - b * 4, left + b * 6 + 4, y + ih, b < bars ? Controls.ACCENT : Controls.TRACK);
						}
					}, () -> config.preset == p, () -> config.apply(p)));
				}
				list.addChild(line);
				toggle(list, w, "debugOverlay", null, null, c -> c.debugOverlay, (c, v) -> c.debugOverlay = v);
			}
		}
	}

	private void toggle(LinearLayout list, int w, String key, Preview.@Nullable View best, @Nullable BooleanSupplier usable, Function<Config, Boolean> get, BiConsumer<Config, Boolean> set) {
		list.addChild(new Switch(w, About.of(key, best, usable), () -> get.apply(config), v -> set.accept(config, v)));
	}

	/** A switch that is part of the quality presets: changing it makes the preset "custom". */
	private void quality(LinearLayout list, int w, String key, Preview.@Nullable View best, Function<Config, Boolean> get, BiConsumer<Config, Boolean> set) {
		toggle(list, w, key, best, null, get, set.andThen((c, v) -> c.preset = Config.Preset.CUSTOM));
	}

	private void slider(LinearLayout list, int w, String key, int min, int max, Preview.@Nullable View best, @Nullable BooleanSupplier usable, Function<Config, Float> get, BiConsumer<Config, Float> set) {
		list.addChild(new Slider(w, About.of(key, best, usable), min, max, get.apply(STANDARD), () -> get.apply(config), v -> set.accept(config, (float) v)));
	}

	/** A wave height to choose, with a little moving wave of that height as its picture. */
	private void wave(LinearLayout line, int w, String key, float height) {
		line.addChild(new Card(w, 34, About.of("wave." + key, Preview.View.SEA, null), (g, x, y, iw, ih, on) -> {
			double t = System.nanoTime() / 1e9 * 1.6;
			int color = 0xFF000000 | config.color;
			for (int i = 0; i < iw; i++) {
				double a = i * 0.33 - t, top = height == 0 ? 0 : (Math.exp(Math.sin(a) - 1) - 0.45) * 1.55 * height;
				int from = y + Math.clamp((int) Math.round(ih * 0.58 - top * ih * 0.33), 0, ih - 1);
				g.fill(x + i, from, x + i + 1, y + ih, color);
				g.fill(x + i, from, x + i + 1, from + 1, 0xFFD8F6F6);
			}
		}, () -> height == 0 ? !config.wavy() : config.wavy() && Math.abs(config.waveHeight - height) < 0.005F, () -> {
			config.waves = height > 0;
			if (height > 0) {
				config.waveHeight = height;
			}
		}));
	}

	// ---- colour ------------------------------------------------------------------------------------------------------

	private String code() {
		return String.format("#%06X", config.color);
	}

	private void colorChanged() {
		mix.follow();
		if (hex != null && !hex.isFocused()) {
			hex.setValue(code());
		}
	}

	private void typed(String s) {
		String digits = s.startsWith("#") ? s.substring(1) : s;
		boolean good = digits.matches("[0-9a-fA-F]{6}");
		if (hex != null) {
			hex.setTextColor(good ? Controls.TEXT : 0xFFFF9A8A);
		}
		if (good) {
			config.color = Integer.parseInt(digits, 16);
			mix.follow();
		}
	}

	// ---- input -------------------------------------------------------------------------------------------------------

	/** Turns the picture to where the control's effect shows best. */
	private void showEffect(double x, double y) {
		for (AbstractWidget w : controls) {
			if (w.isActive() && w.isHovered() && w.isMouseOver(x, y) && w instanceof Explained e && e.about().view() != null) {
				view = e.about().view();
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (sure && reset != null && !reset.isMouseOver(event.x(), event.y())) {
			sure = false;
			reset.setMessage(Component.translatable("water-and-stuff.reset"));
		}
		if (hex != null && !hex.isMouseOver(event.x(), event.y())) {
			hex.setFocused(false);
			if (!hex.getValue().equalsIgnoreCase(code())) {
				hex.setValue(code());
			}
		}
		showEffect(event.x(), event.y());
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		comparing = false;
		return super.mouseReleased(event);
	}

	/** True while the compare button is held down. */
	private boolean comparing() {
		return !world && compare != null && comparing;
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		if (minecraft.level == null) {
			extractPanorama(g);
		}
		if (world) {
			// Leave the game itself in full view.
			g.fill(0, 0, GAP + panel + GAP / 2, height, 0xD80A1418);
			g.fill(frameX - 3, GAP - 3, width - GAP + 3, GAP + 18, 0xF00A1418);
			g.fill(frameX - 1, tipY, width - GAP + 1, height - GAP, 0xD80A1418);
		} else {
			g.fill(0, 0, width, height, 0xE00A1418);
			g.fill(frameX, tipY, width - GAP, height - GAP, 0x30FFFFFF);
		}
		minecraft.gui.hud.extractDeferredSubtitles();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		for (AbstractWidget w : controls) {
			if (w instanceof Explained e && e.about().usable() != null) {
				w.active = e.about().usable().getAsBoolean();
			}
		}
		if (compare != null) {
			compare.setVisible(!world);
		}
		g.text(font, title, GAP + 1, 7, Controls.TEXT);
		if (!world) {
			picture(g);
		}
		super.extractRenderState(g);
		explain(g);
	}

	private void picture(GuiGraphicsExtractor g) {
		int scale = minecraft.getWindow().getGuiScale();
		GpuTextureView image = preview.draw(view, frameW * scale, frameH * scale, !config.enabled || WaterAndStuff.blockedReason() != null || comparing());
		g.fill(frameX - 1, frameY - 1, frameX + frameW + 1, frameY + frameH + 1, 0xFF3A4C55);
		if (image == null) {
			g.fill(frameX, frameY, frameX + frameW, frameY + frameH, 0xFF101A1F);
			Controls.centered(g, Component.translatable("water-and-stuff.preview.none"), frameX, frameY + frameH / 2 - 4, frameW, Controls.SOFT);
			return;
		}
		g.blit(image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), frameX, frameY, frameX + frameW, frameY + frameH, 0, 1, 1, 0);
		if (compare != null) { // keeps its name readable on bright water
			g.fill(compare.getX(), compare.getY(), compare.getRight(), compare.getBottom(), 0xE00A1418);
		}
		if (!config.enabled || comparing()) {
			Component label = Component.translatable("water-and-stuff.off");
			g.fill(frameX + 4, frameY + 4, frameX + 12 + font.width(label), frameY + 17, 0xC00A1418);
			g.text(font, label, frameX + 8, frameY + 7, Controls.TEXT);
		}
	}

	/** Says what the control under the mouse does. */
	private void explain(GuiGraphicsExtractor g) {
		Component name = Component.translatable("water-and-stuff.hint"), tip = Component.translatable("water-and-stuff.hint.tip");
		if (WaterAndStuff.blockedReason() != null) {
			name = title;
			tip = Component.translatable("water-and-stuff.blocked", WaterAndStuff.blockedReason());
		} else if (WaterAndStuff.packed()) {
			name = Component.translatable("water-and-stuff.pack");
			tip = Component.translatable(IrisWaves.working() ? "water-and-stuff.pack.tip" : "water-and-stuff.pack.none");
		}
		for (AbstractWidget w : controls) {
			if (w instanceof Explained e && w.isVisible() && (w.isHovered() || w.isFocused() && minecraft.getLastInputType().isKeyboard())) {
				name = e.about().name();
				tip = e.about().tip();
				if (!w.active && WaterAndStuff.packed()) {
					tip = Component.translatable("water-and-stuff.pack.greyed");
				} else if (!w.active && WaterAndStuff.SODIUM && w instanceof Switch && e.about().name().equals(Component.translatable("water-and-stuff.planarReflections"))) {
					tip = Component.translatable("water-and-stuff.planarReflections.sodium");
				}
				if (w.isHovered()) {
					break;
				}
			}
		}
		int x = frameX + 5, y = tipY + 4;
		Controls.text(g, name, x, y, frameW - 10, Controls.ACCENT);
		for (FormattedCharSequence line : font.split(tip, frameW - 10)) {
			y += 10;
			if (y + 8 > height - GAP) {
				break;
			}
			g.text(font, line, x, y, Controls.TEXT);
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		config.save();
		preview.close();
	}
}
