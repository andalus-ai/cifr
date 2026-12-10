# Completion and verification evidence

## Purpose

Cifr must distinguish an agent's narrative claim from a change that the runtime can prove. Model output, strategy success, a non-empty patch proposal, and the absence of a reported error are not completion evidence.

## Current default behavior

The default path is deliberately fail-closed:

- `DefaultTaskAgent` records strategy output as `UNVERIFIED`; it does not assert that a change was applied.
- `DefaultCompletionGate` rejects completion until an evidence-backed completion policy is configured.
- `DefaultCompletionEvaluator` rejects completion when the goal contract or runtime state is missing, when there are no success criteria, or when criterion-specific evidence evaluation is not configured.
- Repair exhaustion transitions to `FAILED`, not back into an unbounded re-planning cycle.
- Verification without an execution-backed provider is a failed/unverified result, not a passing result.

This means a default Cifr installation may finish work in an unverified state. That is intentional and safer than reporting success without proof.

## Required evidence model

A future production completion evaluator must validate each mandatory `SuccessCriterion` independently. Evidence must be:

1. **Typed** — identifies what was checked (for example compilation, test suite, lint, security policy, or a specific file mutation).
2. **Execution-bound** — linked to the task, execution, workspace identity and exact workspace revision/snapshot.
3. **Fresh** — generated after the mutation it is intended to validate.
4. **Authentic** — produced by a trusted verifier or mutation subsystem, not copied from model-generated prose.
5. **Inspectable** — includes the verifier/check identity, command or policy version, result, timestamps, and bounded diagnostics/artifact references.
6. **Policy-compatible** — satisfies the task's required checks, scope, budgets and approval requirements.

A criterion is satisfied only by evidence whose type and scope match that criterion. A successful unrelated check cannot satisfy it. Missing, stale, malformed, contradictory or untrusted evidence is a failure to establish completion.

## Lifecycle invariants

- A strategy response is not proof of mutation.
- A mutation claim is not proof that the expected workspace state exists.
- A successful mutation is not proof that compilation, tests, lint or security checks pass.
- A verifier's result is not reusable after the workspace revision changes.
- Review and evaluation phases must not auto-pass merely because their handlers ran.
- Retry limits and cancellation must lead to explicit terminal outcomes.
- Only the canonical lifecycle may emit a successful terminal result; fallback state graphs must not transition to `COMPLETED` without the same completion contract.

## Completion sequence

```mermaid
sequenceDiagram
    participant Agent as Coding strategy
    participant Runtime as Cifr task runtime
    participant Mutator as Authorized mutation service
    participant Verifier as Trusted verifier
    participant Gate as Completion evaluator

    Agent->>Runtime: Strategy response (UNVERIFIED)
    Runtime->>Mutator: Proposed edits + task/workspace scope
    Mutator->>Mutator: Authorize, validate and apply
    Mutator-->>Runtime: Mutation receipt + resulting revision
    Runtime->>Verifier: Verify exact resulting revision
    Verifier-->>Runtime: Typed execution-bound evidence
    Runtime->>Gate: Goal contract + evidence set
    Gate->>Gate: Evaluate every mandatory criterion
    alt All criteria satisfied
        Gate-->>Runtime: COMPLETED + evidence references
    else Any criterion missing or failed
        Gate-->>Runtime: NOT COMPLETED + diagnostics
    end
```

## Implementation boundary

The current changes establish safe defaults, not the complete evidence platform. Cifr still needs:

- A canonical typed evidence schema and durable evidence store.
- Criterion-specific evaluators for `TEST_PASS`, `COMPILATION_CLEAN`, `LINT_CLEAN`, `SECURITY_GATE_PASSED`, `FILE_MUTATED` and `CUSTOM_CHECK`.
- A single lifecycle orchestrator that binds mutation, verification, review, retry and cancellation evidence.
- End-to-end tests proving that a successful result cannot be emitted with missing, stale, mismatched or fabricated evidence.

Until those exist, completion remains denied by the default evaluator and completion gate.
