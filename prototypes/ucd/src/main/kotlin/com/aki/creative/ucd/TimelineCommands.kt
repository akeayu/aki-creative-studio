package com.aki.creative.ucd

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.decodeFromJsonElement

/** Immutable, serializable timeline operations with explicit preconditions and inverses. */
@Serializable
sealed interface TimelineCommand {
    val operationId: String
    fun apply(project: ProjectDocument): TimelineApplication
}

data class TimelineApplication(val project: ProjectDocument, val inverse: TimelineCommand)

@Serializable
@SerialName("add_clip")
data class AddClipCommand(
    override val operationId: String,
    val sequenceId: EntityId,
    val trackId: EntityId,
    val clip: Clip,
    val index: Int
) : TimelineCommand {
    override fun apply(project: ProjectDocument): TimelineApplication {
        requireOperationId(operationId)
        val si = project.sequences.indexOfFirst { it.id == sequenceId }
        if (si < 0) reject("Sequence " + sequenceId + " does not exist")
        val sequence = project.sequences[si]
        val ti = sequence.tracks.indexOfFirst { it.id == trackId }
        if (ti < 0) reject("Track " + trackId + " does not exist in sequence " + sequenceId)
        if (project.sequences.any { s -> s.tracks.any { t -> t.clips.any { it.id == clip.id } } })
            reject("Clip " + clip.id + " already exists")
        val clips = sequence.tracks[ti].clips
        if (index !in 0..clips.size) reject("Insertion index " + index + " is outside the track")
        val updatedTrack = sequence.tracks[ti].copy(clips = clips.toMutableList().apply { add(index, clip) })
        val updatedSequence = sequence.copy(tracks = sequence.tracks.toMutableList().apply { set(ti, updatedTrack) })
        val updatedProject = project.copy(sequences = project.sequences.toMutableList().apply { set(si, updatedSequence) })
        return TimelineApplication(updatedProject, RemoveClipCommand(operationId, sequenceId, trackId, clip.id))
    }
}

@Serializable
@SerialName("remove_clip")
data class RemoveClipCommand(
    override val operationId: String,
    val sequenceId: EntityId,
    val trackId: EntityId,
    val clipId: EntityId
) : TimelineCommand {
    override fun apply(project: ProjectDocument): TimelineApplication {
        requireOperationId(operationId)
        val si = project.sequences.indexOfFirst { it.id == sequenceId }
        if (si < 0) reject("Sequence " + sequenceId + " does not exist")
        val sequence = project.sequences[si]
        val ti = sequence.tracks.indexOfFirst { it.id == trackId }
        if (ti < 0) reject("Track " + trackId + " does not exist in sequence " + sequenceId)
        val clips = sequence.tracks[ti].clips
        val ci = clips.indexOfFirst { it.id == clipId }
        if (ci < 0) reject("Clip " + clipId + " does not exist in track " + trackId)
        val removed = clips[ci]
        val updatedTrack = sequence.tracks[ti].copy(clips = clips.toMutableList().apply { removeAt(ci) })
        val updatedSequence = sequence.copy(tracks = sequence.tracks.toMutableList().apply { set(ti, updatedTrack) })
        val updatedProject = project.copy(sequences = project.sequences.toMutableList().apply { set(si, updatedSequence) })
        return TimelineApplication(updatedProject, AddClipCommand(operationId, sequenceId, trackId, removed, ci))
    }
}

@Serializable
@SerialName("move_clip")
data class MoveClipCommand(
    override val operationId: String,
    val sequenceId: EntityId,
    val trackId: EntityId,
    val clipId: EntityId,
    val expectedStartTicks: Long,
    val newStartTicks: Long
) : TimelineCommand {
    override fun apply(project: ProjectDocument): TimelineApplication {
        requireOperationId(operationId)
        if (newStartTicks < 0) reject("Timeline start cannot be negative")
        if (newStartTicks == expectedStartTicks) reject("Move command would not change the clip")
        val updated = updateClip(project, sequenceId, trackId, clipId) { clip ->
            if (clip.timelineStartTicks != expectedStartTicks)
                reject("Clip start changed: expected " + expectedStartTicks + " but found " + clip.timelineStartTicks)
            clip.copy(timelineStartTicks = newStartTicks)
        }
        return TimelineApplication(updated, copy(expectedStartTicks = newStartTicks, newStartTicks = expectedStartTicks))
    }
}

