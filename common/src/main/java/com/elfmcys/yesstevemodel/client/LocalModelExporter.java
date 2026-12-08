package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.cache.CachedModelReader;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Exports caches created from local files; it never reads or requests a server cache. */
final class LocalModelExporter {
    private static final AtomicBoolean exporting = new AtomicBoolean();

    private LocalModelExporter() {}

    static void dump(@Nullable String extra, @Nullable Consumer<ExportResult> completion) {
        long session = ClientModelManager.currentSession();
        if (!exporting.compareAndSet(false, true)) {
            complete(session, completion, new ExportResult(false, Component.literal("本地缓存正在导出，请稍后再试。"), "", "", 0));
            return;
        }
        ClientModelManager.executeCatalogTask(() -> {
            try {
                Map<String, ModelCacheStore.Reference> catalog = LocalModelRepository.getExportSources();
                if (catalog.isEmpty()) {
                    complete(session, completion, new ExportResult(false, Component.literal("本地模型尚未加载，请先运行 /ysm reload。"), "", "", 0));
                    return;
                }
                Files.createDirectories(LocalModelRepository.EXPORT);
                Path output = Files.createTempDirectory(LocalModelRepository.EXPORT, "cache-dump-").toAbsolutePath().normalize();
                int written = 0;
                int failed = 0;
                for (var entry : catalog.entrySet()) {
                    String id = entry.getKey();
                    try (var payload = LocalModelRepository.CACHE_STORE.read(entry.getValue())) {
                        String cacheName = ModelCacheStore.digest(id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        byte[] file = encodeFile(payload, extra);
                        String name = id.replaceAll("[\\\\/:*?\"<>|]", "_") + "_" + cacheName.substring(0, 8) + ".ysm";
                        Path target = output.resolve(name).normalize();
                        if (!target.startsWith(output)) throw new IllegalArgumentException("Invalid model file name");
                        Files.write(target, file, StandardOpenOption.CREATE_NEW);
                        written++;
                    } catch (Exception e) {
                        failed++;
                        YesSteveModel.LOGGER.error("[YSM] Failed to export local cached model {}", id, e);
                    }
                }
                String message = "已导出 " + written + " 个本地模型" + (failed == 0 ? "" : "，" + failed + " 个失败（请查看日志）");
                complete(session, completion, new ExportResult(written > 0, Component.literal(message), output.toString(), "", 0));
            } catch (Exception e) {
                YesSteveModel.LOGGER.error("[YSM] Failed to export local cached models", e);
                complete(session, completion, new ExportResult(false, Component.literal("本地缓存导出失败：" + e.getMessage()), "", "", 0));
            } finally {
                exporting.set(false);
            }
        });
    }

    static byte[] encodeFile(YsmCrypt.CachePayload payload, @Nullable String extra) throws Exception {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return YSMBinarySerializer.encodeV3(CachedModelReader.read(payload), random, Instant.now().getEpochSecond(), extra);
    }

    private static void complete(long session, @Nullable Consumer<ExportResult> completion, ExportResult result) {
        if (completion != null) Minecraft.getInstance().execute(() -> {
            if (session == ClientModelManager.currentSession()) completion.accept(result);
        });
    }
}
