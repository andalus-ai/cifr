# Strict verification backend architecture

**Status: architecture and implementation contract; no container backend is production-ready yet.**

This design keeps repository-controlled build scripts and tests behind Cifr's own strict verification boundary. It does not make Andalus, MCP, or a particular container vendor a required dependency of Cifr.

## Ownership and module boundary

- `cifr-core` owns the stable `IsolatedVerificationBackend`, request/result contracts, and strict isolation capability profile.
- `cifr-engine` owns task policy, backend selection, workspace snapshot orchestration, evidence validation, and fail-closed behavior.
- A future Cifr-owned optional module, `cifr-sandbox-docker`, owns Docker Engine integration and runtime-specific configuration. It must not be implemented inside an Andalus package or depend on an Andalus sandbox artifact.
- `cifr-standalone` may opt into that provider through an explicit Maven profile. A default Cifr installation remains usable without Docker libraries or a Docker daemon.
- The container transport/client is an implementation detail of the optional adapter. It must not leak into core request/result types.

The provider must be registered through CDI only when the optional module is present. Absence of the provider is a normal supported state; strict verification then refuses repository-controlled execution.

## Execution lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant Caller
    participant Engine as IsolatedVerificationService
    participant Snapshot as VerificationWorkspaceSnapshot
    participant Backend as Cifr Docker Backend
    participant Runtime as Container Runtime
    participant Evidence as Evidence Validator

    Caller->>Engine: execute(VerificationCheckRequest)
    Engine->>Engine: select exactly one strict backend
    alt no eligible or ambiguous backend
        Engine-->>Caller: fail closed
    else exactly one eligible backend
        Engine->>Snapshot: create bounded, symlink-free copy
        Snapshot-->>Engine: disposable snapshot + SHA-256 digest
        Engine->>Backend: execute(request, snapshot)
        Backend->>Runtime: inspect daemon, image and capabilities
        Runtime-->>Backend: verified runtime configuration
        Backend->>Runtime: create isolated container
        Runtime-->>Backend: container identity
        Backend->>Runtime: execute command with bounded output
        Runtime-->>Backend: exit status and output
        Backend->>Runtime: stop/remove container
        Backend->>Snapshot: cleanup staged workspace
        Backend-->>Engine: execution result + provenance
        Engine->>Evidence: bind evidence to request fingerprint
        Evidence-->>Engine: validated result
        Engine-->>Caller: result
    end
