package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.YesSteveModel;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Source inventories are shared, never catalog permissions or world state. */
public final class ModelSourceScanner {
    private ModelSourceScanner() {}
    private static final ThreadLocal<byte[]> HASH_BUFFER = ThreadLocal.withInitial(() -> new byte[65536]);
    private static final Map<Path, SourceTree> SHARED_TREES = new LinkedHashMap<>(8, 0.75f, true);

    public static final class SourceSnapshot {
        public String path;
        public String fingerprint;
        public Map<String, SourceFileState> files = new LinkedHashMap<>();
    }

    public static final class SourceFileState {
        public long size;
        public long modified;
        public String sha256;
    }

    /** One inventory feeds discovery, fingerprinting and the final source-state digest. */
    public static final class SourceScan extends ConcurrentHashMap<String, SourceSnapshot> {
        private final Map<Path, SourceTree> trees = new ConcurrentHashMap<>();
        private final Set<Path> forcedRoots;

        public SourceScan(Path... forcedRoots) {
            Set<Path> roots = new HashSet<>();
            for (Path root : forcedRoots) roots.add(normalize(root));
            this.forcedRoots = Set.copyOf(roots);
        }

        public SourceTree tree(Path root) throws IOException {
            Path key = normalize(root);
            SourceTree existing = trees.get(key);
            if (existing != null) return existing;
            SourceTree tree = readTree(key, forcedRoots.contains(key));
            SourceTree raced = trees.putIfAbsent(key, tree);
            return raced == null ? tree : raced;
        }

        private SourceTree containing(Path source) throws IOException {
            Path key = normalize(source);
            for (SourceTree tree : trees.values()) {
                if (key.getFileSystem().equals(tree.root.getFileSystem()) && key.startsWith(tree.root)) return tree;
            }
            return tree(key);
        }

        public void addState(Path root, String group, MessageDigest digest) throws IOException {
            tree(root).addState(group, digest);
        }

        public void addCustomState(List<Path> roots, MessageDigest digest) throws IOException {
            for (Path root : roots) {
                update(digest, sourceIdentity(root));
                addState(root, "custom", digest);
            }
        }

        public boolean complete() { return trees.values().stream().allMatch(tree -> tree.failures.isEmpty()); }
    }

    private static final class SourceEntry {
        final Path path;
        final long size;
        final long modified;
        volatile String sha256;

        SourceEntry(Path path, BasicFileAttributes attrs) {
            this.path = path;
            this.size = attrs.size();
            this.modified = attrs.lastModifiedTime().toMillis();
        }
        boolean matches(SourceFileState state) {
            return state != null && size == state.size && modified == state.modified && state.sha256 != null;
        }
        synchronized String hash(@Nullable SourceFileState previous, boolean force) throws IOException {
            if (sha256 == null) sha256 = !force && matches(previous) ? previous.sha256 : hashFile(path);
            return sha256;
        }
    }

    public static final class SourceTree {
        private final Path root;
        private final boolean regularFile;
        private final boolean forceHashes;
        private final NavigableMap<String, SourceEntry> files = new TreeMap<>();
        private final Set<Path> directories = new LinkedHashSet<>();
        private final Set<Path> failures = ConcurrentHashMap.newKeySet();
        private final ConcurrentMap<Path, SourceSnapshot> snapshots = new ConcurrentHashMap<>();
        private String state;

