package tech.kayys.cifr.engine.verification;

import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.kayys.cifr.engine.exec.intelligence.ProcessResult;
import tech.kayys.cifr.engine.exec.intelligence.ProcessRunner;
import tech.kayys.cifr.engine.exec.intelligence.ProcessSpec;
import tech.kayys.cifr.engine.exec.intelligence.ProcessStatus;
import tech.kayys.cifr.engine.orchestrator.policy.ExecutionBudget;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns the create/start/force-remove lifecycle for a named Docker verification
 * container. This class does not claim a strict isolation profile: the daemon,
 * host and runtime must be independently attested before this can become an
 * IsolatedVerificationBackend.
 */
@ApplicationScoped
public class DockerVerificationExecutor {

    private static final ExecutionBudget CONTROL_BUDGET =
            new ExecutionBudget(Duration.ofSeconds(15), 16 * 1024, 128 * 1024 * 1024L, 2);

    private final ProcessRunner processRunner;
    private final ConcurrentHashMap<String, ActiveExecution> active = new ConcurrentHashMap<>();

    @Inject
    public DockerVerificationExecutor(ProcessRunner processRunner) {
        this.processRunner = processRunner;
    }

    public Uni<ProcessResult> execute(
            String executionId,
            DockerVerificationCommand.Config config,
            Path snapshotRoot,
            List<String> command,
            ExecutionBudget budget,
            Map<String, String> environment) {
        if (executionId == null || executionId.isBlank()) {
            return Uni.createFrom().failure(new IllegalArgumentException("executionId must not be blank"));
        }
        ActiveExecution state = new ActiveExecution("cifr-verification-" + UUID.randomUUID(),
                executionId + "-docker-start", config.dockerExecutable());
        if (active.putIfAbsent(executionId, state) != null) {
            return Uni.createFrom().failure(
                    new IllegalStateException("Verification execution ID is already active"));
        }

        final List<String> createCommand;
        try {
            createCommand = DockerVerificationCommand.buildCreate(
                    config, snapshotRoot, command, budget, environment, state.containerName);
        } catch (RuntimeException invalidRequest) {
            active.remove(executionId, state);
            return Uni.createFrom().failure(invalidRequest);
        }

        ProcessSpec create = new ProcessSpec(createCommand, null, Map.of(), CONTROL_BUDGET,
                executionId + "-docker-create");

        Uni<ProcessResult> operation = processRunner.execute(create)
                .onItem().transformToUni(created -> {
                    if (!created.isSuccess()) {
                        return Uni.createFrom().item(created);
                    }
                    if (state.cancelled) {
                        return Uni.createFrom().item(cancelledResult());
                    }
                    ProcessSpec start = new ProcessSpec(
                            List.of(state.dockerExecutable, "start", "--attach", state.containerName),
                            null, Map.of(), budget, state.startProcessId);
                    return processRunner.execute(start);
                });

        return operation
                .eventually(() -> cleanup(state.dockerExecutable, state.containerName)
                        .onItem().ignore().andContinueWithNull()
                        .onFailure().recoverWithNull())
                .onItem().invoke(ignored -> active.remove(executionId, state))
                .onFailure().invoke(ignored -> active.remove(executionId, state));
    }

    /**
     * Marks the execution cancelled, interrupts the attached Docker client if
     * present, and asks the daemon to force-remove the named container. The
     * execute path performs a second cleanup after its create/start chain ends,
     * covering cancellation races while the container is being created.
     */
    public Uni<Void> cancel(String executionId) {
        ActiveExecution state = active.get(executionId);
        if (state == null) {
            return Uni.createFrom().voidItem();
        }
        state.cancelled = true;
        return processRunner.cancel(state.startProcessId)
                .chain(() -> cleanup(state.dockerExecutable, state.containerName)
                        .onItem().ignore().andContinueWithNull()
                        .onFailure().recoverWithNull());
    }

    private Uni<ProcessResult> cleanup(String dockerExecutable, String containerName) {
        ProcessSpec remove = new ProcessSpec(
                List.of(dockerExecutable, "rm", "--force", containerName),
                null, Map.of(), CONTROL_BUDGET, "cifr-cleanup-" + UUID.randomUUID());
        return processRunner.execute(remove);
    }

    private static ProcessResult cancelledResult() {
        return new ProcessResult(-1, Duration.ZERO, ProcessStatus.CANCELLED,
                "", "Verification cancelled before container start", null);
    }

    private static final class ActiveExecution {
        private final String containerName;
        private final String startProcessId;
        private final String dockerExecutable;
        private volatile boolean cancelled;

        private ActiveExecution(String containerName, String startProcessId, String dockerExecutable) {
            this.containerName = containerName;
            this.startProcessId = startProcessId;
            this.dockerExecutable = dockerExecutable;
        }
    }
}
