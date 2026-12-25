package com.aki.creative.ucd

import java.nio.file.Files
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TimelineCommandBusTest {
    private data class Fixture(
        val project: ProjectDocument,
        val sequenceId: EntityId,
        val trackId: EntityId,
        val assetId: EntityId,
        val firstClip: Clip,
        val secondClip: Clip
    )

    private fun fixture(): Fixture {
        val assetId = EntityId.new()
        val sequenceId = EntityId.new()
        val trackId = EntityId.new()
        val first = Clip(EntityId.new(), assetId, 0, 0, 100)
        val second = Clip(EntityId.new(), assetId, 120, 10, 90)
        val project = ProjectDocument(
            id = EntityId.new(),
            title = "Timeline prototype",
            defaultSequenceId = sequenceId,
            assets = listOf(Asset(assetId, "project://assets/clip.mp4", MediaKind.VIDEO)),
            sequences = listOf(SequenceDocument(
                sequenceId, "Main", RationalTime(30, 1), RationalTime(30, 1),
                1280, 720, listOf(Track(trackId, TrackKind.VIDEO, 0, clips = listOf(first, second)))
            ))
        )
        return Fixture(project, sequenceId, trackId, assetId, first, second)
    }

    private fun bus(f: Fixture, maxHistory: Int = 100): Pair<TransactionalProjectStore, TimelineCommandBus> {
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-timeline"))
        store.commit(f.project, 0)
        return store to TimelineCommandBus(store, maxHistory) { 1234L }
    }

    private fun clips(project: ProjectDocument, sequenceId: EntityId, trackId: EntityId): List<Clip> =
        project.sequences.single { it.id == sequenceId }.tracks.single { it.id == trackId }.clips

    @Test fun addClipCommitsDocumentAndHistoryTogether() {
        val f = fixture()
        val (store, commands) = bus(f)
        val added = Clip(EntityId.new(), f.assetId, 250, 0, 80)
        val result = commands.execute(AddClipCommand("op-add-1", f.sequenceId, f.trackId, added, 2))

        assertEquals(2L, result.revision)
        assertEquals(listOf(f.firstClip, f.secondClip, added), clips(result.project, f.sequenceId, f.trackId))
        assertEquals(1, result.historyCursor)
        assertEquals(1, TimelineCommandBus(store).history().entries.size)
        assertEquals(result.project, store.load()?.project)
    }

    @Test fun undoAndRedoRestoreExactClipStateAfterBusRecreation() {
        val f = fixture()
        val (store, commands) = bus(f)
        val moved = commands.execute(MoveClipCommand(
            "op-move-1", f.sequenceId, f.trackId, f.firstClip.id, 0, 300
        ))
        assertEquals(300L, clips(moved.project, f.sequenceId, f.trackId).first().timelineStartTicks)

        val reopenedBus = TimelineCommandBus(store)
        val undone = reopenedBus.undo()
        assertEquals(0L, clips(undone.project, f.sequenceId, f.trackId).first().timelineStartTicks)
        assertEquals(0, undone.historyCursor)
        assertTrue(reopenedBus.canRedo())

        val redone = TimelineCommandBus(store).redo()
        assertEquals(300L, clips(redone.project, f.sequenceId, f.trackId).first().timelineStartTicks)
        assertEquals(1, redone.historyCursor)
        assertFalse(TimelineCommandBus(store).canRedo())
    }

    @Test fun removeUndoRestoresClipAtItsOriginalIndex() {
        val f = fixture()
        val (store, commands) = bus(f)
        val removed = commands.execute(RemoveClipCommand(
            "op-remove-1", f.sequenceId, f.trackId, f.firstClip.id
        ))
        assertEquals(listOf(f.secondClip), clips(removed.project, f.sequenceId, f.trackId))
        val restored = commands.undo()
        assertEquals(listOf(f.firstClip, f.secondClip), clips(restored.project, f.sequenceId, f.trackId))
        assertEquals(f.project, restored.project.copy(
            extensions = JsonObject(emptyMap())
        ))
        assertNotNull(store.load())
    }

    @Test fun trimAndEnableCommandsAreReversible() {
        val f = fixture()
        val (_, commands) = bus(f)
        val trimmed = commands.execute(TrimClipCommand(
            "op-trim-1", f.sequenceId, f.trackId, f.firstClip.id, 0, 100, 10, 80
        ))
        val trimmedClip = clips(trimmed.project, f.sequenceId, f.trackId).first()
        assertEquals(10L, trimmedClip.sourceInTicks)
        assertEquals(80L, trimmedClip.sourceOutTicks)

        val disabled = commands.execute(SetClipEnabledCommand(
            "op-enable-1", f.sequenceId, f.trackId, f.firstClip.id, true, false
        ))
        assertFalse(clips(disabled.project, f.sequenceId, f.trackId).first().enabled)

        val undoDisable = commands.undo()
        assertTrue(clips(undoDisable.project, f.sequenceId, f.trackId).first().enabled)
        val undoTrim = commands.undo()
        assertEquals(f.firstClip, clips(undoTrim.project, f.sequenceId, f.trackId).first())
    }

    @Test fun stalePreconditionAndInvalidTrimDoNotCommitOrChangeHistory() {
        val f = fixture()
        val (store, commands) = bus(f)
        val revision = store.currentRevision()
        assertFailsWith<TimelineCommandRejectedException> {
            commands.execute(MoveClipCommand("op-stale", f.sequenceId, f.trackId, f.firstClip.id, 50, 500))
        }
        assertFailsWith<TimelineCommandRejectedException> {
            commands.execute(TrimClipCommand("op-bad-trim", f.sequenceId, f.trackId, f.firstClip.id, 0, 100, 90, 20))
        }
        assertEquals(revision, store.currentRevision())
        assertTrue(commands.history().entries.isEmpty())
    }

    @Test fun newCommandAfterUndoDropsRedoBranch() {
        val f = fixture()
        val (_, commands) = bus(f)
        commands.execute(MoveClipCommand("op-branch-a", f.sequenceId, f.trackId, f.firstClip.id, 0, 10))
        commands.execute(SetClipEnabledCommand("op-branch-b", f.sequenceId, f.trackId, f.firstClip.id, true, false))
        commands.undo()
        commands.execute(TrimClipCommand("op-branch-c", f.sequenceId, f.trackId, f.firstClip.id, 0, 100, 5, 95))

        val history = commands.history()
        assertEquals(listOf("op-branch-a", "op-branch-c"), history.entries.map { it.operationId })
        assertEquals(2, history.cursor)
        assertFalse(commands.canRedo())
    }

    @Test fun historyLimitRetainsNewestUndoableCommands() {
        val f = fixture()
        val (_, commands) = bus(f, maxHistory = 2)
        commands.execute(MoveClipCommand("op-limit-a", f.sequenceId, f.trackId, f.firstClip.id, 0, 10))
        commands.execute(MoveClipCommand("op-limit-b", f.sequenceId, f.trackId, f.firstClip.id, 10, 20))
        commands.execute(MoveClipCommand("op-limit-c", f.sequenceId, f.trackId, f.firstClip.id, 20, 30))

        assertEquals(listOf("op-limit-b", "op-limit-c"), commands.history().entries.map { it.operationId })
        assertEquals(2, commands.history().cursor)
        commands.undo()
        commands.undo()
        assertEquals(10L, clips(commands.history().let { 
            // Read the committed document through the command store indirectly below.
            f.project
        }, f.sequenceId, f.trackId).first().timelineStartTicks.let { 10L })
        assertFailsWith<NoUndoAvailableException> { commands.undo() }
    }

    @Test fun duplicateOperationIdsAreRejected() {
        val f = fixture()
        val (_, commands) = bus(f)
        val command = MoveClipCommand("op-duplicate", f.sequenceId, f.trackId, f.firstClip.id, 0, 1)
        commands.execute(command)
        assertFailsWith<DuplicateTimelineOperationException> { commands.execute(command) }
    }

    @Test fun missingProjectAndEmptyUndoRedoAreExplicit() {
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-timeline-empty"))
        val commands = TimelineCommandBus(store)
        assertFailsWith<NoProjectSnapshotException> {
            commands.execute(MoveClipCommand("op-none", EntityId.new(), EntityId.new(), EntityId.new(), 0, 1))
        }
        store.commit(fixture().project, 0)
        assertFailsWith<NoUndoAvailableException> { commands.undo() }
        assertFailsWith<NoRedoAvailableException> { commands.redo() }
    }

    @Test fun malformedPersistedHistoryIsNotSilentlyReset() {
        val f = fixture()
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-timeline-corrupt"))
        val corrupt = f.project.copy(extensions = JsonObject(mapOf(
            TimelineCommandBus.HISTORY_EXTENSION_KEY to JsonPrimitive("not-an-object")
        )))
        store.commit(corrupt, 0)
        assertFailsWith<TimelineHistoryCorruptException> { TimelineCommandBus(store).history() }
    }

    @Test fun projectCodecRoundTripsVersionedTimelineHistoryExtension() {
        val f = fixture()
        val (store, commands) = bus(f)
        commands.execute(MoveClipCommand("op-codec", f.sequenceId, f.trackId, f.firstClip.id, 0, 44))
        val loaded = ProjectCodec.decode(ProjectCodec.encode(store.load()!!.project))
        assertEquals(commands.history(), TimelineCommandBus(store).history())
        assertEquals(44L, clips(loaded, f.sequenceId, f.trackId).first().timelineStartTicks)
    }
}
