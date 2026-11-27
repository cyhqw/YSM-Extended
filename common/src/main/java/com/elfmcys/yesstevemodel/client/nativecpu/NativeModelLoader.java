package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.cache.DecompressionBudget;
import com.elfmcys.yesstevemodel.resource.CompressedModelInput;
import com.elfmcys.yesstevemodel.resource.ModelPreprocessing;
import com.elfmcys.yesstevemodel.resource.PreprocessedAnimation;
import com.elfmcys.yesstevemodel.resource.PreprocessedModel;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Native preprocessing is scoped to the existing client worker, including cold source resolution. */
public final class NativeModelLoader implements ModelPreprocessing, AutoCloseable {
    private final ModelPreprocessing previous;
    private final boolean normalizeSources;
    private final java.util.List<DecompressionBudget.Lease> retained = new java.util.ArrayList<>();
    private final Set<PreprocessedAnimation> animations = Collections.newSetFromMap(new IdentityHashMap<>());
    private java.nio.file.Path preparedCacheFile;
    private PreprocessedModel preparedCache;
    private boolean javaOnly;
    private NativeModelLoader(boolean normalizeSources) {
        this.normalizeSources = normalizeSources;
        previous = CURRENT.get();
        javaOnly = !ModelCpuBackend.available();
        CURRENT.set(this);
    }
    public static NativeModelLoader open() { return open(true); }
    public static NativeModelLoader open(boolean normalizeSources) { return new NativeModelLoader(normalizeSources); }
    @Override public boolean allowNative() { return !javaOnly; }
    @Override public void close() {
        preparedCacheFile = null;
        preparedCache = null;
        animations.forEach(PreprocessedAnimation::close);
        animations.clear();
        retained.forEach(DecompressionBudget.Lease::close);
        retained.clear();
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }

    @Override public void offerPreparedCache(java.nio.file.Path file, PreprocessedModel model) {
        if (CURRENT.get() != this) throw new IllegalStateException("Prepared model must stay with its loading worker");
        preparedCacheFile = file.toAbsolutePath().normalize();
        preparedCache = model;
    }

    public PreprocessedModel takePreparedCache(java.nio.file.Path file) {
        if (CURRENT.get() != this) return null;
        PreprocessedModel result = file.toAbsolutePath().normalize().equals(preparedCacheFile) ? preparedCache : null;
        preparedCacheFile = null;
        preparedCache = null;
        return result;
    }

    @Override public RawYsmModel.RawGeometry geometry(byte[] json, int type, String hash) {
        if (javaOnly) return null;
        ModelLoadCheckpoint.check();
        var budget = DecompressionBudget.shared();
        // JSON tree, expanded faces and JNI copies share the caller's loading budget.
        long allowance = Math.max(64 * 1024L, json.length * 32L);
        if (allowance > budget.limits().modelBytes()) { javaOnly = true; return null; }
        var lease = budget.tryReserve(allowance);
        if (lease == null) { javaOnly = true; return null; }
        boolean completed = false;
        try {
            byte[] bytes;
            try {
                bytes = NativeModelBridge.parseGeometry(json, type, Math.toIntExact(allowance / 2));
            } catch (IllegalArgumentException error) {
                // Gson accepts additional syntax and scalar coercions. Let the existing
                // reader decide whether a native parser rejection is a valid Java input.
                if (error instanceof NativeModelBudgetException
                        || error.getMessage() != null && error.getMessage().startsWith("Invalid geometry JSON:")) { javaOnly = true; return null; }
                throw error;
            }
            ModelLoadCheckpoint.check();
            RawYsmModel.RawGeometry geometry = NativeModelData.geometry(bytes, type, hash);
            lease.resize(bytes.length * 2L + geometry.bones.size() * 256L);
            retained.add(lease);
            completed = true;
            return geometry;
        } finally {
            if (!completed) lease.close();
        }
    }

