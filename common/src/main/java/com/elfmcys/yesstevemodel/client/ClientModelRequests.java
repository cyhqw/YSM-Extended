package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ModelAssemblyFactory;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.LocalModelRepository.CachedModelSource;
import com.elfmcys.yesstevemodel.model.LocalModelRepository.ResolvedSource;
import com.elfmcys.yesstevemodel.model.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.model.ModelLoadPriority;
import com.elfmcys.yesstevemodel.model.ModelLoadProfiler;
import com.elfmcys.yesstevemodel.model.PriorityModelLoader;
import com.elfmcys.yesstevemodel.model.cache.CachedModelReader;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.model.cache.ParsedModelHandoff;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.ModelExpressionParser.DeferredExpressions;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YsmCrypt.CachePayload;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/** Owns source identities, request jobs and their CPU results, never the visible catalog or selection. */
final class ClientModelRequests {
    private static final ModelLoadProfiler LOAD_PROFILER = new ModelLoadProfiler(text -> YesSteveModel.LOGGER.info(text));
    private static final int METADATA_WRITE_DELAY_SECONDS = 2;
    interface Listener {
        void resolved(String id, Source source, CachedModelSource resolved);
        void failed(String id, Source source);
    }

    record Source(ModelCacheStore.Reference cache, ServerModelInfo modelInfo, boolean isAuth,
                  boolean alwaysLazy, String revision, LocalModelRepository.DiscoveredSource local)
            implements ModelCatalogEntry.Source {}

    record PendingModel(ModelAssembly assembly, String modelId, int generation, @Nullable Source source,
                        @Nullable Request request) {
        PendingModel(ModelAssembly assembly, String modelId, int generation) {
            this(assembly, modelId, generation, null, null);
        }
        PendingModel(ModelAssembly assembly, String modelId, int generation, Source source) {
            this(assembly, modelId, generation, source, null);
        }

        boolean preparesResidentModel() {
            return request != null && request.residentModel != null;
        }
    }

    final class Request {
        final String id;
        final Source source;
        @Nullable final ModelAssembly residentModel;
        final int generation = ClientModelRequests.this.generation.get();
        final long session = clientSession.get();
        final long started = System.nanoTime();
        volatile ModelLoadPriority priority;
        volatile String texture;
        volatile PriorityModelLoader.Job job;
        volatile CachedModelSource resolved;
        volatile boolean loading;

        Request(String id, Source source, ModelLoadPriority priority, @Nullable String texture,
                @Nullable ModelAssembly residentModel) {
            this.id = id;
            this.source = source;
            this.priority = priority;
            this.texture = texture;
            this.residentModel = residentModel;
        }

        boolean validSource() {
            return !ClientModelBlacklist.isDisabled(id)
                    && session == clientSession.get() && isCurrent(id, source, generation);
        }

        boolean current() { return validSource() && requests.get(id) == this; }
    }

    private final PriorityModelLoader loader;
    private final AtomicLong clientSession;
    private final AtomicInteger generation = new AtomicInteger();
    private final Map<String, Source> sources = new ConcurrentHashMap<>();
    private final Map<String, Request> requests = new ConcurrentHashMap<>();
    private final Map<String, String> failures = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<PendingModel> pending = new ConcurrentLinkedQueue<>();
    private final ClientModelResidency residency;
    private final ScheduledExecutorService catalogExecutor;
    // Accessed only by the catalog worker, which also runs local inventory scans.
    private ScheduledFuture<?> metadataWrite;
    private final Supplier<CompletableFuture<ModelAssembly>> defaultPreparation;
    private final Listener listener;

    ClientModelRequests(AtomicLong clientSession, ClientModelResidency residency, ScheduledExecutorService catalogExecutor,
                        Supplier<CompletableFuture<ModelAssembly>> defaultPreparation, Listener listener) {
        this(new PriorityModelLoader(modelParseParallelism()), clientSession, residency, catalogExecutor,
                defaultPreparation, listener);
    }

    ClientModelRequests(PriorityModelLoader loader, AtomicLong clientSession, ClientModelResidency residency,
                        ScheduledExecutorService catalogExecutor, Supplier<CompletableFuture<ModelAssembly>> defaultPreparation,
                        Listener listener) {
        this.loader = loader;
        this.clientSession = clientSession;
        this.residency = residency;
        this.catalogExecutor = catalogExecutor;
        this.defaultPreparation = defaultPreparation;
        this.listener = listener;
    }

