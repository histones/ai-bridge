package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

public class StenosAiBridge implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("stenos_ai_bridge");

    private static Supplier<Screen> nextScreen;
    private static int joinDelay = -1;
    private static int idleT = 0;

    @Override
    public void onInitializeClient() {
        BridgeConfig.get();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> BridgeCommands.register(dispatcher));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            // wait a bit after join so chat hud is ready
            if (!BridgeConfig.get().seenWelcome) {joinDelay = 60;}
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (nextScreen != null) {
                Screen s = nextScreen.get();
                nextScreen = null;
                client.gui.setScreen(s);
            }

            if (joinDelay > 0&&--joinDelay == 0) {
                joinDelay = -1;
                BridgeConfig cfg = BridgeConfig.get();
                cfg.seenWelcome = true;
                BridgeConfig.save();
                ChatUi.welcomeBlock();
            }

            if (++idleT >= 200) {
                idleT = 0;
                LocalModels.checkIdleUnload();
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> AiChat.shutdown());
    }

    public static void queueScreen(Supplier<Screen> factory) {
        nextScreen = factory;
    }
}
