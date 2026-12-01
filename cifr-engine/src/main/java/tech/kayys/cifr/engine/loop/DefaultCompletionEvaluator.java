package tech.kayys.cifr.engine.loop;

import jakarta.enterprise.context.ApplicationScoped;
import tech.kayys.cifr.engine.contract.GoalContract;
import tech.kayys.cifr.engine.runtime.state.RuntimeState;

/**
 * Fail-closed default completion evaluator.
 *
 * <p>The runtime currently has no criterion-specific evidence evaluators.
 * Consequently this implementation never converts absence of a failure into
 * proof of success. Install an evaluator that validates each mandatory
 * criterion against typed, execution-bound evidence before allowing completion.</p>
 */
@ApplicationScoped
public class DefaultCompletionEvaluator implements CompletionEvaluator {

    @Override
    public CompletionResult evaluate(GoalContract contract, RuntimeState state) {
        if (contract == null) {
            return CompletionResult.notCompleted("A goal contract is required to evaluate completion.");
        }

        if (state == null) {
            return CompletionResult.notCompleted("Runtime state is not initialized.");
        }

        if (contract.successCriteria().isEmpty()) {
            return CompletionResult.notCompleted("Completion cannot be established: the goal contract has no success criteria.");
        }

        boolean hasMandatoryCriterion = contract.successCriteria().stream()
                .anyMatch(criterion -> criterion.isMandatory());
        if (!hasMandatoryCriterion) {
            return CompletionResult.notCompleted("Completion cannot be established: the goal contract has no mandatory success criteria.");
        }

        return CompletionResult.notCompleted(
                "Completion cannot be established: criterion-specific evidence evaluation is not configured. "
                + "Mandatory criteria must be checked individually against execution-bound evidence.");
    }
}
