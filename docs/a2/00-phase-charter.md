# A2 — Technical Design & Feasibility Charter

**Status:** In progress · **Baseline:** A1 commit 1b5ba6da15e2f3393d59ec8bb1b731c475edd06d

## Objective
Turn the A1 product scope into evidence-backed architecture decisions. A2 is not a feature-complete app phase. It establishes stable contracts and prototypes the highest-risk paths before broad implementation.

## Workstreams and outputs
1. **Document model:** UCD v0.1 schema, timebase, stable identity, validation, migration and transactional save/recovery prototype.
2. **Timeline:** clip/layer operations, nested sequences, undo/redo and deterministic evaluation.
3. **Media:** format probing, decoder/encoder capability discovery, proxy workflow, A/V sync and export validation.
4. **Rendering:** preview/final separation, render graph, cache keys, cancellation, GPU lifecycle and fallback.
5. **3D/effects:** compare renderer candidates with a representative scene, typography, material, camera and particle workloads.
6. **Audio:** playback/mixing latency, sample-rate conversion, synchronization and output verification.
7. **AI:** local inference feasibility, consent gateway, operation validation, cancellation and optional provider boundary.
8. **Security/storage:** threat model, archive parser limits, scoped storage, secret handling, crash recovery and low-storage behavior.
9. **Device qualification:** reproducible matrix across entry/mid/high/flagship/tablet classes.
10. **Decision records:** ADRs with alternatives, evidence, consequences and status.

## A2 exit gate
A2 closes only when major technical risks have a reproducible experiment, result, known limitations and decision. Unknowns remain explicitly unresolved or are deferred. Do not select a technology solely because it is familiar or popular.

## Non-goals
No production deployment, paid cloud infrastructure, mandatory cloud provider, external account activation, public release, or promise of full professional desktop parity.
