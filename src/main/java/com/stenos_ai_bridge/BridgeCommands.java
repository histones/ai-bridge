package com.stenos_ai_bridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import java.util.ArrayList;
import java.util.List;

public class BridgeCommands {
    private static final SuggestionProvider<FabricClientCommandSource> MODEL_SUGGEST = (ctx, b) -> {
        String typed = b.getRemainingLowerCase();
        for (String s : tabNames()) {
            if (s.startsWith(typed)) {b.suggest(s);}
        }
        return b.buildFuture();
    };

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        var root = ClientCommands.literal("ai")
                .executes(ctx -> {StenosAiBridge.queueScreen(() -> new ConfigScreen(null)); return 1;})
                .then(ClientCommands.literal("reset").executes(ctx -> {
                    AiChat.resetHistory();
                    ChatUi.systemLine("Conversation history cleared!");
                    return 1;
                }))
                .then(ClientCommands.literal("cancel").executes(ctx -> {
                    if (AiChat.cancel()) {ChatUi.systemLine("Canceled!");}
                    else {ChatUi.systemLine("Nothing is running right now!");}
                    return 1;
                }))
                .then(ClientCommands.literal("model")
                        .then(ClientCommands.argument("name", StringArgumentType.word())
                                .suggests(MODEL_SUGGEST)
                                .executes(ctx -> pickModel(StringArgumentType.getString(ctx, "name")))))
                .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String msg = StringArgumentType.getString(ctx, "message").trim();
                            if (msg.isEmpty()) {return 1;}
                            if (!BridgeConfig.get().enabled) {
                                ChatUi.systemLine("AI Bridge is disabled! Run /ai to open settings.");
                                return 1;
                            }
                            AiChat.ask(msg, false, ChatUi::systemLine, ChatUi::errorLine);
                            return 1;
                        }));

        if (Edition.hasCloud()) {
            root.then(ClientCommands.literal("compact").executes(ctx -> {
                AiChat.compactManual(ChatUi::systemLine, ChatUi::errorLine);
                return 1;
            }));
        }

        d.register(root);

        for (String a : new String[]{"bridge", "aibridge"}) {
            d.register(ClientCommands.literal(a).executes(ctx -> {
                StenosAiBridge.queueScreen(() -> new ConfigScreen(null));
                return 1;
            }));
        }

        // internal click callbacks for chat buttons
        d.register(ClientCommands.literal("steno_ai_send")
                .then(ClientCommands.argument("token", StringArgumentType.word())
                        .executes(ctx -> {ChatHook.approve(StringArgumentType.getString(ctx, "token")); return 1;})));

        d.register(ClientCommands.literal("steno_ai_discard")
                .then(ClientCommands.argument("token", StringArgumentType.word())
                        .executes(ctx -> {ChatHook.discard(StringArgumentType.getString(ctx, "token")); return 1;})));

        d.register(ClientCommands.literal("steno_ai_copy")
                .then(ClientCommands.argument("token", StringArgumentType.word())
                        .executes(ctx -> {ChatHook.copy(StringArgumentType.getString(ctx, "token")); return 1;})));
    }

    private static int pickModel(String raw) {
        String k = raw.toLowerCase();
        BridgeConfig.Provider p = null;
        String override = null;

        switch (k) {
            case "qwen", "local", "local_qwen" -> p = BridgeConfig.Provider.LOCAL_QWEN;
            case "smol", "smollm", "smollm2", "fast", "local_smol" -> p = BridgeConfig.Provider.LOCAL_SMOL;
            case "gemini", "google" -> p = BridgeConfig.Provider.GEMINI;
            case "flash" -> {p = BridgeConfig.Provider.GEMINI; override = "gemini-2.5-flash";}
            case "flash-lite", "lite" -> {p = BridgeConfig.Provider.GEMINI; override = "gemini-2.5-flash-lite";}
            case "pro" -> {p = BridgeConfig.Provider.GEMINI; override = "gemini-2.5-pro";}
            case "openai", "chatgpt", "gpt" -> p = BridgeConfig.Provider.OPENAI;
            case "gpt-4.1", "gpt4.1" -> {p = BridgeConfig.Provider.OPENAI; override = "gpt-4.1";}
            case "gpt-4.1-mini", "gpt4.1-mini" -> {p = BridgeConfig.Provider.OPENAI; override = "gpt-4.1-mini";}
            case "gpt-4.1-nano", "gpt4.1-nano" -> {p = BridgeConfig.Provider.OPENAI; override = "gpt-4.1-nano";}
            case "gpt-4o-mini", "gpt4o-mini" -> {p = BridgeConfig.Provider.OPENAI; override = "gpt-4o-mini";}
            case "claude", "anthropic" -> p = BridgeConfig.Provider.CLAUDE;
            case "haiku" -> {p = BridgeConfig.Provider.CLAUDE; override = "claude-haiku-4-5";}
            case "sonnet" -> {p = BridgeConfig.Provider.CLAUDE; override = "claude-sonnet-4-5";}
            case "opus" -> {p = BridgeConfig.Provider.CLAUDE; override = "claude-opus-4-1";}
            case "groq" -> p = BridgeConfig.Provider.GROQ;
            case "openrouter", "or" -> p = BridgeConfig.Provider.OPENROUTER;
            case "xai", "grok" -> p = BridgeConfig.Provider.XAI;
            case "grok-3" -> {p = BridgeConfig.Provider.XAI; override = "grok-3";}
            case "grok-3-mini" -> {p = BridgeConfig.Provider.XAI; override = "grok-3-mini";}
            case "ollama" -> p = BridgeConfig.Provider.OLLAMA;
            case "custom" -> p = BridgeConfig.Provider.CUSTOM;
            default -> {}
        }

        if (p == null||!Edition.supports(p)) {
            List<String> opts = new ArrayList<>();
            if (Edition.hasQwen()) {opts.add("qwen");}
            if (Edition.hasSmol()) {opts.add("smol");}
            if (Edition.hasCloud()) {opts.addAll(List.of("gemini", "openai", "claude", "groq", "openrouter", "xai", "ollama", "custom"));}
            ChatUi.errorLine("Unknown model! Model options: " + String.join(", ", opts));
            return 0;
        }

        BridgeConfig cfg = BridgeConfig.get();
        cfg.provider = p;
        if (override != null) {cfg.setModel(p, override);}
        BridgeConfig.save();
        ChatUi.systemLine("Switched to " + p.label + " (" + cfg.getModel(p) + ")!");
        return 1;
    }

    private static List<String> tabNames() {
        List<String> out = new ArrayList<>();
        if (Edition.hasQwen()) {out.add("qwen");}
        if (Edition.hasSmol()) {out.add("smol");}
        if (Edition.hasCloud()) {
            out.addAll(List.of(
                    "gemini", "flash", "flash-lite", "pro",
                    "openai", "chatgpt", "gpt-4.1", "gpt-4.1-mini", "gpt-4o-mini",
                    "claude", "anthropic", "haiku", "sonnet", "opus",
                    "groq", "openrouter", "xai", "grok", "grok-3", "grok-3-mini",
                    "ollama", "custom"
            ));
        }
        return out;
    }
}
