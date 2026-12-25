# Universal Creative Document — Schema Draft v0.1

**Status:** Proposed design for prototype validation. Not yet a frozen compatibility contract.

## Envelope
A project package contains a manifest, document payload, dependency catalog, generated previews/cache metadata and recovery journal. The manifest identifies schema version, project ID, creation/update timestamps, application compatibility range, default sequence and package feature flags.

## Core object outline
- **Project:** id, schemaVersion, metadata, settings, sequences[], assetCatalog, dependencyCatalog, history metadata.
- **Sequence:** id, name, rational frameRate, rational timebase, dimensions, colorSpace, audioSampleRate, tracks[], markers[].
- **Track:** id, kind, order, enabled, muted/solo state, compositing/audio settings, clips[].
- **Clip:** id, assetRef, sourceIn/sourceOut, timelineStart, playbackRate, transform, effects[], keyframes[], linkGroup, enabled.
- **Layer:** id, layerType, parentId, order, visibility, opacity, blendMode, transform, contentRef, effects[].
- **Asset:** id, uri/packagePath, mediaKind, probeMetadata, checksum, provenance, importMetadata, proxyRefs.
- **Effect:** id, typeId, version, parameters, inputRefs, enabled, executionClass, qualityProfile, dependencyRefs.
- **Node:** id, typeId, version, inputs, parameters, outputPorts, graphOrder.
- **Keyframe:** id, targetPath, rationalTime, value, interpolation, curveData.
- **Scene:** id, objects[], cameras[], lights[], environment, renderSettings.
- **Material:** id, shaderModel, parameters, textureRefs, animationRefs.
- **Dependency:** id, kind, version, license/provenance metadata, requiredCapabilities, resolutionState.
- **RenderProfile:** id, container, video/audio codec, dimensions, frameRate, bitrate/quality, color metadata and validation rules.
- **History:** operationId, actorId (future collaboration), commandType, targetIds, before/after references, timestamp and transaction/checkpoint association.

## Identity and time invariants
IDs are stable and unique within package; imported IDs must be remapped safely on collision. Time is represented using rational units or integer ticks with an explicit sequence timebase. Avoid float values as canonical frame identity. Source media time and sequence timeline time are different domains. Audio sample positions must map to timeline time without cumulative drift.

## Operation model
Mutations are domain commands with validated preconditions, deterministic ordering, and transaction boundaries. Undo records the inverse or prior state needed to reverse the operation. A command either commits completely or leaves the last valid state unchanged.

## Serialization and migration
Serialization is deterministic for semantically identical documents where feasible. Unknown extension fields should be retained when safe. Migrations declare source/target versions, preconditions, transformations, validation and rollback behavior. Never silently discard unsupported effects or dependencies.

## Validation rules
Reject duplicate IDs, invalid rational timebase, negative/contradictory ranges, missing required refs without explicit unresolved state, nested sequence cycles, invalid graph ports, excessive recursion/depth, unsupported schema versions and malformed package paths.

## Prototype questions
Compare JSON-based document representation with alternatives; measure parse/serialize cost for realistic project sizes; test crash-safe atomic replacement; test migration fixtures; test large timelines and nested compositions. Do not freeze this draft until results are recorded.
