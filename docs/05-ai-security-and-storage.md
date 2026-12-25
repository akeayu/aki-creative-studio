# Hybrid AI, Security, Storage & Privacy

## AI modes
- **Local:** on-device models and deterministic creative operations.
- **Hybrid:** local work with explicitly approved cloud calls.
- **Cloud-assisted:** user-selected remote processing for tasks beyond local capability.

Core editing remains usable offline. AI path: user request → assistant → orchestration/consent gateway → permission/scope validation → plan/dependency checks → previewable operations → user approval → transactional apply → audit/history. No unrestricted filesystem, network, publishing or account authority.

### Consent and adapters
Explain media/data sent, provider, purpose and known retention. Require explicit scoped consent; no hidden blanket consent. Publishing, sharing, deletion and external account actions require separate confirmation. Provide local-only choice where available. Revoke future processing on withdrawal and explain limits for already transmitted data.

Use provider-neutral adapters for discovery, inference, cancellation, capability declaration, validation, usage and errors. MediaPipe/ONNX Runtime are local candidates pending benchmarks. Cloud adapters are optional. IROKA may be integrated later as a governed optional assistant, never a mandatory runtime dependency.

Validate generated media metadata, dimensions, duration, schema, provenance and references before import. Audit model/provider/version, mode, approval and operation IDs without logging secrets or unnecessary media content. Handle cancellation, timeouts, partial output, quota errors, offline state, invalid output and rejection safely.

## Storage
Separate originals/imports, generated assets, project documents, temporary files, proxies, caches, exports and recovery. Distinguish removing a project reference from deleting the underlying file. Use transactional saves, autosave, journals/checkpoints, schema validation, backup/restore, corruption detection and low-storage handling. Keep last known-good state until new state validates.

Use Android scoped storage and request access only when needed. Use Keystore for app-managed keys/tokens. Never commit secrets or store credentials in project files/logs. Evaluate encryption at rest in A2, including recovery implications.

## Threat model
Consider malicious media, malformed project packages, path traversal, archive bombs, parser vulnerabilities, compromised extensions, token leakage, unauthorized provider calls, cross-project exposure and unsafe generated output. Validate file type by content and size; treat imports as untrusted.

## Privacy
No automatic media upload. Visible processing mode, local-only option, scoped consent, AI audit, user-controlled retention/deletion and clear local/remote asset distinction. Explain backup/cache retention and temporary-data cleanup.
