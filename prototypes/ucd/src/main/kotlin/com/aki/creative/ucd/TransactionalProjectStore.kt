package com.aki.creative.ucd

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Immutable snapshots plus an atomically replaced HEAD pointer. HEAD is the commit point. */
class TransactionalProjectStore(
    private val directory: Path,
    private val failureInjector: (CommitStage) -> Unit = {}
) {
    enum class CommitStage { SNAPSHOT_PUBLISHED_BEFORE_HEAD, HEAD_PUBLISHED }
    data class Snapshot(val revision: Long, val project: ProjectDocument)
    data class RecoveryResult(val snapshot: Snapshot?, val recoveredFromBackup: Boolean, val warning: String?)

    private val root = directory.toAbsolutePath().normalize()
    private val lockPath = root.resolve(".store.lock")
    private val headPath = root.resolve("HEAD")
    private val processLock = locks.computeIfAbsent(root) { ReentrantLock() }

    init { Files.createDirectories(root) }

    fun currentRevision(): Long = processLock.withLock { readHead()?.revision ?: 0L }

    fun load(): Snapshot? = processLock.withLock {
        withFileLock { readHead()?.let(::readSnapshot) }
    }

    fun commit(project: ProjectDocument, expectedRevision: Long): Snapshot = processLock.withLock {
        withFileLock {
            val current = readHead()?.revision ?: 0L
            if (current != expectedRevision) throw RevisionConflictException(expectedRevision, current)
            val payload = ProjectCodec.encode(project)
            val next = Math.addExact(current, 1L)
            val digest = sha256(payload.toByteArray(Charsets.UTF_8))
            writeAtomically(snapshotPath(next), payload.toByteArray(Charsets.UTF_8))
            failureInjector(CommitStage.SNAPSHOT_PUBLISHED_BEFORE_HEAD)
            writeAtomically(headPath, "$next\n$digest\n".toByteArray(Charsets.UTF_8))
            failureInjector(CommitStage.HEAD_PUBLISHED)
            Snapshot(next, project)
        }
    }

    /** Trusts valid HEAD; otherwise restores the newest valid immutable snapshot and reports fallback. */
    fun recover(): RecoveryResult = processLock.withLock {
        withFileLock {
            val head = runCatching { readHead() }.getOrNull()
            if (head != null) {
                val snapshot = runCatching { readSnapshot(head) }.getOrNull()
                if (snapshot != null) return@withFileLock RecoveryResult(snapshot, false, null)
            }
            val candidates = Files.list(root).use { stream ->
                stream.filter { it.fileName.toString().matches(Regex("snapshot-[0-9]{20}\\.json")) }
                    .sorted(Comparator.reverseOrder()).toList()
            }
            for (candidate in candidates) {
                val revision = candidate.fileName.toString().removePrefix("snapshot-").removeSuffix(".json").toLongOrNull() ?: continue
                val payload = runCatching { Files.readString(candidate) }.getOrNull() ?: continue
                val project = runCatching { ProjectCodec.decode(payload) }.getOrNull() ?: continue
                val digest = sha256(payload.toByteArray(Charsets.UTF_8))
                writeAtomically(headPath, "$revision\n$digest\n".toByteArray(Charsets.UTF_8))
                return@withFileLock RecoveryResult(Snapshot(revision, project), true,
                    "HEAD was missing or invalid; restored the newest valid snapshot.")
            }
            RecoveryResult(null, true, "No valid snapshot could be recovered.")
        }
    }

    private data class Head(val revision: Long, val sha256: String)

    private fun readHead(): Head? {
        if (!Files.exists(headPath)) return null
        val lines = Files.readAllLines(headPath)
        require(lines.size >= 2) { "HEAD is incomplete" }
        val revision = lines[0].toLong()
        require(revision > 0) { "HEAD revision must be positive" }
        require(lines[1].matches(Regex("[a-f0-9]{64}"))) { "HEAD checksum is invalid" }
        return Head(revision, lines[1])
    }

    private fun readSnapshot(head: Head): Snapshot {
        val payload = Files.readString(snapshotPath(head.revision))
        require(sha256(payload.toByteArray(Charsets.UTF_8)) == head.sha256) { "Snapshot checksum mismatch" }
        return Snapshot(head.revision, ProjectCodec.decode(payload))
    }

    private fun snapshotPath(revision: Long) = root.resolve("snapshot-%020d.json".format(revision))

    private fun writeAtomically(target: Path, bytes: ByteArray) {
        val temp = Files.createTempFile(root, "." + target.fileName.toString() + ".", ".tmp")
        try {
            FileChannel.open(temp, WRITE, READ).use { channel ->
                val buffer = java.nio.ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
            try {
                Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (error: AtomicMoveNotSupportedException) {
                throw IOException("Atomic rename is required for project commits", error)
            }
            runCatching { FileChannel.open(root, READ).use { it.force(true) } }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun <T> withFileLock(block: () -> T): T {
        FileChannel.open(lockPath, CREATE, WRITE).use { channel ->
            channel.lock().use { return block() }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object { private val locks = ConcurrentHashMap<Path, ReentrantLock>() }
}

class RevisionConflictException(expected: Long, actual: Long) :
    IllegalStateException("Project revision conflict: expected $expected but found $actual")

/** Debounced single-writer autosave; flush commits the newest pending state immediately. */
class AutosaveCoordinator(
    private val store: TransactionalProjectStore,
    private val debounceMillis: Long = 500
) : AutoCloseable {
    private val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "aki-project-autosave").apply { isDaemon = true } }
    private var scheduled: ScheduledFuture<*>? = null
    private var pending: Pair<ProjectDocument, CompletableFuture<Long>>? = null
    private val monitor = Any()
    @Volatile private var closed = false

    init { require(debounceMillis >= 0) }

    fun requestSave(project: ProjectDocument): CompletableFuture<Long> = synchronized(monitor) {
        check(!closed) { "Autosave coordinator is closed" }
        pending?.second?.completeExceptionally(java.util.concurrent.CancellationException("Superseded by a newer autosave request"))
        val future = CompletableFuture<Long>()
        pending = project to future
        scheduled?.cancel(false)
        scheduled = executor.schedule({ savePending() }, debounceMillis, TimeUnit.MILLISECONDS)
        future
    }

    fun flush(): Long {
        val task = synchronized(monitor) {
            check(!closed) { "Autosave coordinator is closed" }
            scheduled?.cancel(false)
            scheduled = null
            pending.also { pending = null }
        } ?: return store.currentRevision()
        return save(task)
    }

    private fun savePending() {
        val task = synchronized(monitor) {
            if (closed) return
            scheduled = null
            pending.also { pending = null }
        } ?: return
        save(task)
    }

    private fun save(task: Pair<ProjectDocument, CompletableFuture<Long>>): Long {
        try {
            val saved = store.commit(task.first, store.currentRevision())
            task.second.complete(saved.revision)
            return saved.revision
        } catch (error: Throwable) {
            task.second.completeExceptionally(error)
            throw error
        }
    }

    override fun close() {
        synchronized(monitor) {
            if (closed) return
            closed = true
            scheduled?.cancel(false)
            scheduled = null
        }
        executor.shutdown()
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow()
        synchronized(monitor) {
            pending?.second?.completeExceptionally(java.util.concurrent.CancellationException("Autosave closed before pending save"))
            pending = null
        }
    }
}
