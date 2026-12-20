package com.stenos_ai_bridge;

import com.stenos_ai_bridge.local.LocalModels;
import com.stenos_ai_bridge.local.SmolChat;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class AiChat {
    private static final String PRESET_CHATBOT =
            "You are replying inside Minecraft chat. Be friendly, direct, and practical. Avoid filler and \"as an AI\" phrasing.";
    private static final String PRESET_SKYBLOCK =
            "Assume the context is Hypixel Skyblock unless the user says otherwise. Use Skyblock terms and prioritize practical upgrades.";
    private static final String PRESET_MINIMAL =
            "Give the shortest useful answer possible (1 sentence preferred, max 2). No caveats or extra fluff.";
    private static final String PRESET_GROK =
            "Use a witty, confident, slightly sarcastic tone while still being accurate and helpful.";
    private static final String CHAT_SAFE =
            "Keep replies short (1-3 sentences), plain text only, no markdown or line breaks.";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "steno-ai-worker");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    private static final Deque<SmolChat.Turn> privateHistory = new ArrayDeque<>();
    private static final Deque<SmolChat.Turn> publicHistory = new ArrayDeque<>();
    private static final Deque<String> recentChat = new ArrayDeque<>();

    private static String privateSummary = "";
    private static String publicSummary = "";

    private static volatile Future<?> activeTask;
    private static volatile AtomicBoolean activeCancel;
    private static boolean warnedTightHeap = false;

    public static synchronized void recordChatLine(String line) {
        if (line == null || line.isBlank()) return;
        recentChat.addLast(line);
        while (recentChat.size() > 15) {
            recentChat.removeFirst();
        }
    }

    public static synchronized void resetHistory() {
        privateHistory.clear();
        publicHistory.clear();
        privateSummary = "";
        publicSummary = "";
    }

    public static boolean isBusy() {
        Future<?> task = activeTask;
        return task != null && !task.isDone();
    }

    public static boolean cancel() {
        AtomicBoolean flag = activeCancel;
        Future<?> task = activeTask;
        if (flag != null) flag.set(true);
        if (task != null && !task.isDone()) {
            task.cancel(true);
            return true;
        }
        return false;
    }

    public static void shutdown() {
        cancel();
        // free local ram if switching to cloud
        LocalModels.unload();
        WORKER.shutdownNow();
    }

    public static void ask(String userPrompt, boolean isPublic, Consumer<String> onSuccess, Consumer<String> onError) {
        if (isBusy()) {
            onError.accept("Already thinking! Run /ai cancel to stop.");
            return;
        }

        BridgeConfig cfg = BridgeConfig.get();
        BridgeConfig.Provider provider = Edition.supports(cfg.provider) ? cfg.provider : Edition.defaultProvider();
        List<SmolChat.Turn> history;
        String summary;
        synchronized (AiChat.class) {
            history = cfg.historyTurns > 0 ? new ArrayList<>(isPublic ? publicHistory : privateHistory) : List.of();
            summary = isPublic ? publicSummary : privateSummary;
        }
        String promptWithContext = attachRecentChat(cfg, provider, userPrompt);
        String systemPrompt = buildSystemPrompt(cfg, provider.local ? "" : summary);

        if (provider == BridgeConfig.Provider.LOCAL_QWEN && Edition.hasSmol() && !warnedTightHeap && LocalModels.isHeapTightForQwen()) {
            warnedTightHeap = true;
            Minecraft.getInstance().execute(() ->
                    ChatUi.systemLine("Note: MC RAM is under 2.6 GB. If Qwen feels slow, try Local: SmolLM2 in /ai."));
        }

        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancel = cancelFlag;
        Minecraft.getInstance().execute(ChatUi::thinkingLine);

        activeTask = WORKER.submit(() -> {
            try {
                String reply = runRequest(cfg, provider, systemPrompt, history, promptWithContext, cancelFlag, true);
                if (cancelFlag.get()) return;

                String cleaned = clean(reply);
                if (cleaned.isBlank()) {
                    Minecraft.getInstance().execute(() -> onError.accept("Empty reply!"));
                    return;
                }

                List<SmolChat.Turn> toCompact = null;
                String oldSummary = "";
                if (cfg.historyTurns > 0) {
                    synchronized (AiChat.class) {
                        Deque<SmolChat.Turn> q = isPublic ? publicHistory : privateHistory;
                        q.addLast(new SmolChat.Turn(userPrompt, cleaned));
                        if (!provider.local && cfg.autoCompact && cfg.historyTurns >= 4 && q.size() > cfg.historyTurns) {
                            int keep = Math.max(2, cfg.historyTurns / 2);
                            toCompact = new ArrayList<>();
                            while (q.size() > keep) {
                                toCompact.add(q.removeFirst());
                            }
                            oldSummary = isPublic ? publicSummary : privateSummary;
                        } else {
                            while (q.size() > cfg.historyTurns) q.removeFirst();
                        }
                    }
                }

                Minecraft.getInstance().execute(() -> onSuccess.accept(cleaned));

                if (toCompact != null && !toCompact.isEmpty() && !cancelFlag.get()) {
                    compactSilently(cfg, provider, isPublic, oldSummary, toCompact);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                if (cancelFlag.get()) return;
                StenosAiBridge.LOGGER.warn("AI request failed", e);
                String msg = (e.getMessage() == null || e.getMessage().isBlank()) ? e.getClass().getSimpleName() : e.getMessage();
                Minecraft.getInstance().execute(() -> onError.accept(msg));
            }
        });
    }

    public static void compactManual(Consumer<String> onSuccess, Consumer<String> onError) {
        if (isBusy()) {
            onError.accept("Already thinking! Run /ai cancel to stop.");
            return;
        }
        BridgeConfig cfg = BridgeConfig.get();
        BridgeConfig.Provider provider = Edition.supports(cfg.provider) ? cfg.provider : Edition.defaultProvider();
        // cloud only, local models are too slow for this
        if (provider.local) {
            onError.accept("Context compacting is for cloud models only!");
            return;
        }

        List<SmolChat.Turn> turns;
        String oldSummary;
        synchronized (AiChat.class) {
            if (privateHistory.isEmpty()) {
                onError.accept("Nothing to compact right now!");
                return;
            }
            turns = new ArrayList<>(privateHistory);
            oldSummary = privateSummary;
        }

        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancel = cancelFlag;
        Minecraft.getInstance().execute(ChatUi::thinkingLine);
        activeTask = WORKER.submit(() -> {
            try {
                String compacted = summarizeTurns(cfg, provider, oldSummary, turns);
                if (cancelFlag.get()) return;
                synchronized (AiChat.class) {
                    privateSummary = compacted;
                    while (privateHistory.size() > 1) {
                        privateHistory.removeFirst();
                    }
                }
                Minecraft.getInstance().execute(() -> onSuccess.accept("Compacted conversation history!"));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                if (cancelFlag.get()) return;
                String msg = (e.getMessage() == null || e.getMessage().isBlank()) ? e.getClass().getSimpleName() : e.getMessage();
                Minecraft.getInstance().execute(() -> onError.accept(msg));
            }
        });
    }

    public static void testConnection(BridgeConfig cfg, Consumer<String> onDone) {
        if (isBusy()) {
            onDone.accept("Busy! Wait or run /ai cancel first.");
            return;
        }
        BridgeConfig.Provider p = Edition.supports(cfg.provider) ? cfg.provider : Edition.defaultProvider();
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        activeCancel = cancelFlag;
        activeTask = WORKER.submit(() -> {
            try {
                // dont fallback when testing a key
                String reply = runRequest(cfg, p, "Reply with OK.", List.of(), "Say OK.", cancelFlag, false);
                String cleaned = clean(reply);
                if (cleaned.length() > 45) cleaned = cleaned.substring(0, 45) + "...";
                String ok = "OK (" + p.label + "): " + cleaned;
                Minecraft.getInstance().execute(() -> onDone.accept(ok));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                String err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                Minecraft.getInstance().execute(() -> onDone.accept("Failed: " + err));
            }
        });
    }

    private static void compactSilently(BridgeConfig cfg, BridgeConfig.Provider provider, boolean isPublic,
                                        String oldSummary, List<SmolChat.Turn> turns) {
        try {
            String compacted = summarizeTurns(cfg, provider, oldSummary, turns);
            if (!compacted.isBlank()) {
                synchronized (AiChat.class) {
                    if (isPublic) publicSummary = compacted;
                    else privateSummary = compacted;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            StenosAiBridge.LOGGER.warn("Auto-compact skipped", e);
        }
    }

    private static String summarizeTurns(BridgeConfig cfg, BridgeConfig.Provider provider,
                                         String oldSummary, List<SmolChat.Turn> turns)
            throws IOException, InterruptedException {
        StringBuilder sb = new StringBuilder();
        if (oldSummary != null && !oldSummary.isBlank()) {
            sb.append("Previous summary: ").append(oldSummary).append('\n');
        }
        for (SmolChat.Turn t : turns) {
            sb.append("User: ").append(t.prompt()).append('\n');
            sb.append("Assistant: ").append(t.reply()).append('\n');
        }
        String sys = "Summarize this chat in 1 to 2 short plain sentences, keeping key facts and names. No markdown.";
        return clean(WebApi.ask(cfg, provider, sys, List.of(), sb.toString()));
    }

    private static String runRequest(BridgeConfig cfg, BridgeConfig.Provider provider, String systemPrompt,
                                     List<SmolChat.Turn> history, String prompt, AtomicBoolean cancel,
                                     boolean allowFallback)
            throws IOException, InterruptedException {
        if (provider.local) {
            return LocalModels.ask(provider.defaultModel, cfg.localThreads, history, prompt, cancel);
        }

        // free local ram if switching to cloud
        LocalModels.unload();

        try {
            return WebApi.ask(cfg, provider, systemPrompt, history, prompt);
        } catch (IOException | RuntimeException cloudErr) {
            if (cancel.get() || !allowFallback || !cfg.fallbackToLocal || !Edition.hasLocal()) {
                throw cloudErr;
            }
            String reason = cloudErr.getMessage() != null ? cloudErr.getMessage() : cloudErr.getClass().getSimpleName();
            Minecraft.getInstance().execute(() -> ChatUi.systemLine("Cloud failed (" + reason + "), using local AI..."));
            String fallbackFolder = (Edition.hasSmol() && (!Edition.hasQwen() || LocalModels.isHeapTightForQwen())) ? "smol" : "qwen";
            return LocalModels.ask(fallbackFolder, cfg.localThreads, history, prompt, cancel);
        }
    }

    private static String buildSystemPrompt(BridgeConfig cfg, String summary) {
        StringBuilder sb = new StringBuilder();
        if (cfg.presetChatbot) sb.append(PRESET_CHATBOT).append('\n');
        if (cfg.presetSkyblock) sb.append(PRESET_SKYBLOCK).append('\n');
        if (cfg.presetMinimal) sb.append(PRESET_MINIMAL).append('\n');
        if (cfg.presetGrok) sb.append(PRESET_GROK).append('\n');
        if (cfg.customSystemPrompt != null && !cfg.customSystemPrompt.isBlank()) {
            sb.append(cfg.customSystemPrompt.trim()).append('\n');
        }
        if (summary != null && !summary.isBlank()) {
            sb.append("Earlier conversation summary: ").append(summary).append('\n');
        }
        if (cfg.chatSafeMode) sb.append(CHAT_SAFE);
        return sb.toString().trim();
    }

    private static String attachRecentChat(BridgeConfig cfg, BridgeConfig.Provider provider, String prompt) {
        if (cfg.recentChatLines <= 0) return prompt;
        List<String> lines;
        synchronized (AiChat.class) {
            if (recentChat.isEmpty()) return prompt;
            int count = Math.min(cfg.recentChatLines, recentChat.size());
            if (provider.local) count = Math.min(count, 4);
            List<String> all = new ArrayList<>(recentChat);
            lines = all.subList(all.size() - count, all.size());
        }
        StringBuilder sb = new StringBuilder("Recent chat:\n");
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        sb.append("Request: ").append(prompt);
        return sb.toString();
    }

    private static String clean(String text) {
        if (text == null) return "";
        return text.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s{2,}", " ").trim();
    }
}
