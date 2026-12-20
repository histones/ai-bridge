package com.stenos_ai_bridge.local;

import java.io.DataInputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.stream.IntStream;

final class GgmlMatrix implements SmolDecoder.Weights {
    private static final int Q4_0 = 2, Q5_0 = 6, Q8_0 = 8, Q4_K = 12, Q6_K = 14;
    private static final VarHandle WORDS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    private static final int BYTE_NIBBLES = 0x0f0f0f0f;
    private static final long LANE_NIBBLES = 0x000f000f000f000fL;
    private static final long LANE_HIGH_BITS = 0x0010001000100010L;
    private static final float[] HALF_TABLE = new float[65536];

    static {
        for (int i = 0; i < 65536; i++) {
            HALF_TABLE[i] = Float.float16ToFloat((short) i);
        }
    }

    private final int type, columns, blockWidth, blockBytes, rowBytes;
    private final boolean packedProjection;
    private final byte[] bytes;

    private GgmlMatrix(DataInputStream input, int rows, int columns, boolean compact) throws IOException {
        type = Integer.reverseBytes(input.readInt());
        this.columns = columns;
        packedProjection = compact && (type == Q4_0 || type == Q5_0);
        blockWidth = type == Q4_K || type == Q6_K ? 256 : 32;
        blockBytes = switch (type) {
            case Q4_0 -> 18;
            case Q5_0 -> 22;
            case Q8_0 -> 34;
            case Q4_K -> 144;
            case Q6_K -> 210;
            default -> throw new IOException("Unsupported GGML tensor type " + type);
        };
        if (columns % blockWidth != 0) {
            throw new IOException("Misaligned GGML row");
        }
        rowBytes = columns / blockWidth * blockBytes;
        bytes = new byte[Math.multiplyExact(rows, rowBytes)];
        input.readFully(bytes);
    }

    static GgmlMatrix read(DataInputStream input, int rows, int columns, boolean compact) throws IOException {
        return new GgmlMatrix(input, rows, columns, compact);
    }

    @Override
    public void project(float[] vector, float[] output, int slices) {
        if (!packedProjection) {
            SmolDecoder.Weights.super.project(vector, output, slices);
            return;
        }
        var activation = new PackedInput(vector, columns, type == Q5_0 ? 16 : 8);
        if (slices <= 1) {
            for (int row = 0; row < output.length; row++) {
                output[row] = packedRow(row, activation);
            }
            return;
        }
        IntStream.range(0, slices).parallel().forEach(part -> {
            int end = output.length * (part + 1) / slices;
            for (int row = output.length * part / slices; row < end; row++) {
                output[row] = packedRow(row, activation);
            }
        });
    }

    private float packedRow(int row, PackedInput input) {
        boolean fiveBit = type == Q5_0;
        int offset = row * rowBytes;
        float result = 0;
        for (int block = 0; block < input.scale.length; block++, offset += blockBytes) {
            int highBits = fiveBit ? (int) WORDS.get(bytes, offset + 2) : 0;
            int start = offset + (fiveBit ? 6 : 2);
            long sum = -input.adjustment[block];
            for (int group = 0; group < 4; group++) {
                int word = (int) WORDS.get(bytes, start + group * 4);
                long low = Long.expand(Integer.compress(word, BYTE_NIBBLES), LANE_NIBBLES);
                long high = Long.expand(Integer.compress(word >>> 4, BYTE_NIBBLES), LANE_NIBBLES);
                if (fiveBit) {
                    low |= Long.expand(highBits >>> (group * 4), LANE_HIGH_BITS);
                    high |= Long.expand(highBits >>> (group * 4 + 16), LANE_HIGH_BITS);
                }
                int lane = block * 8 + group;
                sum += input.dot(low, lane) + input.dot(high, lane + 4);
            }
            result += half(offset) * (sum * input.scale[block]);
        }
        return result;
    }

    private static final class PackedInput {
        final long[] positive, negative;
        final float[] scale;
        final int[] adjustment;

        PackedInput(float[] input, int columns, int weightZero) {
            positive = new long[columns / 4];
            negative = new long[columns / 4];
            scale = new float[columns / 32];
            adjustment = new int[columns / 32];
            for (int block = 0; block < scale.length; block++) {
                int offset = block * 32;
                float max = 0;
                for (int i = 0; i < 32; i++) {
                    max = Math.max(max, Math.abs(input[offset + i]));
                }
                scale[block] = max / 127f;
                float inverse = max == 0 ? 0 : 127f / max;
                int sum = 0;
                for (int lane = 0; lane < 8; lane++) {
                    long pos = 0, neg = 0;
                    for (int i = 0; i < 4; i++) {
                        int value = Math.round(inverse * input[offset + lane * 4 + i]);
                        pos = pos << 16 | Math.max(value, 0);
                        neg = neg << 16 | Math.max(-value, 0);
                        sum += value;
                    }
                    positive[block * 8 + lane] = pos;
                    negative[block * 8 + lane] = neg;
                }
                adjustment[block] = sum * weightZero;
            }
        }

        long dot(long weights, int lane) {
            return ((weights * positive[lane]) >>> 48) - ((weights * negative[lane]) >>> 48);
        }
    }

