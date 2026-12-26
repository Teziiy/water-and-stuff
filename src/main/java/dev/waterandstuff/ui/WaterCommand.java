package dev.waterandstuff.ui;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** Opens the settings with /water, with or without Mod Menu. It runs on this side only; the server never sees it. */
public final class WaterCommand {
	private static boolean open;

	private WaterCommand() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((commands, context) -> commands.register(ClientCommands.literal("water").executes(c -> {
			open = true;
			return 1;
		})));
		// The chat closes itself right after a command, and would take a menu opened from within it along.
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (open) {
				open = false;
				mc.gui.setScreen(new SettingsScreen(null));
			}
		});
	}
}
