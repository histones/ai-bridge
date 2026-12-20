package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public class ConfigScreen extends Screen {
    private enum Tab {
        GENERAL("General"),
        CLOUD("Cloud"),
        LOCAL("Local"),
        STYLE("Style"),
        PRESETS("Presets");

        final String label;
        Tab(String label) { this.label = label; }
    }

    private static final List<BridgeConfig.Provider> CLOUD_PROVIDERS = List.of(
            BridgeConfig.Provider.GEMINI,
            BridgeConfig.Provider.OPENAI,
            BridgeConfig.Provider.CLAUDE,
            BridgeConfig.Provider.GROQ,
            BridgeConfig.Provider.OPENROUTER,
            BridgeConfig.Provider.XAI,
            BridgeConfig.Provider.OLLAMA,
            BridgeConfig.Provider.CUSTOM
    );

    private final Screen parent;
    private final BridgeConfig cfg = BridgeConfig.get();
    private final List<Tab> tabs = new ArrayList<>();

    private Tab tab = Tab.GENERAL;
    private int panelLeft;
    private int panelW;
    private BridgeConfig.Provider editingCloud = BridgeConfig.Provider.GEMINI;
    private BridgeConfig.ChatStyle stylePreset = BridgeConfig.ChatStyle.SKYBLOCK;
    private boolean showKey = false;
    private boolean apiKeyEditable = false;
    private String testStatus = "";

    private EditBox apiKeyBox;
    private EditBox modelBox;
    private EditBox urlBox;
    private EditBox symbolBox;
    private EditBox sepBox;
    private EditBox tagBox;
    private EditBox triggerBox;
    private EditBox accentHexBox;
    private EditBox tagHexBox;
    private EditBox textHexBox;
    private EditBox customPromptBox;

    public ConfigScreen(Screen parent) {
        super(Component.literal("Steno's AI Bridge"));
        this.parent = parent;
        tabs.add(Tab.GENERAL);
        if (Edition.hasCloud()) tabs.add(Tab.CLOUD);
        if (Edition.hasLocal()) tabs.add(Tab.LOCAL);
        tabs.add(Tab.STYLE);
        tabs.add(Tab.PRESETS);

        if (!cfg.provider.local&&Edition.hasCloud()) {editingCloud = cfg.provider;}
    }

    @Override
    protected void init() {
        clearWidgets();
        apiKeyBox = null;
        apiKeyEditable = false;
        modelBox = null;
        urlBox = null;
        symbolBox = null;
        sepBox = null;
        tagBox = null;
        triggerBox = null;
        accentHexBox = null;
        tagHexBox = null;
        textHexBox = null;
        customPromptBox = null;

        panelW = Math.min(360, width - 24);
        panelLeft = (width - panelW) / 2;
        int top = 26;
        int tabGap = 4;
        int tabW = (panelW - tabGap * (tabs.size() - 1)) / tabs.size();

        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            Button btn = Button.builder(Component.literal(t.label), b -> {
                saveBoxes();
                tab = t;
                init();
            }).bounds(panelLeft + i * (tabW + tabGap), top, tabW, 20).build();
            btn.active = (t != tab);
            addRenderableWidget(btn);
        }

        int y = top + 28;
        int half = (panelW - 6) / 2;

        if (tab == Tab.GENERAL) {
            addRenderableWidget(CycleButton.onOffBuilder(cfg.enabled)
                    .create(panelLeft, y, half, 20, Component.literal("Mod Enabled"), (b, v) -> cfg.enabled = v));

            if (Edition.hasCloud() && Edition.hasLocal()) {
                addRenderableWidget(CycleButton.onOffBuilder(cfg.fallbackToLocal)
                        .create(panelLeft + half + 6, y, half, 20, Component.literal("Local Fallback"), (b, v) -> cfg.fallbackToLocal = v));
            } else if (Edition.hasCloud()) {
                addRenderableWidget(CycleButton.onOffBuilder(cfg.autoCompact)
                        .create(panelLeft + half + 6, y, half, 20, Component.literal("Auto-Compact"), (b, v) -> cfg.autoCompact = v));
            } else {
                addRenderableWidget(CycleButton.builder((BridgeConfig.OutputMode m) -> Component.literal(m.label), cfg.outputMode)
                        .withValues(BridgeConfig.OutputMode.values())
                        .create(panelLeft + half + 6, y, half, 20, Component.literal("Send To"), (b, v) -> cfg.outputMode = v));
            }

            List<BridgeConfig.Provider> providers = Edition.availableProviders();
            BridgeConfig.Provider current = Edition.supports(cfg.provider) ? cfg.provider : Edition.defaultProvider();
            addRenderableWidget(CycleButton.builder((BridgeConfig.Provider p) -> Component.literal(p.label), current)
                    .withValues(providers)
                    .create(panelLeft, y + 25, panelW, 20, Component.literal("Active AI"), (b, v) -> {
                        cfg.provider = v;
                        if (!v.local) editingCloud = v;
                        testStatus = "";
                        init();
                    }));

            if (Edition.hasCloud()) {
                addRenderableWidget(CycleButton.builder((BridgeConfig.OutputMode m) -> Component.literal(m.label), cfg.outputMode)
                        .withValues(BridgeConfig.OutputMode.values())
                        .create(panelLeft, y + 50, half, 20, Component.literal("Send To"), (b, v) -> cfg.outputMode = v));
            }

            Integer[] memOpts = {0, 2, 4, 6, 10, 15};
            int memX = Edition.hasCloud() ? panelLeft + half + 6 : panelLeft;
            int memW = Edition.hasCloud() ? half : panelW;
            addRenderableWidget(CycleButton.builder((Integer n) -> Component.literal(n == 0 ? "Off" : n + " turns"), pickOption(cfg.historyTurns, memOpts))
                    .withValues(memOpts)
                    .create(memX, y + 50, memW, 20, Component.literal("Memory"), (b, v) -> cfg.historyTurns = v));

            addRenderableWidget(Button.builder(Component.literal("Test Active AI"), b -> {
                saveBoxes();
                BridgeConfig.save();
                testStatus = "Testing " + cfg.provider.label + "...";
                AiChat.testConnection(cfg, result -> testStatus = result);
            }).bounds(panelLeft, y + 76, half, 20).build());

            addRenderableWidget(Button.builder(Component.literal("Clear History"), b -> {
                AiChat.resetHistory();
                testStatus = "Conversation history cleared!";
            }).bounds(panelLeft + half + 6, y + 76, half, 20).build());
        } else if (tab == Tab.CLOUD) {
            addRenderableWidget(CycleButton.builder((BridgeConfig.Provider p) -> Component.literal(p.label), editingCloud)
                    .withValues(CLOUD_PROVIDERS)
                    .create(panelLeft, y, panelW - 92, 20, Component.literal("Provider"), (b, v) -> {
                        saveBoxes();
                        editingCloud = v;
                        init();
                    }));

            addRenderableWidget(Button.builder(Component.literal("Use This"), b -> {
                saveBoxes();
                cfg.provider = editingCloud;
                BridgeConfig.save();
                testStatus = "Active AI set to " + editingCloud.label + "!";
            }).bounds(panelLeft + panelW - 88, y, 88, 20).build());
            y += 28;

            if (editingCloud != BridgeConfig.Provider.OLLAMA) {
                y += 12;
                apiKeyBox = new EditBox(font, panelLeft, y, panelW - 58, 20, Component.literal("API Key"));
                apiKeyBox.setMaxLength(256);
                String rawKey = cfg.getApiKey(editingCloud);
                apiKeyBox.setValue(showKey ? rawKey : maskKey(rawKey));
                apiKeyEditable = showKey || rawKey.isEmpty();
                apiKeyBox.setEditable(apiKeyEditable);
                addRenderableWidget(apiKeyBox);

                addRenderableWidget(Button.builder(Component.literal(showKey ? "Hide" : "Edit"), b -> {
                    saveBoxes();
                    showKey = !showKey;
                    init();
                }).bounds(panelLeft + panelW - 54, y, 54, 20).build());
                y += 26;
            }

            y += 12;
            modelBox = new EditBox(font, panelLeft, y, panelW, 20, Component.literal("Model ID"));
            modelBox.setMaxLength(128);
            modelBox.setValue(cfg.getModel(editingCloud));
            addRenderableWidget(modelBox);
            y += 26;

            if (editingCloud == BridgeConfig.Provider.OLLAMA || editingCloud == BridgeConfig.Provider.CUSTOM) {
                y += 12;
                urlBox = new EditBox(font, panelLeft, y, panelW, 20, Component.literal("URL"));
                urlBox.setMaxLength(256);
                urlBox.setValue(editingCloud == BridgeConfig.Provider.OLLAMA ? cfg.ollamaUrl : cfg.customUrl);
                addRenderableWidget(urlBox);
            }
        } else if (tab == Tab.LOCAL) {
            if (Edition.hasQwen() && Edition.hasSmol()) {
                addRenderableWidget(Button.builder(Component.literal("Use Qwen2.5 0.5B (Smart)"), b -> {
                    cfg.provider = BridgeConfig.Provider.LOCAL_QWEN;
                    BridgeConfig.save();
                    testStatus = "Switched to Local: Qwen2.5 0.5B!";
                    init();
                }).bounds(panelLeft, y, half, 20).build());

                addRenderableWidget(Button.builder(Component.literal("Use SmolLM2 135M (Fast)"), b -> {
                    cfg.provider = BridgeConfig.Provider.LOCAL_SMOL;
                    BridgeConfig.save();
                    testStatus = "Switched to Local: SmolLM2 135M!";
                    init();
                }).bounds(panelLeft + half + 6, y, half, 20).build());
                y += 26;
            }

            Integer[] threadOpts = {1, 2, 3, 4, 6};
            addRenderableWidget(CycleButton.builder((Integer n) -> Component.literal(n + (n == 1 ? " thread" : " threads")), pickOption(cfg.localThreads, threadOpts))
                    .withValues(threadOpts)
                    .create(panelLeft, y, half, 20, Component.literal("CPU Cap"), (b, v) -> cfg.localThreads = v));

            Integer[] idleOpts = {0, 2, 5, 10, 20};
            addRenderableWidget(CycleButton.builder((Integer n) -> Component.literal(n == 0 ? "Never" : n + " min"), pickOption(cfg.localIdleUnloadMinutes, idleOpts))
                    .withValues(idleOpts)
                    .create(panelLeft + half + 6, y, half, 20, Component.literal("Auto-Unload"), (b, v) -> cfg.localIdleUnloadMinutes = v));

            addRenderableWidget(Button.builder(Component.literal("Unload Local Model"), b -> {
                LocalModels.unload();
                testStatus = "Unloaded local model!";
                init();
            }).bounds(panelLeft, y + 26, panelW, 20).build());
        } else if (tab == Tab.STYLE) {
            addRenderableWidget(CycleButton.builder((BridgeConfig.ChatStyle s) -> Component.literal(s.label), stylePreset)
                    .withValues(BridgeConfig.ChatStyle.values())
                    .create(panelLeft, y, half, 20, Component.literal("Theme"), (b, v) -> {
                        stylePreset = v;
                        cfg.applyChatStyle(v);
                        init();
                    }));

            addRenderableWidget(CycleButton.onOffBuilder(cfg.chatTagBrackets)
                    .create(panelLeft + half + 6, y, half, 20, Component.literal("Brackets"), (b, v) -> cfg.chatTagBrackets = v));

            symbolBox = new EditBox(font, panelLeft, y + 34, half, 18, Component.literal("Symbol"));
            symbolBox.setMaxLength(8);
            symbolBox.setValue(cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol);
            addRenderableWidget(symbolBox);

            sepBox = new EditBox(font, panelLeft + half + 6, y + 34, half, 18, Component.literal("Separator"));
            sepBox.setMaxLength(8);
            sepBox.setValue(cfg.chatSeparator == null ? "" : cfg.chatSeparator);
            addRenderableWidget(sepBox);

            tagBox = new EditBox(font, panelLeft, y + 66, half, 18, Component.literal("Tag"));
            tagBox.setMaxLength(16);
            tagBox.setValue(cfg.tagClean());
            addRenderableWidget(tagBox);

            triggerBox = new EditBox(font, panelLeft + half + 6, y + 66, half, 18, Component.literal("Trigger"));
            triggerBox.setMaxLength(16);
            triggerBox.setValue(cfg.mentionTrigger == null ? "AI" : cfg.mentionTrigger);
            addRenderableWidget(triggerBox);

            int third = (panelW - 8) / 3;
            accentHexBox = new EditBox(font, panelLeft, y + 98, third, 18, Component.literal("Accent Hex"));
            accentHexBox.setMaxLength(7);
            accentHexBox.setValue(cfg.accentHex);
            addRenderableWidget(accentHexBox);

            tagHexBox = new EditBox(font, panelLeft + third + 4, y + 98, third, 18, Component.literal("Tag Hex"));
            tagHexBox.setMaxLength(7);
            tagHexBox.setValue(cfg.systemHex);
            addRenderableWidget(tagHexBox);

            textHexBox = new EditBox(font, panelLeft + (third + 4) * 2, y + 98, third, 18, Component.literal("Text Hex"));
            textHexBox.setMaxLength(7);
            textHexBox.setValue(cfg.textHex);
            addRenderableWidget(textHexBox);
        } else {
            addRenderableWidget(CycleButton.onOffBuilder(cfg.presetChatbot)
                    .create(panelLeft, y, half, 20, Component.literal("MC Chatbot"), (b, v) -> cfg.presetChatbot = v));
            addRenderableWidget(CycleButton.onOffBuilder(cfg.presetSkyblock)
                    .create(panelLeft + half + 6, y, half, 20, Component.literal("Skyblock"), (b, v) -> cfg.presetSkyblock = v));

            addRenderableWidget(CycleButton.onOffBuilder(cfg.presetMinimal)
                    .create(panelLeft, y + 24, half, 20, Component.literal("Ultra Minimal"), (b, v) -> cfg.presetMinimal = v));
            addRenderableWidget(CycleButton.onOffBuilder(cfg.presetGrok)
                    .create(panelLeft + half + 6, y + 24, half, 20, Component.literal("Grok Tone"), (b, v) -> cfg.presetGrok = v));

            addRenderableWidget(CycleButton.onOffBuilder(cfg.chatSafeMode)
                    .create(panelLeft, y + 48, half, 20, Component.literal("Chat-Safe"), (b, v) -> cfg.chatSafeMode = v));

            Integer[] chatOpts = {0, 5, 10};
            addRenderableWidget(CycleButton.builder((Integer n) -> Component.literal(n == 0 ? "Off" : n + " lines"), pickOption(cfg.recentChatLines, chatOpts))
                    .withValues(chatOpts)
                    .create(panelLeft + half + 6, y + 48, half, 20, Component.literal("Recent Chat"), (b, v) -> cfg.recentChatLines = v));

            int promptY = y + 84;
            if (Edition.hasCloud()) {
                addRenderableWidget(CycleButton.onOffBuilder(cfg.autoCompact)
                        .create(panelLeft, y + 72, panelW, 20, Component.literal("Auto-Compact Cloud History"), (b, v) -> cfg.autoCompact = v));
                promptY = y + 108;
            }

            customPromptBox = new EditBox(font, panelLeft, promptY, panelW, 18, Component.literal("Custom System Prompt"));
            customPromptBox.setMaxLength(400);
            customPromptBox.setValue(cfg.customSystemPrompt == null ? "" : cfg.customSystemPrompt);
            addRenderableWidget(customPromptBox);
        }

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> {
            saveBoxes();
            BridgeConfig.save();
            minecraft.gui.setScreen(parent);
        }).bounds(width / 2 - 70, height - 26, 140, 20).build());
    }

    private void saveBoxes() {
        // only save key when unlocked so we dont overwrite with ****
        if (apiKeyBox != null&&apiKeyEditable) {cfg.setApiKey(editingCloud, apiKeyBox.getValue());}
        if (modelBox != null) {cfg.setModel(editingCloud, modelBox.getValue());}
        if (urlBox != null&&!urlBox.getValue().isBlank()) {
            String v = urlBox.getValue().trim();
            if (editingCloud == BridgeConfig.Provider.OLLAMA) {cfg.ollamaUrl = v;}
            else if (editingCloud == BridgeConfig.Provider.CUSTOM) {cfg.customUrl = v;}
        }
        if (symbolBox != null) {cfg.chatPrefixSymbol = symbolBox.getValue().trim();}
        if (sepBox != null) {cfg.chatSeparator = sepBox.getValue().trim();}
        if (tagBox != null&&!tagBox.getValue().isBlank()) {cfg.chatTag = tagBox.getValue().trim();}
        if (triggerBox != null&&!triggerBox.getValue().isBlank()) {cfg.mentionTrigger = triggerBox.getValue().trim();}
        if (accentHexBox != null&&!accentHexBox.getValue().isBlank()) {cfg.accentHex = accentHexBox.getValue().trim();}
        if (tagHexBox != null&&!tagHexBox.getValue().isBlank()) {cfg.systemHex = tagHexBox.getValue().trim();}
        if (textHexBox != null&&!textHexBox.getValue().isBlank()) {cfg.textHex = textHexBox.getValue().trim();}
        if (customPromptBox != null) {cfg.customSystemPrompt = customPromptBox.getValue().trim();}
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);

        int y = 54;
        int half = (panelW - 6) / 2;

        if (tab == Tab.GENERAL) {
            String info = cfg.provider.local
                    ? "Local model active (no API key needed)."
                    : "Cloud model: " + cfg.getModel(cfg.provider) + (cfg.getApiKey(cfg.provider).isBlank() && cfg.provider != BridgeConfig.Provider.OLLAMA ? " (missing key)" : " (key set)");
            graphics.text(font, info, panelLeft, y + 104, 0xFFCCCCCC);
            String cmds = Edition.hasCloud()
                    ? "/ai <msg> | /ai model <name> | /ai compact | /ai reset | /ai cancel"
                    : "/ai <msg> | /ai model <name> | /ai reset | /ai cancel";
            graphics.text(font, cmds, panelLeft, y + 118, 0xFF888888);
        } else if (tab == Tab.CLOUD) {
            int cy = y + 28;
            if (editingCloud != BridgeConfig.Provider.OLLAMA) {
                graphics.text(font, "API Key (" + editingCloud.label + ")", panelLeft, cy, 0xFFDDDDDD);
                cy += 38;
            }
            graphics.text(font, "Model ID (default: " + editingCloud.defaultModel + ")", panelLeft, cy, 0xFFDDDDDD);
            cy += 38;
            if (editingCloud == BridgeConfig.Provider.OLLAMA || editingCloud == BridgeConfig.Provider.CUSTOM) {
                graphics.text(font, "Endpoint URL", panelLeft, cy, 0xFFDDDDDD);
            } else {
                graphics.text(font, "Click 'Edit' to paste or change your API key.", panelLeft, cy, 0xFF888888);
            }
        } else if (tab == Tab.LOCAL) {
            int ly = y + (Edition.hasQwen() && Edition.hasSmol() ? 80 : 54);
            String status = LocalModels.isLoaded() ? "Loaded: " + LocalModels.loadedModelName() : "Loaded: None (0 MB)";
            graphics.text(font, status, panelLeft, ly, 0xFFCCCCCC);
            long maxMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
            String ram = "MC RAM: " + maxMb + " MB" + (Edition.hasSmol() && LocalModels.isHeapTightForQwen() ? " (SmolLM2 recommended under 2.6 GB)" : "");
            graphics.text(font, ram, panelLeft, ly + 14, (Edition.hasSmol() && LocalModels.isHeapTightForQwen()) ? 0xFFFFAA55 : 0xFF88CC88);
        } else if (tab == Tab.STYLE) {
            int third = (panelW - 8) / 3;
            graphics.text(font, "Prefix Symbol", panelLeft, y + 24, 0xFFDDDDDD);
            graphics.text(font, "Separator", panelLeft + half + 6, y + 24, 0xFFDDDDDD);
            graphics.text(font, "Chat Tag", panelLeft, y + 56, 0xFFDDDDDD);
            graphics.text(font, "Mention Trigger (no @)", panelLeft + half + 6, y + 56, 0xFFDDDDDD);
            graphics.text(font, "Accent Hex", panelLeft, y + 88, 0xFFDDDDDD);
            graphics.text(font, "Tag Hex", panelLeft + third + 4, y + 88, 0xFFDDDDDD);
            graphics.text(font, "Text Hex", panelLeft + (third + 4) * 2, y + 88, 0xFFDDDDDD);

            String sym = symbolBox != null ? symbolBox.getValue().trim() : cfg.chatPrefixSymbol;
            String sep = sepBox != null ? sepBox.getValue().trim() : cfg.chatSeparator;
            String tag = (tagBox != null && !tagBox.getValue().isBlank()) ? tagBox.getValue().trim() : cfg.tagClean();
            String preview = (sym.isEmpty() ? "" : sym + " ") + (cfg.chatTagBrackets ? "[" + tag + "]" : tag) + (sep.isEmpty() ? " " : " " + sep + " ") + "Hello from chat!";
            graphics.text(font, "Preview: " + preview, panelLeft, y + 124, 0xFF000000 | cfg.systemRgb());
        } else {
            int labelY = Edition.hasCloud() ? y + 97 : y + 73;
            graphics.text(font, "Custom System Prompt", panelLeft, labelY, 0xFFDDDDDD);
        }

        if (!testStatus.isEmpty()) {
            String shown = font.plainSubstrByWidth(testStatus, Math.max(80, width - 24));
            graphics.centeredText(font, shown, width / 2, height - 40, 0xFF55FFFF);
        }
    }

    @Override
    public void onClose() {
        saveBoxes();
        BridgeConfig.save();
        minecraft.gui.setScreen(parent);
    }

    private static String maskKey(String key) {
        if (key == null||key.isEmpty()) {return "";}
        if (key.length() <= 6) {return "******";}
        return key.substring(0, 3) + "****" + key.substring(key.length() - 3);
    }

    private static int pickOption(int value, Integer[] opts) {
        int best = opts[0];
        for (int opt : opts) {
            if (Math.abs(value - opt) < Math.abs(value - best)) {best = opt;}
        }
        return best;
    }
}
