package com.stenos_ai_bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.concurrent.ThreadLocalRandom;

public class ChatUi {
    private static final String[] THINKING = {
            "Pondering...",
            "Weighing...",
            "Brewing...",
            "Rummaging...",
            "Cooking...",
            "Mulling it over...",
            "Thinking...",
            "Tinkering...",
            "Crunching...",
            "Noodling...",
            "Spinning up...",
            "Sorting thoughts..."
    };
    private static int lastThinking = -1;

    private static final Formatting[] PALETTE = {
            Formatting.BLACK, Formatting.DARK_BLUE, Formatting.DARK_GREEN, Formatting.DARK_AQUA,
            Formatting.DARK_RED, Formatting.DARK_PURPLE, Formatting.GOLD, Formatting.GRAY,
            Formatting.DARK_GRAY, Formatting.BLUE, Formatting.GREEN, Formatting.AQUA,
            Formatting.RED, Formatting.LIGHT_PURPLE, Formatting.YELLOW, Formatting.WHITE
    };
    private static final int[] PALETTE_RGB = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
            0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
            0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    public static void systemLine(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        Text line = buildPrefix(cfg).append(styled(msg, nearestColor(cfg.textRgb()), false, false, false, null));
        mc.player.sendMessage(line);
    }

    public static void errorLine(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        Text line = buildPrefix(cfg).append(styled(msg, Formatting.RED, false, false, false, null));
        mc.player.sendMessage(line);
    }

    public static void thinkingLine() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        int idx = ThreadLocalRandom.current().nextInt(THINKING.length);
        // avoid repeating the same one twice
        if (idx == lastThinking) {idx = (idx + 1) % THINKING.length;}
        lastThinking = idx;
        Text line = buildPrefix(cfg).append(styled(THINKING[idx], Formatting.GRAY, false, true, false, null));
        mc.player.sendMessage(line);
    }

    public static void approveLine(String reply, String token) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();

        Text base = buildPrefix(cfg)
                .append(styled(reply + " ", nearestColor(cfg.textRgb()), false, false, false, null))
                .append(styled("[APPROVE]", nearestColor(cfg.approveRgb()), true, false, false, new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/steno_ai_send " + token)))
                .append(" ")
                .append(styled("[DENY]", nearestColor(cfg.denyRgb()), true, false, false, new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/steno_ai_discard " + token)))
                .append(" ")
                .append(styled("[COPY]", Formatting.GRAY, false, false, false, new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/steno_ai_copy " + token)));
        mc.player.sendMessage(base);
    }

    public static void welcomeBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        Formatting accent = nearestColor(cfg.accentRgb());
        Formatting tagCol = nearestColor(cfg.systemRgb());

        Text div = styled("----------------------------------------", accent, false, false, true, null);
        Text header = styled(" \u2726 ", accent, false, false, false, null)
                .append(styled("Steno's AI Bridge", tagCol, true, false, false, null))
                .append(styled(" (" + Edition.id() + ")", Formatting.GRAY, false, false, false, null));

        String blurb = Edition.hasLocal()
                ? "  Offline AI is already locked and loaded. No API key needed."
                : "  Drop a Gemini, ChatGPT, Claude, or Groq key in settings to roll.";

        Text l1 = styled(blurb, Formatting.WHITE, false, false, false, null);
        Text l2 = styled("  Use /ai <msg> to chat, or tag " + cfg.mention() + " in public chat.", Formatting.GRAY, false, false, false, null);

        Text actions = new LiteralText("  ")
                .append(styled("[Open Settings]", nearestColor(cfg.approveRgb()), true, false, false, new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ai")))
                .append("  ")
                .append(styled(Edition.hasLocal() ? "[Try /ai hello]" : "[Pick Model]", tagCol, true, false, false,
                        Edition.hasLocal()
                                ? new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ai hello")
                                : new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/ai model ")));

        mc.player.sendMessage(div);
        mc.player.sendMessage(header);
        mc.player.sendMessage(l1);
        mc.player.sendMessage(l2);
        mc.player.sendMessage(actions);
        mc.player.sendMessage(div);
    }

    public static String plainPrefix(BridgeConfig cfg) {
        StringBuilder sb = new StringBuilder();
        String sym = cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol.trim();
        if (!sym.isEmpty()) {sb.append(sym).append(' ');}
        sb.append(cfg.chatTagBrackets ? cfg.tagBracketed() : cfg.tagClean());
        String sep = cfg.chatSeparator == null ? "" : cfg.chatSeparator.trim();
        if (!sep.isEmpty()) {sb.append(' ').append(sep);}
        sb.append(' ');
        return sb.toString();
    }

    private static Text buildPrefix(BridgeConfig cfg) {
        Formatting accent = nearestColor(cfg.accentRgb());
        Formatting tagCol = nearestColor(cfg.systemRgb());
        Text out = new LiteralText("");
        String sym = cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol.trim();
        if (!sym.isEmpty()) {out.append(styled(sym + " ", accent, false, false, false, null));}

        String tagText = cfg.chatTagBrackets ? cfg.tagBracketed() : cfg.tagClean();
        out.append(styled(tagText, tagCol, true, false, false, null));

        String sep = cfg.chatSeparator == null ? "" : cfg.chatSeparator.trim();
        if (!sep.isEmpty()) {out.append(styled(" " + sep + " ", accent, false, false, false, null));}
        else {out.append(" ");}
        return out;
    }

    private static Text styled(String s, Formatting color, boolean bold, boolean italic, boolean strike, ClickEvent click) {
        Style st = new Style().setColor(color);
        if (bold) {st.setBold(true);}
        if (italic) {st.setItalic(true);}
        if (strike) {st.setStrikethrough(true);}
        if (click != null) {st.setClickEvent(click);}
        return new LiteralText(s).setStyle(st);
    }

    // 1.8.9 only has 16 chat colors so map hex to nearest
    private static Formatting nearestColor(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int best = 11, bestD = Integer.MAX_VALUE;
        for (int i = 0; i < PALETTE_RGB.length; i++) {
            int pr = (PALETTE_RGB[i] >> 16) & 0xFF, pg = (PALETTE_RGB[i] >> 8) & 0xFF, pb = PALETTE_RGB[i] & 0xFF;
            int d = (r - pr) * (r - pr) + (g - pg) * (g - pg) + (b - pb) * (b - pb);
            if (d < bestD) {bestD = d; best = i;}
        }
        return PALETTE[best];
    }
}
