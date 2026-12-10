package tech.kayys.cifr.engine.gate;

/**
 * Describes what an execution strategy reports having done.
 *
 * <p>Claims are descriptive only; they are not verification evidence and must
 * never be used as a substitute for an evidence-backed completion decision.</p>
 */
public enum CompletionClaim {
    UNVERIFIED,
    INFORMATION_FOUND,
    CHANGE_APPLIED,
    TEST_ADDED,
    VERIFICATION_PASSED,
    REVIEW_COMPLETED
}
