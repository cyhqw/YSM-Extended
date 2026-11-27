package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.resource.PreprocessedAnimation;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import io.netty.buffer.Unpooled;

import java.util.List;

/** Client-worker animation transport. Source discovery and model expression scopes stay in Java. */
public final class NativeAnimationParser {
    private static final int RAW_MAGIC = 0x31524159;
    private static final int RUNTIME_MAGIC = 0x32524159;
    private NativeAnimationParser() {}

    public static RawYsmModel.RawAnimationFile parse(byte[] json, int type, String hash) {
        ModelLoadCheckpoint.check();
        DecompressionBudget.Lease lease = reserve(Math.max(64 * 1024L, json.length * 32L));
        if (lease == null) return null;
        boolean owned = false;
        try {
            byte[] bytes;
            try {
                bytes = NativeAnimationBridge.parse(json, type, hash, outputLimit(json.length * 32L));
            } catch (IllegalArgumentException error) {
                // Gson's accepted syntax is wider than serde_json; the Java reader validates that input.
                if (error instanceof NativeModelBudgetException
                        || error.getMessage() != null && error.getMessage().startsWith("Invalid animation JSON:")) return null;
                throw error;
            }
            ModelLoadCheckpoint.check();
            var file = decode(bytes);
            retain(file.preprocessed, lease, bytes.length);
            owned = true;
            return file;
        } finally { if (!owned) lease.close(); }
    }

    public static PreprocessedAnimation prepare(RawYsmModel.RawAnimationFile file) {
        if (file.preprocessed != null) return file.preprocessed;
        return preprocess(file, false).preprocessed;
    }

    /** Returns a new normalized file; the source and any existing prepared data remain usable. */
    public static RawYsmModel.RawAnimationFile normalizeForCache(RawYsmModel.RawAnimationFile file) {
        return preprocess(file, true);
    }

    private static RawYsmModel.RawAnimationFile preprocess(RawYsmModel.RawAnimationFile file, boolean normalize) {
        ModelLoadCheckpoint.check();
        long allowance = Math.max(64 * 1024L, estimateRaw(file) * 16L);
        DecompressionBudget.Lease lease = reserve(allowance);
        if (lease == null) return file;
        boolean owned = false;
        try {
            byte[] raw = encodeRaw(file, Math.toIntExact(allowance / 8));
            byte[] bytes;
            try { bytes = NativeAnimationBridge.prepare(raw, normalize, outputLimit(allowance)); }
            catch (NativeModelBudgetException unavailable) { return file; }
            ModelLoadCheckpoint.check();
            RawYsmModel.RawAnimationFile result;
            if (normalize) result = decode(bytes);
            else {
                result = file;
                try (YSMByteBuf reader = new YSMByteBuf(Unpooled.wrappedBuffer(bytes))) {
                    result.preprocessed = PreprocessedAnimation.read(reader);
                    end(reader);
                }
            }
            retain(result.preprocessed, lease, bytes.length);
            owned = true;
            return result;
        } finally { if (!owned) lease.close(); }
    }

    private static DecompressionBudget.Lease reserve(long allowance) {
        var budget = DecompressionBudget.shared();
        if (allowance > budget.limits().modelBytes()) return null;
        return budget.tryReserve(allowance);
    }
    private static int outputLimit(long allowance) { return Math.toIntExact(Math.max(64 * 1024L, allowance) / 4); }
    private static void retain(PreprocessedAnimation data, DecompressionBudget.Lease lease, int bytes) {
        long retained = bytes * 4L;
        lease.resize(retained);
        data.ownReservation(lease, retained);
    }

    /** The enclosing compressed-model payload already owns its budget when it calls this entry. */
    public static RawYsmModel.RawAnimationFile decode(byte[] bytes) {
        try (YSMByteBuf reader = new YSMByteBuf(Unpooled.wrappedBuffer(bytes))) {
            return decode(reader);
        }
    }

    /** Consumes a bounded view; the caller owns and releases its backing transfer. */
    static RawYsmModel.RawAnimationFile decode(YSMByteBuf reader) {
        var file = readRaw(reader);
        file.preprocessed = PreprocessedAnimation.read(reader);
        end(reader);
        return file;
    }

    private static void end(YSMByteBuf reader) {
        if (reader.getRawBuf().isReadable()) throw new IllegalArgumentException("Trailing animation transfer data");
    }

    private static RawYsmModel.RawAnimationFile readRaw(YSMByteBuf reader) {
        long magic = reader.readDword();
        boolean runtime = magic == RUNTIME_MAGIC;
        if (!runtime && magic != RAW_MAGIC) throw new IllegalArgumentException("Unsupported raw animation version");
        var file = new RawYsmModel.RawAnimationFile();
        file.rawFramesPending = runtime;
        file.animType = reader.readVarInt(); file.fileHash = reader.readString();
        int count = reader.readVarInt();
        for (int i = 0; i < count; i++) {
            var animation = new RawYsmModel.RawAnimation();
            animation.name = reader.readString(); animation.length = reader.readFloat(); animation.loopMode = reader.readVarInt();
            animation.unkInt1 = reader.readVarInt(); animation.unkInt2 = reader.readVarInt();
            int blends = reader.readVarInt();
            for (int j = 0; j < blends; j++) animation.blendWeight = scalar(reader);
            animation.unkInt4 = reader.readVarInt();
            int bones = reader.readVarInt();
            for (int bone = 0; bone < bones; bone++) {
                var track = new RawYsmModel.RawBoneAnimation(); track.boneName = reader.readString();
                if (!runtime) {
                    readChannel(reader, track.rotation); readChannel(reader, track.position); readChannel(reader, track.scale);
                }
                animation.boneAnimations.add(track);
            }
            int events = reader.readVarInt();
            for (int event = 0; event < events; event++) {
                var group = new RawYsmModel.RawTimelineEvent();
                int texts = reader.readVarInt();
                for (int text = 0; text < texts; text++) group.events.add(reader.readString());
                group.timestamp = reader.readFloat(); animation.timelineEvents.add(group);
            }
            int sounds = reader.readVarInt();
            for (int sound = 0; sound < sounds; sound++) {
                var effect = new RawYsmModel.RawSoundEffect(); effect.effectName = reader.readString();
                effect.timestamp = reader.readFloat(); animation.soundEffects.add(effect);
            }
            file.animations.put(animation.name, animation);
        }
        return file;
    }

