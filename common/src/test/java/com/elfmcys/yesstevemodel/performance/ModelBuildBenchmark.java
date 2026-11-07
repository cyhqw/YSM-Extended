package com.elfmcys.yesstevemodel.performance;

import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.client.ClientModelInfo;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.compat.bettercombat.BetterCombatCompat;
import com.elfmcys.yesstevemodel.compat.carryon.CarryOnCompat;
import com.elfmcys.yesstevemodel.compat.create.CreateCompat;
import com.elfmcys.yesstevemodel.compat.curios.CuriosCompat;
import com.elfmcys.yesstevemodel.compat.gun.tacz.TacCompat;
import com.elfmcys.yesstevemodel.compat.immersivemelodies.ImmersiveMelodiesCompat;
import com.elfmcys.yesstevemodel.compat.ironsspellbooks.SpellbooksCompat;
import com.elfmcys.yesstevemodel.compat.parcool.ParcoolCompat;
import com.elfmcys.yesstevemodel.compat.sbackpack.SBackpackCompat;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat;
import com.elfmcys.yesstevemodel.compat.swem.SWEMCompat;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.model.cache.CachedModelReader;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import dev.architectury.platform.Platform;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.mockito.Mockito.mockStatic;

/** Opt-in CPU benchmark only; this does not start a client, assemble render state, or upload GPU textures. */
public final class ModelBuildBenchmark {
    private ModelBuildBenchmark() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2 || args.length == 2 && !List.of("--inspect", "--library", "--verify-textures").contains(args[1])) {
            throw new IllegalArgumentException("Expected the path to one existing .ymc object, optionally followed by --inspect");
        }
        Path source = Path.of(args[0]).toAbsolutePath().normalize();
        if (!Files.isRegularFile(source)) throw new IllegalArgumentException("Missing cache object: " + source);
        if (args.length == 2 && "--inspect".equals(args[1])) {
            System.out.println("[YSM Inspect] Source-only inspection; no image decode or model build: " + source);
            var store = new ModelCacheStore(source.getParent());
            try (var payload = store.read(new ModelCacheStore.Reference(source, null, null))) {
                inspectTextures(CachedModelReader.read(payload));
            }
            return;
        }
        Path temporaryRoot = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        Path scratch = Files.createTempDirectory(temporaryRoot, "ysm-model-build-");
        List<MockedStatic<?>> optionalMods = new ArrayList<>();
        try (var platform = mockStatic(Platform.class)) {
            platform.when(Platform::getConfigFolder).thenReturn(scratch.resolve("config"));
            platform.when(Platform::getGameFolder).thenReturn(scratch);
            var mod = org.mockito.Mockito.mock(dev.architectury.platform.Mod.class);
            platform.when(() -> Platform.getMod("yes_steve_model")).thenReturn(mod);
            org.mockito.Mockito.when(mod.findResource("assets", "yes_steve_model", "builtin"))
                    .thenReturn(java.util.Optional.of(Files.createDirectories(scratch.resolve("builtin"))));
            // Common test classes have no Architectury transformer. Only absent optional-mod facades are stubbed.
            for (Class<?> type : List.of(PlatformAPI.class, CuriosCompat.class, TouhouLittleMaidCompat.class,
                    CarryOnCompat.class, TacCompat.class, com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareCompat.class, SWEMCompat.class, ParcoolCompat.class,
                    SlashBladeCompat.class, SBackpackCompat.class, CreateCompat.class, BetterCombatCompat.class,
                    ImmersiveMelodiesCompat.class, SpellbooksCompat.class)) {
                optionalMods.add(mockStatic(type));
            }
            MinecraftTestBootstrap.initialize();
            GeckoLibCache.releaseParser(GeckoLibCache.getMolangParser());

            if (args.length == 2 && "--library".equals(args[1])) {
                benchmarkLibrary(source);
                return;
            }
            ModelCacheStore store = new ModelCacheStore(scratch.resolve("read-only-source"));
            var reference = new ModelCacheStore.Reference(source, null, null);
            if (args.length == 2 && "--verify-textures".equals(args[1])) {
                try (var payload = store.read(reference)) {
                    com.elfmcys.yesstevemodel.client.texture.TextureDecodeComparison.verify(CachedModelReader.read(payload));
                }
                return;
            }
            String revision = "benchmark:" + source.getFileName();
            System.out.println("[YSM Benchmark] CPU mapper + selected base-image preparation; no GPU upload or runtime assembly. Optional mods absent.");
            System.out.println("[YSM Benchmark] Source (read only): " + source);
            System.out.println("[YSM Benchmark] Temporary derived cache: " + scratch);
            Shape expected = null;
            for (String phase : List.of("cold-derived", "warm-derived-1", "warm-derived-2")) {
                long started = System.nanoTime();
                try (var payload = store.read(reference)) {
                    long unpacked = System.nanoTime();
                    var raw = CachedModelReader.read(payload);
                    long parsed = System.nanoTime();
                    if (expected == null) inspectTextures(raw);
                    long buildStarted = System.nanoTime();
                    ClientModelInfo bundle = YSMClientMapper.buildParsedBundle(raw, "benchmark/" + phase, revision);
                    long built = System.nanoTime();
                    try (AutoCloseable basePixels = prepareBaseTexture(bundle)) {
                        long baseReady = System.nanoTime();
                        Shape shape = shape(bundle);
                        if (expected != null && !expected.equals(shape)) {
                            throw new IllegalStateException("Cold/warm geometry counts differ: " + expected + " / " + shape);
                        }
                        expected = shape;
                        System.out.printf(Locale.ROOT,
                                "[YSM Benchmark] %s unpack=%.3fms deserialize=%.3fms mapper=%.3fms total=%.3fms basePrepare=%.3fms totalThroughBase=%.3fms %s%n",
                                phase, millis(unpacked - started), millis(parsed - unpacked), millis(built - buildStarted),
                                millis(parsed - started + built - buildStarted), millis(baseReady - built),
                                millis(parsed - started + baseReady - buildStarted), shape);
                    } finally {
                        discardImages(bundle);
                    }
                }
            }
        } finally {
            var cache = Class.forName("com.elfmcys.yesstevemodel.client.texture.TexturePixelCache");
            var awaitWrites = cache.getDeclaredMethod("awaitWrites");
            awaitWrites.setAccessible(true);
            awaitWrites.invoke(null);
            for (var mock : optionalMods.reversed()) mock.close();
            removeScratch(scratch, temporaryRoot);
        }
    }

    private static void benchmarkLibrary(Path source) throws Exception {
        var root = com.elfmcys.yesstevemodel.model.LocalModelRepository.CUSTOM;
        Files.createDirectories(root);
        Files.copy(source, root.resolve("selected.ysm"));
        int unused = Integer.getInteger("ysm.benchmark.unused", 0);
        for (int i = 0; i < unused; i++) Files.copy(source, root.resolve("unused-" + i + ".ysm"));
        System.out.println("[YSM Library] CPU only; unused=" + unused + "; full assembly, no GPU/first-draw measurement");
        Shape expected = null;
        for (String phase : List.of("cold", "warm")) {
            long started = System.nanoTime();
            var catalog = com.elfmcys.yesstevemodel.model.LocalModelRepository.discoverModels(false, "selected.ysm", entry -> {});
            long discovered = System.nanoTime();
            var descriptor = (com.elfmcys.yesstevemodel.model.LocalModelRepository.DiscoveredSource) catalog.get("selected.ysm").source();
            com.elfmcys.yesstevemodel.model.LocalModelRepository.requestParsedModel("selected.ysm");
            var resolved = com.elfmcys.yesstevemodel.model.LocalModelRepository.resolveSource(descriptor);
            com.elfmcys.yesstevemodel.model.LocalModelRepository.publishResolved(resolved);
            long parsedSource = System.nanoTime();
            var handoff = com.elfmcys.yesstevemodel.model.LocalModelRepository.takeParsedModel("selected.ysm", resolved.cached().source());
            try (var payload = handoff == null ? com.elfmcys.yesstevemodel.model.LocalModelRepository.CACHE_STORE.read(resolved.cached().source()) : null) {
                var raw = handoff != null ? handoff : CachedModelReader.read(payload);
                long read = System.nanoTime();
                var bundle = YSMClientMapper.buildParsedBundle(raw, "selected.ysm", resolved.cached().revision());
                long mapped = System.nanoTime();
                var assembly = com.elfmcys.yesstevemodel.client.model.ModelAssemblyFactory.buildAssembly(bundle, true, false);
                long built = System.nanoTime();
                try (var pixels = prepareBaseTexture(bundle)) {
                    Shape shape = shape(bundle);
                    if (expected != null && !expected.equals(shape)) throw new IllegalStateException("Library geometry changed");
                    expected = shape;
                    System.out.printf(Locale.ROOT, "[YSM Library] unused=%d %s discover=%.3fms resolve=%.3fms read=%.3fms mapper=%.3fms assembly=%.3fms base=%.3fms projectiles=%d vehicles=%d %s%n",
                            unused, phase, millis(discovered-started), millis(parsedSource-discovered), millis(read-parsedSource),
                            millis(mapped-read), millis(built-mapped), millis(System.nanoTime()-built),
                            assembly.getProjectileModels().size(), assembly.getVehicleModels().size(), shape);
                } finally { bundle.discardPreparedImages(); }
            }
        }
    }

    private static double millis(long nanos) { return nanos / 1_000_000.0; }

    private static AutoCloseable prepareBaseTexture(ClientModelInfo bundle) throws Exception {
        var textures = bundle.getMainModelData().getTextureMap();
        String selected = bundle.getInfo().getModelProperties().getDefaultTexture();
        OuterFileTexture texture = textures.containsKey(selected) ? textures.get(selected) : textures.getValueAt(0);
        var field = OuterFileTexture.class.getDeclaredField("preparation");
        field.setAccessible(true);
        Object state = field.get(texture);
        var method = state.getClass().getDeclaredMethod("takeOrRead");
        method.setAccessible(true);
        // Consume the same owned CPU pixels as uploadImage, without constructing a GPU device.
        return (AutoCloseable) method.invoke(state);
    }

    private static void inspectTextures(RawYsmModel raw) {
        List<TextureInfo> textures = new ArrayList<>();
        collectTextures(textures, "main", raw.mainEntity.textures);
        for (int i = 0; i < raw.projectiles.size(); i++) {
            collectTextures(textures, "projectile[" + i + "]", raw.projectiles.get(i).textures);
        }
        for (int i = 0; i < raw.vehicles.size(); i++) {
            collectTextures(textures, "vehicle[" + i + "]", raw.vehicles.get(i).textures);
        }
        Map<String, List<TextureInfo>> groups = new LinkedHashMap<>();
        for (var texture : textures) {
            groups.computeIfAbsent(texture.sha256(), ignored -> new ArrayList<>()).add(texture);
            System.out.printf(Locale.ROOT,
                    "[YSM Inspect] %s %dx%d format=%s(%d) encoded=%d bytes declaredRGBA=%.3fMiB sha256=%s%n",
                    texture.name(), texture.width(), texture.height(), imageFormat(texture.format()), texture.format(),
                    texture.bytes(), texture.width() * (double) texture.height() * 4 / (1024 * 1024), texture.sha256());
        }
        long encoded = textures.stream().mapToLong(TextureInfo::bytes).sum();
        long unique = groups.values().stream().mapToLong(group -> group.getFirst().bytes()).sum();
        System.out.printf(Locale.ROOT,
                "[YSM Inspect] textures=%d uniqueContent=%d encodedTotal=%d bytes uniqueEncoded=%d bytes%n",
                textures.size(), groups.size(), encoded, unique);
        for (var group : groups.entrySet()) {
            if (group.getValue().size() > 1) {
                System.out.println("[YSM Inspect] duplicate sha256=" + group.getKey() + " locations="
                        + group.getValue().stream().map(TextureInfo::name).toList());
            }
        }
    }

    private static void collectTextures(List<TextureInfo> target, String model, Map<String, RawYsmModel.RawTexture> textures) {
        textures.forEach((name, texture) -> {
            addTexture(target, model + '/' + name, texture.width, texture.height, texture.imageFormat, texture.data);
            for (int i = 0; i < texture.subTextures.size(); i++) {
                var suffix = texture.subTextures.get(i);
                addTexture(target, model + '/' + name + "/pbr[" + i + ":" + suffix.specularType + "]",
                        suffix.width, suffix.height, suffix.imageFormat, suffix.data);
            }
        });
    }

    private static void addTexture(List<TextureInfo> target, String name, int width, int height, int format, byte[] data) {
        if (data != null) target.add(new TextureInfo(name, width, height, format, data.length, ModelCacheStore.digest(data)));
    }

    private static String imageFormat(int format) {
        return switch (format) {
            case -1 -> "RGBA";
            case 1 -> "BMP";
            case 2 -> "PNG";
            case 3 -> "JPEG";
            case 4 -> "WebP";
            case 5 -> "AVIF";
            default -> "auto";
        };
    }

    private static Shape shape(ClientModelInfo bundle) {
        var main = bundle.getMainModelData().getModels().getFirst();
        long cubes = 0, faces = 0;
        for (var bone : main.bakedBones) for (var cube : bone.cubes) {
            cubes++;
            faces += cube.quads.size();
        }
        return new Shape(main.bones.size(), cubes, faces);
    }

    private static void discardImages(ClientModelInfo bundle) {
        bundle.getMainModelData().getTextureMap().values().forEach(OuterFileTexture::discardPreparedImage);
        bundle.getAvatarTextures().values().forEach(OuterFileTexture::discardPreparedImage);
        bundle.getGuiTextures().values().forEach(OuterFileTexture::discardPreparedImage);
        for (var model : bundle.getExtraItemModels()) {
            if (model.getTexture() != null) model.getTexture().discardPreparedImage();
        }
        for (var model : bundle.getVehicleModelFiles()) {
            if (model.getTexture() != null) model.getTexture().discardPreparedImage();
        }
    }

    private static void removeScratch(Path scratch, Path temporaryRoot) throws Exception {
        Path resolved = scratch.toRealPath();
        if (!temporaryRoot.equals(resolved.getParent()) || !resolved.getFileName().toString().startsWith("ysm-model-build-")) {
            throw new IllegalStateException("Refusing to remove a non-benchmark directory: " + resolved);
        }
        try (var paths = Files.walk(resolved)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }

    private record Shape(int bones, long cubes, long faces) {}
    private record TextureInfo(String name, int width, int height, int format, int bytes, String sha256) {}
}
