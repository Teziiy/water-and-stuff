package dev.waterandstuff.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.waterandstuff.ui.SettingsScreen;

/** The settings button in Mod Menu. Only loaded by that mod. */
public final class ModMenuButton implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SettingsScreen::new;
	}
}
