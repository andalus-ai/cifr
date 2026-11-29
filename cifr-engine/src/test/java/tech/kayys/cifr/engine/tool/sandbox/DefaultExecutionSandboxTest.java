package tech.kayys.cifr.engine.tool.sandbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.kayys.cifr.engine.exec.ExecutionResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DefaultExecutionSandboxTest {

    @TempDir
    Path workspace;

    @Test
    void successfulRootExitStillTerminatesBackgroundDescendants() {
        Path shell = Path.of("/bin/sh");
        assumeTrue(Files.isExecutable(shell), "This process-tree test requires a POSIX shell");

        SandboxPolicy policy = new SandboxPolicy(
                workspace,
                Duration.ofSeconds(3),
                List.of(shell.toString()),
                List.of(),
                false,
                128L * 1024 * 1024);

        ExecutionResult result = new DefaultExecutionSandbox().execute(
                List.of(shell.toString(), "-c", "sleep 30 & echo $!; sleep 0.2; exit 0"),
                policy).await().indefinitely();

        assertTrue(result.isSuccess(), "The root command itself should complete successfully");
        assertFalse(result.stdoutSummary().isBlank(), "The child PID should be captured");

        long childPid = Long.parseLong(result.stdoutSummary().trim().lines().findFirst().orElseThrow());
        assertProcessEventuallyExits(childPid);
    }

    @Test
    void timeoutTerminatesDescendantProcesses() {
        Path shell = Path.of("/bin/sh");
        assumeTrue(Files.isExecutable(shell), "This process-tree test requires a POSIX shell");

        SandboxPolicy policy = new SandboxPolicy(
                workspace,
                Duration.ofMillis(400),
                List.of(shell.toString()),
                List.of(),
                false,
                128L * 1024 * 1024);

        ExecutionResult result = new DefaultExecutionSandbox().execute(
                List.of(shell.toString(), "-c", "trap 'wait' TERM; sleep 30 & echo $!; wait"),
                policy).await().indefinitely();

        assertTrue(result.timedOut(), "The command should hit its configured timeout");
        assertFalse(result.stdoutSummary().isBlank(), "The child PID should be captured before timeout");

        long childPid = Long.parseLong(result.stdoutSummary().trim().lines().findFirst().orElseThrow());
        assertProcessEventuallyExits(childPid);
    }

    private static void assertProcessEventuallyExits(long pid) {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)
                && System.nanoTime() < deadline) {
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("Interrupted while waiting for child process termination");
            }
        }

        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false),
                "A completed command must not leave its background child running");
    }
}
