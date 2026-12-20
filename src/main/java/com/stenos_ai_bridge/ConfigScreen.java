package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;

import java.util.ArrayList;
import java.util.List;

public class ConfigScreen extends Screen {
    private enum Tab {
        GENERAL("General"), CLOUD("Cloud"), LOCAL("Local"), STYLE("Style"), PRESETS("Presets");
        final String label;
        Tab(String label) {this.label = label;}
    }

    private static final List<BridgeConfig.Provider> CLOUD_PROVIDERS = List.of(
            BridgeConfig.Provider.GEMINI, BridgeConfig.Provider.OPENAI, BridgeConfig.Provider.CLAUDE,
            BridgeConfig.Provider.GROQ, BridgeConfig.Provider.OPENROUTER, BridgeConfig.Provider.XAI,
            BridgeConfig.Provider.OLLAMA, BridgeConfig.Provider.CUSTOM
    );

    private final Screen parent;
    private final BridgeConfig cfg = BridgeConfig.get();
    private final List<Tab> tabs = new ArrayList<>();
    private final List<TextFieldWidget> fields = new ArrayList<>();

    private Tab tab = Tab.GENERAL;
    private int panelLeft, panelW;
    private BridgeConfig.Provider editingCloud = BridgeConfig.Provider.GEMINI;
    private BridgeConfig.ChatStyle stylePreset = BridgeConfig.ChatStyle.SKYBLOCK;
    private boolean showKey = false;
    private boolean apiKeyEditable = false;
    private String testStatus = "";

    private TextFieldWidget apiKeyBox, modelBox, urlBox, symbolBox, sepBox, tagBox, triggerBox, accentHexBox, tagHexBox, textHexBox, customPromptBox;

    public ConfigScreen(Screen parent) {
        this.parent = parent;
        tabs.add(Tab.GENERAL);
        if (Edition.hasCloud()) {tabs.add(Tab.CLOUD);}
        if (Edition.hasLocal()) {tabs.add(Tab.LOCAL);}
        tabs.add(Tab.STYLE);
        tabs.add(Tab.PRESETS);
        if (!cfg.provider.local&&Edition.hasCloud()) {editingCloud = cfg.provider;}
    }

