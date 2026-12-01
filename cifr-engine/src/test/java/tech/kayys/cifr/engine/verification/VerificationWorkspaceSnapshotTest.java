package tech.kayys.cifr.engine.verification;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class VerificationWorkspaceSnapshotTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void copiesWorkspaceWithoutCopyingGitMetadata() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Files.writeString(workspace.resolve("README.md"), "source");
        Path git = Files.createDirectory(workspace.resolve(".git"));
        Files.writeString(git.resolve("config"), "private metadata");

        try (VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024))) {
            assertEquals("source", Files.readString(snapshot.root().resolve("README.md")));
            assertFalse(Files.exists(snapshot.root().resolve(".git")));
            assertNotEquals(workspace, snapshot.root());
        }
    }

    @Test
    void fingerprintIsStableForEquivalentStagedTreesAndIgnoresGitMetadata() throws Exception {
        Path first = Files.createDirectory(temporaryDirectory.resolve("first"));
        Path second = Files.createDirectory(temporaryDirectory.resolve("second"));
        Files.createDirectories(first.resolve("empty"));
        Files.createDirectories(second.resolve("empty"));
        Files.writeString(first.resolve("source.txt"), "same content");
        Files.writeString(second.resolve("source.txt"), "same content");
        Files.createDirectory(first.resolve(".git"));
        Files.writeString(first.resolve(".git/config"), "private one");
        Files.createDirectory(second.resolve(".git"));
        Files.writeString(second.resolve(".git/config"), "private two");

        try (VerificationWorkspaceSnapshot firstSnapshot = VerificationWorkspaceSnapshot.create(
                     first, new VerificationWorkspaceSnapshot.Limits(10, 1024));
             VerificationWorkspaceSnapshot secondSnapshot = VerificationWorkspaceSnapshot.create(
                     second, new VerificationWorkspaceSnapshot.Limits(10, 1024))) {
            assertEquals(firstSnapshot.fingerprint(), secondSnapshot.fingerprint());
            assertEquals(64, firstSnapshot.fingerprint().length());
        }
    }

    @Test
    void fingerprintChangesWhenStagedFileContentChanges() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Path source = Files.writeString(workspace.resolve("source.txt"), "before");
        String before;
        try (VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024))) {
            before = snapshot.fingerprint();
        }

        Files.writeString(source, "after");
        try (VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024))) {
            assertNotEquals(before, snapshot.fingerprint());
        }
    }

    @Test
    void acceptsOnlyTheExactStagedWorkspaceFingerprint() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Files.writeString(workspace.resolve("source.txt"), "content");

        try (VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024))) {
            assertDoesNotThrow(() -> snapshot.requireFingerprint(snapshot.fingerprint()));
            assertDoesNotThrow(() -> snapshot.requireFingerprint(snapshot.fingerprint().toUpperCase()));
            assertThrows(IllegalStateException.class,
                    () -> snapshot.requireFingerprint("0".repeat(64)));
            assertThrows(IllegalArgumentException.class,
                    () -> snapshot.requireFingerprint("not-a-sha256"));
            assertThrows(IllegalArgumentException.class,
                    () -> snapshot.requireFingerprint(null));
        }
    }

    @Test
    void fingerprintAccessorIsInvalidatedWhenSnapshotCloses() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Files.writeString(workspace.resolve("source.txt"), "content");
        VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024));

        snapshot.close();

        assertThrows(IllegalStateException.class, snapshot::fingerprint);
    }

    @Test
    void rejectsSymbolicLinksInsteadOfCopyingTheirTargets() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Path outside = Files.writeString(temporaryDirectory.resolve("outside.txt"), "outside");
        try {
            Files.createSymbolicLink(workspace.resolve("linked.txt"), outside);
        } catch (UnsupportedOperationException | SecurityException | IOException unavailable) {
            return;
        }

        assertThrows(IOException.class, () -> VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024)));
    }

    @Test
    void enforcesFileCountAndByteLimits() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Files.writeString(workspace.resolve("one.txt"), "12345");
        Files.writeString(workspace.resolve("two.txt"), "67890");

        assertThrows(IOException.class, () -> VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(1, 1024)));
        assertThrows(IOException.class, () -> VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 5)));
    }

    @Test
    void closeDeletesStagingDirectoryAndInvalidatesAccessor() throws Exception {
        Path workspace = Files.createDirectory(temporaryDirectory.resolve("workspace"));
        Files.writeString(workspace.resolve("file.txt"), "content");

        VerificationWorkspaceSnapshot snapshot = VerificationWorkspaceSnapshot.create(
                workspace, new VerificationWorkspaceSnapshot.Limits(10, 1024));
        Path staged = snapshot.root();

        snapshot.close();

        assertFalse(Files.exists(staged));
        assertThrows(IllegalStateException.class, snapshot::root);
    }
}
