# ADR 0001 — Universal Creative Document as Canonical Project Model

- **Status:** Accepted as product/architecture direction; schema remains provisional.
- **Date:** 2026-12-25

## Context
The product contains multiple studios that must share timelines, assets, effects, history, dependencies and export semantics. Independent project formats would fragment workflows and create lossy handoffs.

## Decision
Use one versioned Universal Creative Document as the canonical project model. Studios act as domain-specific editors over it through validated commands and engine interfaces.

## Consequences
Positive: cross-studio editability, shared undo/history, consistent dependency tracking, unified export and future collaboration foundations.

Costs/risks: schema complexity, migration burden, need for strict domain boundaries and potential performance cost for large projects. Prototype and benchmark before freezing serialization or storage layout.

## Alternatives considered
- Separate project format per studio: rejected due to fragmentation and conversion loss.
- One untyped generic scene graph: rejected as insufficiently expressive for timeline/media semantics.
- Provider-specific project model: rejected due to lock-in and offline constraints.
