# A2-2 — Transactional project persistence prototype

## Commit protocol
This Kotlin/JVM experiment stores immutable, versioned JSON snapshots and a small HEAD manifest. A commit validates and serializes the project, writes a temporary file, forces file contents, atomically renames the snapshot into place, then atomically replaces HEAD. HEAD replacement is the logical commit point. If atomic rename is unsupported, the write fails closed rather than weakening the guarantee.

The manifest stores revision and SHA-256. Reads verify the digest and run the UCD decoder and validator. Revision compare-and-swap rejects stale writers. A process-local mutex plus an OS file lock serializes cooperating writers.

## Autosave and recovery
Autosave is single-writer and debounced; newer pending edits supersede older pending autosaves. flush() bypasses the debounce. Closing with pending work cancels it explicitly rather than silently saving during shutdown.

Recovery trusts a valid HEAD. If HEAD is missing, malformed, or references a corrupt snapshot, recovery scans immutable snapshots newest-first, validates JSON and UCD invariants, repairs HEAD, and reports fallback. An orphan snapshot left before HEAD publication is not visible during ordinary reads; fallback recovery may select it if HEAD itself is lost, so this behavior is surfaced for later journal/commit-marker refinement.

## Failure-injection coverage
- Snapshot publication interrupted before HEAD update: previous HEAD remains authoritative.
- Corrupt HEAD: newest valid snapshot is restored and warning returned.
- Stale expected revision: conflict without overwrite.
- Debounced autosave: latest pending state wins; flush commits immediately.
- Empty store: explicit empty recovery result.

## Durability boundaries
This prototype does not yet claim Android SAF/document-provider atomicity, cross-volume moves, filesystem-independent fsync guarantees, multi-process correctness across arbitrary providers, encryption-at-rest, backup rotation, compaction, or a write-ahead command journal. Directory fsync is best-effort because providers differ. These are qualification items before production use.
