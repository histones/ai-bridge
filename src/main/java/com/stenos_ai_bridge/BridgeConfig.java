package com.stenos_ai_bridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public class BridgeConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("stenos_ai_bridge.json");
    private static BridgeConfig inst;

    public enum Provider {
        LOCAL_QWEN("Local: Qwen2.5 0.5B", true, "qwen"),
        LOCAL_SMOL("Local: SmolLM2 135M", true, "smol"),
        GEMINI("Gemini", false, "gemini-2.5-flash"),
        OPENAI("ChatGPT (OpenAI)", false, "gpt-4.1-mini"),
        CLAUDE("Claude (Anthropic)", false, "claude-haiku-4-5"),
        GROQ("Groq", false, "llama-3.3-70b-versatile"),
        OPENROUTER("OpenRouter", false, "openrouter/free"),
        XAI("xAI (Grok)", false, "grok-3-mini"),
        OLLAMA("Ollama (Local Server)", false, "llama3.2"),
        CUSTOM("Custom OpenAI URL", false, "gpt-4o-mini");

        public final String label;
        public final boolean local;
        public final String defaultModel;

        Provider(String label, boolean local, String defaultModel) {
            this.label = label;
            this.local = local;
            this.defaultModel = defaultModel;
        }
    }

    public enum OutputMode {
        CHAT("Public Chat"),
        PC("Party (/pc)"),
        GC("Guild (/gc)"),
        REPLY("Reply (/r)");

        public final String label;
        OutputMode(String label) {this.label = label;}
    }

    public enum ChatStyle {
        SKYBLOCK("Skyblock", "\u2726", "\u00bb", true, "FFAA00", "55FFFF", "F2F7FF"),
        MINIMAL("Minimal", "", "\u00bb", false, "AAAAAA", "55FFFF", "FFFFFF"),
        CLASSIC("Classic", "", "", true, "55FFFF", "55FFFF", "55FFFF"),
        NEON("Neon", "\u26a1", "|", true, "FF55FF", "55FFFF", "E8FFFF"),
        CLEAN("Clean", "\u2022", ":", false, "55FF55", "FFFFFF", "DDDDDD");

        public final String label, symbol, separator, accentHex, tagHex, textHex;
        public final boolean brackets;

        ChatStyle(String label, String symbol, String separator, boolean brackets,
                  String accentHex, String tagHex, String textHex) {
            this.label = label;
            this.symbol = symbol;
            this.separator = separator;
            this.brackets = brackets;
            this.accentHex = accentHex;
            this.tagHex = tagHex;
            this.textHex = textHex;
        }
    }

    public boolean enabled = true;
    public boolean seenWelcome = false;
    public Provider provider = Edition.defaultProvider();

    public String geminiKey = "";
    public String openaiKey = "";
    public String claudeKey = "";
    public String groqKey = "";
    public String openrouterKey = "";
    public String xaiKey = "";
    public String customKey = "";

    public String geminiModel = Provider.GEMINI.defaultModel;
    public String openaiModel = Provider.OPENAI.defaultModel;
    public String claudeModel = Provider.CLAUDE.defaultModel;
    public String groqModel = Provider.GROQ.defaultModel;
    public String openrouterModel = Provider.OPENROUTER.defaultModel;
    public String xaiModel = Provider.XAI.defaultModel;
    public String ollamaModel = Provider.OLLAMA.defaultModel;
    public String customModel = Provider.CUSTOM.defaultModel;

    public String ollamaUrl = "http://localhost:11434/v1/chat/completions";
    public String customUrl = "http://localhost:1234/v1/chat/completions";

    public int localThreads = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 2));
    public int localIdleUnloadMinutes = 5;
    public boolean fallbackToLocal = Edition.hasLocal();

    public String chatTag = "AI";
    public String mentionTrigger = "AI";
    public String chatPrefixSymbol = ChatStyle.SKYBLOCK.symbol;
    public String chatSeparator = ChatStyle.SKYBLOCK.separator;
    public boolean chatTagBrackets = ChatStyle.SKYBLOCK.brackets;
    public OutputMode outputMode = OutputMode.CHAT;
    public String accentHex = ChatStyle.SKYBLOCK.accentHex;
    public String systemHex = ChatStyle.SKYBLOCK.tagHex;
    public String textHex = ChatStyle.SKYBLOCK.textHex;
    public String approveHex = "55FF55";
    public String denyHex = "FF5555";
    public int historyTurns = 6;
    public int recentChatLines = 0;
    public boolean autoCompact = true;

    public boolean presetChatbot = true;
    public boolean presetSkyblock = false;
    public boolean presetMinimal = false;
    public boolean presetGrok = false;
    public boolean chatSafeMode = true;
    public String customSystemPrompt = "";

    public static BridgeConfig get() {
        if (inst == null) {inst = load();}
        return inst;
    }

    public static void save() {
        if (inst == null) {return;}
        try {
            Files.createDirectories(PATH.getParent());
            try (Writer w = Files.newBufferedWriter(PATH)) {GSON.toJson(inst, w);}
        } catch (IOException e) {
            StenosAiBridge.LOGGER.warn("Failed to save config", e);
        }
    }

    private static BridgeConfig load() {
        if (!Files.exists(PATH)) {
            inst = new BridgeConfig();
            save();
            return inst;
        }
        try (Reader r = Files.newBufferedReader(PATH)) {
            BridgeConfig c = GSON.fromJson(r, BridgeConfig.class);
            if (c == null) {c = new BridgeConfig();}
            // reset provider if switching between jar editions
            if (c.provider == null||!Edition.supports(c.provider)) {c.provider = Edition.defaultProvider();}
            if (!Edition.hasLocal()) {c.fallbackToLocal = false;}
            if (c.outputMode == null) {c.outputMode = OutputMode.CHAT;}
            if (c.chatPrefixSymbol == null) {c.chatPrefixSymbol = ChatStyle.SKYBLOCK.symbol;}
            if (c.chatSeparator == null) {c.chatSeparator = ChatStyle.SKYBLOCK.separator;}
            if (c.accentHex == null) {c.accentHex = ChatStyle.SKYBLOCK.accentHex;}
            if (c.textHex == null) {c.textHex = ChatStyle.SKYBLOCK.textHex;}
            c.localThreads = Math.clamp(c.localThreads, 1, 8);
            c.localIdleUnloadMinutes = Math.clamp(c.localIdleUnloadMinutes, 0, 60);
            c.historyTurns = Math.clamp(c.historyTurns, 0, 20);
            c.recentChatLines = Math.clamp(c.recentChatLines, 0, 15);
            return c;
        } catch (IOException | JsonParseException e) {
            StenosAiBridge.LOGGER.warn("Failed to read config, using defaults", e);
            return new BridgeConfig();
        }
    }

    public void applyChatStyle(ChatStyle s) {
        chatPrefixSymbol = s.symbol;
        chatSeparator = s.separator;
        chatTagBrackets = s.brackets;
        accentHex = s.accentHex;
        systemHex = s.tagHex;
        textHex = s.textHex;
    }

    public String getApiKey(Provider p) {
        String k = switch (p) {
            case GEMINI -> geminiKey;
            case OPENAI -> openaiKey;
            case CLAUDE -> claudeKey;
            case GROQ -> groqKey;
            case OPENROUTER -> openrouterKey;
            case XAI -> xaiKey;
            case CUSTOM -> customKey;
            default -> "";
        };
        return k == null ? "" : k;
    }

    public void setApiKey(Provider p, String key) {
        String v = key == null ? "" : key.trim();
        switch (p) {
            case GEMINI -> geminiKey = v;
            case OPENAI -> openaiKey = v;
            case CLAUDE -> claudeKey = v;
            case GROQ -> groqKey = v;
            case OPENROUTER -> openrouterKey = v;
            case XAI -> xaiKey = v;
            case CUSTOM -> customKey = v;
            default -> {}
        }
    }

    public String getModel(Provider p) {
        String m = switch (p) {
            case LOCAL_QWEN -> "qwen";
            case LOCAL_SMOL -> "smol";
            case GEMINI -> geminiModel;
            case OPENAI -> openaiModel;
            case CLAUDE -> claudeModel;
            case GROQ -> groqModel;
            case OPENROUTER -> openrouterModel;
            case XAI -> xaiModel;
            case OLLAMA -> ollamaModel;
            case CUSTOM -> customModel;
        };
        return (m == null||m.isBlank()) ? p.defaultModel : m;
    }

    public void setModel(Provider p, String model) {
        String v = (model == null||model.isBlank()) ? p.defaultModel : model.trim();
        switch (p) {
            case GEMINI -> geminiModel = v;
            case OPENAI -> openaiModel = v;
            case CLAUDE -> claudeModel = v;
            case GROQ -> groqModel = v;
            case OPENROUTER -> openrouterModel = v;
            case XAI -> xaiModel = v;
            case OLLAMA -> ollamaModel = v;
            case CUSTOM -> customModel = v;
            default -> {}
        }
    }

    public String tagClean() {return (chatTag == null||chatTag.isBlank()) ? "AI" : chatTag.trim();}
    public String tagBracketed() {return "[" + tagClean() + "]";}
    public String mention() {return "@" + (mentionTrigger == null||mentionTrigger.isBlank() ? "AI" : mentionTrigger.trim());}

    public int accentRgb() {return parseHex(accentHex, 0xFFAA00);}
    public int systemRgb() {return parseHex(systemHex, 0x55FFFF);}
    public int textRgb() {return parseHex(textHex, 0xF2F7FF);}
    public int approveRgb() {return parseHex(approveHex, 0x55FF55);}
    public int denyRgb() {return parseHex(denyHex, 0xFF5555);}

    private static int parseHex(String hex, int fb) {
        if (hex == null) {return fb;}
        String s = hex.trim();
        if (s.startsWith("#")) {s = s.substring(1);}
        if (s.length() != 6) {return fb;}
        try {return Integer.parseInt(s, 16);} catch (NumberFormatException e) {return fb;}
    }
}