```

Cleanup must run on success, failure, timeout and cancellation. The backend must also define a daemon-side orphan cleanup strategy for abrupt JVM/process termination. `--rm` or an equivalent auto-remove option alone is not proof that a still-running container is terminated when the Cifr process crashes.

## Optional Docker adapter foundation

The optional `cifr-sandbox-docker` module is activated only with the Maven profile
`-Pdocker-verification`; it is not part of the default reactor. It currently
contains validated configuration and runtime-preflight contracts only. It has
no Docker client, no daemon transport, no CDI backend implementation, and
cannot execute a verification command.

The configuration rejects mutable image tags, non-digest image references,
implicit or credential-bearing daemon endpoints, root execution identities,
non-positive resource limits, inherited environment semantics, and omission
of mandatory network/filesystem/privilege restrictions. The preflight result
is a conservative gate: any unsupported capability or reported issue prevents
backend construction. It is not evidence that a real daemon has been inspected;
only a concrete runtime inspector may produce trustworthy results.

The next implementation stage must add a Docker Engine adapter and adversarial
integration tests, then prove the complete per-container policy. Until then,
the module must not register an `IsolatedVerificationBackend` or advertise
any strict isolation profile. The absence of a backend remains the expected,
safe behavior.

## Required runtime controls

The backend may report a strict capability only after verifying that the runtime will enforce it for the specific container being created.

| Capability | Required enforcement |
|---|---|
| Dedicated execution identity | Non-root, dedicated numeric UID/GID; no privileged mode |
| Host credentials isolated | No host home, SSH agent, cloud credentials, Docker socket, or ambient secret mounts |
| Filesystem namespace | Container filesystem namespace with no host mounts except the staged workspace and explicitly bounded temporary storage |
| Read-only base filesystem | Read-only container root filesystem |
| Workspace write boundary | Only the disposable staged workspace is writable; no live user workspace mount |
| Network disabled | Runtime-level network isolation, not merely an empty environment |
| Memory / CPU / process limits | Hard cgroup/runtime limits verified before start |
| Disk limit | Enforced writable-layer and temporary-storage quota; unsupported storage drivers fail closed |
| Process-tree termination | Runtime-level stop/kill of the complete container workload |
| Environment allowlist | Construct environment from an explicit allowlist; never inherit the Cifr process environment |
| Output limit | Bounded stdout/stderr capture while continuing to drain both streams |
| Timeout | Monotonic deadline plus runtime-side container termination |
| Pinned runtime image | Immutable image digest, not a mutable tag; verify image identity before launch |
| Crash cleanup | Daemon-side lease/TTL or supervisor that removes orphaned containers after Cifr dies |

A runtime that cannot enforce disk quotas or orphan cleanup must report those capabilities as false. The strict service will reject it. Do not weaken the strict profile to accommodate a runtime.

## Workspace and evidence binding

`VerificationWorkspaceSnapshot` creates a disposable copy, excludes `.git`, rejects symbolic links and enforces file-count and byte limits. It now exposes a lowercase SHA-256 digest of the staged tree. Canonicalization is deterministic: entries are sorted by normalized relative path; each entry contributes its type and length-prefixed UTF-8 path; files additionally contribute their byte length and contents; empty directories are included; the root directory and `.git` metadata are excluded. The digest therefore identifies the bytes and paths actually staged, rather than relying on metadata from the live workspace.

`VerificationCheckRequest` now rejects a missing or malformed `workspaceFingerprint` at construction time: it must be exactly 64 hexadecimal characters. `VerificationWorkspaceSnapshot.requireFingerprint(expected)` then provides the second, content-bound check before runtime creation: the expected value must be a 64-character SHA-256 hex digest and must equal the staged-tree digest (hex case-insensitively). A malformed or mismatched value aborts before container creation. The verification SPI's `workspaceFingerprint` is therefore defined as this staged-tree SHA-256 identity. Do not substitute `WorkspaceFingerprint` from the repository index (a tuple of repository/index/configuration hashes) or `ContextFingerprint` (an inference-context cache key); those serve different domains. The request constructor enforces digest shape; the backend must still invoke `requireFingerprint` against the actual staged snapshot before creating a runtime workload. Every trusted request producer must compute the digest from the exact staged bytes, not from an index revision, Git commit label, or caller-provided placeholder. Evidence must contain the exact task, workspace, fingerprint, check, verifier, command, exit status and execution interval.

The backend must not claim a pass based only on a zero exit code if snapshot identity, image identity, runtime controls, or cleanup are uncertain.

## Failure and cancellation semantics

- Runtime unavailable, wrong daemon, missing image, mutable image tag, unsupported storage quota, or missing isolation feature: fail before executing repository code.
- Container creation failure: remove any partially created container and return an error.
- Timeout/cancellation: request graceful stop, force-kill after a short bounded grace period, verify termination, then remove the container and snapshot.
- Output overflow: continue draining streams, terminate the workload, and report a resource-limit failure.
- Evidence mismatch or missing provenance: reject the result; never convert it to success.
- Cleanup failure: report an infrastructure/security failure and retain a correlated orphan identifier for operator cleanup. Do not report a successful verification.

## Delivery gates

1. Add the optional Cifr-owned Docker provider module and explicit runtime configuration.
2. Implement runtime preflight and immutable image verification.
3. Ensure all trusted request producers supply the staged-tree SHA-256 as `workspaceFingerprint`; require each backend to call `requireFingerprint` before container creation.
4. Implement container create/execute/stop/remove with bounded output and cancellation.
5. Implement daemon-side orphan cleanup and prove it with a process-crash integration test.
6. Add adversarial integration tests for filesystem, network, credentials, resource limits, symlink escapes, timeout, cancellation and cleanup.
7. Enable the provider in a standalone deployment only after all 16 strict profile capabilities are demonstrated in CI.

Until every gate passes, `IsolatedVerificationService` must remain fail-closed. The local `ProcessBuilder` runner remains a convenience adapter and is not a substitute.