        private SourceTree(Path root, boolean regularFile, boolean forceHashes) {
            this.root = root;
            this.regularFile = regularFile;
            this.forceHashes = forceHashes;
        }
        public List<Path> packDirectories() {
            return directories.stream().filter(dir -> root.equals(dir.getParent()))
                    .filter(dir -> files.containsKey(relative(root, dir.resolve("ysm-pack.json"))))
                    .filter(dir -> !isModelFolder(dir)).toList();
        }
        public List<Path> modelFolders() {
            List<Path> candidates = directories.stream().filter(dir -> !dir.equals(root))
                    .filter(this::isModelFolder).sorted(Comparator.comparingInt(Path::getNameCount)
                            .thenComparing(Path::toString)).toList();
            List<Path> models = new ArrayList<>();
            Set<Path> selected = new HashSet<>();
            for (Path dir : candidates) {
                if (!insideModel(dir.getParent(), selected)) { selected.add(dir); models.add(dir); }
            }
            return models;
        }
        public boolean isModelFolder(Path dir) {
            String prefix = relative(root, dir);
            if (!prefix.isEmpty()) prefix += '/';
            return files.containsKey(prefix + "ysm.json")
                    || files.containsKey(prefix + "main.json") && files.containsKey(prefix + "arm.json");
        }
        public List<Path> ysmFiles(List<Path> modelFolders) {
            Set<Path> models = new HashSet<>(modelFolders);
            return files.values().stream().map(entry -> entry.path)
                    .filter(file -> file.getFileName().toString().endsWith(".ysm"))
                    .filter(file -> !insideModel(file.getParent(), models)).toList();
        }
        public List<Path> zipFiles(List<Path> modelFolders) {
            Set<Path> models = new HashSet<>(modelFolders);
            return files.values().stream().map(entry -> entry.path)
                    .filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                    .filter(file -> !insideModel(file.getParent(), models)).toList();
        }
        private boolean insideModel(Path directory, Set<Path> models) {
            for (Path dir = directory; dir != null && dir.startsWith(root); dir = dir.getParent()) {
                if (models.contains(dir)) return true;
            }
            return false;
        }
        private SourceSnapshot snapshot(Path source, @Nullable SourceSnapshot previous) throws IOException {
            Path key = normalize(source);
            for (Path failed : failures) {
                if (failed.startsWith(key) || key.startsWith(failed)) throw new IOException("Incomplete source inventory: " + failed);
            }
            SourceSnapshot shared = snapshots.get(key);
            if (shared != null) return shared;
            String prefix = regularFile ? "$" : relative(root, key);
            SourceEntry single = files.get(prefix);
            Map<String, SourceEntry> entries;
            if (single != null) {
                entries = Map.of("$", single);
            } else {
                if (!prefix.isEmpty()) prefix += '/';
                Map<String, SourceEntry> subtree = new LinkedHashMap<>();
                for (var entry : files.tailMap(prefix).entrySet()) {
                    if (!entry.getKey().startsWith(prefix)) break;
                    subtree.put(entry.getKey().substring(prefix.length()), entry.getValue());
                }
                entries = subtree;
            }
            boolean sameSource = previous != null && sourceIdentity(key).equals(previous.path);
            boolean unchanged = !forceHashes && sameSource && previous.files != null
                    && previous.fingerprint != null
                    && previous.files.size() == entries.size();
            if (unchanged) {
                for (var entry : entries.entrySet()) {
                    if (!entry.getValue().matches(previous.files.get(entry.getKey()))) { unchanged = false; break; }
                }
            }
            if (unchanged) {
                entries.forEach((name, entry) -> entry.sha256 = previous.files.get(name).sha256);
                snapshots.putIfAbsent(key, previous);
                return previous;
            }
            SourceSnapshot current = new SourceSnapshot();
            current.path = sourceIdentity(key);
            MessageDigest aggregate = newSha256();
            for (var entry : entries.entrySet()) {
                String name = entry.getKey();
                SourceEntry file = entry.getValue();
                SourceFileState old = sameSource && previous.files != null ? previous.files.get(name) : null;
                SourceFileState next = new SourceFileState();
                next.size = file.size;
                next.modified = file.modified;
                try { next.sha256 = file.hash(old, forceHashes); }
                catch (IOException error) { failures.add(file.path); throw error; }
                current.files.put(name, next);
                update(aggregate, name);
                update(aggregate, next.sha256);
            }
            current.fingerprint = HexFormat.of().formatHex(aggregate.digest());
            SourceSnapshot raced = snapshots.putIfAbsent(key, current);
            return raced == null ? current : raced;
        }
        private void addState(String group, MessageDigest digest) {
            files.forEach((name, file) -> {
                update(digest, group + '/' + name);
                update(digest, Long.toString(file.size));
                update(digest, Long.toString(file.modified));
            });
        }
    }

