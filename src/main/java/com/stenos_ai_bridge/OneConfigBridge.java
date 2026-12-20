package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.annotations.Button;
import org.polyfrost.oneconfig.api.config.v1.annotations.Dropdown;
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider;
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch;
import org.polyfrost.oneconfig.api.config.v1.annotations.Text;
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI;

public class OneConfigBridge extends Config {
    private static OneConfigBridge inst;

    @Switch(title = "Mod Enabled", category = "General")
    public boolean enabled = true;

    @Dropdown(title = "Active AI", category = "General", options = {
            "Local: Qwen2.5 0.5B", "Local: SmolLM2 135M", "Gemini", "ChatGPT (OpenAI)",
            "Claude (Anthropic)", "Groq", "OpenRouter", "xAI (Grok)", "Ollama (Local Server)", "Custom OpenAI URL"
    })
    public int providerIdx = 0;

    @Dropdown(title = "Send Approved Replies To", category = "General", options = {
            "Public Chat", "Party (/pc)", "Guild (/gc)", "Reply (/r)"
    })
    public int outputIdx = 0;

    @Slider(title = "Conversation Memory (Turns)", category = "General", min = 0, max = 15, step = 1)
    public int historyTurns = 6;

    @Switch(title = "Fallback to Local AI on Cloud Error", category = "General")
    public boolean fallbackToLocal = true;

    @Switch(title = "Auto-Compact Cloud History", category = "General")
    public boolean autoCompact = true;

    @Button(title = "Test Active AI", text = "Run Test", category = "General")
    public void testBtn() {
        syncToBridge();
        ChatUi.systemLine("Testing " + BridgeConfig.get().provider.label + "...");
        AiChat.testConnection(BridgeConfig.get(), ChatUi::systemLine);
    }

    @Button(title = "Clear History", text = "Clear", category = "General")
    public void clearBtn() {
        AiChat.resetHistory();
        ChatUi.systemLine("Conversation history cleared!");
    }

    @Text(title = "Gemini API Key", category = "Cloud", subcategory = "Gemini", secure = true, secureShowLast = 3)
    public String geminiKey = "";
    @Text(title = "Gemini Model", category = "Cloud", subcategory = "Gemini")
    public String geminiModel = "gemini-2.5-flash";

    @Text(title = "OpenAI API Key", category = "Cloud", subcategory = "OpenAI", secure = true, secureShowLast = 3)
    public String openaiKey = "";
    @Text(title = "OpenAI Model", category = "Cloud", subcategory = "OpenAI")
    public String openaiModel = "gpt-4.1-mini";

    @Text(title = "Claude API Key", category = "Cloud", subcategory = "Claude", secure = true, secureShowLast = 3)
    public String claudeKey = "";
    @Text(title = "Claude Model", category = "Cloud", subcategory = "Claude")
    public String claudeModel = "claude-haiku-4-5";

    @Text(title = "Groq API Key", category = "Cloud", subcategory = "Other", secure = true, secureShowLast = 3)
    public String groqKey = "";
    @Text(title = "Groq Model", category = "Cloud", subcategory = "Other")
    public String groqModel = "llama-3.3-70b-versatile";

    @Text(title = "OpenRouter API Key", category = "Cloud", subcategory = "Other", secure = true, secureShowLast = 3)
    public String openrouterKey = "";
    @Text(title = "OpenRouter Model", category = "Cloud", subcategory = "Other")
    public String openrouterModel = "openrouter/free";

    @Text(title = "xAI (Grok) API Key", category = "Cloud", subcategory = "Other", secure = true, secureShowLast = 3)
    public String xaiKey = "";
    @Text(title = "xAI Model", category = "Cloud", subcategory = "Other")
    public String xaiModel = "grok-3-mini";

    @Text(title = "Ollama URL", category = "Cloud", subcategory = "Custom / Ollama")
    public String ollamaUrl = "http://localhost:11434/v1/chat/completions";
    @Text(title = "Ollama Model", category = "Cloud", subcategory = "Custom / Ollama")
    public String ollamaModel = "llama3.2";

    @Text(title = "Custom URL", category = "Cloud", subcategory = "Custom / Ollama")
    public String customUrl = "http://localhost:1234/v1/chat/completions";
    @Text(title = "Custom API Key", category = "Cloud", subcategory = "Custom / Ollama", secure = true, secureShowLast = 3)
    public String customKey = "";
    @Text(title = "Custom Model", category = "Cloud", subcategory = "Custom / Ollama")
    public String customModel = "gpt-4o-mini";

