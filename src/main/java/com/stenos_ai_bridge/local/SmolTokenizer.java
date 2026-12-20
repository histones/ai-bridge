package com.stenos_ai_bridge.local;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

final class SmolTokenizer {
    static final int BEGIN = 1, END = 2;
    static final int FIRST_TEXT = 17;
    private static final Pattern DIGITS = Pattern.compile("\\p{N}|[^\\p{N}]+");
    private static final Pattern PIECES = Pattern.compile(
            "'(?:[sdmt]|ll|ve|re)| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern QWEN_PIECES = Pattern.compile(
            "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*"
                    + "|\\s*[\\r\\n]+|\\s+(?!\\S)|\\s+",
            Pattern.UNICODE_CHARACTER_CLASS);

    private record Merge(int order, int token) {}

    private final int[] byteIds = new int[256];
    private final byte[][] pieces;
    private final Map<Long, Merge> merges = new HashMap<>();
    final boolean qwen;
    final int begin, end;

    SmolTokenizer(DataInputStream input, int vocab) throws IOException {
        String header = new String(input.readNBytes(8), StandardCharsets.US_ASCII);
        qwen = header.equals("QWENTK01");
        if ((!qwen && !header.equals("SMOLTK01")) || integer(input) != vocab) {
            throw new IOException("Invalid tokenizer header");
        }
        begin = qwen ? 151644 : BEGIN;
        end = qwen ? 151645 : END;
        int lowest = qwen ? 0 : FIRST_TEXT;
        int count = integer(input);
        if (count < 0 || count > vocab) {
            throw new IOException("Invalid merge count");
        }
        for (int i = 0; i < byteIds.length; i++) {
            int token = integer(input);
            if (token != -1 && (token < lowest || token >= vocab)) {
                throw new IOException("Invalid byte token ID");
            }
            byteIds[i] = token;
        }
        pieces = new byte[vocab][];
        for (int token = 0; token < vocab; token++) {
            int len = Short.toUnsignedInt(Short.reverseBytes(input.readShort()));
            pieces[token] = new byte[len];
            input.readFully(pieces[token]);
        }
        for (int i = 0; i < byteIds.length; i++) {
            if (byteIds[i] == -1) continue;
            byte[] piece = pieces[byteIds[i]];
            if (piece.length != 1 || Byte.toUnsignedInt(piece[0]) != i) {
                throw new IOException("Invalid byte token mapping");
            }
        }
        for (int rank = 0; rank < count; rank++) {
            int first = tokenId(input, vocab, lowest);
            int second = tokenId(input, vocab, lowest);
            int result = tokenId(input, vocab, lowest);
            if (merges.put(pair(first, second), new Merge(rank, result)) != null) {
                throw new IOException("Duplicate BPE merge");
            }
        }
        if (input.read() != -1) {
            throw new IOException("Trailing tokenizer data");
        }
    }

    int[] encode(String text) {
        var out = IntStream.builder();
        if (qwen) {
            var segs = QWEN_PIECES.matcher(text);
            while (segs.find()) {
                encodePiece(segs.group(), out);
            }
            return out.build().toArray();
        }
        var digits = DIGITS.matcher(text);
        while (digits.find()) {
            var p = PIECES.matcher(digits.group());
            while (p.find()) {
                encodePiece(p.group(), out);
            }
        }
        return out.build().toArray();
    }

    private void encodePiece(String text, IntStream.Builder out) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int[] tokens = new int[bytes.length];
        int len = 0;
        for (byte b : bytes) {
            int token = byteIds[Byte.toUnsignedInt(b)];
            if (token >= 0) {
                tokens[len++] = token;
            }
        }
        while (len > 1) {
            Merge best = null;
            long selected = -1;
            for (int i = 0; i < len - 1; i++) {
                long key = pair(tokens[i], tokens[i + 1]);
                Merge merge = merges.get(key);
                if (merge != null && (best == null || merge.order() < best.order())) {
                    best = merge;
                    selected = key;
                }
            }
            if (best == null) break;
            int write = 0;
            for (int read = 0; read < len; read++) {
                if (read + 1 < len && pair(tokens[read], tokens[read + 1]) == selected) {
                    tokens[write++] = best.token();
                    read++;
                } else {
                    tokens[write++] = tokens[read];
                }
            }
            len = write;
        }
        for (int i = 0; i < len; i++) {
            out.add(tokens[i]);
        }
    }

    void decode(int token, ByteArrayOutputStream out) {
        out.writeBytes(pieces[token]);
    }

    boolean isText(int token) {
        return pieces[token].length != 0;
    }

    private static long pair(int first, int second) {
        return ((long) first << 32) | second;
    }

    private static int tokenId(DataInputStream input, int vocab, int lowest) throws IOException {
        int token = integer(input);
        if (token < lowest || token >= vocab) {
            throw new IOException("Invalid BPE token ID");
        }
        return token;
    }

    private static int integer(DataInputStream input) throws IOException {
        return Integer.reverseBytes(input.readInt());
    }
}