@Serializable
@SerialName("trim_clip")
data class TrimClipCommand(
    override val operationId: String,
    val sequenceId: EntityId,
    val trackId: EntityId,
    val clipId: EntityId,
    val expectedSourceInTicks: Long,
    val expectedSourceOutTicks: Long,
    val newSourceInTicks: Long,
    val newSourceOutTicks: Long
) : TimelineCommand {
    override fun apply(project: ProjectDocument): TimelineApplication {
        requireOperationId(operationId)
        if (newSourceInTicks < 0 || newSourceOutTicks <= newSourceInTicks)
            reject("Trim range must be non-negative and have positive duration")
        if (newSourceInTicks == expectedSourceInTicks && newSourceOutTicks == expectedSourceOutTicks)
            reject("Trim command would not change the clip")
        val updated = updateClip(project, sequenceId, trackId, clipId) { clip ->
            if (clip.sourceInTicks != expectedSourceInTicks || clip.sourceOutTicks != expectedSourceOutTicks)
                reject("Clip source range changed since this command was prepared")
            clip.copy(sourceInTicks = newSourceInTicks, sourceOutTicks = newSourceOutTicks)
        }
        return TimelineApplication(updated, copy(
            expectedSourceInTicks = newSourceInTicks,
            expectedSourceOutTicks = newSourceOutTicks,
            newSourceInTicks = expectedSourceInTicks,
            newSourceOutTicks = expectedSourceOutTicks
        ))
    }
}

@Serializable
@SerialName("set_clip_enabled")
data class SetClipEnabledCommand(
    override val operationId: String,
    val sequenceId: EntityId,
    val trackId: EntityId,
    val clipId: EntityId,
    val expectedEnabled: Boolean,
    val newEnabled: Boolean
) : TimelineCommand {
    override fun apply(project: ProjectDocument): TimelineApplication {
        requireOperationId(operationId)
        if (expectedEnabled == newEnabled) reject("Enable command would not change the clip")
        val updated = updateClip(project, sequenceId, trackId, clipId) { clip ->
            if (clip.enabled != expectedEnabled) reject("Clip enabled state changed since this command was prepared")
            clip.copy(enabled = newEnabled)
        }
        return TimelineApplication(updated, copy(expectedEnabled = newEnabled, newEnabled = expectedEnabled))
    }
}

@Serializable
data class TimelineHistoryEntry(
    val operationId: String,
    val command: TimelineCommand,
    val inverse: TimelineCommand,
    val recordedAtEpochMillis: Long
)

@Serializable
data class TimelineHistoryState(
    val entries: List<TimelineHistoryEntry> = emptyList(),
    /** Number of entries currently applied; entries after cursor are redoable. */
    val cursor: Int = 0
) {
    init { require(cursor in 0..entries.size) { "History cursor must be within the entry range" } }
}

data class TimelineCommandResult(
    val revision: Long,
    val project: ProjectDocument,
    val historyCursor: Int,
    val historySize: Int
)

class TimelineCommandRejectedException(message: String) : IllegalStateException(message)
class TimelineHistoryCorruptException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)
class NoProjectSnapshotException : IllegalStateException("A project snapshot must be committed before timeline commands can run")
class NoUndoAvailableException : IllegalStateException("There is no timeline command to undo")
class NoRedoAvailableException : IllegalStateException("There is no timeline command to redo")
class DuplicateTimelineOperationException(operationId: String) :
    IllegalStateException("Timeline operation ID has already been recorded: " + operationId)

/**
 * Persists the project and its versioned undo/redo history in one transactional snapshot.
 * Stale concurrent writers fail through the store's expected-revision check.
 */
