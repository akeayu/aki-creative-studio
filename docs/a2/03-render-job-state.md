# Render Job Lifecycle — A2 Design Draft

## States
**Created → Validating → Queued → Preparing → Rendering → Finalizing → Verifying → Succeeded**

Terminal alternatives: **Cancelled**, **Failed**, **Blocked**. A job may enter **Paused** only where the underlying pipeline can safely checkpoint and resume. Do not expose resumability when state cannot be reconstructed.

## State invariants
- A job has a stable ID, source project revision, render profile, output target, creation time and capability snapshot.
- State transitions are validated; terminal states cannot transition back to active.
- Cancellation is idempotent and releases owned resources.
- Partial output is not presented as a successful deliverable.
- A completed encode is not success until verification passes.
- Retry creates a new attempt linked to the original job; it does not overwrite evidence from a previous attempt.
- A project mutation after job submission does not silently change the job's input snapshot.

## Failure categories
Invalid project/dependency, unsupported codec/effect, insufficient storage, memory pressure, thermal interruption, GPU/device loss, decoder/encoder error, permission loss, cancellation, output validation failure and internal error.

## User-visible information
Show current phase, progress where measurable, output destination, estimated/actual resource pressure where reliable, warnings, failure reason and available recovery action. Never show fabricated percentage progress for phases without measurable work.

## Prototype tests
Cancel in every active phase; simulate process death; exhaust storage; remove source permission; force GPU context loss; corrupt partial output; change project after submission; verify terminal-state consistency and cleanup.
