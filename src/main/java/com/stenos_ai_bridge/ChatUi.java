package com.stenos_ai_bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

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

    public static void systemLine(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        mc.player.sendSystemMessage(buildPrefix(cfg)
                .append(Component.literal(msg).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.textRgb())))));
    }

    public static void errorLine(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        mc.player.sendSystemMessage(buildPrefix(cfg)
                .append(Component.literal(msg).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xFF6B6B)))));
    }

    public static void thinkingLine() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {return;}
        BridgeConfig cfg = BridgeConfig.get();
        int idx = ThreadLocalRandom.current().nextInt(THINKING.length);
        // avoid repeating the same one twice
        if (idx == lastThinking) {idx = (idx + 1) % THINKING.length;}
        lastThinking = idx;
        mc.player.sendSystemMessage(buildPrefix(cfg)
                .append(Component.literal(THINKING[idx]).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xAAAAAA)).withItalic(true))));
    }

    public static void approveLine(String reply, String token) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        BridgeConfig cfg = BridgeConfig.get();

        MutableComponent base = buildPrefix(cfg)
                .append(Component.literal(reply + " ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.textRgb()))));

        MutableComponent approve = Component.literal("[APPROVE]")
                .withStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(cfg.approveRgb()))
                        .withBold(true)
                        .withClickEvent(new ClickEvent.RunCommand("/steno_ai_send " + token)));

        MutableComponent deny = Component.literal("[DENY]")
                .withStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(cfg.denyRgb()))
                        .withBold(true)
                        .withClickEvent(new ClickEvent.RunCommand("/steno_ai_discard " + token)));

        MutableComponent copy = Component.literal("[COPY]")
                .withStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(0xAAAAAA))
                        .withClickEvent(new ClickEvent.RunCommand("/steno_ai_copy " + token)));

        mc.player.sendSystemMessage(base.append(approve).append(" ").append(deny).append(" ").append(copy));
    }

    public static void welcomeBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        BridgeConfig cfg = BridgeConfig.get();

        Component divider = Component.literal("----------------------------------------")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.accentRgb())).withStrikethrough(true));

        MutableComponent header = Component.literal(" \u2726 ")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.accentRgb())))
                .append(Component.literal("Steno's AI Bridge").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.systemRgb())).withBold(true)))
                .append(Component.literal(" (" + Edition.id() + ")").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x888888))));

        String blurb = Edition.hasLocal()
                ? "  Offline AI is already locked and loaded. No API key needed."
                : "  Drop a Gemini, ChatGPT, Claude, or Groq key in settings to roll.";

        MutableComponent line1 = Component.literal(blurb)
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xDDDDDD)));

        MutableComponent line2 = Component.literal("  Use /ai <msg> to chat, or tag " + cfg.mention() + " in public chat.")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xAAAAAA)));

        MutableComponent settingsBtn = Component.literal("[Open Settings]")
                .withStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(cfg.approveRgb()))
                        .withBold(true)
                        .withClickEvent(new ClickEvent.RunCommand("/ai")));

        MutableComponent tryBtn = Component.literal(Edition.hasLocal() ? "[Try /ai hello]" : "[Pick Model]")
                .withStyle(Style.EMPTY
                        .withColor(TextColor.fromRgb(cfg.systemRgb()))
                        .withBold(true)
                        .withClickEvent(Edition.hasLocal()
                                ? new ClickEvent.RunCommand("/ai hello")
                                : new ClickEvent.SuggestCommand("/ai model ")));

        MutableComponent actions = Component.literal("  ").append(settingsBtn).append("  ").append(tryBtn);

        mc.player.sendSystemMessage(divider);
        mc.player.sendSystemMessage(header);
        mc.player.sendSystemMessage(line1);
        mc.player.sendSystemMessage(line2);
        mc.player.sendSystemMessage(actions);
        mc.player.sendSystemMessage(divider);
    }

    public static String plainPrefix(BridgeConfig cfg) {
        StringBuilder sb = new StringBuilder();
        String sym = cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol.trim();
        if (!sym.isEmpty()) sb.append(sym).append(' ');
        sb.append(cfg.chatTagBrackets ? cfg.tagBracketed() : cfg.tagClean());
        String sep = cfg.chatSeparator == null ? "" : cfg.chatSeparator.trim();
        if (!sep.isEmpty()) sb.append(' ').append(sep);
        sb.append(' ');
        return sb.toString();
    }

    private static MutableComponent buildPrefix(BridgeConfig cfg) {
        MutableComponent out = Component.empty();
        String sym = cfg.chatPrefixSymbol == null ? "" : cfg.chatPrefixSymbol.trim();
        if (!sym.isEmpty()) {
            out.append(Component.literal(sym + " ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.accentRgb()))));
        }

        String tagText = cfg.chatTagBrackets ? cfg.tagBracketed() : cfg.tagClean();
        out.append(Component.literal(tagText).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.systemRgb())).withBold(true)));

        String sep = cfg.chatSeparator == null ? "" : cfg.chatSeparator.trim();
        if (!sep.isEmpty()) {
            out.append(Component.literal(" " + sep + " ").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(cfg.accentRgb()))));
        } else {
            out.append(Component.literal(" "));
        }
        return out;
    }
}
