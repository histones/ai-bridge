package com.stenos_ai_bridge.local;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.function.Supplier;
import java.util.stream.IntStream;

final class SmolDecoder implements AutoCloseable {
    static final int VOCAB = 49152;
    static final int CONTEXT = 512;
    private static final int HEAD = 64;
    private static final int GROUP = 32;
    private static final float ATTENTION_SCALE = 0.125f;

    interface Weights {
        float row(int row, float[] vector);
        void embedding(int row, float[] output);

        default void project(float[] input, float[] output, int slices) {
            if (slices <= 1) {
                for (int row = 0; row < output.length; row++) {
                    output[row] = row(row, input);
                }
                return;
            }
            IntStream.range(0, slices).parallel().forEach(part -> {
                int end = output.length * (part + 1) / slices;
                for (int row = output.length * part / slices; row < end; row++) {
                    output[row] = row(row, input);
                }
            });
        }
    }

    private record Matrix(int columns, float[] scales, byte[] data) implements Weights {
        public float row(int row, float[] vector) {
            int scaleIndex = row * (columns / GROUP);
            int byteIndex = row * (columns / 2);
            float output = 0;
            for (int start = 0; start < columns; start += GROUP) {
                float a = 0, b = 0, c = 0, d = 0;
                for (int i = start; i < start + GROUP; i += 4) {
                    int left = Byte.toUnsignedInt(data[byteIndex++]);
                    int right = Byte.toUnsignedInt(data[byteIndex++]);
                    a += ((left & 15) - 8) * vector[i];
                    b += ((left >>> 4) - 8) * vector[i + 1];
                    c += ((right & 15) - 8) * vector[i + 2];
                    d += ((right >>> 4) - 8) * vector[i + 3];
                }
                output += ((a + b) + (c + d)) * scales[scaleIndex++];
            }
            return output;
        }

        public void embedding(int row, float[] output) {
            int scaleIndex = row * (columns / GROUP);
            int byteIndex = row * (columns / 2);
            for (int index = 0; index < columns; ) {
                float scale = scales[scaleIndex++];
                int end = index + GROUP;
                while (index < end) {
                    int packed = Byte.toUnsignedInt(data[byteIndex++]);
                    output[index++] = ((packed & 15) - 8) * scale;
                    output[index++] = ((packed >>> 4) - 8) * scale;
                }
            }
        }
    }

    private record Layer(float[] attentionGain, Weights query, float[] queryBias, Weights key, float[] keyBias,
                         Weights value, float[] valueBias, Weights output, float[] feedForwardGain,
                         Weights gate, Weights up, Weights down) {}

    final boolean qwen;
    private final boolean tiedQwen;
    final int vocabulary, context;
    private final int width, ff, heads, kv, queriesPerKey;
    private final float epsilon;
    private final Weights embedding, output;
    private final Layer[] layers;
    private final float[] finalGain;
    private final float[][] cosine, sine;
    private final ForkJoinPool pool;
    private final int slices;

