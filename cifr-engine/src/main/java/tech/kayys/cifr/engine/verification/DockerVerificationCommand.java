package tech.kayys.cifr.engine.verification;

import tech.kayys.cifr.engine.orchestrator.policy.ExecutionBudget;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Builds defensive Docker CLI invocations for disposable verification snapshots.
 *
 * <p>These commands are not proof of isolation. Runtime/daemon attestation,
 * cancellation, cleanup and host policy must be validated separately.</p>
 */
public final class DockerVerificationCommand {
    private static final Pattern IMAGE_DIGEST = Pattern.compile(".+@sha256:[0-9a-f]{64}");
    private static final Pattern ENVIRONMENT_KEY = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern CONTAINER_NAME = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}");

    private DockerVerificationCommand() {
    }

    public static List<String> build(
            Config config, Path snapshotRoot, List<String> command,
            ExecutionBudget budget, Map<String, String> environment) {
        return buildBase(config, snapshotRoot, command, budget, environment, "run", null);
    }

    /** Creates a named container so timeout/cancellation can remove it daemon-side. */
    public static List<String> buildCreate(
            Config config, Path snapshotRoot, List<String> command,
            ExecutionBudget budget, Map<String, String> environment, String containerName) {
        if (containerName == null || !CONTAINER_NAME.matcher(containerName).matches()) {
            throw new IllegalArgumentException("Invalid Docker container name");
        }
        return buildBase(config, snapshotRoot, command, budget, environment, "create", containerName);
    }

    private static List<String> buildBase(
            Config config, Path snapshotRoot, List<String> command,
            ExecutionBudget budget, Map<String, String> environment,
            String operation, String containerName) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(snapshotRoot, "snapshotRoot");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(command, "command");

        if (!IMAGE_DIGEST.matcher(config.image()).matches()) {
            throw new IllegalArgumentException("Verification image must be pinned by sha256 digest");
        }
        if (command.isEmpty() || command.stream().anyMatch(value ->
                value == null || value.isBlank() || value.indexOf('\0') >= 0)) {
            throw new IllegalArgumentException("Verification command must contain valid arguments");
        }
        if (budget.timeout() == null || budget.timeout().isZero() || budget.timeout().isNegative()
                || budget.maxMemoryBytes() < 1 || budget.maxProcesses() < 1
                || budget.maxOutputBytes() < 1) {
            throw new IllegalArgumentException("Verification execution budget must be positive");
        }

        Path snapshot;
        try {
            snapshot = snapshotRoot.toRealPath();
        } catch (Exception error) {
            throw new IllegalArgumentException("Verification snapshot must exist", error);
        }
        if (!Files.isDirectory(snapshot, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(snapshot)) {
            throw new IllegalArgumentException("Verification snapshot must be a real directory");
        }

        Map<String, String> supplied = environment == null ? Map.of() : Map.copyOf(environment);
        for (Map.Entry<String, String> entry : supplied.entrySet()) {
            if (!ENVIRONMENT_KEY.matcher(entry.getKey()).matches()
                    || entry.getValue() == null || entry.getValue().indexOf('\0') >= 0) {
                throw new IllegalArgumentException("Invalid verification environment entry");
            }
            if (!config.allowedEnvironment().contains(entry.getKey())) {
                throw new IllegalArgumentException("Environment key is not allowlisted: " + entry.getKey());
            }
        }

        List<String> args = new ArrayList<>();
        args.add(config.dockerExecutable());
        args.add(operation);
        if ("run".equals(operation)) {
            args.add("--rm");
        } else {
            args.add("--name");
            args.add(containerName);
        }
        args.add("--pull=never");
        args.add("--network=none");
        args.add("--read-only");
        args.add("--cap-drop=ALL");
        args.add("--security-opt=no-new-privileges");
        args.add("--pids-limit=" + budget.maxProcesses());
        args.add("--memory=" + budget.maxMemoryBytes());
        args.add("--cpus=" + config.cpuLimit());
        args.add("--tmpfs");
        args.add("/tmp:rw,noexec,nosuid,nodev,size=" + config.tmpfsBytes());
        args.add("--mount");
        args.add("type=bind,src=" + snapshot + ",dst=/workspace,rw");
        args.add("--workdir=/workspace");
        supplied.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            args.add("--env");
            args.add(entry.getKey() + "=" + entry.getValue());
        });
        args.add(config.image());
        args.addAll(command);
        return List.copyOf(args);
    }

    public record Config(
            String dockerExecutable, String image, double cpuLimit,
            long tmpfsBytes, Set<String> allowedEnvironment) {
        public Config {
            if (dockerExecutable == null || dockerExecutable.isBlank()
                    || dockerExecutable.indexOf('\0') >= 0) {
                throw new IllegalArgumentException("dockerExecutable must not be blank");
            }
            if (image == null || !IMAGE_DIGEST.matcher(image).matches()) {
                throw new IllegalArgumentException("image must be pinned by sha256 digest");
            }
            if (!Double.isFinite(cpuLimit) || cpuLimit <= 0) {
                throw new IllegalArgumentException("cpuLimit must be positive and finite");
            }
            if (tmpfsBytes < 1) {
                throw new IllegalArgumentException("tmpfsBytes must be positive");
            }
            allowedEnvironment = allowedEnvironment == null ? Set.of() : Set.copyOf(allowedEnvironment);
            if (allowedEnvironment.stream().anyMatch(key ->
                    key == null || !ENVIRONMENT_KEY.matcher(key).matches())) {
                throw new IllegalArgumentException("allowedEnvironment contains an invalid key");
            }
        }
    }
}