    @Override
    public float row(int row, float[] vector) {
        int offset = row * rowBytes;
        float result = 0;
        for (int column = 0; column < columns; column += blockWidth, offset += blockBytes) {
            result += switch (type) {
                case Q4_0 -> q4(offset, vector, column, null);
                case Q5_0 -> q5(offset, vector, column, null);
                case Q8_0 -> q8(offset, vector, column);
                case Q4_K -> q4k(offset, vector, column);
                case Q6_K -> q6k(offset, vector, column);
                default -> throw new AssertionError(type);
            };
        }
        return result;
    }

    @Override
    public void embedding(int row, float[] output) {
        if (type != Q4_0 && type != Q5_0 && type != Q8_0) {
            throw new IllegalStateException("Unsupported embedding tensor type " + type);
        }
        int offset = row * rowBytes;
        for (int column = 0; column < columns; column += blockWidth, offset += blockBytes) {
            switch (type) {
                case Q4_0 -> q4(offset, null, column, output);
                case Q5_0 -> q5(offset, null, column, output);
                case Q8_0 -> {
                    float scale = half(offset);
                    for (int i = 0; i < 32; i++) {
                        output[column + i] = scale * bytes[offset + 2 + i];
                    }
                }
                default -> throw new AssertionError(type);
            }
        }
    }

    private float q4(int offset, float[] vector, int column, float[] decoded) {
        float scale = half(offset);
        float firstDot = 0, secondDot = 0;
        for (int index = 0; index < 16; index++) {
            int packed = u(offset + 2 + index);
            int first = (packed & 15) - 8;
            int second = (packed >>> 4) - 8;
            if (decoded == null) {
                firstDot += first * vector[column + index];
                secondDot += second * vector[column + index + 16];
            } else {
                decoded[column + index] = scale * first;
                decoded[column + index + 16] = scale * second;
            }
        }
        return scale * (firstDot + secondDot);
    }

    private float q5(int offset, float[] vector, int column, float[] decoded) {
        float scale = half(offset);
        int high = u(offset + 2) | u(offset + 3) << 8 | u(offset + 4) << 16 | u(offset + 5) << 24;
        float a = 0, b = 0;
        for (int index = 0; index < 16; index++) {
            int low = u(offset + 6 + index);
            int first = ((low & 15) | ((high >>> index) & 1) << 4) - 16;
            int second = ((low >>> 4) | ((high >>> (index + 16)) & 1) << 4) - 16;
            if (decoded == null) {
                a += first * vector[column + index];
                b += second * vector[column + index + 16];
            } else {
                decoded[column + index] = scale * first;
                decoded[column + index + 16] = scale * second;
            }
        }
        return scale * (a + b);
    }

    private float q8(int offset, float[] vector, int column) {
        float a = 0, b = 0, c = 0, d = 0;
        for (int i = 0; i < 32; i += 4) {
            int start = offset + 2 + i;
            a += bytes[start] * vector[column + i];
            b += bytes[start + 1] * vector[column + i + 1];
            c += bytes[start + 2] * vector[column + i + 2];
            d += bytes[start + 3] * vector[column + i + 3];
        }
        return half(offset) * ((a + b) + (c + d));
    }

    private float q4k(int offset, float[] vector, int column) {
        float d = half(offset), dmin = half(offset + 2);
        float total = 0;
        for (int group = 0; group < 8; group++) {
            int scale, min;
            int factors = offset + 4;
            if (group < 4) {
                scale = u(factors + group) & 63;
                min = u(factors + group + 4) & 63;
            } else {
                int combined = u(factors + group + 4);
                scale = (combined & 15) | (u(factors + group - 4) >>> 6) << 4;
                min = (combined >>> 4) | (u(factors + group) >>> 6) << 4;
            }
            int packed = offset + 16 + (group >>> 1) * 32;
            int shift = (group & 1) * 4;
            int at = column + group * 32;
            float dot = 0, sum = 0;
            for (int i = 0; i < 32; i++) {
                float value = vector[at + i];
                dot += ((u(packed + i) >>> shift) & 15) * value;
                sum += value;
            }
            total += (d * scale) * dot - (dmin * min) * sum;
        }
        return total;
    }

    private float q6k(int offset, float[] vector, int column) {
        float total = 0;
        for (int group = 0; group < 16; group++) {
            int start = group * 16;
            int half = start >>> 7;
            int plane = (start & 127) >>> 5;
            int lane = start & 31;
            int lo = offset + half * 64 + (plane & 1) * 32 + lane;
            int hi = offset + 128 + half * 32 + lane;
            int lowShift = (plane >>> 1) * 4;
            int highShift = plane * 2;
            float dot = 0;
            for (int i = 0; i < 16; i++) {
                int code = ((u(lo + i) >>> lowShift) & 15) | ((u(hi + i) >>> highShift) & 3) << 4;
                dot += (code - 32) * vector[column + start + i];
            }
            total += bytes[offset + 192 + group] * dot;
        }
        return half(offset + 208) * total;
    }

    private int u(int offset) {
        return Byte.toUnsignedInt(bytes[offset]);
    }

    private float half(int offset) {
        return HALF_TABLE[u(offset) | (u(offset + 1) << 8)];
    }
}
