package tech.kayys.cifr.engine.verification;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * Creates a bounded, symlink-free copy of a workspace for isolated verification.
 *
 * <p>The returned directory is disposable staging data, never the user's live
 * workspace. Its SHA-256 fingerprint binds the relative paths, entry types,
 * file sizes and file contents that were actually staged. Callers must close
 * the snapshot after the container has stopped.</p>
 */
public final class VerificationWorkspaceSnapshot implements AutoCloseable {

    private final Path root;
    private final String fingerprint;
    private boolean closed;

    private VerificationWorkspaceSnapshot(Path root, String fingerprint) {
        this.root = root;
        this.fingerprint = fingerprint;
    }

    public Path root() {
        ensureOpen();
        return root;
    }

    /**
     * Returns a lowercase SHA-256 digest of the staged tree, excluding the
     * root directory itself and including empty directories.
     */
    public String fingerprint() {
        ensureOpen();
        return fingerprint;
    }

    /**
     * Fails closed unless the caller's expected workspace fingerprint is the
     * SHA-256 digest of this exact staged tree.
     *
     * <p>The verification SPI's workspaceFingerprint is an execution identity,
     * not the separate repository-index or inference-context fingerprint.</p>
     */
    public void requireFingerprint(String expectedFingerprint) {
        ensureOpen();
        if (expectedFingerprint == null || !expectedFingerprint.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("Expected workspace fingerprint must be a SHA-256 hex digest");
        }
        if (!fingerprint.equalsIgnoreCase(expectedFingerprint)) {
            throw new IllegalStateException("Staged workspace fingerprint does not match the requested revision");
        }
    }

    public static VerificationWorkspaceSnapshot create(Path workspace, Limits limits) throws IOException {
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(limits, "limits");

        Path source = workspace.toRealPath();
        if (!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Workspace must be a real directory");
        }

        Path staging = Files.createTempDirectory("cifr-verification-");
        Counter counter = new Counter(limits);
        try {
            Files.walkFileTree(source, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attrs)
                        throws IOException {
                    if (attrs.isSymbolicLink() || !attrs.isDirectory()) {
                        throw new IOException("Unsupported workspace entry: " + directory);
                    }
                    if (!directory.equals(source) && directory.getFileName().toString().equals(".git")) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    Path target = staging.resolve(source.relativize(directory).toString()).normalize();
                    if (!target.startsWith(staging)) {
                        throw new IOException("Workspace path escapes staging directory");
                    }
                    Files.createDirectories(target);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (attrs.isSymbolicLink() || !attrs.isRegularFile()) {
                        throw new IOException("Unsupported workspace entry: " + file);
                    }
                    if (file.getFileName().toString().equals(".git")) {
                        return FileVisitResult.CONTINUE;
                    }
                    counter.add(attrs.size());
                    Path target = staging.resolve(source.relativize(file).toString()).normalize();
                    if (!target.startsWith(staging)) {
                        throw new IOException("Workspace path escapes staging directory");
                    }
                    Files.copy(file, target, LinkOption.NOFOLLOW_LINKS);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
                    throw new IOException("Cannot safely snapshot workspace entry: " + file, error);
                }
            });
            return new VerificationWorkspaceSnapshot(staging, digestTree(staging));
        } catch (IOException | RuntimeException failure) {
            deleteTree(staging);
            throw failure;
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("workspace snapshot is already closed");
        }
    }

    private static String digestTree(Path root) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", impossible);
        }

        List<Path> entries = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attrs) {
                if (!directory.equals(root)) {
                    entries.add(directory);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isRegularFile() || attrs.isSymbolicLink()) {
                    throw new IOException("Snapshot contains an unsupported entry: " + file);
                }
                entries.add(file);
                return FileVisitResult.CONTINUE;
            }
        });

        entries.sort(Comparator.comparing(path ->
                root.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/")));
        byte[] buffer = new byte[8192];
        for (Path entry : entries) {
            String relative = root.relativize(entry).toString().replace(entry.getFileSystem().getSeparator(), "/");
            byte[] name = relative.getBytes(StandardCharsets.UTF_8);
            boolean directory = Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS);
            digest.update((byte) (directory ? 'D' : 'F'));
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(name.length).array());
            digest.update(name);
            if (!directory) {
                long size = Files.size(entry);
                digest.update(ByteBuffer.allocate(Long.BYTES).putLong(size).array());
                try (InputStream input = Files.newInputStream(entry)) {
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        digest.update(buffer, 0, read);
                    }
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            deleteTree(root);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static final class Counter {
        private final Limits limits;
        private long bytes;
        private int files;

        private Counter(Limits limits) {
            this.limits = limits;
        }

        private void add(long size) throws IOException {
            files++;
            if (files > limits.maxFiles()) {
                throw new IOException("Workspace snapshot exceeds file-count limit");
            }
            try {
                bytes = Math.addExact(bytes, size);
            } catch (ArithmeticException overflow) {
                throw new IOException("Workspace snapshot size overflow", overflow);
            }
            if (bytes > limits.maxBytes()) {
                throw new IOException("Workspace snapshot exceeds byte limit");
            }
        }
    }

    public record Limits(int maxFiles, long maxBytes) {
        public Limits {
            if (maxFiles < 1 || maxBytes < 1) {
                throw new IllegalArgumentException("Snapshot limits must be positive");
            }
        }

        public static Limits conservativeDefaults() {
            return new Limits(100_000, 2L * 1024 * 1024 * 1024);
        }
    }
}
