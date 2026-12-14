package tech.kayys.cifr.engine.verification;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.kayys.cifr.engine.orchestrator.policy.ExecutionBudget;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DockerVerificationCommandTest {

    private static final String IMAGE =
            "registry.example.test/cifr/java@sha256:" + "a".repeat(64);

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsHardenedCommandWithDigestPinnedImageAndDisposableMount() throws Exception {
        Path snapshot = Files.createDirectory(temporaryDirectory.resolve("snapshot"));
        var budget = new ExecutionBudget(Duration.ofSeconds(30), 4096, 256L * 1024 * 1024, 3);

        List<String> args = DockerVerificationCommand.build(
                new DockerVerificationCommand.Config("docker", IMAGE, 1.5, 64L * 1024 * 1024,
                        Set.of("CI", "LANG")),
                snapshot, List.of("mvn", "-B", "test"), budget, Map.of("CI", "true"));

        assertTrue(args.contains("--network=none"));
        assertTrue(args.contains("--read-only"));
        assertTrue(args.contains("--cap-drop=ALL"));
        assertTrue(args.contains("--security-opt=no-new-privileges"));
        assertTrue(args.contains("--pids-limit=3"));
        assertTrue(args.contains("--memory=" + (256L * 1024 * 1024)));
        assertTrue(args.contains("--cpus=1.5"));
        assertTrue(args.contains("--pull=never"));
        assertTrue(args.contains("CI=true"));
        assertTrue(args.contains(IMAGE));
        assertTrue(args.contains("type=bind,src=" + snapshot.toRealPath() + ",dst=/workspace,rw"));
        assertFalse(args.contains("HOME="));
    }

    @Test
    void createsNamedContainerWithoutAutoRemovalForManagedCleanup() throws Exception {
        Path snapshot = Files.createDirectory(temporaryDirectory.resolve("managed-snapshot"));
        var budget = new ExecutionBudget(Duration.ofSeconds(30), 4096, 256L * 1024 * 1024, 3);

        List<String> args = DockerVerificationCommand.buildCreate(
                new DockerVerificationCommand.Config("docker", IMAGE, 1, 1024, Set.of()),
                snapshot, List.of("mvn", "test"), budget, Map.of(), "cifr-verification-test-1");

        assertEquals("create", args.get(1));
        assertTrue(args.contains("--name"));
        assertTrue(args.contains("cifr-verification-test-1"));
        assertFalse(args.contains("--rm"));
        assertTrue(args.contains("--network=none"));
    }

    @Test
    void rejectsMutableImageTags() {
        assertThrows(IllegalArgumentException.class, () -> new DockerVerificationCommand.Config(
                "docker", "registry.example.test/cifr/java:latest", 1, 1024, Set.of()));
    }

    @Test
    void rejectsUnapprovedEnvironmentVariables() throws Exception {
        Path snapshot = Files.createDirectory(temporaryDirectory.resolve("snapshot"));
        var config = new DockerVerificationCommand.Config("docker", IMAGE, 1, 1024, Set.of("CI"));
        var budget = new ExecutionBudget(Duration.ofSeconds(5), 1024, 128 * 1024 * 1024, 1);

        assertThrows(IllegalArgumentException.class, () -> DockerVerificationCommand.build(
                config, snapshot, List.of("make", "test"), budget, Map.of("SECRET_TOKEN", "value")));
    }

    @Test
    void rejectsInvalidCommandsAndNonexistentSnapshots() {
        var config = new DockerVerificationCommand.Config("docker", IMAGE, 1, 1024, Set.of());
        var budget = new ExecutionBudget(Duration.ofSeconds(5), 1024, 128 * 1024 * 1024, 1);

        assertThrows(IllegalArgumentException.class, () -> DockerVerificationCommand.build(
                config, temporaryDirectory.resolve("missing"), List.of("make"), budget, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> DockerVerificationCommand.build(
                config, temporaryDirectory, List.of(" "), budget, Map.of()));
    }
}
