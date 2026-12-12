package com.worldfindermap.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class WorldFinderMapClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("worldfindermap", "main")
    );
    private static KeyMapping openSeedKey;

    @Override
    public void onInitializeClient() {
        openSeedKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldfindermap.open",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_PERIOD,
                CATEGORY
        ), KeyMappingContext.IN_GAME);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openSeedKey.consumeClick()) {
                if (client.player == null || client.level == null) {
                    continue;
                }

                // The integrated server owns the authoritative seed in singleplayer.
                // Remote servers do not send the real seed to ordinary clients.
                var integratedServer = client.getSingleplayerServer();
                if (integratedServer != null) {
                    long seed = integratedServer.getWorldGenSettings().options().seed();
                    client.setScreenAndShow(new SeedScreen(Long.toString(seed)));
                } else {
                    client.setScreenAndShow(new SeedScreen(null));
                }
            }
        });
    }
}
