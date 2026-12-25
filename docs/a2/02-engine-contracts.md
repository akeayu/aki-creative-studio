# Engine Contracts — A2 Design Draft

**Status:** Proposed interface boundaries. Concrete APIs follow prototype evidence.

## 1. Command and document boundary
```text
CommandBus.execute(command) -> CommandResult
CommandBus.undo() -> CommandResult
CommandBus.redo() -> CommandResult
DocumentRepository.load(projectId) -> ProjectSnapshot
DocumentRepository.commit(transaction) -> CommitResult
DocumentValidator.validate(snapshot) -> ValidationReport
```

Commands carry stable operation IDs, target entity IDs, preconditions, schema version and transaction scope. UI components do not mutate serialized project state directly.

## 2. Media boundary
```text
MediaProbe.inspect(uri) -> MediaDescriptor
Decoder.open(asset, decodeProfile) -> DecodeSession
DecodeSession.read(timestamp) -> FrameOrSample
Decoder.close(session)
ProxyService.create(asset, proxyProfile, cancellation) -> ProxyAsset
Encoder.encode(renderStream, outputProfile, cancellation) -> EncodeResult
```

Capability discovery must include supported container/codec/profile, resolution, frame rate, bit depth, chroma format and hardware/software path where exposed. Decoder sessions have explicit ownership and cleanup.

## 3. Timeline and render boundary
```text
TimelineEvaluator.evaluate(sequence, time, quality) -> RenderGraph
PreviewRenderer.render(graph, viewport, budget) -> PreviewFrame
FinalRenderCoordinator.submit(project, profile) -> RenderJob
RenderJob.cancel() -> CancellationResult
RenderJob.observe() -> RenderState
```

Render graph nodes declare inputs/outputs, time dependencies, resource needs, cache identity, preview approximation and final implementation. A render job owns temporary outputs and releases resources on every terminal state.

## 4. Effects and 3D boundary
Effects declare target types, parameter schema, dependency list, color-space behavior, timebase, execution class, quality tiers, cancellation, fallback and export support. 3D scenes declare renderer requirements, asset dependencies, texture budgets, render settings and unsupported features. Graph validation prevents cycles except explicitly supported feedback nodes.

## 5. Audio boundary
Audio engine owns device lifecycle, sample-rate conversion, channel mapping, latency reporting, mixing, metering, synchronization and render-to-file. UI controls commands and displays state; it does not own audio callbacks.

## 6. AI boundary
```text
AIOrchestrator.plan(request, context, permissions) -> ProposedPlan
ConsentGateway.authorize(plan, scope) -> Authorization
OperationValidator.validate(plan) -> ValidationReport
AIOrchestrator.apply(plan, authorization) -> OperationResult
```

Plan generation is not execution. Every external request is checked at the gateway. Generated assets are quarantined/validated before being linked into a project.

## 7. Cross-cutting rules
Cancellation is cooperative and observable. Errors are typed and actionable. Resource ownership is explicit. No engine may silently downgrade final output. Capability checks occur before expensive work and are repeated when device state changes.
