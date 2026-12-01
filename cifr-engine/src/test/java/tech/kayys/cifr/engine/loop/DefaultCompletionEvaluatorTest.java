package tech.kayys.cifr.engine.loop;

import org.junit.jupiter.api.Test;
import tech.kayys.cifr.engine.contract.CriterionType;
import tech.kayys.cifr.engine.contract.GoalContract;
import tech.kayys.cifr.engine.contract.SuccessCriterion;
import tech.kayys.cifr.engine.runtime.state.RuntimeState;
import tech.kayys.cifr.engine.task.TaskId;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultCompletionEvaluatorTest {

    private final DefaultCompletionEvaluator evaluator = new DefaultCompletionEvaluator();

    @Test
    void rejectsMissingGoalContract() {
        assertFalse(evaluator.evaluate(null, RuntimeState.empty(TaskId.of("task-1"))).isCompleted());
    }

    @Test
    void rejectsMissingRuntimeState() {
        GoalContract contract = GoalContract.of("Compile project", List.of(
                SuccessCriterion.mandatory("compile", CriterionType.COMPILATION_CLEAN, "Compilation must pass")
        ), List.of());

        assertFalse(evaluator.evaluate(contract, null).isCompleted());
    }

    @Test
    void rejectsContractWithoutSuccessCriteria() {
        GoalContract contract = GoalContract.of("Make a change", List.of(), List.of());

        assertFalse(evaluator.evaluate(contract, RuntimeState.empty(TaskId.of("task-1"))).isCompleted());
    }

    @Test
    void doesNotTreatAbsenceOfExecutionFailuresAsEvidenceOfSuccess() {
        GoalContract contract = GoalContract.of("Compile project", List.of(
                SuccessCriterion.mandatory("compile", CriterionType.COMPILATION_CLEAN, "Compilation must pass")
        ), List.of());

        CompletionResult result = evaluator.evaluate(contract, RuntimeState.empty(TaskId.of("task-1")));

        assertFalse(result.isCompleted());
        assertTrue(result.summary().contains("criterion-specific evidence evaluation is not configured"));
    }

    @Test
    void rejectsContractsWithOnlyOptionalCriteria() {
        GoalContract contract = GoalContract.of("Review code", List.of(
                SuccessCriterion.optional("review", CriterionType.CUSTOM_CHECK, "Review should be considered")
        ), List.of());

        assertFalse(evaluator.evaluate(contract, RuntimeState.empty(TaskId.of("task-1"))).isCompleted());
    }
}