    private static int modelParseParallelism() {
        Runtime runtime = Runtime.getRuntime();
        long available = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
        return Math.max(1, Math.min(Math.min(4, runtime.availableProcessors()), (int) (available / (768L * 1024 * 1024))));
    }

    int generation() { return generation.get(); }
    Source source(String id) { return sources.get(id); }
    Set<String> sourceIds() { return Set.copyOf(sources.keySet()); }
    Set<String> requestedIds() { return Set.copyOf(requests.keySet()); }
    int pendingCount() { return pending.size(); }

    List<String> requestedAt(ModelLoadPriority... priorities) {
        List<ModelLoadPriority> accepted = Arrays.asList(priorities);
        return requests.values().stream().filter(request -> accepted.contains(request.priority))
                .map(request -> request.id).toList();
    }

    void replaceSource(String id, Source source) {
        cancel(id);
        sources.put(id, source);
    }

    void removeSource(String id) {
        cancel(id);
        sources.remove(id);
    }

    boolean failed(String id, Source source) { return source.revision().equals(failures.get(id)); }

    @Nullable ModelLoadPriority priority(String id) {
        Request request = requests.get(id);
        return request == null ? null : request.priority;
    }

    long startedNanos(String id) {
        Request request = requests.get(id);
        return request != null && request.current() && !failed(id, request.source) ? request.started : 0L;
    }

    ModelCatalogEntry.State state(String id) {
        Source source = sources.get(id);
        if (source != null && failed(id, source)) return ModelCatalogEntry.State.FAILED;
        Request request = requests.get(id);
        if (request != null) return request.loading ? ModelCatalogEntry.State.LOADING : ModelCatalogEntry.State.QUEUED;
        return ModelCatalogEntry.State.DISCOVERED;
    }

    Request request(String id, ModelLoadPriority priority, @Nullable String texture, @Nullable ModelAssembly residentModel) {
        if (ClientModelBlacklist.isDisabled(id)) return null;
        Source source = sources.get(id);
        if (source == null || failed(id, source)) return null;
        Request existing = requests.get(id);
        if (existing != null && existing.residentModel != null && existing.residentModel != residentModel) {
            cancel(id);
            existing = null;
        }
        if (existing != null) {
            if (priority.ordinal() > existing.priority.ordinal()) return existing;
            existing.texture = texture;
            if (priority.ordinal() < existing.priority.ordinal()) {
                existing.priority = priority;
                if (existing.job != null) existing.job.promote(priority);
            }
            return existing;
        }
        Request request = new Request(id, source, priority, texture, residentModel);
        requests.put(id, request);
        request.job = loader.submit(priority, () -> load(request));
        return request;
    }

    void cancel(String id) {
        Request request = requests.remove(id);
        if (request == null) return;
        if (request.job != null) request.job.cancel();
        pending.removeIf(model -> {
            if (model.request() != request) return false;
            if (!model.preparesResidentModel()) residency.release(model.assembly());
            return true;
        });
    }

    void reset(@Nullable ModelAssembly persistentDefault) {
        generation.incrementAndGet();
        requests.values().forEach(request -> { if (request.job != null) request.job.cancel(); });
        requests.clear();
        sources.clear();
        failures.clear();
        PendingModel discarded;
        while ((discarded = pending.poll()) != null) {
            if (!discarded.preparesResidentModel() && discarded.assembly() != persistentDefault) residency.release(discarded.assembly());
        }
    }

    boolean isCurrent(String id, @Nullable Source source, int generation) {
        return generation == this.generation.get() && (source == null || sources.get(id) == source);
    }

    boolean isCurrent(PendingModel model) {
        return !ClientModelBlacklist.isDisabled(model.modelId())
                && isCurrent(model.modelId(), model.source(), model.generation())
                && (model.request() == null || model.request().current());
    }

    void enqueue(PendingModel model) { pending.add(model); }

    PendingModel poll(@Nullable String preferredId, @Nullable String switchingId) {
        PendingModel model = pending.stream().min(Comparator.comparingInt(value ->
                value.modelId().equals(preferredId) || value.modelId().equals(switchingId) ? 0
                        : value.request() == null ? 1 : value.request().priority.ordinal())).orElse(null);
        if (model != null) pending.remove(model);
        return model;
    }

