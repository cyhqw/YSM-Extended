package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.YesSteveModel;
import dev.architectury.platform.Platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Shares resource filesystems for the mod lifetime; model workers must never close them. */
public final class BuiltinModelSource {
    private static final String PREFIX = "assets/yes_steve_model/builtin/";
    private static final Map<Path, ModelSourceScanner.SourceScan> PACKAGED_SCANS = new HashMap<>();
    private static final Set<Path> MIGRATED_DIRECTORIES = new HashSet<>();
    private static final Map<Path, FileSystem> RESOURCE_ARCHIVES = new HashMap<>();
    private final Path root;
    private final Path blacklist;
    private final List<Pattern> rules;
    private final ModelSourceScanner.SourceScan scan;

    private BuiltinModelSource(Path root, Path blacklist, List<Pattern> rules, ModelSourceScanner.SourceScan scan) {
        this.root = root;
        this.blacklist = blacklist;
        this.rules = rules;
        this.scan = scan;
    }

    public static Path resourceRoot() throws IOException {
        var mod = Platform.getMod(YesSteveModel.MOD_ID);
        Path root = mod.findResource("assets", YesSteveModel.MOD_ID, "builtin").orElse(null);
        if (root == null) {
            // NeoForge 26.2 exposes the physical JAR path, which Architectury's path.resolve cannot traverse.
            Path archive = mod.getFilePaths().stream().filter(Files::isRegularFile).findFirst()
                    .orElseThrow(() -> new IOException("Builtin model resources are missing")).toAbsolutePath().normalize();
            synchronized (RESOURCE_ARCHIVES) {
                FileSystem filesystem = RESOURCE_ARCHIVES.get(archive);
                if (filesystem == null) {
                    filesystem = FileSystems.newFileSystem(archive, Map.of());
                    RESOURCE_ARCHIVES.put(archive, filesystem);
                }
                root = filesystem.getPath("/assets/" + YesSteveModel.MOD_ID + "/builtin");
            }
        }
        if (!Files.isDirectory(root)) throw new IOException("Invalid builtin resource root: " + root);
        return root.toAbsolutePath().normalize();
    }

    public static BuiltinModelSource open(Path config, boolean force) throws IOException {
        return open(resourceRoot(), config.resolve("blacklist.txt"), force);
    }

    public static BuiltinModelSource open(Path resourceRoot, Path blacklist, boolean force) throws IOException {
        Path root = resourceRoot.toAbsolutePath().normalize();
        ModelSourceScanner.SourceScan scan;
        if (root.getFileSystem().equals(FileSystems.getDefault())) {
            scan = force ? new ModelSourceScanner.SourceScan(root) : new ModelSourceScanner.SourceScan();
        } else {
            synchronized (PACKAGED_SCANS) {
                // Reproducible JARs retain timestamps even when same-sized contents change.
                // Hash requested resources once per loaded archive, never trust last run's attributes.
                if (force) PACKAGED_SCANS.remove(root);
                scan = PACKAGED_SCANS.computeIfAbsent(root, path -> new ModelSourceScanner.SourceScan(path));
            }
        }
        return new BuiltinModelSource(root, blacklist, readRules(blacklist), scan);
    }

    public Path root() { return root; }
    public ModelSourceScanner.SourceScan scan() { return scan; }
    public ModelSourceScanner.SourceTree tree() throws IOException { return scan.tree(root); }

    public boolean allows(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (!absolute.getFileSystem().equals(root.getFileSystem()) || !absolute.startsWith(root)) return false;
        Path relative = root.relativize(Files.isRegularFile(absolute) ? absolute.getParent() : absolute);
        if (relative.getNameCount() < 2 || relative.getName(0).toString().equals("default")) return true;
        String modelPath = PREFIX + portable(relative.subpath(0, 2)) + '/';
        return rules.stream().noneMatch(rule -> rule.matcher(modelPath).find());
    }

    public List<Path> modelFolders() throws IOException { return tree().modelFolders().stream().filter(this::allows).toList(); }