    @Override public RawYsmModel.RawAnimationFile animations(byte[] json, int type, String hash) {
        if (javaOnly) return null;
        var file = NativeAnimationParser.parse(json, type, hash);
        if (file == null) { javaOnly = true; return null; }
        animations.add(file.preprocessed);
        return file;
    }

    @Override public byte[] compressCacheBody(byte[] input, int offset, int length) {
        java.util.Objects.checkFromIndexSize(offset, length, input.length);
        if (javaOnly) return null;
        ModelLoadCheckpoint.check();
        var budget = DecompressionBudget.shared();
        budget.checkModelSize(length);
        long outputLimit = (long) length + (length >>> 8) + 64;
        // Input JNI copy, compression working/output memory and the returned Java frame.
        long allowance = Math.addExact(8L * 1024 * 1024, input.length + outputLimit * 2L);
        if (allowance > budget.limits().modelBytes()) return null;
        var lease = budget.tryReserve(allowance);
        if (lease == null) return null;
        long started = System.nanoTime();
        try (lease) {
            try {
                byte[] frame = NativeModelBridge.compressModelBody(input, offset, length, 3, Math.toIntExact(outputLimit));
                ModelLoadCheckpoint.check();
                return frame;
            } catch (UnsupportedOperationException | NativeModelBudgetException unavailable) {
                return null;
            }
        } finally {
            com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("standard cache compression (native)", started, System.nanoTime());
        }
    }

    /** Admit input first; the synchronous native callback expands the lease before decompression. */
    @Override public EncryptedModel modelEncrypted(byte[] input) {
        if (CURRENT.get() != this) throw new IllegalStateException("Encrypted model must stay with its loading worker");
        if (javaOnly) return null;
        ModelLoadCheckpoint.check();
        var budget = DecompressionBudget.shared();
        // Encrypted JNI input, decrypted frame and the YSM codec's restored frame.
        long inputBytes = Math.max(64 * 1024L, input.length * 3L);
        if (inputBytes > budget.limits().modelBytes()) { javaOnly = true; return null; }
        var lease = budget.tryReserve(inputBytes);
        if (lease == null) { javaOnly = true; return null; }
        boolean completed = false;
        try {
            long started = System.nanoTime();
            long[] preparedAt = {started};
            var result = NativeEnvelopeBridge.decryptAndParse(input, rawSize -> {
                preparedAt[0] = System.nanoTime();
                com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("crypto-3 envelope (native)", started, preparedAt[0]);
                ModelLoadCheckpoint.check();
                long limit = budget.limits().modelBytes();
                // The authenticated length still needs bounds before multiplication or narrowing.
                if (rawSize < 0 || rawSize > Integer.MAX_VALUE - 8L || rawSize > (limit - inputBytes) / 8L) return 0;
                long allowance = inputBytes + Math.max(8L * 1024 * 1024, rawSize * 8L);
                if (allowance > limit) return 0;
                try { lease.resize(allowance); }
                catch (IllegalArgumentException | IllegalStateException unavailable) { return 0; }
                return Math.min(Integer.MAX_VALUE, (allowance - inputBytes) / 3);
            });
            if (result == null) { javaOnly = true; return null; }
            long parsed = System.nanoTime();
            byte[] frame = result.frame();
            if (frame != null) {
                com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("crypto-3 envelope (native)", started, parsed);
                ModelLoadCheckpoint.check();
                javaOnly = true;
                return new EncryptedModel(null, new CompressedModelInput(frame, 0, frame.length,
                        CompressedModelInput.Compression.YSM_ZSTD, 0, true, CompressedModelInput.Footer.STANDALONE, -1));
            }
            com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("decrypted model parsing and transfer (native)", preparedAt[0], parsed);
            ModelLoadCheckpoint.check();
            PreprocessedModel model = NativeModelData.decode(result.model());
            long decoded = System.nanoTime();
            com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("native model tables Java decode", parsed, decoded);
            ModelLoadCheckpoint.check();
            long required = model.estimatedBytes();
            if (required > budget.limits().modelBytes()) { javaOnly = true; return null; }
            try { lease.resize(required); }
            catch (IllegalArgumentException | IllegalStateException unavailable) { javaOnly = true; return null; }
            retained.add(lease);
            completed = true;
            return new EncryptedModel(model, null);
        } catch (UnsupportedOperationException | NativeModelBudgetException unsupported) {
            javaOnly = true; return null;
        } finally { if (!completed) lease.close(); }
    }