    SmolDecoder(DataInputStream input, int threads) throws IOException {
        int clampedThreads = Math.max(1, Math.min(threads, Math.max(1, Runtime.getRuntime().availableProcessors() - 1)));
        slices = clampedThreads;
        pool = new ForkJoinPool(clampedThreads, p -> {
            ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.setName("ai-bridge-cpu-" + t.getPoolIndex());
            return t;
        }, null, false);

        String header = new String(input.readNBytes(8), StandardCharsets.US_ASCII);
        boolean separateOutput = header.equals("QWENQ401");
        tiedQwen = header.equals("QWENQ402");
        qwen = separateOutput || tiedQwen;
        if (!qwen && !header.equals("SMOLQ401")) {
            pool.shutdownNow();
            throw new IOException("Invalid model weight header");
        }
        vocabulary = qwen ? 151936 : VOCAB;
        context = qwen ? 1024 : CONTEXT;
        width = qwen ? 896 : 576;
        ff = qwen ? 4864 : 1536;
        heads = qwen ? 14 : 9;
        kv = qwen ? 128 : 192;
        queriesPerKey = heads / (kv / HEAD);
        epsilon = qwen ? 1e-6f : 1e-5f;
        layers = new Layer[qwen ? 24 : 30];
        cosine = new float[context][HEAD / 2];
        sine = new float[context][HEAD / 2];

        try {
            embedding = readMatrix(input, vocabulary, width);
            output = separateOutput ? readMatrix(input, vocabulary, width) : embedding;
            for (int i = 0; i < layers.length; i++) {
                layers[i] = new Layer(
                        vector(input, width),
                        readMatrix(input, width, width), bias(input, width),
                        readMatrix(input, kv, width), bias(input, kv),
                        readMatrix(input, kv, width), bias(input, kv),
                        readMatrix(input, width, width),
                        vector(input, width),
                        readMatrix(input, ff, width),
                        readMatrix(input, ff, width),
                        readMatrix(input, width, ff));
            }
            finalGain = vector(input, width);
            if (input.read() != -1) {
                throw new IOException("Trailing weight data");
            }
        } catch (IOException | RuntimeException e) {
            pool.shutdownNow();
            throw e;
        }

        double ropeBase = qwen ? 1000000.0 : 100000.0;
        for (int pos = 0; pos < context; pos++) {
            for (int i = 0; i < HEAD / 2; i++) {
                double angle = pos * Math.pow(ropeBase, -2.0 * i / HEAD);
                cosine[pos][i] = (float) Math.cos(angle);
                sine[pos][i] = (float) Math.sin(angle);
            }
        }
    }

    private Weights readMatrix(DataInputStream input, int rows, int columns) throws IOException {
        return qwen ? GgmlMatrix.read(input, rows, columns, tiedQwen) : matrix(input, rows, columns);
    }

    private float[] bias(DataInputStream input, int size) throws IOException {
        return qwen ? vector(input, size) : null;
    }

    private static Matrix matrix(DataInputStream input, int rows, int columns) throws IOException {
        float[] scales = new float[rows * columns / GROUP];
        for (int i = 0; i < scales.length; i++) {
            scales[i] = Float.float16ToFloat(Short.reverseBytes(input.readShort()));
            if (!(scales[i] > 0) || !Float.isFinite(scales[i])) {
                throw new IOException("Invalid quantization scale");
            }
        }
        byte[] data = new byte[rows * columns / 2];
        input.readFully(data);
        return new Matrix(columns, scales, data);
    }

    private static float[] vector(DataInputStream input, int size) throws IOException {
        float[] values = new float[size];
        for (int i = 0; i < values.length; i++) {
            values[i] = Float.intBitsToFloat(Integer.reverseBytes(input.readInt()));
            if (!Float.isFinite(values[i])) {
                throw new IOException("Invalid normalization gain");
            }
        }
        return values;
    }

    <T> T compute(Supplier<T> op) {
        return pool.submit(op::get).join();
    }

    @Override
    public void close() {
        pool.shutdownNow();
    }

    private void rotate(float[] tensor, int pos) {
        float[] cos = cosine[pos], sin = sine[pos];
        for (int offset = 0; offset < tensor.length; offset += HEAD) {
            for (int i = 0; i < HEAD / 2; i++) {
                int left = offset + i, right = left + HEAD / 2;
                float a = tensor[left], b = tensor[right];
                tensor[left] = a * cos[i] - b * sin[i];
                tensor[right] = b * cos[i] + a * sin[i];
            }
        }
    }

    private void normalize(float[] in, float[] gain, float[] out) {
        float sum = 0;
        for (float v : in) sum += v * v;
        float scale = (float) (1.0 / Math.sqrt(sum / width + epsilon));
        for (int i = 0; i < width; i++) {
            out[i] = in[i] * scale * gain[i];
        }
    }

    Session session() {
        return new Session();
    }

    record Prefix(int length, float[][] keys, float[][] values) {}

    Prefix readPrefix(DataInputStream input, int length) throws IOException {
        float[][] keys = new float[layers.length][length * kv];
        float[][] values = new float[layers.length][length * kv];
        for (int layer = 0; layer < layers.length; layer++) {
            readCache(input, keys[layer]);
            readCache(input, values[layer]);
        }
        return new Prefix(length, keys, values);
    }

    private static void readCache(DataInputStream input, float[] row) throws IOException {
        for (int i = 0; i < row.length; i++) {
            float v = input.readFloat();
            if (!Float.isFinite(v)) {
                throw new IOException("Nonfinite prefix cache entry");
            }
            row[i] = v;
        }
    }