    private static SourceTree readTree(Path root, boolean forceHashes) throws IOException {
        BasicFileAttributes attrs;
        try { attrs = Files.readAttributes(root, BasicFileAttributes.class); }
        catch (NoSuchFileException missing) { return new SourceTree(root, false, forceHashes); }
        catch (IOException error) {
            SourceTree incomplete = new SourceTree(root, false, forceHashes);
            incomplete.failures.add(root);
            YesSteveModel.LOGGER.warn("Failed to inventory source: " + root, error);
            return incomplete;
        }
        SourceTree tree = new SourceTree(root, attrs.isRegularFile(), forceHashes);
        if (attrs.isRegularFile()) {
            tree.files.put("$", new SourceEntry(root, attrs));
        } else if (attrs.isDirectory()) {
            Files.walkFileTree(root, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) {
                    tree.directories.add(dir);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attr) {
                    if (attr.isRegularFile()) tree.files.put(relative(root, file), new SourceEntry(file, attr));
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
                    if (error instanceof FileSystemLoopException) {
                        YesSteveModel.LOGGER.warn("Symlink loop skipped at: {}", file);
                        return FileVisitResult.CONTINUE;
                    }
                    tree.failures.add(file);
                    YesSteveModel.LOGGER.warn("Failed to visit: " + file, error);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) {
                    if (error != null) {
                        tree.failures.add(directory);
                        YesSteveModel.LOGGER.warn("Failed to inventory directory: " + directory, error);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        MessageDigest digest = newSha256();
        tree.addState("", digest);
        tree.state = HexFormat.of().formatHex(digest.digest());
        // Archive file systems are short-lived; retaining their Paths prevents useful reuse.
        if (forceHashes && root.getFileSystem().equals(FileSystems.getDefault())) {
            synchronized (SHARED_TREES) {
                SHARED_TREES.keySet().removeIf(path -> path.startsWith(root) || root.startsWith(path));
            }
        }
        if (tree.failures.isEmpty() && root.getFileSystem().equals(FileSystems.getDefault())) {
            synchronized (SHARED_TREES) {
                SourceTree previous = SHARED_TREES.get(root);
                if (!forceHashes && previous != null && previous.failures.isEmpty() && previous.state.equals(tree.state)
                        && previous.directories.equals(tree.directories)) return previous;
                if (!forceHashes && previous != null) tree.files.forEach((name, entry) -> {
                    SourceEntry old = previous.files.get(name);
                    if (old != null && old.size == entry.size && old.modified == entry.modified) entry.sha256 = old.sha256;
                });
                SHARED_TREES.put(root, tree);
                while (SHARED_TREES.size() > 8) SHARED_TREES.remove(SHARED_TREES.keySet().iterator().next());
            }
        }
        return tree;
    }

    public static SourceTree inventory(Path source, ConcurrentMap<String, SourceSnapshot> snapshots) throws IOException {
        return snapshots instanceof SourceScan scan ? scan.tree(source) : readTree(normalize(source), false);
    }
    public static SourceSnapshot snapshot(Path source, @Nullable SourceSnapshot previous, ConcurrentMap<String, SourceSnapshot> snapshots) throws IOException {
        Path key = normalize(source);
        SourceSnapshot cached = snapshots.get(key.toString());
        if (cached != null) return cached;
        SourceTree tree = snapshots instanceof SourceScan scan ? scan.containing(key) : readTree(key, false);
        SourceSnapshot current = tree.snapshot(key, previous);
        SourceSnapshot raced = snapshots.putIfAbsent(key.toString(), current);
        return raced == null ? current : raced;
    }
    public static String hashFile(Path file) throws IOException {
        MessageDigest digest = newSha256();
        byte[] buffer = HASH_BUFFER.get();
        try (InputStream input = Files.newInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) >= 0) if (read > 0) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    public static MessageDigest newSha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    public static void addSourceTreeState(Path root, String group, MessageDigest digest) throws IOException {
        readTree(normalize(root), false).addState(group, digest);
    }
    private static Path normalize(Path path) { return path.toAbsolutePath().normalize(); }
    public static String sourceIdentity(Path path) {
        Path normalized = normalize(path);
        return normalized.getFileSystem().equals(FileSystems.getDefault()) ? normalized.toString() : normalized.toUri().toString();
    }
    public static boolean sourceExists(@Nullable String sourcePath) {
        if (sourcePath == null || sourcePath.isEmpty()) return false;
        if (sourcePath.startsWith("jar:") || sourcePath.startsWith("jrt:")) return true;
        try {
            Path path = sourcePath.startsWith("file:") ? Path.of(URI.create(sourcePath)) : Path.of(sourcePath);
            return Files.exists(path);
        } catch (Exception invalid) {
            return false;
        }
    }
    private static String relative(Path root, Path file) { return root.relativize(file).toString().replace('\\', '/'); }
    private static void update(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }
}
