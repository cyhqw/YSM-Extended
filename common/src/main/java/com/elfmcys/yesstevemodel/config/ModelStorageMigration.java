package com.elfmcys.yesstevemodel.config;

import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.TreeSet;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Runs before the repositories open their catalogs. Only known Extended paths are migrated. */
final class ModelStorageMigration {
    private ModelStorageMigration() {}

    static void migrate(Path legacy, Path config, Path models, Path cache, Path data) {
        migrateFolderConfig(config.resolveSibling(YesSteveModel.MOD_ID + "-folders.toml"),
                config.resolveSibling(ServerConfig.FILE_NAME));
        if (!Files.isDirectory(legacy, NOFOLLOW_LINKS)) return;
        move(legacy.resolve("custom"), models, true);
        move(legacy.resolve("cache"), cache, false);
        move(legacy.resolve("disabled_previews"), cache.resolve("disabled_previews"), false);
        move(legacy.resolve("auth"), config.resolve("auth"), true);
        for (String name : List.of("export", "built", "blacklist.txt", "physics-recordings")) {
            move(legacy.resolve(name), config.resolve(name), false);
        }
        for (String name : List.of("client_profiles", "client_selection.json")) {
            move(legacy.resolve(name), data.resolve(name), false);
        }
        Path favorites = legacy.resolve("client_favorites.json");
        Path shared = data.resolve("client_favorites.json");
        if (Files.isRegularFile(favorites, NOFOLLOW_LINKS) && Files.isRegularFile(shared, NOFOLLOW_LINKS)) {
            mergeFavorites(favorites, shared);
        } else {
            move(favorites, shared, false);
        }
        removeEmptyDirectory(legacy);
    }

    private static void migrateFolderConfig(Path source, Path target) {
        if (!Files.isRegularFile(source, NOFOLLOW_LINKS)) return;
        try {
            var old = new TomlParser().parse(source, FileNotFoundAction.THROW_ERROR);
            if (old.size() != 1 || !(old.get(ServerConfig.FOLDERS_KEY) instanceof List<?> folders)
                    || !folders.stream().allMatch(ServerConfig::validFolder)) return;
            if (!folders.isEmpty()) {
                var server = new TomlParser().parse(target, FileNotFoundAction.READ_NOTHING);
                Object value = server.getOrElse(ServerConfig.FOLDERS_KEY, List.of());
                if (!(value instanceof List<?> existing) || !existing.stream().allMatch(ServerConfig::validFolder)) return;
                var merged = new LinkedHashSet<Object>(existing);
                if (merged.addAll(folders)) {
                    server.set(ServerConfig.FOLDERS_KEY, List.copyOf(merged));
                    new TomlWriter().write(server, target, WritingMode.REPLACE_ATOMIC);
                }
            }
            Files.delete(source);
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not migrate {} to {}", source, target, error);
        }
    }

    private static void move(Path source, Path target, boolean models) {
        if (Files.notExists(source, NOFOLLOW_LINKS) || Files.isSymbolicLink(source)) return;
        try {
            if (Files.notExists(target, NOFOLLOW_LINKS)) {
                Files.createDirectories(target.getParent());
                Files.move(source, target);
                return;
            }
            if (Files.isSameFile(source, target)) return;
            // Renaming would create a new model ID. Keep both sources intact and let root priority decide.
            if (models && (isModel(source) || isModel(target))) return;
            if (!Files.isDirectory(source, NOFOLLOW_LINKS) || !Files.isDirectory(target, NOFOLLOW_LINKS)) {
                YesSteveModel.LOGGER.warn("[YSM] Keeping {} because {} already exists", source, target);
                return;
            }
            Path oldRoot = source.toRealPath();
            Path newRoot = target.toRealPath();
            if (newRoot.startsWith(oldRoot) || oldRoot.startsWith(newRoot)) return;
            try (var children = Files.newDirectoryStream(source)) {
                for (Path child : children) move(child, target.resolve(child.getFileName()), models);
            }
            removeEmptyDirectory(source);
        } catch (IOException | DirectoryIteratorException error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not migrate {} to {}", source, target, error);
        }
    }

    private static boolean isModel(Path path) {
        return Files.isRegularFile(path, NOFOLLOW_LINKS) || Files.isRegularFile(path.resolve("ysm.json"))
                || Files.isRegularFile(path.resolve("main.json")) && Files.isRegularFile(path.resolve("arm.json"));
    }

    private static void mergeFavorites(Path source, Path target) {
        try {
            if (Files.isSameFile(source, target)) return;
            var ids = new TreeSet<String>();
            for (Path file : List.of(source, target)) {
                for (var id : JsonParser.parseString(Files.readString(file)).getAsJsonArray()) ids.add(id.getAsString());
            }
            var merged = new JsonArray();
            ids.forEach(merged::add);
            ModelCacheStore.writeAtomic(target, merged.toString().getBytes(StandardCharsets.UTF_8));
            String name = source.getFileName() + ".migrated";
            Path backup = source.resolveSibling(name);
            for (int i = 2; Files.exists(backup, NOFOLLOW_LINKS); i++) {
                backup = source.resolveSibling(name + "." + i);
            }
            Files.move(source, backup);
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not merge favorites {}", source, error);
        }
    }

    private static void removeEmptyDirectory(Path directory) {
        try {
            Files.deleteIfExists(directory);
        } catch (DirectoryNotEmptyException ignored) {
            // Unknown files and conflicts stay in the original directory.
        } catch (IOException error) {
            YesSteveModel.LOGGER.debug("[YSM] Could not remove empty directory {}", directory, error);
        }
    }
}