    @Override
    public void init() {
        buttons.clear();
        fields.clear();
        apiKeyBox = modelBox = urlBox = symbolBox = sepBox = tagBox = triggerBox = accentHexBox = tagHexBox = textHexBox = customPromptBox = null;
        apiKeyEditable = false;

        panelW = Math.min(360, width - 24);
        panelLeft = (width - panelW) / 2;
        int top = 26;
        int tabGap = 4;
        int tabW = (panelW - tabGap * (tabs.size() - 1)) / tabs.size();

        for (int i = 0; i < tabs.size(); i++) {
            ButtonWidget b = new ButtonWidget(10 + i, panelLeft + i * (tabW + tabGap), top, tabW, 20, tabs.get(i).label);
            b.active = (tabs.get(i) != tab);
            buttons.add(b);
        }

        int y = top + 28;
        int half = (panelW - 6) / 2;

        if (tab == Tab.GENERAL) {
            buttons.add(new ButtonWidget(100, panelLeft, y, half, 20, "Enabled: " + onOff(cfg.enabled)));
            if (Edition.hasCloud()&&Edition.hasLocal()) {
                buttons.add(new ButtonWidget(101, panelLeft + half + 6, y, half, 20, "Fallback: " + onOff(cfg.fallbackToLocal)));
            } else if (Edition.hasCloud()) {
                buttons.add(new ButtonWidget(102, panelLeft + half + 6, y, half, 20, "Compact: " + onOff(cfg.autoCompact)));
            } else {
                buttons.add(new ButtonWidget(104, panelLeft + half + 6, y, half, 20, "Send: " + cfg.outputMode.label));
            }
            BridgeConfig.Provider cur = Edition.supports(cfg.provider) ? cfg.provider : Edition.defaultProvider();
            buttons.add(new ButtonWidget(103, panelLeft, y + 25, panelW, 20, "Active AI: " + cur.label));
            if (Edition.hasCloud()) {
                buttons.add(new ButtonWidget(104, panelLeft, y + 50, half, 20, "Send: " + cfg.outputMode.label));
            }
            int memX = Edition.hasCloud() ? panelLeft + half + 6 : panelLeft;
            int memW = Edition.hasCloud() ? half : panelW;
            buttons.add(new ButtonWidget(105, memX, y + 50, memW, 20, "Memory: " + (cfg.historyTurns == 0 ? "Off" : cfg.historyTurns + " turns")));
            buttons.add(new ButtonWidget(106, panelLeft, y + 76, half, 20, "Test Active AI"));
            buttons.add(new ButtonWidget(107, panelLeft + half + 6, y + 76, half, 20, "Clear History"));
        } else if (tab == Tab.CLOUD) {
            buttons.add(new ButtonWidget(200, panelLeft, y, panelW - 92, 20, "Provider: " + editingCloud.label));
            buttons.add(new ButtonWidget(201, panelLeft + panelW - 88, y, 88, 20, "Use This"));
            y += 28;
            if (editingCloud != BridgeConfig.Provider.OLLAMA) {
                y += 12;
                apiKeyBox = addField(1, panelLeft, y, panelW - 58, 20, 256);
                String raw = cfg.getApiKey(editingCloud);
                apiKeyBox.setText(showKey ? raw : maskKey(raw));
                apiKeyEditable = showKey||raw.isEmpty();
                apiKeyBox.setEditable(apiKeyEditable);
                buttons.add(new ButtonWidget(202, panelLeft + panelW - 54, y, 54, 20, showKey ? "Hide" : "Edit"));
                y += 26;
            }
            y += 12;
            modelBox = addField(2, panelLeft, y, panelW, 20, 128);
            modelBox.setText(cfg.getModel(editingCloud));
            y += 26;
            if (editingCloud == BridgeConfig.Provider.OLLAMA||editingCloud == BridgeConfig.Provider.CUSTOM) {
                y += 12;
                urlBox = addField(3, panelLeft, y, panelW, 20, 256);
                urlBox.setText(editingCloud == BridgeConfig.Provider.OLLAMA ? cfg.ollamaUrl : cfg.customUrl);
            }
        } else if (tab == Tab.LOCAL) {
            if (Edition.hasQwen()&&Edition.hasSmol()) {
                buttons.add(new ButtonWidget(300, panelLeft, y, half, 20, "Use Qwen2.5 0.5B"));
                buttons.add(new ButtonWidget(301, panelLeft + half + 6, y, half, 20, "Use SmolLM2 135M"));
                y += 26;
            }
            buttons.add(new ButtonWidget(302, panelLeft, y, half, 20, "CPU Cap: " + cfg.localThreads + "t"));
            buttons.add(new ButtonWidget(303, panelLeft + half + 6, y, half, 20, "Auto-Unload: " + (cfg.localIdleUnloadMinutes == 0 ? "Never" : cfg.localIdleUnloadMinutes + "m")));
            buttons.add(new ButtonWidget(304, panelLeft, y + 26, panelW, 20, "Unload Local Model"));
        } else if (tab == Tab.STYLE) {
            buttons.add(new ButtonWidget(400, panelLeft, y, half, 20, "Theme: " + stylePreset.label));
            buttons.add(new ButtonWidget(401, panelLeft + half + 6, y, half, 20, "Brackets: " + onOff(cfg.chatTagBrackets)));
            symbolBox = addField(10, panelLeft, y + 34, half, 18, 8);
            symbolBox.setText(cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol);
            sepBox = addField(11, panelLeft + half + 6, y + 34, half, 18, 8);
            sepBox.setText(cfg.chatSeparator == null ? "" : cfg.chatSeparator);
            tagBox = addField(12, panelLeft, y + 66, half, 18, 16);
            tagBox.setText(cfg.tagClean());
            triggerBox = addField(13, panelLeft + half + 6, y + 66, half, 18, 16);
            triggerBox.setText(cfg.mentionTrigger == null ? "AI" : cfg.mentionTrigger);
            int third = (panelW - 8) / 3;
            accentHexBox = addField(14, panelLeft, y + 98, third, 18, 7);
            accentHexBox.setText(cfg.accentHex);
            tagHexBox = addField(15, panelLeft + third + 4, y + 98, third, 18, 7);
            tagHexBox.setText(cfg.systemHex);
            textHexBox = addField(16, panelLeft + (third + 4) * 2, y + 98, third, 18, 7);
            textHexBox.setText(cfg.textHex);
        } else {
            buttons.add(new ButtonWidget(500, panelLeft, y, half, 20, "MC Chatbot: " + onOff(cfg.presetChatbot)));
            buttons.add(new ButtonWidget(501, panelLeft + half + 6, y, half, 20, "Skyblock: " + onOff(cfg.presetSkyblock)));
            buttons.add(new ButtonWidget(502, panelLeft, y + 24, half, 20, "Minimal: " + onOff(cfg.presetMinimal)));
            buttons.add(new ButtonWidget(503, panelLeft + half + 6, y + 24, half, 20, "Grok Tone: " + onOff(cfg.presetGrok)));
            buttons.add(new ButtonWidget(504, panelLeft, y + 48, half, 20, "Chat-Safe: " + onOff(cfg.chatSafeMode)));
            buttons.add(new ButtonWidget(505, panelLeft + half + 6, y + 48, half, 20, "Recent Chat: " + (cfg.recentChatLines == 0 ? "Off" : cfg.recentChatLines + " lines")));
            int py = y + 84;
            if (Edition.hasCloud()) {
                buttons.add(new ButtonWidget(506, panelLeft, y + 72, panelW, 20, "Auto-Compact Cloud: " + onOff(cfg.autoCompact)));
                py = y + 108;
            }
            customPromptBox = addField(20, panelLeft, py, panelW, 18, 400);
            customPromptBox.setText(cfg.customSystemPrompt == null ? "" : cfg.customSystemPrompt);
        }

        buttons.add(new ButtonWidget(999, width / 2 - 70, height - 26, 140, 20, "Done"));
    }

