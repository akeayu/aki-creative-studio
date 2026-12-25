# QA, Acceptance, Roadmap & Governance

## Quality assurance
Test layers: unit, domain, serialization, migration, integration, UI, media decode/encode, render fidelity, audio sync, AI gateway, security, recovery, performance, compatibility, accessibility and physical-device.

Critical scenarios: save/close/reopen multi-track projects; crash during autosave; relink/replace/move/remove media; effect order and preview/final fidelity; nested composition cycles; A/V sync after trim/retime/export; cancel/restart export; low storage; unsupported codec; missing font/plugin; corrupt package; reject unauthorized AI; verify cloud consent; offline editing; inferred ad geometry disclosure; Amharic/Latin typography in editor and export.

Evidence includes exact source SHA, commands, environment, logs, test reports, artifacts, device details, known limitations and reproduction steps. Screenshots alone do not prove correctness. Release blockers include data loss, silent effect loss, unauthorized upload, incorrect timing, A/V desync, unrecoverable corruption, secret exposure, unsafe package handling and unverified export success. A placeholder is not a feature; prototype is not production readiness; emulator pass does not replace physical-device qualification.

## Acceptance traceability
- ADS-01–ADS-12: advertisement import through brand-safe editable output.
- FX-01–FX-18: typography/material/effects through verified render.
- UCD-01–UCD-09: identity, timebase, edits, transactions, recovery, dependencies, migrations, timeline and validation.
- AI-01–AI-06: local mode, consent, scope, validation, audit and cancellation.
- RND-01–RND-07: preview/final, scheduler, cache, cancellation, fallback and output validation.
- SEC-01–SEC-07: scoped storage, secrets, package validation, consent, retention, threat model and recovery.
- PERF-01–PERF-05: device matrix, bounded memory, adaptive preview, thermal handling and measured targets.

Each acceptance record contains ID, requirement, device/preconditions, procedure, expected/actual result, exact SHA, logs/artifact, limitations and status.

## Roadmap
- **A1 Product specification:** scope, studios, shared capability, acceptance and governance. Documented baseline.
- **A2 Technical design/feasibility:** UCD schema, timeline/media/GPU/3D/audio prototypes, AI evaluation, device matrix, threat model, storage/recovery, performance and ADRs.
- **A3 Foundation:** app shell, project manager, asset ingestion, UCD persistence, timeline skeleton, selection, undo/redo, autosave, recovery, preview.
- **A4 Core editing:** multitrack editing, decode, audio, transitions, basic effects, text, color, export.
- **A5 Templates/motion:** templates, keyframes, curves, motion graphics and presets.
- **A6 Compositing/VFX:** masks, keying, node compositing, tracking, particles and qualified effects.
- **A7 2D/3D:** animation, scenes, cameras, materials, lighting and qualified rendering.
- **A8 AI/motion capture:** consent gateway, local models, optional providers, AI workflows, mocap/retargeting.
- **A9 Professional finishing:** advanced color/audio, HDR, simulation, delivery and collaboration foundations as feasible.
- **A10 Stabilization/release:** performance, compatibility, security, accessibility, recovery, export and device qualification.

## A2 work packages and exit
Prototype UCD/timebase/migrations; timeline/undo; codecs/proxies/sync; GPU/effects/caching; 3D renderer comparison; audio; local AI and consent gateway; storage/security threat model; device matrix; ADRs. Deliver architecture contracts, schema fixtures, reproducible prototypes/benchmarks, device matrix, threat model/data flows, ADRs and revised scope. Exit only when major risks have experiments, results, limitations and decisions; otherwise defer.

## Governance
Status terms: Proposed, Accepted, Designed, Prototyped, Implemented, Verified, Released. Documentation does not imply implementation. Consequential decisions use ADRs. Changes to schema, rendering contracts, consent, security, retention, compatibility or phase scope require rationale and migration/test impact.

No license selected: all rights reserved by default. No secrets/private media in repo. No paid services, cloud infrastructure, provider activation or production integration without separate authorization. No merge, deployment or release without explicit approval. CI must remain free and GitHub-native; inspect workflow/run/job state before any trigger, never rerun completed/passed jobs, and retry only individually failed jobs when justified by a relevant correction.

**Current state:** A1 documentation baseline. A2 is next. No production app implementation, release, deployment, provider activation or production data operation is implied.
