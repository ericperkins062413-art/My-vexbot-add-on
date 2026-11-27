package com.example.vexbotfinder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public class VexbotFinderMod implements ModInitializer {
    public static final String ID = "vexbot_finder";

    @Override
    public void onInitialize() {
        // Brigadier merges literals with the same name, so this attaches to VexBot's /vexbot root.
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                FinderCommand.register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(FinderManager::tick);
    }
}
