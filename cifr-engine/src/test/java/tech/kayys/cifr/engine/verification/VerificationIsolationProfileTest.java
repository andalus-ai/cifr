package tech.kayys.cifr.engine.verification;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VerificationIsolationProfileTest {

    @Test
    void untrustedProfileDoesNotSatisfyStrictRequirements() {
        assertFalse(VerificationIsolationProfile.untrusted()
                .satisfiesStrictVerificationRequirements());
    }

    @Test
    void everyRequiredControlMustBeEnforced() {
        VerificationIsolationProfile complete = profileWithOnlyMissingControl(-1);
        assertTrue(complete.satisfiesStrictVerificationRequirements());

        for (int missingControl = 0; missingControl < 16; missingControl++) {
            assertFalse(profileWithOnlyMissingControl(missingControl)
                            .satisfiesStrictVerificationRequirements(),
                    "Strict verification must reject missing control index " + missingControl);
        }
    }

    private static VerificationIsolationProfile profileWithOnlyMissingControl(int missing) {
        boolean[] controls = new boolean[16];
        java.util.Arrays.fill(controls, true);
        if (missing >= 0) {
            controls[missing] = false;
        }
        return new VerificationIsolationProfile(
                controls[0], controls[1], controls[2], controls[3],
                controls[4], controls[5], controls[6], controls[7],
                controls[8], controls[9], controls[10], controls[11],
                controls[12], controls[13], controls[14], controls[15]);
    }
}