    private TextFieldWidget addField(int id, int x, int y, int w, int h, int max) {
        TextFieldWidget f = new TextFieldWidget(id, textRenderer, x, y, w, h);
        f.setMaxLength(max);
        fields.add(f);
        return f;
    }

    @Override
    protected void buttonClicked(ButtonWidget b) {
        if (b.id >= 10&&b.id < 10 + tabs.size()) {
            saveBoxes();
            tab = tabs.get(b.id - 10);
            init();
            return;
        }
        switch (b.id) {
            case 100 -> {cfg.enabled = !cfg.enabled; init();}
            case 101 -> {cfg.fallbackToLocal = !cfg.fallbackToLocal; init();}
            case 102, 506 -> {cfg.autoCompact = !cfg.autoCompact; init();}
            case 103 -> {
                List<BridgeConfig.Provider> ps = Edition.availableProviders();
                int idx = Math.max(0, ps.indexOf(cfg.provider));
                cfg.provider = ps.get((idx + 1) % ps.size());
                if (!cfg.provider.local) {editingCloud = cfg.provider;}
                testStatus = "";
                init();
            }
            case 104 -> {
                BridgeConfig.OutputMode[] ms = BridgeConfig.OutputMode.values();
                cfg.outputMode = ms[(cfg.outputMode.ordinal() + 1) % ms.length];
                init();
            }
            case 105 -> {cfg.historyTurns = nextIn(cfg.historyTurns, 0, 2, 4, 6, 10, 15); init();}
            case 106 -> {
                saveBoxes();
                BridgeConfig.save();
                testStatus = "Testing " + cfg.provider.label + "...";
                AiChat.testConnection(cfg, r -> testStatus = r);
            }
            case 107 -> {AiChat.resetHistory(); testStatus = "Conversation history cleared!";}
            case 200 -> {
                saveBoxes();
                int idx = Math.max(0, CLOUD_PROVIDERS.indexOf(editingCloud));
                editingCloud = CLOUD_PROVIDERS.get((idx + 1) % CLOUD_PROVIDERS.size());
                init();
            }
            case 201 -> {saveBoxes(); cfg.provider = editingCloud; BridgeConfig.save(); testStatus = "Active AI set to " + editingCloud.label + "!";}
            case 202 -> {saveBoxes(); showKey = !showKey; init();}
            case 300 -> {cfg.provider = BridgeConfig.Provider.LOCAL_QWEN; BridgeConfig.save(); testStatus = "Switched to Local: Qwen2.5 0.5B!"; init();}
            case 301 -> {cfg.provider = BridgeConfig.Provider.LOCAL_SMOL; BridgeConfig.save(); testStatus = "Switched to Local: SmolLM2 135M!"; init();}
            case 302 -> {cfg.localThreads = nextIn(cfg.localThreads, 1, 2, 3, 4, 6); init();}
            case 303 -> {cfg.localIdleUnloadMinutes = nextIn(cfg.localIdleUnloadMinutes, 0, 2, 5, 10, 20); init();}
            case 304 -> {LocalModels.unload(); testStatus = "Unloaded local model!"; init();}
            case 400 -> {
                BridgeConfig.ChatStyle[] ss = BridgeConfig.ChatStyle.values();
                stylePreset = ss[(stylePreset.ordinal() + 1) % ss.length];
                cfg.applyChatStyle(stylePreset);
                init();
            }
            case 401 -> {cfg.chatTagBrackets = !cfg.chatTagBrackets; init();}
            case 500 -> {cfg.presetChatbot = !cfg.presetChatbot; init();}
            case 501 -> {cfg.presetSkyblock = !cfg.presetSkyblock; init();}
            case 502 -> {cfg.presetMinimal = !cfg.presetMinimal; init();}
            case 503 -> {cfg.presetGrok = !cfg.presetGrok; init();}
            case 504 -> {cfg.chatSafeMode = !cfg.chatSafeMode; init();}
            case 505 -> {cfg.recentChatLines = nextIn(cfg.recentChatLines, 0, 5, 10); init();}
            case 999 -> {saveBoxes(); BridgeConfig.save(); Minecraft.getInstance().openScreen(parent);}
            default -> {}
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int btn) {
        super.mouseClicked(x, y, btn);
        for (TextFieldWidget f : fields) {f.mouseClicked(x, y, btn);}
    }

    @Override
    protected void keyPressed(char chr, int key) {
        for (TextFieldWidget f : fields) {
            if (f.isFocused()) {
                f.keyPressed(chr, key);
                if (key != 1) {return;}
            }
        }
        super.keyPressed(chr, key);
    }

    @Override
    public void tick() {
        for (TextFieldWidget f : fields) {f.tick();}
    }

    @Override
    public void removed() {
        saveBoxes();
        BridgeConfig.save();
    }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        renderBackground();
        super.render(mouseX, mouseY, delta);
        for (TextFieldWidget f : fields) {f.render();}

        drawCenteredString(textRenderer, "Steno's AI Bridge", width / 2, 10, 0xFFFFFF);
        int y = 54;
        int half = (panelW - 6) / 2;

        if (tab == Tab.GENERAL) {
            String info = cfg.provider.local
                    ? "Local model active (no API key needed)."
                    : "Cloud model: " + cfg.getModel(cfg.provider) + (cfg.getApiKey(cfg.provider).isBlank()&&cfg.provider != BridgeConfig.Provider.OLLAMA ? " (missing key)" : " (key set)");
            drawString(textRenderer, info, panelLeft, y + 104, 0xCCCCCC);
            String cmds = Edition.hasCloud() ? "/ai <msg> | /ai model <name> | /ai compact | /ai reset | /ai cancel" : "/ai <msg> | /ai model <name> | /ai reset | /ai cancel";
            drawString(textRenderer, cmds, panelLeft, y + 118, 0x888888);
        } else if (tab == Tab.CLOUD) {
            int cy = y + 28;
            if (editingCloud != BridgeConfig.Provider.OLLAMA) {
                drawString(textRenderer, "API Key (" + editingCloud.label + ")", panelLeft, cy, 0xDDDDDD);
                cy += 38;
            }
            drawString(textRenderer, "Model ID (default: " + editingCloud.defaultModel + ")", panelLeft, cy, 0xDDDDDD);
            cy += 38;
            if (editingCloud == BridgeConfig.Provider.OLLAMA||editingCloud == BridgeConfig.Provider.CUSTOM) {
                drawString(textRenderer, "Endpoint URL", panelLeft, cy, 0xDDDDDD);
            } else {
                drawString(textRenderer, "Click 'Edit' to paste or change your API key.", panelLeft, cy, 0x888888);
            }
        } else if (tab == Tab.LOCAL) {
            int ly = y + (Edition.hasQwen()&&Edition.hasSmol() ? 80 : 54);
            String status = LocalModels.isLoaded() ? "Loaded: " + LocalModels.loadedModelName() : "Loaded: None (0 MB)";
            drawString(textRenderer, status, panelLeft, ly, 0xCCCCCC);
            long mb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
            String ram = "MC RAM: " + mb + " MB" + (Edition.hasSmol()&&LocalModels.isHeapTightForQwen() ? " (SmolLM2 recommended under 2.6 GB)" : "");
            drawString(textRenderer, ram, panelLeft, ly + 14, (Edition.hasSmol()&&LocalModels.isHeapTightForQwen()) ? 0xFFAA55 : 0x88CC88);
        } else if (tab == Tab.STYLE) {
            int third = (panelW - 8) / 3;
            drawString(textRenderer, "Prefix Symbol", panelLeft, y + 24, 0xDDDDDD);
            drawString(textRenderer, "Separator", panelLeft + half + 6, y + 24, 0xDDDDDD);
            drawString(textRenderer, "Chat Tag", panelLeft, y + 56, 0xDDDDDD);
            drawString(textRenderer, "Mention Trigger (no @)", panelLeft + half + 6, y + 56, 0xDDDDDD);
            drawString(textRenderer, "Accent Hex", panelLeft, y + 88, 0xDDDDDD);
            drawString(textRenderer, "Tag Hex", panelLeft + third + 4, y + 88, 0xDDDDDD);
            drawString(textRenderer, "Text Hex", panelLeft + (third + 4) * 2, y + 88, 0xDDDDDD);
            String sym = symbolBox != null ? symbolBox.getText().trim() : cfg.chatPrefixSymbol;
            String sep = sepBox != null ? sepBox.getText().trim() : cfg.chatSeparator;
            String tag = (tagBox != null&&!tagBox.getText().isBlank()) ? tagBox.getText().trim() : cfg.tagClean();
            String preview = (sym.isEmpty() ? "" : sym + " ") + (cfg.chatTagBrackets ? "[" + tag + "]" : tag) + (sep.isEmpty() ? " " : " " + sep + " ") + "Hello from chat!";
            drawString(textRenderer, "Preview: " + preview, panelLeft, y + 124, cfg.systemRgb());
        } else {
            drawString(textRenderer, "Custom System Prompt", panelLeft, Edition.hasCloud() ? y + 97 : y + 73, 0xDDDDDD);
        }

        if (!testStatus.isEmpty()) {
            String shown = textRenderer.trim(testStatus, Math.max(80, width - 24));
            drawCenteredString(textRenderer, shown, width / 2, height - 40, 0x55FFFF);
        }
    }