    @Slider(title = "Local CPU Threads", category = "Local AI", min = 1, max = 6, step = 1)
    public int localThreads = 2;

    @Slider(title = "Auto-Unload Idle Minutes (0 = Never)", category = "Local AI", min = 0, max = 20, step = 1)
    public int localIdleUnloadMinutes = 5;

    @Button(title = "Unload Local Model From RAM", text = "Unload", category = "Local AI")
    public void unloadBtn() {
        LocalModels.unload();
        ChatUi.systemLine("Unloaded local model!");
    }

    @Switch(title = "Tag Brackets ([AI] vs AI)", category = "Style")
    public boolean chatTagBrackets = true;
    @Text(title = "Prefix Symbol", category = "Style")
    public String chatPrefixSymbol = "\u2726";
    @Text(title = "Separator", category = "Style")
    public String chatSeparator = "\u00bb";
    @Text(title = "Chat Tag", category = "Style")
    public String chatTag = "AI";
    @Text(title = "Mention Trigger (no @)", category = "Style")
    public String mentionTrigger = "AI";
    @Text(title = "Accent Color Hex", category = "Style")
    public String accentHex = "FFAA00";
    @Text(title = "Tag Color Hex", category = "Style")
    public String systemHex = "55FFFF";
    @Text(title = "Text Color Hex", category = "Style")
    public String textHex = "F2F7FF";

    @Switch(title = "MC Chatbot Preset", category = "Presets")
    public boolean presetChatbot = true;
    @Switch(title = "Hypixel Skyblock Preset", category = "Presets")
    public boolean presetSkyblock = false;
    @Switch(title = "Ultra Minimal Preset", category = "Presets")
    public boolean presetMinimal = false;
    @Switch(title = "Grok Tone Preset", category = "Presets")
    public boolean presetGrok = false;
    @Switch(title = "Chat-Safe Mode", category = "Presets")
    public boolean chatSafeMode = true;
    @Slider(title = "Recent Chat Context Lines", category = "Presets", min = 0, max = 10, step = 1)
    public int recentChatLines = 0;
    @Text(title = "Custom System Prompt", category = "Presets", fullWidth = true)
    public String customSystemPrompt = "";

    private OneConfigBridge() {
        super("stenos_ai_bridge.json", "/assets/stenos_ai_bridge/icon.png", "Steno's AI Bridge", Category.UTILITY);
        syncFromBridge();
        loadFrom("stenos_ai_bridge_oc.json");
        syncToBridge();

        // keep bridge config synced whenever user tweaks anything in oneconfig
        String[] keys = {
                "enabled", "providerIdx", "outputIdx", "historyTurns", "fallbackToLocal", "autoCompact",
                "geminiKey", "geminiModel", "openaiKey", "openaiModel", "claudeKey", "claudeModel",
                "groqKey", "groqModel", "openrouterKey", "openrouterModel", "xaiKey", "xaiModel",
                "ollamaUrl", "ollamaModel", "customUrl", "customKey", "customModel",
                "localThreads", "localIdleUnloadMinutes",
                "chatTagBrackets", "chatPrefixSymbol", "chatSeparator", "chatTag", "mentionTrigger",
                "accentHex", "systemHex", "textHex",
                "presetChatbot", "presetSkyblock", "presetMinimal", "presetGrok", "chatSafeMode",
                "recentChatLines", "customSystemPrompt"
        };
        for (String k : keys) {
            addCallback(k, this::syncToBridge);
        }
    }

    public static void init() {
        if (inst == null) {inst = new OneConfigBridge();}
    }

    public static boolean open() {
        if (inst == null) {return false;}
        inst.syncFromBridge();
        OneConfigUI.open(inst);
        return true;
    }