    @Override public PreprocessedModel model(CompressedModelInput input, boolean normalizeCache) {
        if (javaOnly) return null;
        ModelLoadCheckpoint.check();
        var budget = DecompressionBudget.shared();
        long inputBytes = Math.max(64 * 1024L, input.length() * 2L);
        if (inputBytes > budget.limits().modelBytes()) { javaOnly = true; return null; }
        var lease = budget.tryReserve(inputBytes);
        if (lease == null) { javaOnly = true; return null; }
        boolean completed = false;
        try {
            byte[] bytes = input.offset() == 0 && input.length() == input.bytes().length ? input.bytes()
                    : Arrays.copyOfRange(input.bytes(), input.offset(), input.offset() + input.length());
            boolean runtimeCache = !normalizeCache && input.format() == 32
                    && input.footer() == CompressedModelInput.Footer.CACHE;
            // A lazy body must keep its own immutable source, not a caller-owned array.
            if (runtimeCache && bytes == input.bytes()) bytes = bytes.clone();
            long rawSize = input.expectedLength() >= 0 ? input.expectedLength()
                    : NativeModelBridge.modelBodySize(bytes, input.compression().ordinal());
            // Java's counting decoder supports frames without a declared size. Do not
            // turn a native working-memory estimate into a lower model-size limit.
            if (rawSize < 0) { javaOnly = true; return null; }
            long limit = budget.limits().modelBytes();
            // Reserve decompression, native tables, JNI transfer and Java assembly together.
            long allowance = Math.addExact(inputBytes, Math.max(normalizeCache ? 8L * 1024 * 1024 : 256 * 1024L, rawSize * 8L));
            if (allowance > limit) { javaOnly = true; return null; }
            try { lease.resize(allowance); }
            catch (IllegalStateException unavailable) { javaOnly = true; return null; }
            int rawLimit = Math.toIntExact(rawSize);
            // JNI copies the encoded input; the YSM codec also restores a temporary copy.
            long lazyBodyPeak = runtimeCache
                    ? Math.addExact(Math.multiplyExact(bytes.length,
                            input.compression() == CompressedModelInput.Compression.YSM_ZSTD ? 3L : 2L),
                            Math.multiplyExact(rawSize, 2L))
                    : 0;
            if (lazyBodyPeak >= allowance) { javaOnly = true; return null; }
            byte[] result;
            try {
                int outputLimit = Math.toIntExact((allowance - Math.max(inputBytes, lazyBodyPeak)) / 3);
                result = runtimeCache
                        ? NativeModelBridge.parseModelBodyForRuntime(bytes, input.compression().ordinal(), input.format(),
                                input.embeddedFormat(), input.footer().ordinal(), input.expectedLength(), rawLimit,
                                outputLimit, false)
                        : normalizeCache ? NativeModelBridge.parseModelBodyForCache(bytes, input.compression().ordinal(), input.format(),
                                input.embeddedFormat(), input.footer().ordinal(), input.expectedLength(), rawLimit,
                                outputLimit, true)
                        : NativeModelBridge.parseModelBody(bytes, input.compression().ordinal(), input.format(),
                                input.embeddedFormat(), input.footer().ordinal(), input.expectedLength(), rawLimit,
                                outputLimit, normalizeCache);
            } catch (UnsupportedOperationException | NativeModelBudgetException unsupported) { javaOnly = true; return null; }
            ModelLoadCheckpoint.check();
            PreprocessedModel model;
            if (runtimeCache) {
                byte[] source = bytes;
                int compression = input.compression().ordinal();
                boolean embeddedFormat = input.embeddedFormat();
                model = NativeModelData.decode(result, () -> {
                    byte[] body = NativeModelBridge.decompressModelBody(source, compression, rawSize, rawLimit);
                    return embeddedFormat ? Arrays.copyOfRange(body, Integer.BYTES, body.length) : body;
                }, lazyBodyPeak);
            } else model = NativeModelData.decode(result);
            long required = model.estimatedBytes();
            if (required > budget.limits().modelBytes()) { javaOnly = true; return null; }
            try { lease.resize(required); }
            catch (IllegalStateException unavailable) { javaOnly = true; return null; }
            retained.add(lease);
            completed = true;
            return model;
        } finally { if (!completed) lease.close(); }
    }

