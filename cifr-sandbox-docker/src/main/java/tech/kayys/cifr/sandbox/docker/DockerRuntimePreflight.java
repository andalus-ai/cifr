package tech.kayys.cifr.sandbox.docker;

/**
 * Runtime-specific preflight boundary. Implementations must inspect the
 * selected daemon and image and return verified facts, not configuration
 * echoes. No implementation is supplied until those checks can be performed.
 */
public interface DockerRuntimePreflight {

    DockerRuntimePreflightResult inspect(DockerVerificationConfig config);
}
