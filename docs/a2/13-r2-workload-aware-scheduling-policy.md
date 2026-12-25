# A2 R2 Workload-Aware Render Scheduling Policy

**Status:** Deterministic JVM policy prototype; not a real-time Android scheduler or device performance qualification.  
**Parent baseline:** PR #8, R3 canonical contract head `03d5c8fdd04a4fbb541580d775b0f956e0e21db0`.  
**Gate:** R2 — workload-aware scheduling, latency protection and starvation bounds.

## 1. Policy objectives

R2 distinguishes three workload classes:

- `INTERACTIVE_PREVIEW`: user-driven scrubbing, seeking and preview updates.
- `BACKGROUND_PREVIEW`: non-interactive proxy, thumbnail or background preview work.
- `FINAL_EXPORT`: explicit final render/export work.

The scheduler must protect interactive capacity without allowing background or export work to starve indefinitely. Admission decisions must be deterministic for identical queue state, resource state and policy configuration. Every admission remains subject to the R1 checked resource budgets and explicit lease ownership.

## 2. Implemented deterministic policy

The JVM prototype implements these rules:

1. **Interactive reservation:** by default, one concurrent-job slot is reserved from non-interactive admission when the configured job budget has at least two slots. A one-slot device profile automatically has no reserved slot so non-interactive work remains possible.
2. **Interactive preference:** eligible interactive preview work is selected ahead of background/export work until the configured consecutive-interactive admission burst is reached.
3. **Bounded interactive burst:** default maximum is three consecutive interactive admissions while eligible non-interactive work is waiting. If no non-interactive request is currently resource-feasible, the scheduler may use otherwise-idle capacity for interactive work rather than leaving the device idle.
4. **Background/export service:** after the interactive burst, the scheduler alternates the preferred non-interactive class between background preview and final export. If the preferred class has no feasible request, the other class may proceed.
5. **Bounded same-class bypass:** a later request may pass an infeasible earlier request in the same class at most twice by default. Once the bypass limit is reached, that class waits for its head request to become feasible or be cancelled.
6. **No arrival bypass:** a new request is first added to the bounded queue whenever older work is already queued. The scheduler, not the submit call, chooses the next request.
7. **Capacity and queue bounds:** impossible requests are rejected; queue saturation returns an explicit rejection; all admitted requests consume checked R1 leases; queued cancellation remains supported.
8. **Deterministic tie-breaking:** insertion order is preserved within each workload class; class preference and alternation are explicit state.

Policy defaults are configurable and test-injectable. The scheduler does not use wall-clock time, speculative deadlines or nondeterministic thread scheduling to decide priority.

## 3. Deterministic test matrix

The test suite covers:

- interactive reserved-slot protection when exports saturate non-interactive capacity;
- interactive preference over waiting exports;
- bounded interactive burst followed by non-interactive service;
- background/export alternation;
- bounded same-class bypass and eventual head-of-class service;
- no new-arrival direct admission ahead of queued work;
- queue bounds, impossible request rejection, cancellation, lease correctness and R1 overflow-safe resource accounting.

Tests use deterministic resource budgets and explicit policy settings. They validate policy decisions and state invariants, not elapsed-time service guarantees.

## 4. Limits and explicit non-claims

This is a deterministic admission-policy contract, not a real-time scheduler. It does not measure or guarantee:

- input-to-present latency, preview FPS, dropped frames or seek response;
- queue wait in milliseconds, P95/P99 latency or export completion time;
- actual memory, decoder/encoder, GPU, audio or AI resource consumption;
- thermal throttling, battery impact, OS scheduling or driver behavior;
- preemption, interruption of active exports, codec cleanup or GPU context recovery.

The policy has no wall-clock deadline or age-based promotion. Bounded admission counts prevent unlimited same-class overtaking, but they do not prove a time-based starvation bound if a running workload never releases resources. Resource estimates remain caller-supplied and R1's device-measurement limitations still apply.

## 5. Device qualification obligations

The R2 device gate remains open until physical-device evidence demonstrates the thresholds in the A2 Rendering Qualification Specification, including:

- interactive admission decision P95 ≤ 250 ms when a feasible reservation exists;
- explicit degraded/blocked response P95 ≤ 100 ms when no reservation is feasible;
- interactive input-to-present P95 ≤ 100 ms and P99 ≤ 200 ms under the qualified mixed workload;
- no interactive request waits more than 2 seconds without an explicit status/degraded response;
- background preview maximum wait ≤ 30 seconds and final export maximum wait ≤ 120 seconds for the bounded test profile;
- deterministic policy traces, queue wait distributions, starvation counters and overload outcomes;
- safe cancellation and R1 lease/resource cleanup under contention.

These remain proposed qualification thresholds, not measured results or product promises. Instrumentation and physical-device tests are future work.

## 6. Scope boundary

No Android scheduler, MediaCodec/GPU/audio/AI adapter, priority preemption, real-time guarantee, APK, device test, merge, deployment, release or production operation is implemented or authorized by this prototype. R4–R7 remain independent gates.
