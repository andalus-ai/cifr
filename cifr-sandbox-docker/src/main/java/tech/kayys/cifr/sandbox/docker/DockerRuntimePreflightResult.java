package tech.kayys.cifr.sandbox.docker;

import java.util.List;

/**
 * Evidence from daemon-side inspection. An empty issue list is necessary but
 * not sufficient to make a backend eligible: all sixteen strict controls
 * still need per-workload enforcement evidence.
 */
public record DockerRuntimePreflightResult(
        boolean daemonReachable,
        boolean imageDigestVerified,
        boolean rootlessOrDedicatedIdentitySupported,
        boolean memoryLimitSupported,
        boolean cpuLimitSupported,
        boolean processLimitSupported,
        boolean diskLimitSupported,
        boolean networkIsolationSupported,
        boolean readOnlyRootFilesystemSupported,
        boolean noNewPrivilegesSupported,
        boolean orphanCleanupSupported,
        List<String> issues) {

    public DockerRuntimePreflightResult {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public boolean mayProceedToBackendConstruction() {
        return daemonReachable
                && imageDigestVerified
                && rootlessOrDedicatedIdentitySupported
                && memoryLimitSupported
                && cpuLimitSupported
                && processLimitSupported
                && diskLimitSupported
                && networkIsolationSupported
                && readOnlyRootFilesystemSupported
                && noNewPrivilegesSupported
                && orphanCleanupSupported
                && issues.isEmpty();
    }
}