    void complete(PendingModel model) {
        if (model.request() != null) requests.remove(model.modelId(), model.request());
    }

    @Nullable String revision(PendingModel model) {
        Source source = model.source() != null ? model.source() : sources.get(model.modelId());
        if (source == null) return null;
        Request request = model.request();
        return request != null && request.resolved != null ? request.resolved.revision() : source.revision();
    }

    private void queueMetadata(Request request, ResolvedSource resolved) {
        if (!resolved.needsCatalogWrite()) return;
        catalogExecutor.execute(() -> {
            if (!request.validSource() || !LocalModelRepository.stageResolved(resolved)) return;
            if (metadataWrite == null) {
                metadataWrite = catalogExecutor.schedule(() -> {
                    metadataWrite = null;
                    flushMetadata();
                }, METADATA_WRITE_DELAY_SECONDS, TimeUnit.SECONDS);
            }
        });
    }

    void flushMetadata() {
        if (metadataWrite != null) {
            metadataWrite.cancel(false);
            metadataWrite = null;
        }
        try {
            LocalModelRepository.publishResolved();
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not persist local model metadata", error);
        }
    }

    private void load(Request request) {
        String id = request.id;
        if (!request.current()) {
            requests.remove(id, request);
            return;
        }
        var trace = LOAD_PROFILER.begin(id, request.residentModel == null ? "client-cpu" : "client-molang", request.source.revision());
        request.loading = true;
        try (var binding = trace.attach()) {
            ModelLoadCheckpoint.check();
            if (request.residentModel != null) {
                request.residentModel.prepareMolang();
                ModelLoadCheckpoint.check();
                if (request.current()) {
                    enqueue(new PendingModel(request.residentModel, id, request.generation, request.source, request));
                    YesSteveModel.LOGGER.info("[YSM Load] {}: remaining Molang prepared after {}ms", id, elapsedMillis(request.started));
                }
                trace.success();
                return;
            }
            long reading = System.nanoTime();
            ParsedModelHandoff handoff = request.source.local() == null ? null : ParsedModelHandoff.forRequest(id);
            if (request.resolved == null && handoff != null) {
                resolveLocal(request, handoff, false);
                YesSteveModel.LOGGER.info("[YSM Load] {}: sourceResolve={}ms", id, elapsedMillis(reading));
            }
            ModelLoadCheckpoint.check();
            if (request.resolved != null) {
                long reuseStarted = System.nanoTime();
                CompletableFuture<Boolean> reused = new CompletableFuture<>();
                Minecraft.getInstance().execute(() -> {
                    if (!request.current()) { reused.complete(true); return; }
                    ModelAssembly retained = request.source.local().forceValidation() ? null
                            : residency.takeRetained(id, request.resolved.revision());
                    if (retained != null) {
                        enqueue(new PendingModel(retained, id, request.generation, request.source, request));
                        YesSteveModel.LOGGER.info("[YSM Load] Reused complete model resources: {}", id);
                    }
                    reused.complete(retained != null);
                });
                boolean wasReused = reused.join();
                long reuseReady = System.nanoTime();
                ModelLoadProfiler.duration("render-thread retained lookup wait", reuseStarted, reuseReady);
                YesSteveModel.LOGGER.info("[YSM Load] {}: retainedLookupWait={}ms", id,
                        TimeUnit.NANOSECONDS.toMillis(reuseReady - reuseStarted));
                if (wasReused) { trace.success(); return; }
            }
            ModelLoadCheckpoint.check();
            long cacheStarted = System.nanoTime();
            RawYsmModel raw = loadRaw(request, handoff);
            long parsedAt = System.nanoTime();
            ModelLoadCheckpoint.check();
            defaultPreparation.get().join();
            long defaultReady = System.nanoTime();
            ModelLoadProfiler.duration("default model wait", parsedAt, defaultReady);
            ModelLoadCheckpoint.check();
            String revision = request.resolved != null ? request.resolved.revision() : request.source.revision();
            var deferred = request.priority == ModelLoadPriority.PREVIEW ? new DeferredExpressions(raw.properties.previewAnimation) : null;
            ClientModelInfo parsed = YSMClientMapper.buildParsedBundle(raw, id, revision, request.texture, deferred);
            long assembling = System.nanoTime();
            ModelAssembly assembly;
            try {
                ModelLoadCheckpoint.check();
                assembly = ModelAssemblyFactory.buildAssembly(parsed, false, request.source.isAuth(), deferred);
            } catch (Exception | Error error) { parsed.discardPreparedImages(); throw error; }
            long assemblyReady = System.nanoTime();
            // Reuse skips reading and building this model. Source validation, queue time
            // and waiting for the shared default still happen independently of retention.
            assembly.setRebuildNanos((parsedAt - cacheStarted) + (assemblyReady - defaultReady));
            YesSteveModel.LOGGER.info("[YSM Load] {}: readAndParse={}ms, defaultWait={}ms, cpuBuild={}ms, assembly={}ms", id,
                    TimeUnit.NANOSECONDS.toMillis(parsedAt - cacheStarted),
                    TimeUnit.NANOSECONDS.toMillis(defaultReady - parsedAt),
                    TimeUnit.NANOSECONDS.toMillis(assembling - defaultReady), elapsedMillis(assembling));
            assembly.setEstimatedRetainedBytes(ClientModelResidency.estimateRetainedBytes(assembly, parsed));
            if (!request.current()) { parsed.discardPreparedImages(); return; }
            ClientModelResidency.prepareBaseTexture(assembly, request.texture);
            enqueue(new PendingModel(assembly, id, request.generation, request.source, request));
            YesSteveModel.LOGGER.info("[YSM Load] {}: queue={}ms, resolve/read/build={}ms", id,
                    TimeUnit.NANOSECONDS.toMillis(reading - request.started), elapsedMillis(reading));
            trace.success();
        } catch (CancellationException yield) {
            request.loading = false;
            throw yield;
        }
        catch (Exception error) {
            trace.fail(error);
            reportFailure(request);
            YesSteveModel.LOGGER.error("[YSM] Failed to load model {}", id, error);
        } catch (Error error) {
            trace.fail(error);
            reportFailure(request);
            throw error;
        } finally {
            trace.close();
        }
    }