    private void syncFromBridge() {
        BridgeConfig c = BridgeConfig.get();
        enabled = c.enabled;
        providerIdx = c.provider.ordinal();
        outputIdx = c.outputMode.ordinal();
        historyTurns = c.historyTurns;
        fallbackToLocal = c.fallbackToLocal;
        autoCompact = c.autoCompact;
        geminiKey = c.geminiKey;
        geminiModel = c.geminiModel;
        openaiKey = c.openaiKey;
        openaiModel = c.openaiModel;
        claudeKey = c.claudeKey;
        claudeModel = c.claudeModel;
        groqKey = c.groqKey;
        groqModel = c.groqModel;
        openrouterKey = c.openrouterKey;
        openrouterModel = c.openrouterModel;
        xaiKey = c.xaiKey;
        xaiModel = c.xaiModel;
        ollamaUrl = c.ollamaUrl;
        ollamaModel = c.ollamaModel;
        customUrl = c.customUrl;
        customKey = c.customKey;
        customModel = c.customModel;
        localThreads = c.localThreads;
        localIdleUnloadMinutes = c.localIdleUnloadMinutes;
        chatTagBrackets = c.chatTagBrackets;
        chatPrefixSymbol = c.chatPrefixSymbol;
        chatSeparator = c.chatSeparator;
        chatTag = c.chatTag;
        mentionTrigger = c.mentionTrigger;
        accentHex = c.accentHex;
        systemHex = c.systemHex;
        textHex = c.textHex;
        presetChatbot = c.presetChatbot;
        presetSkyblock = c.presetSkyblock;
        presetMinimal = c.presetMinimal;
        presetGrok = c.presetGrok;
        chatSafeMode = c.chatSafeMode;
        recentChatLines = c.recentChatLines;
        customSystemPrompt = c.customSystemPrompt;
    }

    private void syncToBridge() {
        BridgeConfig c = BridgeConfig.get();
        c.enabled = enabled;
        BridgeConfig.Provider[] ps = BridgeConfig.Provider.values();
        BridgeConfig.Provider picked = ps[Math.clamp(providerIdx, 0, ps.length - 1)];
        c.provider = Edition.supports(picked) ? picked : Edition.defaultProvider();
        BridgeConfig.OutputMode[] outs = BridgeConfig.OutputMode.values();
        c.outputMode = outs[Math.clamp(outputIdx, 0, outs.length - 1)];
        c.historyTurns = Math.clamp(historyTurns, 0, 20);
        c.fallbackToLocal = Edition.hasLocal()&&fallbackToLocal;
        c.autoCompact = autoCompact;
        c.geminiKey = geminiKey == null ? "" : geminiKey.trim();
        c.geminiModel = geminiModel;
        c.openaiKey = openaiKey == null ? "" : openaiKey.trim();
        c.openaiModel = openaiModel;
        c.claudeKey = claudeKey == null ? "" : claudeKey.trim();
        c.claudeModel = claudeModel;
        c.groqKey = groqKey == null ? "" : groqKey.trim();
        c.groqModel = groqModel;
        c.openrouterKey = openrouterKey == null ? "" : openrouterKey.trim();
        c.openrouterModel = openrouterModel;
        c.xaiKey = xaiKey == null ? "" : xaiKey.trim();
        c.xaiModel = xaiModel;
        c.ollamaUrl = ollamaUrl;
        c.ollamaModel = ollamaModel;
        c.customUrl = customUrl;
        c.customKey = customKey == null ? "" : customKey.trim();
        c.customModel = customModel;
        c.localThreads = Math.clamp(localThreads, 1, 8);
        c.localIdleUnloadMinutes = Math.clamp(localIdleUnloadMinutes, 0, 60);
        c.chatTagBrackets = chatTagBrackets;
        c.chatPrefixSymbol = chatPrefixSymbol == null ? "" : chatPrefixSymbol.trim();
        c.chatSeparator = chatSeparator == null ? "" : chatSeparator.trim();
        if (chatTag != null&&!chatTag.isBlank()) {c.chatTag = chatTag.trim();}
        if (mentionTrigger != null&&!mentionTrigger.isBlank()) {c.mentionTrigger = mentionTrigger.trim();}
        if (accentHex != null&&!accentHex.isBlank()) {c.accentHex = accentHex.trim();}
        if (systemHex != null&&!systemHex.isBlank()) {c.systemHex = systemHex.trim();}
        if (textHex != null&&!textHex.isBlank()) {c.textHex = textHex.trim();}
        c.presetChatbot = presetChatbot;
        c.presetSkyblock = presetSkyblock;
        c.presetMinimal = presetMinimal;
        c.presetGrok = presetGrok;
        c.chatSafeMode = chatSafeMode;
        c.recentChatLines = Math.clamp(recentChatLines, 0, 15);
        c.customSystemPrompt = customSystemPrompt == null ? "" : customSystemPrompt.trim();
        BridgeConfig.save();
    }
}
