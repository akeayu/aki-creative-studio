# ADR 0002 — Explicit Preview and Final Render Paths

- **Status:** Accepted as architectural requirement.
- **Date:** 2026-12-25

## Context
Mobile hardware constraints require reduced-resolution proxies, simplified effects and adaptive preview. Those approximations cannot silently define final output.

## Decision
Preview and final render share document semantics and effect contracts but have separately declared quality profiles and execution paths. Every approximation/fallback is surfaced. Final output is verified after encoding.

## Consequences
Positive: predictable quality semantics and transparent device adaptation. Costs: duplicated execution paths, parity testing and cache complexity. Each effect must declare preview behavior, final implementation, dependencies, and fallback. Unsupported final effects block or warn according to an explicit policy; they are never silently omitted.

## Alternatives considered
- One renderer with hidden quality adaptation: rejected because users cannot distinguish approximations.
- Preview-only renderer reused for export: rejected because quality guarantees and export fidelity would be ambiguous.