    final class Session {
        private final float[][] keys = new float[layers.length][context * kv];
        private final float[][] values = new float[layers.length][context * kv];
        private final float[] residual = new float[width], normalized = new float[width];
        private final float[] query = new float[width], key = new float[kv], value = new float[kv];
        private final float[] attended = new float[width], branch = new float[width];
        private final float[] gate = new float[ff], up = new float[ff], scores = new float[context];
        private int length;

        void rewind(int pos) {
            if (pos < 0 || pos > length) {
                throw new IllegalArgumentException("Invalid cache position");
            }
            length = pos;
        }

        Prefix savePrefix() {
            float[][] pk = new float[layers.length][];
            float[][] pv = new float[layers.length][];
            for (int l = 0; l < layers.length; l++) {
                pk[l] = Arrays.copyOf(keys[l], length * kv);
                pv[l] = Arrays.copyOf(values[l], length * kv);
            }
            return new Prefix(length, pk, pv);
        }

        void loadPrefix(Prefix prefix) {
            length = prefix.length();
            for (int l = 0; l < layers.length; l++) {
                System.arraycopy(prefix.keys()[l], 0, keys[l], 0, length * kv);
                System.arraycopy(prefix.values()[l], 0, values[l], 0, length * kv);
            }
        }

        void append(int token, float[] logits) {
            if (length >= context || token < 0 || token >= vocabulary || (logits != null && logits.length != vocabulary)) {
                throw new IllegalArgumentException("Invalid token or context overflow");
            }
            embedding.embedding(token, residual);
            for (int i = 0; i < layers.length; i++) {
                Layer layer = layers[i];
                normalize(residual, layer.attentionGain(), normalized);
                layer.query().project(normalized, query, slices);
                layer.key().project(normalized, key, slices);
                layer.value().project(normalized, value, slices);
                if (qwen) {
                    add(query, layer.queryBias());
                    add(key, layer.keyBias());
                    add(value, layer.valueBias());
                }
                rotate(query, length);
                rotate(key, length);
                float[] keyCache = keys[i];
                float[] valueCache = values[i];
                System.arraycopy(key, 0, keyCache, length * kv, kv);
                System.arraycopy(value, 0, valueCache, length * kv, kv);
                attend(keyCache, valueCache);
                layer.output().project(attended, branch, slices);
                add(residual, branch);
                normalize(residual, layer.feedForwardGain(), normalized);
                layer.gate().project(normalized, gate, slices);
                layer.up().project(normalized, up, slices);
                for (int c = 0; c < ff; c++) {
                    gate[c] = (float) (gate[c] / (1.0 + Math.exp(-gate[c]))) * up[c];
                }
                layer.down().project(gate, branch, slices);
                add(residual, branch);
            }
            if (logits != null) {
                normalize(residual, finalGain, normalized);
                output.project(normalized, logits, slices);
            }
            length++;
        }

        private void attend(float[] keys, float[] values) {
            for (int head = 0; head < heads; head++) {
                int qOffset = head * HEAD, kvOffset = (head / queriesPerKey) * HEAD;
                float max = Float.NEGATIVE_INFINITY;
                for (int pos = 0; pos <= length; pos++) {
                    float score = 0;
                    int offset = pos * kv + kvOffset;
                    for (int i = 0; i < HEAD; i++) {
                        score += query[qOffset + i] * keys[offset + i];
                    }
                    scores[pos] = score * ATTENTION_SCALE;
                    max = Math.max(max, scores[pos]);
                }
                float total = 0;
                for (int pos = 0; pos <= length; pos++) {
                    scores[pos] = (float) Math.exp(scores[pos] - max);
                    total += scores[pos];
                }
                Arrays.fill(attended, qOffset, qOffset + HEAD, 0.0f);
                for (int pos = 0; pos <= length; pos++) {
                    float weight = scores[pos] / total;
                    int offset = pos * kv + kvOffset;
                    for (int i = 0; i < HEAD; i++) {
                        attended[qOffset + i] += weight * values[offset + i];
                    }
                }
            }
        }
    }

    private static void add(float[] dst, float[] inc) {
        for (int i = 0; i < dst.length; i++) {
            dst[i] += inc[i];
        }
    }
}