    private void saveBoxes() {
        // only save key when unlocked so we dont overwrite with ****
        if (apiKeyBox != null&&apiKeyEditable) {cfg.setApiKey(editingCloud, apiKeyBox.getText());}
        if (modelBox != null) {cfg.setModel(editingCloud, modelBox.getText());}
        if (urlBox != null&&!urlBox.getText().isBlank()) {
            String v = urlBox.getText().trim();
            if (editingCloud == BridgeConfig.Provider.OLLAMA) {cfg.ollamaUrl = v;}
            else if (editingCloud == BridgeConfig.Provider.CUSTOM) {cfg.customUrl = v;}
        }
        if (symbolBox != null) {cfg.chatPrefixSymbol = symbolBox.getText().trim();}
        if (sepBox != null) {cfg.chatSeparator = sepBox.getText().trim();}
        if (tagBox != null&&!tagBox.getText().isBlank()) {cfg.chatTag = tagBox.getText().trim();}
        if (triggerBox != null&&!triggerBox.getText().isBlank()) {cfg.mentionTrigger = triggerBox.getText().trim();}
        if (accentHexBox != null&&!accentHexBox.getText().isBlank()) {cfg.accentHex = accentHexBox.getText().trim();}
        if (tagHexBox != null&&!tagHexBox.getText().isBlank()) {cfg.systemHex = tagHexBox.getText().trim();}
        if (textHexBox != null&&!textHexBox.getText().isBlank()) {cfg.textHex = textHexBox.getText().trim();}
        if (customPromptBox != null) {cfg.customSystemPrompt = customPromptBox.getText().trim();}
    }

    private static String onOff(boolean v) {return v ? "ON" : "OFF";}

    private static String maskKey(String key) {
        if (key == null||key.isEmpty()) {return "";}
        if (key.length() <= 6) {return "******";}
        return key.substring(0, 3) + "****" + key.substring(key.length() - 3);
    }

    private static int nextIn(int cur, int... opts) {
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == cur) {return opts[(i + 1) % opts.length];}
        }
        return opts[0];
    }
}
