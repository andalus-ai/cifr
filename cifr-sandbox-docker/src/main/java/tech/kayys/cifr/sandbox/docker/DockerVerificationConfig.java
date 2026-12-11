package tech.kayys.cifr.sandbox.docker;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * Validated security configuration for a future Docker verification backend.
 *
 * <p>This type does not connect to Docker or prove that the daemon enforces
 * these settings. Runtime inspection and per-container verification remain
 * mandatory before a backend may advertise strict isolation.</p>
 */
public record DockerVerificationConfig(
        URI daemonEndpoint,
        DockerImageReference image,
        int executionUid,
        int executionGid,
        long memoryLimitBytes,
        long cpuQuotaMicros,
        long cpuPeriodMicros,
        int processLimit,
        long writableDiskLimitBytes,
        long outputLimitBytes,
        Duration timeout,
        Set<String> environmentAllowlist,
        boolean networkDisabled,
        boolean readOnlyRootFilesystem,
        boolean noNewPrivileges,
        Set<String> capabilitiesToDrop) {

    public DockerVerificationConfig {
        validateEndpoint(daemonEndpoint);
        Objects.requireNonNull(image, "image");
        if (executionUid <= 0 || executionGid <= 0) {
            throw new IllegalArgumentException("execution UID and GID must be non-root positive numeric identities");
        }
        requirePositive(memoryLimitBytes, "memoryLimitBytes");
        requirePositive(cpuQuotaMicros, "cpuQuotaMicros");
        requirePositive(cpuPeriodMicros, "cpuPeriodMicros");
        requirePositive(processLimit, "processLimit");
        requirePositive(writableDiskLimitBytes, "writableDiskLimitBytes");
        requirePositive(outputLimitBytes, "outputLimitBytes");
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        environmentAllowlist = Set.copyOf(Objects.requireNonNull(environmentAllowlist, "environmentAllowlist"));
        if (environmentAllowlist.stream().anyMatch(name -> name == null || !name.matches("[A-Z_][A-Z0-9_]*"))) {
            throw new IllegalArgumentException("environment allowlist contains an invalid variable name");
        }
        if (!networkDisabled || !readOnlyRootFilesystem || !noNewPrivileges) {
            throw new IllegalArgumentException(
                    "network isolation, read-only root filesystem and no-new-privileges are mandatory");
        }
        capabilitiesToDrop = Set.copyOf(Objects.requireNonNull(capabilitiesToDrop, "capabilitiesToDrop"));
        if (!capabilitiesToDrop.contains("ALL")) {
            throw new IllegalArgumentException("all Linux capabilities must be dropped");
        }
    }

    private static void validateEndpoint(URI endpoint) {
        Objects.requireNonNull(endpoint, "daemonEndpoint");
        String scheme = endpoint.getScheme();
        if (endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new IllegalArgumentException("Docker daemon endpoint must not contain credentials, query or fragment");
        }
        if ("unix".equalsIgnoreCase(scheme)) {
            if (endpoint.getPath() == null || !endpoint.getPath().startsWith("/")) {
                throw new IllegalArgumentException("unix Docker endpoint must use an absolute socket path");
            }
            return;
        }
        if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                && endpoint.getHost() != null) {
            return;
        }
        throw new IllegalArgumentException("Docker daemon endpoint must be an explicit unix, http or https URI");
    }

    private static void requirePositive(long value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
