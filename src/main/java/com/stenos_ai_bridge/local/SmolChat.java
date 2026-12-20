package com.stenos_ai_bridge.local;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

public final class SmolChat implements AutoCloseable {
    private static final String BASE = "/assets/stenos_ai_bridge/models/";
    private static final String SYSTEM = "You are a helpful assistant. Give short, direct answers.";
    private static final String QWEN_SYSTEM = "You are a general-purpose chatbot in a small text chat. "
            + "Answer first, in one or two short sentences of plain text. Follow the user's requested format. "
            + "You are offline. Say when you cannot check current information.";

    public record Turn(String prompt, String reply) {}

    private final SmolTokenizer tokenizer;
    private final SmolDecoder decoder;
    private final int[] opening;
    private final byte[] weightsDigest;
    private SmolDecoder.Prefix cachedOpening;
    private record Recent(SmolDecoder.Session session, int[] tokens) {}
    private Recent recent;
    private volatile boolean closed;

    private SmolChat(InputStream weights, InputStream tokens, InputStream preamble, boolean needDigest, int threads) throws IOException {
        List<String> messages = preamble == null ? List.of(QWEN_SYSTEM)
                : new String(preamble.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        if (messages.size() % 2 != 1 || messages.stream().anyMatch(String::isBlank)) {
            throw new IOException("Invalid preamble format");
        }
        if (needDigest) {
            MessageDigest hash;
            try {
                hash = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IOException("SHA-256 unavailable", e);
            }
            decoder = new SmolDecoder(new DataInputStream(new BufferedInputStream(new DigestInputStream(weights, hash), 65536)), threads);
            weightsDigest = hash.digest();
        } else {
            decoder = new SmolDecoder(new DataInputStream(new BufferedInputStream(weights, 65536)), threads);
            weightsDigest = null;
        }
        try {
            tokenizer = new SmolTokenizer(new DataInputStream(new BufferedInputStream(tokens, 32768)), decoder.vocabulary);
            if (tokenizer.qwen != decoder.qwen) {
                throw new IOException("Tokenizer and model mismatch");
            }
        } catch (IOException | RuntimeException e) {
            decoder.close();
            throw e;
        }
        var prefix = IntStream.builder();
        if (decoder.qwen) {
            add(prefix, message("system", messages.getFirst()));
            for (int i = 1; i < messages.size(); i += 2) {
                add(prefix, message("user", messages.get(i)));
                add(prefix, message("assistant", messages.get(i + 1)));
            }
        } else {
            add(prefix, message("system", SYSTEM));
            add(prefix, message("user", "Good morning."));
            add(prefix, message("assistant", "Good morning! How can I help?"));
        }
        opening = prefix.build().toArray();
    }

    public static SmolChat loadBundled(String folder, int threads) throws IOException {
        String dir = BASE + folder + "/";
        try (var weights = resource(dir + "model.bin");
             var tokens = resource(dir + "tokenizer.bin");
             var preamble = SmolChat.class.getResourceAsStream(dir + "preamble.txt");
             var prefix = SmolChat.class.getResourceAsStream(dir + "prefix.bin")) {
            var chat = new SmolChat(weights, tokens, preamble, prefix != null, threads);
            try {
                if (prefix != null) {
                    chat.readPrefix(new DataInputStream(new BufferedInputStream(prefix, 65536)));
                }
                return chat;
            } catch (IOException | RuntimeException e) {
                chat.close();
                throw e;
            }
        }
    }

    private void readPrefix(DataInputStream input) throws IOException {
        if (!new String(input.readNBytes(8), StandardCharsets.US_ASCII).equals("CHATKV01")
                || !MessageDigest.isEqual(weightsDigest, input.readNBytes(32))
                || input.readInt() != opening.length) {
            throw new IOException("Prefix cache does not match model");
        }
        for (int token : opening) {
            if (input.readInt() != token) {
                throw new IOException("Prefix cache tokens mismatch");
            }
        }
        cachedOpening = decoder.readPrefix(input, opening.length);
        if (input.read() != -1) {
            throw new IOException("Trailing prefix cache data");
        }
    }

    public synchronized String reply(List<Turn> history, String prompt, int maxTokens, AtomicBoolean cancel) {
        if (closed || (cancel != null && cancel.get())) return "";
        int limit = Math.max(1, Math.min(maxTokens, decoder.qwen ? 64 : 96));
        int[] tokens = conversation(history, prompt, limit);
        return decoder.compute(() -> generate(tokens, limit, cancel));
    }

    public int defaultMaxTokens() {
        return decoder.qwen ? 48 : 64;
    }

    private String generate(int[] tokens, int maxTokens, AtomicBoolean cancel) {
        SmolDecoder.Session session;
        int promptStart;
        float[] logits = new float[decoder.vocabulary];
        boolean[] used = new boolean[logits.length];

        if (recent == null) {
            session = decoder.session();
            if (cachedOpening == null) {
                for (int token : opening) {
                    if (stopped(cancel)) return "";
                    session.append(token, null);
                }
                cachedOpening = session.savePrefix();
            } else {
                session.loadPrefix(cachedOpening);
            }
            promptStart = opening.length;
        } else {
            session = recent.session();
            int[] cachedTokens = recent.tokens();
            int limit = Math.min(tokens.length - 1, cachedTokens.length);
            promptStart = opening.length;
            while (promptStart < limit && tokens[promptStart] == cachedTokens[promptStart]) {
                promptStart++;
            }
            recent = null;
            session.rewind(promptStart);
        }

        for (int i = promptStart; i < tokens.length; i++) {
            if (stopped(cancel)) return "";
            session.append(tokens[i], i == tokens.length - 1 ? logits : null);
        }

        var out = new ByteArrayOutputStream();
        int[] evaluated = Arrays.copyOf(tokens, tokens.length + maxTokens - 1);
        int length = tokens.length;

        for (int count = 0; count < maxTokens && !stopped(cancel); count++) {
            int selected = tokenizer.end;
            float best = decoder.qwen ? Math.max(logits[selected], logits[151643]) : logits[selected];
            for (int token = 0; token < logits.length; token++) {
                if (!tokenizer.isText(token)) continue;
                float score = logits[token];
                if (!decoder.qwen && used[token]) {
                    score = score >= 0 ? score / 1.15f : score * 1.15f;
                }
                if (score > best) {
                    best = score;
                    selected = token;
                }
            }
            if (selected == tokenizer.end || !Float.isFinite(best)) break;
            used[selected] = true;
            tokenizer.decode(selected, out);
            if (count + 1 < maxTokens && !stopped(cancel)) {
                session.append(selected, logits);
                evaluated[length++] = selected;
            }
        }

        if (!stopped(cancel)) {
            recent = new Recent(session, Arrays.copyOf(evaluated, length));
        }
        return out.toString(StandardCharsets.UTF_8).strip();
    }

    private boolean stopped(AtomicBoolean cancel) {
        return closed || (cancel != null && cancel.get()) || Thread.currentThread().isInterrupted();
    }

    private int[] conversation(List<Turn> history, String prompt, int maxTokens) {
        int[] assistant = tokenizer.encode("assistant\n");
        int maxPromptTokens = decoder.context - maxTokens - opening.length - assistant.length - 8;
        int[] current = message("user", prompt);
        if (current.length > maxPromptTokens) {
            int keepChars = Math.max(40, prompt.length() * maxPromptTokens / current.length - 16);
            current = message("user", prompt.substring(Math.max(0, prompt.length() - keepChars)));
        }

        int available = decoder.context - maxTokens - opening.length - current.length - assistant.length - 1;
        var prev = new ArrayDeque<int[]>();
        for (int i = history.size() - 1; i >= 0 && available > 0; i--) {
            Turn turn = history.get(i);
            int[] u = message("user", turn.prompt());
            int[] a = message("assistant", turn.reply());
            if (u.length + a.length > available) break;
            prev.addFirst(a);
            prev.addFirst(u);
            available -= u.length + a.length;
        }

        var builder = IntStream.builder();
        add(builder, opening);
        for (int[] chunk : prev) add(builder, chunk);
        add(builder, current);
        builder.add(tokenizer.begin);
        add(builder, assistant);
        return builder.build().toArray();
    }

    private int[] message(String role, String content) {
        var out = IntStream.builder().add(tokenizer.begin);
        add(out, tokenizer.encode(role + "\n" + content));
        out.add(tokenizer.end);
        add(out, tokenizer.encode("\n"));
        return out.build().toArray();
    }

    private static void add(IntStream.Builder out, int[] tokens) {
        for (int t : tokens) out.add(t);
    }

    @Override
    public void close() {
        closed = true;
        decoder.close();
    }

    private static InputStream resource(String path) throws IOException {
        InputStream in = SmolChat.class.getResourceAsStream(path);
        if (in == null) {
            throw new IOException("Missing bundled model resource: " + path);
        }
        return in;
    }
}
