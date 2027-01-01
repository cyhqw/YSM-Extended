package com.elfmcys.yesstevemodel.model.cache;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.zip.ZipException;

import static com.elfmcys.yesstevemodel.model.cache.ModelSourceScanner.*;

/** Locates models without parsing them; archive paths are borrowed only during a visitor call. */
public final class ModelSourceTraversal {
    private final Set<String> models = ConcurrentHashMap.newKeySet();
    private final Set<String> packs = ConcurrentHashMap.newKeySet();

    public record ModelSource(String id, Path path, Path sourceFile, @Nullable String archiveEntry,
                              boolean binary) {}

    public interface Visitor {
        void model(ModelSource model);
        void pack(Path directory, String folderPath);
        void failed(Path source, Exception error);
    }

    public static boolean walk(Path root, SourceScan scan, Predicate<Path> allowed, Visitor visitor) {
        return walk(root, scan, allowed, visitor, false);
    }

    public static boolean walkParallel(Path root, SourceScan scan, Predicate<Path> allowed, Visitor visitor) {
        return walk(root, scan, allowed, visitor, true);
    }

    /** Use one traversal per catalog, visiting roots from highest to lowest priority. */
    public boolean walkFirst(Path root, SourceScan scan, Predicate<Path> allowed, Visitor visitor) {
        return walkParallel(root, scan, allowed, new Visitor() {
            @Override
            public void model(ModelSource source) {
                if (models.add(source.id())) visitor.model(source);
            }

            @Override
            public void pack(Path directory, String folderPath) {
                if (packs.add(folderPath)) visitor.pack(directory, folderPath);
            }

            @Override
            public void failed(Path source, Exception error) {
                visitor.failed(source, error);
            }
        });
    }

    public boolean walkCustom(List<Path> roots, SourceScan scan, Visitor visitor) {
        boolean complete = true;
        for (Path root : roots) complete &= walkFirst(root, scan, path -> true, visitor);
        return complete;
    }

    private static boolean walk(Path root, SourceScan scan, Predicate<Path> allowed, Visitor visitor,
                                boolean parallel) {
        Path base = root.toAbsolutePath().normalize();
        boolean complete = true;
        try {
            SourceTree tree = inventory(base, scan);
            List<Path> folders = tree.modelFolders();
            visitDirectory(base, "", tree, folders, null, allowed, visitor, parallel);
            // Different archives can contain the same ID. Match discovery's sorted archive order.
            for (Path zip : tree.zipFiles(folders)) {
                if (allowed.test(zip)) complete &= visitArchive(base, zip, scan, visitor, parallel);
            }
        } catch (IOException error) {
            visitor.failed(base, error);
            return false;
        }
        return complete && scan.complete();
    }

    /** Use the same entry names during discovery and subsequent on-demand reads. */
    public static FileSystem openArchive(Path zip) throws IOException {
        try {
            return FileSystems.newFileSystem(zip, Map.of());
        } catch (ZipException invalidName) {
            // Older Windows archivers wrote Chinese entry names without the UTF-8 flag.
            if (!"invalid CEN header (bad entry name)".equals(invalidName.getMessage())) throw invalidName;
            try {
                return FileSystems.newFileSystem(zip, Map.of("encoding", "GB18030"));
            } catch (IOException | IllegalArgumentException fallback) {
                invalidName.addSuppressed(fallback);
                throw invalidName;
            }
        }
    }

    private static boolean visitArchive(Path base, Path zip, SourceScan scan, Visitor visitor, boolean parallel) {
        String prefix = relative(base, zip.getParent());
        if (!prefix.isEmpty()) prefix += '/';
        try (FileSystem filesystem = openArchive(zip)) {
            Path root = filesystem.getPath("/");
            try {
                SourceTree tree = inventory(root, scan);
                if (tree.isModelFolder(root)) {
                    String name = zip.getFileName().toString();
                    visitor.model(new ModelSource(prefix + name.substring(0, name.length() - 4),
                            root, zip, "/", false));
                } else {
                    visitDirectory(root, prefix, tree, tree.modelFolders(), zip, path -> true, visitor, parallel);
                }
                if (!tree.complete()) throw new IOException("Incomplete archive inventory: " + zip);
                return true;
            } finally {
                scan.releaseArchive(root);
            }
        } catch (Exception error) {
            visitor.failed(zip, error);
            return false;
        }
    }

    private static void visitDirectory(Path root, String prefix, SourceTree tree, List<Path> folders,
                                       @Nullable Path archive, Predicate<Path> allowed, Visitor visitor,
                                       boolean parallel) {
        for (Path directory : tree.packDirectories()) {
            String relative = relative(root, directory);
            visitor.pack(directory, prefix + relative + (relative.endsWith("/") ? "" : "/"));
        }
        forEach(folders.stream().filter(allowed).toList(), parallel,
                path -> visitor.model(locate(root, path, prefix, archive, false)));
        forEach(tree.ysmFiles(folders).stream().filter(allowed).toList(), parallel,
                path -> visitor.model(locate(root, path, prefix, archive, true)));
    }

    private static ModelSource locate(Path root, Path path, String prefix, @Nullable Path archive,
                                      boolean binary) {
        return new ModelSource(prefix + relative(root, path), path, archive == null ? path : archive,
                archive == null ? null : path.toString(), binary);
    }

    private static <T> void forEach(List<T> values, boolean parallel, Consumer<T> action) {
        (parallel ? values.parallelStream() : values.stream()).forEach(action);
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }
}
