package com.stenos_ai_bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class ChatHook {
    private static final ConcurrentHashMap<String, String> map = new ConcurrentHashMap<>();
    private static final AtomicInteger seq = new AtomicInteger(1);
    private static long cd = 0;
    private static long dupeT = 0;
    private static String prev = "";

    public static void onChatLine(String raw) {
        BridgeConfig cfg = BridgeConfig.get();
        String tag = cfg.tagBracketed();
        // ignore our own msgs
        if (raw.startsWith(ChatUi.plainPrefix(cfg))||raw.startsWith(tag)||raw.contains(tag + " ")||raw.contains("Steno's AI Bridge")||raw.startsWith("--------")) {return;}

        AiChat.recordChatLine(raw);
        if (!cfg.enabled) {return;}

        String low = raw.toLowerCase();
        String trig = cfg.mention().toLowerCase();
        String p = null;
        int idx = 0;
        while ((idx = low.indexOf(trig, idx)) >= 0) {
            int end = idx + trig.length();
            if ((idx == 0||!Character.isLetterOrDigit(raw.charAt(idx - 1)))&&(end < raw.length()&&Character.isWhitespace(raw.charAt(end)))) {
                p = raw.substring(end).trim();
                break;
            }
            idx++;
        }
        if (p == null||p.isEmpty()) {return;}

        long now = System.currentTimeMillis();
        if ((p.equals(prev)&&now - dupeT < 350)||now - cd < 2000) {return;}
        prev = p;
        dupeT = now;
        cd = now;

        AiChat.ask(p, true, reply -> {
            // keep map small
            if (map.size() > 32) {map.clear();}
            String k = Integer.toHexString(seq.getAndIncrement());
            map.put(k, reply);
            ChatUi.approveLine(reply, k);
        }, ChatUi::errorLine);
    }

    public static void approve(String k) {
        String s = map.remove(k);
        Minecraft mc = Minecraft.getInstance();
        if (s == null||s.isBlank()||mc.player == null) {return;}

        BridgeConfig cfg = BridgeConfig.get();
        String pre = cfg.tagBracketed() + " ";
        s = s.trim();
        // 1.8.9 chat packets cap at 100 chars
        int limit = cfg.outputMode == BridgeConfig.OutputMode.CHAT ? 95 : 90;
        List<String> out = new ArrayList<>();
        if (pre.length() + s.length() <= limit) {
            out.add(pre + s);
        } else {
            int step = Math.max(16, limit - pre.length() - 8);
            int n = (s.length() + step - 1) / step;
            for (int i = 0; i < n; i++) {
                int a = i * step;
                out.add(pre + s.substring(a, Math.min(s.length(), a + step)) + " [" + (i + 1) + "/" + n + "]");
            }
        }

        Thread t = new Thread(() -> {
            for (int i = 0; i < out.size(); i++) {
                String line = out.get(i);
                mc.executeTask(() -> {
                    if (mc.player == null) {return;}
                    switch (cfg.outputMode) {
                        case CHAT -> mc.player.sendChat(line);
                        case PC -> mc.player.sendChat("/pc " + line);
                        case GC -> mc.player.sendChat("/gc " + line);
                        case REPLY -> mc.player.sendChat("/r " + line);
                    }
                });
                if (i + 1 < out.size()) {
                    // dont trip server spam kick
                    try {Thread.sleep(250);} catch (InterruptedException e) {return;}
                }
            }
        }, "steno-chat-send");
        t.setDaemon(true);
        t.start();
    }

    public static void discard(String k) {map.remove(k);}

    public static void copy(String k) {
        String s = map.get(k);
        if (s == null||s.isBlank()) {return;}
        Screen.setClipboard(s);
        ChatUi.systemLine("Copied reply to clipboard.");
    }
}
