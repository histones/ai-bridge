package com.stenos_ai_bridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class Edition {
    private static final String CUR = read();

    private static String read() {
        // baked in by gradle at build time
        try (InputStream in = Edition.class.getResourceAsStream("/assets/stenos_ai_bridge/edition.txt")) {
            if (in == null) {return "all";}
            String s = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim().toLowerCase();
            return switch (s) {
                case "cloud", "local", "qwen" -> s;
                default -> "all";
            };
        } catch (IOException e) {
            return "all";
        }
    }

    public static String id() {return CUR;}
    public static boolean hasCloud() {return CUR.equals("all")||CUR.equals("cloud");}
    public static boolean hasQwen() {return CUR.equals("all")||CUR.equals("local")||CUR.equals("qwen");}
    public static boolean hasSmol() {return CUR.equals("all")||CUR.equals("local");}
    public static boolean hasLocal() {return hasQwen()||hasSmol();}

    public static boolean supports(BridgeConfig.Provider p) {
        if (p == BridgeConfig.Provider.LOCAL_QWEN) {return hasQwen();}
        if (p == BridgeConfig.Provider.LOCAL_SMOL) {return hasSmol();}
        return hasCloud();
    }

    public static BridgeConfig.Provider defaultProvider() {
        if (hasQwen()) {return BridgeConfig.Provider.LOCAL_QWEN;}
        if (hasSmol()) {return BridgeConfig.Provider.LOCAL_SMOL;}
        return BridgeConfig.Provider.GEMINI;
    }

    public static List<BridgeConfig.Provider> availableProviders() {
        List<BridgeConfig.Provider> out = new ArrayList<>();
        for (BridgeConfig.Provider p : BridgeConfig.Provider.values()) {
            if (supports(p)) {out.add(p);}
        }
        return out;
    }
}
