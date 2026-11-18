package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;

import java.util.LinkedHashMap;
import java.util.Map;

/** Data-only animation transfer. Its optional loading reservation has one owning worker. */
public final class PreprocessedAnimation implements AutoCloseable {
    public static final int MAGIC = 0x31504159;
    public final String[] expressions;
    public final float[] constants;
    public final int[] expressionIndices;
    public final boolean[] rotations;
    public final Map<String, Track> tracks;
    private DecompressionBudget.Lease lease;
    private long estimatedBytes;

    public record Channel(float[] times, int[] descriptors) {
        public int size() { return times.length / 2; }
    }
    public record Track(float lengthTicks, Channel[][] bones, float[] timelineTicks, float[] soundTicks) {}

    private PreprocessedAnimation(String[] expressions, float[] constants, int[] expressionIndices,
                                  boolean[] rotations, Map<String, Track> tracks) {
        this.expressions = expressions;
        this.constants = constants;
        this.expressionIndices = expressionIndices;
        this.rotations = rotations;
        this.tracks = tracks;
    }

    public static PreprocessedAnimation read(YSMByteBuf reader) {
        if (reader.readDword() != MAGIC) throw new IllegalArgumentException("Unsupported prepared animation version");
        String[] expressions = new String[count(reader)];
        for (int i = 0; i < expressions.length; i++) expressions[i] = reader.readString();
        int vectors = count(reader);
        float[] constants = new float[Math.multiplyExact(vectors, 3)];
        int[] indices = new int[constants.length];
        boolean[] rotations = new boolean[vectors];
        for (int vector = 0; vector < vectors; vector++) {
            for (int axis = 0; axis < 3; axis++) constants[vector * 3 + axis] = reader.readFloat();
            for (int axis = 0; axis < 3; axis++) {
                int index = reader.readVarInt() - 1;
                if (index < -1 || index >= expressions.length) throw new IllegalArgumentException("Invalid animation expression index");
                indices[vector * 3 + axis] = index;
            }
            rotations[vector] = reader.readVarInt() != 0;
        }
        Map<String, Track> tracks = new LinkedHashMap<>();
        int animations = count(reader);
        for (int animation = 0; animation < animations; animation++) {
            String name = reader.readString();
            float length = reader.readFloat();
            Channel[][] bones = new Channel[count(reader)][3];
            for (Channel[] bone : bones) {
                for (int channel = 0; channel < 3; channel++) {
                    int frames = count(reader);
                    float[] times = new float[Math.multiplyExact(frames, 2)];
                    int[] descriptors = new int[Math.multiplyExact(frames, 6)];
                    for (int frame = 0; frame < frames; frame++) {
                        int kind = reader.readVarInt();
                        if (kind < 0 || kind > 2) throw new IllegalArgumentException("Invalid prepared animation interpolation");
                        descriptors[frame * 6] = kind;
                        times[frame * 2] = reader.readFloat();
                        times[frame * 2 + 1] = reader.readFloat();
                        for (int point = 1; point <= 5; point++) {
                            int index = reader.readVarInt();
                            if (index < 0 || index >= vectors) throw new IllegalArgumentException("Invalid animation vector index");
                            descriptors[frame * 6 + point] = index;
                        }
                    }
                    bone[channel] = new Channel(times, descriptors);
                }
            }
            float[] timeline = times(reader), sounds = times(reader);
            tracks.put(name, new Track(length, bones, timeline, sounds));
        }
        return new PreprocessedAnimation(expressions, constants, indices, rotations, tracks);
    }

    private static float[] times(YSMByteBuf reader) {
        float[] values = new float[count(reader)];
        for (int i = 0; i < values.length; i++) values[i] = reader.readFloat();
        return values;
    }

    private static int count(YSMByteBuf reader) {
        int count = reader.readVarInt();
        if (count < 0 || count > reader.getRawBuf().readableBytes()) throw new IllegalArgumentException("Invalid animation transfer count");
        return count;
    }

    public void ownReservation(DecompressionBudget.Lease reservation, long bytes) {
        if (lease != null) throw new IllegalStateException("Animation reservation already owned");
        lease = reservation;
        estimatedBytes = bytes;
    }

    public long estimatedBytes() { return estimatedBytes; }

    @Override public void close() {
        if (lease != null) {
            lease.close();
            lease = null;
        }
    }
}
