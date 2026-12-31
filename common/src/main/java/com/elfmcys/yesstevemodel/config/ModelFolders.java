package com.elfmcys.yesstevemodel.config;

import com.elfmcys.yesstevemodel.YesSteveModel;
import dev.architectury.platform.Platform;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** Host-local model roots, shared by client discovery and server catalog loading. */
public final class ModelFolders {
    private static final Path GAME = Platform.getGameFolder().toAbsolutePath().normalize();
    private static final Path MINECRAFT = minecraftRoot(GAME);
    private static final Path LEGACY = Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID);
    public static final Path CONFIG = Platform.getConfigFolder().resolve("ysm");
    public static final Path INSTANCE = GAME.resolve("ysm/model");
    public static final Path CACHE = GAME.resolve("ysm/cache");
    public static final Path GLOBAL = MINECRAFT.resolve("ysm/model");
    public static final Path DATA = sharedStorage("ysm/data");
    public static final Path REMOTE_CACHE = sharedStorage("ysm/cache/remote/v1");
    private static final Path UPSTREAM = upstreamDataRoot().resolve("model").normalize();
    private static volatile CompletableFuture<Void> globalCopy = CompletableFuture.completedFuture(null);

    private ModelFolders() {}

    static Path minecraftRoot(Path game) {
        for (Path path = game; path != null; path = path.getParent()) {
            if (path.endsWith(".minecraft")) return path;
        }
        // Launchers can also use a renamed Minecraft root with the same versions/<id> layout.
        Path parent = game.getParent();
        if (parent != null && parent.endsWith("versions") && parent.getParent() != null) return parent.getParent();
        return game;
    }

    private static Path sharedStorage(String relative) {
        Path shared = MINECRAFT.resolve(relative);
        if (GAME.equals(MINECRAFT)) return shared;
        try {
            if (Files.isWritable(Files.createDirectories(shared))) return shared;
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Shared storage unavailable at {}, using instance storage", shared, error);
        }
        return GAME.resolve(relative);
    }

    public static void migrateLegacy() {
        ModelStorageMigration.migrate(LEGACY, CONFIG, INSTANCE, CACHE, DATA);
        try {
            Files.createDirectories(GLOBAL);
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Cannot create global model folder {}", GLOBAL, error);
        }
    }

    /** Copies models placed in this version's folder into the shared Minecraft model folder. */
    public static synchronized void copyInstanceModelsToGlobal() {
        if (GeneralConfig.DISABLE_MODEL_GLOBAL_COPY == null || GeneralConfig.DISABLE_MODEL_GLOBAL_COPY.get()
                || GAME.equals(MINECRAFT) || !globalCopy.isDone()) return;
        globalCopy = CompletableFuture.runAsync(ModelFolders::copyInstanceTree).exceptionally(error -> {
            YesSteveModel.LOGGER.warn("[YSM] Cannot copy instance models to global folder {}", GLOBAL, error);
            return null;
        });
    }

    private static void copyInstanceTree() {
        if (!Files.isDirectory(INSTANCE, NOFOLLOW_LINKS)) return;
        try {
            Files.createDirectories(GLOBAL);
            try (var children = Files.newDirectoryStream(INSTANCE)) {
                for (Path child : children) {
                    try {
                        copyTree(child, GLOBAL.resolve(child.getFileName()));
                    } catch (IOException error) {
                        YesSteveModel.LOGGER.warn("[YSM] Cannot copy instance model {} to global folder", child, error);
                    }
                }
            }
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Cannot copy instance models to global folder {}", GLOBAL, error);
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        var attributes = Files.readAttributes(source, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (attributes.isSymbolicLink()) return;
        if (attributes.isDirectory()) {
            Files.createDirectories(target);
            try (var children = Files.newDirectoryStream(source)) {
                for (Path child : children) copyTree(child, target.resolve(child.getFileName()));
            }
            return;
        }
        if (attributes.isRegularFile()) {
            if (Files.isRegularFile(target, NOFOLLOW_LINKS) && attributes.size() == Files.size(target)
                    && Files.mismatch(source, target) == -1) return;
            Path temporary = Files.createTempFile(target.getParent(), ".ysm-copy-", ".part");
            try {
                Files.copy(source, temporary, REPLACE_EXISTING);
                var copied = Files.readAttributes(source, BasicFileAttributes.class, NOFOLLOW_LINKS);
                if (copied.size() != attributes.size() || !copied.lastModifiedTime().equals(attributes.lastModifiedTime())) {
                    throw new IOException("Instance model changed during copy: " + source);
                }
                try {
                    Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, target, REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    /** First match wins. A nested root would expose the same files under two different model IDs. */
    public static List<Path> roots() {
        // Both local discovery and the integrated server must see a completed copy.
        globalCopy.join();
        List<Path> roots = new ArrayList<>();
        add(roots, INSTANCE, roots.size());
        add(roots, LEGACY.resolve("custom"), roots.size());
        // Reserve the global tree before checking additional folders, then insert them ahead of it.
        int next = roots.size();
        add(roots, GLOBAL, next);
        add(roots, UPSTREAM, roots.size());
        Path auth = CONFIG.resolve("auth").toAbsolutePath().normalize();
        for (String folder : ServerConfig.additionalModelFolders()) {
            try {
                Path path = GAME.resolve(folder.strip()).normalize();
                if (path.startsWith(auth) || auth.startsWith(path)) continue;
                if (add(roots, path, next)) next++;
            } catch (InvalidPathException invalid) {
                YesSteveModel.LOGGER.warn("[YSM] Invalid model folder: {}", folder);
            }
        }
        return List.copyOf(roots);
    }

    private static boolean add(List<Path> roots, Path folder, int index) {
        if (!Files.isDirectory(folder)) return false;
        try {
            Path root = folder.toRealPath();
            if (roots.stream().anyMatch(path -> path.startsWith(root) || root.startsWith(path))) return false;
            roots.add(index, root);
            return true;
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Cannot access model folder {}", folder, error);
            return false;
        }
    }

    private static Path upstreamDataRoot() {
        Path override = absoluteEnv("YSM_HOME");
        if (override != null) return override;
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            Path local = absoluteEnv("LOCALAPPDATA");
            return (local == null ? home.resolve("AppData/Local") : local).resolve("ysm");
        }
        if (os.contains("mac") || os.contains("darwin")) return home.resolve("Library/Application Support/ysm");
        if (YesSteveModel.isOnAndroid() || System.getenv("ANDROID_ROOT") != null) {
            Path androidHome = absoluteEnv("HOME");
            if (androidHome != null) return androidHome.resolve("ysm");
            Path shared = GAME.resolve("../..").normalize();
            if (shared.endsWith(".minecraft")) return shared.resolve("ysm");
            return home.resolve("ysm");
        }
        Path data = absoluteEnv("XDG_DATA_HOME");
        return (data == null ? home.resolve(".local/share") : data).resolve("ysm");
    }

    private static Path absoluteEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) return null;
        try {
            Path path = Path.of(value);
            if (path.isAbsolute()) return path;
        } catch (InvalidPathException ignored) {
            // Fall through to the platform default.
        }
        YesSteveModel.LOGGER.warn("[YSM] Ignoring invalid absolute path in {}", name);
        return null;
    }
}
