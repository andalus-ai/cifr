package tech.kayys.cifr.sandbox.docker;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DockerVerificationConfigTest {

    private static final DockerImageReference IMAGE =
            new DockerImageReference("registry.example/cifr/verify@sha256:" + "a".repeat(64));

    @Test
    void acceptsExplicitPinnedAndRestrictedConfiguration() {
        assertDoesNotThrow(() -> config(
                URI.create("unix:///var/run/docker.sock"),
                IMAGE,
                true,
                true,
                true,
                Set.of("ALL")));
    }

    @Test
    void rejectsMutableImageTagsAndMalformedDigests() {
        assertThrows(IllegalArgumentException.class,
                () -> new DockerImageReference("registry.example/cifr/verify:latest"));
        assertThrows(IllegalArgumentException.class,
                () -> new DockerImageReference("registry.example/cifr/verify@sha256:abcd"));
    }

    @Test
    void rejectsImplicitOrCredentialBearingDaemonEndpoints() {
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("http://user:secret@localhost:2375"), IMAGE, true, true, true, Set.of("ALL")));
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("localhost:2375"), IMAGE, true, true, true, Set.of("ALL")));
    }

    @Test
    void rejectsRootIdentityAndMissingMandatoryIsolationFlags() {
        assertThrows(IllegalArgumentException.class, () -> new DockerVerificationConfig(
                URI.create("unix:///var/run/docker.sock"), IMAGE, 0, 1000,
                512L * 1024 * 1024, 50000, 100000, 128, 1024L * 1024 * 1024,
                1024 * 1024, Duration.ofMinutes(5), Set.of(), true, true, true, Set.of("ALL")));
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("unix:///var/run/docker.sock"), IMAGE, false, true, true, Set.of("ALL")));
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("unix:///var/run/docker.sock"), IMAGE, true, false, true, Set.of("ALL")));
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("unix:///var/run/docker.sock"), IMAGE, true, true, false, Set.of("ALL")));
        assertThrows(IllegalArgumentException.class, () -> config(
                URI.create("unix:///var/run/docker.sock"), IMAGE, true, true, true, Set.of("NET_ADMIN")));
    }

    @Test
    void preflightCannotProceedWhenAnyRequiredRuntimeFactIsMissing() {
        DockerRuntimePreflightResult complete = new DockerRuntimePreflightResult(
                true, true, true, true, true, true, true, true, true, true, true, Set.of());
        assertTrue(complete.mayProceedToBackendConstruction());

        DockerRuntimePreflightResult noDiskQuota = new DockerRuntimePreflightResult(
                true, true, true, true, true, true, false, true, true, true, true, Set.of());
        assertFalse(noDiskQuota.mayProceedToBackendConstruction());

        DockerRuntimePreflightResult withWarnings = new DockerRuntimePreflightResult(
                true, true, true, true, true, true, true, true, true, true, true, java.util.List.of("daemon warning"));
        assertFalse(withWarnings.mayProceedToBackendConstruction());
    }

    private static DockerVerificationConfig config(
            URI endpoint,
            DockerImageReference image,
            boolean networkDisabled,
            boolean readOnly,
            boolean noNewPrivileges,
            Set<String> capabilitiesToDrop) {
        return new DockerVerificationConfig(
                endpoint, image, 10001, 10001,
                512L * 1024 * 1024, 50000, 100000, 128,
                1024L * 1024 * 1024, 1024 * 1024,
                Duration.ofMinutes(5), Set.of("PATH", "LANG"),
                networkDisabled, readOnly, noNewPrivileges, capabilitiesToDrop);
    }
}
