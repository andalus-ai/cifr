package tech.kayys.cifr.engine.verification;

/**
 * Declared guarantees of a verification execution backend.
 *
 * <p>These flags describe controls the backend claims to enforce, not controls
 * that Cifr itself can infer from a successful process exit. A backend must
 * report false for any control it cannot guarantee. The strict profile is
 * deliberately aligned with the security release gate: adding a required
 * control here prevents an older or partially isolated backend from becoming
 * eligible by accident.</p>
 */
public record VerificationIsolationProfile(
        boolean dedicatedExecutionIdentity,
        boolean hostCredentialsIsolated,
        boolean filesystemNamespace,
        boolean readOnlyBaseFilesystem,
        boolean workspaceWriteBoundary,
        boolean networkDisabled,
        boolean memoryLimitEnforced,
        boolean cpuLimitEnforced,
        boolean processLimitEnforced,
        boolean diskLimitEnforced,
        boolean processTreeTermination,
        boolean environmentAllowlist,
        boolean outputLimitEnforced,
        boolean timeoutEnforced,
        boolean pinnedRuntimeImage,
        boolean cleanupOnCrash) {

    /** Conservative production baseline required before running repository code. */
    public boolean satisfiesStrictVerificationRequirements() {
        return dedicatedExecutionIdentity
                && hostCredentialsIsolated
                && filesystemNamespace
                && readOnlyBaseFilesystem
                && workspaceWriteBoundary
                && networkDisabled
                && memoryLimitEnforced
                && cpuLimitEnforced
                && processLimitEnforced
                && diskLimitEnforced
                && processTreeTermination
                && environmentAllowlist
                && outputLimitEnforced
                && timeoutEnforced
                && pinnedRuntimeImage
                && cleanupOnCrash;
    }

    public static VerificationIsolationProfile untrusted() {
        return new VerificationIsolationProfile(
                false, false, false, false,
                false, false, false, false,
                false, false, false, false,
                false, false, false, false);
    }
}
