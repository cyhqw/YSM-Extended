package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Predicate;

/** Private, versioned disk cache. The public .ysm and network formats remain unchanged. */
public final class ModelCacheStore {
    private static final long MAGIC = 0x4d59534d43414348L;
    private static final int VERSION = 2;
    private static final int HEADER = 8 + 4 + 4 + 8 + 8 + 32;
    // Input and output have separate budgets so readers can always make progress while decoding.
    private static final DecompressionBudget INPUTS = new DecompressionBudget(() -> {
        long total = DecompressionBudget.shared().limits().totalBytes();
        return new DecompressionBudget.Limits(total, total);
    });
    private final Path root;
    // A worker can publish its index later, or keep a lazy reference until world exit.
    private final Set<Path> sessionReferences = new HashSet<>();

    public ModelCacheStore(Path root) { this.root = root.toAbsolutePath().normalize(); }

    public record Reference(Path file, byte[] key, UUID legacyHash) {
        public Reference { key = key == null ? null : key.clone(); }
        @Override public byte[] key() { return key == null ? null : key.clone(); }
        public boolean legacy() { return key != null; }
    }

    public synchronized Reference object(String name) {
        if (name == null || !name.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid cache object name");
        Path file = root.resolve("objects").resolve(name + ".ymc");
        sessionReferences.add(file);
        return new Reference(file, null, null);
    }

    public String objectName(Reference source) { return source.file().getFileName().toString().replace(".ymc", ""); }

    /** Resolve an already migrated legacy object without reading or decrypting its payload. */
    public synchronized Reference resolve(Reference source) {
        sessionReferences.add(source.file().toAbsolutePath().normalize());
        if (!source.legacy()) return source;
        try {
            Path pointer = migrationFile(source);
            sessionReferences.add(pointer);
            if (Files.size(pointer) != 64) return source;
            String name = Files.readString(pointer, StandardCharsets.US_ASCII);
            Reference migrated = object(name);
            if (Files.isRegularFile(migrated.file())) return migrated;
        } catch (Exception ignored) { }
        return source;
    }

    public YsmCrypt.CachePayload read(Reference source) throws Exception {
        Reference resolved = resolve(source);
        if (!resolved.legacy()) {
            try (var input = readInput(resolved.file())) {
                return decode(input.data(), objectName(resolved), true);
            } catch (java.util.concurrent.CancellationException cancelled) { throw cancelled; }
            catch (Exception error) {
                // A broken optional migration must not strand a still valid legacy source.
                if (!source.legacy()) throw error;
            }
        }
        Path migration = migrationFile(source);
        YsmCrypt.CachePayload payload;
        try (var input = readInput(source.file())) {
            byte[] bytes = input.data();
            UUID hash = source.legacyHash();
            if (hash != null && !YsmCrypt.verifyServerCache(bytes, hash.getMostSignificantBits(), hash.getLeastSignificantBits())) {
                throw new IOException("Legacy model cache checksum mismatch");
            }
            payload = YsmCrypt.readInPlace(bytes, source.key());
        }
        try {
            Reference migrated = write(payload);
            writeAtomic(migration, objectName(migrated).getBytes(StandardCharsets.US_ASCII));
        } catch (java.util.concurrent.CancellationException cancelled) {
            payload.close();
            throw cancelled;
        } catch (IOException | RuntimeException error) {
            // Migration is optional; the successfully read legacy model remains usable.
        }
        return payload;
    }

    /** Returns a cache miss rather than waiting for memory already retained by the calling model parser. */
    public YsmCrypt.CachePayload readIfBudgetAvailable(Reference source) throws IOException {
        Reference resolved = resolve(source);
        if (resolved.legacy()) return null;
        try (var input = readInput(resolved.file(), false)) {
            return input == null ? null : decode(input.data(), objectName(resolved), false);
        }
    }

    public Reference write(YsmCrypt.CachePayload payload) throws IOException {
        byte[] bytes = payload.data();
        return write(bytes, 0, bytes.length, payload.formatVersion(), false);
    }

    public Reference write(byte[] data, int offset, int rawLength, int format, boolean replaceDamaged) throws IOException {
        Objects.checkFromIndexSize(offset, rawLength, data.length);
        DecompressionBudget.shared().checkModelSize(rawLength);
        String name = contentId(data, offset, rawLength, format);
        Reference target = object(name);
        if (!replaceDamaged && Files.isRegularFile(target.file())) {
            try {
                Header existing = verifyHeader(target);
                if (existing.version() == VERSION && existing.format() == format
                        && existing.rawLength() == rawLength) return target;
            } catch (IOException ignored) { }
        }
        ByteBuffer compressed = StandardZstdCodec.compressFrame(data, offset, rawLength);
        ByteBuffer output = ByteBuffer.allocate(HEADER).order(ByteOrder.BIG_ENDIAN);
        output.putLong(MAGIC).putInt(VERSION).putInt(format);
        output.putLong(rawLength).putLong(compressed.remaining());
        MessageDigest checksum = sha256();
        checksum.update(output.array(), 0, HEADER - 32);
        checksum.update(compressed.duplicate());
        output.put(checksum.digest());
        writeAtomic(target.file(), output.flip(), compressed);
        return target;
    }

    /** Full compressed checksum, without decompression or model parsing, before the one wire request. */
    public int verify(Reference source) throws IOException {
        synchronized (this) { sessionReferences.add(source.file().toAbsolutePath().normalize()); }
        return verifyHeader(source).format();
    }

    /** Reclaim unreferenced models, not caches belonging to another server or active worker. */
    public synchronized int collectUnused(Collection<Reference> localSources, Path legacyDirectory) throws IOException {
        Set<Path> retained = new HashSet<>(sessionReferences);
        for (String name : RemoteModelIndex.referencedObjects(root)) {
            retained.add(root.resolve("objects").resolve(name + ".ymc"));
        }
        for (Reference source : localSources) {
            retained.add(source.file().toAbsolutePath().normalize());
            if (!source.legacy() || !Files.isRegularFile(source.file())) continue;
            Path pointer = migrationFile(source);
            retained.add(pointer);
            if (Files.isRegularFile(pointer) && Files.size(pointer) == 64) {
                String name = Files.readString(pointer, StandardCharsets.US_ASCII);
                if (name.matches("[a-f0-9]{64}")) retained.add(root.resolve("objects").resolve(name + ".ymc"));
            }
        }
        int removed = deleteUnused(root, root.resolve("objects"), "[a-f0-9]{64}\\.ymc", retained::contains);
        removed += deleteUnused(root, root.resolve("migrations"), "[a-f0-9]{64}\\.ref", retained::contains);
        removed += deleteUnused(legacyDirectory, legacyDirectory, "[a-f0-9]{32}", retained::contains);
        return removed;
    }

    /** Called only after a remote catalog was successfully persisted. */
    public synchronized int collectLegacyDirectory(Path cacheRoot, Path directory, Predicate<String> keep) throws IOException {
        return deleteUnused(cacheRoot, directory, "[a-fA-F0-9]{40}",
                file -> sessionReferences.contains(file) || keep.test(file.getFileName().toString()));
    }

    private static int deleteUnused(Path boundary, Path directory, String names, Predicate<Path> keep) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) return 0;
        Path absolute = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(absolute, LinkOption.NOFOLLOW_LINKS)
                || !absolute.startsWith(boundary.toAbsolutePath().normalize())
                || !absolute.toRealPath().startsWith(boundary.toRealPath())) {
            throw new IOException("Cache cleanup directory escapes its root: " + directory);
        }
        int removed = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(absolute)) {
            for (Path file : files) {
                if (file.getFileName().toString().matches(names) && !keep.test(file)
                        && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.deleteIfExists(file)) removed++;
            }
        }
        return removed;
    }

    private Header verifyHeader(Reference source) throws IOException {
        if (source.legacy()) throw new IOException("Legacy caches need decoding before reuse");
        long size = boundedSize(source.file());
        try (var input = Files.newInputStream(source.file())) {
            byte[] bytes = input.readNBytes(HEADER);
            Header header = readHeader(bytes, size);
            MessageDigest digest = sha256();
            if (header.version() >= 2) digest.update(bytes, 0, HEADER - 32);
            byte[] buffer = new byte[64 * 1024];
            long remaining = header.compressedLength();
            while (remaining > 0) {
                int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) throw new IOException("Truncated internal cache");
                digest.update(buffer, 0, read);
                remaining -= read;
            }
            if (input.read() != -1) throw new IOException("Model cache changed while reading");
            verifyChecksum(bytes, digest.digest());
            return header;
        }
    }

    private record Header(int version, int format, long rawLength, int compressedLength) { }

    private static Header validate(byte[] bytes) throws IOException {
        Header header = readHeader(bytes, bytes.length);
        MessageDigest digest = sha256();
        if (header.version() >= 2) digest.update(bytes, 0, HEADER - 32);
        digest.update(bytes, HEADER, header.compressedLength());
        verifyChecksum(bytes, digest.digest());
        return header;
    }

    private static Header readHeader(byte[] bytes, long fileSize) throws IOException {
        if (bytes.length < HEADER) throw new IOException("Truncated internal cache");
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        if (header.getLong() != MAGIC) throw new IOException("Unsupported internal cache");
        int version = header.getInt();
        if (version != 1 && version != VERSION) throw new IOException("Unsupported internal cache");
        int format = header.getInt();
        long rawLength = header.getLong();
        long compressedLength = header.getLong();
        if (format < 0 || rawLength < 0 || rawLength > DecompressionBudget.shared().limits().modelBytes()
                || compressedLength < 0 || compressedLength > Integer.MAX_VALUE || compressedLength != fileSize - HEADER) {
            throw new IOException("Invalid internal cache lengths");
        }
        return new Header(version, format, rawLength, (int) compressedLength);
    }

    private static void verifyChecksum(byte[] bytes, byte[] actual) throws IOException {
        byte[] expected = java.util.Arrays.copyOfRange(bytes, HEADER - 32, HEADER);
        if (!MessageDigest.isEqual(expected, actual)) throw new IOException("Internal cache checksum mismatch");
    }

    private static YsmCrypt.CachePayload decode(byte[] bytes, String expectedContentId, boolean waitForBudget) throws IOException {
        Header header = validate(bytes);
        ModelPayload decoded = waitForBudget
                ? StandardZstdCodec.decompress(bytes, HEADER, header.compressedLength(), header.rawLength())
                : StandardZstdCodec.decompressIfBudgetAvailable(bytes, HEADER, header.compressedLength(), header.rawLength());
        if (decoded == null) return null;
        YsmCrypt.CachePayload payload = new YsmCrypt.CachePayload(decoded, header.format());
        if (!contentId(decoded.data(), 0, decoded.data().length, header.format()).equals(expectedContentId)) {
            payload.close();
            throw new IOException("Internal cache content identity mismatch");
        }
        return payload;
    }

    private static String contentId(byte[] data, int offset, int length, int format) {
        MessageDigest digest = sha256();
        digest.update(ByteBuffer.allocate(4).putInt(format).array());
        digest.update(data, offset, length);
        return HexFormat.of().formatHex(digest.digest());
    }

    public static byte[] readBounded(Path file) throws IOException {
        try (var input = readInput(file)) {
            return input.data();
        }
    }

    public static ModelPayload readInput(Path file) throws IOException {
        return readInput(file, true);
    }

    private static ModelPayload readInput(Path file, boolean wait) throws IOException {
        long size = boundedSize(file);
        // A frame including padding may be slightly larger than the output limit. Admit it alone.
        long cost = Math.min(size, INPUTS.limits().totalBytes());
        var reservation = wait ? INPUTS.reserve(cost) : INPUTS.tryReserve(cost);
        if (reservation == null) return null;
        try {
            byte[] bytes = new byte[(int) size];
            try (var input = Files.newInputStream(file)) {
                int offset = 0;
                while (offset < bytes.length) {
                    ModelLoadCheckpoint.check();
                    int read = input.read(bytes, offset, Math.min(1024 * 1024, bytes.length - offset));
                    if (read < 0) throw new IOException("Model cache changed while reading");
                    offset += read;
                }
                if (input.read() != -1) throw new IOException("Model cache changed while reading");
            }
            return new ModelPayload(bytes, reservation);
        } catch (Throwable error) {
            reservation.close();
            throw error;
        }
    }

    private static long boundedSize(Path file) throws IOException {
        long size = Files.size(file);
        // Compressed frames include small overhead; legacy encryption also carries padding.
        long limit = DecompressionBudget.shared().limits().modelBytes() + 16L * 1024 * 1024;
        if (size < 0 || size > limit || size > Integer.MAX_VALUE - 8L) throw new IOException("Model cache exceeds the size limit");
        return size;
    }

    private Path migrationFile(Reference source) throws IOException {
        MessageDigest digest = sha256();
        digest.update(source.file().toAbsolutePath().normalize().toString().getBytes(StandardCharsets.UTF_8));
        // A legacy file can be replaced in place while retaining its author-supplied model hash.
        digest.update(ByteBuffer.allocate(16).putLong(Files.size(source.file()))
                .putLong(Files.getLastModifiedTime(source.file()).toMillis()).array());
        digest.update(source.key());
        if (source.legacyHash() != null) digest.update(source.legacyHash().toString().getBytes(StandardCharsets.US_ASCII));
        return root.resolve("migrations").resolve(HexFormat.of().formatHex(digest.digest()) + ".ref");
    }

    public static void writeAtomic(Path target, byte[]... sections) throws IOException {
        ByteBuffer[] buffers = new ByteBuffer[sections.length];
        for (int i = 0; i < sections.length; i++) buffers[i] = ByteBuffer.wrap(sections[i]);
        writeAtomic(target, buffers);
    }

    private static void writeAtomic(Path target, ByteBuffer... sections) throws IOException {
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), ".ysm-cache-", ".part");
        try {
            try (var output = Files.newOutputStream(temporary, StandardOpenOption.TRUNCATE_EXISTING)) {
                for (ByteBuffer section : sections) {
                    output.write(section.array(), section.arrayOffset() + section.position(), section.remaining());
                }
            }
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException error) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    public static String digest(byte[] bytes) { return HexFormat.of().formatHex(sha256().digest(bytes)); }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