    private static void readChannel(YSMByteBuf reader, List<RawYsmModel.RawKeyframe> frames) {
        int count = reader.readVarInt();
        for (int i = 0; i < count; i++) {
            float timestamp = reader.readFloat();
            int interpolation = reader.readVarInt();
            Object[] first = vector(reader);
            boolean hasPreData = reader.readVarInt() > 0;
            Object[] before = hasPreData ? first : new Object[3];
            Object[] after = hasPreData ? vector(reader) : first;
            frames.add(new RawYsmModel.RawKeyframe(timestamp, interpolation, before, after, hasPreData));
        }
    }
    private static Object[] vector(YSMByteBuf reader) { return new Object[]{scalar(reader), scalar(reader), scalar(reader)}; }
    private static Object scalar(YSMByteBuf reader) {
        return switch (reader.readByte()) { case 1 -> reader.readFloat(); case 2 -> reader.readString(); default -> null; };
    }

    public static byte[] encodeRaw(RawYsmModel.RawAnimationFile file, int maxBytes) {
        file.ensureRaw();
        try (YSMByteBuf writer = new YSMByteBuf(Unpooled.buffer(Math.min(256, maxBytes), maxBytes))) {
            writer.writeDword(RAW_MAGIC); writer.writeVarInt(file.animType); writer.writeString(file.fileHash);
            writer.writeVarInt(file.animations.size());
            for (var animation : file.animations.values()) {
                writer.writeString(animation.name); writer.writeFloat(animation.length); writer.writeVarInt(animation.loopMode);
                writer.writeVarInt(animation.unkInt1); writer.writeVarInt(animation.unkInt2);
                writer.writeVarInt(animation.blendWeight == null ? 0 : 1);
                if (animation.blendWeight != null) scalar(writer, animation.blendWeight);
                writer.writeVarInt(animation.unkInt4); writer.writeVarInt(animation.boneAnimations.size());
                for (var bone : animation.boneAnimations) {
                    writer.writeString(bone.boneName); writeChannel(writer, bone.rotation); writeChannel(writer, bone.position); writeChannel(writer, bone.scale);
                }
                writer.writeVarInt(animation.timelineEvents.size());
                for (var event : animation.timelineEvents) {
                    writer.writeVarInt(event.events.size());
                    for (String text : event.events) writer.writeString(text);
                    writer.writeFloat(event.timestamp);
                }
                writer.writeVarInt(animation.soundEffects.size());
                for (var sound : animation.soundEffects) { writer.writeString(sound.effectName); writer.writeFloat(sound.timestamp); }
            }
            return writer.toArray();
        }
    }
    private static void writeChannel(YSMByteBuf writer, List<RawYsmModel.RawKeyframe> frames) {
        writer.writeVarInt(frames.size());
        for (var frame : frames) {
            writer.writeFloat(frame.timestamp); writer.writeVarInt(frame.interpolationMode);
            for (int axis = 0; axis < 3; axis++) scalar(writer, frame.rawValue(axis, frame.hasPreData));
            writer.writeVarInt(frame.hasPreData ? 1 : 0);
            if (frame.hasPreData) for (int axis = 0; axis < 3; axis++) scalar(writer, frame.rawValue(axis, false));
        }
    }
    private static void scalar(YSMByteBuf writer, Object value) {
        if (value instanceof Float number) { writer.writeByte((byte) 1); writer.writeFloat(number); }
        else if (value instanceof String expression) { writer.writeByte((byte) 2); writer.writeString(expression); }
        else writer.writeByte((byte) 0);
    }
    private static long estimateRaw(RawYsmModel.RawAnimationFile file) {
        file.ensureRaw();
        long bytes = 32 + textBytes(file.fileHash);
        for (var animation : file.animations.values()) {
            bytes += 64 + textBytes(animation.name) + scalarBytes(animation.blendWeight);
            for (var bone : animation.boneAnimations) {
                bytes += 32 + textBytes(bone.boneName);
                for (var channel : List.of(bone.rotation, bone.position, bone.scale)) {
                    for (var frame : channel) {
                        bytes += 16;
                        for (int axis = 0; axis < 3; axis++) bytes += scalarBytes(frame.rawValue(axis, false));
                        if (frame.hasPreData) for (int axis = 0; axis < 3; axis++) bytes += scalarBytes(frame.rawValue(axis, true));
                    }
                }
            }
            for (var event : animation.timelineEvents) {
                bytes += 16;
                for (String text : event.events) bytes += textBytes(text);
            }
            for (var sound : animation.soundEffects) bytes += 16 + textBytes(sound.effectName);
        }
        return bytes;
    }
    private static long scalarBytes(Object value) { return value instanceof String text ? textBytes(text) + 1 : 5; }
    private static long textBytes(String text) { return text == null ? 5 : 5L + text.length() * 3L; }
}