    private void resolveLocal(Request request, ParsedModelHandoff handoff, boolean rebuild) throws Exception {
        var resolved = LocalModelRepository.resolveSource(request.source.local(), handoff, rebuild);
        request.resolved = resolved.cached();
        queueMetadata(request, resolved);
        Minecraft.getInstance().execute(() -> {
            if (request.current() && request.resolved == resolved.cached()) {
                listener.resolved(request.id, request.source, resolved.cached());
            }
        });
    }

    private RawYsmModel loadRaw(Request request, @Nullable ParsedModelHandoff handoff) throws Exception {
        if (handoff == null) {
            var cache = request.source.cache();
            RawYsmModel selected = request.source.alwaysLazy() ? null : LocalModelRepository.takeParsedModel(request.id, cache);
            return selected != null ? selected : readCache(cache);
        }
        try {
            return consumeLocal(request, handoff);
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (Exception damaged) {
            ModelLoadCheckpoint.check();
            if (!request.current() || Thread.currentThread().isInterrupted()) throw new CancellationException();
            YesSteveModel.LOGGER.debug("[YSM] Rebuilding damaged cache: {}", request.id, damaged);
            handoff.request(request.id);
            resolveLocal(request, handoff, true);
            return consumeLocal(request, handoff);
        }
    }

    private static RawYsmModel consumeLocal(Request request, ParsedModelHandoff handoff) throws Exception {
        var cache = request.resolved.source();
        RawYsmModel parsed = handoff.take(request.id, cache);
        return parsed != null ? parsed : readCache(cache);
    }

    private static RawYsmModel readCache(ModelCacheStore.Reference cache) throws Exception {
        try (CachePayload payload = LocalModelRepository.CACHE_STORE.read(cache)) {
            ModelLoadCheckpoint.check();
            return CachedModelReader.read(payload);
        }
    }

    private void reportFailure(Request request) {
        if (Thread.currentThread().isInterrupted() || !request.current()) return;
        String id = request.id;
        if (request.source.revision().equals(failures.put(id, request.source.revision()))) return;
        if (request.residentModel == null && request.source.alwaysLazy()) RemoteModelSync.invalidateModel(request.session, id);
        Minecraft.getInstance().execute(() -> {
            if (!request.current()) return;
            requests.remove(id, request);
            listener.failed(id, request.source);
        });
    }

    private static long elapsedMillis(long started) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started); }
}
