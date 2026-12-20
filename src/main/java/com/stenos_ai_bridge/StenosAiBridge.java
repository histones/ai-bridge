package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

public class StenosAiBridge implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("stenos_ai_bridge");

    private static boolean hasOneConfig = false;
    private static Supplier<Screen> nextScreen;
    private static boolean openOneConfigNextTick = false;
    private static int joinDelay = -1;
    private static int idleT = 0;
    private static boolean wasInWorld = false;

    @Override
    public void onInitializeClient() {
        BridgeConfig.get();

        // soft-hook oneconfig if present, fallback cleanly if api ever shifts
        if (FabricLoader.getInstance().isModLoaded("oneconfigv1")) {
            try {
                OneConfigBridge.init();
                hasOneConfig = true;
            } catch (LinkageError | RuntimeException e) {
                LOGGER.warn("OneConfig hook skipped, using standalone screen", e);
                hasOneConfig = false;
            }
        }
    }

    public static void openSettings() {
        if (hasOneConfig) {
            openOneConfigNextTick = true;
        } else {
            nextScreen = () -> new ConfigScreen(null);
        }
    }

    public static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {return;}

        if (openOneConfigNextTick) {
            openOneConfigNextTick = false;
            try {
                if (OneConfigBridge.open()) {return;}
            } catch (LinkageError | RuntimeException e) {
                LOGGER.warn("OneConfig open failed, falling back to standalone screen", e);
                hasOneConfig = false;
            }
            mc.openScreen(new ConfigScreen(null));
            return;
        }

        if (nextScreen != null) {
            Screen s = nextScreen.get();
            nextScreen = null;
            mc.openScreen(s);
        }

        boolean inWorld = mc.player != null;
        if (inWorld&&!wasInWorld&&!BridgeConfig.get().seenWelcome) {
            // wait a bit after join so chat hud is ready
            joinDelay = 60;
        }
        wasInWorld = inWorld;

        if (joinDelay > 0&&--joinDelay == 0) {
            joinDelay = -1;
            if (mc.player != null) {
                BridgeConfig cfg = BridgeConfig.get();
                cfg.seenWelcome = true;
                BridgeConfig.save();
                ChatUi.welcomeBlock();
            }
        }

        if (++idleT >= 200) {
            idleT = 0;
            LocalModels.checkIdleUnload();
        }
    }
}