    @Override public PreprocessedModel resources(Resources source, byte[] manifest) {
        if (javaOnly) return null;
        ModelLoadCheckpoint.check();
        long started = System.nanoTime();
        NativeResourceBatch batch = NativeResourceBatch.collect(source, manifest);
        long collected = System.nanoTime();
        com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("resource collection and image metadata", started, collected);
        long allowance = normalizeSources ? Math.max(8L * 1024 * 1024, batch.allowance()) : batch.allowance();
        var budget = DecompressionBudget.shared();
        if (allowance > budget.limits().modelBytes()) { javaOnly = true; return null; }
        var lease = budget.tryReserve(allowance);
        if (lease == null) { javaOnly = true; return null; }
        boolean completed = false;
        try {
            byte[] bytes;
            try { bytes = batch.parse(normalizeSources, Math.toIntExact(allowance / 3)); }
            catch (UnsupportedOperationException | NativeModelBudgetException unsupported) { javaOnly = true; return null; }
            long parsed = System.nanoTime();
            com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("resource digest, native parsing and transfer", collected, parsed);
            ModelLoadCheckpoint.check();
            var model = NativeModelData.decode(bytes);
            long decoded = System.nanoTime();
            com.elfmcys.yesstevemodel.model.ModelLoadProfiler.duration("native model tables Java decode", parsed, decoded);
            if (normalizeSources) {
                com.elfmcys.yesstevemodel.YesSteveModel.LOGGER.info("[YSM Load] Native resource stages: collect={}ms, parse/transfer={}ms, javaDecode={}ms",
                        (collected - started) / 1_000_000, (parsed - collected) / 1_000_000, (decoded - parsed) / 1_000_000);
            }
            long required = model.estimatedBytes();
            if (required > budget.limits().modelBytes()) { javaOnly = true; return null; }
            try { lease.resize(required); }
            catch (IllegalStateException unavailable) { javaOnly = true; return null; }
            retained.add(lease);
            completed = true;
            return model;
        } finally { if (!completed) lease.close(); }
    }

    /** Runs before assembly so a feature fallback applies to every part of the model. */
    public void prepare(RawYsmModel model) {
        if (CURRENT.get() != this || model.javaCpuOnly || javaOnly) {
            model.javaCpuOnly = true;
            return;
        }
        prepareAnimations(model.mainEntity.animationFiles.values());
        for (var sub : model.vehicles) prepareAnimations(sub.animationFiles.values());
        for (var sub : model.projectiles) prepareAnimations(sub.animationFiles.values());
        model.javaCpuOnly = javaOnly;
    }

    private void prepareAnimations(Iterable<RawYsmModel.RawAnimationFile> files) {
        for (var file : files) {
            if (javaOnly) return;
            var prepared = NativeAnimationParser.prepare(file);
            if (prepared == null) { javaOnly = true; return; }
            animations.add(prepared);
        }
    }
}
