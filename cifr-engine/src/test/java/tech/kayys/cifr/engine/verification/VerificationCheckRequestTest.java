package tech.kayys.cifr.engine.verification;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class VerificationCheckRequestTest {

    private static final String FINGERPRINT = "a".repeat(64);

    @Test
    void acceptsCanonicalSha256WorkspaceFingerprint() {
        assertDoesNotThrow(() -> request(FINGERPRINT));
        assertDoesNotThrow(() -> request(FINGERPRINT.toUpperCase()));
    }

    @Test
    void rejectsMissingMalformedOrWrongLengthFingerprint() {
        assertThrows(IllegalArgumentException.class, () -> request(null));
        assertThrows(IllegalArgumentException.class, () -> request(""));
        assertThrows(IllegalArgumentException.class, () -> request("not-a-digest"));
        assertThrows(IllegalArgumentException.class, () -> request("a".repeat(63)));
        assertThrows(IllegalArgumentException.class, () -> request("g".repeat(64)));
    }

    private static VerificationCheckRequest request(String fingerprint) {
        return new VerificationCheckRequest(
                "task-1",
                "workspace-1",
                fingerprint,
                "check-1",
                "maven-test",
                List.of("mvn", "test"),
                Path.of("."),
                Map.of(),
                null);
    }
}
