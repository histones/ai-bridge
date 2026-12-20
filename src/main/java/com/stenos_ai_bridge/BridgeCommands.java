package com.stenos_ai_bridge;

import java.util.ArrayList;
import java.util.List;

public class BridgeCommands {
    public static boolean handle(String raw) {
        if (raw == null||!raw.startsWith("/")) {return false;}
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase();

        if (lower.equals("/ai")||lower.equals("/bridge")||lower.equals("/aibridge")) {
            StenosAiBridge.openSettings();
            return true;
        }
        if (lower.startsWith("/steno_ai_send ")) {
            ChatHook.approve(trimmed.substring("/steno_ai_send ".length()).trim());
            return true;
        }
        if (lower.startsWith("/steno_ai_discard ")) {
            ChatHook.discard(trimmed.substring("/steno_ai_discard ".length()).trim());
            return true;
        }
        if (lower.startsWith("/steno_ai_copy ")) {
            ChatHook.copy(trimmed.substring("/steno_ai_copy ".length()).trim());
            return true;
        }
        if (!lower.startsWith("/ai ")) {return false;}

        String arg = trimmed.substring(4).trim();
        if (arg.isEmpty()) {
            StenosAiBridge.openSettings();
            return true;
        }

        String argLow = arg.toLowerCase();
        if (argLow.equals("reset")) {
            AiChat.resetHistory();
            ChatUi.systemLine("Conversation history cleared!");
            return true;
        }
        if (argLow.equals("cancel")) {
            if (AiChat.cancel()) {ChatUi.systemLine("Canceled!");}
            else {ChatUi.systemLine("Nothing is running right now!");}
            return true;
        }
        if (argLow.equals("compact")&&Edition.hasCloud()) {
            AiChat.compactManual(ChatUi::systemLine, ChatUi::errorLine);
            return true;
        }
        if (argLow.equals("model")||argLow.startsWith("model ")) {
            String target = arg.length() > 5 ? arg.substring(5).trim() : "";
            pickModel(target);
            return true;
        }

        if (!BridgeConfig.get().enabled) {
            ChatUi.systemLine("AI Bridge is disabled! Run /ai to open settings.");
            return true;
        }
        AiChat.ask(arg, false, ChatUi::systemLine, ChatUi::errorLine);
        return true;
    }

    private static void pickModel(String raw) {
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
            return;
        }

        BridgeConfig cfg = BridgeConfig.get();
        cfg.provider = p;
        if (override != null) {cfg.setModel(p, override);}
        BridgeConfig.save();
        ChatUi.systemLine("Switched to " + p.label + " (" + cfg.getModel(p) + ")!");
    }
}