class TimelineCommandBus(
    private val store: TransactionalProjectStore,
    private val maxHistoryEntries: Int = 100,
    private val clock: () -> Long = System::currentTimeMillis
) {
    init { require(maxHistoryEntries > 0) }

    fun execute(command: TimelineCommand): TimelineCommandResult {
        requireOperationId(command.operationId)
        val snapshot = store.load() ?: throw NoProjectSnapshotException()
        val history = readHistory(snapshot.project)
        if (history.entries.any { it.operationId == command.operationId })
            throw DuplicateTimelineOperationException(command.operationId)
        val applied = command.apply(snapshot.project)
        val nextEntries = history.entries.take(history.cursor) +
            TimelineHistoryEntry(command.operationId, command, applied.inverse, clock())
        val retained = nextEntries.takeLast(maxHistoryEntries)
        val nextHistory = TimelineHistoryState(entries = retained, cursor = retained.size)
        return commit(snapshot.revision, withHistory(applied.project, nextHistory), nextHistory)
    }

    fun undo(): TimelineCommandResult {
        val snapshot = store.load() ?: throw NoProjectSnapshotException()
        val history = readHistory(snapshot.project)
        if (history.cursor == 0) throw NoUndoAvailableException()
        val entry = history.entries[history.cursor - 1]
        val applied = entry.inverse.apply(snapshot.project)
        val nextHistory = history.copy(cursor = history.cursor - 1)
        return commit(snapshot.revision, withHistory(applied.project, nextHistory), nextHistory)
    }

    fun redo(): TimelineCommandResult {
        val snapshot = store.load() ?: throw NoProjectSnapshotException()
        val history = readHistory(snapshot.project)
        if (history.cursor >= history.entries.size) throw NoRedoAvailableException()
        val entry = history.entries[history.cursor]
        val applied = entry.command.apply(snapshot.project)
        val nextHistory = history.copy(cursor = history.cursor + 1)
        return commit(snapshot.revision, withHistory(applied.project, nextHistory), nextHistory)
    }

    fun history(): TimelineHistoryState {
        val snapshot = store.load() ?: throw NoProjectSnapshotException()
        return readHistory(snapshot.project)
    }

    fun canUndo(): Boolean = store.load()?.let { readHistory(it.project).cursor > 0 } ?: false
    fun canRedo(): Boolean = store.load()?.let { val h = readHistory(it.project); h.cursor < h.entries.size } ?: false

    private fun commit(expectedRevision: Long, project: ProjectDocument, history: TimelineHistoryState): TimelineCommandResult {
        val report = DocumentValidator.validate(project)
        if (!report.isValid) throw InvalidProjectDocument(report)
        val saved = store.commit(project, expectedRevision)
        return TimelineCommandResult(saved.revision, saved.project, history.cursor, history.entries.size)
    }

    private fun readHistory(project: ProjectDocument): TimelineHistoryState {
        val element = project.extensions[HISTORY_EXTENSION_KEY] ?: return TimelineHistoryState()
        return try {
            historyJson.decodeFromJsonElement(TimelineHistoryState.serializer(), element).also { state ->
                if (state.cursor !in 0..state.entries.size) throw IllegalArgumentException("History cursor is out of range")
                if (state.entries.map { it.operationId }.toSet().size != state.entries.size)
                    throw IllegalArgumentException("History contains duplicate operation IDs")
            }
        } catch (error: Exception) {
            if (error is TimelineHistoryCorruptException) throw error
            throw TimelineHistoryCorruptException("Persisted timeline history is malformed; refusing to reset it", error)
        }
    }

    private fun withHistory(project: ProjectDocument, history: TimelineHistoryState): ProjectDocument {
        val encoded = historyJson.encodeToJsonElement(TimelineHistoryState.serializer(), history)
        return project.copy(extensions = JsonObject(project.extensions + (HISTORY_EXTENSION_KEY to encoded)))
    }

    companion object {
        const val HISTORY_EXTENSION_KEY = "aki.timeline.history.v1"
        private val historyJson = Json {
            encodeDefaults = true
            explicitNulls = false
            classDiscriminator = "kind"
            ignoreUnknownKeys = false
        }
    }
}

private fun updateClip(
    project: ProjectDocument,
    sequenceId: EntityId,
    trackId: EntityId,
    clipId: EntityId,
    transform: (Clip) -> Clip
): ProjectDocument {
    val si = project.sequences.indexOfFirst { it.id == sequenceId }
    if (si < 0) reject("Sequence " + sequenceId + " does not exist")
    val sequence = project.sequences[si]
    val ti = sequence.tracks.indexOfFirst { it.id == trackId }
    if (ti < 0) reject("Track " + trackId + " does not exist in sequence " + sequenceId)
    val track = sequence.tracks[ti]
    val ci = track.clips.indexOfFirst { it.id == clipId }
    if (ci < 0) reject("Clip " + clipId + " does not exist in track " + trackId)
    val updatedClip = transform(track.clips[ci])
    val updatedTrack = track.copy(clips = track.clips.toMutableList().apply { set(ci, updatedClip) })
    val updatedSequence = sequence.copy(tracks = sequence.tracks.toMutableList().apply { set(ti, updatedTrack) })
    return project.copy(sequences = project.sequences.toMutableList().apply { set(si, updatedSequence) })
}

private fun requireOperationId(operationId: String) {
    if (operationId.isBlank()) reject("Timeline operation ID must not be blank")
}

private fun reject(message: String): Nothing = throw TimelineCommandRejectedException(message)
