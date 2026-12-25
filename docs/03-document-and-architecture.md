# Universal Creative Document & System Architecture

## Canonical project model
The Universal Creative Document (UCD) is authoritative. Core entities: Project, Sequence, Track, Clip, Layer, Asset, Effect, Node, Keyframe, Animation, Scene, Material, Template, Dependency, RenderProfile, History, Marker and Metadata. Studios are specialized editors over this model, not independent project silos.

### Identity, time and editing
Persistent entities have stable unique IDs. Sequence timebase/frame rate are explicit rational values; audio sample time and video frame time map predictably. Keep source time, sequence time, offsets, speed changes and time remapping distinct. Preserve originals; store trims, transforms, effects, masks and generated derivatives as non-destructive operations/references.

### Persistence and portability
Transactional saves, incremental autosave, journaling/checkpoints, undo/redo, crash recovery and validation before replacing the last known-good state. Every project declares schema version and compatibility metadata. Migrations are deterministic, testable and preserve unknown extension data when safe. Track media, fonts, LUTs, models, plugins, templates, effect versions and external references. Missing dependencies remain visible and replaceable.

### Timeline semantics
Tracks declare media types and order. Clips contain source references, in/out points, transforms, effects, keyframes and links. Nested sequences must prevent cycles. Transitions/effects declare temporal handles and boundary behavior. Ripple/roll/slip edits are transactional. Future collaboration may add operation IDs, causal order, conflict detection and checkpoints; do not promise conflict-free concurrent editing before merge semantics are tested.

### Validation invariants
No duplicate IDs, dangling required references without explicit missing state, cyclic nesting, ambiguous timebase, unbounded recursive graph, or unvalidated serialized operation.

## Logical architecture layers
1. Presentation: Jetpack Compose workspaces, panels, viewers, timeline, inspectors.
2. Workspace/interaction: selection, gestures, tools, layout and interaction state.
3. Use cases: project lifecycle, editing, import, render, export, recovery and AI.
4. Creative document: UCD, timeline semantics, operations, validation and migration.
5. Domain/engine interfaces: media, timeline, compositing, animation, 2D/3D, effects, audio, AI and export.
6. Infrastructure: codecs, GPU, renderers, storage, database, cache and model runtimes.
7. Android adapters: scoped storage, CameraX, MediaCodec, WorkManager, Keystore and lifecycle.
8. Optional external adapters: cloud AI and future collaboration behind consent/capability boundaries.

UI depends on use cases; use cases depend on domain contracts; infrastructure implements those contracts. Core document semantics must not depend on a cloud provider or UI screen.

## Candidate technology (A2 validation required)
Kotlin, Jetpack Compose, Clean Architecture/MVVM, Media3 Transformer for selected transforms (not a complete NLE engine), MediaCodec, OpenGL ES initially with Vulkan evaluation, Filament candidate for 3D, CameraX, Oboe/Android audio APIs, Room for structured metadata, versioned JSON or another benchmarked portable document representation, Android Keystore. C++/NDK only when profiling justifies it.

## Core services
ProjectRepository, AssetRepository, DocumentValidator, MigrationService, Command/UndoManager, TimelineEvaluator, MediaProbe/Decoder, PreviewRenderer, FinalRenderCoordinator, AudioEngine, AIOrchestrator, ConsentGateway, DependencyResolver, RecoveryManager and ExportValidator.

## Architecture invariants
All mutations pass through validated domain operations. UI does not own long-running render/AI jobs. Every job is cancellable and reports state. External calls require consent. Preview approximations are explicit. Export validation is separate from encoder completion. Recovery preserves the last known-good state.