    /** Appends exact rules in one batch. Reopen the source to observe the updated blacklist. */
    public int disableModels(Collection<Path> folders) throws IOException {
        Set<Path> modelFolders = new HashSet<>(tree().modelFolders());
        List<Pattern> currentRules = readRules(blacklist);
        Set<String> additions = new LinkedHashSet<>();
        for (Path folder : folders) {
            Path absolute = folder.toAbsolutePath().normalize();
            if (!modelFolders.contains(absolute)) continue;
            Path relative = root.relativize(absolute);
            if (relative.getNameCount() < 2 || relative.getName(0).toString().equals("default")) continue;
            String modelPath = PREFIX + portable(relative.subpath(0, 2)) + '/';
            if (currentRules.stream().noneMatch(rule -> rule.matcher(modelPath).find())) {
                additions.add('^' + Pattern.quote(modelPath) + '$');
            }
        }
        if (additions.isEmpty()) return 0;

        String contents = Files.exists(blacklist) ? Files.readString(blacklist, StandardCharsets.UTF_8) : "";
        String newline = contents.contains("\r\n") ? "\r\n" : "\n";
        String separator = contents.isEmpty() || contents.endsWith("\n") || contents.endsWith("\r") ? "" : newline;
        Files.createDirectories(blacklist.toAbsolutePath().getParent());
        Files.writeString(blacklist, separator + String.join(newline, additions) + newline,
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        return additions.size();
    }

    /** Removes only exact rules written by {@link #disableModels(Collection)}. */
    public int enableModels(Collection<Path> folders) throws IOException {
        Set<Path> modelFolders = new HashSet<>(tree().modelFolders());
        Set<String> removals = new HashSet<>();
        for (Path folder : folders) {
            Path absolute = folder.toAbsolutePath().normalize();
            if (!modelFolders.contains(absolute)) continue;
            Path relative = root.relativize(absolute);
            if (relative.getNameCount() < 2 || relative.getName(0).toString().equals("default")) continue;
            String modelPath = PREFIX + portable(relative.subpath(0, 2)) + '/';
            removals.add('^' + Pattern.quote(modelPath) + '$');
        }
        if (removals.isEmpty() || Files.notExists(blacklist)) return 0;
        String contents = Files.readString(blacklist, StandardCharsets.UTF_8);
        String newline = contents.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = new ArrayList<>(Arrays.asList(contents.split("\\r?\\n", -1)));
        int previousSize = lines.size();
        lines.removeIf(line -> removals.contains(line.trim()));
        int removed = previousSize - lines.size();
        if (removed > 0) Files.writeString(blacklist, String.join(newline, lines), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        return removed;
    }

    public ModelSourceScanner.SourceSnapshot snapshot(Path source, ModelSourceScanner.SourceSnapshot previous) throws IOException {
        if (!allows(source)) throw new NoSuchFileException("Builtin model is disabled: " + source);
        tree();
        return ModelSourceScanner.snapshot(source, previous, scan);
    }

    public void addState(MessageDigest digest) throws IOException {
        scan.addState(root, "built", digest);
        for (Pattern rule : rules) {
            digest.update(rule.pattern().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
    }

    static List<Pattern> readRules(Path blacklist) throws IOException {
        if (Files.notExists(blacklist)) return List.of();
        return Files.readAllLines(blacklist, StandardCharsets.UTF_8).stream().map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#")).flatMap(line -> {
                    try { return java.util.stream.Stream.of(Pattern.compile(line)); }
                    catch (PatternSyntaxException error) {
                        YesSteveModel.LOGGER.warn("[YSM] Invalid builtin blacklist rule: {}", line);
                        return java.util.stream.Stream.empty();
                    }
                }).toList();
    }

    public static void initialize(Path config) throws IOException {
        Files.createDirectories(config);
        Path blacklist = config.resolve("blacklist.txt");
        if (Files.notExists(blacklist)) Files.writeString(blacklist, """
                # YSM-Extended - builtin model blacklist
                # Builtins are read directly from the mod JAR, never extracted to built/.
                # Edit this file, then reload models or restart the game/server.
                # One Java regular expression per line; # starts a comment.
                # Patterns match assets/yes_steve_model/builtin/<group>/<model>/.
                # The fallback default model cannot be disabled.
                # Custom models are not affected by these rules.
                # Examples (uncomment to enable):
                # assets/yes_steve_model/builtin/wine_fox/.*
                # assets/yes_steve_model/builtin/misc/2_steve/
                # .*
                """, StandardCharsets.UTF_8);
        Path root = resourceRoot();
        try { retireExtractedCopy(config, root); }
        catch (IOException error) { YesSteveModel.LOGGER.warn("[YSM] Could not clean the retired built/ directory", error); }
    }

    static synchronized void retireExtractedCopy(Path config, Path resourceRoot) throws IOException {
        Path directory = config.toAbsolutePath().normalize().resolve("built");
        if (MIGRATED_DIRECTORIES.contains(directory) || Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !directory.toRealPath().startsWith(config.toRealPath())) return;
        int[] remaining = {0};
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path bundled = resourceRoot.resolve(portable(directory.relativize(file)));
                boolean originalNotice = file.getParent().equals(directory) && file.getFileName().toString().equals("notice.txt")
                        && attrs.isRegularFile() && attrs.size() < 256
                        && ModelCacheStore.digest(Files.readAllBytes(file))
                        .equals("a0c293b2f8054c108a809e1b18afc605876f8e3afa21e913ab05864f113053b3");
                if (attrs.isRegularFile() && (originalNotice || Files.isRegularFile(bundled)
                        && attrs.size() == Files.size(bundled) && Files.mismatch(file, bundled) == -1)) Files.delete(file);
                else remaining[0]++;
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path path, IOException error) throws IOException {
                if (error != null) throw error;
                boolean empty;
                try (var children = Files.newDirectoryStream(path)) { empty = !children.iterator().hasNext(); }
                if (empty) Files.delete(path);
                return FileVisitResult.CONTINUE;
            }
        });
        MIGRATED_DIRECTORIES.add(directory);
        if (remaining[0] > 0) YesSteveModel.LOGGER.warn(
                "[YSM] built/ is no longer loaded. {} modified or unknown files remain; move wanted models to ysm/model/.", remaining[0]);
    }

    private static String portable(Path path) { return path.toString().replace('\\', '/'); }
}
