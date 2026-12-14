package tech.kayys.cifr.engine.verification;

import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.kayys.cifr.engine.exec.intelligence.ProcessResult;
import tech.kayys.cifr.engine.exec.intelligence.ProcessRunner;
import tech.kayys.cifr.engine.exec.intelligence.ProcessSpec;
import tech.kayys.cifr.engine.exec.intelligence.ProcessStatus;
import tech.kayys.cifr.engine.orchestrator.policy.ExecutionBudget;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DockerVerificationExecutorTest {

    private static final String IMAGE =
            "registry.example.test/cifr/java@sha256:" + "b".repeat(64);

    @TempDir
    Path temporaryDirectory;

    @Test
    void createsStartsAndAlwaysRemovesContainer() throws Exception {
        FakeProcessRunner runner = new FakeProcessRunner();
        DockerVerificationExecutor executor = new DockerVerificationExecutor(runner);
        Path snapshot = Files.createDirectory(temporaryDirectory.resolve("snapshot"));

        ProcessResult result = executor.execute("task-1",
                new DockerVerificationCommand.Config("docker", IMAGE, 1, 1024 * 1024, Set.of()),
                snapshot, List.of("mvn", "test"),
                new ExecutionBudget(Duration.ofSeconds(20), 4096, 128 * 1024 * 1024L, 2),
                Map.of()).await().indefinitely();

        assertTrue(result.isSuccess());
        assertEquals(3, runner.commands.size());
        assertEquals("create", runner.commands.get(0).get(1));
        assertEquals("start", runner.commands.get(1).get(1));
        assertEquals("--attach", runner.commands.get(1).get(2));
        assertEquals("rm", runner.commands.get(2).get(1));
        assertTrue(runner.commands.get(2).contains("--force"));
    }

    @Test
    void removesContainerWhenStartFails() throws Exception {
        FakeProcessRunner runner = new FakeProcessRunner();
        runner.failStart = true;
        DockerVerificationExecutor executor = new DockerVerificationExecutor(runner);
        Path snapshot = Files.createDirectory(temporaryDirectory.resolve("snapshot"));

        ProcessResult result = executor.execute("task-2",
                new DockerVerificationCommand.Config("docker", IMAGE, 1, 1024 * 1024, Set.of()),
                snapshot, List.of("mvn", "test"),
                new ExecutionBudget(Duration.ofSeconds(2), 4096, 128 * 1024 * 1024L, 2),
                Map.of()).await().indefinitely();

        assertEquals(ProcessStatus.TIMEOUT, result.status());
        assertEquals("rm", runner.commands.get(2).get(1));
    }

    private static final class FakeProcessRunner implements ProcessRunner {
        private final List<List<String>> commands = new ArrayList<>();
        private boolean failStart;

        @Override
        public Uni<ProcessResult> execute(ProcessSpec spec) {
            commands.add(spec.command());
            if (failStart && spec.command().contains("start")) {
                return Uni.createFrom().item(new ProcessResult(-1, Duration.ZERO,
                        ProcessStatus.TIMEOUT, "", "timed out", spec.executionId()));
            }
            return Uni.createFrom().item(new ProcessResult(0, Duration.ZERO,
                    ProcessStatus.SUCCESS, "container-id", "", spec.executionId()));
        }

        @Override
        public Uni<Void> cancel(String processId) {
            return Uni.createFrom().voidItem();
        }
    }
}
